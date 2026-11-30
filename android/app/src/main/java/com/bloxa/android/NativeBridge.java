package com.bloxa.android;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The single doorway into the C++ core (android/native). Java never talks to Supabase itself:
 * every operation is {@code call(op, args)} -> C++ App::dispatch -> {"ok":..,"data"|"error":..}.
 * Calls run on a background executor; callbacks are delivered on the main thread.
 */
public final class NativeBridge {
    static { System.loadLibrary("bloxa"); }

    private NativeBridge() {}

    private static native String init(String supabaseUrl, String publishableKey, String dataDir);
    private static native byte[] call(String op, byte[] argsJson);

    private static final ExecutorService IO = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "bloxa-native");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Mirrors shared/contracts/common/error.schema.json. */
    public static final class BloxaError extends Exception {
        public final String code;
        public BloxaError(String code, String message) { super(message); this.code = code; }
        public boolean isOffline() { return "NETWORK_ERROR".equals(code); }
    }

    public interface Callback<T> {
        void ok(T data);
        void error(BloxaError e);
    }

    /** @return null on success, otherwise the configuration error message. */
    public static String initialize(String url, String key, String dataDir) {
        try {
            JSONObject r = new JSONObject(init(url, key, dataDir));
            return r.optBoolean("ok") ? null : r.getJSONObject("error").optString("message");
        } catch (JSONException e) {
            return "Invalid native response";
        }
    }

    /** Synchronous call — only from background threads. Returns the "data" member (JSONObject, JSONArray, Boolean, Number, String or NULL). */
    public static Object callSync(String op, JSONObject args) throws BloxaError {
        byte[] raw = call(op, (args == null ? new JSONObject() : args).toString().getBytes(StandardCharsets.UTF_8));
        try {
            JSONObject r = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            if (r.optBoolean("ok")) return r.opt("data");
            JSONObject err = r.getJSONObject("error");
            throw new BloxaError(err.optString("code", "UNKNOWN"), err.optString("message", "Something went wrong."));
        } catch (JSONException e) {
            throw new BloxaError("UNKNOWN", "Something went wrong.");
        }
    }

    /** Asynchronous call; result delivered on the main thread. */
    @SuppressWarnings("unchecked")
    public static <T> void call(String op, JSONObject args, Callback<T> cb) {
        IO.execute(() -> {
            try {
                Object data = callSync(op, args);
                MAIN.post(() -> cb.ok((T) data));
            } catch (BloxaError e) {
                MAIN.post(() -> cb.error(e));
            } catch (ClassCastException e) {
                MAIN.post(() -> cb.error(new BloxaError("UNKNOWN", "Unexpected response shape for " + op)));
            }
        });
    }

    public static JSONObject args(Object... kv) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < kv.length; i += 2) o.put((String) kv[i], kv[i + 1] == null ? JSONObject.NULL : kv[i + 1]);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
        return o;
    }
}
