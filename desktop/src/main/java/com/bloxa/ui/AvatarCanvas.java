package com.bloxa.ui;

import com.bloxa.features.avatar.AvatarRenderSpec;
import com.bloxa.models.Avatars;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

import java.util.List;

/** Paints avatar draw commands from the shared render spec (identical output to Android). */
public final class AvatarCanvas extends Canvas {
    public AvatarCanvas(double height) {
        super(height * 64.0 / 104.0, height);
    }

    public void render(List<Avatars.EquipmentEntry> equipment) {
        AvatarRenderSpec spec = AvatarRenderSpec.shared();
        double[] vb = spec.viewBox();
        GraphicsContext g = getGraphicsContext2D();
        g.clearRect(0, 0, getWidth(), getHeight());
        double s = Math.min(getWidth() / vb[2], getHeight() / vb[3]);
        g.save();
        g.scale(s, s);
        g.translate(-vb[0], -vb[1]);
        for (AvatarRenderSpec.DrawCommand c : spec.commands(equipment)) {
            g.setFill(Color.web(c.fill()));
            switch (c.type()) {
                case RECT -> g.fillRect(c.x(), c.y(), c.w(), c.h());
                case ELLIPSE -> g.fillOval(c.x(), c.y(), c.w(), c.h());
                case POLYGON -> {
                    int n = c.points().length / 2;
                    double[] xs = new double[n], ys = new double[n];
                    for (int i = 0; i < n; i++) { xs[i] = c.points()[2 * i]; ys[i] = c.points()[2 * i + 1]; }
                    g.fillPolygon(xs, ys, n);
                }
            }
        }
        g.restore();
    }
}
