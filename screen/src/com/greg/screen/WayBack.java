package com.greg.screen;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/** The round button that brings the wall back from another app. Drag it out of the way; tap to return. */
public class WayBack extends Service {
    private WindowManager windows;
    private View button;

    static void show(Context c) { c.startService(new Intent(c, WayBack.class)); }
    static void hide(Context c) { c.stopService(new Intent(c, WayBack.class)); }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent, int flags, int id) { return START_STICKY; }

    @Override
    public void onCreate() {
        super.onCreate();
        // In the foreground so the wall is still there after a film on a tablet with 1 GB.
        startForeground(1, new Notification.Builder(this).setContentTitle("The wall")
                .setSmallIcon(android.R.drawable.ic_menu_revert).setPriority(Notification.PRIORITY_MIN).build());
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        final int size = 84;
        final WindowManager.LayoutParams at = new WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        at.gravity = Gravity.TOP | Gravity.END;
        at.x = 18;
        at.y = 18;
        button = new Button(this, at);
        button.setContentDescription("Back to the wall");
        windows.addView(button, at);
    }

    @Override
    public void onDestroy() {
        if (button != null) windows.removeView(button);
        super.onDestroy();
    }

    private final class Button extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path house = new Path();
        private final WindowManager.LayoutParams at;
        private float downX, downY;
        private int fromX, fromY;
        private boolean dragged;

        Button(Context c, WindowManager.LayoutParams at) { super(c); this.at = at; }

        @Override
        protected void onDraw(Canvas canvas) {
            float s = getWidth() / 24f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xB3141A22);
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() / 2f - 1, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f * s);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFFFFFFFF);
            house.reset();
            house.moveTo(6.5f * s, 11.5f * s); house.lineTo(12 * s, 6.5f * s); house.lineTo(17.5f * s, 11.5f * s);
            house.moveTo(8 * s, 11 * s); house.lineTo(8 * s, 17 * s); house.lineTo(16 * s, 17 * s); house.lineTo(16 * s, 11 * s);
            canvas.drawPath(house, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX(); downY = e.getRawY(); fromX = at.x; fromY = at.y; dragged = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!dragged && Math.abs(dx) < 16 && Math.abs(dy) < 16) return true;
                    dragged = true;
                    android.graphics.Point screen = new android.graphics.Point();
                    windows.getDefaultDisplay().getRealSize(screen);
                    at.x = Math.max(0, Math.min(screen.x - getWidth(), fromX - (int) dx));
                    at.y = Math.max(0, Math.min(screen.y - getHeight(), fromY + (int) dy));
                    windows.updateViewLayout(this, at);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!dragged) performClick();
                    return true;
                default:
                    return true;
            }
        }

        @Override
        public boolean performClick() {
            super.performClick();
            startActivity(new Intent(WayBack.this, ScreenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        }
    }
}
