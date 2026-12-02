package com.greg.kiosk;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/**
 * ShadeGuardService — blocks the notification shade on kid devices.
 *
 * Uses `cmd statusbar disable-for-setup true` and `cmd statusbar
 * send-disable-flag` commands — the only approach that actually works
 * on OxygenOS 11. These are run on service start (which happens at
 * boot via BootReceiver and on KioskActivity launch).
 *
 * REMOVED (2026-10-30):
 *   - TYPE_APPLICATION_OVERLAY touch-consuming overlay at the top of the screen.
 *     This blocked taps on in-app back arrows and cast buttons in YouTube/etc.
 *   - ACTION_CLOSE_SYSTEM_DIALOGS broadcast loop at 50ms. This dismissed the
 *     Chromecast picker and any other system dialog before the user could
 *     interact with it.
 *
 * Both mechanisms were defense-in-depth behind cmd statusbar, but they caused
 * more harm than they prevented. The statusbar command is the real fix.
 *
 * NOTE: The cmd statusbar commands may require shell UID to take effect.
 * They work when run via ADB but may silently fail from app context.
 * After a reboot, if the shade reappears, re-run via ADB:
 *   adb shell cmd statusbar disable-for-setup true
 *   adb shell cmd statusbar send-disable-flag statusbar-expansion notification-icons system-icons notification-peek
 *
 * Escape hatch: create /sdcard/kiosk-allow-shade to disable.
 */
public class ShadeGuardService extends Service {

    private static final String CHANNEL_ID = "greg_shade_guard";
    private static final int NOTIFICATION_ID = 2;

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override
    public void onCreate() {
        super.onCreate();

        NotificationChannel chan = new NotificationChannel(
            CHANNEL_ID, "Greg Shade Guard", NotificationManager.IMPORTANCE_MIN);
        chan.setShowBadge(false);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.createNotificationChannel(chan);

        startForeground(NOTIFICATION_ID, new Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Greg Kiosk")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .build());

        // Apply the statusbar disable commands. These are the ONLY mechanism
        // that reliably blocks the notification shade on OxygenOS 11.
        // They may require shell UID — best effort from app context.
        applyStatusbarLock();
    }

    private void applyStatusbarLock() {
        new Thread(new Runnable() {
            public void run() {
                try {
                    exec("cmd", "statusbar", "disable-for-setup", "true");
                    exec("cmd", "statusbar", "send-disable-flag",
                         "statusbar-expansion", "notification-icons",
                         "system-icons", "notification-peek");
                    android.util.Log.i("greg-kiosk", "ShadeGuard statusbar commands applied");
                } catch (Exception e) {
                    android.util.Log.w("greg-kiosk",
                        "ShadeGuard statusbar commands failed (expected from app context, "
                        + "re-run via ADB after reboot): " + e);
                }
            }

            private void exec(String... cmd) throws Exception {
                Process p = Runtime.getRuntime().exec(cmd);
                p.waitFor();
            }
        }).start();
    }

    public static boolean isEnabled(Context ctx) {
        return !new java.io.File("/sdcard/kiosk-allow-shade").exists();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
    }
}
