package com.greg.kiosk;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.graphics.PixelFormat;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * ShadeBlockAccessibilityService — prevents the notification shade from
 * opening by placing a TYPE_ACCESSIBILITY_OVERLAY at the top of the screen.
 *
 * TYPE_ACCESSIBILITY_OVERLAY is a trusted window type that ONLY an
 * AccessibilityService can create. Unlike TYPE_APPLICATION_OVERLAY,
 * it sits above SystemUI and intercepts the shade pull-down gesture
 * before it reaches the system — even while a finger is held down.
 *
 * This is how enterprise kiosk apps block the shade without root.
 *
 * It also gives the floating orb real BACK and HOME (2026-12-01): an app cannot
 * inject key events (`input keyevent` from app context is a silent no-op), but an
 * AccessibilityService can perform the global back/home actions for any app.
 *
 * The top strip is only as tall as the status bar, so tap targets in the top
 * app bar of games and YouTube stay reachable. /sdcard/kiosk-allow-shade turns
 * the strip and the auto-dismiss off and leaves only back/home.
 *
 * Enable via ADB:
 *   adb shell settings put secure enabled_accessibility_services \
 *     com.greg.kiosk/com.greg.kiosk.ShadeBlockAccessibilityService
 *   adb shell settings put secure accessibility_enabled 1
 */
public class ShadeBlockAccessibilityService extends AccessibilityService {

    private static final int FALLBACK_GUARD_HEIGHT_DP = 28;
    private WindowManager windowManager;
    private View guard;
    private static volatile ShadeBlockAccessibilityService instance;

    /** Global BACK/HOME etc. for the floating orb. False when the service is not enabled. */
    public static boolean global(int action) {
        ShadeBlockAccessibilityService s = instance;
        if (s == null) return false;
        try { return s.performGlobalAction(action); } catch (Exception e) { return false; }
    }

    public static boolean isRunning() { return instance != null; }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Also dismiss shade reactively if it somehow gets through
        if (event != null && ShadeGuardService.isEnabled(this)
                && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkg = event.getPackageName();
            if (pkg != null && "com.android.systemui".equals(pkg.toString())) {
                performGlobalAction(GLOBAL_ACTION_BACK);
            }
        }
    }

    @Override
    public void onInterrupt() { }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();

        // Configure event listening
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) info = new AccessibilityServiceInfo();
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        info.notificationTimeout = 0;
        info.flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
        setServiceInfo(info);
        instance = this;

        if (!ShadeGuardService.isEnabled(this)) {
            android.util.Log.i("greg-kiosk", "ShadeBlock: kiosk-allow-shade set, back/home only");
            return;
        }

        // Create the trusted overlay that blocks the shade gesture
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (windowManager == null) return;

        guard = new View(this);
        guard.setBackgroundColor(0x00000000); // fully transparent
        guard.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                // Consume all touches in the top strip.
                // TYPE_ACCESSIBILITY_OVERLAY is trusted — this blocks
                // the system gesture unlike TYPE_APPLICATION_OVERLAY.
                return true;
            }
        });

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int heightPx = 0;
        int sbId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (sbId > 0) heightPx = getResources().getDimensionPixelSize(sbId);
        if (heightPx <= 0) heightPx = (int) (FALLBACK_GUARD_HEIGHT_DP * dm.density);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            heightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.FILL_HORIZONTAL;
        params.x = 0;
        params.y = 0;

        try {
            windowManager.addView(guard, params);
            android.util.Log.i("greg-kiosk",
                "ShadeBlock ACCESSIBILITY OVERLAY active, height=" + heightPx
                + "px — shade gesture is blocked");
        } catch (Exception e) {
            android.util.Log.e("greg-kiosk",
                "ShadeBlock overlay FAILED: " + e);
            guard = null;
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (instance == this) instance = null;
        if (guard != null && windowManager != null) {
            try { windowManager.removeView(guard); } catch (Exception e) { }
        }
    }
}
