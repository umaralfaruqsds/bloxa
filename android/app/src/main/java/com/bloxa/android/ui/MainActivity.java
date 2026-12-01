package com.bloxa.android.ui;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.bloxa.android.BloxaApplication;
import com.bloxa.android.NativeBridge;
import com.bloxa.android.R;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Single-activity shell: edge-to-edge insets, top bar, bottom navigation, back stack, transitions and toasts.
 * Every operation is a C++ call through {@link NativeBridge}; screen classes only render the returned JSON
 * (shapes defined in shared/contracts) and forward input.
 */
public final class MainActivity extends Activity {
    enum Tab { HOME, DISCOVER, AVATAR, STORE, ME }

    /** One page in the back stack. {@code key} identifies it for state restore (e.g. "game:<id>"). */
    static final class Page {
        final String key;
        final Tab tab;
        final Runnable build;
        Page(String key, Tab tab, Runnable build) { this.key = key; this.tab = tab; this.build = build; }
    }

    private FrameLayout root;
    private LinearLayout frame;
    private LinearLayout topBar;
    private FrameLayout content;
    private LinearLayout bottomNav;
    private TextView titleView;
    private TextView credits;
    private TextView badge;
    private final Map<Tab, LinearLayout> tabViews = new EnumMap<>(Tab.class);
    private final Deque<Page> stack = new ArrayDeque<>();
    private Page current;
    private Tab tab = Tab.HOME;
    private boolean signedIn;
    private boolean keyboardVisible;
    private int barsBottom;
    private String pendingRestoreKey;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (signedIn) refreshBadge();
            handler.postDelayed(this, 30_000);
        }
    };

    AuthScreens auth;
    PlayScreens play;
    StyleScreens style;
    SocialScreens social;
    AccountScreens account;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        edgeToEdge();
        String err = BloxaApplication.initError();
        if (err != null) {
            setContentView(Ui.stateMessage(this, R.drawable.ic_bx_info, "BLOXA can't start", err, null));
            return;
        }
        auth = new AuthScreens(this);
        play = new PlayScreens(this);
        style = new StyleScreens(this);
        social = new SocialScreens(this);
        account = new AccountScreens(this);
        buildFrame();
        if (state != null) {
            pendingRestoreKey = state.getString("page");
            String t = state.getString("tab");
            if (t != null) tab = Tab.valueOf(t);
        }
        content.addView(splash());
        NativeBridge.<Boolean>call("auth.restore", null, new NativeBridge.Callback<>() {
            public void ok(Boolean ok) { if (Boolean.TRUE.equals(ok)) onSignedIn(); else auth.welcome(); }
            public void error(NativeBridge.BloxaError e) { auth.welcome(); }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (current != null) out.putString("page", current.key);
        out.putString("tab", tab.name());
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(poll);
        handler.post(poll);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(poll);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (current != null) current.build.run(); // re-layout grids for the new width
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (dismissOverlay()) return;
        if (!signedIn && bareBack != null) { bareBack.run(); return; }
        if (!stack.isEmpty()) {
            current = stack.pop();
            tab = current.tab;
            paintTabs();
            current.build.run();
        } else if (signedIn && tab != Tab.HOME) {
            goTab(Tab.HOME);
        } else {
            super.onBackPressed();
        }
    }

    // ------------------------------------------------------------------ frame

    private void edgeToEdge() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
    }

    private void buildFrame() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        frame = Ui.column(this, 0);

        topBar = Ui.row(this, 4);
        topBar.setBackgroundColor(Ui.BG);
        titleView = Ui.oneLine(Ui.text(this, "BLOXA", Ui.Type.H2, Ui.TEXT));
        credits = Ui.text(this, "", Ui.Type.SMALL, Ui.CYAN);
        credits.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        credits.setGravity(Gravity.CENTER_VERTICAL);
        credits.setMinHeight(Ui.dp(this, 36));
        credits.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 12), 0);
        credits.setBackground(Ui.pressable(this, Ui.CYAN_SOFT, 0, 18));
        credits.setCompoundDrawablePadding(Ui.dp(this, 6));
        android.graphics.drawable.Drawable coin = getDrawable(R.drawable.ic_bx_coin).mutate();
        coin.setTint(Ui.CYAN);
        coin.setBounds(0, 0, Ui.dp(this, 16), Ui.dp(this, 16));
        credits.setCompoundDrawables(coin, null, null, null);
        credits.setOnClickListener(v -> goTab(Tab.STORE));
        credits.setContentDescription("Credits — open the Marketplace");
        badge = Ui.text(this, "", Ui.Type.SMALL, Color.WHITE);
        badge.setTextSize(10);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.rounded(this, Ui.ACCENT, 0, 10));
        badge.setMinWidth(Ui.dp(this, 18));
        badge.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        badge.setVisibility(View.GONE);

        content = new FrameLayout(this);
        bottomNav = Ui.row(this, 0);
        bottomNav.setBackground(Ui.rounded(this, Ui.BG_RAISED, 0, 0));
        bottomNav.setElevation(Ui.dp(this, 8));
        addTab(Tab.HOME, "Home", R.drawable.ic_bx_home);
        addTab(Tab.DISCOVER, "Discover", R.drawable.ic_bx_discover);
        addTab(Tab.AVATAR, "Avatar", R.drawable.ic_bx_avatar);
        addTab(Tab.STORE, "Store", R.drawable.ic_bx_store);
        addTab(Tab.ME, "Me", R.drawable.ic_bx_profile);

        frame.addView(topBar, Ui.matchWidth());
        frame.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        frame.addView(bottomNav, Ui.matchWidth());
        root.addView(frame);
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, insets) -> { applyInsets(insets); return insets; });
        showChrome(false);
    }

    @SuppressWarnings("deprecation")
    private void applyInsets(WindowInsets insets) {
        int top, bottom, left, right, ime;
        if (Build.VERSION.SDK_INT >= 30) {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Insets kb = insets.getInsets(WindowInsets.Type.ime());
            top = bars.top; bottom = bars.bottom; left = bars.left; right = bars.right; ime = kb.bottom;
        } else {
            top = insets.getSystemWindowInsetTop();
            left = insets.getSystemWindowInsetLeft();
            right = insets.getSystemWindowInsetRight();
            int sys = insets.getSystemWindowInsetBottom();
            bottom = insets.getStableInsetBottom();
            ime = sys > bottom + Ui.dp(this, 80) ? sys : 0;
        }
        barsBottom = bottom;
        keyboardVisible = ime > 0;
        frame.setPadding(left, 0, right, 0);
        topBar.setPadding(Ui.dp(this, 8), top + Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        bottomNav.setPadding(0, Ui.dp(this, 4), 0, bottom + Ui.dp(this, 4));
        boolean navShown = signedIn && !keyboardVisible;
        bottomNav.setVisibility(navShown ? View.VISIBLE : View.GONE);
        content.setPadding(0, 0, 0, keyboardVisible ? ime : (navShown ? 0 : bottom));
    }

    private void showChrome(boolean on) {
        topBar.setVisibility(on ? View.VISIBLE : View.GONE);
        bottomNav.setVisibility(on && !keyboardVisible ? View.VISIBLE : View.GONE);
        root.requestApplyInsets();
    }

    private View splash() {
        LinearLayout l = Ui.column(this, 20);
        l.setGravity(Gravity.CENTER);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_bloxa_mark);
        l.addView(mark, new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72)));
        l.addView(Ui.text(this, "BLOXA", Ui.Type.H1, Ui.TEXT));
        l.addView(Ui.loading(this));
        return l;
    }

    private void addTab(Tab t, String label, int icon) {
        LinearLayout tabView = Ui.column(this, 2);
        tabView.setGravity(Gravity.CENTER);
        tabView.setMinimumHeight(Ui.dp(this, 56));
        FrameLayout pill = new FrameLayout(this);
        ImageView iv = Ui.icon(this, icon, 22, Ui.SUBTLE);
        pill.addView(iv, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER));
        tabView.addView(pill, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 30)));
        TextView tv = Ui.text(this, label, Ui.Type.SMALL, Ui.SUBTLE);
        tv.setTextSize(11);
        tabView.addView(tv);
        tabView.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Ui.soft(Ui.TEXT, 0.10f)), null, null));
        tabView.setContentDescription(label);
        tabView.setOnClickListener(v -> {
            if (tab == t && stack.isEmpty()) return;
            goTab(t);
        });
        tabViews.put(t, tabView);
        bottomNav.addView(tabView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }

    private void paintTabs() {
        for (Map.Entry<Tab, LinearLayout> e : tabViews.entrySet()) {
            boolean on = e.getKey() == tab;
            FrameLayout pill = (FrameLayout) e.getValue().getChildAt(0);
            pill.setBackground(on ? Ui.rounded(this, Ui.ACCENT_SOFT, 0, 15) : null);
            ((ImageView) pill.getChildAt(0)).setImageTintList(android.content.res.ColorStateList.valueOf(on ? Ui.ACCENT_HOVER : Ui.SUBTLE));
            ((TextView) e.getValue().getChildAt(1)).setTextColor(on ? Ui.TEXT : Ui.SUBTLE);
            e.getValue().setSelected(on);
        }
    }

    // ------------------------------------------------------------------ navigation API (used by screen classes)

    void goTab(Tab t) {
        stack.clear();
        tab = t;
        paintTabs();
        switch (t) {
            case HOME: show(new Page("home", t, play::home)); break;
            case DISCOVER: show(new Page("discover", t, () -> play.discover(null, null))); break;
            case AVATAR: show(new Page("avatar", t, style::avatar)); break;
            case STORE: show(new Page("store", t, style::store)); break;
            case ME: show(new Page("me", t, account::me)); break;
        }
    }

    /** Opens a page on top of the current one (back returns). */
    void push(String key, Runnable build) {
        if (current != null) stack.push(current);
        show(new Page(key, tab, build));
    }

    private void show(Page p) {
        current = p;
        hideKeyboard();
        p.build.run();
    }

    boolean isRoot() { return stack.isEmpty(); }

    void openGame(String id) { push("game:" + id, () -> play.game(id)); }
    void openProfile(String id) { push("profile:" + id, () -> social.profile(id)); }
    void openDiscover(String query, Integer categoryId) {
        stack.clear();
        tab = Tab.DISCOVER;
        paintTabs();
        show(new Page("discover", Tab.DISCOVER, () -> play.discover(query, categoryId)));
    }

    /** Replaces the visible page content; {@code title} goes in the top bar (with a back arrow on pushed pages). */
    void setPage(String title, View body) {
        paintTopBar(title);
        content.removeAllViews();
        content.addView(body, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (!Ui.reducedMotion(this)) {
            body.setAlpha(0f);
            body.setTranslationY(Ui.dp(this, 8));
            body.animate().alpha(1f).translationY(0).setDuration(180).start();
        }
    }

    /** Standard scrolling page: padded column of children. */
    ScrollView scroll(View... children) {
        LinearLayout col = Ui.column(this, 16);
        int p = Ui.dp(this, 16);
        col.setPadding(p, Ui.dp(this, 8), p, Ui.dp(this, 24));
        for (View c : children) col.addView(c, Ui.matchWidth());
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setClipToPadding(false);
        sv.addView(col);
        return sv;
    }

    private void paintTopBar(String title) {
        topBar.removeAllViews();
        if (isRoot()) {
            ImageView mark = new ImageView(this);
            mark.setImageResource(R.drawable.ic_bloxa_mark);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28));
            lp.setMarginStart(Ui.dp(this, 8));
            topBar.addView(mark, lp);
        } else {
            topBar.addView(Ui.iconButton(this, R.drawable.ic_bx_arrow_left, "Back", Ui.TEXT, v -> onBackPressed()));
        }
        titleView.setText(title);
        titleView.setPadding(Ui.dp(this, 8), 0, 0, 0);
        topBar.addView(titleView, Ui.weight(1));
        detach(credits);
        detach(badge);
        topBar.addView(credits);
        FrameLayout bell = new FrameLayout(this);
        bell.addView(Ui.iconButton(this, R.drawable.ic_bx_bell, "Notifications", Ui.MUTED,
                v -> push("notifications", social::notifications)));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 18), Gravity.TOP | Gravity.END);
        blp.setMargins(0, Ui.dp(this, 6), Ui.dp(this, 6), 0);
        bell.addView(badge, blp);
        topBar.addView(bell);
    }

    private static void detach(View v) {
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
    }

    /** Full-screen page without the app chrome (welcome / sign-in flows). */
    private Runnable bareBack;

    void setBarePage(View body) { setBarePage(body, null); }

    /** @param back what system Back does on this page (null = leave the app) */
    void setBarePage(View body, Runnable back) {
        bareBack = back;
        showChrome(false);
        content.removeAllViews();
        content.addView(body);
        if (!Ui.reducedMotion(this)) {
            body.setAlpha(0f);
            body.animate().alpha(1f).setDuration(200).start();
        }
    }

    // ------------------------------------------------------------------ session

    void onSignedIn() {
        signedIn = true;
        showChrome(true);
        refreshCredits();
        refreshBadge();
        String restore = pendingRestoreKey;
        pendingRestoreKey = null;
        goTab(tab);
        if (restore != null && restore.startsWith("game:")) openGame(restore.substring(5));
        else if (restore != null && restore.startsWith("profile:")) openProfile(restore.substring(8));
        else if (restore != null && !restore.equals(current.key)) account.openByKey(restore);
    }

    void signOut() {
        call("auth.sign_out", null, d -> {
            signedIn = false;
            stack.clear();
            current = null;
            tab = Tab.HOME;
            auth.signIn(null);
        }, e -> toast(e.getMessage(), true));
    }

    void refreshCredits() {
        NativeBridge.<JSONObject>call("account.get", null, new NativeBridge.Callback<>() {
            public void ok(JSONObject d) {
                JSONObject v = d.optJSONObject("value");
                if (v != null && v.optJSONObject("wallet") != null) {
                    credits.setText(String.format(java.util.Locale.getDefault(), "%,d", v.optJSONObject("wallet").optInt("balance")));
                }
            }
            public void error(NativeBridge.BloxaError e) { }
        });
    }

    void refreshBadge() {
        NativeBridge.<JSONObject>call("notifications.list", null, new NativeBridge.Callback<>() {
            public void ok(JSONObject d) {
                org.json.JSONArray list = d.optJSONArray("value");
                int n = 0;
                for (int i = 0; list != null && i < list.length(); i++) if (list.optJSONObject(i).isNull("read_at")) n++;
                badge.setText(n > 9 ? "9+" : String.valueOf(n));
                badge.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
            }
            public void error(NativeBridge.BloxaError e) { }
        });
    }

    // ------------------------------------------------------------------ async helpers

    <T> void call(String op, JSONObject args, Consumer<T> ok, Consumer<NativeBridge.BloxaError> err) {
        NativeBridge.<T>call(op, args, new NativeBridge.Callback<>() {
            public void ok(T data) { if (!isFinishing()) ok.accept(data); }
            public void error(NativeBridge.BloxaError e) { if (!isFinishing()) err.accept(e); }
        });
    }

    /** Loads data for a page: shows loading, then {@code render}'s result, or an error with retry. */
    <T> void load(String title, String op, JSONObject args, java.util.function.Function<T, View> render) {
        setPage(title, scroll(Ui.loading(this)));
        final Page requestedFor = current;
        call(op, args, (T d) -> { if (current == requestedFor) setPage(title, render.apply(d)); },
                e -> { if (current == requestedFor) setPage(title, scroll(Ui.error(this, e, () -> load(title, op, args, render)))); });
    }

    /** Runs an action; {@code busy} is disabled while it runs. */
    <T> void act(View busy, String op, JSONObject args, String okMessage, Consumer<T> then) {
        if (busy != null) busy.setEnabled(false);
        call(op, args, (T d) -> {
            if (busy != null) busy.setEnabled(true);
            if (okMessage != null) toast(okMessage, false);
            if (then != null) then.accept(d);
        }, e -> {
            if (busy != null) busy.setEnabled(true);
            toast(e.getMessage(), true);
        });
    }

    void hideKeyboard() {
        View f = getCurrentFocus();
        if (f != null) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0);
    }

    // ------------------------------------------------------------------ toast & overlays

    private View toastView;

    void toast(String message, boolean error) {
        if (root == null) return;
        if (toastView != null) root.removeView(toastView);
        LinearLayout box = Ui.row(this, 10);
        box.setBackground(Ui.rounded(this, Ui.SURFACE_3, error ? Ui.soft(Ui.DANGER, 0.6f) : Ui.BORDER_STRONG, 14));
        int p = Ui.dp(this, 14);
        box.setPadding(p, p, p + 4, p);
        box.setElevation(Ui.dp(this, 10));
        box.addView(Ui.icon(this, error ? R.drawable.ic_bx_info : R.drawable.ic_bx_check, 18, error ? Ui.DANGER : Ui.SUCCESS));
        TextView t = Ui.body(this, message);
        box.addView(t, Ui.weight(1));
        box.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        int navH = bottomNav.getVisibility() == View.VISIBLE ? bottomNav.getHeight() : barsBottom;
        lp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), navH + Ui.dp(this, 12));
        root.addView(box, lp);
        toastView = box;
        if (!Ui.reducedMotion(this)) {
            box.setAlpha(0f);
            box.setTranslationY(Ui.dp(this, 12));
            box.animate().alpha(1f).translationY(0).setDuration(180).start();
        }
        handler.postDelayed(() -> {
            if (toastView == box) {
                box.animate().alpha(0f).setDuration(Ui.reducedMotion(this) ? 0 : 200).withEndAction(() -> root.removeView(box)).start();
                toastView = null;
            }
        }, error ? 5000 : 3000);
    }

    private View overlay;

    /** Shows a bottom sheet over the page (scrim tap or back dismisses). */
    void sheet(String title, View body) {
        dismissOverlay();
        FrameLayout layer = new FrameLayout(this);
        View scrim = new View(this);
        scrim.setBackgroundColor(Ui.soft(Color.BLACK, 0.6f));
        scrim.setOnClickListener(v -> dismissOverlay());
        scrim.setContentDescription("Close");
        layer.addView(scrim);
        LinearLayout panel = Ui.column(this, 14);
        panel.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.BORDER, 24));
        int p = Ui.dp(this, 20);
        panel.setPadding(p, Ui.dp(this, 10), p, p + barsBottom);
        View handle = new View(this);
        handle.setBackground(Ui.rounded(this, Ui.BORDER_STRONG, 0, 3));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 5));
        hl.gravity = Gravity.CENTER_HORIZONTAL;
        panel.addView(handle, hl);
        LinearLayout head = Ui.row(this, 8);
        head.addView(Ui.h2(this, title), Ui.weight(1));
        head.addView(Ui.iconButton(this, R.drawable.ic_bx_close, "Close", Ui.MUTED, v -> dismissOverlay()));
        panel.addView(head, Ui.matchWidth());
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        panel.addView(sv, Ui.matchWidth());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        layer.addView(panel, lp);
        panel.setOnClickListener(v -> { });
        root.addView(layer);
        overlay = layer;
        if (!Ui.reducedMotion(this)) {
            scrim.setAlpha(0f);
            scrim.animate().alpha(1f).setDuration(180).start();
            panel.setTranslationY(Ui.dp(this, 80));
            panel.setAlpha(0f);
            panel.animate().translationY(0).alpha(1f).setDuration(220).start();
        }
    }

    boolean dismissOverlay() {
        if (overlay == null) return false;
        View o = overlay;
        overlay = null;
        root.removeView(o);
        return true;
    }

    /** Confirmation sheet; {@code onConfirm} runs only when confirmed. */
    void confirm(String title, String message, String confirmLabel, boolean danger, Runnable onConfirm) {
        LinearLayout body = Ui.column(this, 16);
        body.addView(Ui.body(this, message));
        LinearLayout actions = Ui.row(this, 10);
        actions.addView(Ui.button(this, "Cancel", Ui.Variant.NEUTRAL, 0, v -> dismissOverlay()), Ui.weight(1));
        actions.addView(Ui.button(this, confirmLabel, danger ? Ui.Variant.DANGER : Ui.Variant.PRIMARY, 0, v -> {
            dismissOverlay();
            onConfirm.run();
        }), Ui.weight(1));
        body.addView(actions, Ui.matchWidth());
        sheet(title, body);
    }

    /** Report flow shared by users and games: reason chips + optional details. */
    void report(String title, String op, String idKey, String id) {
        String[] reasons = {"harassment", "inappropriate_content", "cheating", "scam", "impersonation", "personal_information", "other"};
        String[] chosen = {reasons[0]};
        LinearLayout body = Ui.column(this, 14);
        LinearLayout chips = Ui.column(this, 8);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            chips.removeAllViews();
            java.util.List<View> row = new java.util.ArrayList<>();
            for (String r : reasons) row.add(Ui.chip(this, Ui.cap(r), r.equals(chosen[0]), v -> { chosen[0] = r; paint[0].run(); }));
            for (int i = 0; i < row.size(); i += 2) {
                LinearLayout line = Ui.row(this, 8);
                line.addView(row.get(i), Ui.weight(1));
                if (i + 1 < row.size()) line.addView(row.get(i + 1), Ui.weight(1)); else line.addView(new android.widget.Space(this), Ui.weight(1));
                chips.addView(line, Ui.matchWidth());
            }
        };
        paint[0].run();
        android.widget.EditText details = Ui.input(this, "Details (optional, no personal info)", false);
        body.addView(chips, Ui.matchWidth());
        body.addView(details, Ui.matchWidth());
        body.addView(Ui.subtle(this, "Reports are private. BLOXA moderators review every one."));
        body.addView(Ui.button(this, "Send report", Ui.Variant.DANGER, R.drawable.ic_bx_flag, v -> {
            dismissOverlay();
            act(null, op, NativeBridge.args(idKey, id, "reason", chosen[0], "details", details.getText().toString().trim()),
                    "Thanks — moderators will review it.", null);
        }), Ui.matchWidth());
        sheet(title, body);
    }
}
