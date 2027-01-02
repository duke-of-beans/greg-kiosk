package com.greg.kiosk;

import android.app.Application;

/**
 * Starts the install gate whenever the main greg-kiosk process starts (boot, launcher, any service).
 * The :watchdog process gets an Application too; the gate stays out of it so only one process owns its state.
 * InstallGate.start() is a no-op unless this app is device owner, so other devices are unaffected.
 */
public class KioskApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        String proc = Application.getProcessName();
        if (proc == null || proc.equals(getPackageName())) {
            InstallGate.start(this);
            HomeSwitch.comeBack(this);
        }
    }
}
