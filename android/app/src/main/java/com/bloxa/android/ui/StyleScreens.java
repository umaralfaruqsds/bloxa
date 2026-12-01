package com.bloxa.android.ui;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bloxa.android.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.bloxa.android.NativeBridge.args;

/** Avatar editor, Inventory and Marketplace. Avatar previews are rendered by the C++ core (shared render spec). */
final class StyleScreens {
    static final String[] SLOTS = {"hat", "hair", "face", "shirt", "pants", "shoes", "accessory", "back"};
    private final MainActivity m;
    private final Map<String, String> purchaseIntents = new HashMap<>(); // one idempotency key per purchase intent

    StyleScreens(MainActivity m) { this.m = m; }

    static int slotIcon(String slot) {
        switch (slot) {
            case "hat": return R.drawable.ic_bx_slot_hat;
            case "hair": return R.drawable.ic_bx_slot_hair;
            case "face": return R.drawable.ic_bx_slot_face;
            case "shirt": return R.drawable.ic_bx_slot_shirt;
            case "pants": return R.drawable.ic_bx_slot_pants;
            case "shoes": return R.drawable.ic_bx_slot_shoes;
            case "back": return R.drawable.ic_bx_slot_back;
            default: return R.drawable.ic_bx_sparkle;
        }
    }

