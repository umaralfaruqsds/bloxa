package com.bloxa.android.ui;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.bloxa.android.NativeBridge;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * BLOXA Studio on tablets/phones: the bundled Studio (assets/studio) + player (assets/play) in a full-screen WebView
 * on a private origin. Nothing is loaded from the internet except the game's own package when editing (short-lived
 * signed URL from the C++ core, size-capped, SHA-256 checked). Uploads go through the C++ core with the signed-in
 * account via the small {@link Bridge} below — the page only ever hands over a .bloxa file it built itself.
 */
public final class StudioActivity extends Activity {
    private static final String ORIGIN = "https://studio.bloxa.invalid";
    private static final int MAX_PACKAGE = 50 * 1024 * 1024;
    private static final int REQ_SAVE = 41, REQ_OPEN = 42;
    private static final Map<String, String> TYPES = new HashMap<>();
    static {
        TYPES.put("html", "text/html"); TYPES.put("js", "text/javascript"); TYPES.put("css", "text/css");
        TYPES.put("json", "application/json"); TYPES.put("txt", "text/plain"); TYPES.put("png", "image/png");
        TYPES.put("bloxa", "application/octet-stream");
    }

    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "bloxa-studio"); t.setDaemon(true); return t; });
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView web;
    private String gameId, packageUrl, sha256;
    private byte[] pendingSave;
    private int pendingSaveReq;
    private ValueCallback<Uri[]> fileCallback;

    /** gameId/url/sha256 null = welcome screen; gameId + url = edit that game's newest package; gameId only = blank world for it. */
    public static void start(Context c, String gameId, String title, String packageUrl, String sha256) {
        Intent i = new Intent(c, StudioActivity.class);
        i.putExtra("game_id", gameId);
        i.putExtra("title", title);
        i.putExtra("url", packageUrl);
        i.putExtra("sha256", sha256);
        c.startActivity(i);
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        gameId = getIntent().getStringExtra("game_id");
        if (gameId != null && !gameId.matches("[0-9a-f-]{36}")) gameId = null;
        packageUrl = getIntent().getStringExtra("url");
        if (packageUrl != null && !packageUrl.startsWith("https://")) packageUrl = null;
        sha256 = getIntent().getStringExtra("sha256");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#0A0B0F"));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);           // BLOXA Studio itself (bundled), never package content
        s.setDomStorageEnabled(true);           // autosave
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportZoom(false);
        web.addJavascriptInterface(new Bridge(), "BloxaAndroid");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !request.getUrl().toString().startsWith(ORIGIN + "/");
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return serve(request.getUrl().toString());
            }
        });
        web.setWebChromeClient(new WebChromeClient() {   // enables prompt()/confirm() and the file picker
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                try { startActivityForResult(pick, REQ_OPEN); } catch (Exception e) { fileCallback = null; return false; }
                return true;
            }
        });
        setContentView(web);
        String q;
        if (gameId != null && packageUrl != null) q = "?pkg=games/" + gameId + ".bloxa&game=" + gameId;
        else if (gameId != null) q = "?new=1&game=" + gameId + "&name=" + Uri.encode(getIntent().getStringExtra("title") == null ? "" : getIntent().getStringExtra("title"));
        else q = "";
        web.loadUrl(ORIGIN + "/studio/index.html" + q);
    }

    // ---- local file server --------------------------------------------------------------------
    private WebResourceResponse serve(String url) {
        if (!url.startsWith(ORIGIN + "/")) return status(403);
        String rel = url.substring(ORIGIN.length() + 1);
        int cut = rel.indexOf('?'); if (cut >= 0) rel = rel.substring(0, cut);
        cut = rel.indexOf('#'); if (cut >= 0) rel = rel.substring(0, cut);
        if (rel.contains("..") || !rel.matches("[A-Za-z0-9_./-]{1,200}")) return status(403);
        if (!rel.startsWith("studio/") && !rel.startsWith("play/")) return status(404);
        if (rel.endsWith("/")) rel += "index.html";
        try {
            if (gameId != null && packageUrl != null && rel.equals("studio/games/" + gameId + ".bloxa")) return ok("application/octet-stream", download());
            String ext = rel.substring(rel.lastIndexOf('.') + 1);
            try (InputStream in = getAssets().open(rel)) {
                return ok(TYPES.containsKey(ext) ? TYPES.get(ext) : "application/octet-stream", readAll(in, 16 * 1024 * 1024));
            }
        } catch (IOException e) {
            return status(404);
        }
    }

    private byte[] download() throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(packageUrl).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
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

    private static WebResourceResponse ok(String type, byte[] body) {
        WebResourceResponse r = new WebResourceResponse(type, type.startsWith("text/") || type.endsWith("json") ? "utf-8" : null, new ByteArrayInputStream(body));
        Map<String, String> h = new HashMap<>();
        h.put("Cache-Control", "no-store");
        h.put("X-Content-Type-Options", "nosniff");
        r.setResponseHeaders(h);
        r.setStatusCodeAndReasonPhrase(200, "OK");
        return r;
    }

    private static WebResourceResponse status(int code) {
        WebResourceResponse r = new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        r.setStatusCodeAndReasonPhrase(code, code == 403 ? "Forbidden" : "Not Found");
        return r;
    }

    // ---- bridge for BLOXA Studio (upload / save) -----------------------------------------------------
    final class Bridge {
        @JavascriptInterface public boolean signedIn() {
            try {
                Object st = NativeBridge.callSync("auth.state", null);
                return st instanceof JSONObject && ((JSONObject) st).optBoolean("signed_in");
            } catch (NativeBridge.BloxaError e) { return false; }
        }

        /** Uploads a .bloxa built by Studio; replies with window.__bloxaNative(id, {ok, gameId, version} | {ok:false, message}). */
        @JavascriptInterface public void upload(int id, String packageB64, String title, String description, String game) {
            io.execute(() -> {
                JSONObject res = new JSONObject();
                try {
                    byte[] zip = Base64.decode(packageB64, Base64.URL_SAFE | Base64.NO_WRAP);
                    if (zip.length == 0 || zip.length > MAX_PACKAGE) throw new IOException("Paket harus 1 byte sampai 50 MB.");
                    JSONObject manifest = readManifest(zip);
                    JSONObject args = NativeBridge.args("game_id", game != null && game.matches("[0-9a-f-]{36}") ? game : "",
                            "title", title == null ? "" : title, "description", description == null ? "" : description,
                            "package_b64", Base64.encodeToString(zip, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING),
                            "sha256", sha256Hex(zip), "manifest", manifest);
                    Object r = NativeBridge.callSync("dev.publish_package", args);
                    JSONObject o = (JSONObject) r;
                    res.put("ok", true).put("gameId", o.optString("gameId")).put("version", o.optString("version"));
                } catch (NativeBridge.BloxaError e) {
                    put(res, e.getMessage());
                } catch (Exception e) {
                    put(res, e.getMessage() == null ? "Unggah gagal." : e.getMessage());
                }
                reply(id, res);
            });
        }

        /** BLOXA Studio AI helper; replies with window.__bloxaNative(id, {ok, message, objects, remaining} | {ok:false, message}). */
        @JavascriptInterface public void ai(int id, String prompt) {
            io.execute(() -> {
                JSONObject res = new JSONObject();
                try {
                    Object r = NativeBridge.callSync("studio.ai", NativeBridge.args("prompt", prompt == null ? "" : prompt));
                    JSONObject o = (JSONObject) r;
                    res.put("ok", true).put("message", o.optString("message")).put("objects", o.optJSONArray("objects"))
                            .put("remaining", o.opt("remaining"));
                } catch (NativeBridge.BloxaError e) {
                    put(res, e.getMessage());
                } catch (Exception e) {
                    put(res, "AI gagal.");
                }
                reply(id, res);
            });
        }

        /** Lets the user choose where to save the .bloxa (no storage permission needed). */
        @JavascriptInterface public void saveFile(int id, String packageB64, String fileName) {
            byte[] bytes = Base64.decode(packageB64, Base64.URL_SAFE | Base64.NO_WRAP);
            String name = fileName != null && fileName.matches("[A-Za-z0-9 _.-]{1,60}\\.bloxa") ? fileName : "game.bloxa";
            main.post(() -> {
                pendingSave = bytes;
                pendingSaveReq = id;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/zip").putExtra(Intent.EXTRA_TITLE, name);
                try { startActivityForResult(i, REQ_SAVE); } catch (Exception e) { reply(id, fail("Tidak bisa membuka pemilih file.")); }
            });
        }
    }

    private static void put(JSONObject o, String message) {
        try { o.put("ok", false).put("message", message); } catch (Exception ignored) { /* never */ }
    }
    private static JSONObject fail(String message) { JSONObject o = new JSONObject(); put(o, message); return o; }

    private void reply(int id, JSONObject res) {
        main.post(() -> { if (web != null) web.evaluateJavascript("window.__bloxaNative && window.__bloxaNative(" + id + "," + res + ")", null); });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OPEN) {
            Uri[] result = resultCode == RESULT_OK && data != null && data.getData() != null ? new Uri[]{data.getData()} : null;
            if (fileCallback != null) fileCallback.onReceiveValue(result);
            fileCallback = null;
        } else if (requestCode == REQ_SAVE) {
            byte[] bytes = pendingSave;
            int id = pendingSaveReq;
            pendingSave = null;
            if (resultCode != RESULT_OK || data == null || data.getData() == null || bytes == null) { reply(id, fail("Penyimpanan dibatalkan.")); return; }
            Uri uri = data.getData();
            io.execute(() -> {
                JSONObject res = new JSONObject();
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IOException("Tidak bisa menulis file.");
                    out.write(bytes);
                    res.put("ok", true);
                } catch (Exception e) {
                    put(res, e.getMessage() == null ? "Gagal menyimpan." : e.getMessage());
                }
                reply(id, res);
            });
        }
    }

    // ---- helpers ------------------------------------------------------------------------------
    static JSONObject readManifest(byte[] zip) throws IOException {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                String n = e.getName();
                if (n.startsWith("/") || n.contains("..") || n.contains("\\")) throw new IOException("Paket berisi jalur yang tidak aman.");
                if ("manifest.json".equals(n)) {
                    byte[] b = readAll(in, 64 * 1024);
                    JSONObject m = new JSONObject(new String(b, StandardCharsets.UTF_8));
                    if (m.has("scripts")) throw new IOException("Script tidak diizinkan.");
                    return m;
                }
            }
        } catch (org.json.JSONException ex) {
            throw new IOException("manifest.json tidak valid.");
        }
        throw new IOException("manifest.json tidak ada.");
    }

    private static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new IOException("Terlalu besar.");
        }
        return out.toByteArray();
    }

    static String sha256Hex(byte[] data) throws IOException {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    @Override
    public void onBackPressed() {
        new AlertDialog.Builder(this)
                .setTitle("Keluar dari BLOXA Studio?")
                .setMessage("Proyekmu tersimpan otomatis dan bisa dilanjutkan nanti.")
                .setPositiveButton("Keluar", (d, w) -> finish())
                .setNegativeButton("Batal", null)
                .show();
    }

    @Override protected void onPause() { super.onPause(); if (web != null) web.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }
    @Override protected void onDestroy() { if (web != null) { web.destroy(); web = null; } io.shutdownNow(); super.onDestroy(); }
}
