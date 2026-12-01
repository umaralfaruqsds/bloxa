package com.bloxa.ui;

import com.bloxa.models.Avatars;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Ellipse;

import java.util.List;

/**
 * Avatar presentation: a lit stage (radial key light + pedestal) with consistent camera framing around a
 * pluggable {@link AvatarRenderer}. Today's renderer is the shared 2D vector spec (front view, identical on
 * Android); a 3D renderer can be dropped in later through the same interface without touching screens.
 * The stage states what the preview is — it never pretends a flat preview is a rotatable 3D model.
 */
public final class AvatarStage extends StackPane {

    /** Rendering backend contract. */
    public interface AvatarRenderer {
        Node node();
        void render(List<Avatars.EquipmentEntry> equipment);
        /** Whether this backend can turn the character (drives whether rotation controls are shown). */
        boolean supportsRotation();
        String description();
    }

    /** Shared 2D vector renderer (shared/contracts/avatars/avatar-render-spec.json). */
    public static final class VectorRenderer implements AvatarRenderer {
        private final AvatarCanvas canvas;
        public VectorRenderer(double height) { canvas = new AvatarCanvas(height); }
        @Override public Node node() { return canvas; }
        @Override public void render(List<Avatars.EquipmentEntry> equipment) { canvas.render(equipment); }
        @Override public boolean supportsRotation() { return false; }
        @Override public String description() { return "2D front view · looks identical on Android"; }
    }

    private final AvatarRenderer renderer;

    public AvatarStage(double width, double height) { this(new VectorRenderer(height * 0.78), width, height); }

    public AvatarStage(AvatarRenderer renderer, double width, double height) {
        this.renderer = renderer;
        getStyleClass().add("avatar-stage");
        setMinSize(width, height);
        setPrefSize(width, height);
        setMaxSize(width, height);
        Ellipse pedestal = new Ellipse(width * 0.26, height * 0.045);
        pedestal.getStyleClass().add("avatar-pedestal");
        StackPane.setAlignment(pedestal, Pos.BOTTOM_CENTER);
        pedestal.setTranslateY(-height * 0.07);
        VBox figure = new VBox(renderer.node());
        figure.setAlignment(Pos.BOTTOM_CENTER);
        figure.setTranslateY(-height * 0.09);
        getChildren().addAll(pedestal, figure);
        setAccessibleText("Avatar preview");
    }

    /** Renders with a short cross-fade (skipped under reduced motion). */
    public void render(List<Avatars.EquipmentEntry> equipment) {
        renderer.render(equipment);
        Motion.fadeIn(renderer.node());
    }

    public AvatarRenderer renderer() { return renderer; }
}
