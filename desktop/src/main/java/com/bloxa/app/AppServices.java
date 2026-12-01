package com.bloxa.app;

import com.bloxa.authentication.AuthService;
import com.bloxa.core.AppConfig;
import com.bloxa.networking.JdkHttpTransport;
import com.bloxa.networking.SupabaseClient;
import com.bloxa.services.AvatarService;
import com.bloxa.services.DeveloperService;
import com.bloxa.services.GameService;
import com.bloxa.services.ProfileService;
import com.bloxa.services.ServiceContext;
import com.bloxa.services.SocialService;
import com.bloxa.storage.CacheStore;
import com.bloxa.storage.SessionStore;

/** Composition root: one instance of every service, wired to the same Supabase project as Android. */
public final class AppServices implements AutoCloseable {
    public final AppConfig config;
    public final AuthService auth;
    public final ServiceContext ctx;
    public final ProfileService profiles;
    public final GameService games;
    public final SocialService social;
    public final AvatarService avatars;
    public final DeveloperService developer;
    public final com.bloxa.services.AdminService admin;

    public AppServices(AppConfig config) {
        this(config, new JdkHttpTransport(), SessionStore.forPlatform(config.dataDir()));
    }

    /** Injectable transport/session store (automated UI tests use a fixture transport; production never does). */
    public AppServices(AppConfig config, com.bloxa.networking.HttpTransport transport, SessionStore sessionStore) {
        this.config = config;
        SupabaseClient client = new SupabaseClient(config, transport);
        this.auth = new AuthService(client, sessionStore);
        this.ctx = new ServiceContext(client, auth, new CacheStore(config.dataDir().resolve("cache")));
        this.profiles = new ProfileService(ctx);
        this.games = new GameService(ctx);
        this.social = new SocialService(ctx);
        this.avatars = new AvatarService(ctx);
        this.developer = new DeveloperService(ctx);
        this.admin = new com.bloxa.services.AdminService(ctx);
    }

    /** Signs out and wipes this user's offline cache. */
    public void signOut() {
        ctx.cache().clearUser();
        auth.signOut();
    }

    @Override
    public void close() { ctx.close(); }
}
