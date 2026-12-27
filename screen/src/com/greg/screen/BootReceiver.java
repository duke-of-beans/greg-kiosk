package com.greg.screen;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The wall opens when the tablet starts, and when someone swipes past its lock screen. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        context.startActivity(new Intent(context, ScreenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
