package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.core.BloxaException;
import com.bloxa.models.Games;
import com.bloxa.services.DeveloperService;
import com.bloxa.ui.Covers;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Modal;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StudioAction;
import com.bloxa.ui.StatePane;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.IOException;
import java.nio.file.Files;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Developer program: apply, then manage games — metadata, thumbnail, versions, package submission for
 * moderation, and analytics. Packages are validated locally AND on the server; nothing in them is executed.
 */
public final class DeveloperScreen extends Screen {
    private final StatePane state = new StatePane();
    private List<Games.Category> categories = List.of();
    private DeveloperService.DeveloperState devState;

    public DeveloperScreen(AppServices app, Navigator nav) {
        super(app, nav, "Create");
        setSubtitle("Everyone can make games on BLOXA — no developer application. Build with BLOXA Studio, submit for review, track how players respond.");
        body.getChildren().add(state);
        state.setRetry(this::load);
        Fx.then(app.games.categories(), c -> categories = c.value(), e -> { });
        load();
    }

    private void load() {
        state.showLoading();
        Fx.then(app.developer.state(), s -> {
            devState = s;
            if (s.canPublish()) dashboard();
            else noAccess(s.profile().orElse(null));
        }, state::showError);
    }

    // ------------------------------------------------------------------ access

    /**
     * Every account gets creator access automatically at signup (backend migration 0012), so there is no application
     * form any more. This only shows when a moderator took access away, or for a moment while it is being set up.
     */
    private void noAccess(Games.DeveloperProfile p) {
        boolean revoked = p != null && p.applicationStatus() == Games.ApplicationStatus.REVOKED;
        Button retry = Fx.button("Refresh", Icons.ROTATE, "ghost");
        retry.setOnAction(e -> load());
        VBox card = Fx.card(12, Fx.hbox(12, Fx.iconCircle(revoked ? Icons.SHIELD : Icons.CLOCK, 44, revoked ? "warning" : "accent"),
                        new VBox(2, Fx.label(revoked ? "Game creation is paused for this account" : "Setting up your creator access", "h2"),
                                Fx.label(revoked ? "A moderator paused it" : "This only takes a moment", "muted"))),
                Fx.wrap(revoked
                        ? (p.reviewNote() == null ? "Contact BLOXA support if you think this is a mistake." : "Moderator note: " + p.reviewNote())
                        : "Everyone on BLOXA can make games without applying. If this message stays, sign out and sign in again.", "body"),
                Fx.hbox(0, retry));
        card.setMaxWidth(620);
        state.showContent(card);
    }

    // ------------------------------------------------------------------ dashboard

