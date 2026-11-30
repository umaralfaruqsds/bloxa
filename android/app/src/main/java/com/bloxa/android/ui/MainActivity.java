package com.bloxa.android.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RatingBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.bloxa.android.BloxaApplication;
import com.bloxa.android.NativeBridge;
import com.bloxa.android.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

import static com.bloxa.android.NativeBridge.args;

/**
 * Single-activity native UI. Every action is a C++ operation via NativeBridge; this class only renders the
 * returned JSON (shapes defined in shared/contracts) and forwards user input.
 */
public final class MainActivity extends Activity {
    private FrameLayout content;
    private LinearLayout nav;
    private TextView credits;
    private final Deque<Runnable> back = new ArrayDeque<>();
    private Runnable current;

    // ------------------------------------------------------------------ lifecycle
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String err = BloxaApplication.initError();
        if (err != null) {
            setContentView(Ui.stateMessage(this, "BLOXA can't start", err, null));
            return;
        }
        LinearLayout root = Ui.column(this, 0);
        root.setBackgroundColor(Ui.BG);
        LinearLayout top = Ui.row(this, 8);
        int p = Ui.dp(this, 16);
        top.setPadding(p, p, p, Ui.dp(this, 8));
        TextView brand = Ui.text(this, "BLOXA", 22, true, Ui.ACCENT);
        View spacer = new View(this);
        credits = Ui.text(this, "", 15, true, Ui.GOLD);
        top.addView(brand);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        top.addView(credits);
        content = new FrameLayout(this);
        nav = Ui.row(this, 0);
        nav.setBackgroundColor(Ui.SURFACE);
        root.addView(top);
        root.addView(content, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(nav, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 60)));
        setContentView(root);

        show(Ui.loading(this));
        NativeBridge.<Boolean>call("auth.restore", null, new NativeBridge.Callback<>() {
            public void ok(Boolean signedIn) { if (Boolean.TRUE.equals(signedIn)) signedIn(); else login(false); }
            public void error(NativeBridge.BloxaError e) { login(false); }
        });
    }

    @Override
    public void onBackPressed() {
        if (!back.isEmpty()) { current = back.pop(); current.run(); }
        else super.onBackPressed();
    }

    // ------------------------------------------------------------------ navigation helpers
    private void show(View v) {
        content.removeAllViews();
        content.addView(v);
    }

    private void go(Runnable screen, boolean push) {
        if (push && current != null) back.push(current);
        if (!push) back.clear();
        current = screen;
        screen.run();
    }

    private ScrollView page(String title, View... children) {
        LinearLayout col = Ui.column(this, 14);
        int p = Ui.dp(this, 16);
        col.setPadding(p, Ui.dp(this, 4), p, p);
        col.addView(Ui.h1(this, title));
        for (View c : children) col.addView(c);
        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        return sv;
    }

    private <T> void load(String op, JSONObject a, String title, java.util.function.Function<T, View> render) {
        show(page(title, Ui.loading(this)));
        NativeBridge.<T>call(op, a, new NativeBridge.Callback<>() {
            public void ok(T data) { show(page(title, render.apply(data))); }
            public void error(NativeBridge.BloxaError e) { show(page(title, Ui.error(MainActivity.this, e, () -> load(op, a, title, render)))); }
        });
    }

    private <T> void act(String op, JSONObject a, String okMessage, Runnable then) {
        NativeBridge.<T>call(op, a, new NativeBridge.Callback<>() {
            public void ok(T data) { if (okMessage != null) Ui.toast(MainActivity.this, okMessage); if (then != null) then.run(); }
            public void error(NativeBridge.BloxaError e) { Ui.toast(MainActivity.this, e.getMessage()); }
        });
    }

    private void navBar() {
        nav.removeAllViews();
        addTab("Home", R.drawable.ic_bx_home, this::home);
        addTab("Avatar", R.drawable.ic_bx_avatar, this::avatar);
        addTab("Store", R.drawable.ic_bx_store, this::store);
        addTab("Friends", R.drawable.ic_bx_friends, this::friends);
        addTab("Me", R.drawable.ic_bx_profile, this::me);
    }

    private void addTab(String label, int icon, Runnable screen) {
        LinearLayout tab = Ui.column(this, 2);
        tab.setGravity(Gravity.CENTER);
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        iv.setColorFilter(Ui.MUTED);
        tab.addView(iv, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        tab.addView(Ui.text(this, label, 11, false, Ui.MUTED));
        tab.setOnClickListener(v -> go(screen, false));
        nav.addView(tab, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
    }

    private void refreshCredits() {
        NativeBridge.<JSONObject>call("account.get", null, new NativeBridge.Callback<>() {
            public void ok(JSONObject d) {
                JSONObject v = d.optJSONObject("value");
                if (v != null) credits.setText(String.format("%,d credits", v.optJSONObject("wallet").optInt("balance")));
            }
            public void error(NativeBridge.BloxaError e) { }
        });
    }

    // ------------------------------------------------------------------ auth
    private void login(boolean signUp) {
        nav.removeAllViews();
        credits.setText("");
        EditText username = Ui.input(this, "Username (3-20 letters, numbers, _)", false);
        EditText display = Ui.input(this, "Display name", false);
        EditText email = Ui.input(this, "Email", false);
        EditText password = Ui.input(this, signUp ? "Password (10+ characters)" : "Password", true);
        TextView msg = Ui.muted(this, "");
        Button submit = Ui.button(this, signUp ? "Create account" : "Sign in", true, null);
        submit.setOnClickListener(v -> {
            submit.setEnabled(false);
            JSONObject a = signUp
                    ? args("email", email.getText().toString(), "password", password.getText().toString(),
                           "username", username.getText().toString().trim(), "display_name", display.getText().toString())
                    : args("email", email.getText().toString(), "password", password.getText().toString());
            NativeBridge.<Object>call(signUp ? "auth.sign_up" : "auth.sign_in", a, new NativeBridge.Callback<>() {
                public void ok(Object r) {
                    submit.setEnabled(true);
                    if (signUp && "confirmation_required".equals(r)) { msg.setTextColor(Ui.ACCENT); msg.setText("Check your email to confirm, then sign in."); }
                    else signedIn();
                }
                public void error(NativeBridge.BloxaError e) { submit.setEnabled(true); msg.setTextColor(Ui.DANGER); msg.setText(e.getMessage()); }
            });
        });
        Button toggle = Ui.button(this, signUp ? "I already have an account" : "Create a new account", false, v -> login(!signUp));
        LinearLayout card = Ui.card(this);
        card.addView(Ui.h2(this, signUp ? "Create your account" : "Welcome back"));
        if (signUp) { card.addView(username); card.addView(display); }
        card.addView(email);
        card.addView(password);
        card.addView(submit);
        card.addView(msg);
        card.addView(toggle);
        card.addView(Ui.muted(this, "One account for BLOXA on Android and Desktop. Never share personal information."));
        show(page("BLOXA", Ui.muted(this, "Build, play and share games."), card));
    }

    private void signedIn() {
        navBar();
        refreshCredits();
        go(this::home, false);
    }

    // ------------------------------------------------------------------ home / games
    private void home() {
        EditText search = Ui.input(this, "Search games", false);
        Button go = Ui.button(this, "Search", false, null);
        LinearLayout results = Ui.column(this, 10);
        LinearLayout bar = Ui.row(this, 8);
        bar.addView(search, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(go);
        show(page("Discover", bar, results));
        Runnable feed = () -> {
            results.removeAllViews();
            results.addView(Ui.loading(this));
            String q = search.getText().toString().trim();
            NativeBridge.<JSONObject>call(q.isEmpty() ? "games.home" : "games.discover", q.isEmpty() ? null : args("search", q),
                    new NativeBridge.Callback<>() {
                        public void ok(JSONObject d) {
                            results.removeAllViews();
                            if (d.optBoolean("from_cache")) results.addView(Ui.muted(MainActivity.this, "Offline — showing saved games"));
                            JSONArray games = d.has("value") ? d.optJSONArray("value") : d.optJSONArray("items");
                            if (games == null || games.length() == 0) results.addView(Ui.stateMessage(MainActivity.this, "No games found", "Published games will appear here.", null));
                            for (int i = 0; games != null && i < games.length(); i++) results.addView(gameRow(games.optJSONObject(i)));
                        }
                        public void error(NativeBridge.BloxaError e) { results.removeAllViews(); results.addView(Ui.error(MainActivity.this, e, null)); }
                    });
        };
        go.setOnClickListener(v -> feed.run());
        feed.run();
    }

    private View gameRow(JSONObject g) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.h2(this, g.optString("title")));
        JSONObject dev = g.optJSONObject("developer");
        if (dev != null) card.addView(Ui.muted(this, "by " + dev.optString("display_name")));
        String rating = g.isNull("rating_avg") ? "no ratings" : g.optString("rating_avg") + " ★";
        card.addView(Ui.muted(this, g.optLong("play_count") + " plays · " + g.optInt("favorite_count") + " favorites · " + rating));
        card.setOnClickListener(v -> go(() -> game(g.optString("id")), true));
        return card;
    }

    private void game(String id) {
        this.<JSONObject>load("games.get", args("id", id), "Game", d -> {
            JSONObject g = d.optJSONObject("game");
            boolean[] fav = {d.optBoolean("favorite")};
            LinearLayout col = Ui.column(this, 12);
            col.addView(Ui.h1(this, g.optString("title")));
            col.addView(Ui.body(this, g.optString("description").isEmpty() ? "No description yet." : g.optString("description")));
            Button play = Ui.button(this, "Play — runtime arrives in V2.1", true, null);
            play.setEnabled(false);
            Button favorite = Ui.button(this, fav[0] ? "Favorited" : "Favorite", false, null);
            favorite.setOnClickListener(v -> act("games.favorite", args("game_id", id, "favorite", !fav[0]), null, () -> {
                fav[0] = !fav[0];
                favorite.setText(fav[0] ? "Favorited" : "Favorite");
            }));
            Button report = Ui.button(this, "Report game", false, v -> report("report.game", "game_id", id));
            RatingBar stars = new RatingBar(this);
            stars.setNumStars(5);
            stars.setStepSize(1);
            stars.setRating(5);
            EditText review = Ui.input(this, "Write a kind review", false);
            Button post = Ui.button(this, "Post review", true, v -> act("games.review",
                    args("game_id", id, "rating", (int) stars.getRating(), "body", review.getText().toString()), "Review saved", () -> game(id)));
            col.addView(play);
            col.addView(favorite);
            col.addView(Ui.h2(this, "Reviews"));
            LinearLayout reviews = Ui.column(this, 8);
            col.addView(stars);
            col.addView(review);
            col.addView(post);
            col.addView(reviews);
            col.addView(report);
            NativeBridge.<JSONArray>call("games.reviews", args("game_id", id), new NativeBridge.Callback<>() {
                public void ok(JSONArray list) {
                    if (list.length() == 0) reviews.addView(Ui.muted(MainActivity.this, "No reviews yet."));
                    for (int i = 0; i < list.length(); i++) {
                        JSONObject r = list.optJSONObject(i);
                        JSONObject author = r.optJSONObject("author");
                        LinearLayout c = Ui.card(MainActivity.this);
                        c.addView(Ui.text(MainActivity.this, (author != null ? author.optString("display_name") : "Player") + "  " + stars(r.optInt("rating")), 14, true, Ui.TEXT));
                        c.addView(Ui.body(MainActivity.this, r.optString("body")));
                        reviews.addView(c);
                    }
                }
                public void error(NativeBridge.BloxaError e) { reviews.addView(Ui.muted(MainActivity.this, e.getMessage())); }
            });
            return col;
        });
    }

    private void report(String op, String key, String id) {
        String[] reasons = {"harassment", "inappropriate_content", "cheating", "scam", "impersonation", "personal_information", "other"};
        new AlertDialog.Builder(this).setTitle("Report to moderators").setItems(reasons,
                (d, which) -> act(op, args(key, id, "reason", reasons[which], "details", ""), "Thanks — moderators will review it.", null)).show();
    }

    // ------------------------------------------------------------------ avatar
    private void avatar() {
        show(page("Avatar", Ui.loading(this)));
        NativeBridge.<JSONObject>call("avatar.inventory", null, new NativeBridge.Callback<>() {
            public void ok(JSONObject inv) {
                AvatarView preview = new AvatarView(MainActivity.this);
                renderMine(preview);
                LinearLayout items = Ui.column(MainActivity.this, 8);
                JSONArray list = inv.optJSONArray("value");
                for (int i = 0; list != null && i < list.length(); i++) {
                    JSONObject item = list.optJSONObject(i).optJSONObject("item");
                    LinearLayout row = Ui.row(MainActivity.this, 10);
                    row.setBackground(Ui.rounded(MainActivity.this, Ui.SURFACE, Ui.BORDER, 10));
                    int p = Ui.dp(MainActivity.this, 10);
                    row.setPadding(p, p, p, p);
                    TextView name = Ui.body(MainActivity.this, item.optString("name") + "  ·  " + item.optString("slot"));
                    row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                    row.addView(Ui.button(MainActivity.this, "Wear", true, v -> act("avatar.equip", args("item_id", item.optString("id")), null, () -> renderMine(preview))));
                    items.addView(row);
                }
                LinearLayout previewBox = Ui.card(MainActivity.this);
                previewBox.setGravity(Gravity.CENTER_HORIZONTAL);
                previewBox.addView(preview, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(MainActivity.this, 260)));
                previewBox.addView(Ui.muted(MainActivity.this, "Looks the same on Desktop."));
                show(page("Avatar", previewBox, Ui.h2(MainActivity.this, "Your items"), items));
            }
            public void error(NativeBridge.BloxaError e) { show(page("Avatar", Ui.error(MainActivity.this, e, MainActivity.this::avatar))); }
        });
    }

    private void renderMine(AvatarView view) {
        NativeBridge.<JSONObject>call("avatar.render", null, new NativeBridge.Callback<>() {
            public void ok(JSONObject r) { view.setRender(r); }
            public void error(NativeBridge.BloxaError e) { Ui.toast(MainActivity.this, e.getMessage()); }
        });
    }

    // ------------------------------------------------------------------ store
    private void store() {
        this.<JSONObject>load("store.items", null, "Marketplace", d -> {
            LinearLayout col = Ui.column(this, 10);
            col.addView(Ui.muted(this, "Spend credits you earn by playing. No real money, ever."));
            col.addView(Ui.button(this, "Claim daily reward", true, v -> act("store.daily_reward", null, "Daily reward claimed!", this::refreshCredits)));
            JSONArray items = d.optJSONArray("value");
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject m = items.optJSONObject(i);
                JSONObject item = m.optJSONObject("item");
                String intent = UUID.randomUUID().toString(); // one idempotency key per purchase intent
                LinearLayout card = Ui.card(this);
                card.addView(Ui.h2(this, item.optString("name")));
                card.addView(Ui.muted(this, item.optString("rarity") + " · " + item.optString("slot")));
                card.addView(Ui.button(this, String.format("Buy for %,d credits", m.optInt("price_credits")), true, v ->
                        new AlertDialog.Builder(this).setMessage("Buy " + item.optString("name") + "?")
                                .setPositiveButton("Buy", (dlg, w) -> act("store.purchase",
                                        args("marketplace_item_id", m.optString("id"), "idempotency_key", intent), "Purchased!", this::refreshCredits))
                                .setNegativeButton("Cancel", null).show()));
                col.addView(card);
            }
            return col;
        });
    }

    // ------------------------------------------------------------------ friends
    private void friends() {
        this.<JSONObject>load("friends.list", null, "Friends", d -> {
            LinearLayout col = Ui.column(this, 10);
            EditText name = Ui.input(this, "Add a friend by username", false);
            col.addView(name);
            col.addView(Ui.button(this, "Send request", true, v -> act("friends.request", args("username", name.getText().toString().trim()), "Request sent", this::friends)));
            JSONArray list = d.optJSONArray("value");
            if (list == null || list.length() == 0) col.addView(Ui.stateMessage(this, "No friends yet", "Send a request using a player's exact username.", null));
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject f = list.optJSONObject(i);
                JSONObject u = f.optJSONObject("user");
                LinearLayout card = Ui.card(this);
                card.addView(Ui.h2(this, u.optString("display_name")));
                card.addView(Ui.muted(this, "@" + u.optString("username") + " · " + f.optString("direction")));
                LinearLayout actions = Ui.row(this, 8);
                switch (f.optString("direction")) {
                    case "incoming":
                        actions.addView(Ui.button(this, "Accept", true, v -> act("friends.respond", args("id", f.optString("id"), "accept", true), null, this::friends)));
                        actions.addView(Ui.button(this, "Decline", false, v -> act("friends.respond", args("id", f.optString("id"), "accept", false), null, this::friends)));
                        break;
                    case "outgoing":
                        actions.addView(Ui.button(this, "Cancel", false, v -> act("friends.remove", args("user_id", u.optString("id")), null, this::friends)));
                        break;
                    default:
                        actions.addView(Ui.button(this, "Remove", false, v -> act("friends.remove", args("user_id", u.optString("id")), null, this::friends)));
                        actions.addView(Ui.button(this, "Block", false, v -> act("users.block", args("user_id", u.optString("id")), "Blocked", this::friends)));
                        actions.addView(Ui.button(this, "Report", false, v -> report("report.user", "user_id", u.optString("id"))));
                }
                card.addView(actions);
                col.addView(card);
            }
            return col;
        });
    }

    // ------------------------------------------------------------------ me: profile, settings, library, notifications, developer
    private void me() {
        this.<JSONObject>load("account.get", null, "Me", d -> {
            JSONObject acc = d.optJSONObject("value");
            JSONObject p = acc.optJSONObject("profile");
            JSONObject s = acc.optJSONObject("settings");
            LinearLayout col = Ui.column(this, 12);
            if (d.optBoolean("from_cache")) col.addView(Ui.muted(this, "Offline — showing saved profile"));
            EditText display = Ui.input(this, "Display name", false);
            display.setText(p.optString("display_name"));
            EditText bio = Ui.input(this, "Bio", false);
            bio.setText(p.isNull("bio") ? "" : p.optString("bio"));
            LinearLayout profile = Ui.card(this);
            profile.addView(Ui.h2(this, "@" + p.optString("username")));
            profile.addView(display);
            profile.addView(bio);
            profile.addView(Ui.button(this, "Save profile", true, v -> act("profile.update",
                    args("display_name", display.getText().toString().trim(), "bio", bio.getText().toString().trim()), "Saved — updates on Desktop too", null)));
            col.addView(profile);

            CheckBox requests = new CheckBox(this);
            requests.setText("Allow friend requests");
            requests.setTextColor(Ui.TEXT);
            requests.setChecked(s.optBoolean("allow_friend_requests"));
            requests.setOnCheckedChangeListener((b, on) -> act("settings.update", args("allow_friend_requests", on), null, null));
            LinearLayout settings = Ui.card(this);
            settings.addView(Ui.h2(this, "Settings"));
            settings.addView(requests);
            col.addView(settings);

            col.addView(Ui.button(this, "Library", false, v -> go(this::library, true)));
            col.addView(Ui.button(this, "Notifications", false, v -> go(this::notifications, true)));
            col.addView(Ui.button(this, "Developer", false, v -> go(this::developer, true)));
            col.addView(Ui.button(this, "Sign out", false, v -> act("auth.sign_out", null, null, () -> login(false))));
            return col;
        });
    }

    private void library() {
        this.<JSONObject>load("games.library", null, "Library", d -> {
            LinearLayout col = Ui.column(this, 10);
            JSONArray games = d.optJSONArray("value");
            if (games == null || games.length() == 0) col.addView(Ui.stateMessage(this, "Your library is empty", "Favorite games to keep them here.", null));
            for (int i = 0; games != null && i < games.length(); i++) col.addView(gameRow(games.optJSONObject(i)));
            return col;
        });
    }

    private void notifications() {
        this.<JSONObject>load("notifications.list", null, "Notifications", d -> {
            LinearLayout col = Ui.column(this, 8);
            col.addView(Ui.button(this, "Mark all read", false, v -> act("notifications.read_all", null, null, this::notifications)));
            JSONArray list = d.optJSONArray("value");
            if (list == null || list.length() == 0) col.addView(Ui.stateMessage(this, "You're all caught up", "", null));
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject n = list.optJSONObject(i);
                LinearLayout card = Ui.card(this);
                card.addView(Ui.text(this, describe(n), 15, n.isNull("read_at"), Ui.TEXT));
                card.addView(Ui.muted(this, shortTime(n.optString("created_at"))));
                col.addView(card);
            }
            return col;
        });
    }

    static String shortTime(String iso) {
        String s = iso.replace('T', ' ');
        return s.length() >= 16 ? s.substring(0, 16) : s;
    }

    static String stars(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) sb.append(i < n ? '★' : '☆');
        return sb.toString();
    }

    static String describe(JSONObject n) {
        JSONObject p = n.optJSONObject("payload");
        switch (n.optString("kind")) {
            case "friend_request": return "You have a new friend request";
            case "friend_accepted": return "Your friend request was accepted";
            case "game_approved": return "\"" + (p != null ? p.optString("title") : "Your game") + "\" is now live";
            case "game_rejected": return "Your game needs changes before publishing";
            case "developer_approved": return "You're now a BLOXA developer!";
            case "developer_rejected": return "Your developer application was not approved";
            case "moderation_notice": return "A moderator took action" + (p != null && p.has("reason") ? ": " + p.optString("reason") : "");
            case "reward_granted": return "You earned " + (p != null ? p.optInt("amount") : 0) + " credits";
            default: return p != null ? p.optString("message", "Message from BLOXA") : "Message from BLOXA";
        }
    }

    private void developer() {
        this.<JSONObject>load("dev.state", null, "Developer", d -> {
            LinearLayout col = Ui.column(this, 10);
            JSONObject perms = d.optJSONObject("permissions");
            JSONObject prof = d.optJSONObject("profile");
            if (perms != null && perms.optBoolean("can_publish")) {
                col.addView(Ui.muted(this, "Create games and submit packages from BLOXA Desktop. Your games:"));
                LinearLayout list = Ui.column(this, 8);
                col.addView(list);
                NativeBridge.<JSONArray>call("dev.games", null, new NativeBridge.Callback<>() {
                    public void ok(JSONArray games) {
                        if (games.length() == 0) list.addView(Ui.muted(MainActivity.this, "No games yet."));
                        for (int i = 0; i < games.length(); i++) {
                            JSONObject g = games.optJSONObject(i);
                            LinearLayout c = Ui.card(MainActivity.this);
                            c.addView(Ui.h2(MainActivity.this, g.optString("title")));
                            c.addView(Ui.muted(MainActivity.this, g.optString("status") + " · " + g.optLong("play_count") + " plays"));
                            list.addView(c);
                        }
                    }
                    public void error(NativeBridge.BloxaError e) { list.addView(Ui.muted(MainActivity.this, e.getMessage())); }
                });
            } else if (prof != null) {
                col.addView(Ui.h2(this, prof.optString("studio_name")));
                col.addView(Ui.body(this, "Application status: " + prof.optString("application_status")));
            } else {
                EditText studio = Ui.input(this, "Studio name", false);
                EditText about = Ui.input(this, "What games do you want to make?", false);
                col.addView(Ui.muted(this, "A moderator reviews every developer application and every game version."));
                col.addView(studio);
                col.addView(about);
                col.addView(Ui.button(this, "Apply", true, v -> act("dev.apply",
                        args("studio_name", studio.getText().toString(), "about", about.getText().toString()), "Application sent!", this::developer)));
            }
            return col;
        });
    }
}
