package com.bloxa.android.ui;

import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.bloxa.android.R;

import org.json.JSONObject;

import java.util.regex.Pattern;

import static com.bloxa.android.NativeBridge.args;

/** Welcome, sign in, sign up and account recovery. Same Supabase accounts as Desktop; validation lives in C++. */
final class AuthScreens {
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{3,20}$");
    private final MainActivity m;

    AuthScreens(MainActivity m) { this.m = m; }

    private ScrollView frame(View... children) {
        LinearLayout col = Ui.column(m, 18);
        // Keep forms readable on tablets/landscape: content column at most 560dp wide, centred.
        // Recomputed from the real width on every size change (rotation, split screen) — auth pages aren't rebuilt.
        final int minSide = Ui.dp(m, 24), maxContent = Ui.dp(m, 560), top = Ui.dp(m, 56), bottom = Ui.dp(m, 32);
        col.setPadding(minSide, top, minSide, bottom);
        LinearLayout brand = Ui.row(m, 10);
        ImageView mark = new ImageView(m);
        mark.setImageResource(R.drawable.ic_bloxa_mark);
        brand.addView(mark, new LinearLayout.LayoutParams(Ui.dp(m, 36), Ui.dp(m, 36)));
        brand.addView(Ui.text(m, "BLOXA", Ui.Type.H1, Ui.TEXT));
        col.addView(brand);
        for (View c : children) col.addView(c, Ui.matchWidth());
        ScrollView sv = new ScrollView(m);
        sv.setFillViewport(true);
        sv.addView(col);
        sv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int side = Math.max(minSide, (r - l - maxContent) / 2);
            if (col.getPaddingLeft() != side) col.post(() -> col.setPadding(side, top, side, bottom));
        });
        sv.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[] {Ui.soft(Ui.ACCENT, 0.22f), Ui.BG, Ui.BG}));
        return sv;
    }

    private TextView message() {
        TextView t = Ui.body(m, "");
        t.setVisibility(View.GONE);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
        int p = Ui.dp(m, 12);
        t.setPadding(p, p, p, p);
        return t;
    }

    private void showError(TextView t, String text) {
        t.setText(text);
        t.setTextColor(Ui.DANGER);
        t.setBackground(Ui.rounded(m, Ui.soft(Ui.DANGER, 0.14f), 0, 12));
        t.setVisibility(View.VISIBLE);
    }

    private static TextWatcher after(Runnable r) {
        return new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { r.run(); }
        };
    }

    // ------------------------------------------------------------------ screens

    void welcome() {
        LinearLayout features = Ui.column(m, 12);
        features.addView(feature(R.drawable.ic_bx_discover, "Moderator-reviewed games from independent creators"));
        features.addView(feature(R.drawable.ic_bx_avatar, "One avatar and account on Android and Desktop"));
        features.addView(feature(R.drawable.ic_bx_shield, "No private chat — block & report everywhere"));
        Button create = Ui.button(m, "Create an account", Ui.Variant.PRIMARY, R.drawable.ic_bx_plus, v -> signUp());
        Button have = Ui.button(m, "I already have an account", Ui.Variant.NEUTRAL, 0, v -> signIn(null));
        TextView headline = Ui.text(m, "Play, build and share original games.", Ui.Type.DISPLAY, Ui.TEXT);
        m.setBarePage(frame(headline, features, spacerView(), create, have,
                Ui.subtle(m, "By continuing you agree to play kindly. BLOXA never asks for real money.")));
    }

    private View spacerView() {
        // android.widget.Space, NOT a plain View: a plain View with WRAP_CONTENT takes ALL remaining height
        // (View.getDefaultSize returns the AT_MOST size), which pushed the buttons off-screen at 0 px.
        android.widget.Space v = new android.widget.Space(m);
        v.setMinimumHeight(Ui.dp(m, 24));
        return v;
    }

    private View feature(int icon, String text) {
        LinearLayout r = Ui.row(m, 12);
        r.addView(Ui.iconCircle(m, icon, 36, Ui.CYAN));
        r.addView(Ui.text(m, text, Ui.Type.BODY, Ui.MUTED), Ui.weight(1));
        return r;
    }

    void signIn(String prefill) {
        EditText email = Ui.input(m, "you@example.com", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        if (prefill != null) email.setText(prefill);
        email.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        FrameLayout pw = Ui.passwordInput(m, "Your password");
        EditText password = Ui.passwordField(pw);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE);
        TextView msg = message();
        Button submit = Ui.button(m, "Sign in", Ui.Variant.PRIMARY, 0, null);
        submit.setOnClickListener(v -> {
            String e = email.getText().toString().trim();
            boolean bad = !EMAIL.matcher(e).matches();
            Ui.invalid(m, email, bad);
            if (bad) { showError(msg, "Enter a valid email address."); return; }
            if (password.getText().length() == 0) { showError(msg, "Please enter your password."); return; }
            msg.setVisibility(View.GONE);
            submit.setEnabled(false);
            submit.setText("Signing in…");
            m.hideKeyboard();
            m.call("auth.sign_in", args("email", e, "password", password.getText().toString()), d -> m.onSignedIn(),
                    err -> { submit.setEnabled(true); submit.setText("Sign in"); showError(msg, err.getMessage()); });
        });
        password.setOnEditorActionListener((tv, id, ev) -> { if (id == EditorInfo.IME_ACTION_DONE) { submit.performClick(); return true; } return false; });
        Button forgot = Ui.button(m, "Forgot password?", Ui.Variant.GHOST, 0, v -> recover(email.getText().toString().trim()));
        Button create = Ui.button(m, "Create a new account", Ui.Variant.GHOST, 0, v -> signUp());
        LinearLayout card = Ui.card(m);
        card.setPadding(Ui.dp(m, 20), Ui.dp(m, 20), Ui.dp(m, 20), Ui.dp(m, 20));
        card.addView(Ui.h1(m, "Sign in"));
        card.addView(Ui.muted(m, "Use the same account as on BLOXA Desktop."));
        card.addView(Ui.field(m, "Email", email, null), Ui.matchWidth());
        card.addView(Ui.field(m, "Password", pw, null), Ui.matchWidth());
        card.addView(msg, Ui.matchWidth());
        card.addView(submit, Ui.matchWidth());
        LinearLayout links = Ui.row(m, 0);
        links.setGravity(Gravity.CENTER);
        links.addView(forgot);
        links.addView(create);
        card.addView(links, Ui.matchWidth());
        m.setBarePage(frame(back(), card), this::welcome);
    }

    void signUp() {
        EditText username = Ui.input(m, "e.g. pixel_pilot", false);
        TextView userHint = Ui.subtle(m, "3–20 letters, numbers or underscores. This is public.");
        EditText display = Ui.input(m, "How friends see you", false);
        TextView displayHint = Ui.subtle(m, "Optional · up to 32 characters");
        EditText email = Ui.input(m, "you@example.com", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        FrameLayout pw = Ui.passwordInput(m, "Choose a password");
        EditText password = Ui.passwordField(pw);
        TextView passHint = Ui.subtle(m, "10+ characters with upper- and lower-case letters and a number.");
        TextView msg = message();

        username.addTextChangedListener(after(() -> {
            String u = username.getText().toString().trim();
            boolean ok = u.isEmpty() || USERNAME.matcher(u).matches();
            Ui.invalid(m, username, !ok);
            userHint.setTextColor(ok ? Ui.SUBTLE : Ui.DANGER);
        }));
        password.addTextChangedListener(after(() -> {
            String p = password.getText().toString();
            if (p.isEmpty()) { passHint.setTextColor(Ui.SUBTLE); return; }
            // live policy feedback from the C++ core (same rule as Desktop and the server config)
            m.call("auth.check_password", args("password", p), (JSONObject r) -> {
                if (!p.equals(password.getText().toString())) return;
                boolean ok = r.optBoolean("ok");
                passHint.setText(ok ? "Strong enough ✓" : r.optString("message"));
                passHint.setTextColor(ok ? Ui.SUCCESS : Ui.WARNING);
            }, e -> { });
        }));

        Button submit = Ui.button(m, "Create account", Ui.Variant.PRIMARY, 0, null);
        submit.setOnClickListener(v -> {
            String u = username.getText().toString().trim(), e = email.getText().toString().trim();
            boolean badUser = !USERNAME.matcher(u).matches(), badMail = !EMAIL.matcher(e).matches(),
                    badDisplay = display.getText().toString().trim().length() > 32;
            Ui.invalid(m, username, badUser);
            Ui.invalid(m, email, badMail);
            Ui.invalid(m, display, badDisplay);
            if (badUser || badMail || badDisplay) { showError(msg, "Please fix the highlighted fields."); return; }
            msg.setVisibility(View.GONE);
            submit.setEnabled(false);
            submit.setText("Creating account…");
            m.hideKeyboard();
            m.call("auth.sign_up", args("email", e, "password", password.getText().toString(), "username", u,
                    "display_name", display.getText().toString().trim()), (Object r) -> {
                if ("confirmation_required".equals(r)) done(R.drawable.ic_bx_mail, "Check your email",
                        "We sent a confirmation link to " + e + ". Open it, then come back and sign in.", e);
                else m.onSignedIn();
            }, err -> { submit.setEnabled(true); submit.setText("Create account"); showError(msg, err.getMessage()); });
        });
        LinearLayout card = Ui.card(m);
        card.setPadding(Ui.dp(m, 20), Ui.dp(m, 20), Ui.dp(m, 20), Ui.dp(m, 20));
        card.addView(Ui.h1(m, "Create your account"));
        card.addView(Ui.field(m, "Username", username, userHint), Ui.matchWidth());
        card.addView(Ui.field(m, "Display name", display, displayHint), Ui.matchWidth());
        card.addView(Ui.field(m, "Email", email, null), Ui.matchWidth());
        card.addView(Ui.field(m, "Password", pw, passHint), Ui.matchWidth());
        card.addView(msg, Ui.matchWidth());
        card.addView(submit, Ui.matchWidth());
        card.addView(Ui.subtle(m, "Never share personal information like your address, school or phone number."));
        card.addView(Ui.button(m, "I already have an account", Ui.Variant.GHOST, 0, v -> signIn(null)), Ui.matchWidth());
        m.setBarePage(frame(back(), card), this::welcome);
    }

    void recover(String prefill) {
        EditText email = Ui.input(m, "you@example.com", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setText(prefill == null ? "" : prefill);
        TextView msg = message();
        Button submit = Ui.button(m, "Send reset link", Ui.Variant.PRIMARY, R.drawable.ic_bx_mail, null);
        submit.setOnClickListener(v -> {
            String e = email.getText().toString().trim();
            if (!EMAIL.matcher(e).matches()) { Ui.invalid(m, email, true); showError(msg, "Enter a valid email address."); return; }
            submit.setEnabled(false);
            m.call("auth.reset_password", args("email", e), d -> done(R.drawable.ic_bx_lock, "Reset link sent",
                    "If " + e + " has a BLOXA account, you'll get an email with a link to choose a new password.", e),
                    err -> { submit.setEnabled(true); showError(msg, err.getMessage()); });
        });
        LinearLayout card = Ui.card(m);
        card.setPadding(Ui.dp(m, 20), Ui.dp(m, 20), Ui.dp(m, 20), Ui.dp(m, 20));
        card.addView(Ui.h1(m, "Reset your password"));
        card.addView(Ui.muted(m, "Enter the email you signed up with and we'll send you a secure link."));
        card.addView(Ui.field(m, "Email", email, null), Ui.matchWidth());
        card.addView(msg, Ui.matchWidth());
        card.addView(submit, Ui.matchWidth());
        m.setBarePage(frame(backTo(() -> signIn(email.getText().toString().trim())), card), () -> signIn(email.getText().toString().trim()));
    }

    private void done(int icon, String title, String text, String email) {
        LinearLayout card = Ui.card(m);
        card.setPadding(Ui.dp(m, 20), Ui.dp(m, 24), Ui.dp(m, 20), Ui.dp(m, 20));
        card.addView(Ui.iconCircle(m, icon, 64, Ui.SUCCESS));
        card.addView(Ui.h1(m, title));
        card.addView(Ui.body(m, text));
        card.addView(Ui.button(m, "Back to sign in", Ui.Variant.PRIMARY, 0, v -> signIn(email)), Ui.matchWidth());
        m.setBarePage(frame(card), () -> signIn(email));
    }

    private View back() { return backTo(this::welcome); }

    private View backTo(Runnable r) {
        LinearLayout row = Ui.row(m, 0);
        Button b = Ui.button(m, "Back", Ui.Variant.GHOST, R.drawable.ic_bx_arrow_left, v -> r.run());
        row.addView(b);
        return row;
    }

}
