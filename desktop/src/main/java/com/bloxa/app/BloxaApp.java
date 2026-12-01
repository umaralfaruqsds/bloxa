package com.bloxa.app;

import com.bloxa.core.AppConfig;
import com.bloxa.ui.AuthView;
import com.bloxa.ui.Brand;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Shell;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Alert;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

import java.util.concurrent.CompletableFuture;

/** BLOXA Desktop entry point (launched through {@link Launcher}). */
public final class BloxaApp extends Application {
    private AppServices services;
    private final StackPane root = new StackPane();

    @Override
    public void start(Stage stage) {
        AppConfig config;
        try {
            config = AppConfig.load();
        } catch (RuntimeException e) {
            Alert a = new Alert(Alert.AlertType.ERROR, e.getMessage());
            a.setHeaderText("BLOXA is not configured");
            a.showAndWait();
            Platform.exit();
            return;
        }
        services = new AppServices(config);
        Fx.setToastHost(root);

        Scene scene = new Scene(root, 1360, 860);
        scene.setFill(Color.web("#0A0B0F"));
        scene.getStylesheets().add(getClass().getResource("/com/bloxa/ui/bloxa.css").toExternalForm());
        stage.setTitle("BLOXA");
        stage.getIcons().addAll(icon(16), icon(32), icon(48), icon(256));
        stage.setMinWidth(960);
        stage.setMinHeight(640);
        stage.setScene(scene);
        stage.show();

        services.auth.addListener(s -> Platform.runLater(() -> {
            if (s.isEmpty()) showLogin();
        }));
        ProgressIndicator spin = new ProgressIndicator();
        spin.setMaxSize(28, 28);
        VBox splash = new VBox(22, Brand.lockup(56, true), spin);
        splash.setAlignment(Pos.CENTER);
        splash.setMaxWidth(260);
        root.getChildren().setAll(splash);
        Fx.then(CompletableFuture.supplyAsync(services.auth::restore), signedIn -> {
            if (signedIn) showShell(); else showLogin();
        }, e -> showLogin());
    }

    /** Window/taskbar icon rendered from the vector mark (no bitmap assets). */
    static WritableImage icon(int size) {
        Node mark = Brand.mark(size);
        SnapshotParameters p = new SnapshotParameters();
        p.setFill(Color.TRANSPARENT);
        return new StackPane(mark).snapshot(p, null);
    }

    private void showLogin() {
        if (!root.getChildren().isEmpty() && root.getChildren().get(0) instanceof AuthView) return;
        root.getChildren().setAll(new AuthView(services, this::showShell));
    }

    private void showShell() {
        root.getChildren().setAll(new Shell(services, root));
    }

    @Override
    public void stop() {
        if (services != null) services.close();
    }
}
