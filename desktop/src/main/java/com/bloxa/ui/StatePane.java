package com.bloxa.ui;

import com.bloxa.core.BloxaException;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Standard loading / error (with retry) / empty / content switcher used by every screen. */
public final class StatePane extends StackPane {
    private Runnable retry = () -> {};

    public StatePane() { showLoading(); }

    public void setRetry(Runnable retry) { this.retry = retry; }

    public void showLoading() {
        ProgressIndicator p = new ProgressIndicator();
        p.setMaxSize(42, 42);
        VBox box = new VBox(p, Fx.label("Loading…", "muted"));
        box.getStyleClass().add("state-box");
        getChildren().setAll(box);
    }

    public void showError(BloxaException e) {
        Button again = Fx.button("Try again", null, "primary");
        again.setOnAction(x -> { showLoading(); retry.run(); });
        VBox box = new VBox(Icons.icon(e.isOffline() ? Icons.OFFLINE : Icons.CLOSE, 36),
                Fx.label(e.isOffline() ? "You're offline" : "Something went wrong", "h3"),
                Fx.label(e.getMessage(), "muted"));
        if (e.isRetryable() || e.isOffline()) box.getChildren().add(again);
        box.getStyleClass().add("state-box");
        getChildren().setAll(box);
    }

    public void showEmpty(String iconPath, String title, String detail, Node action) {
        VBox box = new VBox(Icons.icon(iconPath, 40), Fx.label(title, "h3"), Fx.label(detail, "muted"));
        if (action != null) box.getChildren().add(action);
        box.getStyleClass().add("state-box");
        getChildren().setAll(box);
    }

    public void showContent(Node content) { getChildren().setAll(content); }
}
