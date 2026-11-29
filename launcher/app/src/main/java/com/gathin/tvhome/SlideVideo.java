package com.gathin.tvhome;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/**
 * tvhome fork (shelf_slides): a header slide's trailer, playing muted behind the title as the Apple TV app does.
 * One WebView over the slide art; it fades in only once the video is actually playing, so a slow or unreachable
 * trailer leaves the still art up. YouTube's embed is driven through its postMessage protocol (what its iframe API
 * does). The launcher's only network use.
 */
final class SlideVideo {
    private static final String TAG = "TvHomeSlides";
    /** Where the player says it is embedded: YouTube refuses an embed with no origin. */
    private static final String ORIGIN = "https://watchnow.local/";
    /** Not playing by then: give up and keep the still. */
    private static final long GIVE_UP_MS = 10000;

    interface Listener {
        void onPlaying();
        /** The trailer ended, failed or was given up on; wasPlaying says whether it had been showing. */
        void onDone(boolean wasPlaying);
    }

    private final Activity activity;
    private final FrameLayout root;
    private final int at;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView web;
    private boolean playing;
    private int generation;
    /** A trailer never started on this TV this time round (its network may refuse YouTube): stop trying. */
    private int failures;
    /** A trailer was asked for and has not started yet. */
    private boolean loading;

    SlideVideo(Activity activity, FrameLayout root, int at, Listener listener) {
        this.activity = activity;
        this.root = root;
        this.at = at;
        this.listener = listener;
    }

    boolean playing() {
        return playing;
    }

    /** Starts loading a trailer; false when there is none to try (the caller's show carries on as usual). */
    boolean play(String key) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{6,20}") || failures >= 3) {
            stop();
            return false;
        }
        // Not stop(): its fade ends by blanking and removing the view, which would land on this new trailer.
        generation++;
        main.removeCallbacksAndMessages(null);
        playing = false;
        int gen = generation;
        WebView w = webView();
        w.animate().cancel();
        w.setAlpha(0f);
        if (w.getParent() == null) {
            root.addView(w, Math.min(at, root.getChildCount()), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        w.loadDataWithBaseURL(ORIGIN, html(key), "text/html", "utf-8", null);
        loading = true;
        main.postDelayed(() -> {
            if (gen != generation || playing) return;
            failures++;
            loading = false;
            Log.d(TAG, "trailer gave up: " + key);
            stop();
            listener.onDone(false);
        }, GIVE_UP_MS);
        return true;
    }

    /** Fades the trailer out and leaves the still art. */
    void stop() {
        generation++;
        main.removeCallbacksAndMessages(null);
        playing = false;
        if (web == null) return;
        WebView w = web;
        int gen = generation;
        w.animate().cancel();
        w.animate().alpha(0f).setStartDelay(0).setDuration(300).withEndAction(() -> {
            if (gen != generation) return;   // a newer trailer has the view now
            w.loadUrl("about:blank");
            if (w.getParent() instanceof ViewGroup) ((ViewGroup) w.getParent()).removeView(w);
        }).start();
    }

    void destroy() {
        stop();
        if (web != null) {
            web.destroy();
            web = null;
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    private WebView webView() {
        if (web != null) return web;
        WebView w = new WebView(activity);
        w.setFocusable(false);
        w.setFocusableInTouchMode(false);
        w.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        w.setBackgroundColor(0);
        w.setVerticalScrollBarEnabled(false);
        w.setHorizontalScrollBarEnabled(false);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setDomStorageEnabled(true);
        w.setWebViewClient(new WebViewClient() {
            @Override public void onReceivedError(WebView v, android.webkit.WebResourceRequest r, android.webkit.WebResourceError e) {
                if (r.isForMainFrame()) Log.d(TAG, "trailer load error " + e.getErrorCode() + " " + e.getDescription());
            }
        });
        w.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage m) {
                Log.d(TAG, "trailer console: " + m.message());
                return true;
            }
        });
        w.addJavascriptInterface(new Object() {
            @JavascriptInterface public void playing() {
                main.post(() -> {
                    if (web == null || web.getParent() == null || playing) return;
                    playing = true;
                    loading = false;
                    failures = 0;
                    // A beat before showing it, so YouTube's opening title strip has gone.
                    web.animate().alpha(1f).setStartDelay(1200).setDuration(900).start();
                    listener.onPlaying();
                });
            }

            @JavascriptInterface public void ended() {
                main.post(() -> finish());
            }

            @JavascriptInterface public void failed(String code) {
                Log.d(TAG, "trailer error " + code);
                main.post(() -> finish());
            }
        }, "Card");
        web = w;
        return w;
    }

    private void finish() {
        boolean was = playing;
        stop();
        listener.onDone(was);
    }

    /** Fills the screen like the art (cropped a little, so YouTube's title strip falls off the top), 10 s in, past the studio cards. */
    private static String html(String key) {
        String origin = ORIGIN.substring(0, ORIGIN.length() - 1);
        String src = "https://www.youtube.com/embed/" + key + "?autoplay=1&mute=1&controls=0&disablekb=1&fs=0"
                + "&iv_load_policy=3&modestbranding=1&playsinline=1&rel=0&start=10&enablejsapi=1&widgetid=1&origin=" + origin;
        return "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:transparent;overflow:hidden}"
                + "iframe{position:absolute;border:0;pointer-events:none}</style></head><body>"
                + "<iframe id='f' allow='autoplay; encrypted-media' src='" + src + "'></iframe><script>"
                + "var f=document.getElementById('f'),heard=false,done=false,dur=0,rewound=false,over=false;"
                + "function fit(){var W=innerWidth,H=innerHeight,w=Math.max(W,H*16/9)*1.2,h=w*9/16;f.style.width=w+'px';"
                + "f.style.height=h+'px';f.style.left=(W-w)/2+'px';f.style.top=(H-h)/2+'px';}"
                + "fit();addEventListener('resize',fit);"
                + "function send(o){f.contentWindow.postMessage(JSON.stringify(o),'*');}"
                + "function hello(){if(heard)return;send({event:'listening',id:1,channel:'widget'});setTimeout(hello,400);}"
                + "f.onload=hello;"
                + "function state(s){if(s==1&&!done){done=true;send({event:'command',func:'mute',args:[]});Card.playing();}"
                + "if(s==0&&!over){over=true;Card.ended();}}"
                + "addEventListener('message',function(e){var d;try{d=JSON.parse(e.data)}catch(x){return}"
                + "if(d.event=='readyToListen'){send({event:'listening',id:1,channel:'widget'});return;}heard=true;"
                + "if(d.event=='onReady'){send({event:'command',func:'mute',args:[]});send({event:'command',func:'playVideo',args:[]});}"
                + "if(d.event=='onStateChange')state(d.info);"
                + "if(d.event=='infoDelivery'&&d.info&&d.info.playerState!==undefined)state(d.info.playerState);"
                // Short clip: from near its start rather than 10 s in. Any clip: done a few seconds before its end
                // (end cards), so it never runs out mid-slide.
                + "if(d.info&&d.info.duration>0)dur=d.info.duration;"
                + "if(dur&&dur<25&&!rewound){rewound=true;send({event:'command',func:'seekTo',args:[1,true]});}"
                + "if(d.event=='infoDelivery'&&d.info&&d.info.currentTime>0&&dur&&d.info.currentTime>dur-3&&!over){over=true;Card.ended();}"
                + "if(d.event=='onError')Card.failed(''+d.info);});"
                + "</script></body></html>";
    }
}
