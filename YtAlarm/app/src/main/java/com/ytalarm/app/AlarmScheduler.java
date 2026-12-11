package com.ytalarm.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/**
 * 用 setAlarmClock 排闹钟：系统按"用户闹钟"对待，Doze 下也准时，
 * 并且是允许 App 从后台启动前台服务 / 启动界面的合法豁免。
 */
final class AlarmScheduler {

    private static final int REQ_SHOW = 100;
    private static final int REQ_FIRE = 101;

    private AlarmScheduler() {
    }

    static long nextTrigger(int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis() + 1000L) {
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        return c.getTimeInMillis();
    }

    static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        cancel(ctx);
        if (!Prefs.enabled(ctx)) {
            return;
        }

        long at = nextTrigger(Prefs.hour(ctx), Prefs.minute(ctx));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent show = PendingIntent.getActivity(
                ctx, REQ_SHOW, new Intent(ctx, MainActivity.class), flags);
        PendingIntent fire = PendingIntent.getBroadcast(
                ctx, REQ_FIRE, new Intent(ctx, AlarmReceiver.class), flags);

        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire);
            } else {
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), fire);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire);
        }
    }

    static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        PendingIntent fire = PendingIntent.getBroadcast(
                ctx, REQ_FIRE, new Intent(ctx, AlarmReceiver.class),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (fire != null) {
            am.cancel(fire);
        }
    }
}
