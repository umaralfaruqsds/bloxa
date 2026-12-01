package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Profiles;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Modal;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.Prefs;
import com.bloxa.ui.StatePane;
import com.bloxa.ui.Toggle;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.function.Consumer;

/**
 * Settings. Account preferences (theme, privacy, notifications) are stored server-side in user_settings and sync
 * with Android; motion and sidebar density are device-local (java.util.prefs).
 */
public final class SettingsScreen extends Screen {
    private enum Section { ACCOUNT, APPEARANCE, NOTIFICATIONS, PRIVACY, APPLICATION }

    private final StatePane state = new StatePane();
    private final VBox sectionNav = new VBox(4);
    private Profiles.MyAccount account;
    private Section section = Section.ACCOUNT;
    private boolean reverting;

    public SettingsScreen(AppServices app, Navigator nav) {
        super(app, nav, "Settings");
        sectionNav.getStyleClass().add("card");
        sectionNav.setStyle("-fx-padding: 8;");
        sectionNav.setPrefWidth(230);
        sectionNav.setMinWidth(230);
        HBox.setHgrow(state, Priority.ALWAYS);
        state.setMaxWidth(760);
        body.getChildren().add(new HBox(24, sectionNav, state));
        state.setRetry(this::load);
        load();
    }

    private void load() {
        Fx.then(app.profiles.myAccount(), loaded -> {
            nav.setOffline(loaded.fromCache());
            account = loaded.value();
            render();
        }, state::showError);
    }

    private void render() {
        sectionNav.getChildren().clear();
        for (Section s : Section.values()) {
            Button b = new Button(Fx.cap(s.name()), Icons.icon(icon(s), 18));
            b.getStyleClass().add("nav-button");
            b.setMaxWidth(Double.MAX_VALUE);
            if (s == section) b.getStyleClass().add("active");
            b.setOnAction(e -> { section = s; render(); });
            sectionNav.getChildren().add(b);
        }
        state.showContent(switch (section) {
            case ACCOUNT -> account();
            case APPEARANCE -> appearance();
            case NOTIFICATIONS -> notifications();
            case PRIVACY -> privacy();
            case APPLICATION -> application();
        });
    }

    private static String icon(Section s) {
        return switch (s) {
            case ACCOUNT -> Icons.PROFILE;
            case APPEARANCE -> Icons.PALETTE;
            case NOTIFICATIONS -> Icons.BELL;
            case PRIVACY -> Icons.SHIELD;
            case APPLICATION -> Icons.MONITOR;
        };
    }

    private static HBox settingRow(String title, String detail, Node control, boolean last) {
        VBox text = new VBox(2, Fx.label(title, "h3"), Fx.wrap(detail, "small", "muted"));
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox row = Fx.hbox(16, text, control);
        row.getStyleClass().add("setting-row");
        if (last) row.getStyleClass().add("last");
        return row;
    }

    /** Toggle wired to a server-side setting; reverts on failure. */
    private Toggle serverToggle(boolean initial, String name, Consumer<Boolean> toUpdate) {
        Toggle t = new Toggle(initial, name);
        t.onProperty().addListener((o, was, on) -> { if (!reverting) toUpdate.accept(on); });
        return t;
    }

    private void save(Profiles.SettingsUpdate u, Toggle revert, boolean was) {
        Fx.then(app.profiles.updateSettings(u), v -> { Fx.toast("Saved — syncs to Android too", false); nav.refreshAccount(); },
                e -> {
                    Fx.toast(e.getMessage(), true);
                    if (revert != null) { reverting = true; revert.setOn(was); reverting = false; }
                });
    }

    // ------------------------------------------------------------------ sections

    private Node account() {
        String email = app.auth.session().map(x -> x.user().email()).orElse("—");
        Button reset = Fx.button("Email me a reset link", Icons.MAIL, "ghost");
        reset.setOnAction(e -> Fx.then(Fx.busy(reset, app.ctx.run(() -> app.auth.requestPasswordReset(email))),
                v -> Fx.toast("If " + email + " has an account, a reset link is on its way.", false)));
        Button profile = Fx.button("Edit profile", Icons.EDIT, "ghost");
        profile.setOnAction(e -> nav.go(Navigator.Route.PROFILE));
        Button signOut = Fx.button("Sign out", Icons.LOGOUT, "danger");
        signOut.setOnAction(e -> Modal.confirm("Sign out?", "You'll need your email and password to sign in again on this PC.", "Sign out", true, nav::signOut));
        Label security = Fx.wrap(app.auth.isPersistent()
                ? "Your session is encrypted with Windows Data Protection and readable only by your Windows account."
                : "Your session is kept in memory only; you'll sign in each time BLOXA starts.", "small", "muted");
        return new VBox(18,
                Fx.card(4, Fx.label("Account", "h2"),
                        settingRow("Email", email, Fx.label(""), false),
                        settingRow("Username", "@" + account.profile().username(), profile, false),
                        settingRow("Password", "We'll email you a secure link to choose a new password.", reset, true)),
                Fx.card(10, Fx.label("Session & security", "h2"), security, Fx.hbox(0, signOut)));
    }

