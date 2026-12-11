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
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

/**
 * 盖在锁屏上的播放界面。
 * 用 WebView 直接加载 YouTube 嵌入播放器：不需要 YouTube App，也不需要 GMS，
 * 华为机型同样可用。视频拉不起来时自动退回系统闹钟铃声。
 */
public class PlayerActivity extends Activity {

    private static final long FALLBACK_DELAY_MS = 20_000L;
    private static final long AUTO_STOP_MS = 20 * 60 * 1000L;

    private WebView web;
    private TextView tvInfo;
    private Ringtone fallback;
    private boolean playing;
    private String title = "";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable fallbackTask;
    private Runnable loopTask;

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

        String videoId = getIntent().getStringExtra("videoId");
        String t = getIntent().getStringExtra("title");
        title = t == null ? "" : t;
        tvInfo.setText(title);

        raiseVolume();
        setupWebView(videoId);

        findViewById(R.id.btnStop).setOnClickListener(v -> finish());
        findViewById(R.id.btnVolume).setOnClickListener(v -> raiseVolume());

        fallbackTask = this::startFallback;
        handler.postDelayed(fallbackTask, FALLBACK_DELAY_MS);
        handler.postDelayed(this::finish, AUTO_STOP_MS);
    }

    private void setupWebView(String videoId) {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setAllowFileAccess(false);
        if (Build.VERSION.SDK_INT >= 21) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }
        web.setBackgroundColor(0xFF000000);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "AndroidBridge");
        web.loadDataWithBaseURL("https://www.youtube.com", buildHtml(videoId),
                "text/html", "UTF-8", null);
    }

    private String buildHtml(String videoId) {
        if (videoId == null || videoId.isEmpty()) {
            return "<!doctype html><html><head><meta name='viewport' "
                    + "content='width=device-width,initial-scale=1'></head>"
                    + "<body style='background:#000;color:#fff;font-family:sans-serif;padding:24px'>"
                    + "<h2>网络未就绪</h2><p>没能拿到最新视频，正在用备用闹钟铃声叫你。</p>"
                    + "<p>起床后检查一下 Clash 的“始终开启的 VPN”是否还在工作。</p>"
                    + "</body></html>";
        }
        return "<!doctype html><html><head>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}"
                + "#p{width:100%;height:100%}</style></head><body><div id='p'></div>"
                + "<script src='https://www.youtube.com/iframe_api'></script>"
                + "<script>"
                + "var player;"
                + "function sends(s){try{AndroidBridge.onState(s)}catch(e){}}"
                + "function onYouTubeIframeAPIReady(){player=new YT.Player('p',{videoId:'" + videoId + "',"
                + "playerVars:{autoplay:1,playsinline:1,controls:1,rel:0,modestbranding:1},"
                + "events:{"
                + "onReady:function(e){try{e.target.unMute();e.target.setVolume(100);e.target.playVideo();}catch(x){}sends(5);},"
                + "onStateChange:function(e){sends(e.data);"
                + "if(e.data===0){try{player.seekTo(0);player.playVideo();}catch(x){}}},"
                + "onError:function(e){sends(-100);}}"
                + "});"
                + "setInterval(function(){try{if(player&&player.getPlayerState)sends(player.getPlayerState())}catch(x){}},3000);"
                + "}"
                + "</script></body></html>";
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

    private void onPlayerState(final int state) {
        if (state == 1) {
            playing = true;
            if (fallbackTask != null) {
                handler.removeCallbacks(fallbackTask);
            }
            stopFallback();
            tvInfo.setText(title);
        } else if (state == -100 && !playing) {
            startFallback();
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

            if (Build.VERSION.SDK_INT < 28) {
                loopTask = new Runnable() {
                    @Override
                    public void run() {
                        if (!playing && fallback != null) {
                            try {
                                if (!fallback.isPlaying()) {
                                    fallback.play();
                                }
                            } catch (Throwable ignored) {
                            }
                            handler.postDelayed(this, 5000L);
                        }
                    }
                };
                handler.postDelayed(loopTask, 5000L);
            }
        } catch (Throwable ignored) {
        }
    }

    private void stopFallback() {
        if (loopTask != null) {
            handler.removeCallbacks(loopTask);
            loopTask = null;
        }
        if (fallback != null) {
            try {
                fallback.stop();
            } catch (Throwable ignored) {
            }
            fallback = null;
        }
    }

    public class Bridge {
        @JavascriptInterface
        public void onState(final int state) {
            runOnUiThread(() -> onPlayerState(state));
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
