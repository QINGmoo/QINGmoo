package com.ytalarm.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

/**
 * 闹钟触发后的工作服务：等网络 → 取最新视频 → 拉起全屏播放界面。
 * 全程持有 WakeLock / WifiLock，确保灭了屏幕也能把活干完。
 */
public class WakeService extends Service {

    static final String CH = "ytalarm_alarm";
    private static final String TAG = "ytalarm";
    private static final int MAX_ATTEMPTS = 9;
    private static final long RETRY_GAP_MS = 8000L;

    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;
    private volatile boolean started;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();

        Notification n = buildNotification("正在准备闹钟", "连接网络并获取最新视频…", false);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(1, n);
        }

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ytalarm:work");
            wakeLock.acquire(10 * 60 * 1000L);
        }
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wm != null) {
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ytalarm:wifi");
            try {
                wifiLock.acquire();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!started) {
            started = true;
            new Thread(this::runJob, "ytalarm-job").start();
        }
        return START_NOT_STICKY;
    }

    private void runJob() {
        try {
            String cid = Prefs.channelId(this);
            if (cid == null || cid.isEmpty()) {
                cid = ChannelResolver.resolve(Prefs.input(this));
                if (cid != null) {
                    Prefs.setChannelId(this, cid);
                }
            }

            Rss.Video video = null;
            if (cid != null && !cid.isEmpty()) {
                for (int i = 0; i < MAX_ATTEMPTS && video == null; i++) {
                    video = Rss.latest(cid);
                    if (video == null) {
                        sleep(RETRY_GAP_MS);
                    }
                }
            }

            if (video != null) {
                Prefs.setLast(this, video.id, video.title);
                Log.i(TAG, "latest video: " + video.id + " / " + video.title);
            } else {
                Log.w(TAG, "no video, will fall back to alarm ringtone");
            }

            launchPlayer(video);
        } catch (Throwable t) {
            Log.e(TAG, "runJob failed", t);
            launchPlayer(null);
        } finally {
            new Handler(Looper.getMainLooper()).postDelayed(this::stopSelf, 8000L);
        }
    }

    private void launchPlayer(Rss.Video video) {
        String vid = video == null ? "" : video.id;
        String title = video == null ? "网络未就绪，已用备用铃声" : video.title;

        Intent i = new Intent(this, PlayerActivity.class)
                .putExtra("videoId", vid)
                .putExtra("title", title)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        try {
            startActivity(i);
        } catch (Throwable t) {
            Log.w(TAG, "startActivity blocked", t);
        }

        // 双保险：全屏 Intent 通知，锁屏状态下由系统直接拉起界面
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(2, buildNotification("闹钟", title, true));
            }
        } catch (Throwable t) {
            Log.w(TAG, "notify failed", t);
        }
    }

    private Notification buildNotification(String title, String text, boolean fullScreen) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 200,
                new Intent(this, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CH);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setContentIntent(pi);
        if (fullScreen) {
            b.setFullScreenIntent(pi, true);
        }
        return b.build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel ch = new NotificationChannel(
                CH, "闹钟", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("YT 闹钟的定时唤醒通知");
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    @Override
    public void onDestroy() {
        if (wakeLock != null) {
            try {
                if (wakeLock.isHeld()) {
                    wakeLock.release();
                }
            } catch (Throwable ignored) {
            }
            wakeLock = null;
        }
        if (wifiLock != null) {
            try {
                if (wifiLock.isHeld()) {
                    wifiLock.release();
                }
            } catch (Throwable ignored) {
            }
            wifiLock = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
