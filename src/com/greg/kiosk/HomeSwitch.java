package com.greg.kiosk;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ResolveInfo;
import android.os.UserManager;

import java.util.List;

/**
 * One tablet, two homes (the bedroom Samsung, David 2027-01-01): Greg's wall, or Dwight's own tablet, which is the
 * tablet's normal launcher with his apps, like his DMOAO. Only works while greg-kiosk is the device owner.
 *   dwight: the Home key goes to the tablet's own launcher until someone taps Greg's icon there.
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

    /** The tablet's own launcher: the first home screen that is not this app. */
    static ComponentName launcher(Context c) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        List<ResolveInfo> all = c.getPackageManager().queryIntentActivities(home, 0);
        for (ResolveInfo r : all) {
            String pkg = r.activityInfo.packageName;
            if (!pkg.equals(c.getPackageName()) && !pkg.equals("com.android.settings") && !pkg.contains("fallbackhome"))
                return new ComponentName(pkg, r.activityInfo.name);
        }
        return null;
    }

    static boolean set(Context c, String who) {
        if (!owner(c)) return false;
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = new ComponentName(c, KioskAdminReceiver.class);
        ComponentName target = "dwight".equals(who) ? launcher(c) : new ComponentName(c, KioskActivity.class);
        if (target == null) return false;
        for (String r : new String[]{UserManager.DISALLOW_FACTORY_RESET, UserManager.DISALLOW_ADD_USER, UserManager.DISALLOW_SAFE_BOOT}) {
            try { dpm.addUserRestriction(admin, r); } catch (Exception e) { /* best effort */ }
        }
        IntentFilter f = new IntentFilter(Intent.ACTION_MAIN);
        f.addCategory(Intent.CATEGORY_HOME);
        f.addCategory(Intent.CATEGORY_DEFAULT);
        dpm.clearPackagePersistentPreferredActivities(admin, c.getPackageName());
        dpm.addPersistentPreferredActivity(admin, f, target);
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mode", "dwight".equals(who) ? "dwight" : "wall").apply();
        android.util.Log.i("greg-kiosk", "home is now " + who + " (" + target.flattenToShortString() + ")");
        if ("dwight".equals(who)) {
            c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(target)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        return true;
    }
}