    private void dashboard() {
        Fx.then(app.developer.myGames(), games -> {
            long plays = games.stream().mapToLong(Games.Game::playCount).sum();
            long favs = games.stream().mapToLong(Games.Game::favoriteCount).sum();
            long live = games.stream().filter(g -> g.status() == Games.GameStatus.PUBLISHED).count();
            int max = devState.permissions().map(Games.DeveloperPermissions::maxGames).orElse(0);
            HBox tiles = new HBox(16, tile(Icons.GRID, games.size() + (max > 0 ? " / " + max : ""), "Games"),
                    tile(Icons.SPARKLE, Long.toString(live), "Published"), tile(Icons.PLAY, Fx.compact(plays), "Total plays"),
                    tile(Icons.HEART, Fx.compact(favs), "Favorites"));
            tiles.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));

            String studio = devState.profile().map(Games.DeveloperProfile::studioName).orElse("Your studio");
            Button create = Fx.button("New game", Icons.PLUS, "ghost");
            create.setDisable(max > 0 && games.size() >= max);
            create.setOnAction(e -> newGameModal());
            Button studioBtn = Fx.button("Buka BLOXA Studio", Icons.SPARKLE, "primary");
            studioBtn.setDisable(!StudioAction.available() || (max > 0 && games.size() >= max));
            studioBtn.setOnAction(e -> StudioAction.openNew(app, studioBtn));
            Node studioCard = Fx.card(10, Fx.hbox(12, Fx.iconCircle(Icons.SPARKLE, 40, "accent"),
                    new VBox(2, Fx.label("BLOXA Studio", "h3"), Fx.wrap("Bikin game tanpa coding: taruh benda, beri aturan \"Ketika… maka…\", coba main, lalu unggah.", "small", "muted"))),
                    studioBtn);
            VBox list = new VBox(10);
            for (Games.Game g : games) {
                Button open = Fx.button("Manage", Icons.CHEVRON_RIGHT, "ghost");
                open.setOnAction(e -> editor(g));
                Button edit = Fx.button("Edit di Studio", Icons.EDIT, "ghost");
                edit.setDisable(!StudioAction.available());
                edit.setOnAction(e -> StudioAction.openGame(app, g, edit));
                VBox meta = new VBox(4, Fx.label(g.title(), "h3"), Fx.label(Fx.compact(g.playCount()) + " plays · " + g.favoriteCount() + " favorites"
                        + (g.updatedAt() != null ? " · updated " + g.updatedAt().format(DateTimeFormatter.ofPattern("d MMM")) : ""), "small", "muted"));
                HBox.setHgrow(meta, Priority.ALWAYS);
                Button del = Fx.button("Hapus", null, "ghost");
                del.setOnAction(e -> deleteGameModal(g));
                HBox row = Fx.hbox(16, Covers.of(g, 112, 63, 10, false), meta, statusPill(g.status()), edit, open, del);
                row.getStyleClass().add("list-row");
                list.getChildren().add(row);
            }
            Node gamesArea = games.isEmpty() ? Fx.card(8, Fx.label("No games yet", "h3"), Fx.label("Create your first game to start publishing.", "muted")) : list;
            state.showContent(new VBox(22,
                    Fx.hbox(12, Fx.iconCircle(Icons.CODE, 44, "accent"), new VBox(2, Fx.label(studio, "h2"), Fx.tag("Creator — no developer application needed", "success"))),
                    tiles, studioCard, Fx.hbox(10, Fx.label("Your games", "h2"), Fx.spacer(), create), gamesArea));
        }, state::showError);
    }

    /** Delete confirmation: the creator must type the exact title (protects against accidental clicks). */
    private void deleteGameModal(Games.Game g) {
        javafx.scene.control.TextField typed = new javafx.scene.control.TextField();
        typed.setPromptText(g.title());
        javafx.scene.control.Label err = Fx.label("", "field-error");
        Button cancel = Fx.button("Batal", null, "ghost");
        Button ok = Fx.button("Hapus selamanya", null, "danger");
        ok.setDisable(true);
        typed.textProperty().addListener((o, a, b) -> ok.setDisable(!b.strip().equals(g.title().strip())));
        javafx.scene.control.Label name = Fx.label(g.title(), "h3");
        Modal m = Modal.show("Hapus game?", new VBox(12,
                Fx.wrap("Game ini, semua versinya, ulasan, favorit, jumlah main dan file-nya akan dihapus selamanya dan tidak bisa dikembalikan. "
                        + "Pemain tidak bisa memainkannya lagi.", "muted"),
                Fx.wrap("Ketik nama game untuk konfirmasi:", "small"), name, typed, err, Modal.actions(cancel, ok)), 480);
        cancel.setOnAction(e -> m.close());
        ok.setOnAction(e -> Fx.then(Fx.busy(ok, app.developer.deleteGame(g.id(), typed.getText().strip())), v -> {
            m.close();
            Fx.toast("“" + g.title() + "” dihapus.", false);
            dashboard();
        }, (BloxaException x) -> err.setText(x.getMessage())));
    }

    private static Node tile(String icon, String value, String caption) {
        VBox v = new VBox(6, Fx.hbox(8, Icons.icon(icon, 16), Fx.label(caption, "small", "muted")), Fx.label(value, "stat-value"));
        v.getStyleClass().add("stat-tile");
        return v;
    }

    private ComboBox<Games.Category> categoryBox(Integer selected) {
        ComboBox<Games.Category> cat = new ComboBox<>();
        cat.getItems().setAll(categories);
        cat.setPromptText("Choose a category");
        cat.setConverter(new javafx.util.StringConverter<>() {
            public String toString(Games.Category c) { return c == null ? "No category" : c.name(); }
            public Games.Category fromString(String s) { return null; }
        });
        categories.stream().filter(c -> selected != null && c.id() == selected).findFirst().ifPresent(cat::setValue);
        return cat;
    }

    private void newGameModal() {
        TextField title = new TextField();
        title.setPromptText("3–60 characters");
        ComboBox<Games.Category> cat = categoryBox(null);
        Label err = Fx.label("", "field-error");
        Button cancel = Fx.button("Cancel", null, "ghost");
        Button create = Fx.button("Create game", Icons.PLUS, "primary");
        create.setDefaultButton(true);
        Modal m = Modal.show("New game", new VBox(14, Fx.field("Title", title, null), Fx.field("Category", cat, null), err,
                Fx.wrap("New games start as drafts. Nothing is public until a version passes review.", "small", "subtle"), Modal.actions(cancel, create)), 460);
        cancel.setOnAction(e -> m.close());
        create.setOnAction(e -> {
            String t = title.getText().strip();
            if (t.length() < 3 || t.length() > 60) { err.setText("Titles are 3–60 characters."); return; }
            Fx.then(Fx.busy(create, app.developer.createGame(new Games.GameCreate(t, "", cat.getValue() == null ? null : cat.getValue().id()))),
                    g -> { m.close(); editor(g); }, x -> err.setText(x.getMessage()));
        });
    }

    // ------------------------------------------------------------------ editor

    private void editor(Games.Game g) {
        TextField title = new TextField(g.title());
        TextArea desc = new TextArea(g.description());
        desc.setPrefRowCount(5);
        desc.setWrapText(true);
        ComboBox<Games.Category> cat = categoryBox(g.categoryId());
        Button save = Fx.button("Save details", Icons.CHECK, "primary");
        save.setOnAction(e -> Fx.then(Fx.busy(save, app.developer.updateGame(g.id(), new Games.GameUpdate(title.getText().strip(), desc.getText(),
                cat.getValue() == null ? null : cat.getValue().id(), null))), x -> Fx.toast("Saved", false)));
        Button thumb = Fx.button("Upload thumbnail", Icons.UPLOAD, "ghost");
        thumb.setOnAction(e -> choose("PNG image (16:9, max 5 MB)", "*.png").ifPresent(bytes ->
                Fx.then(Fx.busy(thumb, app.developer.uploadThumbnail(g.id(), bytes)), x -> { Fx.toast("Thumbnail updated", false); editor(x); })));
        HBox titleRow = new HBox(16, Fx.field("Title", title, null), Fx.field("Category", cat, null));
        HBox.setHgrow(titleRow.getChildren().get(0), Priority.ALWAYS);
        VBox fields = new VBox(14, titleRow, Fx.field("Description", desc, null), Fx.hbox(10, save, thumb));
        HBox.setHgrow(fields, Priority.ALWAYS);
        VBox art = new VBox(8, Covers.of(g, 288, 162, 12, false), Fx.label(g.thumbnailUrl() == null ? "Generated cover — upload your own art" : "Your thumbnail", "small", "subtle"));
        VBox details = Fx.card(16, Fx.label("Store page", "h2"), new HBox(20, fields, art));

        VBox versions = new VBox(8);
        TextField label = new TextField("1.0.0");
        label.setPromptText("1.0.0");
        label.setPrefWidth(120);
        TextField changelog = new TextField();
        changelog.setPromptText("What changed?");
        HBox.setHgrow(changelog, Priority.ALWAYS);
        Button publish = Fx.button("Choose .bloxa & submit", Icons.UPLOAD, "primary");
        publish.setOnAction(e -> {
            String v = DeveloperService.normalizeVersion(label.getText());
            if (v == null) { Fx.toast("Version must be numbers like 1.0.0", true); return; }
            label.setText(v);
            choose("BLOXA package", "*.bloxa").ifPresent(bytes -> {
                try {
                    DeveloperService.readAndValidateManifest(bytes); // instant local feedback before upload
                } catch (BloxaException ex) {
                    Fx.toast(ex.getMessage(), true);
                    return;
                }
                Fx.then(Fx.busy(publish, app.developer.publishVersion(g.id(), v, changelog.getText(), bytes)), x -> {
                    Fx.toast("Submitted for review. You'll be notified when a moderator decides.", false);
                    label.setText(DeveloperService.nextVersion(v));
                    changelog.clear();
                    loadVersions(g, versions);
                });
            });
        });
        Button withdraw = Fx.button("Withdraw pending submission", null, "ghost");
        withdraw.setOnAction(e -> Modal.confirm("Withdraw submission?", "The pending version goes back to draft and leaves the review queue.",
                "Withdraw", true, () -> Fx.then(app.developer.withdraw(g.id()), x -> { Fx.toast("Submission withdrawn", false); loadVersions(g, versions); })));
        VBox publishing = Fx.card(14, Fx.hbox(10, Fx.label("Versions & publishing", "h2"), Fx.spacer(), withdraw),
                Fx.wrap("Packages are .bloxa ZIP files with a manifest.json and declarative scenes. Scripts and executables are rejected.", "small", "muted"),
                Fx.hbox(10, Fx.field("Version", label, null), Fx.field("Changelog", changelog, null), new VBox(new Label(" "), publish)),
                Fx.divider(), versions);
        HBox.setHgrow(publishing.getChildren().get(2), Priority.ALWAYS);

        NumberAxis y = new NumberAxis();
        y.setMinorTickVisible(false);
        BarChart<String, Number> chart = new BarChart<>(new CategoryAxis(), y);
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(240);
        chart.setBarGap(2);
        chart.setCategoryGap(6);
        Label summary = Fx.label("", "small", "muted");
        Fx.then(app.developer.stats(g.id()), stats -> {
            XYChart.Series<String, Number> s = new XYChart.Series<>();
            stats.stream().sorted(Comparator.comparing(Games.DailyStat::day))
                    .forEach(d -> s.getData().add(new XYChart.Data<>(d.day().format(DateTimeFormatter.ofPattern("d MMM")), d.plays())));
            chart.getData().setAll(List.of(s));
            int total = stats.stream().mapToInt(Games.DailyStat::plays).sum();
            int favs = stats.stream().mapToInt(Games.DailyStat::favorites).sum();
            summary.setText(stats.isEmpty() ? "No activity recorded yet." : total + " plays and " + favs + " new favorites in the last 30 days");
        }, err -> summary.setText(err.getMessage()));
        VBox analytics = Fx.card(8, Fx.label("Analytics · last 30 days", "h2"), summary, chart);

        Button back = Fx.button("All games", Icons.ARROW_LEFT, "ghost");
        back.setOnAction(e -> dashboard());
        Button studio = Fx.button("Edit di BLOXA Studio", Icons.SPARKLE, "primary");
        studio.setDisable(!StudioAction.available());
        studio.setOnAction(e -> StudioAction.openGame(app, g, studio));
        Button del = Fx.button("Hapus game", null, "danger");
        del.setOnAction(e -> deleteGameModal(g));
        VBox danger = Fx.card(8, Fx.label("Hapus game", "h2"),
                Fx.wrap("Game, semua versi, ulasan, favorit, jumlah main dan file-nya dihapus selamanya. Ini tidak bisa dibatalkan.", "small", "muted"),
                Fx.hbox(10, Fx.spacer(), del));
        state.showContent(new VBox(20, Fx.hbox(12, back, Fx.label(g.title(), "h2"), statusPill(g.status()), Fx.spacer(), studio), details, publishing, analytics, danger));
        loadVersions(g, versions);
    }

    private void loadVersions(Games.Game g, VBox into) {
        Fx.then(app.developer.versions(g.id()), list -> {
            into.getChildren().clear();
            if (list.isEmpty()) into.getChildren().add(Fx.label("No versions yet. Submit your first package above.", "muted"));
            for (Games.GameVersion v : list) {
                String cls = v.status() == Games.VersionStatus.APPROVED ? "status-published"
                        : v.status() == Games.VersionStatus.SUBMITTED ? "status-pending"
                        : v.status() == Games.VersionStatus.REJECTED ? "status-rejected" : "status-draft";
                VBox text = new VBox(2, Fx.label("v" + v.versionLabel(), "h3"), Fx.label(v.changelog() == null || v.changelog().isBlank() ? "No changelog" : v.changelog(), "small", "muted"));
                HBox.setHgrow(text, Priority.ALWAYS);
                into.getChildren().add(Fx.hbox(12, text,
                        Fx.label(v.createdAt() != null ? v.createdAt().format(DateTimeFormatter.ofPattern("d MMM yyyy")) : "", "small", "subtle"),
                        Fx.label(Fx.cap(v.status() == Games.VersionStatus.SUBMITTED ? "In review" : v.status().name()), "status-pill", cls)));
            }
        }, e -> into.getChildren().setAll(Fx.label(e.getMessage(), "error-text")));
    }

    private Optional<byte[]> choose(String desc, String pattern) {
        FileChooser fc = new FileChooser();
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter(desc, pattern));
        var f = fc.showOpenDialog(getScene().getWindow());
        if (f == null) return Optional.empty();
        try {
            return Optional.of(Files.readAllBytes(f.toPath()));
        } catch (IOException e) {
            Fx.toast("Could not read that file.", true);
            return Optional.empty();
        }
    }

}
