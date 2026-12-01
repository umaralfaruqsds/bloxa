package com.bloxa.ui;

import com.bloxa.app.AppServices;
import com.bloxa.authentication.AuthService;
import com.bloxa.models.Avatars;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Welcome, sign in, sign up and account recovery. Accounts are the same Supabase identities used by Android.
 * Fields validate as you type (same rules as AuthService / the server); submit shows progress, then a clear
 * error or success state.
 */
public final class AuthView extends StackPane {
    private enum Mode { WELCOME, SIGN_IN, SIGN_UP, RECOVER, CHECK_EMAIL, RESET_SENT }

    static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    static final int PASSWORD_MIN = AuthService.PASSWORD_MIN;
    private static final String ERROR_ONLY = "error-only";
    private static final String PASSWORD_HINT = "10+ characters with upper- and lower-case letters and a number.";

    private final AppServices app;
    private final Runnable onSignedIn;
    private final VBox card = new VBox(16);
    private final HBox message = new HBox(10);
    private String rememberedEmail = "";

    public AuthView(AppServices app, Runnable onSignedIn) {
        this.app = app;
        this.onSignedIn = onSignedIn;
        getStyleClass().add("auth-root");

        card.getStyleClass().addAll("panel-raised", "auth-card");
        card.setPrefWidth(420);
        card.setMaxWidth(420);
        card.setMaxHeight(Region.USE_PREF_SIZE);

        HBox layout = new HBox(72, brandPanel(), card);
        layout.setAlignment(Pos.CENTER);
        getChildren().add(layout);
        show(app.auth.session().isEmpty() && hasSignedInBefore() ? Mode.SIGN_IN : Mode.WELCOME);
    }

    private static boolean hasSignedInBefore() {
        return java.util.prefs.Preferences.userRoot().node("com/bloxa/desktop").getBoolean("has_signed_in", false);
    }

    private static void markSignedIn() {
        java.util.prefs.Preferences.userRoot().node("com/bloxa/desktop").putBoolean("has_signed_in", true);
    }

    private Node brandPanel() {
        AvatarStage hero = new AvatarStage(240, 280);
        hero.render(List.of(
                entry(Avatars.Slot.SHIRT, "shirt_hoodie", "#7B61FF", "#5536E0"),
                entry(Avatars.Slot.PANTS, "pants_straight", "#252A35", "#1C2029"),
                entry(Avatars.Slot.SHOES, "shoes_sneaker", "#F3F4F7", "#A0A6B4"),
                entry(Avatars.Slot.HAIR, "hair_spiky", "#22D3EE", "#0EA5C4"),
                entry(Avatars.Slot.FACE, "face_smile", "#1F2430", "#FFFFFF"),
                entry(Avatars.Slot.BACK, "back_cape", "#22D3EE", "#0E7490")));
        VBox features = new VBox(12,
                feature(Icons.DISCOVER, "Moderator-reviewed games from independent creators"),
                feature(Icons.AVATAR, "One avatar and account on Desktop and Android"),
                feature(Icons.SHIELD, "No private chat, block & report everywhere"));
        features.getStyleClass().add("feature-row");
        Label headline = Fx.wrap("Play, build and share original games.", "display");
        headline.setMaxWidth(440);
        VBox v = new VBox(22, Brand.lockup(48, true), headline, features, hero);
        v.setAlignment(Pos.CENTER_LEFT);
        v.setMaxWidth(460);
        return v;
    }

    private static Node feature(String icon, String text) {
        return Fx.hbox(12, Icons.icon(icon, 18), Fx.label(text, "muted"));
    }

    private static Avatars.EquipmentEntry entry(Avatars.Slot slot, String shape, String p, String s) {
        return new Avatars.EquipmentEntry(slot, new Avatars.CatalogItem(UUID.nameUUIDFromBytes(shape.getBytes()), shape.replace('_', '-'), shape, slot,
                Avatars.Rarity.COMMON, new Avatars.Appearance(shape, p, s), false));
    }

    // ------------------------------------------------------------------ modes

    private void show(Mode mode) {
        message.getChildren().clear();
        message.setVisible(false);
        message.setManaged(false);
        card.getChildren().setAll(switch (mode) {
            case WELCOME -> welcome();
            case SIGN_IN -> signIn();
            case SIGN_UP -> signUp();
            case RECOVER -> recover();
            case CHECK_EMAIL -> done(Icons.MAIL, "Check your email", "We sent a confirmation link to " + rememberedEmail
                    + ". Open it, then come back and sign in.");
            case RESET_SENT -> done(Icons.LOCK, "Reset link sent", "If " + rememberedEmail
                    + " has a BLOXA account, you'll get an email with a link to choose a new password.");
        });
        Motion.popIn(card);
        Platform.runLater(() -> card.lookupAll(".text-field").stream().findFirst().ifPresent(Node::requestFocus));
    }

