package com.greg.kiosk;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.UserManager;

import java.util.List;

/**
 * One tablet, two homes (the bedroom Samsung, David 2027-01-01): Greg's wall, or Dwight's own tablet, which is the
 * tablet's normal launcher with his apps, like his DMOAO. Only works while greg-kiosk is the device owner.
 *   dwight: every Home press is passed on to the tablet's own launcher until someone taps Greg's icon there.
 *   wall:   the Home key comes back to the wall.
 * While greg-kiosk owns the tablet he cannot reset it, add users, boot to safe mode or install downloaded files
 * (InstallGate handles Play installs: each new app waits for David's yes).
 */
final class HomeSwitch {
    private static final String PREFS = "home_switch";

    private HomeSwitch() {}

    static boolean owner(Context c) {
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isDeviceOwnerApp(c.getPackageName());
    }

    static String mode(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("mode", "wall"); }

    /**
     * Whether the wall is what should be on the screen. Kept on disk: this tablet runs out of memory now and then, Android
     * kills the wall, and whatever was left open under it shows instead (David 2027-01-02: "auto loads google play store").
     * A pause because the screen went dark is not somebody leaving.
     */
    static void front(Context c, boolean now) {
        if (!owner(c) || !now && !((android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE)).isInteractive()) return;
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("front", now).apply();
    }

    /** From KioskApp: this process just started. If it died with the wall up, the wall comes back over what it uncovered. */
    static void comeBack(final Context c) {
        if (!owner(c) || !"wall".equals(mode(c)) || !c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("front", false)) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            public void run() {
                if (KioskActivity.instance != null) return; // Android brought it back itself
                android.util.Log.i("greg-kiosk", "the wall was shut down for memory; bringing it back");
                c.startActivity(new Intent(c, KioskActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            }
        }, 1500);
    }

    /** The tablet's own launcher: the first home screen that is not this app. */
    static ComponentName launcher(Context c) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        // Hidden in the wall's mode, so look among hidden apps too.
        List<ResolveInfo> all = c.getPackageManager().queryIntentActivities(home, android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES);
        for (ResolveInfo r : all) {
            String pkg = r.activityInfo.packageName;
            if (!pkg.equals(c.getPackageName()) && !pkg.equals("com.android.settings") && !pkg.contains("fallbackhome"))
                return new ComponentName(pkg, r.activityInfo.name);
        }
        return null;
    }

    static boolean set(Context c, String who) {
        if (!owner(c)) return false;
        boolean dwight = "dwight".equals(who);
        ComponentName launcher = launcher(c);
        if (dwight && launcher == null) return false;
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = new ComponentName(c, KioskAdminReceiver.class);
        for (String r : new String[]{UserManager.DISALLOW_FACTORY_RESET, UserManager.DISALLOW_ADD_USER, UserManager.DISALLOW_SAFE_BOOT}) {
            try { dpm.addUserRestriction(admin, r); } catch (Exception e) { /* best effort */ }
        }
        // Android 11 on the Samsung let Launcher3 keep the Home key once it had been used (a persistent preferred
        // activity back to the admin's own app was silently dropped), so the launcher is hidden in the wall's mode:
        // then the kiosk is the only Home there is. In Dwight's mode it is shown again, and the kiosk also passes
        // any Home press it gets on to it.
        try { dpm.clearPackagePersistentPreferredActivities(admin, c.getPackageName()); } catch (Exception e) { }
        if (launcher != null) {
            try { dpm.setApplicationHidden(admin, launcher.getPackageName(), !dwight); }
            catch (Exception e) { android.util.Log.w("greg-kiosk", "could not " + (dwight ? "show" : "hide") + " the launcher: " + e); }
        }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mode", dwight ? "dwight" : "wall").apply();
        android.util.Log.i("greg-kiosk", "home is now " + (dwight ? "dwight (" + launcher.flattenToShortString() + ")" : "wall"));
        if (dwight) openLauncher(c);
        return true;
    }

    static void openLauncher(Context c) {
        ComponentName l = launcher(c);
        if (l == null) return;
        c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(l)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }
}
