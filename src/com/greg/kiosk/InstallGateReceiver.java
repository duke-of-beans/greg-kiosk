package com.greg.kiosk;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Shell-only controls for the install gate. The manifest requires android.permission.DUMP from the sender, which
 * adb's shell and the system hold and no ordinary app can get, so a downloaded app cannot use these.
 *
 *   adb shell am broadcast -a com.greg.kiosk.GATE_ENFORCE -n com.greg.kiosk/.InstallGateReceiver --es person dwight
 *   adb shell am broadcast -a com.greg.kiosk.GATE_APPROVE -n com.greg.kiosk/.InstallGateReceiver --es package <pkg>
 *   adb shell am broadcast -a com.greg.kiosk.GATE_RELEASE -n com.greg.kiosk/.InstallGateReceiver
 *   adb logcat -s greg-install-gate        (what the gate did)
 */
public class InstallGateReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        if ("com.greg.kiosk.GATE_ENFORCE".equals(action)) {
            String person = intent.getStringExtra("person");
            if (person != null && person.matches("[a-z]{2,20}")) {
                InstallGate.prefs(context).edit().putString("person", person).commit();
            }
            InstallGate.enforce(context);
            InstallGate.sweepLocal(context);
        } else if ("com.greg.kiosk.GATE_APPROVE".equals(action)) {
            String pkg = intent.getStringExtra("package");
            if (pkg != null && InstallGate.isOwner(context)) InstallGate.approveLocal(context, pkg);
        } else if ("com.greg.kiosk.GATE_RELEASE".equals(action)) {
            InstallGate.release(context);
        }
        Log.i("greg-install-gate", action + " -> " + InstallGate.stateJson(context));
    }
}
