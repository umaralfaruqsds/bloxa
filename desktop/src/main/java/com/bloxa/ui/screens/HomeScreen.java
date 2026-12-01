package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Games;
import com.bloxa.models.Market;
import com.bloxa.models.Profiles;
import com.bloxa.models.Social;
import com.bloxa.services.GameService;
import com.bloxa.ui.AvatarStage;
import com.bloxa.ui.Covers;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Motion;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Home dashboard: welcome + avatar, featured games, recently viewed, recommendations (top rated), new releases,
 * categories and the player's recent activity. Every section is backed by real data and hides itself when empty.
 */
public final class HomeScreen extends Screen {
    private final VBox welcome = new VBox();
    private final StatePane featured = new StatePane();
    private final VBox recent = new VBox();
    private final VBox recommended = new VBox();
    private final VBox newest = new VBox();
    private final VBox categories = new VBox();
    private final HBox activity = new HBox(18);
    private final Set<UUID> shown = new HashSet<>();

    public HomeScreen(AppServices app, Navigator nav) {
        super(app, nav, "Home");
        header.setVisible(false);
        header.setManaged(false);
        body.getChildren().addAll(welcome, featured, recent, recommended, newest, categories, activity);
        featured.setRetry(this::loadFeatured);
        loadWelcome();
        loadFeatured();
        loadRecent();
        loadCategories();
        loadActivity();
    }

    // ------------------------------------------------------------------ welcome

    private void loadWelcome() {
        Fx.then(app.profiles.myAccount().thenCombine(app.avatars.myEquipment(), (acc, eq) -> new Object[] {acc.value(), eq.value()}),
                pair -> renderWelcome((Profiles.MyAccount) pair[0], castEq(pair[1])), e -> { });
    }

    @SuppressWarnings("unchecked")
    private static List<com.bloxa.models.Avatars.EquipmentEntry> castEq(Object o) { return (List<com.bloxa.models.Avatars.EquipmentEntry>) o; }

    private void renderWelcome(Profiles.MyAccount acc, List<com.bloxa.models.Avatars.EquipmentEntry> eq) {
        int h = LocalTime.now().getHour();
        String greeting = h < 5 ? "Up late" : h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening";
        Label over = Fx.label(greeting.toUpperCase(), "overline");
        Label name = Fx.label(acc.profile().displayName(), "display");
        Label sub = Fx.wrap("You have " + String.format("%,d", acc.wallet().balance()) + " credits. Discover something new, "
                + "dress up your avatar, or see what your friends are into.", "muted");
        sub.setMaxWidth(520);
        Button discover = Fx.button("Discover games", Icons.DISCOVER, "primary", "large");
        discover.setOnAction(e -> nav.go(Navigator.Route.DISCOVER));
        Button daily = Fx.button("Claim daily reward", Icons.GIFT, "secondary", "large");
        daily.setOnAction(e -> Fx.then(Fx.busy(daily, app.avatars.claimDailyReward()), r -> {
            Fx.toast("+" + r.transaction().amount() + " credits! Balance: " + String.format("%,d", r.balance()), false);
            nav.refreshAccount();
            loadWelcome();
            loadActivity();
        }));
        VBox text = new VBox(10, over, name, sub, Fx.hbox(12, discover, daily));
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        AvatarStage stage = new AvatarStage(190, 220);
        stage.render(eq);
        Button edit = Fx.button("Edit avatar", Icons.EDIT, "ghost", "small");
        edit.setOnAction(e -> nav.go(Navigator.Route.AVATAR));
        VBox right = new VBox(6, stage, edit);
        right.setAlignment(Pos.CENTER);

        HBox hero = new HBox(28, text, right);
        hero.getStyleClass().add("hero-dark");
        hero.setAlignment(Pos.CENTER_LEFT);
        welcome.getChildren().setAll(hero);
        Motion.pageIn(hero);
    }

    // ------------------------------------------------------------------ games

    private void loadFeatured() {
        Fx.then(app.games.homeFeed(), loaded -> {
            nav.setOffline(loaded.fromCache());
            List<Games.Game> games = loaded.value();
            if (games.isEmpty()) {
                Button dev = Fx.button("Become a developer", Icons.CODE, "primary");
                dev.setOnAction(e -> nav.go(Navigator.Route.DEVELOPER));
                featured.showEmpty(Icons.SPARKLE, "No games published yet", "Approved games appear here. Want to build the first one?", dev);
                return;
            }
            games.stream().limit(3).forEach(g -> shown.add(g.id()));
            featured.showContent(new VBox(14, Fx.sectionHeader("Featured", "Browse all", () -> nav.go(Navigator.Route.DISCOVER)),
                    featuredLayout(games)));
            loadRail(recommended, "Recommended for you", GameService.Sort.TOP_RATED);
            loadRail(newest, "New releases", GameService.Sort.NEWEST);
        }, featured::showError);
    }

    private Node featuredLayout(List<Games.Game> games) {
        Node big = featureCard(games.get(0), 640, 300, true);
        FlowPane row = new FlowPane(18, 18, big); // wraps the side cards under the hero on narrow windows
        if (games.size() > 1) {
            VBox side = new VBox(18);
            games.stream().skip(1).limit(2).forEach(g -> side.getChildren().add(featureCard(g, 300, 141, false)));
            row.getChildren().add(side);
        }
        return row;
    }

