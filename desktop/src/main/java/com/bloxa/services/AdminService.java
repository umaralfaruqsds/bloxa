package com.bloxa.services;

import com.bloxa.core.BloxaException;
import com.bloxa.models.Staff;
import com.bloxa.networking.Endpoints;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Staff (moderator/admin) review queues and decisions. Every call is enforced on the server:
 * queue reads go through RLS (private.is_staff()) and decisions through SECURITY DEFINER RPCs that start with
 * private.require_staff(), so hiding the Admin page from players is convenience, not the security boundary.
 */
public final class AdminService {
    private static final TypeReference<List<Staff.DeveloperApplication>> APPLICATIONS = new TypeReference<>() {};
    private static final TypeReference<List<Staff.Publication>> PUBLICATIONS = new TypeReference<>() {};
    private static final TypeReference<List<Staff.UserReport>> USER_REPORTS = new TypeReference<>() {};
    private static final TypeReference<List<Staff.GameReport>> GAME_REPORTS = new TypeReference<>() {};
    public static final int MAX_NOTE = 1000;

    public enum ReportType { USER, GAME }

    public enum Resolution {
        REVIEWING("reviewing"), RESOLVED("resolved"), DISMISSED("dismissed");
        final String wire;
        Resolution(String wire) { this.wire = wire; }
    }

    public record Queues(List<Staff.DeveloperApplication> applications, List<Staff.Publication> publications,
                         List<Staff.UserReport> userReports, List<Staff.GameReport> gameReports) {
        public int total() { return applications.size() + publications.size() + userReports.size() + gameReports.size(); }
    }

    private final ServiceContext ctx;

    public AdminService(ServiceContext ctx) { this.ctx = ctx; }

    /** All four queues in one background task (oldest first, so nothing waits forever). */
    public CompletableFuture<Queues> queues() {
        return ctx.async(() -> new Queues(
                ctx.client().call(Endpoints.Route.of(Endpoints.STAFF_DEVELOPER_APPLICATIONS), null, APPLICATIONS),
                ctx.client().call(Endpoints.Route.of(Endpoints.STAFF_PUBLICATIONS), null, PUBLICATIONS),
                ctx.client().call(Endpoints.Route.of(Endpoints.STAFF_USER_REPORTS), null, USER_REPORTS),
                ctx.client().call(Endpoints.Route.of(Endpoints.STAFF_GAME_REPORTS), null, GAME_REPORTS)));
    }

    public CompletableFuture<Void> reviewDeveloper(UUID userId, boolean approve, String note) {
        return ctx.run(() -> {
            Map<String, Object> args = new HashMap<>();
            args.put("p_user_id", userId);
            args.put("p_approve", approve);
            args.put("p_note", note(note, !approve));
            ctx.client().callVoid(Endpoints.Route.of(Endpoints.REVIEW_DEVELOPER_APPLICATION), args);
        });
    }

    public CompletableFuture<Void> reviewPublication(UUID publicationId, boolean approve, String note) {
        return ctx.run(() -> {
            Map<String, Object> args = new HashMap<>();
            args.put("p_publication_id", publicationId);
            args.put("p_approve", approve);
            args.put("p_note", note(note, !approve));
            ctx.client().callVoid(Endpoints.Route.of(Endpoints.REVIEW_PUBLICATION), args);
        });
    }

    public CompletableFuture<Void> resolveReport(ReportType type, UUID reportId, Resolution status, String note) {
        return ctx.run(() -> {
            Map<String, Object> args = new HashMap<>();
            args.put("p_report_type", type == ReportType.USER ? "user" : "game");
            args.put("p_report_id", reportId);
            args.put("p_status", status.wire);
            args.put("p_note", note(note, false));
            ctx.client().callVoid(Endpoints.Route.of(Endpoints.RESOLVE_REPORT), args);
        });
    }

    /** Warn or suspend a player from a report. Bans and staff changes stay in the database console on purpose. */
    public CompletableFuture<UUID> moderateUser(UUID userId, String action, String reason, Integer durationHours, UUID reportId) {
        if (!"warn".equals(action) && !"suspend".equals(action)) {
            return CompletableFuture.failedFuture(new BloxaException("VALIDATION_FAILED", "Only warn or suspend are available here."));
        }
        return ctx.async(() -> {
            Map<String, Object> args = new HashMap<>();
            args.put("p_user_id", userId);
            args.put("p_action", action);
            args.put("p_reason", reason(reason));
            args.put("p_duration_hours", "suspend".equals(action) ? durationHours : null);
            args.put("p_report_id", reportId);
            return ctx.client().call(Endpoints.Route.of(Endpoints.MODERATE_USER), args, UUID.class);
        });
    }

    public CompletableFuture<UUID> removeGame(UUID gameId, String reason, UUID reportId) {
        return ctx.async(() -> {
            Map<String, Object> args = new HashMap<>();
            args.put("p_game_id", gameId);
            args.put("p_action", "remove_game");
            args.put("p_reason", reason(reason));
            args.put("p_report_id", reportId);
            return ctx.client().call(Endpoints.Route.of(Endpoints.MODERATE_GAME), args, UUID.class);
        });
    }

    private static String note(String note, boolean required) {
        String n = note == null ? "" : note.strip();
        if (required && n.length() < 3) throw new BloxaException("VALIDATION_FAILED", "Please give a short reason (at least 3 characters).");
        if (n.length() > MAX_NOTE) throw new BloxaException("VALIDATION_FAILED", "Notes are at most " + MAX_NOTE + " characters.");
        return n.isEmpty() ? null : n;
    }

    private static String reason(String reason) {
        String r = reason == null ? "" : reason.strip();
        if (r.length() < 3 || r.length() > 500) throw new BloxaException("VALIDATION_FAILED", "Reasons are 3–500 characters.");
        return r;
    }
}
