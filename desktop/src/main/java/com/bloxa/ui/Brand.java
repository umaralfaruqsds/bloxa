package com.bloxa.ui;

import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Paint;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Polygon;

/**
 * The BLOXA mark: an isometric block with a smaller block lifting off its corner ("blocks that build").
 * Original vector artwork on a 24-unit grid; the Android launcher icon (res/drawable/ic_launcher_foreground.xml)
 * and in-app mark (res/drawable/ic_bloxa_mark.xml) use the same geometry.
 */
public final class Brand {
    private Brand() {}

    static final double[] TOP = {11, 6, 19, 10.5, 11, 15, 3, 10.5};
    static final double[] LEFT = {3, 10.5, 11, 15, 11, 23, 3, 18.5};
    static final double[] RIGHT = {19, 10.5, 19, 18.5, 11, 23, 11, 15};
    static final double[] S_TOP = {18, 1, 22, 3.25, 18, 5.5, 14, 3.25};
    static final double[] S_LEFT = {14, 3.25, 18, 5.5, 18, 9.5, 14, 7.25};
    static final double[] S_RIGHT = {22, 3.25, 22, 7.25, 18, 9.5, 18, 5.5};

    public static Node mark(double size) {
        Paint top = new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#A996FF")), new Stop(1, Color.web("#22D3EE")));
        Group g = new Group(
                poly(TOP, top), poly(LEFT, Color.web("#7B61FF")), poly(RIGHT, Color.web("#5536E0")),
                poly(S_TOP, Color.web("#7BE7F7")), poly(S_LEFT, Color.web("#22D3EE")), poly(S_RIGHT, Color.web("#0EA5C4")));
        double s = size / 24.0;
        g.setScaleX(s);
        g.setScaleY(s);
        StackPane box = new StackPane(g);
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        return box;
    }

    private static Polygon poly(double[] pts, Paint fill) {
        Polygon p = new Polygon(pts);
        p.setFill(fill);
        return p;
    }

    /** Mark + "BLOXA" wordmark. */
    public static HBox lockup(double markSize, boolean large) {
        var word = Fx.label("BLOXA", "wordmark");
        if (large) word.getStyleClass().add("large");
        HBox h = new HBox(large ? 14 : 10, mark(markSize), word);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }
}
