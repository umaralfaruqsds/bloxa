package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Social;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;

/** Friends: add by exact username, incoming/outgoing requests, friend list. No private chat in V2. */
public final class FriendsScreen extends Screen {
    private final StatePane state = new StatePane();

    public FriendsScreen(AppServices app, Navigator nav) {
        super(app, nav, "Friends");
        TextField username = new TextField();
        username.setPromptText("Add a friend by username");
        username.setPrefWidth(280);
        Button add = Fx.button("Send request", Icons.PLUS, "primary");
        add.setDefaultButton(true);
        add.setOnAction(e -> {
            if (username.getText().isBlank()) return;
            Fx.then(Fx.busy(add, app.social.sendRequest(username.getText())), r -> {
                username.clear();
                Fx.toast(r.status() == Social.FriendStatus.ACCEPTED ? "You're now friends!" : "Request sent", false);
                load();
            });
        });
        body.getChildren().addAll(Fx.hbox(10, username, add), state);
        state.setRetry(this::load);
        load();
    }

    private void load() {
        Fx.then(app.social.friends(), loaded -> {
            nav.setOffline(loaded.fromCache());
            List<Social.FriendEntry> all = loaded.value();
            if (all.isEmpty()) {
                state.showEmpty(Icons.FRIENDS, "No friends yet", "Send a request using a player's exact username.", null);
                return;
            }
            VBox col = new VBox(18);
            List<Social.FriendEntry> incoming = all.stream().filter(f -> f.direction() == Social.Direction.INCOMING).toList();
            List<Social.FriendEntry> outgoing = all.stream().filter(f -> f.direction() == Social.Direction.OUTGOING).toList();
            List<Social.FriendEntry> friends = all.stream().filter(f -> f.direction() == Social.Direction.MUTUAL).toList();
            if (!incoming.isEmpty()) col.getChildren().add(section("Requests", list(incoming)));
            if (!friends.isEmpty()) col.getChildren().add(section("Friends (" + friends.size() + ")", list(friends)));
            if (!outgoing.isEmpty()) col.getChildren().add(section("Sent", list(outgoing)));
            state.showContent(col);
        }, state::showError);
    }

    private VBox list(List<Social.FriendEntry> entries) {
        VBox v = new VBox(8);
        for (Social.FriendEntry f : entries) {
            var name = Fx.label(f.user().displayName(), "h3");
            name.setStyle("-fx-cursor: hand;");
            name.setOnMouseClicked(e -> nav.openProfile(f.user().id()));
            HBox row = Fx.hbox(12, Icons.icon(Icons.PROFILE, 22), new VBox(2, name, Fx.label("@" + f.user().username(), "muted", "small")), Fx.spacer());
            switch (f.direction()) {
                case INCOMING -> {
                    Button accept = Fx.button("Accept", Icons.CHECK, "primary");
                    accept.setOnAction(e -> Fx.then(Fx.busy(accept, app.social.respond(f.id(), true)), x -> { nav.refreshBadge(); load(); }));
                    Button decline = Fx.button("Decline", null, "ghost");
                    decline.setOnAction(e -> Fx.then(app.social.respond(f.id(), false), x -> load()));
                    row.getChildren().addAll(accept, decline);
                }
                case OUTGOING -> {
                    Button cancel = Fx.button("Cancel", null, "ghost");
                    cancel.setOnAction(e -> Fx.then(app.social.removeFriend(f.user().id()), x -> load()));
                    row.getChildren().addAll(Fx.label("Pending", "muted"), cancel);
                }
                case MUTUAL -> {
                    Button remove = Fx.button("Remove", null, "ghost");
                    remove.setOnAction(e -> Fx.then(app.social.removeFriend(f.user().id()), x -> load()));
                    Button block = Fx.button("Block", Icons.SHIELD, "danger");
                    block.setOnAction(e -> Fx.then(app.social.block(f.user().id()), x -> { Fx.toast("Blocked", false); load(); }));
                    row.getChildren().addAll(remove, block);
                }
            }
            row.getStyleClass().add("card");
            v.getChildren().add(row);
        }
        return v;
    }
}
