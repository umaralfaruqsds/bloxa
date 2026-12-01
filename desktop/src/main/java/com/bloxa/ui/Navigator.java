package com.bloxa.ui;

import com.bloxa.models.Profiles;

import java.util.UUID;

/** What screens may ask of the shell. */
public interface Navigator {
    /** Top-level destinations (sidebar on Desktop, bottom bar + "More" on Android). */
    enum Route { HOME, DISCOVER, LIBRARY, AVATAR, INVENTORY, MARKETPLACE, FRIENDS, NOTIFICATIONS, PROFILE, DEVELOPER, ADMIN, SETTINGS }

    void go(Route route);
    void openGame(UUID gameId);
    void openProfile(UUID userId);
    /** Discover with a pre-filled search and/or category filter (either may be null). */
    void openDiscover(String query, Integer categoryId);
    /** Returns to the previous page (no-op on a top-level page with no history). */
    void back();
    Profiles.MyAccount account();
    void refreshAccount();
    void refreshBadge();
    void setOffline(boolean offline);
    void applyTheme(Profiles.Theme theme);
    void signOut();
    /** Icon-only sidebar (device-local preference). */
    void setSidebarCompact(boolean compact);
}
