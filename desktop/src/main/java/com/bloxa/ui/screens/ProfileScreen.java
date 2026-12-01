package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.authentication.AuthService;
import com.bloxa.models.Avatars;
import com.bloxa.models.Profiles;
import com.bloxa.models.Social;
import com.bloxa.ui.AvatarStage;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Modal;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import com.bloxa.ui.Toggle;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.IOException;
import java.nio.file.Files;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/** Own profile (editable, privacy) or another player's public profile (add friend / block / report). */
public final class ProfileScreen extends Screen {
    private static final int BIO_MAX = 200;
    private final UUID userId;
    private final StatePane state = new StatePane();

    public ProfileScreen(AppServices app, Navigator nav) { this(app, nav, null); }

    public ProfileScreen(AppServices app, Navigator nav, UUID userId) {
        super(app, nav, "Profile");
        this.userId = userId;
        if (userId != null && !isMe()) {
            Button back = Fx.button("Back", Icons.ARROW_LEFT, "ghost");
            back.setOnAction(e -> nav.back());
            header.getChildren().add(0, back);
        }
        body.getChildren().add(state);
        state.setRetry(this::load);
        load();
    }

    private boolean isMe() { return userId == null || app.auth.userId().map(userId::equals).orElse(false); }

    private void load() {
        UUID id = userId != null ? userId : app.ctx.requireUserId();
        Fx.then(app.profiles.profile(id).thenCombine(app.avatars.equipmentOf(id), (p, eq) -> new Object[] {p, eq}),
                pair -> render((Profiles.Profile) pair[0], castEq(pair[1])), state::showError);
    }

    @SuppressWarnings("unchecked")
    private static List<Avatars.EquipmentEntry> castEq(Object o) { return (List<Avatars.EquipmentEntry>) o; }

    private void render(Profiles.Profile p, List<Avatars.EquipmentEntry> eq) {
        Label bio = Fx.wrap(p.bio() == null || p.bio().isBlank() ? (isMe() ? "Add a short bio so friends know what you like to play." : "No bio yet.") : p.bio(), "body");
        bio.setMaxWidth(560);
        VBox text = new VBox(6, Fx.label(p.displayName(), "display"),
                Fx.hbox(10, Fx.label("@" + p.username(), "muted"), Fx.label("·", "subtle"),
                        Fx.label("Joined " + p.createdAt().format(DateTimeFormatter.ofPattern("MMMM yyyy")), "muted")),
                bio);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox banner = new HBox(24, Fx.profileBubble(p.avatarUrl(), p.displayName(), 104), text, isMe() ? ownBannerActions() : otherActions(p));
        banner.setAlignment(Pos.CENTER_LEFT);
        banner.getStyleClass().add("hero-dark");

        AvatarStage stage = new AvatarStage(300, 370);
        stage.render(eq);
        VBox avatarCol = new VBox(10, stage);
        if (isMe()) {
            Button edit = Fx.button("Edit avatar", Icons.EDIT, "secondary");
            edit.setMaxWidth(Double.MAX_VALUE);
            edit.setOnAction(e -> nav.go(Navigator.Route.AVATAR));
            avatarCol.getChildren().add(edit);
        }

        HBox lower;
        if (isMe()) {
            VBox right = new VBox(18, editForm(p), privacyCard());
            HBox.setHgrow(right, Priority.ALWAYS);
            lower = new HBox(24, avatarCol, right);
        } else {
            VBox safety = Fx.card(10, Fx.label("Playing safely", "h3"),
                    Fx.wrap("BLOXA has no private chat. If this player makes you uncomfortable, block or report them — moderators review every report.", "muted"));
            HBox.setHgrow(safety, Priority.ALWAYS);
            lower = new HBox(24, avatarCol, new VBox(safety));
        }
        state.showContent(new VBox(24, banner, lower));
    }

    private Node ownBannerActions() {
        Button settings = Fx.button("Account settings", Icons.SETTINGS, "ghost");
        settings.setOnAction(e -> nav.go(Navigator.Route.SETTINGS));
        return settings;
    }

