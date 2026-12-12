package com.ytalarm.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_NOTIF = 1;

    private EditText etChannel;
    private TimePicker tp;
    private CheckBox cbEnable;
    private TextView tvStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etChannel = findViewById(R.id.etChannel);
        tp = findViewById(R.id.tp);
        cbEnable = findViewById(R.id.cbEnable);
        tvStatus = findViewById(R.id.tvStatus);

        etChannel.setText(Prefs.input(this));
        tp.setIs24HourView(true);
        tp.setHour(Prefs.hour(this));
        tp.setMinute(Prefs.minute(this));
        cbEnable.setChecked(Prefs.enabled(this));

        findViewById(R.id.btnResolve).setOnClickListener(v -> resolveChannel());
        findViewById(R.id.btnSave).setOnClickListener(v -> save());
        findViewById(R.id.btnTest).setOnClickListener(v -> testNow());
        findViewById(R.id.btnBattery).setOnClickListener(v -> openBatterySettings());

        requestNotificationPermission();
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void resolveChannel() {
        final String input = etChannel.getText().toString().trim();
        if (input.isEmpty()) {
            Toast.makeText(this, "先填频道", Toast.LENGTH_SHORT).show();
            return;
        }
        tvStatus.setText(R.string.status_resolving);
        new Thread(() -> {
            final String id = ChannelResolver.resolve(input);
            runOnUiThread(() -> {
                if (id != null) {
                    Prefs.setInput(MainActivity.this, input);
                    Prefs.setChannelId(MainActivity.this, id);
                    refreshStatus();
                    Toast.makeText(MainActivity.this, "频道 ID：" + id, Toast.LENGTH_LONG).show();
                } else {
                    tvStatus.setText(R.string.status_resolve_fail);
                }
            });
        }, "resolve").start();
    }

    private void persist() {
        Prefs.setInput(this, etChannel.getText().toString().trim());
        Prefs.setTime(this, tp.getHour(), tp.getMinute());
        Prefs.setEnabled(this, cbEnable.isChecked());
        AlarmScheduler.schedule(this);
    }

    private void save() {
        persist();
        ensureExactAlarmPermission();
        refreshStatus();
        Toast.makeText(this, "已保存并排好闹钟", Toast.LENGTH_SHORT).show();
    }

    private void testNow() {
        persist();
        Intent svc = new Intent(this, WakeService.class).putExtra("force", true);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }
        Toast.makeText(this, "开始测试（跳过 12 小时限制）：等网络→取最新视频→自动播放", Toast.LENGTH_LONG).show();
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Throwable ignored) {
            }
        }
    }

    private void ensureExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (am != null && !am.canScheduleExactAlarms()) {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + getPackageName())));
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
    }

    private void refreshStatus() {
        String cid = Prefs.channelId(this);
        if (cid == null) {
            cid = "";
        }
        String time = String.format(Locale.CHINA, "%02d:%02d", Prefs.hour(this), Prefs.minute(this));
        String next;
        if (Prefs.enabled(this)) {
            long at = AlarmScheduler.nextTrigger(Prefs.hour(this), Prefs.minute(this));
            next = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(at));
        } else {
            next = "（未启用）";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.status_saved, time,
                cid.isEmpty() ? "（未解析，点上面「解析频道」）" : cid, next));
        String last = Prefs.lastTitle(this);
        if (last != null && !last.isEmpty()) {
            sb.append("\n上次播放：").append(last);
        }
        tvStatus.setText(sb.toString());
    }
}
