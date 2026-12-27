package com.greg.screen;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.KeyguardManager;
import android.net.Uri;
import android.net.http.SslCertificate;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

/**
 * One full-screen page: the wall, from Sentinel, on a tablet too old for the kiosk app.
 * It never sleeps while plugged in, starts by itself, and keeps trying until the wall answers.
 */
public class ScreenActivity extends Activity {
    static final String PAGE = "https://192.168.1.207:9443/room.html?room";
    private static final long RETRY_MS = 15000;

    private final Handler handler = new Handler();
    private WebView web;
    private KeyguardManager.KeyguardLock swipe;
    private boolean failed;
    private final Runnable load = new Runnable() {
        @Override public void run() { failed = false; web.loadUrl(PAGE); }
    };

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        // Fire OS keeps its swipe screen over us after a restart whatever the window flags say.
        // This holds it off while we run; it does nothing to a tablet with a PIN.
        swipe = ((KeyguardManager) getSystemService(KEYGUARD_SERVICE)).newKeyguardLock("wall");
        swipe.disableKeyguard();
        web = new WebView(this);
        web.setBackgroundColor(0xFF000000);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setTextZoom(100);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        WebView.setWebContentsDebuggingEnabled(true); // reachable only by a computer this tablet has been told to trust
        web.addJavascriptInterface(new Bridge(), "Greg");
        web.setWebViewClient(new Client());
        load.run();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    /** Back belongs to the page: it closes what is open, and never leaves the wall. */
    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.gregBack&&window.gregBack()", null);
    }

    private final class Bridge {
        /** 100 is the tablet's own brightness; less dims this screen alone. */
        @JavascriptInterface
        public void screenLight(final int percent) {
            handler.post(new Runnable() {
                @Override public void run() {
                    WindowManager.LayoutParams p = getWindow().getAttributes();
                    float want = percent >= 100 ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : Math.max(0.01f, percent / 100f);
                    if (p.screenBrightness == want) return;
                    p.screenBrightness = want;
                    getWindow().setAttributes(p);
                }
            });
        }
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return !url.startsWith("https://" + Uri.parse(PAGE).getAuthority() + "/"); // nothing leads off the wall
        }

        // Called for the page itself up to Android 6, and never for its pictures.
        @Override
        public void onReceivedError(WebView view, int code, String description, String url) { again(); }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) again();
        }

        private void again() {
            if (failed) return;
            failed = true;
            web.loadData("<body style='background:#000;color:#8a939e;font:24px sans-serif;display:flex;align-items:center;justify-content:center;height:90vh'>Looking for the wall</body>", "text/html", "utf-8");
            handler.removeCallbacks(load);
            handler.postDelayed(load, RETRY_MS);
        }

        // Android 5 cannot be told about our home certificate authority, so check it here:
        // Sentinel only, untrusted being the only complaint, and really signed by our own.
        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler ssl, SslError error) {
            if (ours(error)) ssl.proceed(); else ssl.cancel();
        }

        private boolean ours(SslError error) {
            try {
                if (!Uri.parse(PAGE).getAuthority().equals(Uri.parse(error.getUrl()).getAuthority())) return false;
                if (error.hasError(SslError.SSL_IDMISMATCH) || error.hasError(SslError.SSL_EXPIRED)
                        || error.hasError(SslError.SSL_NOTYETVALID) || error.hasError(SslError.SSL_DATE_INVALID)) return false;
                CertificateFactory f = CertificateFactory.getInstance("X.509");
                byte[] shown = SslCertificate.saveState(error.getCertificate()).getByteArray("x509-certificate");
                X509Certificate site = (X509Certificate) f.generateCertificate(new ByteArrayInputStream(shown));
                X509Certificate home;
                try (InputStream in = getResources().openRawResource(R.raw.home_ca)) { home = (X509Certificate) f.generateCertificate(in); }
                site.checkValidity();
                site.verify(home.getPublicKey());
                return true;
            } catch (Exception e) {
                android.util.Log.w("greg-screen", "certificate refused: " + e);
                return false;
            }
        }
    }
}
