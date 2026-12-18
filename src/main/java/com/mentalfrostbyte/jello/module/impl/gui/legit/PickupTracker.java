package com.mentalfrostbyte.jello.module.impl.gui.legit;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * A short line for every item you pick up ("+12 Cobblestone"). Pickups come from the server's own "take item" packet
 * for you; "Also show losses" compares your inventory between ticks while no container is open.
 */
public class PickupTracker extends Module {
    static final String STAYS = "Stays for";
    static final String MAX_LINES = "Max lines";
    static final String MERGE = "Merge same item";
    static final String TOTAL = "Show total held";
    static final String ICONS = "Item icons";
    static final String LOSSES = "Also show losses";
    static final String ORDER = "New lines";
    static final String BACKGROUND = "Background";

    private static final int HEIGHT = 30;
    private static final int PITCH = 34;
    private static final int GAP = 6;
    private static final int PAD_X = 10;
    private static final float FADE_MS = 1000.0F;
    private static final int GAIN = 0xFFA6F28C;
    private static final int LOSS = 0xFFFF6B63;

    /** A line: {@code amount} is negative for a loss. */
    private static final class Line {
        final ItemStack stack;
        int amount;
        long at;

        Line(ItemStack stack, int amount, long at) {
            this.stack = stack;
            this.amount = amount;
            this.at = at;
        }
    }

    record Row(ItemStack stack, String amount, int color, String name, @Nullable String total, float alpha) {
    }

    private final List<Line> lines = new ArrayList<>();
    private List<ItemStack> snapshot = List.of();

    public PickupTracker() {
        super(ModuleCategory.GUI, "Pickup Tracker", "A short line for every item you pick up");
        this.registerSetting(new NumberSetting<Float>(STAYS, "Seconds a line stays", 4.0F, 1.0F, 10.0F, 0.5F));
        this.registerSetting(new NumberSetting<Integer>(MAX_LINES, "Most lines at once", 6.0F, 1.0F, 10.0F, 1.0F));
        this.registerSetting(new BooleanSetting(MERGE, "Add to the line of the same item", true));
        this.registerSetting(new BooleanSetting(TOTAL, "Show how many you now hold", true));
        this.registerSetting(new BooleanSetting(ICONS, "Draw the item next to its name", true));
        this.registerSetting(new BooleanSetting(LOSSES, "Also list items that leave your inventory", false));
        this.registerSetting(new ModeSetting(ORDER, "Where a new line appears", 0, "At the bottom", "At the top"));
        this.registerSetting(new BooleanSetting(BACKGROUND, "Draw the translucent box behind each line", true));
        HudRegistry.register(new Element(this));
    }

    /** Called on the client thread for every "take item" packet, before the entity is changed. */
    public static void onTake(ClientboundTakeItemEntityPacket packet) {
        Client client = Client.getInstance();
        PickupTracker module = client == null ? null : client.getModule(PickupTracker.class);
        Minecraft mc = Minecraft.getInstance();
        if (module == null || !module.isEnabled() || mc.player == null || mc.level == null || packet.playerId() != mc.player.getId()) {
            return;
        }
        Entity entity = mc.level.getEntity(packet.itemId());
        ItemStack stack = ItemStack.EMPTY;
        if (entity instanceof ItemEntity item) {
            stack = item.getItem().copy();
        } else if (entity instanceof AbstractArrow arrow) {
            stack = arrow.getPickupItemStackOrigin().copy();
        }
        if (!stack.isEmpty()) {
            module.add(stack, Math.max(1, packet.amount()));
        }
    }

    private void add(ItemStack stack, int amount) {
        long now = System.currentTimeMillis();
        if (this.getBooleanValueFromSettingName(MERGE)) {
            for (Iterator<Line> iterator = this.lines.iterator(); iterator.hasNext(); ) {
                Line line = iterator.next();
                if ((line.amount < 0) == (amount < 0) && ItemStack.isSameItemSameComponents(line.stack, stack)) {
                    iterator.remove();
                    amount += line.amount;
                    break;
                }
            }
        }
        this.lines.add(new Line(stack, amount, now));
        int max = (int) this.getNumberValueBySettingName(MAX_LINES);
        while (this.lines.size() > max) {
            this.lines.removeFirst();
        }
    }

