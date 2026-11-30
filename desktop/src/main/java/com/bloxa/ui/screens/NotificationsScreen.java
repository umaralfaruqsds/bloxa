package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Social;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.time.Duration;
import java.time.OffsetDateTime;

/** Notification center. Desktop polls every 30 s (Shell); Android subscribes via Realtime. */
public final class NotificationsScreen extends Screen {
    private final StatePane state = new StatePane();

    public NotificationsScreen(AppServices app, Navigator nav) {
        super(app, nav, "Notifications", markAllButton(app, nav));
        body.getChildren().add(state);
        state.setRetry(this::load);
        load();
    }

    private static Button markAllButton(AppServices app, Navigator nav) {
        Button b = Fx.button("Mark all read", Icons.CHECK, "ghost");
        b.setOnAction(e -> Fx.then(app.social.markAllRead(), n -> nav.refreshBadge()));
        return b;
    }

    private void load() {
        Fx.then(app.social.notifications(), loaded -> {
            if (loaded.value().isEmpty()) {
                state.showEmpty(Icons.BELL, "You're all caught up", "Friend requests, rewards and game reviews show up here.", null);
                return;
            }
            VBox list = new VBox(8);
            for (Social.Notification n : loaded.value()) {
                HBox row = Fx.hbox(12, Icons.icon(icon(n.kind()), 20), new VBox(2, Fx.label(text(n), n.isUnread() ? "h3" : "label"),
                        Fx.label(ago(n.createdAt()), "muted", "small")));
                row.getStyleClass().add("card");
                if (n.isUnread()) row.setStyle("-fx-border-color: -bx-accent;");
                list.getChildren().add(row);
            }
            state.showContent(list);
        }, state::showError);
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
        return d.toDays() + " d ago";
    }
}
