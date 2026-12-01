package com.bloxa.ui;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.TranslateTransition;
import javafx.scene.Node;
import javafx.util.Duration;

/**
 * The one place UI motion is defined (durations from shared/design/tokens.json "motion").
 * Respects the Windows "Show animations in Windows" accessibility setting unless the user overrides it
 * in Settings → Appearance. With reduced motion, transitions become instant (no movement, no fades).
 */
public final class Motion {
    private Motion() {}

    public static final Duration FAST = Duration.millis(120);
    public static final Duration BASE = Duration.millis(180);
    public static final Duration SLOW = Duration.millis(260);
    private static final double PAGE_OFFSET = 8;

    private static Boolean systemReduced;

    /** True when animations should be skipped. */
    public static boolean reduced() {
        return switch (Prefs.motion()) {
            case REDUCED -> true;
            case FULL -> false;
            case SYSTEM -> systemReducesMotion();
        };
    }

    private interface User32 extends StdCallLibrary {
        int SPI_GETCLIENTAREAANIMATION = 0x1042;
        boolean SystemParametersInfoW(int action, int param, IntByReference value, int winIni);
    }

    static synchronized boolean systemReducesMotion() {
        if (systemReduced == null) {
            systemReduced = false;
            if (Platform.isWindows()) {
                try {
                    User32 u = Native.load("user32", User32.class);
                    IntByReference on = new IntByReference(1);
                    if (u.SystemParametersInfoW(User32.SPI_GETCLIENTAREAANIMATION, 0, on, 0)) systemReduced = on.getValue() == 0;
                } catch (Throwable ignored) {
                    // JNA unavailable: fall back to full motion
                }
            }
        }
        return systemReduced;
    }

    /** Page enter: fade + 8px rise. */
    public static void pageIn(Node n) {
        if (reduced()) { n.setOpacity(1); n.setTranslateY(0); return; }
        n.setOpacity(0);
        n.setTranslateY(PAGE_OFFSET);
        FadeTransition f = new FadeTransition(SLOW, n);
        f.setToValue(1);
        TranslateTransition t = new TranslateTransition(SLOW, n);
        t.setToY(0);
        t.setInterpolator(Interpolator.EASE_OUT);
        new ParallelTransition(f, t).play();
    }

    public static void fadeIn(Node n) { fade(n, 0, 1, BASE, null); }

    public static void fadeOut(Node n, Runnable done) { fade(n, n.getOpacity(), 0, FAST, done); }

    private static void fade(Node n, double from, double to, Duration d, Runnable done) {
        if (reduced()) { n.setOpacity(to); if (done != null) done.run(); return; }
        FadeTransition f = new FadeTransition(d, n);
        f.setFromValue(from);
        f.setToValue(to);
        if (done != null) f.setOnFinished(e -> done.run());
        f.play();
    }

    /** Modal enter: fade + scale from 96%. */
    public static void popIn(Node n) {
        if (reduced()) { n.setOpacity(1); n.setScaleX(1); n.setScaleY(1); return; }
        n.setOpacity(0);
        n.setScaleX(0.96);
        n.setScaleY(0.96);
        FadeTransition f = new FadeTransition(BASE, n);
        f.setToValue(1);
        ScaleTransition s = new ScaleTransition(BASE, n);
        s.setToX(1);
        s.setToY(1);
        s.setInterpolator(Interpolator.EASE_OUT);
        new ParallelTransition(f, s).play();
    }

    /** Subtle hover lift for cards (2% scale). */
    public static void hoverLift(Node n) {
        n.hoverProperty().addListener((o, was, is) -> {
            if (reduced()) return;
            ScaleTransition s = new ScaleTransition(FAST, n);
            s.setToX(is ? 1.02 : 1);
            s.setToY(is ? 1.02 : 1);
            s.play();
        });
    }

    /** Pressed feedback for buttons/tiles (98% scale while pressed). */
    public static void pressable(Node n) {
        n.pressedProperty().addListener((o, was, is) -> {
            if (reduced()) return;
            n.setScaleX(is ? 0.98 : 1);
            n.setScaleY(is ? 0.98 : 1);
        });
    }
}
