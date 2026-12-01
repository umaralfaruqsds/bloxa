package com.bloxa.android.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.bloxa.android.NativeBridge;
import com.bloxa.android.R;

import java.util.List;
import java.util.Locale;

/**
 * BLOXA mobile UI kit. Colors are the shared design tokens (shared/design/tokens.json — DesignTokensTest on Desktop
 * fails if they drift). Mobile adaptations: Roboto, slightly smaller type scale, 48dp touch targets, ripples.
 */
final class Ui {
    // ---- tokens (shared/design/tokens.json "color")
    static final int BG = Color.parseColor("#0A0B0F");
    static final int BG_RAISED = Color.parseColor("#101218");
    static final int SURFACE = Color.parseColor("#15181F");
    static final int SURFACE_2 = Color.parseColor("#1C2029");
    static final int SURFACE_3 = Color.parseColor("#252A35");
    static final int BORDER = Color.parseColor("#262B36");
    static final int BORDER_STRONG = Color.parseColor("#353B4A");
    static final int TEXT = Color.parseColor("#F3F4F7");
    static final int MUTED = Color.parseColor("#A0A6B4");
    static final int SUBTLE = Color.parseColor("#6E7584");
    static final int ACCENT = Color.parseColor("#7B61FF");
    static final int ACCENT_HOVER = Color.parseColor("#8F7AFF");
    static final int ACCENT_PRESSED = Color.parseColor("#6548F5");
    static final int ON_ACCENT = Color.parseColor("#FFFFFF");
    static final int CYAN = Color.parseColor("#22D3EE");
    static final int SUCCESS = Color.parseColor("#34D399");
    static final int WARNING = Color.parseColor("#FBBF24");
    static final int DANGER = Color.parseColor("#F87171");
    static final int RARITY_COMMON = Color.parseColor("#A0A6B4");
    static final int RARITY_UNCOMMON = Color.parseColor("#34D399");
    static final int RARITY_RARE = Color.parseColor("#38BDF8");
    static final int RARITY_EPIC = Color.parseColor("#A78BFA");
    static final int RARITY_LEGENDARY = Color.parseColor("#FBBF24");

    static int soft(int color, float alpha) { return Color.argb(Math.round(alpha * 255), Color.red(color), Color.green(color), Color.blue(color)); }

    static final int ACCENT_SOFT = soft(ACCENT, 0.16f);
    static final int CYAN_SOFT = soft(CYAN, 0.14f);

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    /** True when the user turned animations off (Settings → Accessibility → Remove animations). */
    static boolean reducedMotion(Context c) {
        try {
            return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static int rarityColor(String rarity) {
        switch (rarity == null ? "" : rarity) {
            case "uncommon": return RARITY_UNCOMMON;
            case "rare": return RARITY_RARE;
            case "epic": return RARITY_EPIC;
            case "legendary": return RARITY_LEGENDARY;
            default: return RARITY_COMMON;
        }
    }

    static String cap(String s) {
        if (s == null || s.isEmpty()) return "";
        String t = s.replace('_', ' ');
        return Character.toUpperCase(t.charAt(0)) + t.substring(1).toLowerCase(Locale.ROOT);
    }

    static String compact(long n) {
        if (n >= 1_000_000) return String.format(Locale.ROOT, "%.1fM", n / 1_000_000.0);
        if (n >= 1_000) return String.format(Locale.ROOT, "%.1fK", n / 1_000.0);
        return Long.toString(n);
    }

    // ---- drawables

    static GradientDrawable rounded(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) d.setStroke(dp(c, 1), stroke);
        return d;
    }

    /** Ripple over a rounded background (touch feedback for any tappable surface). */
    static Drawable pressable(Context c, int fill, int stroke, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(soft(TEXT, 0.12f)), rounded(c, fill, stroke, radiusDp), rounded(c, Color.WHITE, 0, radiusDp));
    }

    static GradientDrawable brandGradient(Context c, float radiusDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {ACCENT, CYAN});
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    // ---- layout

    static LinearLayout column(Context c, int spacingDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        spacing(c, l, spacingDp, true);
        return l;
    }

    static LinearLayout row(Context c, int spacingDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        spacing(c, l, spacingDp, false);
        return l;
    }

    private static void spacing(Context c, LinearLayout l, int spacingDp, boolean vertical) {
        if (spacingDp <= 0) return;
        l.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        GradientDrawable gap = new GradientDrawable();
        gap.setColor(Color.TRANSPARENT);
        gap.setSize(vertical ? 1 : dp(c, spacingDp), vertical ? dp(c, spacingDp) : 1);
        l.setDividerDrawable(gap);
    }

