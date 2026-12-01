package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.core.BloxaException;
import com.bloxa.models.Staff;
import com.bloxa.services.AdminService;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Modal;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Staff-only review desk: developer applications, game versions waiting for review, and player/game reports.
 * Visible in the sidebar only for moderators/admins; every action is re-checked by the server (require_staff + RLS).
 */
public final class AdminScreen extends Screen {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM, HH:mm");
    private final StatePane state = new StatePane();

    public AdminScreen(AppServices app, Navigator nav) {
        super(app, nav, "Admin", refreshButton());
        setSubtitle("Review developer applications, game submissions and reports. Oldest items are shown first.");
        ((Button) header.getChildren().get(header.getChildren().size() - 1)).setOnAction(e -> load());
        body.getChildren().add(state);
        state.setRetry(this::load);
        load();
    }

    private static Button refreshButton() { return Fx.button("Refresh", Icons.ROTATE, "ghost"); }

    private void load() {
        state.showLoading();
        Fx.then(app.profiles.myAccount(), acc -> {
            if (acc.value().status() == null || !acc.value().status().isStaff()) {
                state.showEmpty(Icons.LOCK, "Staff only", "This page is for BLOXA moderators and admins.", null);
                return;
            }
            Fx.then(app.admin.queues(), this::render, state::showError);
        }, state::showError);
    }