    /** Lit stage (radial key light + pedestal) around an avatar preview — same presentation as Desktop. */
    FrameLayout stage(AvatarView view, int heightDp) {
        FrameLayout f = new FrameLayout(m);
        GradientDrawable bg = new GradientDrawable();
        bg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        bg.setColors(new int[] {0xFF2A2350, Ui.SURFACE});
        bg.setGradientRadius(Ui.dp(m, heightDp * 0.75f));
        bg.setGradientCenter(0.5f, 0.4f);
        bg.setCornerRadius(Ui.dp(m, 20));
        bg.setStroke(Ui.dp(m, 1), Ui.BORDER);
        f.setBackground(bg);
        View pedestal = new View(m);
        pedestal.setBackground(Ui.rounded(m, Ui.soft(Ui.ACCENT, 0.22f), 0, 40));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(Ui.dp(m, heightDp * 0.5f), Ui.dp(m, heightDp * 0.08f), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        pl.bottomMargin = Ui.dp(m, heightDp * 0.07f);
        f.addView(pedestal, pl);
        FrameLayout.LayoutParams al = new FrameLayout.LayoutParams(-2, Ui.dp(m, heightDp * 0.78f), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        al.bottomMargin = Ui.dp(m, heightDp * 0.1f);
        f.addView(view, al);
        f.setLayoutParams(new LinearLayout.LayoutParams(-1, Ui.dp(m, heightDp)));
        f.setContentDescription("Avatar preview");
        return f;
    }

    /** Asks the C++ renderer to draw {@code equipment} (or the player's saved avatar when null). */
    void render(AvatarView view, JSONArray equipment) {
        m.call("avatar.render", equipment == null ? null : args("equipment", equipment), (JSONObject r) -> {
            view.setRender(r);
            if (!Ui.reducedMotion(m)) { view.setAlpha(0f); view.animate().alpha(1f).setDuration(160).start(); }
        }, e -> { });
    }

    static JSONArray withItem(JSONArray equipment, JSONObject item) {
        JSONArray out = new JSONArray();
        String slot = item.optString("slot");
        for (int i = 0; equipment != null && i < equipment.length(); i++) {
            JSONObject e = equipment.optJSONObject(i);
            if (!slot.equals(e.optString("slot"))) out.put(e);
        }
        try {
            out.put(new JSONObject().put("slot", slot).put("item", item));
        } catch (JSONException ignored) { }
        return out;
    }

    static JSONObject worn(JSONArray equipment, String slot) {
        for (int i = 0; equipment != null && i < equipment.length(); i++) {
            if (slot.equals(equipment.optJSONObject(i).optString("slot"))) return equipment.optJSONObject(i).optJSONObject("item");
        }
        return null;
    }

    private View itemTile(JSONObject item, JSONArray baseEquipment, boolean selected, boolean wearing, View.OnClickListener l) {
        LinearLayout t = Ui.column(m, 6);
        t.setBackground(Ui.pressable(m, selected ? Ui.ACCENT_SOFT : Ui.SURFACE, selected ? Ui.ACCENT : wearing ? Ui.CYAN : Ui.BORDER, 14));
        int p = Ui.dp(m, 10);
        t.setPadding(p, p, p, p);
        FrameLayout art = new FrameLayout(m);
        art.setBackground(Ui.rounded(m, Ui.SURFACE_2, 0, 10));
        AvatarView mini = new AvatarView(m);
        art.addView(mini, new FrameLayout.LayoutParams(-2, Ui.dp(m, 96), Gravity.CENTER));
        t.addView(art, new LinearLayout.LayoutParams(-1, Ui.dp(m, 108)));
        render(mini, baseEquipment == null ? withItem(new JSONArray(), item) : withItem(baseEquipment, item));
        t.addView(Ui.oneLine(Ui.h3(m, item.optString("name"))));
        LinearLayout meta = Ui.row(m, 6);
        meta.addView(Ui.oneLine(Ui.text(m, Ui.cap(item.optString("rarity")), Ui.Type.SMALL, Ui.rarityColor(item.optString("rarity")))), Ui.weight(1));
        if (wearing) meta.addView(Ui.tag(m, "On", Ui.CYAN));
        t.addView(meta, Ui.matchWidth());
        t.setOnClickListener(l);
        t.setContentDescription(item.optString("name") + ", " + item.optString("rarity") + (wearing ? ", wearing" : ""));
        return t;
    }

    // ------------------------------------------------------------------ avatar editor

    void avatar() {
        m.setPage("Avatar", m.scroll(Ui.loading(m)));
        m.call("avatar.equipment", null, (JSONObject eq) -> m.call("avatar.inventory", null, (JSONObject inv) ->
                avatarEditor(eq.optJSONArray("value"), inv.optJSONArray("value"), "shirt", null),
                e -> m.setPage("Avatar", m.scroll(Ui.error(m, e, this::avatar)))),
                e -> m.setPage("Avatar", m.scroll(Ui.error(m, e, this::avatar))));
    }

    private void avatarEditor(JSONArray equipment, JSONArray inventory, String slot, JSONObject trying) {
        AvatarView preview = new AvatarView(m);
        FrameLayout st = stage(preview, 300);
        render(preview, trying == null ? equipment : withItem(equipment, trying));
        TextView caption = Ui.subtle(m, trying != null ? "Previewing " + trying.optString("name") + " — not saved yet" : "2D front view · looks identical on Desktop");

        List<View> slotChips = new ArrayList<>();
        for (String s : SLOTS) {
            TextView chip = Ui.chip(m, Ui.cap(s), s.equals(slot), v -> avatarEditor(equipment, inventory, s, null));
            android.graphics.drawable.Drawable d = m.getDrawable(slotIcon(s)).mutate();
            d.setTint(s.equals(slot) ? Ui.ON_ACCENT : Ui.MUTED);
            d.setBounds(0, 0, Ui.dp(m, 16), Ui.dp(m, 16));
            chip.setCompoundDrawables(d, null, null, null);
            chip.setCompoundDrawablePadding(Ui.dp(m, 6));
            slotChips.add(chip);
        }

        JSONObject current = worn(equipment, slot);
        List<View> tiles = new ArrayList<>();
        for (int i = 0; inventory != null && i < inventory.length(); i++) {
            JSONObject item = inventory.optJSONObject(i).optJSONObject("item");
            if (!slot.equals(item.optString("slot"))) continue;
            boolean wearing = current != null && current.optString("id").equals(item.optString("id"));
            boolean selected = trying != null && trying.optString("id").equals(item.optString("id"));
            tiles.add(itemTile(item, equipment, selected, wearing, v -> avatarEditor(equipment, inventory, slot, wearing ? null : item)));
        }

        Button wear = Ui.button(m, trying != null ? "Wear " + trying.optString("name") : "Wear", Ui.Variant.PRIMARY, R.drawable.ic_bx_check, null);
        wear.setEnabled(trying != null);
        wear.setOnClickListener(v -> m.act(wear, "avatar.equip", args("item_id", trying.optString("id")), "Saved — your avatar updates on Desktop too",
                x -> avatarEditor(withItem(equipment, trying), inventory, slot, null)));
        Button off = Ui.button(m, "Take off", Ui.Variant.NEUTRAL, R.drawable.ic_bx_close, null);
        off.setEnabled(current != null);
        off.setOnClickListener(v -> m.act(off, "avatar.unequip", args("slot", slot), null, x -> {
            JSONArray next = new JSONArray();
            for (int i = 0; i < equipment.length(); i++) if (!slot.equals(equipment.optJSONObject(i).optString("slot"))) next.put(equipment.optJSONObject(i));
            avatarEditor(next, inventory, slot, null);
        }));
        LinearLayout actions = Ui.row(m, 10);
        actions.addView(off, Ui.weight(1));
        actions.addView(wear, Ui.weight(1.4f));

        View items = tiles.isEmpty()
                ? Ui.stateMessage(m, slotIcon(slot), "No " + slot + " items yet", "Buy items with credits you earn — no real money, ever.",
                        Ui.button(m, "Open Marketplace", Ui.Variant.SECONDARY, R.drawable.ic_bx_store, v -> m.goTab(MainActivity.Tab.STORE)))
                : Ui.grid(m, tiles, Math.max(2, Ui.columns(m, 120)), 10);
        LinearLayout header = Ui.row(m, 8);
        header.addView(Ui.h2(m, Ui.cap(slot)), Ui.weight(1));
        header.addView(Ui.subtle(m, (current != null ? "Wearing " + current.optString("name") : "Nothing equipped")));
        m.setPage("Avatar", m.scroll(st, caption, Ui.chipRow(m, slotChips), header, actions, items,
                Ui.button(m, "Inventory", Ui.Variant.GHOST, R.drawable.ic_bx_inventory, v -> m.push("inventory", this::inventory))));
    }

    // ------------------------------------------------------------------ inventory

    void inventory() { inventory(null); }

    private void inventory(String filter) {
        m.setPage("Inventory", m.scroll(Ui.loading(m)));
        m.call("avatar.inventory", null, (JSONObject inv) -> m.call("avatar.equipment", null, (JSONObject eq) -> {
            JSONArray items = inv.optJSONArray("value");
            JSONArray equipment = eq.optJSONArray("value");
            if (items == null || items.length() == 0) {
                m.setPage("Inventory", m.scroll(Ui.stateMessage(m, R.drawable.ic_bx_inventory, "Your inventory is empty", "Items you buy or earn appear here.",
                        Ui.button(m, "Visit the Marketplace", Ui.Variant.PRIMARY, R.drawable.ic_bx_store, v -> m.goTab(MainActivity.Tab.STORE)))));
                return;
            }
            List<View> chips = new ArrayList<>();
            chips.add(Ui.chip(m, "All " + items.length(), filter == null, v -> inventory(null)));
            for (String s : SLOTS) {
                int n = 0;
                for (int i = 0; i < items.length(); i++) if (s.equals(items.optJSONObject(i).optJSONObject("item").optString("slot"))) n++;
                if (n > 0) chips.add(Ui.chip(m, Ui.cap(s) + " " + n, s.equals(filter), v -> inventory(s)));
            }
            List<View> tiles = new ArrayList<>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject entry = items.optJSONObject(i);
                JSONObject item = entry.optJSONObject("item");
                if (filter != null && !filter.equals(item.optString("slot"))) continue;
                JSONObject w = worn(equipment, item.optString("slot"));
                boolean wearing = w != null && w.optString("id").equals(item.optString("id"));
                tiles.add(itemTile(item, null, false, wearing, v -> inventoryDetail(entry, equipment, wearing, filter)));
            }
            m.setPage("Inventory", m.scroll(Ui.muted(m, "Items you own. Tap one to equip it."), Ui.chipRow(m, chips),
                    Ui.grid(m, tiles, Math.max(2, Ui.columns(m, 120)), 10)));
        }, e -> m.setPage("Inventory", m.scroll(Ui.error(m, e, this::inventory)))), e -> m.setPage("Inventory", m.scroll(Ui.error(m, e, this::inventory))));
    }

    private void inventoryDetail(JSONObject entry, JSONArray equipment, boolean wearing, String filter) {
        JSONObject item = entry.optJSONObject("item");
        AvatarView preview = new AvatarView(m);
        LinearLayout body = Ui.column(m, 12);
        body.addView(stage(preview, 240), Ui.matchWidth());
        render(preview, withItem(equipment, item));
        LinearLayout tags = Ui.row(m, 8);
        tags.addView(Ui.tag(m, Ui.cap(item.optString("rarity")), Ui.rarityColor(item.optString("rarity"))));
        tags.addView(Ui.tag(m, Ui.cap(item.optString("slot")), Ui.ACCENT_HOVER));
        if (wearing) tags.addView(Ui.tag(m, "Wearing", Ui.CYAN));
        body.addView(tags);
        String src;
        switch (entry.optString("source")) {
            case "default": src = "Starter item"; break;
            case "purchase": src = "Marketplace purchase"; break;
            case "reward": src = "Reward"; break;
            default: src = "Gift from BLOXA";
        }
        String acquired = entry.optString("acquired_at");
        body.addView(Ui.muted(m, src + (acquired.length() >= 10 ? " · " + acquired.substring(0, 10) : "")));
        Button action = Ui.button(m, wearing ? "Take off" : "Equip", wearing ? Ui.Variant.NEUTRAL : Ui.Variant.PRIMARY, wearing ? R.drawable.ic_bx_close : R.drawable.ic_bx_check, null);
        action.setOnClickListener(v -> m.act(action, wearing ? "avatar.unequip" : "avatar.equip",
                wearing ? args("slot", item.optString("slot")) : args("item_id", item.optString("id")),
                wearing ? "Taken off" : "Equipped " + item.optString("name"), x -> { m.dismissOverlay(); inventory(filter); }));
        body.addView(action, Ui.matchWidth());
        m.sheet(item.optString("name"), body);
    }

    // ------------------------------------------------------------------ marketplace

    void store() {
        m.setPage("Marketplace", m.scroll(Ui.loading(m)));
        m.call("store.items", null, (JSONObject store) -> m.call("avatar.inventory", null, (JSONObject inv) -> m.call("avatar.equipment", null, (JSONObject eq) -> {
            Set<String> owned = new HashSet<>();
            JSONArray invItems = inv.optJSONArray("value");
            for (int i = 0; invItems != null && i < invItems.length(); i++) owned.add(invItems.optJSONObject(i).optJSONObject("item").optString("id"));
            renderStore(store.optJSONArray("value"), owned, eq.optJSONArray("value"), store.optBoolean("from_cache"), null);
        }, e -> storeError(e)), e -> storeError(e)), e -> storeError(e));
    }

    private void storeError(com.bloxa.android.NativeBridge.BloxaError e) { m.setPage("Marketplace", m.scroll(Ui.error(m, e, this::store))); }

    private void renderStore(JSONArray items, Set<String> owned, JSONArray equipment, boolean offline, String filter) {
        LinearLayout wallet = Ui.card(m);
        wallet.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {Ui.soft(Ui.ACCENT, 0.25f), Ui.SURFACE}) {{
            setCornerRadius(Ui.dp(m, 18)); setStroke(Ui.dp(m, 1), Ui.BORDER); }});
        TextView balance = Ui.text(m, "—", Ui.Type.H1, Ui.CYAN);
        m.call("account.get", null, (JSONObject d) -> {
            JSONObject v = d.optJSONObject("value");
            if (v != null) balance.setText(String.format(Locale.getDefault(), "%,d", v.optJSONObject("wallet").optInt("balance")));
        }, e -> { });
        wallet.addView(Ui.text(m, "Your credits", Ui.Type.OVERLINE, Ui.SUBTLE));
        wallet.addView(balance);
        wallet.addView(Ui.muted(m, "Earned by playing. No real money, ever."));
        LinearLayout actions = Ui.row(m, 10);
        Button daily = Ui.button(m, "Daily reward", Ui.Variant.PRIMARY, R.drawable.ic_bx_gift, null);
        daily.setOnClickListener(v -> m.act(daily, "store.daily_reward", null, null, (JSONObject r) -> {
            balance.setText(String.format(Locale.getDefault(), "%,d", r.optInt("balance")));
            m.toast("+" + r.optJSONObject("transaction").optInt("amount") + " credits!", false);
            m.refreshCredits();
        }));
        actions.addView(daily, Ui.weight(1));
        actions.addView(Ui.button(m, "History", Ui.Variant.NEUTRAL, R.drawable.ic_bx_history, v -> m.push("transactions", this::transactions)), Ui.weight(1));
        wallet.addView(actions, Ui.matchWidth());

