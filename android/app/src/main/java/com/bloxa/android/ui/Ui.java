package com.bloxa.android.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.bloxa.android.NativeBridge;

/** Programmatic UI kit implementing the BLOXA design tokens (same values as the desktop CSS). */
final class Ui {
    static final int BG = Color.parseColor("#0E1320");
    static final int SURFACE = Color.parseColor("#161D2E");
    static final int SURFACE_2 = Color.parseColor("#1E2740");
    static final int BORDER = Color.parseColor("#2A3552");
    static final int TEXT = Color.parseColor("#E8ECF5");
    static final int MUTED = Color.parseColor("#9AA6C0");
    static final int ACCENT = Color.parseColor("#14B8A6");
    static final int ON_ACCENT = Color.parseColor("#04201C");
    static final int GOLD = Color.parseColor("#FACC15");
    static final int DANGER = Color.parseColor("#F87171");

    private Ui() {}

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static GradientDrawable rounded(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) d.setStroke(dp(c, 1), stroke);
        return d;
    }

    static LinearLayout column(Context c, int spacingDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        GradientDrawable gap = new GradientDrawable();
        gap.setSize(1, dp(c, spacingDp));
        gap.setColor(Color.TRANSPARENT);
        l.setDividerDrawable(gap);
        return l;
    }

    static LinearLayout row(Context c, int spacingDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        GradientDrawable gap = new GradientDrawable();
        gap.setSize(dp(c, spacingDp), 1);
        gap.setColor(Color.TRANSPARENT);
        l.setDividerDrawable(gap);
        return l;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = column(c, 8);
        l.setBackground(rounded(c, SURFACE, BORDER, 12));
        int p = dp(c, 14);
        l.setPadding(p, p, p, p);
        return l;
    }

    static TextView text(Context c, String s, float sp, boolean bold, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    static TextView h1(Context c, String s) { return text(c, s, 24, true, TEXT); }
    static TextView h2(Context c, String s) { return text(c, s, 18, true, TEXT); }
    static TextView body(Context c, String s) { return text(c, s, 15, false, TEXT); }
    static TextView muted(Context c, String s) { return text(c, s, 13, false, MUTED); }

    static Button button(Context c, String label, boolean primary, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(primary ? ON_ACCENT : TEXT);
        b.setTypeface(Typeface.DEFAULT, primary ? Typeface.BOLD : Typeface.NORMAL);
        b.setBackground(rounded(c, primary ? ACCENT : SURFACE_2, 0, 10));
        b.setMinHeight(dp(c, 44));
        b.setOnClickListener(l);
        return b;
    }

    static EditText input(Context c, String hint, boolean password) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setSingleLine(true);
        e.setBackground(rounded(c, SURFACE_2, BORDER, 10));
        int p = dp(c, 12);
        e.setPadding(p, p, p, p);
        e.setInputType(password ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return e;
    }

    static View loading(Context c) {
        LinearLayout l = column(c, 8);
        l.setGravity(Gravity.CENTER);
        int p = dp(c, 40);
        l.setPadding(p, p, p, p);
        l.addView(new ProgressBar(c));
        l.addView(muted(c, "Loading…"));
        return l;
    }

    static View stateMessage(Context c, String title, String detail, Button action) {
        LinearLayout l = column(c, 8);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = dp(c, 32);
        l.setPadding(p, p, p, p);
        l.addView(h2(c, title));
        TextView d = muted(c, detail);
        d.setGravity(Gravity.CENTER);
        l.addView(d);
        if (action != null) l.addView(action);
        return l;
    }

    static View error(Context c, NativeBridge.BloxaError e, Runnable retry) {
        return stateMessage(c, e.isOffline() ? "You're offline" : "Something went wrong", e.getMessage(),
                retry == null ? null : button(c, "Try again", true, v -> retry.run()));
    }

    static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }
}