    private void render(AdminService.Queues q) {
        HBox tiles = new HBox(16,
                tile(Icons.CODE, q.applications().size(), "Developer applications"),
                tile(Icons.UPLOAD, q.publications().size(), "Games to review"),
                tile(Icons.FLAG, q.userReports().size() + q.gameReports().size(), "Open reports"));
        tiles.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));

        VBox page = new VBox(28, tiles,
                section("Developer applications", list(q.applications(), this::applicationRow, "No applications waiting.")),
                section("Games waiting for review", list(q.publications(), this::publicationRow, "No game versions waiting.")),
                section("Player reports", list(q.userReports(), this::userReportRow, "No open player reports.")),
                section("Game reports", list(q.gameReports(), this::gameReportRow, "No open game reports.")));
        state.showContent(page);
    }

    // ------------------------------------------------------------------ rows

    private Node applicationRow(Staff.DeveloperApplication a) {
        VBox meta = new VBox(4, Fx.label(a.studioName(), "h3"),
                Fx.label(person(a.applicant()) + " · applied " + when(a.createdAt()), "small", "muted"));
        if (a.about() != null && !a.about().isBlank()) meta.getChildren().add(Fx.wrap(a.about(), "body"));
        if (a.website() != null && !a.website().isBlank()) meta.getChildren().add(Fx.label(a.website(), "small", "subtle"));
        Button approve = Fx.button("Approve", Icons.CHECK, "primary");
        Button reject = Fx.button("Reject", Icons.CLOSE, "ghost");
        approve.setOnAction(e -> decide("Approve " + a.studioName() + "?",
                "They will be able to create games and submit versions for review.", "Approve", false, false,
                note -> app.admin.reviewDeveloper(a.userId(), true, note)));
        reject.setOnAction(e -> decide("Reject " + a.studioName() + "?",
                "The applicant sees your note and can apply again.", "Reject", true, true,
                note -> app.admin.reviewDeveloper(a.userId(), false, note)));
        return row(Fx.iconCircle(Icons.CODE, 40, "accent"), meta, approve, reject);
    }

    private Node publicationRow(Staff.Publication p) {
        String title = p.game() != null ? p.game().title() : "Untitled game";
        String version = p.version() != null ? "v" + p.version().versionLabel() : "";
        String size = p.version() != null && p.version().packageSize() != null ? " · " + kb(p.version().packageSize()) : "";
        VBox meta = new VBox(4, Fx.label(title + "  " + version, "h3"),
                Fx.label("by " + person(p.submitter()) + " · submitted " + when(p.submittedAt()) + size, "small", "muted"));
        if (p.version() != null && p.version().changelog() != null && !p.version().changelog().isBlank()) {
            meta.getChildren().add(Fx.wrap("Changes: " + p.version().changelog(), "body"));
        }
        if (p.version() != null && p.version().manifest() != null && p.version().manifest().has("runtime")) {
            meta.getChildren().add(Fx.label("Runtime: " + p.version().manifest().path("runtime").asText()
                    + " · entry: " + p.version().manifest().path("entry_scene").asText("?"), "small", "subtle"));
        }
        Button approve = Fx.button("Publish", Icons.CHECK, "primary");
        Button reject = Fx.button("Reject", Icons.CLOSE, "ghost");
        approve.setOnAction(e -> decide("Publish " + title + " " + version + "?",
                "This version becomes visible to every player.", "Publish", false, false,
                note -> app.admin.reviewPublication(p.id(), true, note)));
        reject.setOnAction(e -> decide("Reject " + title + " " + version + "?",
                "The developer is notified with your note and can submit a fixed version.", "Reject", true, true,
                note -> app.admin.reviewPublication(p.id(), false, note)));
        return row(Fx.iconCircle(Icons.UPLOAD, 40, "cyan"), meta, approve, reject);
    }

    private Node userReportRow(Staff.UserReport r) {
        VBox meta = new VBox(4, Fx.label(person(r.reported()) + " — " + reason(r.reason()), "h3"),
                Fx.label("reported by " + person(r.reporter()) + " · " + when(r.createdAt()) + " · " + r.status(), "small", "muted"));
        if (r.details() != null && !r.details().isBlank()) meta.getChildren().add(Fx.wrap(r.details(), "body"));
        Button act = Fx.button("Warn / suspend", Icons.SHIELD, "primary");
        act.setOnAction(e -> moderateUserModal(r));
        return row(Fx.iconCircle(Icons.FLAG, 40, "warning"), meta, act, resolveButtons(AdminService.ReportType.USER, r.id()));
    }

    private Node gameReportRow(Staff.GameReport r) {
        String title = r.game() != null ? r.game().title() : "Unknown game";
        VBox meta = new VBox(4, Fx.label(title + " — " + reason(r.reason()), "h3"),
                Fx.label("reported by " + person(r.reporter()) + " · " + when(r.createdAt()) + " · " + r.status(), "small", "muted"));
        if (r.details() != null && !r.details().isBlank()) meta.getChildren().add(Fx.wrap(r.details(), "body"));
        Button open = Fx.button("Open game", Icons.EYE, "ghost");
        open.setOnAction(e -> nav.openGame(r.gameId()));
        Button remove = Fx.button("Remove game", Icons.BLOCK, "danger");
        remove.setOnAction(e -> decide("Remove " + title + "?",
                "The game disappears for players and the developer is notified. A reason is required.", "Remove", true, true,
                note -> app.admin.removeGame(r.gameId(), note, r.id()).thenApply(x -> (Void) null)));
        return row(Fx.iconCircle(Icons.FLAG, 40, "warning"), meta, open, remove, resolveButtons(AdminService.ReportType.GAME, r.id()));
    }

    private Node resolveButtons(AdminService.ReportType type, UUID id) {
        Button resolve = Fx.button("Resolve", Icons.CHECK, "ghost");
        Button dismiss = Fx.button("Dismiss", Icons.CLOSE, "ghost");
        resolve.setOnAction(e -> decide("Mark report resolved?", "Use this after you have taken action.", "Resolve", false, false,
                note -> app.admin.resolveReport(type, id, AdminService.Resolution.RESOLVED, note)));
        dismiss.setOnAction(e -> decide("Dismiss report?", "Use this when no rule was broken.", "Dismiss", false, false,
                note -> app.admin.resolveReport(type, id, AdminService.Resolution.DISMISSED, note)));
        return new VBox(6, resolve, dismiss);
    }

    // ------------------------------------------------------------------ modals

    /** Confirmation with an optional (or required) note, then runs the action and reloads the queues. */
    private void decide(String title, String message, String confirm, boolean danger, boolean noteRequired,
                        Function<String, CompletableFuture<Void>> action) {
        TextArea note = new TextArea();
        note.setPromptText(noteRequired ? "Reason (required, shown to the person)" : "Note (optional)");
        note.setPrefRowCount(3);
        note.setWrapText(true);
        note.setTextFormatter(new javafx.scene.control.TextFormatter<String>(c ->
                c.getControlNewText().length() <= AdminService.MAX_NOTE ? c : null));
        Label err = Fx.label("", "field-error");
        Button cancel = Fx.button("Cancel", null, "ghost");
        Button ok = Fx.button(confirm, null, danger ? "danger" : "primary");
        Modal m = Modal.show(title, new VBox(12, Fx.wrap(message, "muted"), note, err, Modal.actions(cancel, ok)), 480);
        cancel.setOnAction(e -> m.close());
        ok.setOnAction(e -> {
            String n = note.getText().strip();
            if (noteRequired && n.length() < 3) { err.setText("Please write a short reason (at least 3 characters)."); return; }
            Fx.then(Fx.busy(ok, action.apply(n)), v -> {
                m.close();
                Fx.toast("Done.", false);
                load();
            }, (BloxaException x) -> err.setText(x.getMessage()));
        });
    }

    private void moderateUserModal(Staff.UserReport r) {
        ComboBox<String> action = new ComboBox<>();
        action.getItems().addAll("Warn", "Suspend 24 hours", "Suspend 3 days", "Suspend 7 days");
        action.getSelectionModel().selectFirst();
        TextArea reason = new TextArea();
        reason.setPromptText("Reason (required, shown to the player)");
        reason.setPrefRowCount(3);
        reason.setWrapText(true);
        Label err = Fx.label("", "field-error");
        Button cancel = Fx.button("Cancel", null, "ghost");
        Button ok = Fx.button("Apply", null, "danger");
        Modal m = Modal.show("Moderate " + person(r.reported()), new VBox(12,
                Fx.field("Action", action, null), Fx.field("Reason", reason, null), err, Modal.actions(cancel, ok)), 480);
        cancel.setOnAction(e -> m.close());
        ok.setOnAction(e -> {
            String text = reason.getText().strip();
            if (text.length() < 3 || text.length() > 500) { err.setText("Reasons are 3–500 characters."); return; }
            int idx = action.getSelectionModel().getSelectedIndex();
            String kind = idx == 0 ? "warn" : "suspend";
            Integer hours = switch (idx) { case 1 -> 24; case 2 -> 72; case 3 -> 168; default -> null; };
            Fx.then(Fx.busy(ok, app.admin.moderateUser(r.reportedUserId(), kind, text, hours, r.id())), id -> {
                m.close();
                Fx.toast("Action applied. Remember to resolve the report.", false);
                load();
            }, (BloxaException x) -> err.setText(x.getMessage()));
        });
    }

    // ------------------------------------------------------------------ helpers

    private static <T> Node list(List<T> items, Function<T, Node> row, String empty) {
        if (items.isEmpty()) return Fx.card(8, Fx.label(empty, "muted"));
        VBox v = new VBox(10);
        items.forEach(i -> v.getChildren().add(row.apply(i)));
        return v;
    }

    private static HBox row(Node icon, VBox meta, Node... actions) {
        HBox.setHgrow(meta, Priority.ALWAYS);
        meta.setMaxWidth(Double.MAX_VALUE);
        HBox h = Fx.hbox(16, icon, meta);
        h.getChildren().addAll(actions);
        h.getStyleClass().add("list-row");
        return h;
    }

    private static Node tile(String icon, int value, String label) {
        return Fx.card(6, Fx.hbox(12, Fx.iconCircle(icon, 40, value > 0 ? "accent" : null),
                new VBox(2, Fx.label(Integer.toString(value), "h2"), Fx.label(label, "small", "muted"))));
    }

    private static String person(Staff.Person p) { return p == null ? "Unknown player" : p.label(); }

    private static String when(OffsetDateTime t) { return t == null ? "—" : t.format(WHEN); }

    private static String reason(Enum<?> r) {
        return r == null ? "Other" : Fx.cap(r.name().replace('_', ' ').toLowerCase(Locale.ROOT));
    }

    private static String kb(long bytes) {
        return bytes >= 1024 * 1024 ? String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0) : (bytes / 1024 + " KB");
    }
}
