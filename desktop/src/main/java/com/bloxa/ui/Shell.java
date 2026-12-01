package com.bloxa.ui;

import com.bloxa.app.AppServices;
import com.bloxa.core.BloxaException;
import com.bloxa.models.Profiles;
import com.bloxa.ui.screens.AdminScreen;
import com.bloxa.ui.screens.AvatarScreen;
import com.bloxa.ui.screens.DeveloperScreen;
import com.bloxa.ui.screens.DiscoverScreen;
import com.bloxa.ui.screens.FriendsScreen;
import com.bloxa.ui.screens.GameDetailScreen;
import com.bloxa.ui.screens.HomeScreen;
import com.bloxa.ui.screens.InventoryScreen;
import com.bloxa.ui.screens.LibraryScreen;
import com.bloxa.ui.screens.MarketplaceScreen;
import com.bloxa.ui.screens.NotificationsScreen;
import com.bloxa.ui.screens.ProfileScreen;
import com.bloxa.ui.screens.SettingsScreen;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Signed-in frame: sidebar navigation, top bar (search, credits, notifications, profile menu) and the active page.
 * Pages are created fresh on navigation (so they always show current data) and enter with a short transition.
 */
public final class Shell extends BorderPane implements Navigator {
    private static final double AUTO_COMPACT_WIDTH = 1120;

    private final AppServices app;
    private final StackPane sceneRoot;
    private final StackPane content = new StackPane();
    private final VBox sidebar = new VBox(2);
    private final Map<Route, Button> navButtons = new EnumMap<>(Route.class);
    private final Label credits = Fx.label("—", "credits");
    private final Label unread = Fx.label("", "badge");
    private final Label navUnread = Fx.label("", "badge");
    private final HBox offlineBanner = Fx.hbox(6, Icons.icon(Icons.OFFLINE, 14), Fx.label("Offline — showing saved data"));
    private final HBox profileButton = new HBox(8);
    private final TextField search = new TextField();
    private final Deque<Supplier<Node>> history = new ArrayDeque<>();
    private final Timeline poller;
    private Supplier<Node> current;
    private Route currentRoute;
    private boolean compact;
    private volatile Profiles.MyAccount account;

