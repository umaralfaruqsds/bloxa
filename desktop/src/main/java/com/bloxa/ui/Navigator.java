package com.bloxa.ui;

import com.bloxa.models.Profiles;

import java.util.UUID;

/** What screens may ask of the shell. */
public interface Navigator {
    void openGame(UUID gameId);
    void openProfile(UUID userId);
    Profiles.MyAccount account();
    void refreshAccount();
    void refreshBadge();
    void setOffline(boolean offline);
    void applyTheme(Profiles.Theme theme);
}