    /** Losses: compares what you hold with the last tick. Moves inside a container screen are not losses. */
    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || !this.getBooleanValueFromSettingName(LOSSES)) {
            this.snapshot = List.of();
            return;
        }
        List<ItemStack> now = totals();
        if (mc.gui.screen() == null && !this.snapshot.isEmpty() && mc.player.isAlive()) {
            for (ItemStack before : this.snapshot) {
                int left = before.getCount() - countOf(now, before);
                if (left > 0) {
                    this.add(before.copyWithCount(1), -left);
                }
            }
        }
        this.snapshot = now;
    }

    @Override
    public void onDisable() {
        this.lines.clear();
        this.snapshot = List.of();
    }

    /** Your inventory as one stack per item and components, with the summed count. */
    private static List<ItemStack> totals() {
        List<ItemStack> out = new ArrayList<>();
        Inventory inventory = Minecraft.getInstance().player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            boolean found = false;
            for (ItemStack total : out) {
                if (ItemStack.isSameItemSameComponents(total, stack)) {
                    total.grow(stack.getCount());
                    found = true;
                    break;
                }
            }
            if (!found) {
                out.add(stack.copy());
            }
        }
        return out;
    }

    private static int countOf(List<ItemStack> totals, ItemStack stack) {
        for (ItemStack total : totals) {
            if (ItemStack.isSameItemSameComponents(total, stack)) {
                return total.getCount();
            }
        }
        return 0;
    }

    private static int held(ItemStack stack) {
        Inventory inventory = Minecraft.getInstance().player.getInventory();
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack in = inventory.getItem(i);
            if (ItemStack.isSameItem(in, stack)) {
                count += in.getCount();
            }
        }
        return count;
    }

    private List<Row> rows() {
        if (Minecraft.getInstance().player == null) {
            return List.of();
        }
        float stays = this.getNumberValueBySettingName(STAYS) * 1000.0F;
        long now = System.currentTimeMillis();
        this.lines.removeIf(line -> now - line.at >= stays);
        boolean total = this.getBooleanValueFromSettingName(TOTAL);
        List<Row> rows = new ArrayList<>(this.lines.size());
        for (Line line : this.lines) {
            float alpha = Math.min(1.0F, (stays - (now - line.at)) / FADE_MS);
            rows.add(new Row(line.stack, (line.amount > 0 ? "+" : "") + line.amount, line.amount > 0 ? GAIN : LOSS,
                    line.stack.getHoverName().getString(), total ? Integer.toString(held(line.stack)) : null, alpha));
        }
        if ("At the top".equals(this.getStringSettingValueByName(ORDER))) {
            java.util.Collections.reverse(rows);
        }
        return rows;
    }

    private int width(Row row) {
        int width = PAD_X * 2 + HudUx.width(HudUx.LIGHT18, row.amount()) + GAP + HudUx.width(HudUx.LIGHT18, row.name());
        if (this.getBooleanValueFromSettingName(ICONS)) {
            width += 16 + GAP;
        }
        if (row.total() != null) {
            width += GAP + HudUx.width(HudUx.LIGHT18, row.total());
        }
        return width;
    }

    private static final class Element extends BoxElement<List<Row>> {
        private final PickupTracker owner;

        Element(PickupTracker owner) {
            super(owner, "legit.pickups", Anchor.BOTTOM_RIGHT);
            this.owner = owner;
        }

        @Override
        public int defaultOffsetX() {
            return 20;
        }

        @Override
        public int defaultOffsetY() {
            return 140;
        }

        @Override
        protected @Nullable List<Row> live() {
            List<Row> rows = this.owner.rows();
            return rows.isEmpty() ? null : rows;
        }

        @Override
        protected List<Row> sample() {
            return List.of(
                    new Row(new ItemStack(net.minecraft.world.item.Items.DIAMOND), "+1", GAIN, JelloText.t("modtext.pickuptracker.sampleDiamond", "Diamond"), "3", 1.0F),
                    new Row(new ItemStack(net.minecraft.world.item.Items.COBBLESTONE), "+12", GAIN, JelloText.t("modtext.pickuptracker.sampleCobblestone", "Cobblestone"), "64", 1.0F));
        }

        @Override
        protected Size measure(List<Row> rows) {
            int width = 1;
            for (Row row : rows) {
                width = Math.max(width, this.owner.width(row));
            }
            return new Size(width, Math.max(1, rows.size() * PITCH - (PITCH - HEIGHT)));
        }

        @Override
        protected void paint(List<Row> rows, Size size) {
            boolean background = this.owner.getBooleanValueFromSettingName(BACKGROUND);
            boolean icons = this.owner.getBooleanValueFromSettingName(ICONS);
            float y = 0;
            for (Row row : rows) {
                int width = this.owner.width(row);
                // right-aligned: the element sits at the right of the window by default
                float x = size.width() - width;
                float alpha = row.alpha();
                if (background) {
                    LegitHud.box(x, y, width, HEIGHT, alpha);
                }
                float textY = y + (HEIGHT - HudUx.height(HudUx.LIGHT18)) / 2.0F;
                x += PAD_X;
                if (icons) {
                    if (alpha > 0.5F) {
                        HudUx.item(row.stack(), x, y + (HEIGHT - 16) / 2.0F, 16);
                    }
                    x += 16 + GAP;
                }
                HudUx.text(HudUx.LIGHT18, x, textY, row.amount(), HudLook.alpha(row.color(), alpha));
                x += HudUx.width(HudUx.LIGHT18, row.amount()) + GAP;
                HudUx.text(HudUx.LIGHT18, x, textY, row.name(), LegitHud.fade(LegitHud.TEXT, alpha));
                x += HudUx.width(HudUx.LIGHT18, row.name()) + GAP;
                if (row.total() != null) {
                    HudUx.text(HudUx.LIGHT18, x, textY, row.total(), LegitHud.fade(LegitHud.LABEL, alpha));
                }
                y += PITCH;
            }
        }
    }
}