    private Node[] welcome() {
        Button create = Fx.button("Create an account", Icons.PLUS, "primary", "large");
        create.setMaxWidth(Double.MAX_VALUE);
        create.setOnAction(e -> show(Mode.SIGN_UP));
        Button signIn = Fx.button("I already have an account", null, "large");
        signIn.setMaxWidth(Double.MAX_VALUE);
        signIn.setOnAction(e -> show(Mode.SIGN_IN));
        return new Node[] {Fx.label("Welcome to BLOXA", "h1"),
                Fx.wrap("Discover games made by independent creators, dress up your avatar and play with friends.", "muted"),
                create, signIn,
                Fx.wrap("By continuing you agree to play kindly. BLOXA never asks for real money.", "small", "subtle")};
    }

    private Node[] signIn() {
        TextField email = emailField();
        PasswordInput password = new PasswordInput("Your password");
        Label emailErr = errLabel();
        Button submit = Fx.button("Sign in", null, "primary", "large");
        submit.setMaxWidth(Double.MAX_VALUE);
        submit.setDefaultButton(true);
        submit.setOnAction(e -> {
            boolean ok = check(email, emailErr, EMAIL.matcher(email.getText().strip()).matches(), "Enter a valid email address.");
            if (password.getText().isEmpty()) { error("Please enter your password."); ok = false; }
            if (!ok) return;
            rememberedEmail = email.getText().strip();
            Fx.then(Fx.busy(submit, app.ctx.async(() -> { app.auth.signIn(email.getText(), password.getText()); return true; })),
                    v -> { markSignedIn(); onSignedIn.run(); }, err -> error(err.getMessage()));
        });
        Hyperlink forgot = new Hyperlink("Forgot password?");
        forgot.setOnAction(e -> { rememberedEmail = email.getText().strip(); show(Mode.RECOVER); });
        Hyperlink create = new Hyperlink("Create one");
        create.setOnAction(e -> show(Mode.SIGN_UP));
        return new Node[] {back(), Fx.label("Sign in", "h1"), Fx.label("Welcome back! Use the same account as on Android.", "muted"),
                Fx.field("Email", email, emailErr), Fx.field("Password", password, null), Fx.hbox(0, Fx.spacer(), forgot),
                message, submit, Fx.hbox(6, Fx.label("New to BLOXA?", "muted"), create)};
    }

    private Node[] signUp() {
        TextField username = new TextField();
        username.setPromptText("e.g. pixel_pilot");
        Label userErr = hint("3–20 letters, numbers or underscores. This is public.");
        TextField display = new TextField();
        display.setPromptText("How friends see you");
        Label displayErr = hint("Optional · up to 32 characters");
        TextField email = emailField();
        Label emailErr = errLabel();
        PasswordInput password = new PasswordInput("At least " + PASSWORD_MIN + " characters");
        Label passErr = hint(PASSWORD_HINT);
        PasswordStrength meter = new PasswordStrength();
        password.textProperty().addListener((o, a, b) -> meter.update(b));

        username.textProperty().addListener((o, a, b) -> live(username, userErr, b.isEmpty() || AuthService.USERNAME.matcher(b.strip()).matches(),
                "Use 3–20 letters, numbers or underscores.", "3–20 letters, numbers or underscores. This is public."));
        display.textProperty().addListener((o, a, b) -> live(display, displayErr, b.strip().length() <= 32, "Up to 32 characters.", "Optional · up to 32 characters"));

        Button submit = Fx.button("Create account", null, "primary", "large");
        submit.setMaxWidth(Double.MAX_VALUE);
        submit.setDefaultButton(true);
        submit.setOnAction(e -> {
            boolean ok = check(username, userErr, AuthService.USERNAME.matcher(username.getText().strip()).matches(), "Use 3–20 letters, numbers or underscores.");
            ok &= check(display, displayErr, display.getText().strip().length() <= 32, "Up to 32 characters.");
            ok &= check(email, emailErr, EMAIL.matcher(email.getText().strip()).matches(), "Enter a valid email address.");
            var problem = AuthService.passwordProblem(password.getText());
            boolean passOk = problem.isEmpty();
            passErr.setText(problem.orElse(PASSWORD_HINT));
            passErr.getStyleClass().setAll("label", passOk ? "field-hint" : "field-error");
            password.setInvalid(!passOk);
            if (!ok || !passOk) return;
            rememberedEmail = email.getText().strip();
            Fx.then(Fx.busy(submit, app.ctx.async(() -> app.auth.signUp(email.getText(), password.getText(), username.getText().strip(), display.getText()))),
                    outcome -> {
                        markSignedIn();
                        if (outcome == AuthService.SignUpOutcome.SIGNED_IN) onSignedIn.run();
                        else show(Mode.CHECK_EMAIL);
                    }, err -> error(err.getMessage()));
        });
        Hyperlink signIn = new Hyperlink("Sign in");
        signIn.setOnAction(e -> show(Mode.SIGN_IN));
        HBox names = new HBox(12, Fx.field("Username", username, userErr), Fx.field("Display name", display, displayErr));
        names.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        ((VBox) names.getChildren().get(0)).setPrefWidth(180);
        ((VBox) names.getChildren().get(1)).setPrefWidth(180);
        userErr.setWrapText(true);
        displayErr.setWrapText(true);
        return new Node[] {back(), Fx.label("Create your account", "h1"), names, Fx.field("Email", email, emailErr),
                new VBox(6, Fx.label("Password", "field-label"), password, meter, passErr), message, submit,
                Fx.wrap("Never share personal information like your address, school or phone number.", "small", "subtle"),
                Fx.hbox(6, Fx.label("Already have an account?", "muted"), signIn)};
    }

