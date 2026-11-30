package com.bloxa.android.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Paints avatar draw commands produced by the C++ renderer (op "avatar.render"), which interprets the shared
 * avatar-render-spec.json. This view contains no avatar logic — it only rasterizes resolved primitives.
 */
final class AvatarView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private JSONObject render;

    AvatarView(Context c) { super(c); }

    void setRender(JSONObject render) {
        this.render = render;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int height = MeasureSpec.getSize(h);
        if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) height = Ui.dp(getContext(), 260);
        setMeasuredDimension(Math.round(height * 64f / 104f), height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (render == null) return;
        JSONArray vb = render.optJSONArray("view_box");
        JSONArray cmds = render.optJSONArray("commands");
        if (vb == null || cmds == null) return;
        float s = Math.min(getWidth() / (float) vb.optDouble(2), getHeight() / (float) vb.optDouble(3));
        canvas.save();
        canvas.scale(s, s);
        canvas.translate((float) -vb.optDouble(0), (float) -vb.optDouble(1));
        for (int i = 0; i < cmds.length(); i++) {
            JSONObject c = cmds.optJSONObject(i);
            paint.setColor(Color.parseColor(c.optString("fill", "#CBD5E1")));
            String type = c.optString("type");
            if ("polygon".equals(type)) {
                JSONArray pts = c.optJSONArray("points");
                Path p = new Path();
                for (int k = 0; pts != null && k + 1 < pts.length(); k += 2) {
                    if (k == 0) p.moveTo((float) pts.optDouble(k), (float) pts.optDouble(k + 1));
                    else p.lineTo((float) pts.optDouble(k), (float) pts.optDouble(k + 1));
                }
                p.close();
                canvas.drawPath(p, paint);
            } else {
                float x = (float) c.optDouble("x"), y = (float) c.optDouble("y");
                float w = (float) c.optDouble("w"), h = (float) c.optDouble("h");
                if ("ellipse".equals(type)) canvas.drawOval(x, y, x + w, y + h, paint);
                else canvas.drawRect(x, y, x + w, y + h, paint);
            }
        }
        canvas.restore();
    }
}
