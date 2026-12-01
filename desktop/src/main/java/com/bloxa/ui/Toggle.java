package com.bloxa.ui;

import javafx.animation.TranslateTransition;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Pos;
import javafx.scene.AccessibleAttribute;
import javafx.scene.AccessibleRole;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Circle;

/** On/off switch. Keyboard: Space/Enter toggles. Exposed to screen readers as a toggle button. */
public final class Toggle extends StackPane {
    private final BooleanProperty on = new SimpleBooleanProperty();
    private final Circle thumb = new Circle(9);

    public Toggle(boolean initial, String accessibleName) {
        getStyleClass().add("toggle-track");
        setMinSize(40, 22);
        setPrefSize(40, 22);
        setMaxSize(40, 22);
        thumb.getStyleClass().add("toggle-thumb");
        getChildren().add(thumb);
        setAlignment(Pos.CENTER_LEFT);
        setFocusTraversable(true);
        setAccessibleRole(AccessibleRole.TOGGLE_BUTTON);
        setAccessibleText(accessibleName);
        on.set(initial);
        paint(false);
        on.addListener((o, a, b) -> paint(true));
        setOnMouseClicked(e -> on.set(!on.get()));
        setOnKeyPressed(e -> { if (e.getCode() == KeyCode.SPACE || e.getCode() == KeyCode.ENTER) on.set(!on.get()); });
    }

    private void paint(boolean animate) {
        getStyleClass().remove("on");
        if (on.get()) getStyleClass().add("on");
        double x = on.get() ? 20 : 2;
        if (animate && !Motion.reduced()) {
            TranslateTransition t = new TranslateTransition(Motion.FAST, thumb);
            t.setToX(x);
            t.play();
        } else {
            thumb.setTranslateX(x);
        }
        notifyAccessibleAttributeChanged(AccessibleAttribute.SELECTED);
    }

    @Override
    public Object queryAccessibleAttribute(AccessibleAttribute attribute, Object... parameters) {
        if (attribute == AccessibleAttribute.SELECTED) return on.get();
        return super.queryAccessibleAttribute(attribute, parameters);
    }

    public BooleanProperty onProperty() { return on; }

    public boolean isOn() { return on.get(); }

    public void setOn(boolean v) { on.set(v); }
}
