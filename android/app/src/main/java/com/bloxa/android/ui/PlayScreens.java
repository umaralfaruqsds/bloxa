package com.bloxa.android.ui;

import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bloxa.android.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.bloxa.android.NativeBridge.args;

/** Home, Discover, Game details and Library. */
final class PlayScreens {
    private final MainActivity m;

    PlayScreens(MainActivity m) { this.m = m; }

    // ------------------------------------------------------------------ shared pieces

    View gameCard(JSONObject g) {
        LinearLayout card = Ui.column(m, 0);
        card.setBackground(Ui.pressable(m, Ui.SURFACE, Ui.BORDER, 16));
        CoverView cover = new CoverView(m, 16f / 9f, 16);
        cover.setGame(g.optString("id"), g.optString("title"), g.isNull("thumbnail_url") ? null : g.optString("thumbnail_url"), true);
        card.addView(cover, Ui.matchWidth());
        LinearLayout meta = Ui.column(m, 4);
        int p = Ui.dp(m, 12);
        meta.setPadding(p, Ui.dp(m, 10), p, p);
        meta.addView(Ui.oneLine(Ui.h3(m, g.optString("title"))));
        JSONObject dev = g.optJSONObject("developer");
        meta.addView(Ui.oneLine(Ui.muted(m, dev != null ? dev.optString("display_name") : "Independent")));
        String rating = g.isNull("rating_avg") ? "New" : String.format(Locale.ROOT, "%.1f", g.optDouble("rating_avg"));
        meta.addView(Ui.oneLine(Ui.subtle(m, "▶ " + Ui.compact(g.optLong("play_count")) + "   ♥ " + Ui.compact(g.optInt("favorite_count")) + "   ★ " + rating)));
        card.addView(meta, Ui.matchWidth());
        card.setOnClickListener(v -> m.openGame(g.optString("id")));
        card.setContentDescription(g.optString("title") + ", " + Ui.compact(g.optLong("play_count")) + " plays. Open game.");
        return card;
    }

    View gameGrid(JSONArray games) {
        List<View> cells = new ArrayList<>();
        for (int i = 0; games != null && i < games.length(); i++) cells.add(gameCard(games.optJSONObject(i)));
        return Ui.grid(m, cells, Math.max(2, Ui.columns(m, 170)), 12);
    }

    static String categoryLabel(JSONArray cats, int id) {
        for (int i = 0; cats != null && i < cats.length(); i++) if (cats.optJSONObject(i).optInt("id") == id) return cats.optJSONObject(i).optString("name");
        return null;
    }

    static int categoryIcon(String slug) {
        switch (slug == null ? "" : slug) {
            case "adventure": return R.drawable.ic_bx_mountain;
            case "obby": return R.drawable.ic_bx_fire;
            case "puzzle": return R.drawable.ic_bx_puzzle;
            case "racing": return R.drawable.ic_bx_flag;
            case "simulation": return R.drawable.ic_bx_monitor;
            case "sports": return R.drawable.ic_bx_trophy;
            case "building": return R.drawable.ic_bx_grid;
            case "arcade": return R.drawable.ic_bx_sparkle;
            default: return R.drawable.ic_bx_discover;
        }
    }

    // ------------------------------------------------------------------ home

