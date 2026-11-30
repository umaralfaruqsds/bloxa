package com.bloxa.ui;

import com.bloxa.app.AppServices;
import com.bloxa.models.Profiles;
import com.bloxa.ui.screens.AvatarScreen;
import com.bloxa.ui.screens.DeveloperScreen;
import com.bloxa.ui.screens.FriendsScreen;
import com.bloxa.ui.screens.GameDetailScreen;
import com.bloxa.ui.screens.HomeScreen;
import com.bloxa.ui.screens.LibraryScreen;
import com.bloxa.ui.screens.MarketplaceScreen;
import com.bloxa.ui.screens.NotificationsScreen;
import com.bloxa.ui.screens.ProfileScreen;
import com.bloxa.ui.screens.SettingsScreen;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** Signed-in frame: sidebar navigation, top bar (credits, notifications) and the active screen. */
public final class Shell extends BorderPane implements Navigator {
    private final AppServices app;
    private final StackPane sceneRoot;
    private final StackPane content = new StackPane();
    private final List<Button> navButtons = new ArrayList<>();
    private final Label credits = Fx.label("—", "credits");
    private final Label unread = Fx.label("", "badge");
    private final Label offline = Fx.label("Offline — showing saved data", "small");
    private final HBox offlineBanner = new HBox(8, Icons.icon(Icons.OFFLINE, 14), offline);
    private final Timeline poller;
    private volatile Profiles.MyAccount account;

    public Shell(AppServices app, StackPane sceneRoot) {
        this.app = app;
        this.sceneRoot = sceneRoot;
        offlineBanner.getStyleClass().add("banner");
        offlineBanner.setAlignment(Pos.CENTER_LEFT);
        offlineBanner.setVisible(false);
        offlineBanner.setManaged(false);
        unread.setVisible(false);

        VBox nav = new VBox(4, Fx.label("BLOXA", "brand"), gap(16),
                nav("Home", Icons.HOME, () -> new HomeScreen(app, this)),
                nav("Library", Icons.LIBRARY, () -> new LibraryScreen(app, this)),
                nav("Avatar", Icons.AVATAR, () -> new AvatarScreen(app, this)),
                nav("Marketplace", Icons.STORE, () -> new MarketplaceScreen(app, this)),
                nav("Friends", Icons.FRIENDS, () -> new FriendsScreen(app, this)),
                nav("Profile", Icons.PROFILE, () -> new ProfileScreen(app, this)),
                nav("Developer", Icons.CODE, () -> new DeveloperScreen(app, this)),
                Fx.spacer(),
                nav("Settings", Icons.SETTINGS, () -> new SettingsScreen(app, this)));
        nav.getStyleClass().add("sidebar");
        nav.setPrefWidth(220);
        setLeft(nav);

        Button bell = new Button();
        bell.setGraphic(new StackPane(Icons.icon(Icons.BELL, 20), unread));
        StackPane.setAlignment(unread, Pos.TOP_RIGHT);
        bell.getStyleClass().add("ghost");
        bell.setOnAction(e -> show(new NotificationsScreen(app, this), null));
        HBox top = new HBox(16, offlineBanner, Fx.spacer(), Fx.hbox(6, Icons.icon(Icons.COIN, 18), credits), bell);
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("topbar");
        setTop(top);
        setCenter(content);

        navButtons.get(0).fire();
        refreshAccount();
        poller = new Timeline(new KeyFrame(Duration.seconds(30), e -> refreshBadge()));
        poller.setCycleCount(Timeline.INDEFINITE);
        poller.play();
        refreshBadge();
        sceneRoot.sceneProperty().addListener((o, a, b) -> { if (b == null) poller.stop(); });
    }

    private static Node gap(double h) {
        javafx.scene.layout.Region r = new javafx.scene.layout.Region();
        r.setMinHeight(h);
        return r;
    }

    private Button nav(String text, String icon, Supplier<Node> screen) {
        Button b = new Button(text, Icons.icon(icon, 18));
        b.getStyleClass().add("nav-button");
        b.setMaxWidth(Double.MAX_VALUE);
        b.setOnAction(e -> show(screen.get(), b));
        navButtons.add(b);
        return b;
    }

    private void show(Node screen, Button active) {
        navButtons.forEach(x -> x.getStyleClass().remove("active"));
        if (active != null) active.getStyleClass().add("active");
        content.getChildren().setAll(screen);
    }

    // ------------------------------------------------------------------ Navigator

    @Override public void openGame(UUID gameId) { show(new GameDetailScreen(app, this, gameId), null); }

    @Override public void openProfile(UUID userId) { show(new ProfileScreen(app, this, userId), null); }

    @Override public Profiles.MyAccount account() { return account; }

    @Override
    public void refreshAccount() {
        app.profiles.myAccount().whenComplete((loaded, err) -> javafx.application.Platform.runLater(() -> {
            if (err != null) {
                if (com.bloxa.core.BloxaException.from(err).isOffline()) setOffline(true);
                return;
            }
            account = loaded.value();
            setOffline(loaded.fromCache());
            credits.setText(String.format("%,d", account.wallet().balance()));
            if (account.status().isRestricted()) {
                Fx.toast("Your account is restricted" + (account.status().reason() != null ? ": " + account.status().reason() : "."), true);
            }
            applyTheme(account.settings().theme());
        }));
    }

    @Override
    public void setOffline(boolean offlineNow) {
        offlineBanner.setVisible(offlineNow);
        offlineBanner.setManaged(offlineNow);
    }

    @Override
    public void applyTheme(Profiles.Theme theme) {
        sceneRoot.getStyleClass().remove("light");
        if (theme == Profiles.Theme.LIGHT) sceneRoot.getStyleClass().add("light");
    }

    @Override
    public void refreshBadge() {
        app.social.notifications().whenComplete((loaded, err) -> javafx.application.Platform.runLater(() -> {
            if (err != null) return;
            long n = loaded.value().stream().filter(x -> x.isUnread()).count();
            unread.setText(n > 9 ? "9+" : Long.toString(n));
            unread.setVisible(n > 0);
        }));
    }
}
