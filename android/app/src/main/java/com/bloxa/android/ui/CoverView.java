package com.bloxa.android.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Game artwork at a fixed aspect ratio. Shows the developer's thumbnail (downloaded off the main thread, LRU-cached)
 * or an original procedural cover — the SAME algorithm and seed as Desktop's com.bloxa.ui.Covers, so a game's
 * generated art is identical on both platforms.
 */
final class CoverView extends View {
    private static final double[] HUES = {255, 232, 190, 172, 300, 38};
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(16 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private static final ExecutorService IO = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final float ratio;
    private final float radius;
    private long seed;
    private String title;
    private boolean showInitial = true;
    private Bitmap image;
    private String imageUrl;
    private Bitmap generated; // procedural art rendered once per size/seed, not per frame

    CoverView(Context c, float aspectRatio, float radiusDp) {
        super(c);
        this.ratio = aspectRatio;
        this.radius = Ui.dp(c, radiusDp);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setGame(String id, String title, String thumbnailUrl, boolean initial) {
        UUID u;
        try {
            u = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            u = UUID.nameUUIDFromBytes(id.getBytes());
        }
        this.seed = u.getMostSignificantBits() ^ u.getLeastSignificantBits();
        this.title = title;
        this.showInitial = initial;
        this.generated = null;
        this.image = null;
        this.imageUrl = thumbnailUrl;
        if (thumbnailUrl != null && !thumbnailUrl.isEmpty() && thumbnailUrl.startsWith("https://")) {
            Bitmap hit = CACHE.get(thumbnailUrl);
            if (hit != null) image = hit;
            else load(thumbnailUrl);
        }
        invalidate();
    }

    private void load(String url) {
        IO.execute(() -> {
            Bitmap b = null;
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                try (InputStream in = conn.getInputStream()) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    b = BitmapFactory.decodeStream(in, null, o);
                }
            } catch (Exception ignored) {
                // keep the procedural cover
            }
            Bitmap result = b;
            if (result != null) CACHE.put(url, result);
            MAIN.post(() -> { if (url.equals(imageUrl) && result != null) { image = result; invalidate(); } });
        });
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        setMeasuredDimension(w, Math.round(w / ratio));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        clip.reset();
        clip.addRoundRect(new RectF(0, 0, w, h), radius, radius, Path.Direction.CW);
        generated = null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        canvas.save();
        canvas.clipPath(clip);
        if (image != null) {
            float s = Math.max(w / (float) image.getWidth(), h / (float) image.getHeight());
            canvas.translate((w - image.getWidth() * s) / 2f, (h - image.getHeight() * s) / 2f);
            canvas.scale(s, s);
            canvas.drawBitmap(image, 0, 0, paint);
        } else {
            if (generated == null) {
                generated = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                procedural(new Canvas(generated), w, h);
            }
            canvas.drawBitmap(generated, 0, 0, null);
        }
        canvas.restore();
    }

    private static int hsb(double hue, double sat, double bri, double alpha) {
        float[] hsv = {(float) (((hue % 360) + 360) % 360), (float) Math.min(1, sat), (float) Math.min(1, bri)};
        return Color.HSVToColor((int) Math.round(Math.min(1, alpha) * 255), hsv);
    }

    /** JavaFX Color.brighter()/darker() equivalents (brightness ÷/× 0.7) so covers match Desktop. */
    private static int shade(int color, double factor) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] = (float) Math.min(1, hsv[2] * factor);
        return Color.HSVToColor(Color.alpha(color), hsv);
    }

    private void procedural(Canvas g, int w, int h) {
        Random rnd = new Random(seed);
        double hue = HUES[(int) Math.floorMod(seed, (long) HUES.length)] + rnd.nextInt(16) - 8;
        int deep = hsb(hue, 0.70, 0.22, 1), mid = hsb(hue + 18, 0.65, 0.45, 1);
        paint.setShader(new LinearGradient(0, 0, w, h, mid, deep, Shader.TileMode.CLAMP));
        g.drawRect(0, 0, w, h, paint);
        paint.setShader(null);

        double unit = Math.max(14 * getResources().getDisplayMetrics().density / 1.5, h / 6.5);
        int cols = (int) (w / unit) + 3, rows = (int) (h / (unit * 0.5)) + 3;
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                if (rnd.nextDouble() > 0.16) continue;
                double cx = col * unit + (row % 2 == 0 ? 0 : unit / 2);
                double cy = row * unit * 0.5;
                double size = unit * (0.35 + rnd.nextDouble() * 0.5);
                double alpha = 0.18 + rnd.nextDouble() * 0.45;
                block(g, cx, cy, size, hsb(hue + rnd.nextInt(40) - 20, 0.45, 0.95, alpha));
            }
        }
        block(g, w * (0.62 + rnd.nextDouble() * 0.2), h * (0.35 + rnd.nextDouble() * 0.2), h * 0.32, hsb(hue - 20, 0.35, 1.0, 0.9));

        paint.setShader(new LinearGradient(0, h * 0.45f, 0, h, Color.TRANSPARENT, Color.argb(140, 0, 0, 0), Shader.TileMode.CLAMP));
        g.drawRect(0, 0, w, h, paint);
        paint.setShader(null);

        if (showInitial && title != null && !title.trim().isEmpty()) {
            paint.setColor(Color.argb(230, 255, 255, 255));
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            paint.setTextSize(h * 0.34f);
            g.drawText(title.trim().substring(0, 1).toUpperCase(Locale.ROOT), w * 0.08f, h * 0.88f, paint);
        }
    }

    private void block(Canvas g, double cx, double cy, double s, int base) {
        float hw = (float) (s * 0.87), hh = (float) (s * 0.5), x = (float) cx, y = (float) cy, fs = (float) s;
        poly(g, shade(base, 1 / 0.7), x, y - hh, x + hw, y, x, y + hh, x - hw, y);
        poly(g, base, x - hw, y, x, y + hh, x, y + hh + fs, x - hw, y + fs);
        poly(g, shade(base, 0.7), x + hw, y, x + hw, y + fs, x, y + hh + fs, x, y + hh);
    }

    private final Path poly = new Path();

    private void poly(Canvas g, int color, float... p) {
        poly.reset();
        poly.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) poly.lineTo(p[i], p[i + 1]);
        poly.close();
        paint.setColor(color);
        g.drawPath(poly, paint);
    }
}
