package com.bloxa.android;

import android.app.Application;

import com.bloxa.android.platform.SecureStore;

/** Boots the C++ core once per process with the publishable client configuration. */
public final class BloxaApplication extends Application {
    private static String initError;

    @Override
    public void onCreate() {
        super.onCreate();
        SecureStore.init(this);
        if (BuildConfig.SUPABASE_URL.isEmpty() || BuildConfig.SUPABASE_PUBLISHABLE_KEY.isEmpty()) {
            initError = "BLOXA was built without BLOXA_SUPABASE_URL / BLOXA_SUPABASE_PUBLISHABLE_KEY (see .env.example).";
            return;
        }
        initError = NativeBridge.initialize(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY,
                getNoBackupFilesDir().getAbsolutePath());
    }

    /** Non-null when the native core could not start (shown instead of the app). */
    public static String initError() { return initError; }
}