    private Node[] recover() {
        TextField email = emailField();
        email.setText(rememberedEmail);
        Label emailErr = errLabel();
        Button submit = Fx.button("Send reset link", Icons.MAIL, "primary", "large");
        submit.setMaxWidth(Double.MAX_VALUE);
        submit.setDefaultButton(true);
        submit.setOnAction(e -> {
            if (!check(email, emailErr, EMAIL.matcher(email.getText().strip()).matches(), "Enter a valid email address.")) return;
            rememberedEmail = email.getText().strip();
            Fx.then(Fx.busy(submit, app.ctx.run(() -> app.auth.requestPasswordReset(email.getText()))), v -> show(Mode.RESET_SENT), err -> error(err.getMessage()));
        });
        Button back = Fx.button("Back to sign in", Icons.ARROW_LEFT, "ghost");
        back.setOnAction(e -> show(Mode.SIGN_IN));
        return new Node[] {Fx.hbox(0, back), Fx.label("Reset your password", "h1"),
                Fx.wrap("Enter the email you signed up with and we'll send you a secure link to choose a new password.", "muted"),
                Fx.field("Email", email, emailErr), message, submit};
    }

    private Node[] done(String icon, String title, String text) {
        Button signIn = Fx.button("Back to sign in", null, "primary", "large");
        signIn.setMaxWidth(Double.MAX_VALUE);
        signIn.setOnAction(e -> show(Mode.SIGN_IN));
        VBox top = new VBox(14, Fx.iconCircle(icon, 64, "success"), Fx.label(title, "h1"), Fx.wrap(text, "muted"));
        return new Node[] {top, signIn};
    }

    // ------------------------------------------------------------------ helpers

    private Node back() {
        Button b = Fx.button("Back", Icons.ARROW_LEFT, "ghost", "small");
        b.setOnAction(e -> show(Mode.WELCOME));
        return Fx.hbox(0, b);
    }

    private static TextField emailField() {
        TextField t = new TextField();
        t.setPromptText("you@example.com");
        t.setAccessibleText("Email");
        return t;
    }

    private static Label errLabel() {
        Label l = Fx.label("", "field-error");
        l.setUserData(ERROR_ONLY);
        l.setVisible(false);
        l.setManaged(false);
        return l;
    }

    private static Label hint(String s) { return Fx.label(s, "field-hint"); }

    private static boolean check(TextField f, Label err, boolean ok, String msg) {
        f.getStyleClass().remove("invalid");
        if (!ok) f.getStyleClass().add("invalid");
        if (ERROR_ONLY.equals(err.getUserData())) {      // hidden until there is an error
            err.setText(ok ? "" : msg);
            err.setVisible(!ok);
            err.setManaged(!ok);
        } else if (!ok) {                                 // hint line that turns into the error
            err.setText(msg);
            err.getStyleClass().setAll("label", "field-error");
        }
        return ok;
    }

