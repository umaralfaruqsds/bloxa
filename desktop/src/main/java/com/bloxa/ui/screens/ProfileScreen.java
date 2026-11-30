package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Avatars;
import com.bloxa.models.Profiles;
import com.bloxa.models.Social;
import com.bloxa.ui.AvatarCanvas;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.IOException;
import java.nio.file.Files;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Own profile (editable) or another player's public profile (add friend / block / report). */
public final class ProfileScreen extends Screen {
    private final UUID userId;
    private final StatePane state = new StatePane();

    public ProfileScreen(AppServices app, Navigator nav) { this(app, nav, null); }

    public ProfileScreen(AppServices app, Navigator nav, UUID userId) {
        super(app, nav, "Profile");
        this.userId = userId;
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
        AvatarCanvas avatar = new AvatarCanvas(260);
        avatar.render(eq);
        VBox picture = new VBox(8);
        if (p.avatarUrl() != null) {
            ImageView iv = new ImageView(new Image(p.avatarUrl(), 72, 72, true, true, true));
            picture.getChildren().add(iv);
        }
        VBox head = new VBox(6, Fx.label(p.displayName(), "h1"), Fx.label("@" + p.username(), "muted"),
                Fx.label(p.bio() == null || p.bio().isBlank() ? "No bio yet." : p.bio()),
                Fx.label("Joined " + p.createdAt().format(DateTimeFormatter.ofPattern("MMMM yyyy")), "muted", "small"));
        VBox side = new VBox(16, picture, head);
        side.getChildren().add(isMe() ? editForm(p) : otherActions(p));
        HBox layout = new HBox(40, avatar, side);
        state.showContent(layout);
    }

    private VBox editForm(Profiles.Profile p) {
        TextField display = new TextField(p.displayName());
        TextField username = new TextField(p.username());
        TextArea bio = new TextArea(p.bio() == null ? "" : p.bio());
        bio.setPrefRowCount(3);
        bio.setWrapText(true);
        GridPane g = new GridPane();
        g.setHgap(12);
        g.setVgap(10);
        g.addRow(0, Fx.label("Display name", "muted"), display);
        g.addRow(1, Fx.label("Username", "muted"), username);
        g.addRow(2, Fx.label("Bio", "muted"), bio);
        Button save = Fx.button("Save profile", Icons.CHECK, "primary");
        save.setOnAction(e -> {
            String newUser = username.getText().strip();
            var update = new Profiles.ProfileUpdate(newUser.equals(p.username()) ? null : newUser,
                    display.getText().strip(), null, bio.getText().strip());
            Fx.then(Fx.busy(save, app.profiles.updateProfile(update)), saved -> {
                Fx.toast("Profile saved — it updates on Android too.", false);
                nav.refreshAccount();
                load();
            });
        });
        Button upload = Fx.button("Change picture", Icons.UPLOAD);
        upload.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG image", "*.png"));
            var f = fc.showOpenDialog(getScene().getWindow());
            if (f == null) return;
            try {
                byte[] bytes = Files.readAllBytes(f.toPath());
                Fx.then(Fx.busy(upload, app.profiles.uploadAvatar(bytes)), saved -> { Fx.toast("Picture updated", false); load(); });
            } catch (IOException ex) {
                Fx.toast("Could not read that file.", true);
            }
        });
        VBox v = new VBox(12, Fx.label("Edit profile", "h2"), g, Fx.hbox(10, save, upload),
                Fx.label("Keep it safe: don't share your real name, school, address or phone number.", "muted", "small"));
        v.getStyleClass().add("card");
        return v;
    }

    private HBox otherActions(Profiles.Profile p) {
        Button add = Fx.button("Add friend", Icons.PLUS, "primary");
        add.setOnAction(e -> Fx.then(Fx.busy(add, app.social.sendRequest(p.username())), r -> Fx.toast("Friend request sent", false)));
        Button block = Fx.button("Block", Icons.SHIELD, "danger");
        block.setOnAction(e -> Fx.then(app.social.block(p.id()), v -> Fx.toast("Blocked. They can no longer send you requests.", false)));
        Button report = Fx.button("Report", Icons.FLAG, "ghost");
        report.setOnAction(e -> {
            ChoiceDialog<Social.ReportReason> d = new ChoiceDialog<>(Social.ReportReason.HARASSMENT, Arrays.asList(Social.ReportReason.values()));
            d.setHeaderText("Report @" + p.username() + " to moderators");
            d.showAndWait().ifPresent(reason -> Fx.then(app.social.reportUser(p.id(), reason, ""), id -> Fx.toast("Report sent. Thank you.", false)));
        });
        return Fx.hbox(10, add, block, report);
    }
}
