package com.greg.screen;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.net.http.SslCertificate;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.speech.tts.TextToSpeech;
import android.util.Base64;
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
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Locale;

/**
 * One full-screen page: the wall, from Sentinel, on a tablet too old for the kiosk app.
 * It never sleeps while plugged in, starts by itself, and keeps trying until the wall answers.
 */
public class ScreenActivity extends Activity {
    static final String PAGE = "https://192.168.1.207:9443/room.html?room";
    static final String ALONE = "alone";
    /** Lilly's play tablet: her page lives on the tablet itself (pushed over ADB), so it plays with no Wi-Fi. */
    static final String LOCAL_ROOM = "lilly";
    static final String LOCAL_PAGE = "file:///sdcard/lilly/index.html";
    /** Same grown-up PIN as the kiosk app on the kids' phones. */
    private static final String GROWN_UP_PIN = "4281";
    private static final long RETRY_MS = 15000;

    private final Handler handler = new Handler();
    private WebView web;
    private TextToSpeech voice;
    private boolean failed;
    private boolean alone;
    private final Runnable load = new Runnable() {
        @Override public void run() { failed = false; web.getSettings().setAllowFileAccess(local()); web.loadUrl(page()); }
    };

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        registerReceiver(power, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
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
        take(getIntent());
        load.run();
    }

    /** Whose room this is, told once over ADB: am start -n com.greg.screen/.ScreenActivity --es room dads_room */
    private boolean take(Intent intent) {
        String room = intent.getStringExtra("room");
        if (room == null || !room.matches("[a-z_]{1,24}")) return false;
        getSharedPreferences("wall", MODE_PRIVATE).edit().putString("room", room).apply();
        return true;
    }

    /** Lilly carries her tablet around: on battery her screen sleeps like any tablet; the wall always stays awake. */
    private final android.content.BroadcastReceiver power = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) {
            boolean plugged = i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0;
            if (!local() || plugged) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    };

    private String room() { return getSharedPreferences("wall", MODE_PRIVATE).getString("room", ""); }
    private boolean local() { return LOCAL_ROOM.equals(room()); }

    private String page() {
        if (local()) return LOCAL_PAGE;
        String room = room();
        return room.isEmpty() ? PAGE : PAGE + "=" + room;
    }

    // The way back is only needed while something else is on the screen.
    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        WayBack.hide(this);
        // Somebody came back: wake the wall on its home page. Left alone: the page has already put itself to rest
        // on its photos behind the app, and going home would count as a touch and end that.
        if (!alone) web.evaluateJavascript("['night','frame'].forEach(function(id){var e=document.getElementById(id);if(e&&e.classList.contains('on'))e.click()});window.gregHome&&window.gregHome()", null);
        alone = false;
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); alone = intent.getBooleanExtra(ALONE, false); if (take(intent)) load.run(); }
    @Override protected void onStop() { super.onStop(); web.onPause(); if (((android.os.PowerManager) getSystemService(POWER_SERVICE)).isInteractive()) WayBack.show(this); }
    @Override protected void onDestroy() { try { unregisterReceiver(power); } catch (Exception e) { } if (voice != null) voice.shutdown(); super.onDestroy(); }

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
        /** The grown-up way out of Lilly's page: the right PIN opens the tablet's settings; the round button comes back. */
        @JavascriptInterface
        public boolean adminExit(String pin) {
            if (!GROWN_UP_PIN.equals(pin)) return false;
            LillyGuard.unlock(ScreenActivity.this); // ten minutes for the grown-up
            open(new Intent(android.provider.Settings.ACTION_SETTINGS));
            return true;
        }

        @JavascriptInterface
        public boolean hasApp(String pkg) { return getPackageManager().getLaunchIntentForPackage(pkg) != null; }

        /** Opens an app here; one that is not here yet opens its page in Amazon's store. */
        @JavascriptInterface
        public void launchApp(String pkg) {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            open(i != null ? i : new Intent(Intent.ACTION_VIEW, Uri.parse("amzn://apps/android?p=" + pkg)));
        }

        @JavascriptInterface
        public void launchUrl(String url) {
            if (url.startsWith("https://")) open(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        }

        private void open(Intent i) {
            try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (ActivityNotFoundException e) { android.util.Log.w("greg-screen", "nothing opens " + i); }
        }

        @JavascriptInterface
        public String getAppIcon(String pkg) {
            try {
                Drawable d = getPackageManager().getApplicationIcon(pkg);
                Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, 96, 96);
                d.draw(new Canvas(b));
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.PNG, 90, out);
                return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
            } catch (Exception e) { return ""; }
        }

        /** Only ever in answer to a touch: an animal's name, a story read aloud. */
        @JavascriptInterface
        public void speak(final String text) {
            handler.post(new Runnable() {
                @Override public void run() {
                    if (voice != null) { voice.speak(text, TextToSpeech.QUEUE_FLUSH, null, "wall"); return; }
                    voice = new TextToSpeech(ScreenActivity.this, new TextToSpeech.OnInitListener() {
                        @Override public void onInit(int status) {
                            if (status != TextToSpeech.SUCCESS || voice == null) return;
                            voice.setLanguage(Locale.US);
                            voice.speak(text, TextToSpeech.QUEUE_FLUSH, null, "wall");
                        }
                    });
                }
            });
        }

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
            if (local()) return !url.startsWith("file:///sdcard/lilly/"); // nothing leads off her page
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