    private static void live(TextField f, Label hint, boolean ok, String error, String normal) {
        f.getStyleClass().remove("invalid");
        if (!ok) f.getStyleClass().add("invalid");
        hint.setText(ok ? normal : error);
        hint.getStyleClass().setAll("label", ok ? "field-hint" : "field-error");
    }

    private void error(String text) {
        Label l = Fx.wrap(text, "error-text");
        HBox.setHgrow(l, Priority.ALWAYS);
        message.getChildren().setAll(Icons.icon(Icons.INFO, 16), l);
        message.setAlignment(Pos.CENTER_LEFT);
        message.setStyle("-fx-background-color: -bx-danger-soft; -fx-background-radius: 10; -fx-padding: 10 12 10 12;");
        message.getChildren().get(0).setStyle("-fx-opacity: 0.9;");
        message.setVisible(true);
        message.setManaged(true);
        message.setAccessibleText(text);
        Motion.fadeIn(message);
    }

    /** Password field with a show/hide toggle (the two fields share one text property). */
    static final class PasswordInput extends HBox {
        private final PasswordField hidden = new PasswordField();
        private final TextField visible = new TextField();
        private final Button eye = Fx.iconButton(Icons.EYE, "Show password");

        PasswordInput(String prompt) {
            getStyleClass().add("password-box");
            setAlignment(Pos.CENTER_LEFT);
            hidden.setPromptText(prompt);
            visible.setPromptText(prompt);
            hidden.setAccessibleText("Password");
            visible.setAccessibleText("Password (visible)");
            visible.textProperty().bindBidirectional(hidden.textProperty());
            visible.setVisible(false);
            visible.setManaged(false);
            HBox.setHgrow(hidden, Priority.ALWAYS);
            HBox.setHgrow(visible, Priority.ALWAYS);
            eye.setStyle("-fx-padding: 6;");
            eye.setFocusTraversable(true);
            eye.setOnAction(e -> {
                boolean show = !visible.isVisible();
                visible.setVisible(show);
                visible.setManaged(show);
                hidden.setVisible(!show);
                hidden.setManaged(!show);
                eye.setGraphic(Icons.icon(show ? Icons.EYE_OFF : Icons.EYE, 20));
                eye.setAccessibleText(show ? "Hide password" : "Show password");
                eye.getTooltip().setText(show ? "Hide password" : "Show password");
                (show ? visible : hidden).requestFocus();
                (show ? visible : hidden).end();
            });
            getChildren().addAll(hidden, visible, eye);
        }

        String getText() { return hidden.getText(); }

        javafx.beans.property.StringProperty textProperty() { return hidden.textProperty(); }

        void setInvalid(boolean invalid) {
            getStyleClass().remove("invalid");
            if (invalid) getStyleClass().add("invalid");
        }
    }

    /** Simple length/variety meter — guidance only; the server enforces the real policy. */
    static final class PasswordStrength extends HBox {
        private final Region[] bars = new Region[4];
        private final Label label = Fx.label("", "small", "subtle");

        PasswordStrength() {
            super(6);
            setAlignment(Pos.CENTER_LEFT);
            for (int i = 0; i < 4; i++) {
                bars[i] = new Region();
                bars[i].setPrefSize(48, 4);
                bars[i].setStyle("-fx-background-color: -bx-surface-3; -fx-background-radius: 999;");
                getChildren().add(bars[i]);
            }
            getChildren().add(label);
            update("");
        }

        static int score(String p) {
            if (p.length() < PASSWORD_MIN) return p.isEmpty() ? 0 : 1;
            int kinds = 0;
            if (p.matches(".*[a-z].*")) kinds++;
            if (p.matches(".*[A-Z].*")) kinds++;
            if (p.matches(".*[0-9].*")) kinds++;
            if (p.matches(".*[^A-Za-z0-9].*")) kinds++;
            return p.length() >= 16 || kinds >= 3 ? 4 : kinds >= 2 ? 3 : 2;
        }

        void update(String p) {
            int s = score(p);
            String color = s <= 1 ? "-bx-danger" : s == 2 ? "-bx-warning" : s == 3 ? "-bx-cyan" : "-bx-success";
            for (int i = 0; i < 4; i++) {
                bars[i].setStyle("-fx-background-radius: 999; -fx-background-color: " + (i < s ? color : "-bx-surface-3") + ";");
            }
            label.setText(switch (s) { case 0 -> ""; case 1 -> "Too short"; case 2 -> "Okay"; case 3 -> "Good"; default -> "Strong"; });
        }
    }
}
