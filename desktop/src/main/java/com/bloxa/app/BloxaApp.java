package com.bloxa.app;

import com.bloxa.core.AppConfig;
import com.bloxa.ui.Fx;
import com.bloxa.ui.LoginView;
import com.bloxa.ui.Shell;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.util.concurrent.CompletableFuture;

/** BLOXA Desktop entry point. */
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

        Scene scene = new Scene(root, 1280, 800);
        scene.getStylesheets().add(getClass().getResource("/com/bloxa/ui/bloxa.css").toExternalForm());
        stage.setTitle("BLOXA");
        stage.setMinWidth(980);
        stage.setMinHeight(640);
        stage.setScene(scene);
        stage.show();

        services.auth.addListener(s -> Platform.runLater(() -> {
            if (s.isEmpty()) showLogin();
        }));
        root.getChildren().setAll(Fx.label("Starting BLOXA…", "muted"));
        Fx.then(CompletableFuture.supplyAsync(services.auth::restore), signedIn -> {
            if (signedIn) showShell(); else showLogin();
        }, e -> showLogin());
    }

    private void showLogin() {
        root.getChildren().setAll(new LoginView(services, this::showShell));
    }

    private void showShell() {
        root.getChildren().setAll(new Shell(services, root));
    }

    @Override
    public void stop() {
        if (services != null) services.close();
    }
}
