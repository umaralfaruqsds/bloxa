package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Social;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

/** Notification center with categories and read/unread state. Desktop polls every 30 s (Shell). */
public final class NotificationsScreen extends Screen {
    /** UI grouping of notification kinds (same grouping on Android). */
    enum Category { ALL, SOCIAL, DEVELOPER, REWARDS, SAFETY }

    private final StatePane state = new StatePane();
    private final FlowPane chips = new FlowPane(8, 8);
    private List<Social.Notification> all = List.of();
    private Category filter = Category.ALL;

    public NotificationsScreen(AppServices app, Navigator nav) {
        super(app, nav, "Notifications");
        Button markAll = Fx.button("Mark all as read", Icons.CHECK, "ghost");
        markAll.setOnAction(e -> Fx.then(Fx.busy(markAll, app.social.markAllRead()), n -> {
            nav.refreshBadge();
            Fx.toast(n == 0 ? "You're all caught up" : "Marked " + n + " as read", false);
            load();
        }));
        header.getChildren().add(markAll);
        body.getChildren().addAll(chips, state);
        state.setRetry(this::load);
        load();
    }

    private void load() {
        Fx.then(app.social.notifications(), loaded -> {
            nav.setOffline(loaded.fromCache());
            all = loaded.value();
            long unread = all.stream().filter(Social.Notification::isUnread).count();
            setSubtitle(unread == 0 ? "You're all caught up." : unread + " unread");
            render();
        }, state::showError);
    }

    static Category category(Social.NotificationKind k) {
        return switch (k) {
            case FRIEND_REQUEST, FRIEND_ACCEPTED -> Category.SOCIAL;
            case GAME_APPROVED, GAME_REJECTED, DEVELOPER_APPROVED, DEVELOPER_REJECTED -> Category.DEVELOPER;
            case REWARD_GRANTED -> Category.REWARDS;
            case MODERATION_NOTICE -> Category.SAFETY;
            case SYSTEM -> Category.ALL;
        };
    }

    private void render() {
        chips.getChildren().clear();
        for (Category c : Category.values()) {
            long n = all.stream().filter(x -> c == Category.ALL || category(x.kind()) == c).count();
            if (c != Category.ALL && n == 0) continue;
            Label chip = Fx.label(Fx.cap(c.name()) + (n > 0 ? "  " + n : ""), "chip");
            if (c == filter) chip.getStyleClass().add("selected");
            activatable(chip, () -> { filter = c; render(); }, "Show " + c.name().toLowerCase());
            chips.getChildren().add(chip);
        }
        List<Social.Notification> shown = all.stream().filter(x -> filter == Category.ALL || category(x.kind()) == filter).toList();
        if (shown.isEmpty()) {
            state.showEmpty(Icons.BELL, "You're all caught up", "Friend requests, rewards and game reviews show up here.", null);
            return;
        }
        VBox list = new VBox(8);
        for (Social.Notification n : shown) list.getChildren().add(row(n));
        state.showContent(list);
    }

    private Node row(Social.Notification n) {
        Label text = Fx.wrap(text(n), n.isUnread() ? "h3" : "body");
        VBox body = new VBox(3, text, Fx.label(Fx.cap(category(n.kind()) == Category.ALL ? "System" : category(n.kind()).name()) + " · " + ago(n.createdAt()), "small", "subtle"));
        HBox.setHgrow(body, Priority.ALWAYS);
        HBox row = Fx.hbox(14, Fx.iconCircle(icon(n.kind()), 40, variant(n.kind())), body);
        if (n.isUnread()) {
            Circle dot = new Circle(4);
            dot.getStyleClass().add("unread-dot");
            row.getChildren().add(dot);
            row.setAccessibleText("Unread: " + text.getText());
        }
        Runnable open = switch (n.kind()) {
            case FRIEND_REQUEST, FRIEND_ACCEPTED -> () -> nav.go(Navigator.Route.FRIENDS);
            case GAME_APPROVED, GAME_REJECTED, DEVELOPER_APPROVED, DEVELOPER_REJECTED -> () -> nav.go(Navigator.Route.DEVELOPER);
            case REWARD_GRANTED -> () -> nav.go(Navigator.Route.MARKETPLACE);
            default -> null;
        };
        if (open != null) {
            row.getChildren().add(Icons.icon(Icons.CHEVRON_RIGHT, 16));
            activatable(row, open, text.getText());
            row.setStyle("-fx-cursor: hand;");
        }
        row.getStyleClass().add("list-row");
        if (n.isUnread()) row.getStyleClass().add("unread");
        return row;
    }

    static String icon(Social.NotificationKind k) {
        return switch (k) {
            case FRIEND_REQUEST, FRIEND_ACCEPTED -> Icons.FRIENDS;
            case GAME_APPROVED, GAME_REJECTED, DEVELOPER_APPROVED, DEVELOPER_REJECTED -> Icons.CODE;
            case MODERATION_NOTICE -> Icons.SHIELD;
            case REWARD_GRANTED -> Icons.GIFT;
            case SYSTEM -> Icons.BELL;
        };
    }

    static String variant(Social.NotificationKind k) {
        return switch (k) {
            case FRIEND_REQUEST, FRIEND_ACCEPTED -> "accent";
            case GAME_APPROVED, DEVELOPER_APPROVED, REWARD_GRANTED -> "success";
            case GAME_REJECTED, DEVELOPER_REJECTED -> "warning";
            case MODERATION_NOTICE -> "danger";
            case SYSTEM -> "cyan";
        };
    }

    static String text(Social.Notification n) {
        var p = n.payload();
        String note = p != null && p.hasNonNull("note") ? " — " + p.get("note").asText() : "";
        String title = p != null && p.hasNonNull("title") ? "\"" + p.get("title").asText() + "\"" : "Your game";
        return switch (n.kind()) {
            case FRIEND_REQUEST -> "You have a new friend request";
            case FRIEND_ACCEPTED -> "Your friend request was accepted";
            case GAME_APPROVED -> title + " was approved and is now live" + note;
            case GAME_REJECTED -> title + " needs changes before it can be published" + note;
            case DEVELOPER_APPROVED -> "You're now a BLOXA developer!" + note;
            case DEVELOPER_REJECTED -> "Your developer application was not approved" + note;
            case MODERATION_NOTICE -> "A moderator took action on your account or content"
                    + (p != null && p.hasNonNull("reason") ? ": " + p.get("reason").asText() : "");
            case REWARD_GRANTED -> "You earned " + (p != null && p.has("amount") ? p.get("amount").asInt() : 0) + " credits";
            case SYSTEM -> p != null && p.hasNonNull("message") ? p.get("message").asText() : "Message from BLOXA";
        };
    }

    static String ago(OffsetDateTime t) {
        Duration d = Duration.between(t, OffsetDateTime.now());
        if (d.toMinutes() < 1) return "just now";
        if (d.toHours() < 1) return d.toMinutes() + " min ago";
        if (d.toDays() < 1) return d.toHours() + " h ago";
        if (d.toDays() < 30) return d.toDays() + " d ago";
        return t.toLocalDate().toString();
    }
}
