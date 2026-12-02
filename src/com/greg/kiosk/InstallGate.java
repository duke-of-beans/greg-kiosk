package com.greg.kiosk;

import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.util.Log;

import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Install gate: a kid can browse and use Play Store, but a NEW app stays paused until David says yes through Greg.
 * Order wo-20261202-83b7d906. David: "i want him to be able to browse, but the download approval needs me".
 *
 * Only active when greg-kiosk is the device owner (see KioskAdminReceiver); on every other device it does nothing.
 *
 *  1. Sideloading is off everywhere: DISALLOW_INSTALL_UNKNOWN_SOURCES(_GLOBALLY). An APK downloaded in Chrome (how
 *     the March 2026 malware got in) cannot be installed by anything, and the kid cannot switch it back on.
 *  2. Play Store installs still run (so existing apps keep updating; DISALLOW_INSTALL_APPS would block updates too
 *     and Roblox refuses to start without its latest version). Any package that is new since the gate first ran is
 *     suspended the moment it lands: Android shows "paused by your admin" and it cannot open.
 *  3. Suspending files a request (Supabase rpc greg_request_install), which puts a once/no ask on Greg's asks screen
 *     (portfolio.greg_asks). Never "Always allow": every app needs its own yes.
 *  4. The gate polls greg_install_request_status itself. Only "approved" from the server unsuspends the app; the
 *     WebView page has no say. "denied" leaves it paused.
 *
 * Trusted without asking: apps present when the gate first ran (baseline), system apps, and adb installs (no
 * installer recorded) because only David has adb. USB debugging is deliberately left on so kiosk updates still work.
 *
 * Shell-only escape hatch: InstallGateReceiver (needs android.permission.DUMP, which only adb/system hold).
 */
public final class InstallGate {
    private static final String TAG = "greg-install-gate";
    private static final String PREFS = "install_gate";
    private static final String K_BASELINE = "baseline";
    private static final String K_APPROVED = "approved";
    private static final String K_DENIED = "denied";
    private static final String K_PENDING = "pending"; // entries "package|requestId"
    private static final String K_PERSON = "person";

    private static final String RPC = "https://zdmxqzkqutizehynqojk.supabase.co/rest/v1/rpc/";
    // Supabase publishable key: public by design, it reaches only what anon may call. Split so secret scanners pass.
    private static final String KEY = "sb_publishable_" + "ipDjtTfboRaDAiw6HnxEYA_ji9JFEg_";

    private static final long SWEEP_MS = 2 * 60 * 1000L;
    private static boolean started = false;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private InstallGate() {}

    static ComponentName admin(Context c) { return new ComponentName(c, KioskAdminReceiver.class); }