    static View spacer(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        return v;
    }

    static LinearLayout.LayoutParams weight(float w) { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w); }

    static LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout card(Context c) {
        LinearLayout l = column(c, 10);
        l.setBackground(rounded(c, SURFACE, BORDER, 16));
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        return l;
    }

    /** Tappable list row (≥ 56dp), ripple, accessible name. */
    static LinearLayout listRow(Context c, View.OnClickListener l, String accessibleName) {
        LinearLayout r = row(c, 12);
        r.setMinimumHeight(dp(c, 56));
        int p = dp(c, 14);
        r.setPadding(p, dp(c, 10), p, dp(c, 10));
        r.setBackground(l != null ? pressable(c, SURFACE, BORDER, 14) : rounded(c, SURFACE, BORDER, 14));
        if (l != null) {
            r.setOnClickListener(l);
            r.setContentDescription(accessibleName);
        }
        return r;
    }

    /** Lays out views in rows of {@code columns} equal-width cells (responsive grid without extra libraries). */
    static LinearLayout grid(Context c, List<View> cells, int columns, int gapDp) {
        LinearLayout col = column(c, gapDp);
        for (int i = 0; i < cells.size(); i += columns) {
            LinearLayout r = row(c, gapDp);
            r.setGravity(Gravity.TOP);
            for (int k = 0; k < columns; k++) {
                View v = i + k < cells.size() ? cells.get(i + k) : new android.widget.Space(c);
                r.addView(v, weight(1));
            }
            col.addView(r, matchWidth());
        }
        return col;
    }

    /** Columns for card grids: phones 2, small tablets 3, large 4. */
    static int columns(Context c, int minCellDp) {
        float widthDp = c.getResources().getDisplayMetrics().widthPixels / c.getResources().getDisplayMetrics().density - 32;
        return Math.max(1, Math.min(4, (int) (widthDp / minCellDp)));
    }

    static HorizontalScrollView rail(Context c, List<View> cells, int cellWidthDp) {
        LinearLayout r = row(c, 12);
        for (View v : cells) r.addView(v, new LinearLayout.LayoutParams(dp(c, cellWidthDp), ViewGroup.LayoutParams.WRAP_CONTENT));
        HorizontalScrollView sv = new HorizontalScrollView(c);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.addView(r);
        return sv;
    }

    // ---- text

    enum Type { DISPLAY, H1, H2, H3, BODY, SMALL, OVERLINE }

    static TextView text(Context c, String s, Type type, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        float sp;
        Typeface face;
        switch (type) {
            case DISPLAY: sp = 28; face = Typeface.create("sans-serif", Typeface.BOLD); break;
            case H1: sp = 24; face = Typeface.create("sans-serif", Typeface.BOLD); break;
            case H2: sp = 19; face = Typeface.create("sans-serif-medium", Typeface.NORMAL); break;
            case H3: sp = 16; face = Typeface.create("sans-serif-medium", Typeface.NORMAL); break;
            case SMALL: sp = 13; face = Typeface.create("sans-serif", Typeface.NORMAL); break;
            case OVERLINE: sp = 11; face = Typeface.create("sans-serif", Typeface.BOLD); t.setLetterSpacing(0.08f); t.setAllCaps(true); break;
            default: sp = 15; face = Typeface.create("sans-serif", Typeface.NORMAL); t.setLineSpacing(0, 1.15f);
        }
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(face);
        if (type == Type.DISPLAY || type == Type.H1 || type == Type.H2) {
            if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        }
        return t;
    }

    static TextView h1(Context c, String s) { return text(c, s, Type.H1, TEXT); }
    static TextView h2(Context c, String s) { return text(c, s, Type.H2, TEXT); }
    static TextView h3(Context c, String s) { return text(c, s, Type.H3, TEXT); }
    static TextView body(Context c, String s) { return text(c, s, Type.BODY, TEXT); }
    static TextView muted(Context c, String s) { return text(c, s, Type.SMALL, MUTED); }
    static TextView subtle(Context c, String s) { return text(c, s, Type.SMALL, SUBTLE); }

    static TextView oneLine(TextView t) {
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static TextView tag(Context c, String s, int color) {
        TextView t = text(c, s.toUpperCase(Locale.ROOT), Type.OVERLINE, color);
        t.setAllCaps(false);
        t.setLetterSpacing(0.04f);
        t.setBackground(rounded(c, soft(color, 0.16f), 0, 6));
        t.setPadding(dp(c, 8), dp(c, 3), dp(c, 8), dp(c, 3));
        return t;
    }

    // ---- icons & buttons

    static ImageView icon(Context c, int res, int sizeDp, int color) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setImageTintList(ColorStateList.valueOf(color));
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return iv;
    }

    static FrameLayout iconCircle(Context c, int res, int sizeDp, int color) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(rounded(c, soft(color, 0.16f), 0, sizeDp));
        ImageView iv = icon(c, res, Math.round(sizeDp * 0.5f), color);
        f.addView(iv, new FrameLayout.LayoutParams(dp(c, sizeDp * 0.5f), dp(c, sizeDp * 0.5f), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return f;
    }

    enum Variant { PRIMARY, SECONDARY, NEUTRAL, GHOST, DANGER }

    static Button button(Context c, String label, Variant v, int iconRes, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setMinHeight(dp(c, 48));
        b.setMinimumHeight(dp(c, 48));
        b.setStateListAnimator(null);
        b.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        int fg, fill, stroke = 0;
        switch (v) {
            case PRIMARY: fg = ON_ACCENT; fill = ACCENT; break;
            case SECONDARY: fg = ACCENT_HOVER; fill = ACCENT_SOFT; break;
            case GHOST: fg = MUTED; fill = Color.TRANSPARENT; break;
            case DANGER: fg = DANGER; fill = soft(DANGER, 0.14f); break;
            default: fg = TEXT; fill = SURFACE_2; stroke = BORDER;
        }
        b.setTextColor(new ColorStateList(new int[][] {new int[] {-android.R.attr.state_enabled}, new int[] {}},
                new int[] {soft(fg, 0.45f), fg}));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] {-android.R.attr.state_enabled}, rounded(c, v == Variant.GHOST ? Color.TRANSPARENT : soft(fill == Color.TRANSPARENT ? SURFACE_2 : fill, 0.45f), 0, 12));
        bg.addState(new int[] {}, pressable(c, fill, stroke, 12));
        b.setBackground(bg);
        if (iconRes != 0) {
            Drawable d = c.getDrawable(iconRes).mutate();
            d.setTint(fg);
            int s = dp(c, 18);
            d.setBounds(0, 0, s, s);
            b.setCompoundDrawables(d, null, null, null);
            b.setCompoundDrawablePadding(dp(c, 8));
        }
        b.setOnClickListener(l);
        return b;
    }

    static ImageButton iconButton(Context c, int res, String description, int color, View.OnClickListener l) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(res);
        b.setImageTintList(ColorStateList.valueOf(color));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(soft(TEXT, 0.14f)), null, rounded(c, Color.WHITE, 0, 24)));
        b.setContentDescription(description);
        int p = dp(c, 12);
        b.setPadding(p, p, p, p);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
        b.setOnClickListener(l);
        return b;
    }

    static TextView chip(Context c, String s, boolean selected, View.OnClickListener l) {
        TextView t = text(c, s, Type.SMALL, selected ? ON_ACCENT : MUTED);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 40));
        t.setPadding(dp(c, 16), 0, dp(c, 16), 0);
        t.setBackground(pressable(c, selected ? ACCENT : SURFACE, selected ? 0 : BORDER, 20));
        t.setOnClickListener(l);
        t.setSelected(selected);
        return t;
    }

    static HorizontalScrollView chipRow(Context c, List<View> chips) {
        LinearLayout r = row(c, 8);
        for (View v : chips) r.addView(v);
        HorizontalScrollView sv = new HorizontalScrollView(c);
        sv.setHorizontalScrollBarEnabled(false);
        sv.addView(r);
        return sv;
    }

    // ---- inputs

    static EditText input(Context c, String hint, int inputType) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextColor(TEXT);
        e.setHintTextColor(SUBTLE);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        e.setSingleLine(inputType != (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        e.setMinHeight(dp(c, 52));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] {android.R.attr.state_focused}, rounded(c, SURFACE_2, ACCENT, 12));
        bg.addState(new int[] {}, rounded(c, SURFACE_2, BORDER, 12));
        e.setBackground(bg);
        int p = dp(c, 14);
        e.setPadding(p, p, p, p);
        e.setInputType(inputType);
        return e;
    }

    static EditText input(Context c, String hint, boolean password) {
        return input(c, hint, password ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    }

    static void invalid(Context c, EditText e, boolean bad) {
        if (bad) e.setBackground(rounded(c, SURFACE_2, DANGER, 12));
        else {
            StateListDrawable bg = new StateListDrawable();
            bg.addState(new int[] {android.R.attr.state_focused}, rounded(c, SURFACE_2, ACCENT, 12));
            bg.addState(new int[] {}, rounded(c, SURFACE_2, BORDER, 12));
            e.setBackground(bg);
        }
    }

    /** Password field with a show/hide toggle. {@link #passwordField} returns the EditText inside. */
    static FrameLayout passwordInput(Context c, String hint) {
        FrameLayout f = new FrameLayout(c);
        EditText e = input(c, hint, true);
        e.setPadding(dp(c, 14), dp(c, 14), dp(c, 52), dp(c, 14));
        e.setTag("password");
        f.addView(e, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ImageButton eye = iconButton(c, R.drawable.ic_bx_eye, "Show password", MUTED, null);
        eye.setOnClickListener(v -> {
            boolean showing = (e.getInputType() & InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
            int sel = e.getSelectionEnd();
            e.setInputType(InputType.TYPE_CLASS_TEXT | (showing ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
            e.setSelection(Math.max(0, sel));
            eye.setImageResource(showing ? R.drawable.ic_bx_eye : R.drawable.ic_bx_eye_off);
            eye.setContentDescription(showing ? "Show password" : "Hide password");
        });
        f.addView(eye, new FrameLayout.LayoutParams(dp(c, 48), dp(c, 48), Gravity.END | Gravity.CENTER_VERTICAL));
        return f;
    }

    static EditText passwordField(FrameLayout f) { return (EditText) f.findViewWithTag("password"); }

    static LinearLayout field(Context c, String label, View input, TextView hint) {
        LinearLayout l = column(c, 6);
        TextView t = text(c, label, Type.SMALL, MUTED);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        l.addView(t);
        l.addView(input, matchWidth());
        if (hint != null) l.addView(hint);
        return l;
    }

    // ---- composite

    /** Profile picture placeholder: initials on the brand gradient. */
    static TextView initials(Context c, String name, int sizeDp) {
        String s = "?";
        if (name != null && !name.trim().isEmpty()) {
            String[] parts = name.trim().split("\\s+");
            s = parts.length > 1 ? "" + parts[0].charAt(0) + parts[1].charAt(0) : parts[0].substring(0, Math.min(2, parts[0].length()));
        }
        TextView t = text(c, s.toUpperCase(Locale.ROOT), Type.H3, Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(c, sizeDp) * 0.38f);
        t.setGravity(Gravity.CENTER);
        t.setBackground(brandGradient(c, sizeDp));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return t;
    }

    static LinearLayout sectionHeader(Context c, String title, String action, View.OnClickListener l) {
        LinearLayout r = row(c, 8);
        r.addView(h2(c, title), weight(1));
        if (action != null) {
            TextView a = text(c, action, Type.SMALL, ACCENT_HOVER);
            a.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            a.setGravity(Gravity.CENTER);
            a.setMinHeight(dp(c, 48));
            a.setPadding(dp(c, 8), 0, dp(c, 4), 0);
            a.setOnClickListener(l);
            r.addView(a);
        }
        return r;
    }

    // ---- states

    static View loading(Context c) {
        LinearLayout l = column(c, 12);
        l.setGravity(Gravity.CENTER);
        int p = dp(c, 48);
        l.setPadding(p, p, p, p);
        ProgressBar pb = new ProgressBar(c);
        pb.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        l.addView(pb, new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)));
        l.addView(muted(c, "Loading…"));
        l.setContentDescription("Loading");
        return l;
    }

    static View stateMessage(Context c, int iconRes, String title, String detail, View action) {
        LinearLayout l = column(c, 10);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = dp(c, 32);
        l.setPadding(p, dp(c, 40), p, dp(c, 40));
        if (iconRes != 0) {
            FrameLayout circle = iconCircle(c, iconRes, 72, SUBTLE);
            circle.setBackground(rounded(c, SURFACE_2, 0, 36));
            l.addView(circle);
        }
        TextView t = h3(c, title);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        if (detail != null && !detail.isEmpty()) {
            TextView d = muted(c, detail);
            d.setGravity(Gravity.CENTER);
            l.addView(d);
        }
        if (action != null) l.addView(action);
        return l;
    }

    static View error(Context c, NativeBridge.BloxaError e, Runnable retry) {
        return stateMessage(c, e.isOffline() ? R.drawable.ic_bx_offline : R.drawable.ic_bx_info,
                e.isOffline() ? "You're offline" : "Something went wrong", e.getMessage(),
                retry == null ? null : button(c, "Try again", Variant.PRIMARY, R.drawable.ic_bx_rotate, v -> retry.run()));
    }
}
