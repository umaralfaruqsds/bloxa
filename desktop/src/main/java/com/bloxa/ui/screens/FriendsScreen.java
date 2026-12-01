package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Profiles;
import com.bloxa.models.Social;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Modal;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Friends: add by exact username, requests, sent, blocked. Social features are intentionally limited for safety —
 * there is no private chat in V2; every player can be blocked and reported.
 */
public final class FriendsScreen extends Screen {
    private enum Tab { FRIENDS, REQUESTS, SENT, BLOCKED }

    private final StatePane state = new StatePane();
    private final HBox tabs = new HBox(24);
    private List<Social.FriendEntry> all = List.of();
    private Tab tab = Tab.FRIENDS;

    public FriendsScreen(AppServices app, Navigator nav) {
        super(app, nav, "Friends");
        setSubtitle("Add players by their exact username. BLOXA has no private chat.");
        TextField username = new TextField();
        username.setPromptText("Username");
        username.setAccessibleText("Friend's username");
        username.setPrefWidth(260);
        Button add = Fx.button("Send request", Icons.PLUS, "primary");
        add.setDefaultButton(true);
        Label error = Fx.label("", "field-error");
        error.managedProperty().bind(error.textProperty().isNotEmpty());
        error.visibleProperty().bind(error.managedProperty());
        add.setOnAction(e -> {
            String name = username.getText().strip();
            if (!name.matches("^[A-Za-z0-9_]{3,20}$")) { error.setText("Usernames are 3–20 letters, numbers or underscores."); return; }
            error.setText("");
            Fx.then(Fx.busy(add, app.social.sendRequest(name)), r -> {
                username.clear();
                Fx.toast(r.status() == Social.FriendStatus.ACCEPTED ? "You're now friends!" : "Request sent to @" + name, false);
                load();
            }, err -> error.setText(err.getMessage()));
        });
        VBox addCard = Fx.card(8, Fx.label("Add a friend", "h3"), Fx.hbox(10, username, add), error);
        tabs.getStyleClass().add("tab-bar");
        body.getChildren().addAll(addCard, tabs, state);
        state.setRetry(this::load);
        load();
    }

    private void load() {
        Fx.then(app.social.friends(), loaded -> {
            nav.setOffline(loaded.fromCache());
            all = loaded.value();
            if (tab == Tab.FRIENDS && of(Social.Direction.MUTUAL).isEmpty() && !of(Social.Direction.INCOMING).isEmpty()) tab = Tab.REQUESTS;
            render();
        }, state::showError);
    }

    private List<Social.FriendEntry> of(Social.Direction d) { return all.stream().filter(f -> f.direction() == d).toList(); }

    private void render() {
        tabs.getChildren().setAll(tabLabel("Friends", Tab.FRIENDS, of(Social.Direction.MUTUAL).size()),
                tabLabel("Requests", Tab.REQUESTS, of(Social.Direction.INCOMING).size()),
                tabLabel("Sent", Tab.SENT, of(Social.Direction.OUTGOING).size()),
                tabLabel("Blocked", Tab.BLOCKED, -1));
        switch (tab) {
            case FRIENDS -> list(of(Social.Direction.MUTUAL), Icons.FRIENDS, "No friends yet", "Send a request using a player's exact username.");
            case REQUESTS -> list(of(Social.Direction.INCOMING), Icons.MAIL, "No pending requests", "Friend requests you receive appear here.");
            case SENT -> list(of(Social.Direction.OUTGOING), Icons.CLOCK, "No sent requests", "Requests you send wait here until accepted.");
            case BLOCKED -> blocked();
        }
    }

    private Node tabLabel(String text, Tab t, int count) {
        HBox h = Fx.hbox(6, Fx.label(text, "tab"));
        if (count > 0) h.getChildren().add(Fx.label(Integer.toString(count), "count-pill"));
        if (t == tab) h.getChildren().get(0).getStyleClass().add("selected");
        activatable(h, () -> { tab = t; render(); }, text);
        return h;
    }

    private void list(List<Social.FriendEntry> entries, String icon, String emptyTitle, String emptyText) {
        if (entries.isEmpty()) { state.showEmpty(icon, emptyTitle, emptyText, null); return; }
        VBox v = new VBox(10);
        for (Social.FriendEntry f : entries) v.getChildren().add(row(f));
        state.showContent(v);
    }

