package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Profiles;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.layout.VBox;

/** Preferences stored server-side in user_settings (shared with Android), plus local session info. */
public final class SettingsScreen extends Screen {
    private final StatePane state = new StatePane();

    public SettingsScreen(AppServices app, Navigator nav) {
        super(app, nav, "Settings");
        body.getChildren().add(state);
        state.setRetry(this::load);
        load();
    }

    private void load() {
        Fx.then(app.profiles.myAccount(), loaded -> render(loaded.value().settings()), state::showError);
    }

    private void render(Profiles.Settings s) {
        ComboBox<Profiles.Theme> theme = new ComboBox<>();
        theme.getItems().setAll(Profiles.Theme.values());
        theme.setValue(s.theme());
        CheckBox requests = new CheckBox("Allow friend requests");
        requests.setSelected(s.allowFriendRequests());
        CheckBox notifyReq = new CheckBox("Notify me about friend requests");
        notifyReq.setSelected(s.notifyFriendRequests());
        CheckBox notifyGames = new CheckBox("Notify me about my game reviews");
        notifyGames.setSelected(s.notifyGameUpdates());

        Button save = Fx.button("Save settings", Icons.CHECK, "primary");
        save.setOnAction(e -> Fx.then(Fx.busy(save, app.profiles.updateSettings(new Profiles.SettingsUpdate(theme.getValue(), null,
                requests.isSelected(), notifyReq.isSelected(), notifyGames.isSelected()))), v -> {
            nav.applyTheme(theme.getValue());
            Fx.toast("Settings saved", false);
        }));

        Button signOut = Fx.button("Sign out", Icons.LOGOUT, "danger");
        signOut.setOnAction(e -> app.ctx.run(app::signOut));

        VBox prefs = new VBox(12, Fx.label("Preferences", "h2"), Fx.hbox(10, Fx.label("Theme", "muted"), theme), requests, notifyReq, notifyGames, save);
        prefs.getStyleClass().add("card");
        VBox account = new VBox(10, Fx.label("Account & security", "h2"),
                Fx.label(app.auth.isPersistent()
                        ? "Your session is encrypted with Windows Data Protection and only readable by your Windows account."
                        : "Your session is kept in memory only on this OS; you'll sign in each time BLOXA starts.", "muted"),
                Fx.label("Signed in as " + app.auth.session().map(x -> x.user().email()).orElse("—"), "muted", "small"),
                signOut);
        account.getStyleClass().add("card");
        VBox safety = new VBox(8, Fx.label("Safety", "h2"),
                Fx.label("BLOXA has no private chat. You can block or report any player from their profile, "
                        + "and report games from their page. Moderators review every report.", "muted"));
        safety.getStyleClass().add("card");
        VBox col = new VBox(16, prefs, account, safety);
        col.setMaxWidth(640);
        state.showContent(col);
    }
}