        if (items == null || items.length() == 0) {
            m.setPage("Marketplace", m.scroll(wallet, Ui.stateMessage(m, R.drawable.ic_bx_store, "The store is restocking", "New items arrive regularly.", null)));
            return;
        }
        List<View> chips = new ArrayList<>();
        chips.add(Ui.chip(m, "All", filter == null, v -> renderStore(items, owned, equipment, offline, null)));
        for (String s : SLOTS) {
            boolean any = false;
            for (int i = 0; i < items.length(); i++) any |= s.equals(items.optJSONObject(i).optJSONObject("item").optString("slot"));
            if (any) chips.add(Ui.chip(m, Ui.cap(s), s.equals(filter), v -> renderStore(items, owned, equipment, offline, s)));
        }
        List<View> tiles = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject mi = items.optJSONObject(i);
            JSONObject item = mi.optJSONObject("item");
            if (filter != null && !filter.equals(item.optString("slot"))) continue;
            boolean have = owned.contains(item.optString("id"));
            LinearLayout tile = (LinearLayout) itemTile(item, equipment, false, false, v -> storeDetail(mi, have, equipment));
            tile.addView(have ? Ui.tag(m, "Owned", Ui.SUCCESS) : Ui.text(m, String.format(Locale.getDefault(), "◆ %,d", mi.optInt("price_credits")), Ui.Type.H3, Ui.CYAN));
            tiles.add(tile);
        }
        List<View> top = new ArrayList<>();
        top.add(wallet);
        if (offline) top.add(m.play.offlineBanner());
        top.add(Ui.chipRow(m, chips));
        top.add(Ui.grid(m, tiles, Math.max(2, Ui.columns(m, 150)), 12));
        m.setPage("Marketplace", m.scroll(top.toArray(new View[0])));
    }

    private void storeDetail(JSONObject mi, boolean have, JSONArray equipment) {
        JSONObject item = mi.optJSONObject("item");
        AvatarView preview = new AvatarView(m);
        LinearLayout body = Ui.column(m, 12);
        body.addView(stage(preview, 260), Ui.matchWidth());
        render(preview, withItem(equipment, item));
        LinearLayout tags = Ui.row(m, 8);
        tags.addView(Ui.tag(m, Ui.cap(item.optString("rarity")), Ui.rarityColor(item.optString("rarity"))));
        tags.addView(Ui.tag(m, Ui.cap(item.optString("slot")), Ui.ACCENT_HOVER));
        body.addView(tags);
        body.addView(Ui.subtle(m, "Preview shows the item on your current avatar."));
        body.addView(Ui.text(m, String.format(Locale.getDefault(), "◆ %,d credits", mi.optInt("price_credits")), Ui.Type.H1, Ui.CYAN));
        if (!mi.isNull("available_until")) body.addView(Ui.text(m, "Available until " + mi.optString("available_until").substring(0, 10), Ui.Type.SMALL, Ui.WARNING));
        Button buy = Ui.button(m, have ? "Already owned" : String.format(Locale.getDefault(), "Buy for %,d", mi.optInt("price_credits")), Ui.Variant.PRIMARY,
                have ? R.drawable.ic_bx_check : R.drawable.ic_bx_coin, null);
        buy.setEnabled(!have);
        buy.setOnClickListener(v -> m.confirm("Confirm purchase", "Buy " + item.optString("name") + " for "
                + String.format(Locale.getDefault(), "%,d", mi.optInt("price_credits")) + " credits? Credits are virtual and purchases are final.", "Buy now", false, () -> {
            String id = mi.optString("id");
            String intent = purchaseIntents.computeIfAbsent(id, k -> UUID.randomUUID().toString()); // reused on retry
            m.act(null, "store.purchase", args("marketplace_item_id", id, "idempotency_key", intent), null, (JSONObject r) -> {
                purchaseIntents.remove(id);
                m.toast("Purchased " + item.optString("name") + "!", false);
                m.refreshCredits();
                store();
            });
        }));
        body.addView(buy, Ui.matchWidth());
        m.sheet(item.optString("name"), body);
    }

    void transactions() {
        m.load("Transactions", "store.transactions", null, (JSONArray list) -> {
            if (list.length() == 0) return m.scroll(Ui.stateMessage(m, R.drawable.ic_bx_history, "No transactions yet", "Rewards and purchases appear here.", null));
            LinearLayout col = Ui.column(m, 8);
            for (int i = 0; i < list.length(); i++) {
                JSONObject t = list.optJSONObject(i);
                boolean in = t.optInt("amount") > 0;
                LinearLayout r = Ui.listRow(m, null, null);
                r.addView(Ui.iconCircle(m, in ? R.drawable.ic_bx_gift : R.drawable.ic_bx_store, 36, in ? Ui.SUCCESS : Ui.CYAN));
                LinearLayout txt = Ui.column(m, 2);
                txt.addView(Ui.oneLine(Ui.body(m, t.optString("reason"))));
                String when = t.optString("created_at");
                txt.addView(Ui.subtle(m, (when.length() >= 16 ? when.substring(0, 16).replace('T', ' ') : when) + " · balance " + t.optInt("balance_after")));
                r.addView(txt, Ui.weight(1));
                r.addView(Ui.text(m, (in ? "+" : "") + t.optInt("amount"), Ui.Type.H3, in ? Ui.SUCCESS : Ui.TEXT));
                col.addView(r, Ui.matchWidth());
            }
            return m.scroll(col);
        });
    }
}
