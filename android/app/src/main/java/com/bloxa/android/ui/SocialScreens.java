package com.bloxa.android.ui;

import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bloxa.android.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import static com.bloxa.android.NativeBridge.args;

/** Friends, Notifications and public profiles. No private chat by design; block/report everywhere. */
final class SocialScreens {
    private final MainActivity m;

    SocialScreens(MainActivity m) { this.m = m; }

    // ------------------------------------------------------------------ friends

    void friends() { friends("friends"); }

    private void friends(String tab) {
        m.setPage("Friends", m.scroll(Ui.loading(m)));
        m.call("friends.list", null, (JSONObject d) -> renderFriends(d.optJSONArray("value"), d.optBoolean("from_cache"), tab),
                e -> m.setPage("Friends", m.scroll(Ui.error(m, e, this::friends))));
    }

    private List<JSONObject> of(JSONArray all, String direction) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; all != null && i < all.length(); i++) if (direction.equals(all.optJSONObject(i).optString("direction"))) out.add(all.optJSONObject(i));
        return out;
    }

    private void renderFriends(JSONArray all, boolean offline, String tab) {
        EditText name = Ui.input(m, "Friend's exact username", false);
        TextView err = Ui.text(m, "", Ui.Type.SMALL, Ui.DANGER);
        err.setVisibility(View.GONE);
        Button send = Ui.button(m, "Send", Ui.Variant.PRIMARY, R.drawable.ic_bx_plus, null);
        send.setOnClickListener(v -> {
            String u = name.getText().toString().trim();
            if (!u.matches("^[A-Za-z0-9_]{3,20}$")) { err.setText("Usernames are 3–20 letters, numbers or underscores."); err.setVisibility(View.VISIBLE); return; }
            err.setVisibility(View.GONE);
            m.hideKeyboard();
            send.setEnabled(false);
            m.call("friends.request", args("username", u), (JSONObject r) -> {
                send.setEnabled(true);
                m.toast("accepted".equals(r.optString("status")) ? "You're now friends!" : "Request sent to @" + u, false);
                friends("sent");
            }, e -> { send.setEnabled(true); err.setText(e.getMessage()); err.setVisibility(View.VISIBLE); });
        });
        LinearLayout add = Ui.card(m);
        add.addView(Ui.h3(m, "Add a friend"));
        LinearLayout row = Ui.row(m, 8);
        row.addView(name, Ui.weight(1));
        row.addView(send);
        add.addView(row, Ui.matchWidth());
        add.addView(err);

        List<JSONObject> mutual = of(all, "mutual"), incoming = of(all, "incoming"), outgoing = of(all, "outgoing");
        List<View> tabs = new ArrayList<>();
        tabs.add(Ui.chip(m, "Friends " + mutual.size(), "friends".equals(tab), v -> renderFriends(all, offline, "friends")));
        tabs.add(Ui.chip(m, "Requests " + incoming.size(), "requests".equals(tab), v -> renderFriends(all, offline, "requests")));
        tabs.add(Ui.chip(m, "Sent " + outgoing.size(), "sent".equals(tab), v -> renderFriends(all, offline, "sent")));
        tabs.add(Ui.chip(m, "Blocked", "blocked".equals(tab), v -> renderFriends(all, offline, "blocked")));

        LinearLayout list = Ui.column(m, 10);
        switch (tab) {
            case "requests": fill(list, incoming, R.drawable.ic_bx_mail, "No pending requests", "Friend requests you receive appear here."); break;
            case "sent": fill(list, outgoing, R.drawable.ic_bx_clock, "No sent requests", "Requests wait here until accepted."); break;
            case "blocked": blocked(list); break;
            default: fill(list, mutual, R.drawable.ic_bx_friends, "No friends yet", "Send a request using a player's exact username.");
        }
        List<View> top = new ArrayList<>();
        if (offline) top.add(m.play.offlineBanner());
        top.add(add);
        top.add(Ui.chipRow(m, tabs));
        top.add(list);
        top.add(Ui.subtle(m, "BLOXA has no private chat. Block or report anyone who makes you uncomfortable."));
        m.setPage("Friends", m.scroll(top.toArray(new View[0])));
    }

    private void fill(LinearLayout list, List<JSONObject> entries, int icon, String title, String detail) {
        if (entries.isEmpty()) { list.addView(Ui.stateMessage(m, icon, title, detail, null)); return; }
        for (JSONObject f : entries) list.addView(friendRow(f), Ui.matchWidth());
    }

    private LinearLayout person(JSONObject u, String status, int statusColor) {
        LinearLayout r = Ui.listRow(m, v -> m.openProfile(u.optString("id")), "View " + u.optString("display_name") + "'s profile");
        r.addView(Ui.initials(m, u.optString("display_name"), 44));
        LinearLayout names = Ui.column(m, 2);
        names.addView(Ui.oneLine(Ui.h3(m, u.optString("display_name"))));
        LinearLayout sub = Ui.row(m, 6);
        sub.addView(Ui.oneLine(Ui.muted(m, "@" + u.optString("username"))));
        if (status != null) sub.addView(Ui.tag(m, status, statusColor));
        names.addView(sub);
        r.addView(names, Ui.weight(1));
        return r;
    }

    private View friendRow(JSONObject f) {
        JSONObject u = f.optJSONObject("user");
        String dir = f.optString("direction");
        LinearLayout box = Ui.column(m, 8);
        LinearLayout r = person(u, "incoming".equals(dir) ? "Wants to be friends" : "outgoing".equals(dir) ? "Pending" : "Friend",
                "incoming".equals(dir) ? Ui.ACCENT_HOVER : "outgoing".equals(dir) ? Ui.WARNING : Ui.SUCCESS);
        box.addView(r, Ui.matchWidth());
        LinearLayout actions = Ui.row(m, 8);
        switch (dir) {
            case "incoming":
                actions.addView(Ui.button(m, "Accept", Ui.Variant.PRIMARY, R.drawable.ic_bx_check, v -> m.act(v, "friends.respond",
                        args("id", f.optString("id"), "accept", true), "You're now friends with " + u.optString("display_name"), x -> { m.refreshBadge(); friends("friends"); })), Ui.weight(1));
                actions.addView(Ui.button(m, "Decline", Ui.Variant.NEUTRAL, 0, v -> m.act(v, "friends.respond",
                        args("id", f.optString("id"), "accept", false), null, x -> friends("requests"))), Ui.weight(1));
                break;
            case "outgoing":
                actions.addView(Ui.button(m, "Cancel request", Ui.Variant.NEUTRAL, 0, v -> m.act(v, "friends.remove",
                        args("user_id", u.optString("id")), null, x -> friends("sent"))), Ui.weight(1));
                break;
            default:
                actions.addView(Ui.button(m, "Remove", Ui.Variant.NEUTRAL, 0, v -> m.confirm("Remove friend?",
                        "Remove " + u.optString("display_name") + " from your friends? You can add them again later.", "Remove", true,
                        () -> m.act(null, "friends.remove", args("user_id", u.optString("id")), null, x -> friends("friends")))), Ui.weight(1));
        }
        if (!"outgoing".equals(dir)) {
            actions.addView(Ui.iconButton(m, R.drawable.ic_bx_block, "Block " + u.optString("display_name"), Ui.DANGER, v -> block(u)));
            actions.addView(Ui.iconButton(m, R.drawable.ic_bx_flag, "Report " + u.optString("display_name"), Ui.MUTED,
                    v -> m.report("Report @" + u.optString("username"), "report.user", "user_id", u.optString("id"))));
        }
        box.addView(actions, Ui.matchWidth());
        return box;
    }

    private void block(JSONObject u) {
        m.confirm("Block @" + u.optString("username") + "?",
                "They won't be able to send you friend requests. You can unblock them anytime in Friends → Blocked.", "Block", true,
                () -> m.act(null, "users.block", args("user_id", u.optString("id")), "Blocked @" + u.optString("username"), x -> friends("blocked")));
    }

    private void blocked(LinearLayout list) {
        list.addView(Ui.loading(m));
        m.call("users.blocked", null, (JSONArray rows) -> {
            list.removeAllViews();
            if (rows.length() == 0) { list.addView(Ui.stateMessage(m, R.drawable.ic_bx_shield, "No blocked players", "Players you block appear here.", null)); return; }
            for (int i = 0; i < rows.length(); i++) {
                JSONObject b = rows.optJSONObject(i);
                JSONObject p = b.optJSONObject("profile");
                LinearLayout r = Ui.listRow(m, null, null);
                r.addView(Ui.initials(m, p != null ? p.optString("display_name") : "?", 44));
                LinearLayout n = Ui.column(m, 2);
                n.addView(Ui.h3(m, p != null ? p.optString("display_name") : "Player unavailable"));
                if (p != null) n.addView(Ui.muted(m, "@" + p.optString("username")));
                r.addView(n, Ui.weight(1));
                r.addView(Ui.button(m, "Unblock", Ui.Variant.SECONDARY, 0, v -> m.act(v, "users.unblock", args("user_id", b.optString("blocked_id")),
                        "Unblocked", x -> friends("blocked"))));
                list.addView(r, Ui.matchWidth());
            }
        }, e -> { list.removeAllViews(); list.addView(Ui.error(m, e, () -> friends("blocked"))); });
    }

    // ------------------------------------------------------------------ notifications

    static String category(String kind) {
        switch (kind) {
            case "friend_request": case "friend_accepted": return "social";
            case "game_approved": case "game_rejected": case "developer_approved": case "developer_rejected": return "developer";
            case "reward_granted": return "rewards";
            case "moderation_notice": return "safety";
            default: return "system";
        }
    }

    static int icon(String kind) {
        switch (category(kind)) {
            case "social": return R.drawable.ic_bx_friends;
            case "developer": return R.drawable.ic_bx_code;
            case "rewards": return R.drawable.ic_bx_gift;
            case "safety": return R.drawable.ic_bx_shield;
            default: return R.drawable.ic_bx_bell;
        }
    }

    static int color(String kind) {
        switch (kind) {
            case "friend_request": case "friend_accepted": return Ui.ACCENT_HOVER;
            case "game_approved": case "developer_approved": case "reward_granted": return Ui.SUCCESS;
            case "game_rejected": case "developer_rejected": return Ui.WARNING;
            case "moderation_notice": return Ui.DANGER;
            default: return Ui.CYAN;
        }
    }

    static String describe(JSONObject n) {
        JSONObject p = n.optJSONObject("payload");
        String note = p != null && p.has("note") && !p.isNull("note") ? " — " + p.optString("note") : "";
        String title = p != null && p.has("title") ? "\"" + p.optString("title") + "\"" : "Your game";
        switch (n.optString("kind")) {
            case "friend_request": return "You have a new friend request";
            case "friend_accepted": return "Your friend request was accepted";
            case "game_approved": return title + " was approved and is now live" + note;
            case "game_rejected": return title + " needs changes before it can be published" + note;
            case "developer_approved": return "You're now a BLOXA developer!" + note;
            case "developer_rejected": return "Your developer application was not approved" + note;
            case "moderation_notice": return "A moderator took action" + (p != null && p.has("reason") ? ": " + p.optString("reason") : "");
            case "reward_granted": return "You earned " + (p != null ? p.optInt("amount") : 0) + " credits";
            default: return p != null ? p.optString("message", "Message from BLOXA") : "Message from BLOXA";
        }
    }

    void notifications() { notifications("all"); }

    private void notifications(String filter) {
        m.load("Notifications", "notifications.list", null, (JSONObject d) -> {
            JSONArray all = d.optJSONArray("value");
            int unread = 0;
            for (int i = 0; all != null && i < all.length(); i++) if (all.optJSONObject(i).isNull("read_at")) unread++;
            List<View> chips = new ArrayList<>();
            for (String c : new String[] {"all", "social", "developer", "rewards", "safety"}) {
                int n = 0;
                for (int i = 0; all != null && i < all.length(); i++) if ("all".equals(c) || c.equals(category(all.optJSONObject(i).optString("kind")))) n++;
                if (!"all".equals(c) && n == 0) continue;
                chips.add(Ui.chip(m, Ui.cap(c) + " " + n, c.equals(filter), v -> notifications(c)));
            }
            LinearLayout list = Ui.column(m, 8);
            for (int i = 0; all != null && i < all.length(); i++) {
                JSONObject n = all.optJSONObject(i);
                if (!"all".equals(filter) && !filter.equals(category(n.optString("kind")))) continue;
                list.addView(notificationRow(n), Ui.matchWidth());
            }
            if (list.getChildCount() == 0) list.addView(Ui.stateMessage(m, R.drawable.ic_bx_bell, "You're all caught up", "Friend requests, rewards and game reviews show up here.", null));
            Button markAll = Ui.button(m, "Mark all as read", Ui.Variant.GHOST, R.drawable.ic_bx_check, null);
            markAll.setEnabled(unread > 0);
            markAll.setOnClickListener(v -> m.act(markAll, "notifications.read_all", null, "You're all caught up", x -> { m.refreshBadge(); notifications(filter); }));
            List<View> top = new ArrayList<>();
            if (d.optBoolean("from_cache")) top.add(m.play.offlineBanner());
            LinearLayout head = Ui.row(m, 8);
            head.addView(Ui.muted(m, unread == 0 ? "No unread notifications" : unread + " unread"), Ui.weight(1));
            head.addView(markAll);
            top.add(head);
            top.add(Ui.chipRow(m, chips));
            top.add(list);
            return m.scroll(top.toArray(new View[0]));
        });
    }

    private View notificationRow(JSONObject n) {
        String kind = n.optString("kind");
        boolean isUnread = n.isNull("read_at");
        View.OnClickListener open = null;
        switch (category(kind)) {
            case "social": open = v -> m.push("friends", this::friends); break;
            case "developer": open = v -> m.push("developer", m.account::developer); break;
            case "rewards": open = v -> m.goTab(MainActivity.Tab.STORE); break;
            default: break;
        }
        LinearLayout r = Ui.listRow(m, open, (isUnread ? "Unread: " : "") + describe(n));
        if (isUnread) r.setBackground(Ui.pressable(m, Ui.soft(Ui.ACCENT, 0.08f), Ui.soft(Ui.ACCENT, 0.55f), 14));
        r.addView(Ui.iconCircle(m, icon(kind), 40, color(kind)));
        LinearLayout txt = Ui.column(m, 2);
        txt.addView(Ui.text(m, describe(n), isUnread ? Ui.Type.H3 : Ui.Type.BODY, Ui.TEXT));
        String when = n.optString("created_at");
        txt.addView(Ui.subtle(m, Ui.cap(category(kind)) + " · " + (when.length() >= 16 ? when.substring(0, 16).replace('T', ' ') : when)));
        r.addView(txt, Ui.weight(1));
        if (isUnread) {
            View dot = new View(m);
            dot.setBackground(Ui.rounded(m, Ui.ACCENT, 0, 4));
            r.addView(dot, new LinearLayout.LayoutParams(Ui.dp(m, 8), Ui.dp(m, 8)));
        }
        return r;
    }

    // ------------------------------------------------------------------ public profile

    void profile(String id) {
        m.call("auth.state", null, (JSONObject s) -> {
            if (id.equals(s.optString("user_id"))) { m.account.myProfile(); return; }
            m.load("Profile", "profile.get", args("id", id), (JSONObject p) -> {
                LinearLayout head = Ui.card(m);
                LinearLayout top = Ui.row(m, 14);
                top.addView(Ui.initials(m, p.optString("display_name"), 64));
                LinearLayout names = Ui.column(m, 2);
                names.addView(Ui.text(m, p.optString("display_name"), Ui.Type.H1, Ui.TEXT));
                names.addView(Ui.muted(m, "@" + p.optString("username")));
                top.addView(names, Ui.weight(1));
                head.addView(top, Ui.matchWidth());
                head.addView(Ui.body(m, p.isNull("bio") || p.optString("bio").isEmpty() ? "No bio yet." : p.optString("bio")));
                String joined = p.optString("created_at");
                if (joined.length() >= 7) head.addView(Ui.subtle(m, "Joined " + joined.substring(0, 7)));

                AvatarView avatar = new AvatarView(m);
                View stage = m.style.stage(avatar, 280);
                m.call("avatar.render_user", args("user_id", id), (JSONObject r) -> avatar.setRender(r), e -> { });

                LinearLayout actions = Ui.row(m, 8);
                Button add = Ui.button(m, "Add friend", Ui.Variant.PRIMARY, R.drawable.ic_bx_plus, null);
                add.setOnClickListener(v -> m.act(add, "friends.request", args("username", p.optString("username")), "Friend request sent", null));
                actions.addView(add, Ui.weight(1));
                actions.addView(Ui.iconButton(m, R.drawable.ic_bx_block, "Block @" + p.optString("username"), Ui.DANGER, v -> m.confirm("Block @" + p.optString("username") + "?",
                        "They won't be able to send you friend requests. You can unblock them in Friends → Blocked.", "Block", true,
                        () -> m.act(null, "users.block", args("user_id", id), "Blocked @" + p.optString("username"), null))));
                actions.addView(Ui.iconButton(m, R.drawable.ic_bx_flag, "Report @" + p.optString("username"), Ui.MUTED,
                        v -> m.report("Report @" + p.optString("username"), "report.user", "user_id", id)));
                return m.scroll(head, stage, actions, Ui.subtle(m, "BLOXA has no private chat. Block or report anyone who makes you uncomfortable."));
            });
        }, e -> m.setPage("Profile", m.scroll(Ui.error(m, e, () -> profile(id)))));
    }
}
