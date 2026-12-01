package com.bloxa.android.ui;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

/**
 * Full-screen BLOXA player (runtime bloxa-scene-v1) in a WebView (WebGL).
 *
 * The player files ship in the APK (assets/play, copied from web/play at build time) and are served from a
 * private origin via shouldInterceptRequest — nothing is loaded from the internet except the game package,
 * which is fetched from the short-lived signed URL the C++ core produced, size-capped and SHA-256 checked
 * against the approved version. Packages are data only; the player validates them again before loading.
 */
public final class PlayerActivity extends Activity {
    private static final String ORIGIN = "https://player.bloxa.invalid";
    private static final int MAX_PACKAGE = 50 * 1024 * 1024;
    private static final Map<String, String> TYPES = new HashMap<>();
    static {
        TYPES.put("html", "text/html"); TYPES.put("js", "text/javascript"); TYPES.put("css", "text/css");
        TYPES.put("json", "application/json"); TYPES.put("txt", "text/plain"); TYPES.put("png", "image/png");
    }

    private WebView web;
    private String gameId, packageUrl, sha256;

    public static void start(Context c, String gameId, String packageUrl, String sha256) {
        Intent i = new Intent(c, PlayerActivity.class);
        i.putExtra("game_id", gameId);
        i.putExtra("url", packageUrl);
        i.putExtra("sha256", sha256);
        c.startActivity(i);
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        gameId = getIntent().getStringExtra("game_id");
        packageUrl = getIntent().getStringExtra("url");
        sha256 = getIntent().getStringExtra("sha256");
        if (gameId == null || !gameId.matches("[0-9a-f-]{36}") || packageUrl == null || !packageUrl.startsWith("https://")) {
            finish();
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);           // the BLOXA player itself (bundled), never package content
        s.setDomStorageEnabled(true);           // player settings
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !request.getUrl().toString().startsWith(ORIGIN + "/");
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return serve(request.getUrl().toString());
            }
        });
        web.addJavascriptInterface(new Host(), "BloxaHost");
        setContentView(web);
        hideSystemBars();
        web.loadUrl(ORIGIN + "/play/index.html?pkg=games/" + gameId + ".bloxa");
    }

    /** Multiplayer: the bundled player asks for the signed-in session (only this game's page, private origin). */
    final class Host {
        @android.webkit.JavascriptInterface public String session() {
            try {
                Object r = com.bloxa.android.NativeBridge.callSync("auth.realtime", null);
                org.json.JSONObject o = (org.json.JSONObject) r;
                o.put("gameId", gameId);
                return o.toString();
            } catch (Exception e) {
                return "null";
            }
        }
    }

    private WebResourceResponse serve(String url) {
        if (!url.startsWith(ORIGIN + "/play/")) return deny();
        String rel = url.substring((ORIGIN + "/play/").length());
        int q = rel.indexOf('?');
        if (q >= 0) rel = rel.substring(0, q);
        int h = rel.indexOf('#');
        if (h >= 0) rel = rel.substring(0, h);
        if (rel.isEmpty()) rel = "index.html";
        if (rel.contains("..") || !rel.matches("[A-Za-z0-9_./-]{1,200}")) return deny();
        try {
            if (rel.equals("games/" + gameId + ".bloxa")) return response("application/octet-stream", downloadPackage());
            String ext = rel.substring(rel.lastIndexOf('.') + 1);
            try (InputStream in = getAssets().open("play/" + rel)) {
                return response(TYPES.getOrDefault(ext, "application/octet-stream"), readAll(in, 8 * 1024 * 1024));
            }
        } catch (IOException e) {
            WebResourceResponse r = new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
            r.setStatusCodeAndReasonPhrase(404, "Not Found");
            return r;
        }
    }

    private byte[] downloadPackage() throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(packageUrl).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setInstanceFollowRedirects(true);
        try {
            if (c.getResponseCode() >= 400) throw new IOException("HTTP " + c.getResponseCode());
            byte[] bytes;
            try (InputStream in = c.getInputStream()) { bytes = readAll(in, MAX_PACKAGE); }
            if (sha256 != null && !sha256.isEmpty() && !sha256.equals(sha256Hex(bytes))) throw new IOException("Package checksum mismatch");
            return bytes;
        } finally {
            c.disconnect();
        }
    }

    private static WebResourceResponse response(String type, byte[] body) {
        WebResourceResponse r = new WebResourceResponse(type, type.startsWith("text/") || type.endsWith("json") ? "utf-8" : null,
                new ByteArrayInputStream(body));
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        headers.put("X-Content-Type-Options", "nosniff");
        r.setResponseHeaders(headers);
        r.setStatusCodeAndReasonPhrase(200, "OK");
        return r;
    }

    private static WebResourceResponse deny() {
        WebResourceResponse r = new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        r.setStatusCodeAndReasonPhrase(403, "Forbidden");
        return r;
    }

    private static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new IOException("Too large");
        }
        return out.toByteArray();
    }

    private static String sha256Hex(byte[] data) throws IOException {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }
}
