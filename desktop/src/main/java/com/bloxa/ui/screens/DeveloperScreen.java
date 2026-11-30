package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Games;
import com.bloxa.services.DeveloperService;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.List;

/**
 * Developer program: apply, then manage games — metadata, thumbnail, versions, package submission for
 * moderation, and analytics. Packages are validated locally AND on the server; nothing in them is executed.
 */
public final class DeveloperScreen extends Screen {
    private final StatePane state = new StatePane();
    private List<Games.Category> categories = List.of();

    public DeveloperScreen(AppServices app, Navigator nav) {
        super(app, nav, "Developer");
        body.getChildren().add(state);
        state.setRetry(this::load);
        Fx.then(app.games.categories(), c -> categories = c.value(), e -> { });
        load();
    }

    private void load() {
        Fx.then(app.developer.state(), s -> {
            if (s.canPublish()) dashboard();
            else if (s.profile().isPresent()) applicationStatus(s.profile().get());
            else applyForm();
        }, state::showError);
    }

    private void applyForm() {
        TextField studio = new TextField();
        studio.setPromptText("Studio name");
        TextArea about = new TextArea();
        about.setPromptText("What kind of games do you want to make?");
        about.setPrefRowCount(4);
        about.setWrapText(true);
        TextField site = new TextField();
        site.setPromptText("Website (optional, https://)");
        Button submit = Fx.button("Apply", null, "primary");
        submit.setOnAction(e -> Fx.then(Fx.busy(submit, app.developer.apply(studio.getText(), about.getText(), site.getText())),
                v -> { Fx.toast("Application sent! A moderator will review it.", false); load(); }));
        VBox card = new VBox(12, Fx.label("Become a BLOXA developer", "h2"),
                Fx.label("Developers can publish games after a moderator approves their application. "
                        + "Every game version is reviewed before players can see it.", "muted"),
                studio, about, site, submit);
        card.getStyleClass().add("card");
        card.setMaxWidth(560);
        state.showContent(card);
    }

    private void applicationStatus(Games.DeveloperProfile p) {
        VBox card = new VBox(10, Fx.label(p.studioName(), "h2"),
                Fx.label("Application status: " + p.applicationStatus().name().toLowerCase(), "h3"),
                Fx.label(p.reviewNote() == null ? "We'll notify you when a moderator has reviewed it." : "Moderator note: " + p.reviewNote(), "muted"));
        if (p.applicationStatus() == Games.ApplicationStatus.REJECTED) {
            Button again = Fx.button("Apply again", null, "primary");
            again.setOnAction(e -> applyForm());
            card.getChildren().add(again);
        }
        card.getStyleClass().add("card");
        card.setMaxWidth(560);
        state.showContent(card);
    }

    private void dashboard() {
        Fx.then(app.developer.myGames(), games -> {
            VBox list = new VBox(10);
            Button create = Fx.button("New game", Icons.PLUS, "primary");
            create.setOnAction(e -> {
                TextInputDialog d = new TextInputDialog();
                d.setHeaderText("Name your new game");
                d.showAndWait().ifPresent(title -> Fx.then(app.developer.createGame(new Games.GameCreate(title, "", null)), g -> editor(g)));
            });
            for (Games.Game g : games) {
                Button open = Fx.button("Manage", null);
                open.setOnAction(e -> editor(g));
                HBox row = Fx.hbox(14, thumbnail(g, 96, 54), new VBox(4, Fx.label(g.title(), "h3"),
                        Fx.label(g.playCount() + " plays · " + g.favoriteCount() + " favorites", "muted", "small")), Fx.spacer(), statusPill(g.status()), open);
                row.getStyleClass().add("card");
                list.getChildren().add(row);
            }
            if (games.isEmpty()) list.getChildren().add(Fx.label("No games yet. Create your first one!", "muted"));
            state.showContent(new VBox(16, Fx.hbox(10, Fx.label("Your games", "h2"), Fx.spacer(), create), list));
        }, state::showError);
    }

