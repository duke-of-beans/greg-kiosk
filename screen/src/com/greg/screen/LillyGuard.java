package com.greg.screen;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * Keeps Lilly on her page (room=lilly only; every other room ignores it).
 * A see-through strip over the top edge swallows the pull-down, anything that still opens the shade is closed with
 * Back, and any other app or screen (Settings, Amazon's home) is covered by her page again at once.
 * The grown-up PIN stands it down for ten minutes (ScreenActivity.adminExit).
 * Turned on over ADB: settings put secure enabled_accessibility_services com.greg.screen/com.greg.screen.LillyGuard
 */
public class LillyGuard extends AccessibilityService {
    static final String UNLOCKED_UNTIL = "unlocked_until";
    static final long GROWN_UP_MS = 10 * 60 * 1000;

    private final Handler handler = new Handler();
    private WindowManager wm;
    private View strip;

    static boolean lillyMode(Context c) {
        return ScreenActivity.LOCAL_ROOM.equals(c.getSharedPreferences("wall", MODE_PRIVATE).getString("room", ""));
    }

    static boolean grownUp(Context c) {
        return System.currentTimeMillis() < c.getSharedPreferences("wall", MODE_PRIVATE).getLong(UNLOCKED_UNTIL, 0);
    }

    static void unlock(Context c) {
        c.getSharedPreferences("wall", MODE_PRIVATE).edit().putLong(UNLOCKED_UNTIL, System.currentTimeMillis() + GROWN_UP_MS).apply();
    }

    private boolean guarding() { return lillyMode(this) && !grownUp(this); }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        tick.run();
    }

    /** Shows or hides the strip as the grown-up time starts and ends. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            showStrip(guarding());
            handler.postDelayed(this, 5000);
        }
    };

    private void showStrip(boolean on) {
        if (wm == null) return;
        if (on && strip == null) {
            strip = new View(this);
            strip.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View v, MotionEvent e) { return true; }
            });
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            int h = id > 0 ? getResources().getDimensionPixelSize(id) : 0;
            if (h <= 0) h = (int) (28 * getResources().getDisplayMetrics().density);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, h * 2,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSPARENT);
            p.gravity = Gravity.TOP;
            try { wm.addView(strip, p); } catch (Exception e) { strip = null; android.util.Log.w("greg-screen", "guard strip: " + e); }
        } else if (!on && strip != null) {
            try { wm.removeView(strip); } catch (Exception e) { /* already gone */ }
            strip = null;
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !guarding()) return;
        CharSequence p = event.getPackageName();
        String pkg = p == null ? "" : p.toString();
        if (pkg.equals(getPackageName()) || pkg.equals("android") || pkg.isEmpty()) return;
        if (pkg.equals("com.android.systemui")) { performGlobalAction(GLOBAL_ACTION_BACK); return; }
        startActivity(new Intent(this, ScreenActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    }

    @Override public void onInterrupt() { }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        showStrip(false);
        super.onDestroy();
    }
}