    private Node featureCard(Games.Game g, double w, double h, boolean large) {
        Region shade = new Region();
        shade.setStyle("-fx-background-color: linear-gradient(to top, rgba(5,6,9,0.88) 0%, rgba(5,6,9,0.0) 65%); -fx-background-radius: 20;");
        Label title = Fx.label(g.title(), large ? "h1" : "h3");
        title.setMaxWidth(w - 40);
        VBox text = new VBox(6);
        if (large) text.getChildren().add(Fx.tag("Featured", "accent"));
        text.getChildren().addAll(title, Fx.label((g.developer() != null ? g.developer().displayName() + " · " : "")
                + Fx.compact(g.playCount()) + " plays", "small", "muted"));
        text.setAlignment(Pos.BOTTOM_LEFT);
        text.setMaxWidth(w);
        text.setStyle("-fx-padding: " + (large ? 24 : 14) + ";");
        StackPane card = new StackPane(Covers.of(g, w, h, 20, false, false), shade, text);
        card.getStyleClass().add("feature-card");
        card.setMaxSize(w, h);
        StackPane.setAlignment(text, Pos.BOTTOM_LEFT);
        activatable(card, () -> nav.openGame(g.id()), "Open " + g.title());
        Motion.hoverLift(card);
        return card;
    }

    private void loadRail(VBox into, String title, GameService.Sort sort) {
        Fx.then(app.games.discover(new GameService.Query(null, null, sort, 0)), page -> {
            List<Node> cards = page.items().stream().filter(g -> !shown.contains(g.id())).limit(12).map(g -> gameCard(g, nav)).toList();
            if (cards.isEmpty()) { into.getChildren().clear(); return; }
            into.getChildren().setAll(new VBox(14, Fx.sectionHeader(title, "See all", () -> nav.go(Navigator.Route.DISCOVER)), rail(cards)));
        }, e -> into.getChildren().clear());
    }

    private void loadRecent() {
        Fx.then(app.ctx.async(app.games::recentlyViewed), list -> {
            if (list.isEmpty()) return;
            List<Node> cards = list.stream().map(g -> gameCard(g, nav)).toList();
            recent.getChildren().setAll(new VBox(14, Fx.sectionHeader("Jump back in", "Library", () -> nav.go(Navigator.Route.LIBRARY)), rail(cards)));
        }, e -> { });
    }

    private void loadCategories() {
        Fx.then(app.games.categories(), loaded -> {
            if (loaded.value().isEmpty()) return;
            FlowPane tiles = new FlowPane(12, 12);
            for (Games.Category c : loaded.value()) {
                HBox tile = Fx.hbox(10, Icons.icon(categoryIcon(c.slug()), 20), Fx.label(c.name(), "h3"));
                tile.getStyleClass().add("category-tile");
                tile.setPrefWidth(200);
                activatable(tile, () -> nav.openDiscover(null, c.id()), "Browse " + c.name());
                Motion.pressable(tile);
                tiles.getChildren().add(tile);
            }
            categories.getChildren().setAll(new VBox(14, Fx.sectionHeader("Popular categories", null, null), tiles));
        }, e -> { });
    }

    static String categoryIcon(String slug) {
        return switch (slug == null ? "" : slug) {
            case "adventure" -> Icons.MOUNTAIN;
            case "obby" -> Icons.FIRE;
            case "puzzle" -> Icons.PUZZLE;
            case "racing" -> Icons.FLAG;
            case "simulation" -> Icons.MONITOR;
            case "sports" -> Icons.TROPHY;
            case "building" -> Icons.GRID;
            case "arcade" -> Icons.SPARKLE;
            default -> Icons.DISCOVER;
        };
    }

    // ------------------------------------------------------------------ activity

    private void loadActivity() {
        VBox notes = Fx.card(10, Fx.sectionHeader("Recent activity", "All", () -> nav.go(Navigator.Route.NOTIFICATIONS)));
        VBox credits = Fx.card(10, Fx.sectionHeader("Credits", "Marketplace", () -> nav.go(Navigator.Route.MARKETPLACE)));
        HBox.setHgrow(notes, Priority.ALWAYS);
        HBox.setHgrow(credits, Priority.ALWAYS);
        notes.setPrefWidth(400);
        credits.setPrefWidth(400);
        activity.getChildren().setAll(notes, credits);

        Fx.then(app.social.notifications(), loaded -> {
            List<Social.Notification> list = loaded.value().stream().limit(4).toList();
            if (list.isEmpty()) notes.getChildren().add(Fx.label("Nothing new. Friend requests, rewards and reviews show up here.", "muted"));
            for (Social.Notification n : list) {
                notes.getChildren().add(Fx.hbox(12, Fx.iconCircle(NotificationsScreen.icon(n.kind()), 32, NotificationsScreen.variant(n.kind())),
                        new VBox(2, Fx.wrap(NotificationsScreen.text(n), n.isUnread() ? "h3" : "body"),
                                Fx.label(NotificationsScreen.ago(n.createdAt()), "small", "subtle"))));
            }
        }, e -> notes.getChildren().add(Fx.label(e.getMessage(), "muted")));

        Fx.then(app.avatars.transactions(), list -> {
            if (list.isEmpty()) credits.getChildren().add(Fx.label("No transactions yet. Claim your daily reward to get started.", "muted"));
            for (Market.Transaction t : list.stream().limit(4).toList()) {
                boolean in = t.amount() > 0;
                credits.getChildren().add(Fx.hbox(12, Fx.iconCircle(in ? Icons.GIFT : Icons.STORE, 32, in ? "success" : "cyan"),
                        new VBox(2, Fx.label(t.reason(), "body"), Fx.label(t.createdAt().format(DateTimeFormatter.ofPattern("d MMM, HH:mm")), "small", "subtle")),
                        Fx.spacer(), Fx.label((in ? "+" : "") + String.format("%,d", t.amount()), in ? "success-text" : "muted")));
            }
        }, e -> credits.getChildren().add(Fx.label(e.getMessage(), "muted")));
    }
}