    public Shell(AppServices app, StackPane sceneRoot) {
        this.app = app;
        this.sceneRoot = sceneRoot;
        getStyleClass().add("app-shell");
        offlineBanner.getStyleClass().add("offline-banner");
        offlineBanner.setVisible(false);
        offlineBanner.setManaged(false);
        unread.setVisible(false);
        navUnread.setVisible(false);

        buildSidebar();
        setLeft(sidebar);
        BorderPane main = new BorderPane(content);
        main.setTop(buildTopBar());
        setCenter(main);

        go(Route.HOME);
        refreshAccount();
        poller = new Timeline(new KeyFrame(Duration.seconds(30), e -> refreshBadge()));
        poller.setCycleCount(Timeline.INDEFINITE);
        poller.play();
        refreshBadge();

        widthProperty().addListener((o, a, w) -> applyCompact());
        sceneProperty().addListener((o, a, scene) -> {
            if (scene == null) { poller.stop(); return; }
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.K, KeyCombination.SHORTCUT_DOWN), () -> { search.requestFocus(); search.selectAll(); });
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.LEFT, KeyCombination.ALT_DOWN), this::back);
        });
        applyCompact();
    }

    // ------------------------------------------------------------------ layout

    private void buildSidebar() {
        sidebar.getStyleClass().add("sidebar");
        Node brand = Brand.lockup(30, false);
        VBox.setMargin(brand, new Insets(2, 8, 18, 8));
        sidebar.getChildren().add(brand);
        sidebar.getChildren().addAll(
                nav(Route.HOME, "Home", Icons.HOME), nav(Route.DISCOVER, "Discover", Icons.DISCOVER), nav(Route.LIBRARY, "Library", Icons.LIBRARY),
                section("Style"),
                nav(Route.AVATAR, "Avatar", Icons.AVATAR), nav(Route.INVENTORY, "Inventory", Icons.INVENTORY), nav(Route.MARKETPLACE, "Marketplace", Icons.STORE),
                section("Social"),
                nav(Route.FRIENDS, "Friends", Icons.FRIENDS), nav(Route.NOTIFICATIONS, "Notifications", Icons.BELL),
                section("Create"),
                nav(Route.DEVELOPER, "Create", Icons.SPARKLE),
                nav(Route.ADMIN, "Admin", Icons.SHIELD),
                Fx.spacer(),
                nav(Route.SETTINGS, "Settings", Icons.SETTINGS));
        Button notif = navButtons.get(Route.NOTIFICATIONS);
        HBox labelWithBadge = Fx.hbox(8, Fx.label("Notifications", "nav-text"), navUnread);
        labelWithBadge.setMouseTransparent(true);
        notif.setText(null);
        notif.setGraphic(Fx.hbox(12, Icons.icon(Icons.BELL, 18), labelWithBadge));

        Button collapse = new Button("Collapse", Icons.icon(Icons.MENU, 18));
        collapse.getStyleClass().add("nav-button");
        collapse.setMaxWidth(Double.MAX_VALUE);
        collapse.setOnAction(e -> {
            Prefs.setCompactSidebar(!Prefs.compactSidebar());
            applyCompact();
        });
        sidebar.getChildren().add(collapse);
        setAdminVisible(false); // shown once get_my_account confirms a staff role
    }

    /** Convenience only: the server re-checks staff on every admin read (RLS) and action (require_staff). */
    private void setAdminVisible(boolean staff) {
        Button admin = navButtons.get(Route.ADMIN);
        admin.setVisible(staff);
        admin.setManaged(staff);
    }

    private Node section(String text) {
        Label l = Fx.label(text.toUpperCase(), "overline");
        l.getStyleClass().add("nav-section");
        return l;
    }

    private Button nav(Route route, String text, String icon) {
        Button b = new Button(text, Icons.icon(icon, 18));
        b.getStyleClass().add("nav-button");
        b.setMaxWidth(Double.MAX_VALUE);
        b.setTooltip(new Tooltip(text));
        b.setAccessibleText(text);
        b.setOnAction(e -> go(route));
        navButtons.put(route, b);
        return b;
    }

    private void applyCompact() {
        boolean c = Prefs.compactSidebar() || (getWidth() > 0 && getWidth() < AUTO_COMPACT_WIDTH);
        compact = c;
        sidebar.getStyleClass().remove("collapsed");
        if (c) sidebar.getStyleClass().add("collapsed");
        sidebar.setPrefWidth(c ? 72 : 232);
        sidebar.setMinWidth(c ? 72 : 232);
        for (Node n : sidebar.getChildren()) {
            if (n instanceof Button b) {
                b.setContentDisplay(c ? ContentDisplay.GRAPHIC_ONLY : ContentDisplay.LEFT);
                if (b == navButtons.get(Route.NOTIFICATIONS) && b.getGraphic() instanceof HBox h && h.getChildren().size() > 1) {
                    h.getChildren().get(1).setVisible(!c);
                    h.getChildren().get(1).setManaged(!c);
                }
            } else if (n.getStyleClass().contains("nav-section")) {
                n.setVisible(!c);
                n.setManaged(!c);
            } else if (n instanceof HBox brand && brand.getChildren().size() == 2) {
                brand.getChildren().get(1).setVisible(!c);
                brand.getChildren().get(1).setManaged(!c);
            }
        }
    }

    @Override
    public void setSidebarCompact(boolean value) {
        Prefs.setCompactSidebar(value);
        applyCompact();
    }

    private Node buildTopBar() {
        search.setPromptText("Search games   (Ctrl+K)");
        search.setAccessibleText("Search games");
        search.setOnAction(e -> {
            String q = search.getText().strip();
            if (!q.isEmpty()) openDiscover(q, null);
        });
        HBox searchBox = Fx.hbox(8, Icons.icon(Icons.SEARCH, 16), search);
        searchBox.getStyleClass().add("search-box");
        searchBox.setMaxWidth(460);
        searchBox.setPrefWidth(420);
        HBox.setHgrow(search, Priority.ALWAYS);
        HBox.setHgrow(searchBox, Priority.SOMETIMES);

        HBox creditChip = Fx.hbox(6, Icons.icon(Icons.COIN, 16), credits);
        creditChip.getStyleClass().add("credit-chip");
        creditChip.setStyle("-fx-cursor: hand;");
        creditChip.setOnMouseClicked(e -> go(Route.MARKETPLACE));
        Tooltip.install(creditChip, new Tooltip("Your credits — open Marketplace"));

        Button bell = Fx.iconButton(Icons.BELL, "Notifications");
        StackPane bellStack = new StackPane(Icons.icon(Icons.BELL, 20), unread);
        StackPane.setAlignment(unread, Pos.TOP_RIGHT);
        unread.setTranslateX(6);
        unread.setTranslateY(-6);
        bell.setGraphic(bellStack);
        bell.setOnAction(e -> go(Route.NOTIFICATIONS));

        profileButton.getStyleClass().add("profile-button");
        profileButton.setAlignment(Pos.CENTER_LEFT);
        profileButton.setFocusTraversable(true);
        profileButton.setAccessibleText("Account menu");
        profileButton.setAccessibleRole(javafx.scene.AccessibleRole.MENU_BUTTON);
        profileButton.setOnMouseClicked(e -> openProfileMenu());
        profileButton.setOnKeyPressed(e -> { if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) openProfileMenu(); });
        paintProfileButton();

        HBox top = new HBox(14, searchBox, offlineBanner, Fx.spacer(), creditChip, bell, profileButton);
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("topbar");
        return top;
    }

    private void paintProfileButton() {
        Profiles.MyAccount a = account;
        String name = a != null ? a.profile().displayName() : "Account";
        profileButton.getChildren().setAll(Fx.profileBubble(a != null ? a.profile().avatarUrl() : null, name, 32),
                Fx.label(name, "h3"), Icons.icon(Icons.CHEVRON_DOWN, 14));
    }

    private void openProfileMenu() {
        StackPane host = Fx.overlayHost();
        if (host == null) return;
        StackPane layer = new StackPane();
        Region catcher = new Region();
        layer.getChildren().add(catcher);
        Runnable close = () -> host.getChildren().remove(layer);
        catcher.setOnMouseClicked(e -> close.run());

        Profiles.MyAccount a = account;
        VBox menu = new VBox(2);
        menu.getStyleClass().add("menu-popup");
        menu.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        menu.setPrefWidth(250);
        if (a != null) {
            HBox who = Fx.hbox(10, Fx.profileBubble(a.profile().avatarUrl(), a.profile().displayName(), 40),
                    new VBox(2, Fx.label(a.profile().displayName(), "h3"), Fx.label("@" + a.profile().username(), "small", "muted")));
            who.setPadding(new Insets(8, 10, 10, 8));
            menu.getChildren().addAll(who, Fx.divider());
        }
        menu.getChildren().addAll(
                menuItem("My profile", Icons.PROFILE, false, () -> { close.run(); go(Route.PROFILE); }),
                menuItem("Edit avatar", Icons.AVATAR, false, () -> { close.run(); go(Route.AVATAR); }),
                menuItem("Inventory", Icons.INVENTORY, false, () -> { close.run(); go(Route.INVENTORY); }),
                menuItem("Settings", Icons.SETTINGS, false, () -> { close.run(); go(Route.SETTINGS); }),
                Fx.divider(),
                menuItem("Sign out", Icons.LOGOUT, true, () -> { close.run(); Modal.confirm("Sign out?",
                        "You'll need your email and password to sign in again on this PC.", "Sign out", true, this::signOut); }));
        StackPane.setAlignment(menu, Pos.TOP_RIGHT);
        StackPane.setMargin(menu, new Insets(58, 20, 0, 0));
        layer.getChildren().add(menu);
        layer.setOnKeyPressed(e -> { if (e.getCode() == KeyCode.ESCAPE) close.run(); });
        host.getChildren().add(layer);
        Motion.popIn(menu);
        Platform.runLater(() -> menu.lookupAll(".menu-item").stream().findFirst().ifPresent(Node::requestFocus));
    }

    private Button menuItem(String text, String icon, boolean danger, Runnable action) {
        Button b = new Button(text, Icons.icon(icon, 18));
        b.getStyleClass().setAll("menu-item");
        if (danger) b.getStyleClass().add("danger");
        b.setMaxWidth(Double.MAX_VALUE);
        b.setOnAction(e -> action.run());
        return b;
    }

    // ------------------------------------------------------------------ navigation

    private Supplier<Node> factory(Route r) {
        return switch (r) {
            case HOME -> () -> new HomeScreen(app, this);
            case DISCOVER -> () -> new DiscoverScreen(app, this, null, null);
            case LIBRARY -> () -> new LibraryScreen(app, this);
            case AVATAR -> () -> new AvatarScreen(app, this);
            case INVENTORY -> () -> new InventoryScreen(app, this);
            case MARKETPLACE -> () -> new MarketplaceScreen(app, this);
            case FRIENDS -> () -> new FriendsScreen(app, this);
            case NOTIFICATIONS -> () -> new NotificationsScreen(app, this);
            case PROFILE -> () -> new ProfileScreen(app, this);
            case DEVELOPER -> () -> new DeveloperScreen(app, this);
            case ADMIN -> () -> new AdminScreen(app, this);
            case SETTINGS -> () -> new SettingsScreen(app, this);
        };
    }

    @Override
    public void go(Route route) {
        history.clear();
        currentRoute = route;
        show(factory(route), false);
    }

    private void show(Supplier<Node> page, boolean push) {
        if (push && current != null) history.push(current);
        current = page;
        navButtons.forEach((r, b) -> {
            b.getStyleClass().remove("active");
            if (r == currentRoute) b.getStyleClass().add("active");
        });
        Node node = page.get();
        content.getChildren().setAll(node);
        Motion.pageIn(node);
        if (currentRoute != Route.DISCOVER) search.clear();
    }

    @Override
    public void back() {
        if (history.isEmpty()) return;
        current = history.pop();
        Node node = current.get();
        content.getChildren().setAll(node);
        Motion.pageIn(node);
    }

    @Override public void openGame(UUID gameId) { show(() -> new GameDetailScreen(app, this, gameId), true); }

    @Override public void openProfile(UUID userId) { show(() -> new ProfileScreen(app, this, userId), true); }

    @Override
    public void openDiscover(String query, Integer categoryId) {
        history.clear();
        currentRoute = Route.DISCOVER;
        show(() -> new DiscoverScreen(app, this, query, categoryId), false);
        if (query != null) search.setText(query);
    }

    @Override public Profiles.MyAccount account() { return account; }

    @Override
    public void refreshAccount() {
        app.profiles.myAccount().whenComplete((loaded, err) -> Platform.runLater(() -> {
            if (err != null) {
                if (BloxaException.from(err).isOffline()) setOffline(true);
                return;
            }
            account = loaded.value();
            setOffline(loaded.fromCache());
            credits.setText(String.format("%,d", account.wallet().balance()));
            paintProfileButton();
            setAdminVisible(account.status() != null && account.status().isStaff());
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
        boolean light = theme == Profiles.Theme.LIGHT || (theme == Profiles.Theme.SYSTEM && windowsPrefersLight());
        if (light) sceneRoot.getStyleClass().add("light");
    }

    /** Windows "Choose your app mode" (HKCU\...\Themes\Personalize\AppsUseLightTheme). Dark if unknown. */
    static boolean windowsPrefersLight() {
        if (!com.sun.jna.Platform.isWindows()) return false;
        try {
            String key = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize";
            return Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, key, "AppsUseLightTheme")
                    && Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, key, "AppsUseLightTheme") == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void refreshBadge() {
        app.social.notifications().whenComplete((loaded, err) -> Platform.runLater(() -> {
            if (err != null) return;
            long n = loaded.value().stream().filter(x -> x.isUnread()).count();
            String text = n > 9 ? "9+" : Long.toString(n);
            unread.setText(text);
            unread.setVisible(n > 0);
            navUnread.setText(text);
            navUnread.setVisible(n > 0);
        }));
    }

    @Override
    public void signOut() {
        poller.stop();
        app.ctx.run(app::signOut);
    }
}
