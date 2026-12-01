package com.bloxa.ui;

import com.bloxa.models.Games;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.util.Locale;
import java.util.Random;

/**
 * Game artwork. Uses the developer's uploaded thumbnail when present (loaded async, cached); otherwise paints an
 * original procedural cover — an isometric block field seeded by the game id — so every game has distinct,
 * on-brand art without any third-party assets. Covers are deterministic: same game, same art, on every device.
 */
public final class Covers {
    private Covers() {}

    /** Artwork node of exactly w×h with rounded corners (radius r; pass r for top-only rounding via clipTopOnly). */
    public static Node of(Games.Game g, double w, double h, double r, boolean topOnly) { return of(g, w, h, r, topOnly, true); }

    /** @param initial paint the title initial on generated covers (off when text is overlaid on the art) */
    public static Node of(Games.Game g, double w, double h, double r, boolean topOnly, boolean initial) {
        Node art;
        if (g.thumbnailUrl() != null && !g.thumbnailUrl().isBlank()) {
            ImageView iv = new ImageView(Fx.image(g.thumbnailUrl(), w * 1.5, h * 1.5));
            iv.setFitWidth(w);
            iv.setFitHeight(h);
            iv.setPreserveRatio(false);
            // procedural cover sits underneath while the image loads (and if it fails)
            art = new StackPane(procedural(g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits(), initial ? g.title() : null, w, h), iv);
        } else {
            art = procedural(g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits(), initial ? g.title() : null, w, h);
        }
        StackPane box = new StackPane(art);
        box.setMinSize(w, h);
        box.setPrefSize(w, h);
        box.setMaxSize(w, h);
        Rectangle clip = new Rectangle(w, topOnly ? h + r : h);
        clip.setArcWidth(r * 2);
        clip.setArcHeight(r * 2);
        box.setClip(clip);
        return box;
    }

    /** Hue families kept within the BLOXA palette neighbourhood (violet, indigo, cyan, teal, magenta, amber). */
    private static final double[] HUES = {255, 232, 190, 172, 300, 38};

    public static Canvas procedural(long seed, String title, double w, double h) {
        Canvas c = new Canvas(w, h);
        GraphicsContext g = c.getGraphicsContext2D();
        Random rnd = new Random(seed);
        double hue = HUES[Math.floorMod(seed, HUES.length)] + rnd.nextInt(16) - 8;
        Color deep = Color.hsb(hue, 0.70, 0.22);
        Color mid = Color.hsb(hue + 18, 0.65, 0.45);
        g.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE, new Stop(0, mid), new Stop(1, deep)));
        g.fillRect(0, 0, w, h);

        // isometric block field
        double unit = Math.max(14, h / 6.5);
        int cols = (int) (w / unit) + 3;
        int rows = (int) (h / (unit * 0.5)) + 3;
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                if (rnd.nextDouble() > 0.16) continue;
                double cx = col * unit + (row % 2 == 0 ? 0 : unit / 2);
                double cy = row * unit * 0.5;
                double size = unit * (0.35 + rnd.nextDouble() * 0.5);
                double alpha = 0.18 + rnd.nextDouble() * 0.45;
                block(g, cx, cy, size, Color.hsb(hue + rnd.nextInt(40) - 20, 0.45, 0.95, alpha));
            }
        }
        // one hero block
        block(g, w * (0.62 + rnd.nextDouble() * 0.2), h * (0.35 + rnd.nextDouble() * 0.2), h * 0.32, Color.hsb(hue - 20, 0.35, 1.0, 0.9));

        // vignette for legibility
        g.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0.45, Color.TRANSPARENT), new Stop(1, Color.color(0, 0, 0, 0.55))));
        g.fillRect(0, 0, w, h);

        if (title == null || title.isBlank()) return c;
        String initial = title.strip().substring(0, 1).toUpperCase(Locale.ROOT);
        g.setFill(Color.color(1, 1, 1, 0.9));
        g.setFont(Font.font("Segoe UI", FontWeight.BOLD, h * 0.34));
        g.fillText(initial, w * 0.08, h * 0.88);
        return c;
    }

    /** Isometric cube (top, left, right faces) centred at (cx, cy). */
    private static void block(GraphicsContext g, double cx, double cy, double s, Color base) {
        double hw = s * 0.87, hh = s * 0.5;
        g.setFill(base.brighter());
        g.fillPolygon(new double[] {cx, cx + hw, cx, cx - hw}, new double[] {cy - hh, cy, cy + hh, cy}, 4);
        g.setFill(base);
        g.fillPolygon(new double[] {cx - hw, cx, cx, cx - hw}, new double[] {cy, cy + hh, cy + hh + s, cy + s}, 4);
        g.setFill(base.darker());
        g.fillPolygon(new double[] {cx + hw, cx + hw, cx, cx}, new double[] {cy, cy + s, cy + hh + s, cy + hh}, 4);
    }
}
