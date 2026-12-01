package com.bloxa.networking;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Canonical endpoints — byte-for-byte equal to shared/contracts/common/queries.json ("auth" + "rest").
 * EndpointsTest fails the build if these drift from the contract.
 */
public final class Endpoints {
    private Endpoints() {}

    private static final String GAME_COLS = "id,developer_id,title,slug,description,thumbnail_url,category_id,status,"
            + "current_version_id,play_count,favorite_count,rating_count,rating_avg,published_at,created_at,updated_at";
    private static final String DEV_EMBED = ",developer:profiles!games_developer_id_fkey(username,display_name)";
    private static final String PROFILE_COLS = "id,username,display_name,avatar_url,bio,created_at,updated_at";
    private static final String CATALOG_COLS = "id,slug,name,slot,rarity,appearance,is_default";

    public static final String SIGN_UP = "POST /auth/v1/signup";
    public static final String SIGN_IN = "POST /auth/v1/token?grant_type=password";
    public static final String REFRESH = "POST /auth/v1/token?grant_type=refresh_token";
    public static final String SIGN_OUT = "POST /auth/v1/logout?scope=local";
    public static final String RECOVER = "POST /auth/v1/recover";

    public static final String MY_ACCOUNT = "POST /rest/v1/rpc/get_my_account";
    public static final String USERNAME_AVAILABLE = "POST /rest/v1/rpc/username_available";
    public static final String PROFILE_BY_ID = "GET /rest/v1/profiles?select=" + PROFILE_COLS + "&id=eq.{id}";
    public static final String PROFILE_BY_USERNAME = "GET /rest/v1/profiles?select=" + PROFILE_COLS + "&username=ilike.{username}";
    public static final String UPDATE_PROFILE = "PATCH /rest/v1/profiles?id=eq.{id}";
    public static final String UPDATE_SETTINGS = "PATCH /rest/v1/user_settings?user_id=eq.{id}";

    public static final String CATEGORIES = "GET /rest/v1/game_categories?select=id,slug,name,sort_order&order=sort_order.asc";
    public static final String GAMES_LIST = "GET /rest/v1/games?select=" + GAME_COLS + DEV_EMBED + "&status=eq.published";
    public static final String GAME_DETAIL = "GET /rest/v1/games?select=" + GAME_COLS + DEV_EMBED + "&id=eq.{id}";
    public static final String MY_GAMES = "GET /rest/v1/games?select=" + GAME_COLS + "&developer_id=eq.{id}&order=updated_at.desc";
    public static final String CREATE_GAME = "POST /rest/v1/games";
    public static final String UPDATE_GAME = "PATCH /rest/v1/games?id=eq.{id}";
    public static final String GAME_REVIEWS = "GET /rest/v1/game_reviews?select=id,game_id,user_id,rating,body,created_at,updated_at,"
            + "author:profiles!game_reviews_user_id_fkey(username,display_name)&game_id=eq.{id}&order=created_at.desc";
    public static final String UPSERT_REVIEW = "POST /rest/v1/game_reviews?on_conflict=game_id,user_id";
    public static final String FAVORITES = "GET /rest/v1/game_favorites?select=game_id,created_at&order=created_at.desc";
    public static final String ADD_FAVORITE = "POST /rest/v1/game_favorites";
    public static final String REMOVE_FAVORITE = "DELETE /rest/v1/game_favorites?game_id=eq.{id}";
    public static final String RECORD_PLAY = "POST /rest/v1/rpc/record_play";
    public static final String GAME_VERSIONS = "GET /rest/v1/game_versions?select=id,game_id,version_label,changelog,package_path,"
            + "package_sha256,package_size,status,created_at&game_id=eq.{id}&order=created_at.desc";
    public static final String CREATE_VERSION = "POST /rest/v1/game_versions";
    public static final String SUBMIT_VERSION = "POST /rest/v1/rpc/submit_game_version";
    public static final String WITHDRAW_PUBLICATION = "POST /rest/v1/rpc/withdraw_publication";
    public static final String GAME_STATS = "GET /rest/v1/game_daily_stats?select=day,plays,favorites&game_id=eq.{id}&order=day.desc&limit=30";
    public static final String APPLY_DEVELOPER = "POST /rest/v1/rpc/apply_for_developer";
    public static final String DEVELOPER_PROFILE = "GET /rest/v1/developer_profiles?select=user_id,studio_name,about,website,"
            + "application_status,review_note,created_at&user_id=eq.{id}";
    public static final String DEVELOPER_PERMISSIONS = "GET /rest/v1/developer_permissions?select=can_publish,can_upload_assets,max_games&user_id=eq.{id}";