    private HBox person(Profiles.ProfileSummary u, Node status) {
        VBox names = new VBox(2, Fx.label(u.displayName(), "h3"), Fx.hbox(8, Fx.label("@" + u.username(), "small", "muted"), status));
        HBox h = Fx.hbox(12, Fx.profileBubble(u.avatarUrl(), u.displayName(), 42), names);
        activatable(h, () -> nav.openProfile(u.id()), "View " + u.displayName() + "'s profile");
        h.setStyle("-fx-cursor: hand;");
        HBox.setHgrow(h, Priority.ALWAYS);
        return h;
    }

    private Node row(Social.FriendEntry f) {
        Profiles.ProfileSummary u = f.user();
        HBox row;
        switch (f.direction()) {
            case INCOMING -> {
                Button accept = Fx.button("Accept", Icons.CHECK, "primary");
                accept.setOnAction(e -> Fx.then(Fx.busy(accept, app.social.respond(f.id(), true)), x -> {
                    Fx.toast("You're now friends with " + u.displayName(), false);
                    nav.refreshBadge();
                    load();
                }));
                Button decline = Fx.button("Decline", null, "ghost");
                decline.setOnAction(e -> Fx.then(app.social.respond(f.id(), false), x -> load()));
                row = Fx.hbox(10, person(u, Fx.tag("Wants to be friends", "accent")), accept, decline, moreActions(u));
            }
            case OUTGOING -> {
                Button cancel = Fx.button("Cancel request", null, "ghost");
                cancel.setOnAction(e -> Fx.then(app.social.removeFriend(u.id()), x -> load()));
                row = Fx.hbox(10, person(u, Fx.tag("Pending", "warning")), cancel);
            }
            default -> {
                Button remove = Fx.button("Remove", null, "ghost");
                remove.setOnAction(e -> Modal.confirm("Remove friend?", "Remove " + u.displayName() + " from your friends? You can add them again later.",
                        "Remove", true, () -> Fx.then(app.social.removeFriend(u.id()), x -> load())));
                row = Fx.hbox(10, person(u, Fx.tag("Friend", "success")), remove, moreActions(u));
            }
        }
        row.getStyleClass().add("list-row");
        return row;
    }

    private Node moreActions(Profiles.ProfileSummary u) {
        Button block = Fx.iconButton(Icons.BLOCK, "Block " + u.displayName());
        block.setOnAction(e -> Modal.confirm("Block @" + u.username() + "?",
                "They won't be able to send you friend requests or see you in their friends list. You can unblock them anytime in the Blocked tab.",
                "Block", true, () -> Fx.then(app.social.block(u.id()), x -> { Fx.toast("Blocked @" + u.username(), false); load(); })));
        Button report = Fx.iconButton(Icons.FLAG, "Report " + u.displayName());
        report.setOnAction(e -> Modal.report("Report @" + u.username(), Social.ReportReason.HARASSMENT,
                (reason, details) -> Fx.then(app.social.reportUser(u.id(), reason, details), id -> Fx.toast("Report sent. Thank you.", false))));
        return Fx.hbox(2, block, report);
    }

    private void blocked() {
        state.showLoading();
        Fx.then(app.social.blocked(), list -> {
            if (list.isEmpty()) { state.showEmpty(Icons.SHIELD, "No blocked players", "Players you block appear here.", null); return; }
            VBox v = new VBox(10);
            state.showContent(v);
            for (Social.BlockedUser b : list) {
                HBox row = Fx.hbox(12, Fx.profileBubble(null, "?", 42), Fx.label("Loading…", "muted"), Fx.spacer());
                row.getStyleClass().add("list-row");
                v.getChildren().add(row);
                CompletableFuture<Profiles.Profile> p = app.profiles.profile(b.blockedId());
                Fx.then(p, prof -> {
                    Button unblock = Fx.button("Unblock", null, "secondary");
                    unblock.setOnAction(e -> Fx.then(Fx.busy(unblock, app.social.unblock(b.blockedId())), x -> {
                        Fx.toast("Unblocked @" + prof.username(), false);
                        blocked();
                    }));
                    row.getChildren().setAll(person(prof.summary(), Fx.tag("Blocked", "danger")), unblock);
                }, e -> {
                    // Profile hidden or removed: still allow unblocking.
                    Button unblock = Fx.button("Unblock", null, "secondary");
                    unblock.setOnAction(x -> Fx.then(Fx.busy(unblock, app.social.unblock(b.blockedId())), y -> blocked()));
                    row.getChildren().setAll(Fx.profileBubble(null, "?", 42), Fx.label("Player unavailable", "muted"), Fx.spacer(), unblock);
                });
            }
        }, state::showError);
    }
}