    private Node appearance() {
        FlowPane themes = new FlowPane(8, 8);
        for (Profiles.Theme t : Profiles.Theme.values()) {
            Label chip = Fx.label(Fx.cap(t.name()), "chip");
            if (t == account.settings().theme()) chip.getStyleClass().add("selected");
            activatable(chip, () -> Fx.then(app.profiles.updateSettings(new Profiles.SettingsUpdate(t, null, null, null, null)), v -> {
                nav.applyTheme(t);
                Fx.toast("Theme saved — syncs to Android too", false);
                nav.refreshAccount();
                Fx.then(app.profiles.myAccount(), a -> { account = a.value(); render(); }, err -> { });
            }), "Theme " + t.name().toLowerCase());
            themes.getChildren().add(chip);
        }
        FlowPane motion = new FlowPane(8, 8);
        for (Prefs.Motion m : Prefs.Motion.values()) {
            Label chip = Fx.label(switch (m) { case SYSTEM -> "Follow Windows"; case REDUCED -> "Reduced"; case FULL -> "Full"; }, "chip");
            if (m == Prefs.motion()) chip.getStyleClass().add("selected");
            activatable(chip, () -> { Prefs.setMotion(m); render(); }, "Motion " + m.name().toLowerCase());
            motion.getChildren().add(chip);
        }
        Toggle compact = new Toggle(Prefs.compactSidebar(), "Compact sidebar");
        compact.onProperty().addListener((o, a, on) -> { Prefs.setCompactSidebar(on); nav.setSidebarCompact(on); });
        return Fx.card(4, Fx.label("Appearance", "h2"),
                settingRow("Theme", "System follows your Windows app theme.", themes, false),
                settingRow("Motion", "Reduced turns off page transitions and hover animations.", motion, false),
                settingRow("Compact sidebar", "Show icons only to give pages more room.", compact, true));
    }

    private Node notifications() {
        Profiles.Settings s = account.settings();
        Toggle[] t = new Toggle[2];
        t[0] = serverToggle(s.notifyFriendRequests(), "Friend request notifications",
                on -> save(new Profiles.SettingsUpdate(null, null, null, on, null), t[0], !on));
        t[1] = serverToggle(s.notifyGameUpdates(), "Game update notifications",
                on -> save(new Profiles.SettingsUpdate(null, null, null, null, on), t[1], !on));
        return Fx.card(4, Fx.label("Notifications", "h2"),
                settingRow("Friend requests", "When someone sends or accepts a friend request.", t[0], false),
                settingRow("My games", "Reviews and moderation decisions about games you publish.", t[1], false),
                settingRow("Rewards & safety", "Credit rewards and moderator notices are always delivered.", Fx.tag("Always on", null), true));
    }

    private Node privacy() {
        Toggle[] req = new Toggle[1];
        req[0] = serverToggle(account.settings().allowFriendRequests(), "Allow friend requests",
                on -> save(new Profiles.SettingsUpdate(null, null, on, null, null), req[0], !on));
        Button blocked = Fx.button("Manage", Icons.CHEVRON_RIGHT, "ghost");
        blocked.setOnAction(e -> nav.go(Navigator.Route.FRIENDS));
        return new VBox(18,
                Fx.card(4, Fx.label("Privacy", "h2"),
                        settingRow("Allow friend requests", "When off, nobody can send you new friend requests.", req[0], false),
                        settingRow("Blocked players", "Open Friends → Blocked to review or unblock players.", blocked, true)),
                Fx.card(8, Fx.label("Safety by design", "h2"),
                        Fx.wrap("BLOXA has no private chat or voice. Block or report any player from their profile and any game from its page — "
                                + "moderators review every report. Never share personal information like your address, school or phone number.", "muted")));
    }

    private Node application() {
        Button clear = Fx.button("Clear offline data", Icons.CLOSE, "ghost");
        clear.setOnAction(e -> Modal.confirm("Clear offline data?",
                "Removes games, profile and inventory saved for offline use on this PC, plus your recently viewed list. Your account is not affected.",
                "Clear", true, () -> Fx.then(app.ctx.run(() -> app.ctx.cache().clearUser()), v -> Fx.toast("Offline data cleared", false))));
        String version = SettingsScreen.class.getPackage().getImplementationVersion();
        return Fx.card(4, Fx.label("Application", "h2"),
                settingRow("Version", "BLOXA Desktop " + (version != null ? version : "2.0.0") + " · Java " + System.getProperty("java.version"), Fx.label(""), false),
                settingRow("Offline data", "Stored in " + app.config.dataDir(), clear, false),
                settingRow("Server", app.config.supabaseUrl().getHost(), Fx.tag("Connected via HTTPS", "success"), true));
    }
}