    private VBox editForm(Profiles.Profile p) {
        TextField display = new TextField(p.displayName());
        TextField username = new TextField(p.username());
        TextArea bio = new TextArea(p.bio() == null ? "" : p.bio());
        bio.setPrefRowCount(3);
        bio.setWrapText(true);
        Label userHint = Fx.label("3–20 letters, numbers or underscores", "field-hint");
        Label displayHint = Fx.label("Up to 32 characters", "field-hint");
        Label bioCount = Fx.label("", "field-hint");
        Runnable count = () -> bioCount.setText(bio.getText().length() + " / " + BIO_MAX);
        count.run();
        bio.textProperty().addListener((o, a, b) -> {
            if (b.length() > BIO_MAX) bio.setText(b.substring(0, BIO_MAX));
            count.run();
        });
        username.textProperty().addListener((o, a, b) -> {
            boolean ok = AuthService.USERNAME.matcher(b.strip()).matches();
            username.getStyleClass().remove("invalid");
            if (!ok) username.getStyleClass().add("invalid");
            userHint.getStyleClass().setAll("label", ok ? "field-hint" : "field-error");
        });
        display.textProperty().addListener((o, a, b) -> {
            boolean ok = !b.isBlank() && b.strip().length() <= 32;
            display.getStyleClass().remove("invalid");
            if (!ok) display.getStyleClass().add("invalid");
            displayHint.getStyleClass().setAll("label", ok ? "field-hint" : "field-error");
        });

        Button save = Fx.button("Save profile", Icons.CHECK, "primary");
        save.setOnAction(e -> {
            String newUser = username.getText().strip();
            if (!AuthService.USERNAME.matcher(newUser).matches() || display.getText().isBlank() || display.getText().strip().length() > 32) {
                Fx.toast("Please fix the highlighted fields.", true);
                return;
            }
            var update = new Profiles.ProfileUpdate(newUser.equals(p.username()) ? null : newUser,
                    display.getText().strip(), null, bio.getText().strip());
            Fx.then(Fx.busy(save, app.profiles.updateProfile(update)), saved -> {
                Fx.toast("Profile saved — it updates on Android too.", false);
                nav.refreshAccount();
                load();
            });
        });
        Button upload = Fx.button("Change picture", Icons.UPLOAD, "ghost");
        upload.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.setTitle("Choose a profile picture");
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG image (max 2 MB)", "*.png"));
            var f = fc.showOpenDialog(getScene().getWindow());
            if (f == null) return;
            try {
                byte[] bytes = Files.readAllBytes(f.toPath());
                Fx.then(Fx.busy(upload, app.profiles.uploadAvatar(bytes)), saved -> { Fx.toast("Picture updated", false); nav.refreshAccount(); load(); });
            } catch (IOException ex) {
                Fx.toast("Could not read that file.", true);
            }
        });
        HBox names = new HBox(16, Fx.field("Display name", display, displayHint), Fx.field("Username", username, userHint));
        names.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        return Fx.card(16, Fx.label("Edit profile", "h2"), names, Fx.field("Bio", bio, bioCount),
                Fx.hbox(10, save, upload, Fx.spacer()),
                Fx.wrap("Keep it safe: don't share your real name, school, address or phone number.", "small", "subtle"));
    }

    private VBox privacyCard() {
        VBox card = Fx.card(4, Fx.label("Privacy", "h2"));
        Fx.then(app.profiles.myAccount(), acc -> {
            Profiles.Settings s = acc.value().settings();
            Toggle requests = new Toggle(s.allowFriendRequests(), "Allow friend requests");
            boolean[] reverting = {false};
            requests.onProperty().addListener((o, a, on) -> {
                if (reverting[0]) return;
                Fx.then(app.profiles.updateSettings(new Profiles.SettingsUpdate(null, null, on, null, null)),
                        v -> Fx.toast(on ? "Friend requests on" : "Friend requests off", false),
                        err -> { Fx.toast(err.getMessage(), true); reverting[0] = true; requests.setOn(a); reverting[0] = false; });
            });
            HBox row = Fx.hbox(16, new VBox(2, Fx.label("Allow friend requests", "h3"),
                    Fx.label("When off, nobody can send you new requests.", "small", "muted")), Fx.spacer(), requests);
            row.getStyleClass().addAll("setting-row", "last");
            Button more = Fx.button("Blocked players", Icons.BLOCK, "ghost");
            more.setOnAction(e -> nav.go(Navigator.Route.FRIENDS));
            card.getChildren().addAll(row, Fx.wrap("Your profile shows only your display name, username, picture, bio and avatar.", "small", "subtle"), more);
        }, e -> card.getChildren().add(Fx.label(e.getMessage(), "muted")));
        return card;
    }

    private Node otherActions(Profiles.Profile p) {
        Button add = Fx.button("Add friend", Icons.PLUS, "primary");
        add.setOnAction(e -> Fx.then(Fx.busy(add, app.social.sendRequest(p.username())), r ->
                Fx.toast(r.status() == Social.FriendStatus.ACCEPTED ? "You're now friends!" : "Friend request sent", false)));
        Button block = Fx.iconButton(Icons.BLOCK, "Block @" + p.username());
        block.setOnAction(e -> Modal.confirm("Block @" + p.username() + "?", "They won't be able to send you friend requests. You can unblock them in Friends → Blocked.",
                "Block", true, () -> Fx.then(app.social.block(p.id()), v -> Fx.toast("Blocked @" + p.username(), false))));
        Button report = Fx.iconButton(Icons.FLAG, "Report @" + p.username());
        report.setOnAction(e -> Modal.report("Report @" + p.username(), Social.ReportReason.HARASSMENT,
                (reason, details) -> Fx.then(app.social.reportUser(p.id(), reason, details), id -> Fx.toast("Report sent. Thank you.", false))));
        return Fx.hbox(8, add, block, report);
    }
}