    private void editor(Games.Game g) {
        TextField title = new TextField(g.title());
        TextArea desc = new TextArea(g.description());
        desc.setPrefRowCount(5);
        desc.setWrapText(true);
        ComboBox<Games.Category> cat = new ComboBox<>();
        cat.getItems().setAll(categories);
        cat.setConverter(new javafx.util.StringConverter<>() {
            public String toString(Games.Category c) { return c == null ? "No category" : c.name(); }
            public Games.Category fromString(String s) { return null; }
        });
        categories.stream().filter(c -> g.categoryId() != null && c.id() == g.categoryId()).findFirst().ifPresent(cat::setValue);
        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(10);
        form.addRow(0, Fx.label("Title", "muted"), title);
        form.addRow(1, Fx.label("Category", "muted"), cat);
        form.addRow(2, Fx.label("Description", "muted"), desc);

        Button save = Fx.button("Save details", Icons.CHECK, "primary");
        save.setOnAction(e -> Fx.then(Fx.busy(save, app.developer.updateGame(g.id(), new Games.GameUpdate(title.getText(), desc.getText(),
                cat.getValue() == null ? null : cat.getValue().id(), null))), x -> Fx.toast("Saved", false)));
        Button thumb = Fx.button("Upload thumbnail", Icons.UPLOAD);
        thumb.setOnAction(e -> choose("PNG image", "*.png").ifPresent(bytes ->
                Fx.then(Fx.busy(thumb, app.developer.uploadThumbnail(g.id(), bytes)), x -> Fx.toast("Thumbnail updated", false))));

        VBox versions = new VBox(8);
        TextField label = new TextField();
        label.setPromptText("Version (e.g. 1.0.0)");
        TextField changelog = new TextField();
        changelog.setPromptText("What changed?");
        Button publish = Fx.button("Choose .bloxa package & submit", Icons.UPLOAD, "primary");
        publish.setOnAction(e -> choose("BLOXA package", "*.bloxa").ifPresent(bytes -> {
            try {
                DeveloperService.readAndValidateManifest(bytes); // instant local feedback before upload
            } catch (com.bloxa.core.BloxaException ex) {
                Fx.toast(ex.getMessage(), true);
                return;
            }
            Fx.then(Fx.busy(publish, app.developer.publishVersion(g.id(), label.getText().strip(), changelog.getText(), bytes)), x -> {
                Fx.toast("Submitted for review. You'll be notified when a moderator decides.", false);
                loadVersions(g, versions);
            });
        }));
        Button withdraw = Fx.button("Withdraw pending submission", null, "ghost");
        withdraw.setOnAction(e -> Fx.then(app.developer.withdraw(g.id()), x -> { Fx.toast("Submission withdrawn", false); loadVersions(g, versions); }));

        BarChart<String, Number> chart = new BarChart<>(new CategoryAxis(), new NumberAxis());
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(220);
        Fx.then(app.developer.stats(g.id()), stats -> {
            XYChart.Series<String, Number> s = new XYChart.Series<>();
            stats.stream().sorted(Comparator.comparing(Games.DailyStat::day))
                    .forEach(d -> s.getData().add(new XYChart.Data<>(d.day().toString().substring(5), d.plays())));
            chart.getData().setAll(List.of(s));
        }, err -> { });

        Button back = Fx.button("Back to games", null, "ghost");
        back.setOnAction(e -> dashboard());
        VBox details = new VBox(12, Fx.label("Details", "h2"), form, Fx.hbox(10, save, thumb));
        details.getStyleClass().add("card");
        VBox publishing = new VBox(12, Fx.label("Versions & publishing", "h2"),
                Fx.label("Packages are .bloxa ZIP files with a manifest.json and declarative scenes. Scripts and executables are rejected.", "muted", "small"),
                Fx.hbox(10, label, changelog, publish), withdraw, versions);
        publishing.getStyleClass().add("card");
        VBox analytics = new VBox(8, Fx.label("Plays (last 30 days)", "h2"), chart);
        analytics.getStyleClass().add("card");
        state.showContent(new VBox(16, Fx.hbox(10, back, Fx.label(g.title(), "h2"), statusPill(g.status())), details, publishing, analytics));
        loadVersions(g, versions);
    }

    private void loadVersions(Games.Game g, VBox into) {
        Fx.then(app.developer.versions(g.id()), list -> {
            into.getChildren().clear();
            if (list.isEmpty()) into.getChildren().add(Fx.label("No versions yet.", "muted"));
            for (Games.GameVersion v : list) {
                into.getChildren().add(Fx.hbox(12, Fx.label("v" + v.versionLabel(), "h3"), Fx.label(v.changelog(), "muted"), Fx.spacer(),
                        Fx.label(v.status().name().toLowerCase(), "status-pill",
                                v.status() == Games.VersionStatus.APPROVED ? "status-published"
                                        : v.status() == Games.VersionStatus.SUBMITTED ? "status-pending"
                                        : v.status() == Games.VersionStatus.REJECTED ? "status-rejected" : "status-draft")));
            }
        }, e -> into.getChildren().setAll(Fx.label(e.getMessage(), "error-text")));
    }

    private java.util.Optional<byte[]> choose(String desc, String pattern) {
        FileChooser fc = new FileChooser();
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter(desc, pattern));
        var f = fc.showOpenDialog(getScene().getWindow());
        if (f == null) return java.util.Optional.empty();
        try {
            return java.util.Optional.of(Files.readAllBytes(f.toPath()));
        } catch (IOException e) {
            Fx.toast("Could not read that file.", true);
            return java.util.Optional.empty();
        }
    }
}