    void home() {
        LinearLayout welcome = Ui.column(m, 0);
        LinearLayout featured = Ui.column(m, 12);
        LinearLayout recent = Ui.column(m, 12);
        LinearLayout recommended = Ui.column(m, 12);
        LinearLayout categories = Ui.column(m, 12);
        featured.addView(Ui.loading(m));
        m.setPage("Home", m.scroll(welcome, featured, recent, recommended, categories));

        m.call("account.get", null, (JSONObject d) -> {
            JSONObject acc = d.optJSONObject("value");
            if (acc == null) return;
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            String greet = h < 5 ? "Up late" : h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening";
            LinearLayout hero = Ui.column(m, 10);
            hero.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    new int[] {Ui.soft(Ui.ACCENT, 0.28f), Ui.SURFACE, Ui.soft(Ui.CYAN, 0.12f)}) {{ setCornerRadius(Ui.dp(m, 20)); setStroke(Ui.dp(m, 1), Ui.BORDER); }});
            int p = Ui.dp(m, 20);
            hero.setPadding(p, p, p, p);
            hero.addView(Ui.text(m, greet, Ui.Type.OVERLINE, Ui.SUBTLE));
            hero.addView(Ui.text(m, acc.optJSONObject("profile").optString("display_name"), Ui.Type.DISPLAY, Ui.TEXT));
            hero.addView(Ui.muted(m, String.format(Locale.getDefault(), "You have %,d credits.", acc.optJSONObject("wallet").optInt("balance"))));
            LinearLayout actions = Ui.row(m, 10);
            Button daily = Ui.button(m, "Daily reward", Ui.Variant.PRIMARY, R.drawable.ic_bx_gift, null);
            daily.setOnClickListener(v -> m.act(daily, "store.daily_reward", null, null, (JSONObject r) -> {
                m.toast("+" + r.optJSONObject("transaction").optInt("amount") + " credits!", false);
                m.refreshCredits();
            }));
            actions.addView(daily, Ui.weight(1));
            actions.addView(Ui.button(m, "Avatar", Ui.Variant.SECONDARY, R.drawable.ic_bx_avatar, v -> m.goTab(MainActivity.Tab.AVATAR)), Ui.weight(1));
            hero.addView(actions, Ui.matchWidth());
            welcome.addView(hero, Ui.matchWidth());
        }, e -> { });

        Set<String> shown = new HashSet<>();
        m.call("games.home", null, (JSONObject d) -> {
            featured.removeAllViews();
            JSONArray games = d.optJSONArray("value");
            if (d.optBoolean("from_cache")) featured.addView(offlineBanner());
            if (games == null || games.length() == 0) {
                featured.addView(Ui.stateMessage(m, R.drawable.ic_bx_sparkle, "No games published yet", "Approved games appear here.", null));
                return;
            }
            JSONObject top = games.optJSONObject(0);
            shown.add(top.optString("id"));
            featured.addView(Ui.sectionHeader(m, "Featured", "See all", v -> m.goTab(MainActivity.Tab.DISCOVER)), Ui.matchWidth());
            featured.addView(featureCard(top), Ui.matchWidth());
            List<View> more = new ArrayList<>();
            for (int i = 1; i < games.length() && i < 10; i++) { shown.add(games.optJSONObject(i).optString("id")); more.add(gameCard(games.optJSONObject(i))); }
            if (!more.isEmpty()) featured.addView(Ui.rail(m, more, 200));
            loadRail(recommended, "Top rated", "top_rated", shown);
        }, e -> { featured.removeAllViews(); featured.addView(Ui.error(m, e, this::home)); });

        m.call("games.recent", null, (JSONArray list) -> {
            if (list.length() == 0) return;
            List<View> cells = new ArrayList<>();
            for (int i = 0; i < list.length(); i++) cells.add(gameCard(list.optJSONObject(i)));
            recent.addView(Ui.sectionHeader(m, "Jump back in", "Library", v -> m.push("library", this::library)), Ui.matchWidth());
            recent.addView(Ui.rail(m, cells, 200));
        }, e -> { });

        m.call("games.categories", null, (JSONObject d) -> {
            JSONArray cats = d.optJSONArray("value");
            if (cats == null || cats.length() == 0) return;
            List<View> tiles = new ArrayList<>();
            for (int i = 0; i < cats.length(); i++) {
                JSONObject c = cats.optJSONObject(i);
                LinearLayout t = Ui.listRow(m, v -> m.openDiscover(null, c.optInt("id")), "Browse " + c.optString("name"));
                t.addView(Ui.icon(m, categoryIcon(c.optString("slug")), 20, Ui.ACCENT_HOVER));
                t.addView(Ui.oneLine(Ui.h3(m, c.optString("name"))), Ui.weight(1));
                tiles.add(t);
            }
            categories.addView(Ui.sectionHeader(m, "Categories", null, null), Ui.matchWidth());
            categories.addView(Ui.grid(m, tiles, 2, 10), Ui.matchWidth());
        }, e -> { });
    }

    private View featureCard(JSONObject g) {
        FrameLayout f = new FrameLayout(m);
        CoverView cover = new CoverView(m, 16f / 10f, 20);
        cover.setGame(g.optString("id"), g.optString("title"), g.isNull("thumbnail_url") ? null : g.optString("thumbnail_url"), false);
        f.addView(cover);
        View shade = new View(m);
        android.graphics.drawable.GradientDrawable sd = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[] {Ui.soft(0xFF050609, 0.9f), 0x00000000});
        sd.setCornerRadius(Ui.dp(m, 20));
        shade.setBackground(sd);
        f.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout text = Ui.column(m, 4);
        int p = Ui.dp(m, 18);
        text.setPadding(p, p, p, p);
        text.addView(Ui.tag(m, "Featured", Ui.ACCENT_HOVER));
        text.addView(Ui.text(m, g.optString("title"), Ui.Type.H1, Ui.TEXT));
        JSONObject dev = g.optJSONObject("developer");
        text.addView(Ui.muted(m, (dev != null ? dev.optString("display_name") + " · " : "") + Ui.compact(g.optLong("play_count")) + " plays"));
        f.addView(text, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        f.setForeground(Ui.pressable(m, 0x00000000, 0, 20));
        f.setOnClickListener(v -> m.openGame(g.optString("id")));
        f.setContentDescription("Featured: " + g.optString("title"));
        return f;
    }

    private void loadRail(LinearLayout into, String title, String sort, Set<String> exclude) {
        m.call("games.discover", args("sort", sort), (JSONObject d) -> {
            JSONArray items = d.optJSONArray("items");
            List<View> cells = new ArrayList<>();
            for (int i = 0; items != null && i < items.length(); i++) {
                if (!exclude.contains(items.optJSONObject(i).optString("id"))) cells.add(gameCard(items.optJSONObject(i)));
            }
            if (cells.isEmpty()) return;
            into.addView(Ui.sectionHeader(m, title, "See all", v -> m.goTab(MainActivity.Tab.DISCOVER)), Ui.matchWidth());
            into.addView(Ui.rail(m, cells, 200));
        }, e -> { });
    }

    View offlineBanner() {
        LinearLayout b = Ui.row(m, 8);
        b.setBackground(Ui.rounded(m, Ui.soft(Ui.WARNING, 0.14f), 0, 12));
        int p = Ui.dp(m, 12);
        b.setPadding(p, p, p, p);
        b.addView(Ui.icon(m, R.drawable.ic_bx_offline, 16, Ui.WARNING));
        b.addView(Ui.text(m, "Offline — showing saved data", Ui.Type.SMALL, Ui.WARNING), Ui.weight(1));
        return b;
    }

    // ------------------------------------------------------------------ discover

    void discover(String initialQuery, Integer initialCategory) {
        String[] sort = {"popular"};
        Integer[] category = {initialCategory};
        EditText search = Ui.input(m, "Search games", false);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        if (initialQuery != null) search.setText(initialQuery);
        LinearLayout chips = Ui.column(m, 0);
        LinearLayout sorts = Ui.column(m, 0);
        LinearLayout results = Ui.column(m, 12);
        int[] offset = {0};
        Button more = Ui.button(m, "Load more", Ui.Variant.NEUTRAL, R.drawable.ic_bx_chevron_down, null);
        more.setVisibility(View.GONE);

        Runnable[] reload = new Runnable[1];
        Runnable[] paintSorts = new Runnable[1];
        paintSorts[0] = () -> {
            sorts.removeAllViews();
            List<View> s = new ArrayList<>();
            String[][] opts = {{"popular", "Most played"}, {"newest", "Newest"}, {"top_rated", "Top rated"}};
            for (String[] o : opts) s.add(Ui.chip(m, o[1], o[0].equals(sort[0]), v -> { sort[0] = o[0]; paintSorts[0].run(); reload[0].run(); }));
            sorts.addView(Ui.chipRow(m, s));
        };
        List<View> loaded = new ArrayList<>();
        reload[0] = () -> {
            offset[0] = 0;
            loaded.clear();
            results.removeAllViews();
            results.addView(Ui.loading(m));
            fetch(search.getText().toString().trim(), category[0], sort[0], 0, results, loaded, more, offset);
        };
        more.setOnClickListener(v -> fetch(search.getText().toString().trim(), category[0], sort[0], offset[0], results, loaded, more, offset));
        search.setOnEditorActionListener((tv, id, ev) -> { if (id == EditorInfo.IME_ACTION_SEARCH) { m.hideKeyboard(); reload[0].run(); return true; } return false; });

        m.call("games.categories", null, (JSONObject d) -> {
            JSONArray cats = d.optJSONArray("value");
            Runnable[] paint = new Runnable[1];
            paint[0] = () -> {
                chips.removeAllViews();
                List<View> c = new ArrayList<>();
                c.add(Ui.chip(m, "All", category[0] == null, v -> { category[0] = null; paint[0].run(); reload[0].run(); }));
                for (int i = 0; cats != null && i < cats.length(); i++) {
                    JSONObject cat = cats.optJSONObject(i);
                    int id = cat.optInt("id");
                    c.add(Ui.chip(m, cat.optString("name"), category[0] != null && category[0] == id, v -> { category[0] = id; paint[0].run(); reload[0].run(); }));
                }
                chips.addView(Ui.chipRow(m, c));
            };
            paint[0].run();
        }, e -> { });
        paintSorts[0].run();
        LinearLayout searchRow = Ui.row(m, 8);
        searchRow.addView(search, Ui.weight(1));
        searchRow.addView(Ui.iconButton(m, R.drawable.ic_bx_search, "Search", Ui.TEXT, v -> { m.hideKeyboard(); reload[0].run(); }));
        m.setPage("Discover", m.scroll(searchRow, chips, sorts, results, more));
        reload[0].run();
    }

    private void fetch(String q, Integer category, String sort, int from, LinearLayout results, List<View> loaded, Button more, int[] offset) {
        boolean defaultFeed = from == 0 && q.isEmpty() && category == null && "popular".equals(sort);
        JSONObject a = args("search", q, "sort", sort, "offset", from);
        if (category != null) try { a.put("category_id", category); } catch (org.json.JSONException ignored) { }
        m.act(more, defaultFeed ? "games.home" : "games.discover", defaultFeed ? null : a, null, (JSONObject d) -> {
            JSONArray items = d.has("items") ? d.optJSONArray("items") : d.optJSONArray("value");
            int total = d.has("total") ? d.optInt("total") : (items == null ? 0 : items.length());
            for (int i = 0; items != null && i < items.length(); i++) loaded.add(gameCard(items.optJSONObject(i)));
            offset[0] = from + (items == null ? 0 : items.length());
            results.removeAllViews();
            if (d.optBoolean("from_cache")) results.addView(offlineBanner());
            if (loaded.isEmpty()) {
                results.addView(Ui.stateMessage(m, R.drawable.ic_bx_discover, "No games found",
                        q.isEmpty() && category == null ? "Published games will appear here." : "Try a different search or category.", null));
            } else {
                results.addView(Ui.subtle(m, String.format(Locale.getDefault(), "%,d game%s", Math.max(total, loaded.size()), total == 1 ? "" : "s")));
                results.addView(Ui.grid(m, loaded, Math.max(2, Ui.columns(m, 170)), 12), Ui.matchWidth());
            }
            more.setVisibility(!defaultFeed && offset[0] < total ? View.VISIBLE : View.GONE);
        });
    }

    // ------------------------------------------------------------------ game details

    void game(String id) {
        m.load("Game", "games.get", args("id", id), (JSONObject d) -> {
            JSONObject g = d.optJSONObject("game");
            boolean[] fav = {d.optBoolean("favorite")};
            CoverView cover = new CoverView(m, 16f / 9f, 20);
            cover.setGame(g.optString("id"), g.optString("title"), g.isNull("thumbnail_url") ? null : g.optString("thumbnail_url"), true);

            LinearLayout tags = Ui.row(m, 8);
            tags.addView(Ui.tag(m, "Moderator reviewed", Ui.SUCCESS));
            TextView title = Ui.text(m, g.optString("title"), Ui.Type.DISPLAY, Ui.TEXT);
            JSONObject dev = g.optJSONObject("developer");
            LinearLayout devRow = Ui.listRow(m, v -> m.openProfile(g.optString("developer_id")), "View developer profile");
            devRow.addView(Ui.initials(m, dev != null ? dev.optString("display_name") : "?", 36));
            LinearLayout dn = Ui.column(m, 0);
            dn.addView(Ui.h3(m, dev != null ? dev.optString("display_name") : "Independent developer"));
            if (dev != null) dn.addView(Ui.muted(m, "@" + dev.optString("username")));
            devRow.addView(dn, Ui.weight(1));
            devRow.addView(Ui.icon(m, R.drawable.ic_bx_chevron_right, 18, Ui.SUBTLE));

            LinearLayout stats = Ui.row(m, 8);
            stats.addView(stat(Ui.compact(g.optLong("play_count")), "plays"), Ui.weight(1));
            stats.addView(stat(Ui.compact(g.optInt("favorite_count")), "favorites"), Ui.weight(1));
            stats.addView(stat(g.isNull("rating_avg") ? "–" : String.format(Locale.ROOT, "%.1f ★", g.optDouble("rating_avg")),
                    g.optInt("rating_count") + " ratings"), Ui.weight(1));

            Button play = Ui.button(m, "Play", Ui.Variant.PRIMARY, R.drawable.ic_bx_play, null);
            boolean playable = "published".equals(g.optString("status")) && !g.isNull("current_version_id");
            play.setEnabled(playable);
            play.setContentDescription(playable ? "Play " + g.optString("title") : "Play — this game has no approved version yet");
            play.setOnClickListener(v -> m.act(play, "games.package_url", args("game_id", id), null, (JSONObject pkg) -> {
                PlayerActivity.start(m, id, pkg.optString("url"), pkg.isNull("sha256") ? null : pkg.optString("sha256"));
                m.call("games.play", args("game_id", id), x -> { }, e -> { });
            }));
            Button favorite = Ui.button(m, fav[0] ? "In library" : "Add to library", Ui.Variant.SECONDARY, fav[0] ? R.drawable.ic_bx_check : R.drawable.ic_bx_heart, null);
            favorite.setOnClickListener(v -> m.act(favorite, "games.favorite", args("game_id", id, "favorite", !fav[0]), null, x -> {
                fav[0] = !fav[0];
                favorite.setText(fav[0] ? "In library" : "Add to library");
                m.toast(fav[0] ? "Added to your library" : "Removed from your library", false);
            }));
            LinearLayout actions = Ui.row(m, 10);
            actions.addView(play, Ui.weight(1));
            actions.addView(favorite, Ui.weight(1));
            ImageButton report = Ui.iconButton(m, R.drawable.ic_bx_flag, "Report this game", Ui.MUTED,
                    v -> m.report("Report \"" + g.optString("title") + "\"", "report.game", "game_id", id));
            actions.addView(report);

            LinearLayout note = Ui.row(m, 10);
            note.addView(Ui.icon(m, R.drawable.ic_bx_info, 16, Ui.SUBTLE));
            note.addView(Ui.muted(m, "Play opens the BLOXA player full-screen. Best in landscape; touch controls appear automatically."), Ui.weight(1));

            LinearLayout about = Ui.card(m);
            about.addView(Ui.h2(m, "About"));
            about.addView(Ui.body(m, g.optString("description").isEmpty() ? "The developer hasn't written a description yet." : g.optString("description")));

            LinearLayout details = Ui.card(m);
            details.addView(Ui.h2(m, "Details"));
            TextView version = Ui.body(m, "Loading…");
            details.addView(kv("Version", version));
            details.addView(kv("Published", Ui.body(m, g.isNull("published_at") ? "—" : g.optString("published_at").substring(0, 10))));
            details.addView(kv("Runtime", Ui.body(m, "bloxa-scene-v1")));
            details.addView(kv("Works on", Ui.body(m, "Android 8.0+ · Windows 10/11")));
            details.addView(Ui.subtle(m, "Data-only package: no scripts or executables. Reviewed before release."));
            m.call("games.version", args("game_id", id), (Object v) -> {
                if (v instanceof JSONObject) {
                    JSONObject ver = (JSONObject) v;
                    String size = ver.isNull("package_size") ? "" : String.format(Locale.ROOT, " · %.1f MB", ver.optLong("package_size") / 1048576.0);
                    version.setText("v" + ver.optString("version_label") + size);
                } else {
                    version.setText("Not released yet");
                }
            }, e -> version.setText("Unavailable"));

            LinearLayout reviews = Ui.column(m, 10);
            LinearLayout col = Ui.column(m, 16);
            col.addView(cover, Ui.matchWidth());
            col.addView(tags);
            col.addView(title);
            col.addView(devRow, Ui.matchWidth());
            col.addView(stats, Ui.matchWidth());
            col.addView(actions, Ui.matchWidth());
            col.addView(note, Ui.matchWidth());
            col.addView(about, Ui.matchWidth());
            col.addView(details, Ui.matchWidth());
            col.addView(Ui.h2(m, "Reviews"));
            col.addView(reviewForm(id, reviews), Ui.matchWidth());
            col.addView(reviews, Ui.matchWidth());
            loadReviews(id, reviews);
            return m.scroll(col);
        });
    }

    private View stat(String value, String caption) {
        LinearLayout c = Ui.column(m, 2);
        c.setBackground(Ui.rounded(m, Ui.SURFACE, Ui.BORDER, 14));
        int p = Ui.dp(m, 12);
        c.setPadding(p, p, p, p);
        c.addView(Ui.h2(m, value));
        c.addView(Ui.subtle(m, caption));
        return c;
    }

    private View kv(String k, TextView v) {
        LinearLayout r = Ui.row(m, 12);
        TextView key = Ui.muted(m, k);
        r.addView(key, new LinearLayout.LayoutParams(Ui.dp(m, 96), -2));
        r.addView(v, Ui.weight(1));
        return r;
    }

    private View reviewForm(String id, LinearLayout reviews) {
        int[] rating = {5};
        LinearLayout stars = Ui.row(m, 0);
        Runnable[] paint = new Runnable[1];
        List<ImageButton> buttons = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            int value = i;
            ImageButton s = Ui.iconButton(m, R.drawable.ic_bx_star, value + " star" + (value > 1 ? "s" : ""), Ui.WARNING, v -> { rating[0] = value; paint[0].run(); });
            buttons.add(s);
            stars.addView(s);
        }
        paint[0] = () -> { for (int i = 0; i < 5; i++) buttons.get(i).setAlpha(i < rating[0] ? 1f : 0.25f); };
        paint[0].run();
        EditText text = Ui.input(m, "What did you like? Be kind.", false);
        Button post = Ui.button(m, "Post review", Ui.Variant.PRIMARY, R.drawable.ic_bx_check, null);
        post.setOnClickListener(v -> m.act(post, "games.review", args("game_id", id, "rating", rating[0], "body", text.getText().toString().trim()),
                "Review saved", x -> { text.setText(""); loadReviews(id, reviews); }));
        LinearLayout card = Ui.card(m);
        card.addView(stars);
        card.addView(text, Ui.matchWidth());
        card.addView(post, Ui.matchWidth());
        return card;
    }

    private void loadReviews(String id, LinearLayout into) {
        m.call("games.reviews", args("game_id", id), (JSONArray list) -> {
            into.removeAllViews();
            if (list.length() == 0) into.addView(Ui.muted(m, "No reviews yet — be the first!"));
            for (int i = 0; i < list.length(); i++) {
                JSONObject r = list.optJSONObject(i);
                JSONObject author = r.optJSONObject("author");
                String who = author != null ? author.optString("display_name") : "Player";
                LinearLayout c = Ui.card(m);
                LinearLayout head = Ui.row(m, 10);
                head.addView(Ui.initials(m, who, 32));
                LinearLayout n = Ui.column(m, 0);
                n.addView(Ui.h3(m, who));
                StringBuilder s = new StringBuilder();
                for (int k = 0; k < 5; k++) s.append(k < r.optInt("rating") ? '★' : '☆');
                n.addView(Ui.text(m, s.toString(), Ui.Type.SMALL, Ui.WARNING));
                head.addView(n, Ui.weight(1));
                c.addView(head);
                if (!r.optString("body").isEmpty()) c.addView(Ui.body(m, r.optString("body")));
                into.addView(c, Ui.matchWidth());
            }
        }, e -> into.addView(Ui.muted(m, e.getMessage())));
    }

    // ------------------------------------------------------------------ library

    void library() { library(true); }

    void library(boolean saved) {
        LinearLayout tabs = Ui.row(m, 8);
        tabs.addView(Ui.chip(m, "Saved", saved, v -> { if (!saved) library(true); }));
        tabs.addView(Ui.chip(m, "Recently viewed", !saved, v -> { if (saved) library(false); }));
        LinearLayout list = Ui.column(m, 10);
        list.addView(Ui.loading(m));
        m.setPage("Library", m.scroll(tabs, Ui.muted(m, "Saved games sync across BLOXA on Android and Desktop."), list));
        m.call(saved ? "games.library" : "games.recent", null, (Object d) -> {
            JSONArray games = d instanceof JSONObject ? ((JSONObject) d).optJSONArray("value") : (JSONArray) d;
            list.removeAllViews();
            if (d instanceof JSONObject && ((JSONObject) d).optBoolean("from_cache")) list.addView(offlineBanner());
            if (games == null || games.length() == 0) {
                list.addView(Ui.stateMessage(m, saved ? R.drawable.ic_bx_heart : R.drawable.ic_bx_history,
                        saved ? "Your library is empty" : "Nothing viewed yet",
                        saved ? "Add games to your library from their page." : "Games you open on this device appear here.",
                        Ui.button(m, "Discover games", Ui.Variant.PRIMARY, R.drawable.ic_bx_discover, v -> m.goTab(MainActivity.Tab.DISCOVER))));
                return;
            }
            for (int i = 0; i < games.length(); i++) list.addView(libraryRow(games.optJSONObject(i)), Ui.matchWidth());
        }, e -> { list.removeAllViews(); list.addView(Ui.error(m, e, () -> library(saved))); });
    }

    private View libraryRow(JSONObject g) {
        LinearLayout r = Ui.listRow(m, v -> m.openGame(g.optString("id")), "Open " + g.optString("title"));
        CoverView cover = new CoverView(m, 16f / 9f, 10);
        cover.setGame(g.optString("id"), g.optString("title"), g.isNull("thumbnail_url") ? null : g.optString("thumbnail_url"), true);
        r.addView(cover, new LinearLayout.LayoutParams(Ui.dp(m, 104), -2));
        LinearLayout meta = Ui.column(m, 4);
        meta.addView(Ui.oneLine(Ui.h3(m, g.optString("title"))));
        JSONObject dev = g.optJSONObject("developer");
        meta.addView(Ui.oneLine(Ui.muted(m, (dev != null ? dev.optString("display_name") + " · " : "") + Ui.compact(g.optLong("play_count")) + " plays")));
        LinearLayout tags = Ui.row(m, 6);
        tags.addView(Ui.tag(m, "Available", Ui.SUCCESS));
        tags.addView(Ui.tag(m, "BLOXA player", Ui.SUBTLE));
        meta.addView(tags);
        r.addView(meta, Ui.weight(1));
        return r;
    }
}
