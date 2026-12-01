package com.bloxa.ui;

import java.util.prefs.Preferences;

/**
 * Device-local UI preferences (not account data — those live server-side in user_settings and sync with Android).
 * Stored with java.util.prefs (per Windows user, HKCU\Software\JavaSoft\Prefs\com\bloxa\desktop).
 */
public final class Prefs {
    private Prefs() {}

    public enum Motion { SYSTEM, REDUCED, FULL }

    private static final Preferences NODE = Preferences.userRoot().node("com/bloxa/desktop");

    public static Motion motion() {
        try {
            return Motion.valueOf(NODE.get("motion", Motion.SYSTEM.name()));
        } catch (IllegalArgumentException e) {
            return Motion.SYSTEM;
        }
    }

    public static void setMotion(Motion m) { NODE.put("motion", m.name()); }

    public static boolean compactSidebar() { return NODE.getBoolean("compact_sidebar", false); }

    public static void setCompactSidebar(boolean v) { NODE.putBoolean("compact_sidebar", v); }
}
