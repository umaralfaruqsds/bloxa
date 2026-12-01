package com.bloxa.android.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import com.bloxa.android.BuildConfig;
import com.bloxa.android.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.bloxa.android.NativeBridge.args;

/** Me hub, own profile, Settings and the Developer dashboard. */
final class AccountScreens {
    private final MainActivity m;

    AccountScreens(MainActivity m) { this.m = m; }

    /** Restores a page by its saved key (process death / configuration restore). */
    void openByKey(String key) {
        switch (key) {
            case "library": m.push(key, m.play::library); break;
            case "inventory": m.push(key, m.style::inventory); break;
            case "friends": m.push(key, m.social::friends); break;
            case "notifications": m.push(key, m.social::notifications); break;
            case "settings": m.push(key, this::settings); break;
            case "developer": m.push(key, this::developer); break;
            case "my_profile": m.push(key, this::myProfile); break;
            case "transactions": m.push(key, m.style::transactions); break;
            default: break;
        }
    }

    private Switch toggle(boolean on, String description) {
        Switch s = new Switch(m);
        s.setChecked(on);
        s.setContentDescription(description);
        s.setThumbTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {Ui.ON_ACCENT, Ui.MUTED}));
        s.setTrackTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {Ui.ACCENT, Ui.SURFACE_3}));
        s.setMinHeight(Ui.dp(m, 48));
        return s;
    }

    private View settingRow(String title, String detail, View control) {
        LinearLayout r = Ui.row(m, 12);
        r.setMinimumHeight(Ui.dp(m, 56));
        LinearLayout t = Ui.column(m, 2);
        t.addView(Ui.h3(m, title));
        if (detail != null) t.addView(Ui.muted(m, detail));
        r.addView(t, Ui.weight(1));
        if (control != null) r.addView(control);
        return r;
    }

    /** Server-side setting toggle; reverts (without re-sending) if the save fails. */
    private Switch serverToggle(boolean on, String description, String field) {
        Switch s = toggle(on, description);
        boolean[] reverting = {false};
        s.setOnCheckedChangeListener((b, checked) -> {
            if (reverting[0]) return;
            m.call("settings.update", args(field, checked), d -> m.toast("Saved — syncs to Desktop too", false), e -> {
                m.toast(e.getMessage(), true);
                reverting[0] = true;
                s.setChecked(!checked);
                reverting[0] = false;
            });
        });
        return s;
    }

    // ------------------------------------------------------------------ me hub

    void me() {
        m.load("Me", "account.get", null, (JSONObject d) -> {
            JSONObject acc = d.optJSONObject("value");
            JSONObject p = acc.optJSONObject("profile");
            LinearLayout head = Ui.card(m);
            LinearLayout top = Ui.row(m, 14);
            top.addView(Ui.initials(m, p.optString("display_name"), 64));
            LinearLayout n = Ui.column(m, 2);
            n.addView(Ui.text(m, p.optString("display_name"), Ui.Type.H1, Ui.TEXT));
            n.addView(Ui.muted(m, "@" + p.optString("username")));
            n.addView(Ui.text(m, String.format(Locale.getDefault(), "◆ %,d credits", acc.optJSONObject("wallet").optInt("balance")), Ui.Type.SMALL, Ui.CYAN));
            top.addView(n, Ui.weight(1));
            head.addView(top, Ui.matchWidth());
            head.addView(Ui.button(m, "Edit profile", Ui.Variant.SECONDARY, R.drawable.ic_bx_edit, v -> m.push("my_profile", this::myProfile)), Ui.matchWidth());

            LinearLayout menu = Ui.column(m, 8);
            menu.addView(item(R.drawable.ic_bx_library, "Library", "Saved and recently viewed games", () -> m.push("library", m.play::library)), Ui.matchWidth());
            menu.addView(item(R.drawable.ic_bx_inventory, "Inventory", "Items you own", () -> m.push("inventory", m.style::inventory)), Ui.matchWidth());
            menu.addView(item(R.drawable.ic_bx_friends, "Friends", "Friends, requests and blocked players", () -> m.push("friends", m.social::friends)), Ui.matchWidth());
            menu.addView(item(R.drawable.ic_bx_bell, "Notifications", "Activity and rewards", () -> m.push("notifications", m.social::notifications)), Ui.matchWidth());
            menu.addView(item(R.drawable.ic_bx_code, "Developer", "Your studio and games", () -> m.push("developer", this::developer)), Ui.matchWidth());
            menu.addView(item(R.drawable.ic_bx_settings, "Settings", "Account, privacy, notifications", () -> m.push("settings", this::settings)), Ui.matchWidth());
            Button signOut = Ui.button(m, "Sign out", Ui.Variant.DANGER, R.drawable.ic_bx_logout,
                    v -> m.confirm("Sign out?", "You'll need your email and password to sign in again on this device.", "Sign out", true, m::signOut));
            List<View> all = new ArrayList<>();
            if (d.optBoolean("from_cache")) all.add(m.play.offlineBanner());
            all.add(head);
            all.add(menu);
            all.add(signOut);
            return m.scroll(all.toArray(new View[0]));
        });
    }

    private View item(int icon, String title, String detail, Runnable open) {
        LinearLayout r = Ui.listRow(m, v -> open.run(), title);
        r.addView(Ui.iconCircle(m, icon, 40, Ui.ACCENT_HOVER));
        LinearLayout t = Ui.column(m, 2);
        t.addView(Ui.h3(m, title));
        t.addView(Ui.oneLine(Ui.muted(m, detail)));
        r.addView(t, Ui.weight(1));
        r.addView(Ui.icon(m, R.drawable.ic_bx_chevron_right, 18, Ui.SUBTLE));
        return r;
    }

    // ------------------------------------------------------------------ own profile

    void myProfile() {
        m.load("Profile", "account.get", null, (JSONObject d) -> {
            JSONObject acc = d.optJSONObject("value");
            JSONObject p = acc.optJSONObject("profile");
            JSONObject s = acc.optJSONObject("settings");
            AvatarView avatar = new AvatarView(m);
            View stage = m.style.stage(avatar, 260);
            m.style.render(avatar, null);

            EditText display = Ui.input(m, "Display name", false);
            display.setText(p.optString("display_name"));
            EditText username = Ui.input(m, "Username", false);
            username.setText(p.optString("username"));
            TextView userHint = Ui.subtle(m, "3–20 letters, numbers or underscores");
            EditText bio = Ui.input(m, "A short bio", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            bio.setText(p.isNull("bio") ? "" : p.optString("bio"));
            bio.setMinLines(3);
            bio.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(200)});
            Button save = Ui.button(m, "Save profile", Ui.Variant.PRIMARY, R.drawable.ic_bx_check, null);
            save.setOnClickListener(v -> {
                String u = username.getText().toString().trim();
                boolean badUser = !u.matches("^[A-Za-z0-9_]{3,20}$");
                boolean badDisplay = display.getText().toString().trim().isEmpty() || display.getText().toString().trim().length() > 32;
                Ui.invalid(m, username, badUser);
                Ui.invalid(m, display, badDisplay);
                userHint.setTextColor(badUser ? Ui.DANGER : Ui.SUBTLE);
                if (badUser || badDisplay) { m.toast("Please fix the highlighted fields.", true); return; }
                JSONObject a = args("display_name", display.getText().toString().trim(), "bio", bio.getText().toString().trim());
                if (!u.equals(p.optString("username"))) try { a.put("username", u); } catch (org.json.JSONException ignored) { }
                m.act(save, "profile.update", a, "Profile saved — updates on Desktop too", x -> m.refreshCredits());
            });
            LinearLayout form = Ui.card(m);
            form.addView(Ui.h2(m, "Edit profile"));
            form.addView(Ui.field(m, "Display name", display, null), Ui.matchWidth());
            form.addView(Ui.field(m, "Username", username, userHint), Ui.matchWidth());
            form.addView(Ui.field(m, "Bio", bio, Ui.subtle(m, "Up to 200 characters")), Ui.matchWidth());
            form.addView(save, Ui.matchWidth());
            form.addView(Ui.subtle(m, "Keep it safe: don't share your real name, school, address or phone number."));

            LinearLayout privacy = Ui.card(m);
            privacy.addView(Ui.h2(m, "Privacy"));
            privacy.addView(settingRow("Allow friend requests", "When off, nobody can send you new requests.",
                    serverToggle(s.optBoolean("allow_friend_requests"), "Allow friend requests", "allow_friend_requests")), Ui.matchWidth());
            return m.scroll(stage, Ui.button(m, "Edit avatar", Ui.Variant.SECONDARY, R.drawable.ic_bx_edit, v -> m.goTab(MainActivity.Tab.AVATAR)), form, privacy);
        });
    }

    // ------------------------------------------------------------------ settings

    void settings() {
        m.load("Settings", "account.get", null, (JSONObject d) -> {
            JSONObject s = d.optJSONObject("value").optJSONObject("settings");
            LinearLayout account = Ui.card(m);
            account.addView(Ui.h2(m, "Account"));
            TextView email = Ui.muted(m, "…");
            m.call("auth.state", null, (JSONObject st) -> email.setText(st.optString("email")), e -> { });
            account.addView(settingRow("Email", null, null));
            account.addView(email);
            Button reset = Ui.button(m, "Email me a password reset link", Ui.Variant.NEUTRAL, R.drawable.ic_bx_mail, null);
            reset.setOnClickListener(v -> m.act(reset, "auth.reset_password", args("email", email.getText().toString()),
                    "If that email has an account, a reset link is on its way.", null));
            account.addView(reset, Ui.matchWidth());

            LinearLayout appearance = Ui.card(m);
            appearance.addView(Ui.h2(m, "Appearance"));
            appearance.addView(Ui.muted(m, "BLOXA for Android uses the dark theme. This choice applies to BLOXA Desktop and syncs to your account."));
            List<View> themes = new ArrayList<>();
            String theme = s.optString("theme", "system");
            for (String t : new String[] {"system", "dark", "light"}) {
                themes.add(Ui.chip(m, "Desktop: " + Ui.cap(t), t.equals(theme), v -> m.act(null, "settings.update", args("theme", t),
                        "Desktop theme saved", x -> m.push("settings", this::settings))));
            }
            appearance.addView(Ui.chipRow(m, themes));
            appearance.addView(settingRow("Motion", Ui.reducedMotion(m) ? "Animations are off (system setting)." : "Follows Android's \"Remove animations\" setting.", null));

            LinearLayout notif = Ui.card(m);
            notif.addView(Ui.h2(m, "Notifications"));
            notif.addView(settingRow("Friend requests", "When someone sends or accepts a request.",
                    serverToggle(s.optBoolean("notify_friend_requests"), "Friend request notifications", "notify_friend_requests")), Ui.matchWidth());
            notif.addView(settingRow("My games", "Reviews and moderation decisions about your games.",
                    serverToggle(s.optBoolean("notify_game_updates"), "Game update notifications", "notify_game_updates")), Ui.matchWidth());
            notif.addView(settingRow("Rewards & safety", "Always delivered.", null));

            LinearLayout privacy = Ui.card(m);
            privacy.addView(Ui.h2(m, "Privacy & safety"));
            privacy.addView(settingRow("Allow friend requests", "When off, nobody can send you new requests.",
                    serverToggle(s.optBoolean("allow_friend_requests"), "Allow friend requests", "allow_friend_requests")), Ui.matchWidth());
            privacy.addView(Ui.button(m, "Blocked players", Ui.Variant.NEUTRAL, R.drawable.ic_bx_block, v -> m.push("friends", m.social::friends)), Ui.matchWidth());
            privacy.addView(Ui.muted(m, "BLOXA has no private chat or voice. Block or report any player from their profile — moderators review every report."));

            LinearLayout app = Ui.card(m);
            app.addView(Ui.h2(m, "Application"));
            app.addView(settingRow("Version", "BLOXA for Android " + BuildConfig.VERSION_NAME, null));
            Button clear = Ui.button(m, "Clear offline data", Ui.Variant.NEUTRAL, R.drawable.ic_bx_close, v -> m.confirm("Clear offline data?",
                    "Removes data saved for offline use on this device, including your recently viewed list. Your account is not affected.", "Clear", true,
                    () -> m.act(null, "app.clear_cache", null, "Offline data cleared", null)));
            app.addView(clear, Ui.matchWidth());
            app.addView(Ui.button(m, "Sign out", Ui.Variant.DANGER, R.drawable.ic_bx_logout,
                    v -> m.confirm("Sign out?", "You'll need your email and password to sign in again.", "Sign out", true, m::signOut)), Ui.matchWidth());
            return m.scroll(account, appearance, notif, privacy, app);
        });
    }

    // ------------------------------------------------------------------ developer

    void developer() {
        m.load("Developer", "dev.state", null, (JSONObject d) -> {
            JSONObject perms = d.optJSONObject("permissions");
            JSONObject prof = d.optJSONObject("profile");
            if (perms != null && perms.optBoolean("can_publish")) return dashboard(prof, perms);
            if (prof != null) return status(prof);
            return applyForm();
        });
    }

    private View applyForm() {
        EditText studio = Ui.input(m, "Studio name", false);
        EditText about = Ui.input(m, "What games do you want to make?", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        about.setMinLines(3);
        EditText site = Ui.input(m, "https:// (optional)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        Button submit = Ui.button(m, "Submit application", Ui.Variant.PRIMARY, R.drawable.ic_bx_check, null);
        submit.setOnClickListener(v -> {
            String s = studio.getText().toString().trim(), w = site.getText().toString().trim();
            if (s.length() < 2 || s.length() > 40) { Ui.invalid(m, studio, true); m.toast("Studio names are 2–40 characters.", true); return; }
            if (!w.isEmpty() && !w.startsWith("https://")) { Ui.invalid(m, site, true); m.toast("Websites must start with https://", true); return; }
            m.act(submit, "dev.apply", args("studio_name", s, "about", about.getText().toString(), "website", w), "Application sent!", x -> developer());
        });
        LinearLayout steps = Ui.card(m);
        steps.addView(Ui.h3(m, "How it works"));
        steps.addView(step(R.drawable.ic_bx_edit, "Apply", "Tell moderators about your studio."));
        steps.addView(step(R.drawable.ic_bx_shield, "Get approved", "A moderator reviews every application."));
        steps.addView(step(R.drawable.ic_bx_upload, "Publish", "Upload packages from BLOXA Desktop; every version is reviewed."));
        LinearLayout form = Ui.card(m);
        form.addView(Ui.h2(m, "Become a BLOXA developer"));
        form.addView(Ui.field(m, "Studio name", studio, null), Ui.matchWidth());
        form.addView(Ui.field(m, "About", about, null), Ui.matchWidth());
        form.addView(Ui.field(m, "Website", site, null), Ui.matchWidth());
        form.addView(submit, Ui.matchWidth());
        return m.scroll(steps, form);
    }

    private View step(int icon, String title, String text) {
        LinearLayout r = Ui.row(m, 12);
        r.addView(Ui.iconCircle(m, icon, 36, Ui.ACCENT_HOVER));
        LinearLayout t = Ui.column(m, 2);
        t.addView(Ui.h3(m, title));
        t.addView(Ui.muted(m, text));
        r.addView(t, Ui.weight(1));
        return r;
    }

    private View status(JSONObject prof) {
        boolean rejected = "rejected".equals(prof.optString("application_status"));
        LinearLayout c = Ui.card(m);
        LinearLayout top = Ui.row(m, 12);
        top.addView(Ui.iconCircle(m, rejected ? R.drawable.ic_bx_info : R.drawable.ic_bx_clock, 44, rejected ? Ui.WARNING : Ui.ACCENT_HOVER));
        LinearLayout t = Ui.column(m, 2);
        t.addView(Ui.h2(m, prof.optString("studio_name")));
        t.addView(Ui.muted(m, "Application " + prof.optString("application_status")));
        top.addView(t, Ui.weight(1));
        c.addView(top, Ui.matchWidth());
        c.addView(Ui.body(m, prof.isNull("review_note") ? "We'll notify you as soon as a moderator has reviewed it." : "Moderator note: " + prof.optString("review_note")));
        if (rejected) c.addView(Ui.button(m, "Apply again", Ui.Variant.PRIMARY, R.drawable.ic_bx_edit, v -> m.setPage("Developer", applyForm())), Ui.matchWidth());
        return m.scroll(c);
    }

    private View dashboard(JSONObject prof, JSONObject perms) {
        LinearLayout head = Ui.row(m, 12);
        head.addView(Ui.iconCircle(m, R.drawable.ic_bx_code, 44, Ui.ACCENT_HOVER));
        LinearLayout t = Ui.column(m, 2);
        t.addView(Ui.h2(m, prof != null ? prof.optString("studio_name") : "Your studio"));
        t.addView(Ui.tag(m, "Approved developer", Ui.SUCCESS));
        head.addView(t, Ui.weight(1));
        LinearLayout tiles = Ui.column(m, 0);
        LinearLayout list = Ui.column(m, 10);
        list.addView(Ui.loading(m));
        m.call("dev.games", null, (JSONArray games) -> {
            long plays = 0, favs = 0, live = 0;
            for (int i = 0; i < games.length(); i++) {
                JSONObject g = games.optJSONObject(i);
                plays += g.optLong("play_count");
                favs += g.optInt("favorite_count");
                if ("published".equals(g.optString("status"))) live++;
            }
            List<View> cells = new ArrayList<>();
            cells.add(tile(games.length() + " / " + perms.optInt("max_games"), "Games"));
            cells.add(tile(String.valueOf(live), "Published"));
            cells.add(tile(Ui.compact(plays), "Total plays"));
            cells.add(tile(Ui.compact(favs), "Favorites"));
            tiles.addView(Ui.grid(m, cells, 2, 10), Ui.matchWidth());
            list.removeAllViews();
            if (games.length() == 0) list.addView(Ui.stateMessage(m, R.drawable.ic_bx_grid, "No games yet", "Create games and upload packages from BLOXA Desktop.", null));
            for (int i = 0; i < games.length(); i++) {
                JSONObject g = games.optJSONObject(i);
                LinearLayout r = Ui.listRow(m, v -> m.push("dev_game:" + g.optString("id"), () -> devGame(g)), "Manage " + g.optString("title"));
                CoverView cover = new CoverView(m, 16f / 9f, 10);
                cover.setGame(g.optString("id"), g.optString("title"), g.isNull("thumbnail_url") ? null : g.optString("thumbnail_url"), true);
                r.addView(cover, new LinearLayout.LayoutParams(Ui.dp(m, 88), -2));
                LinearLayout meta = Ui.column(m, 4);
                meta.addView(Ui.oneLine(Ui.h3(m, g.optString("title"))));
                meta.addView(Ui.muted(m, Ui.compact(g.optLong("play_count")) + " plays · " + g.optInt("favorite_count") + " favorites"));
                r.addView(meta, Ui.weight(1));
                r.addView(statusTag(g.optString("status")));
                list.addView(r, Ui.matchWidth());
            }
        }, e -> { list.removeAllViews(); list.addView(Ui.error(m, e, this::developer)); });
        return m.scroll(head, tiles, Ui.sectionHeader(m, "Your games", null, null), list,
                Ui.subtle(m, "Create games and submit .bloxa packages from BLOXA Desktop. Every version is reviewed before players can see it."));
    }

    private View tile(String value, String caption) {
        LinearLayout c = Ui.column(m, 4);
        c.setBackground(Ui.rounded(m, Ui.SURFACE, Ui.BORDER, 14));
        int p = Ui.dp(m, 14);
        c.setPadding(p, p, p, p);
        c.addView(Ui.muted(m, caption));
        c.addView(Ui.text(m, value, Ui.Type.H1, Ui.TEXT));
        return c;
    }

    private View statusTag(String status) {
        int color;
        switch (status) {
            case "published": case "approved": color = Ui.SUCCESS; break;
            case "pending": case "submitted": color = Ui.WARNING; break;
            case "rejected": case "removed": color = Ui.DANGER; break;
            default: color = Ui.SUBTLE;
        }
        return Ui.tag(m, "submitted".equals(status) ? "In review" : Ui.cap(status), color);
    }

    private void devGame(JSONObject g) {
        LinearLayout chartCard = Ui.card(m);
        chartCard.addView(Ui.h2(m, "Plays · last 30 days"));
        TextView summary = Ui.muted(m, "Loading…");
        chartCard.addView(summary);
        BarChartView chart = new BarChartView(m);
        chartCard.addView(chart, new LinearLayout.LayoutParams(-1, Ui.dp(m, 160)));
        LinearLayout versions = Ui.card(m);
        versions.addView(Ui.h2(m, "Versions"));
        LinearLayout vlist = Ui.column(m, 8);
        versions.addView(vlist, Ui.matchWidth());
        versions.addView(Ui.subtle(m, "Submit new versions from BLOXA Desktop."));
        CoverView cover = new CoverView(m, 16f / 9f, 16);
        cover.setGame(g.optString("id"), g.optString("title"), g.isNull("thumbnail_url") ? null : g.optString("thumbnail_url"), true);
        LinearLayout head = Ui.row(m, 8);
        head.addView(Ui.text(m, g.optString("title"), Ui.Type.H1, Ui.TEXT), Ui.weight(1));
        head.addView(statusTag(g.optString("status")));
        m.setPage("Manage game", m.scroll(cover, head, chartCard, versions));
        m.call("dev.stats", args("game_id", g.optString("id")), (JSONArray stats) -> {
            int[] plays = new int[stats.length()];
            int total = 0, favs = 0;
            for (int i = 0; i < stats.length(); i++) {
                JSONObject s = stats.optJSONObject(stats.length() - 1 - i); // oldest first
                plays[i] = s.optInt("plays");
                total += plays[i];
                favs += s.optInt("favorites");
            }
            chart.setValues(plays);
            chart.setContentDescription("Bar chart of daily plays: " + total + " plays in the last 30 days");
            summary.setText(stats.length() == 0 ? "No activity recorded yet." : total + " plays and " + favs + " new favorites in the last 30 days");
        }, e -> summary.setText(e.getMessage()));
        m.call("dev.versions", args("game_id", g.optString("id")), (JSONArray list) -> {
            if (list.length() == 0) vlist.addView(Ui.muted(m, "No versions yet."));
            for (int i = 0; i < list.length(); i++) {
                JSONObject v = list.optJSONObject(i);
                LinearLayout r = Ui.row(m, 10);
                LinearLayout t = Ui.column(m, 2);
                t.addView(Ui.h3(m, "v" + v.optString("version_label")));
                t.addView(Ui.oneLine(Ui.muted(m, v.optString("changelog").isEmpty() ? "No changelog" : v.optString("changelog"))));
                r.addView(t, Ui.weight(1));
                r.addView(statusTag(v.optString("status")));
                vlist.addView(r, Ui.matchWidth());
            }
        }, e -> vlist.addView(Ui.muted(m, e.getMessage())));
    }

    /** Minimal bar chart (accent bars, baseline) — avoids pulling in a charting library. */
    static final class BarChartView extends View {
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint base = new Paint();
        private int[] values = new int[0];
        private final RectF r = new RectF();

        BarChartView(Context c) {
            super(c);
            bar.setColor(Ui.ACCENT);
            base.setColor(Ui.BORDER);
        }

        void setValues(int[] v) { values = v; invalidate(); }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            c.drawRect(0, h - 2, w, h, base);
            if (values.length == 0) return;
            int max = 1;
            for (int v : values) max = Math.max(max, v);
            float slot = w / values.length, gap = Math.max(2, slot * 0.2f), radius = Math.min(8, (slot - gap) / 2);
            for (int i = 0; i < values.length; i++) {
                float bh = (h - 6) * values[i] / max;
                r.set(i * slot + gap / 2, h - 2 - bh, (i + 1) * slot - gap / 2, h - 2);
                c.drawRoundRect(r, radius, radius, bar);
            }
        }
    }
}
