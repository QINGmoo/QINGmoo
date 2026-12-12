package com.ytalarm.app;

import android.app.Activity;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * 盖在锁屏上的播放界面。
 *
 * 关键点（2025 年 YouTube 新策略）：嵌入页面请求时必须带一个**非 youtube.com 的 Referer**，
 * 否则无论视频是否允许嵌入，都会报 Error 152-4。所以这里不用 iframe、不用 data: URL，
 * 而是直接把 embed 页当顶层页面加载，并显式指定 Referer。
 *
 * 同时设置一个真实的 Chrome UA —— 默认 WebView UA 带 "; wv" 标记，容易被判定为机器人。
 */
public class PlayerActivity extends Activity {

    private static final long POLL_MS = 1500L;
    private static final long FALLBACK_DELAY_MS = 20_000L;
    private static final long ATTEMPT_TIMEOUT_MS = 10_000L;
    private static final long AUTO_STOP_MS = 20 * 60 * 1000L;
    private static final int MAX_ATTEMPT = 2;

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";

    private static final String REFERER = "https://com.ytalarm.app/";

    /** 播放倍速。想改回 1 倍就把它改成 1。 */
    private static final float PLAYBACK_RATE = 1.25f;

    private WebView web;
    private TextView tvInfo;
    private Ringtone fallback;
    private boolean playing;
    private String videoId = "";
    private String title = "";
    private int attempt = -1;

    private final Handler handler = new Handler(Looper.getMainLooper());

    /** 每 1.5 秒探一次 <video>：维持 1.25 倍速、取消静音、点掉可跳过的广告、卡住就点播放。 */
    private final Runnable poller = new Runnable() {
        @Override
        public void run() {
            probe();
            handler.postDelayed(this, POLL_MS);
        }
    };

    /** 一种播放方式 10 秒没起来就换下一种。 */
    private final Runnable attemptTimer = new Runnable() {
        @Override
        public void run() {
            if (playing) {
                return;
            }
            if (attempt < MAX_ATTEMPT) {
                startAttempt(attempt + 1);
            } else {
                startFallback();
            }
        }
    };

    /** 20 秒兜底：不管视频行不行，先响起来。 */
    private final Runnable fallbackTimer = new Runnable() {
        @Override
        public void run() {
            if (!playing) {
                startFallback();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        setContentView(R.layout.activity_player);
        web = findViewById(R.id.web);
        tvInfo = findViewById(R.id.tvInfo);

        String vid = getIntent().getStringExtra("videoId");
        videoId = vid == null ? "" : vid;
        String t = getIntent().getStringExtra("title");
        title = t == null ? "" : t;

        findViewById(R.id.btnStop).setOnClickListener(v -> finish());
        findViewById(R.id.btnVolume).setOnClickListener(v -> raiseVolume());

        raiseVolume();
        setupWebView();

        if (videoId.isEmpty()) {
            tvInfo.setText(title.isEmpty() ? "没拿到视频，改用备用铃声" : title);
            startFallback();
        } else {
            tvInfo.setText(title);
            startAttempt(0);
            handler.postDelayed(poller, POLL_MS);
            handler.postDelayed(fallbackTimer, FALLBACK_DELAY_MS);
        }
        handler.postDelayed(this::finish, AUTO_STOP_MS);
    }

    private void setupWebView() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUserAgentString(UA);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setAllowFileAccess(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        if (Build.VERSION.SDK_INT >= 21) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }
        web.setBackgroundColor(0xFF000000);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
    }

    /**
     * 依次尝试三种播放方式，任何一种成功就停：
     *   0 = embed + 应用域名 Referer（按 yt-dlp 的结论，这是最有效的一种）
     *   1 = 移动版观看页（完全绕开 embed 限制）
     *   2 = embed + google.com Referer（最后备用）
     */
    private void startAttempt(int i) {
        if (playing || videoId.isEmpty()) {
            return;
        }
        attempt = i;
        String url;
        String referer;
        switch (i) {
            case 1:
                url = "https://m.youtube.com/watch?v=" + videoId + "&autoplay=1";
                referer = REFERER;
                break;
            case 2:
                url = "https://www.youtube.com/embed/" + videoId
                        + "?autoplay=1&playsinline=1&rel=0";
                referer = "https://www.google.com/";
                break;
            default:
                url = "https://www.youtube.com/embed/" + videoId
                        + "?autoplay=1&playsinline=1&rel=0&modestbranding=1";
                referer = REFERER;
                break;
        }

        Map<String, String> headers = new HashMap<>();
        headers.put("Referer", referer);
        tvInfo.setText("正在播放（方式 " + (i + 1) + "）· " + title);
        web.loadUrl(url, headers);

        handler.removeCallbacks(attemptTimer);
        handler.postDelayed(attemptTimer, ATTEMPT_TIMEOUT_MS);
    }

    private void probe() {
        if (web == null) {
            return;
        }
        String js = "(function(){try{"
                // 可跳过的广告一出现就点掉（等于你自己点"跳过"，广告本身照常播）
                + "var s=document.querySelector('.ytp-skip-ad-button,.ytp-ad-skip-button-modern,"
                + ".ytp-ad-skip-button');"
                + "if(s){try{s.click();}catch(e){}}"
                + "var v=document.querySelector('video');"
                + "if(!v){return 'N';}"
                + "try{v.muted=false;v.volume=1;}catch(e){}"
                // 维持倍速：播放器换清晰度/跳转会把速率重置，所以每次都补一下
                + "try{if(v.playbackRate!==" + PLAYBACK_RATE + "){v.playbackRate=" + PLAYBACK_RATE + ";}}catch(e){}"
                // 播完了就从头再来，保证一直响到自动停止
                + "if(v.ended){try{v.currentTime=0;v.play();}catch(e){}}"
                + "if(v.paused){try{v.play();}catch(e){}}"
                + "return v.paused?'P':'Y';"
                + "}catch(e){return 'E';}})()";
        try {
            web.evaluateJavascript(js, value -> {
                if (value != null && value.contains("Y")) {
                    onPlaying();
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private void onPlaying() {
        if (playing) {
            return;
        }
        playing = true;
        handler.removeCallbacks(attemptTimer);
        handler.removeCallbacks(fallbackTimer);
        stopFallback();
        tvInfo.setText(title + " · " + PLAYBACK_RATE + "x");
    }

    private void raiseVolume() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) {
            return;
        }
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC,
                    am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0);
            am.setStreamVolume(AudioManager.STREAM_ALARM,
                    am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
        } catch (Throwable ignored) {
        }
    }

    private void startFallback() {
        if (playing || fallback != null) {
            return;
        }
        try {
            Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (u == null) {
                u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            }
            fallback = RingtoneManager.getRingtone(this, u);
            if (fallback == null) {
                return;
            }
            if (Build.VERSION.SDK_INT >= 21) {
                fallback.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
            }
            if (Build.VERSION.SDK_INT >= 28) {
                fallback.setLooping(true);
            }
            fallback.play();
            tvInfo.setText("备用铃声 · " + title);
        } catch (Throwable ignored) {
        }
    }

    private void stopFallback() {
        if (fallback != null) {
            try {
                fallback.stop();
            } catch (Throwable ignored) {
            }
            fallback = null;
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        stopFallback();
        try {
            if (web != null) {
                web.loadUrl("about:blank");
                web.destroy();
                web = null;
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