    public static final String LIST_FRIENDS = "POST /rest/v1/rpc/list_friends";
    public static final String SEND_FRIEND_REQUEST = "POST /rest/v1/rpc/send_friend_request";
    public static final String RESPOND_FRIEND_REQUEST = "POST /rest/v1/rpc/respond_friend_request";
    public static final String REMOVE_FRIEND = "POST /rest/v1/rpc/remove_friend";
    public static final String BLOCK_USER = "POST /rest/v1/rpc/block_user";
    public static final String UNBLOCK_USER = "POST /rest/v1/rpc/unblock_user";
    public static final String BLOCKED_USERS = "GET /rest/v1/blocked_users?select=blocked_id,created_at";
    public static final String NOTIFICATIONS = "GET /rest/v1/notifications?select=id,user_id,kind,payload,read_at,created_at&order=created_at.desc";
    public static final String MARK_NOTIFICATIONS_READ = "POST /rest/v1/rpc/mark_notifications_read";
    public static final String REPORT_USER = "POST /rest/v1/rpc/report_user";
    public static final String REPORT_GAME = "POST /rest/v1/rpc/report_game";

    public static final String AVATAR_CATALOG = "GET /rest/v1/avatar_catalog?select=" + CATALOG_COLS + "&order=slot.asc,name.asc";
    public static final String AVATAR_EQUIPMENT = "GET /rest/v1/avatar_equipment?select=slot,item:avatar_catalog(" + CATALOG_COLS + ")&user_id=eq.{id}";
    public static final String AVATAR_INVENTORY = "GET /rest/v1/avatar_inventory?select=source,acquired_at,item:avatar_catalog(" + CATALOG_COLS
            + ")&order=acquired_at.desc";
    public static final String EQUIP_ITEM = "POST /rest/v1/rpc/equip_item";
    public static final String UNEQUIP_SLOT = "POST /rest/v1/rpc/unequip_slot";
    public static final String MARKETPLACE_ITEMS = "GET /rest/v1/marketplace_items?select=id,price_credits,is_listed,available_from,available_until,"
            + "item:avatar_catalog(" + CATALOG_COLS + ")&is_listed=eq.true&order=price_credits.asc";
    public static final String PURCHASE_ITEM = "POST /rest/v1/rpc/purchase_item";
    public static final String CLAIM_DAILY_REWARD = "POST /rest/v1/rpc/claim_daily_reward";
    public static final String TRANSACTIONS = "GET /rest/v1/marketplace_transactions?select=id,kind,amount,balance_after,"
            + "marketplace_item_id,reward_id,reason,created_at&order=created_at.desc";

    // ------------------------------------------------------------------ staff (queries.json "staff" section)
    private static final String PERSON = "(username,display_name)";
    public static final String STAFF_DEVELOPER_APPLICATIONS = "GET /rest/v1/developer_profiles?select=user_id,studio_name,about,website,"
            + "application_status,created_at,applicant:profiles!developer_profiles_user_id_fkey" + PERSON
            + "&application_status=eq.pending&order=created_at.asc";
    public static final String STAFF_PUBLICATIONS = "GET /rest/v1/game_publications?select=id,game_id,version_id,submitted_at,"
            + "game:games!game_publications_game_id_fkey(title,description,status),"
            + "version:game_versions!game_publications_version_id_fkey(version_label,changelog,package_size,manifest),"
            + "submitter:profiles!game_publications_submitted_by_fkey" + PERSON + "&status=eq.pending&order=submitted_at.asc";
    public static final String STAFF_USER_REPORTS = "GET /rest/v1/user_reports?select=id,reported_user_id,reason,details,status,created_at,"
            + "reporter:profiles!user_reports_reporter_id_fkey" + PERSON + ",reported:profiles!user_reports_reported_user_id_fkey" + PERSON
            + "&status=in.(open,reviewing)&order=created_at.asc";
    public static final String STAFF_GAME_REPORTS = "GET /rest/v1/game_reports?select=id,game_id,reason,details,status,created_at,"
            + "reporter:profiles!game_reports_reporter_id_fkey" + PERSON + ",game:games!game_reports_game_id_fkey(title,status)"
            + "&status=in.(open,reviewing)&order=created_at.asc";
    public static final String REVIEW_DEVELOPER_APPLICATION = "POST /rest/v1/rpc/review_developer_application";
    public static final String REVIEW_PUBLICATION = "POST /rest/v1/rpc/review_publication";
    public static final String RESOLVE_REPORT = "POST /rest/v1/rpc/resolve_report";
    public static final String MODERATE_USER = "POST /rest/v1/rpc/moderate_user";
    public static final String MODERATE_GAME = "POST /rest/v1/rpc/moderate_game";

    /** Staff-only routes, key (as in queries.json "staff") -> spec. Kept apart so player clients need not implement them. */
    public static final Map<String, String> STAFF;
    static {
        Map<String, String> s = new LinkedHashMap<>();
        s.put("staff_developer_applications", STAFF_DEVELOPER_APPLICATIONS); s.put("staff_publications", STAFF_PUBLICATIONS);
        s.put("staff_user_reports", STAFF_USER_REPORTS); s.put("staff_game_reports", STAFF_GAME_REPORTS);
        s.put("review_developer_application", REVIEW_DEVELOPER_APPLICATION); s.put("review_publication", REVIEW_PUBLICATION);
        s.put("resolve_report", RESOLVE_REPORT); s.put("moderate_user", MODERATE_USER); s.put("moderate_game", MODERATE_GAME);
        STAFF = Collections.unmodifiableMap(s);
    }

