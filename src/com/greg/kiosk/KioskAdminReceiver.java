package com.greg.kiosk;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Admin component that lets greg-kiosk become the phone's device owner, which is what the install gate needs
 * (InstallGate.java). It is inert until someone runs, over adb:
 *   adb shell dpm set-device-owner com.greg.kiosk/.KioskAdminReceiver
 * The same APK runs on the Skylight, the Fire and Lilly's phone; none of them is device owner, so nothing changes there.
 */
public class KioskAdminReceiver extends DeviceAdminReceiver {
    @Override
    public void onEnabled(Context context, Intent intent) {
        InstallGate.enforce(context);
    }
}
