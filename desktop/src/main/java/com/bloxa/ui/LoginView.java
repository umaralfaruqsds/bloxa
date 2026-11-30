package com.bloxa.ui;

import com.bloxa.app.AppServices;
import com.bloxa.authentication.AuthService;
import com.bloxa.models.Avatars;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.UUID;

/** Sign in / create account. Accounts are the same Supabase identities used by Android. */
public final class LoginView extends StackPane {
    private final AppServices app;
    private final Runnable onSignedIn;
    private final VBox form = new VBox(12);
    private final Label message = new Label();
    private boolean signUpMode;

    public LoginView(AppServices app, Runnable onSignedIn) {
        this.app = app;
        this.onSignedIn = onSignedIn;
        message.setWrapText(true);
        message.setMaxWidth(340);

        AvatarCanvas hero = new AvatarCanvas(220);
        hero.render(List.of(
                entry(Avatars.Slot.SHIRT, "shirt_hoodie", "#14B8A6", "#0F766E"),
                entry(Avatars.Slot.PANTS, "pants_straight", "#2F4A7A", "#203558"),
                entry(Avatars.Slot.SHOES, "shoes_sneaker", "#F5F5F5", "#9CA3AF"),
                entry(Avatars.Slot.HAIR, "hair_spiky", "#3B82F6", "#1D4ED8"),
                entry(Avatars.Slot.FACE, "face_smile", "#1F2430", "#FFFFFF"),
                entry(Avatars.Slot.BACK, "back_cape", "#FB7185", "#BE123C")));
        VBox brand = new VBox(16, Fx.label("BLOXA", "brand"), hero,
                Fx.label("Build, play and share games.", "h2"),
                Fx.label("One account across BLOXA for Android and Desktop.", "muted"));
        brand.setAlignment(Pos.CENTER_LEFT);

        form.setPrefWidth(360);
        form.setMaxWidth(360);
        form.setMaxHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        form.getStyleClass().add("card");
        buildForm();

        HBox layout = new HBox(80, brand, form);
        layout.setAlignment(Pos.CENTER);
        getChildren().add(layout);
    }

    private static Avatars.EquipmentEntry entry(Avatars.Slot slot, String shape, String p, String s) {
        return new Avatars.EquipmentEntry(slot, new Avatars.CatalogItem(UUID.randomUUID(), shape.replace('_', '-'), shape, slot,
                Avatars.Rarity.COMMON, new Avatars.Appearance(shape, p, s), false));
    }

    private void buildForm() {
        form.getChildren().clear();
        message.setText("");
        TextField email = new TextField();
        email.setPromptText("Email");
        PasswordField password = new PasswordField();
        password.setPromptText(signUpMode ? "Password (10+ characters)" : "Password");
        TextField username = new TextField();
        username.setPromptText("Username (3-20 letters, numbers, _)");
        TextField displayName = new TextField();
        displayName.setPromptText("Display name");

        Button submit = Fx.button(signUpMode ? "Create account" : "Sign in", null, "primary");
        submit.setMaxWidth(Double.MAX_VALUE);
        submit.setDefaultButton(true);
        Hyperlink toggle = new Hyperlink(signUpMode ? "I already have an account" : "Create a new account");
        toggle.setOnAction(e -> { signUpMode = !signUpMode; buildForm(); });
        Hyperlink forgot = new Hyperlink("Forgot password?");
        forgot.setOnAction(e -> Fx.then(app.ctx.async(() -> { app.auth.requestPasswordReset(email.getText()); return true; }),
                ok -> showInfo("If that email has an account, a reset link is on its way.")));

        form.getChildren().add(Fx.label(signUpMode ? "Create your account" : "Welcome back", "h2"));
        if (signUpMode) form.getChildren().addAll(username, displayName);
        form.getChildren().addAll(email, password, submit, message, toggle);
        if (!signUpMode) form.getChildren().add(forgot);
        if (signUpMode) {
            form.getChildren().add(Fx.label("By creating an account you agree to play kindly. Never share personal information "
                    + "like your address, school or phone number.", "muted", "small"));
            ((Label) form.getChildren().get(form.getChildren().size() - 1)).setWrapText(true);
        }

        submit.setOnAction(e -> {
            message.getStyleClass().setAll("label", "error-text");
            message.setText("");
            if (signUpMode) {
                Fx.then(Fx.busy(submit, app.ctx.async(() -> app.auth.signUp(email.getText(), password.getText(),
                        username.getText().strip(), displayName.getText()))), outcome -> {
                    if (outcome == AuthService.SignUpOutcome.SIGNED_IN) onSignedIn.run();
                    else showInfo("Check your email to confirm your account, then sign in.");
                }, err -> message.setText(err.getMessage()));
            } else {
                Fx.then(Fx.busy(submit, app.ctx.async(() -> { app.auth.signIn(email.getText(), password.getText()); return true; })),
                        ok -> onSignedIn.run(), err -> message.setText(err.getMessage()));
            }
        });
    }

    private void showInfo(String text) {
        message.getStyleClass().setAll("label", "success-text");
        message.setText(text);
    }
}