    /**
     * Escapes a user-supplied value for a PostgREST like/ilike pattern so it is matched literally:
     * backslash, '_' and '%' are escaped and the PostgREST wildcard '*' plus filter syntax chars (',', '(', ')')
     * are dropped. Use for every like/ilike value built from user input.
     */
    public static String likeLiteral(String raw) {
        if (raw == null) return "";
        StringBuilder b = new StringBuilder(raw.length() + 8);
        for (char c : raw.toCharArray()) {
            switch (c) {
                case '\\', '_', '%' -> b.append('\\').append(c);
                case '*', ',', '(', ')' -> b.append(' ');
                default -> { if (!Character.isISOControl(c)) b.append(c); }
            }
        }
        return b.toString();
    }

    /** key (as in queries.json) -> spec. */
    public static final Map<String, String> ALL;
    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("sign_up", SIGN_UP); m.put("sign_in", SIGN_IN); m.put("refresh", REFRESH); m.put("sign_out", SIGN_OUT);
        m.put("recover", RECOVER);
        m.put("my_account", MY_ACCOUNT); m.put("username_available", USERNAME_AVAILABLE); m.put("profile_by_id", PROFILE_BY_ID);
        m.put("profile_by_username", PROFILE_BY_USERNAME); m.put("update_profile", UPDATE_PROFILE);
        m.put("update_settings", UPDATE_SETTINGS);
        m.put("categories", CATEGORIES); m.put("games_list", GAMES_LIST); m.put("game_detail", GAME_DETAIL);
        m.put("my_games", MY_GAMES); m.put("create_game", CREATE_GAME); m.put("update_game", UPDATE_GAME);
        m.put("game_reviews", GAME_REVIEWS); m.put("upsert_review", UPSERT_REVIEW); m.put("favorites", FAVORITES);
        m.put("add_favorite", ADD_FAVORITE); m.put("remove_favorite", REMOVE_FAVORITE); m.put("record_play", RECORD_PLAY);
        m.put("game_versions", GAME_VERSIONS); m.put("create_version", CREATE_VERSION); m.put("submit_version", SUBMIT_VERSION);
        m.put("withdraw_publication", WITHDRAW_PUBLICATION); m.put("game_stats", GAME_STATS);
        m.put("apply_developer", APPLY_DEVELOPER); m.put("developer_profile", DEVELOPER_PROFILE);
        m.put("developer_permissions", DEVELOPER_PERMISSIONS);
        m.put("list_friends", LIST_FRIENDS); m.put("send_friend_request", SEND_FRIEND_REQUEST);
        m.put("respond_friend_request", RESPOND_FRIEND_REQUEST); m.put("remove_friend", REMOVE_FRIEND);
        m.put("block_user", BLOCK_USER); m.put("unblock_user", UNBLOCK_USER); m.put("blocked_users", BLOCKED_USERS);
        m.put("notifications", NOTIFICATIONS); m.put("mark_notifications_read", MARK_NOTIFICATIONS_READ);
        m.put("report_user", REPORT_USER); m.put("report_game", REPORT_GAME);
        m.put("avatar_catalog", AVATAR_CATALOG); m.put("avatar_equipment", AVATAR_EQUIPMENT);
        m.put("avatar_inventory", AVATAR_INVENTORY); m.put("equip_item", EQUIP_ITEM); m.put("unequip_slot", UNEQUIP_SLOT);
        m.put("marketplace_items", MARKETPLACE_ITEMS); m.put("purchase_item", PURCHASE_ITEM);
        m.put("claim_daily_reward", CLAIM_DAILY_REWARD); m.put("transactions", TRANSACTIONS);
        ALL = Collections.unmodifiableMap(m);
    }

    /** A parsed "METHOD /path?query" spec. */
    public record Route(String method, String pathAndQuery) {
        public static Route of(String spec) {
            int sp = spec.indexOf(' ');
            return new Route(spec.substring(0, sp), spec.substring(sp + 1));
        }

        /** Replaces {name} placeholders with URL-encoded values. */
        public Route with(Map<String, String> params) {
            String p = pathAndQuery;
            for (Map.Entry<String, String> e : params.entrySet()) {
                p = p.replace("{" + e.getKey() + "}", URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
            }
            if (p.contains("{")) throw new IllegalArgumentException("Unfilled placeholder in " + p);
            return new Route(method, p);
        }

        public Route with(String name, Object value) { return with(Map.of(name, String.valueOf(value))); }

        /** Appends raw query parameters (already PostgREST-formatted, values URL-encoded here). */
        public Route query(String key, String value) {
            String sep = pathAndQuery.contains("?") ? "&" : "?";
            return new Route(method, pathAndQuery + sep + key + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8));
        }
    }
}