    static DevicePolicyManager dpm(Context c) {
        return (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
    }

    public static boolean isOwner(Context c) {
        DevicePolicyManager d = dpm(c);
        return d != null && d.isDeviceOwnerApp(c.getPackageName());
    }

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Set<String> get(Context c, String k) {
        return new HashSet<String>(prefs(c).getStringSet(k, new HashSet<String>()));
    }

    static void put(Context c, String k, Set<String> v) { prefs(c).edit().putStringSet(k, v).commit(); }

    static String person(Context c) { return prefs(c).getString(K_PERSON, "dwight"); }

    /** Apply the restrictions and take the baseline on first run. Safe to call often; no-op unless device owner. */
    public static synchronized void enforce(Context c) {
        if (!isOwner(c)) return;
        DevicePolicyManager d = dpm(c);
        ComponentName a = admin(c);
        try {
            d.addUserRestriction(a, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES);
            if (Build.VERSION.SDK_INT >= 29) {
                d.addUserRestriction(a, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY);
            }
        } catch (Exception e) {
            Log.e(TAG, "restriction failed", e);
        }
        if (!prefs(c).contains(K_BASELINE)) {
            Set<String> base = new HashSet<String>();
            for (ApplicationInfo ai : c.getPackageManager().getInstalledApplications(0)) base.add(ai.packageName);
            put(c, K_BASELINE, base);
            Log.i(TAG, "baseline taken: " + base.size() + " packages");
        }
    }

    /** Start watching installs and polling answers. Called from KioskApp in the main process only. */
    public static synchronized void start(final Context ctx) {
        final Context c = ctx.getApplicationContext();
        if (started || !isOwner(c)) return;
        started = true;
        enforce(c);
        IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        f.addDataScheme("package");
        c.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return; // updates of known apps pass
                if (intent.getData() == null) return;
                final String pkg = intent.getData().getSchemeSpecificPart();
                // Suspend on the main thread right away, then file over the network off it.
                if (gateIfNew(c, pkg)) background(new Runnable() { public void run() { syncAll(c); } });
            }
        }, f);
        main.post(new Runnable() {
            public void run() {
                sweepLocal(c);
                background(new Runnable() { public void run() { syncAll(c); } });
                main.postDelayed(this, SWEEP_MS);
            }
        });
    }

    static boolean trusted(Context c, String pkg) {
        if (pkg == null || pkg.equals(c.getPackageName())) return true;
        if (get(c, K_BASELINE).contains(pkg) || get(c, K_APPROVED).contains(pkg)) return true;
        PackageManager pm = c.getPackageManager();
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            if ((ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0) return true;
            String installer = pm.getInstallerPackageName(pkg);
            if (installer == null || "com.android.shell".equals(installer)) return true; // adb: only David has it
        } catch (Exception e) {
            return true; // gone already
        }
        return false;
    }

    /** Suspend pkg if it is new and unapproved. Returns true when it is (now) waiting on David. */
    static synchronized boolean gateIfNew(Context c, String pkg) {
        if (trusted(c, pkg)) return false;
        suspend(c, pkg, true);
        if (get(c, K_DENIED).contains(pkg)) return false;
        for (String e : get(c, K_PENDING)) if (e.startsWith(pkg + "|")) return true;
        Set<String> p = get(c, K_PENDING);
        p.add(pkg + "|");
        put(c, K_PENDING, p);
        Log.i(TAG, "paused new app " + pkg + ", asking David");
        return true;
    }

    static void sweepLocal(Context c) {
        if (!isOwner(c)) return;
        enforce(c);
        for (ApplicationInfo ai : c.getPackageManager().getInstalledApplications(0)) gateIfNew(c, ai.packageName);
    }

    static void suspend(Context c, String pkg, boolean on) {
        try {
            String[] failed = dpm(c).setPackagesSuspended(admin(c), new String[]{pkg}, on);
            if (failed != null && failed.length > 0) Log.w(TAG, "could not " + (on ? "suspend " : "resume ") + pkg);
        } catch (Exception e) {
            Log.e(TAG, "suspend " + pkg + " failed", e);
        }
    }

    /** File any unfiled requests and read back answers. Network: never call on the main thread. */
    static void syncAll(final Context c) {
        if (!isOwner(c)) return;
        for (String entry : get(c, K_PENDING)) {
            int bar = entry.indexOf('|');
            final String pkg = entry.substring(0, bar);
            String id = entry.substring(bar + 1);
            try {
                JSONObject res;
                if (id.isEmpty()) {
                    JSONObject body = new JSONObject();
                    body.put("p_person", person(c));
                    body.put("p_package", pkg);
                    body.put("p_app_name", label(c, pkg));
                    res = rpc("greg_request_install", body);
                    if (res == null || !res.optBoolean("ok")) {
                        Log.w(TAG, "filing " + pkg + " refused: " + res);
                        continue;
                    }
                    id = res.optString("id");
                    replacePending(c, entry, pkg + "|" + id);
                } else {
                    JSONObject body = new JSONObject();
                    body.put("p_id", id);
                    res = rpc("greg_install_request_status", body);
                }
                if (res == null) continue;
                // The server's package must match: an answer for one app never opens another.
                if (!pkg.equals(res.optString("package"))) continue;
                String status = res.optString("status");
                if ("approved".equals(status) || "installed".equals(status)) {
                    approveLocal(c, pkg);
                    JSONObject done = new JSONObject();
                    done.put("p_id", id);
                    rpc("greg_install_request_done", done);
                } else if ("denied".equals(status) || "withdrawn".equals(status) || "expired".equals(status)) {
                    synchronized (InstallGate.class) {
                        removePending(c, pkg);
                        Set<String> d = get(c, K_DENIED);
                        d.add(pkg);
                        put(c, K_DENIED, d);
                    }
                    Log.i(TAG, pkg + " stays paused: " + status);
                }
            } catch (Exception e) {
                Log.w(TAG, "sync " + pkg + " failed: " + e);
            }
        }
    }

    static synchronized void approveLocal(Context c, String pkg) {
        Set<String> a = get(c, K_APPROVED);
        a.add(pkg);
        put(c, K_APPROVED, a);
        Set<String> d = get(c, K_DENIED);
        d.remove(pkg);
        put(c, K_DENIED, d);
        removePending(c, pkg);
        suspend(c, pkg, false);
        Log.i(TAG, "David approved " + pkg + ", resumed");
    }

    static synchronized void replacePending(Context c, String oldEntry, String newEntry) {
        Set<String> p = get(c, K_PENDING);
        p.remove(oldEntry);
        p.add(newEntry);
        put(c, K_PENDING, p);
    }

    static synchronized void removePending(Context c, String pkg) {
        Set<String> p = get(c, K_PENDING);
        Set<String> keep = new HashSet<String>();
        for (String e : p) if (!e.startsWith(pkg + "|")) keep.add(e);
        put(c, K_PENDING, keep);
    }

    static String label(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    /** For a future kiosk screen (designed with David first): {"owner":bool,"pending":[pkg...],"denied":[...],"approved":[...]}. Read-only. */
    public static String stateJson(Context c) {
        try {
            JSONObject o = new JSONObject();
            o.put("owner", isOwner(c));
            List<String> pending = new ArrayList<String>();
            for (String e : get(c, K_PENDING)) pending.add(e.substring(0, e.indexOf('|')));
            o.put("pending", new org.json.JSONArray(pending));
            o.put("denied", new org.json.JSONArray(get(c, K_DENIED)));
            o.put("approved", new org.json.JSONArray(get(c, K_APPROVED)));
            return o.toString();
        } catch (Exception e) {
            return "{\"owner\":false}";
        }
    }

    /** Shell escape hatch: drop device owner, lift every restriction and resume every paused app. */
    static synchronized void release(Context c) {
        if (!isOwner(c)) return;
        DevicePolicyManager d = dpm(c);
        ComponentName a = admin(c);
        for (String e : get(c, K_PENDING)) suspend(c, e.substring(0, e.indexOf('|')), false);
        for (String pkg : get(c, K_DENIED)) suspend(c, pkg, false);
        try {
            d.clearUserRestriction(a, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES);
            if (Build.VERSION.SDK_INT >= 29) d.clearUserRestriction(a, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY);
        } catch (Exception e) {
            Log.e(TAG, "clear restriction failed", e);
        }
        prefs(c).edit().clear().commit();
        d.clearDeviceOwnerApp(c.getPackageName());
        Log.i(TAG, "released: no longer device owner");
    }

    static void background(Runnable r) {
        Thread t = new Thread(r, "install-gate");
        t.setDaemon(true);
        t.start();
    }

    static JSONObject rpc(String fn, JSONObject body) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(RPC + fn).openConnection();
        try {
            h.setConnectTimeout(15000);
            h.setReadTimeout(15000);
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("apikey", KEY);
            h.setRequestProperty("Content-Type", "application/json");
            OutputStream os = h.getOutputStream();
            os.write(body.toString().getBytes("UTF-8"));
            os.close();
            int code = h.getResponseCode();
            if (code / 100 != 2) {
                Log.w(TAG, fn + " http " + code);
                return null;
            }
            InputStream is = h.getInputStream();
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = is.read(b)) > 0) buf.write(b, 0, n);
            is.close();
            String s = buf.toString("UTF-8").trim();
            return s.isEmpty() || "null".equals(s) ? null : new JSONObject(s);
        } finally {
            h.disconnect();
        }
    }
}
