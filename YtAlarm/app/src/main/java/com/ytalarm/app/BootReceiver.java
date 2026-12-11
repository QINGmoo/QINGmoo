package com.ytalarm.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 关机重启后闹钟会被系统清空，这里重新排上。 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        AlarmScheduler.schedule(context);
    }
}
