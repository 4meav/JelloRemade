package com.mentalfrostbyte.jello.containersearch;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.module.impl.gui.ChestContents;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.preview.EnderChestCache;
import com.mentalfrostbyte.jello.preview.GuiItems;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import com.mentalfrostbyte.compat.HudCompat;

/**
 * ChestContents' drawing. {@link #project} runs in the world pass (where {@code RenderUtil.worldToScreen} has the
 * level matrices) and works out what to show; {@link #extractHud}, a HUD element after the crosshair, draws it in
 * Sigma units with lane UX's shapes (the white Jello card, glass pills): the card of the looked-at container with its
 * leader line and outline, and the tags of farther remembered containers. Three passes keep the layering right in the
 * 26.x GUI render state: shapes and text, vanilla items, then stack counts.
 */
public final class ChestCard {
    private static final int COLUMNS = 9;
    private static final int MAX_ROWS = 2;
    private static final int MAX_TAGS = 8;
    /** How far, in GUI pixels, a tag keeps from the middle of the crosshair. */
    private static final float CROSSHAIR_CLEAR = 8.0F;
    private static final int GLASS = 0x1E2226;

    private record Card(String title, long seenAt, List<ItemStack> kinds, int moreKinds, int used, int size,
                        float left, float top, float right, float bottom, float anchorX, float anchorY) {
    }

    private record Tag(ItemStack icon, String text, String distance, float x, float y) {
    }

    private static @Nullable Card card;
    private static final List<Tag> TAGS = new ArrayList<>();
    private static boolean installed;
    private static @Nullable String shownTitle;
    private static long shownSince;
    /** TODO(release-remove): cards and tags drawn so far; lets the dev self-test check that they showed. */
    public static int cardsDrawn;
    public static int tagsDrawn;

    private ChestCard() {
    }

    public static void install() {
        if (installed) {
            return;
        }
        installed = true;
        HudCompat.attachElementAfter(VanillaHudElements.CROSSHAIR, Identifier.fromNamespaceAndPath("sigma", "chest_contents"),
                ChestCard::extractHud);
    }

    public static void clear() {
        card = null;
        TAGS.clear();
    }

    /** Whether this frame shows the card of the looked-at container (lane M1's Block info skips its own card then). */
    public static boolean showingCard() {
        return card != null && ChestContents.active() != null && Minecraft.getInstance().gui.screen() == null;
    }

    // ---------------------------------------------------------------------------------------------------------
    // World pass
    // ---------------------------------------------------------------------------------------------------------

    public static void project(ChestContents module) {
        clear();
        Minecraft minecraft = Minecraft.getInstance();
        Entity viewer = minecraft.getCameraEntity();
        if (minecraft.player == null || minecraft.level == null || viewer == null || !Client.getInstance().clientMode.isJello()) {
            return;
        }

        Vec3 camera = WorldRender.cameraPos();
        ContainerCache.Entry lookedEntry = null;
        HitResult hit = viewer.pick(minecraft.player.blockInteractionRange() + 2.0, WorldRender.partialTicks(), false);
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = blockHit.getBlockPos();
            if (minecraft.level.getBlockState(pos).is(Blocks.ENDER_CHEST)) {
                EnderChestCache.Entry ender = EnderChestCache.current();
                if (ender != null) {
                    List<ItemStack> items = ender.slots().stream().filter(stack -> !stack.isEmpty()).toList();
                    card = makeCard(JelloText.t("containersearch.card.ender", "Ender Chest"), ender.savedAt(), items, EnderChestCache.SLOTS, new AABB(pos), camera);
                }
            } else {
                lookedEntry = ContainerCache.at(pos);
                if (lookedEntry != null) {
                    card = makeCard(lookedEntry.title(), lookedEntry.seenAt(), lookedEntry.items(), lookedEntry.size(), box(lookedEntry), camera);
                }
            }
        }

        if (!module.tags()) {
            return;
        }
        Vec3 eyes = minecraft.player.getEyePosition();
        double range = module.tagRange();
        List<ContainerCache.Entry> near = new ArrayList<>();
        for (ContainerCache.Entry entry : ContainerCache.all()) {
            if (entry != lookedEntry && entry.dimension() == minecraft.level.dimension() && box(entry).getCenter().distanceTo(eyes) <= range) {
                near.add(entry);
            }
        }
        near.sort(Comparator.comparingDouble(entry -> box(entry).getCenter().distanceToSqr(eyes)));
        List<Item> order = module.valueOrder();
        for (ContainerCache.Entry entry : near.subList(0, Math.min(MAX_TAGS, near.size()))) {
            ItemStack best = best(merge(entry.items()), order);
            if (best == null) {
                continue;
            }
            AABB box = box(entry);
            double[] screen = RenderUtil.worldToScreen(box.getCenter().x - camera.x, box.maxY + 0.45 - camera.y, box.getCenter().z - camera.z);
            if (screen == null || screen[2] < 0.0 || screen[2] >= 1.0) {
                continue;
            }
            String text = best.getHoverName().getString() + " ×" + best.getCount();
            String distance = " · " + Math.round(box.getCenter().distanceTo(eyes)) + " m";
            TAGS.add(new Tag(best, text, distance, (float) screen[0], (float) screen[1]));
        }
    }

    private static AABB box(ContainerCache.Entry entry) {
        AABB box = new AABB(entry.pos());
        BlockPos other = entry.otherHalf();
        return other != null ? box.minmax(new AABB(other)) : box;
    }

    private static @Nullable Card makeCard(String title, long seenAt, List<ItemStack> items, int size, AABB box, Vec3 camera) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            double x = ((i & 1) == 0 ? box.minX : box.maxX) - camera.x;
            double y = ((i & 2) == 0 ? box.minY : box.maxY) - camera.y;
            double z = ((i & 4) == 0 ? box.minZ : box.maxZ) - camera.z;
            double[] screen = RenderUtil.worldToScreen(x, y, z);
            if (screen == null || screen[2] < 0.0 || screen[2] >= 1.0) {
                return null; // a corner behind the camera: too close or off to the side to place a card well
            }
            left = Math.min(left, (float) screen[0]);
            right = Math.max(right, (float) screen[0]);
            top = Math.min(top, (float) screen[1]);
            bottom = Math.max(bottom, (float) screen[1]);
        }
        Vec3 center = box.getCenter();
        double[] anchor = RenderUtil.worldToScreen(center.x - camera.x, box.maxY + 1.4 - camera.y, center.z - camera.z);
        float anchorX = (left + right) / 2.0F;
        float anchorY = top - 60.0F;
        if (anchor != null && anchor[2] >= 0.0 && anchor[2] < 1.0) {
            anchorX = (float) anchor[0];
            anchorY = Math.min((float) anchor[1], top - 24.0F);
        }

        List<ItemStack> kinds = merge(items);
        int shown = Math.min(kinds.size(), COLUMNS * MAX_ROWS);
        return new Card(title, seenAt, List.copyOf(kinds.subList(0, shown)), kinds.size() - shown, items.size(), size,
                left, top, right, bottom, anchorX, anchorY);
    }

    /** One stack per kind (same item and components) with the summed count, in first-seen order. */
    private static List<ItemStack> merge(List<ItemStack> items) {
        List<ItemStack> kinds = new ArrayList<>();
        outer:
        for (ItemStack stack : items) {
            if (stack.isEmpty()) {
                continue;
            }
            for (int i = 0; i < kinds.size(); i++) {
                ItemStack kind = kinds.get(i);
                if (ItemStack.isSameItemSameComponents(kind, stack)) {
                    kinds.set(i, kind.copyWithCount(kind.getCount() + stack.getCount()));
                    continue outer;
                }
            }
            kinds.add(stack.copy());
        }
        return kinds;
    }

    /** The kind earliest in {@code order}; without one, the most numerous kind. Shulker boxes of any colour count as one. */
    private static @Nullable ItemStack best(List<ItemStack> kinds, List<Item> order) {
        ItemStack best = null;
        int bestRank = Integer.MAX_VALUE;
        for (ItemStack kind : kinds) {
            int rank = order.indexOf(kind.getItem());
            if (rank < 0 && com.mentalfrostbyte.jello.preview.Previews.isShulker(kind)) {
                rank = order.indexOf(net.minecraft.world.item.Items.SHULKER_BOX);
            }
            if (rank < 0) {
                rank = Integer.MAX_VALUE - 1;
            }
            if (rank < bestRank || rank == bestRank && best != null && kind.getCount() > best.getCount()) {
                best = kind;
                bestRank = rank;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------------------------------------------------
    // HUD pass
    // ---------------------------------------------------------------------------------------------------------

    public static void extractHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (ChestContents.active() == null || minecraft.gui.screen() != null || (card == null && TAGS.isEmpty())) {
            return;
        }

        float s = GuiItems.sigmaPerGui();
        Card current = card;
        float alpha = 1.0F;
        if (current != null) {
            if (!current.title().equals(shownTitle)) {
                shownTitle = current.title();
                shownSince = System.currentTimeMillis();
            }
            alpha = Math.min(1.0F, (System.currentTimeMillis() - shownSince) / 140.0F);
        } else {
            shownTitle = null;
        }

        UxRender.Font small = s >= 2.0F ? UxRender.LIGHT14 : UxRender.LIGHT12;
        UxRender.Font title = s >= 2.0F ? UxRender.LIGHT25 : UxRender.LIGHT18;
        float screenW = graphics.guiWidth() * s;
        float screenH = graphics.guiHeight() * s;

        // Layout.
        float item = Math.round(14.0F * s);
        float inset = Math.max(2.0F, Math.round(1.5F * s));
        float cell = item + inset * 2;
        float gap = Math.max(2.0F, Math.round(1.5F * s));
        float pad = Math.round(6.0F * s);
        Geometry geometry = null;
        if (current != null) {
            int rows = Math.max(1, (current.kinds().size() + COLUMNS - 1) / COLUMNS);
            float w = pad * 2 + COLUMNS * cell + (COLUMNS - 1) * gap;
            float titleH = UxRender.height(title);
            float smallH = UxRender.height(small);
            float h = pad + titleH + gap * 2 + rows * cell + (rows - 1) * gap + gap * 2 + smallH + pad;
            float x = Math.max(8.0F, Math.min(current.anchorX() - w / 2.0F, screenW - w - 8.0F));
            float y = Math.max(8.0F, Math.min(current.anchorY() - h, screenH - h - 8.0F));
            geometry = new Geometry(x, y, w, h, rows, titleH, smallH);
        }

        List<float[]> tagBoxes = new ArrayList<>();
        SigmaFrame.begin(graphics, false);
        try {
            for (int i = 0; i < TAGS.size(); i++) {
                Tag tag = TAGS.get(i);
                if (tagCovers(tag, small, s, screenW / 2.0F, screenH / 2.0F)) {
                    // On the crosshair it would hide what you aim at: move it to just above.
                    tag = new Tag(tag.icon(), tag.text(), tag.distance(), tag.x(), screenH / 2.0F - CROSSHAIR_CLEAR * s);
                    TAGS.set(i, tag);
                }
                if (geometry != null && tagHits(tag, small, s, geometry)) {
                    // The card would cover it: move it to just under the card.
                    float h = tagBounds(tag, small, s)[3];
                    tag = new Tag(tag.icon(), tag.text(), tag.distance(), tag.x(), geometry.y() + geometry.h() + 4.0F * s + h);
                    TAGS.set(i, tag);
                }
                tagBoxes.add(drawTag(tag, small, s));
            }
            if (current != null && geometry != null) {
                drawCardShapes(current, geometry, title, small, pad, cell, gap, s, alpha);
            }
        } finally {
            SigmaFrame.end();
        }

        // Items (vanilla; no alpha, so only once mostly faded in).
        for (int i = 0; i < TAGS.size(); i++) {
            float[] box = tagBoxes.get(i);
            GuiItems.item(graphics, TAGS.get(i).icon(), box[0], box[1], box[2]);
            tagsDrawn++;
        }
        if (current != null && geometry != null && alpha > 0.4F) {
            for (int i = 0; i < current.kinds().size(); i++) {
                float cx = cellX(geometry, pad, cell, gap, i);
                float cy = cellY(geometry, pad, cell, gap, i);
                GuiItems.item(graphics, current.kinds().get(i), cx + inset, cy + inset, item);
            }
            SigmaFrame.begin(graphics, false);
            try {
                for (int i = 0; i < current.kinds().size(); i++) {
                    int count = current.kinds().get(i).getCount();
                    if (count <= 1) {
                        continue;
                    }
                    String text = count >= 1000 ? String.format(Locale.ROOT, "%.1fk", count / 1000.0F) : Integer.toString(count);
                    float cx = cellX(geometry, pad, cell, gap, i);
                    float cy = cellY(geometry, pad, cell, gap, i);
                    UxRender.text(small, cx + cell - UxRender.width(small, text) - 1, cy + cell - UxRender.height(small) + 1, text,
                            RenderUtil2.applyAlpha(UxRender.TEXT, 0.6F * alpha));
                }
            } finally {
                SigmaFrame.end();
            }
            cardsDrawn++;
        }
    }

    private record Geometry(float x, float y, float w, float h, int rows, float titleH, float smallH) {
    }

    private static float cellX(Geometry g, float pad, float cell, float gap, int index) {
        return g.x() + pad + (index % COLUMNS) * (cell + gap);
    }

    private static float cellY(Geometry g, float pad, float cell, float gap, int index) {
        return g.y() + pad + g.titleH() + gap * 2 + (index / COLUMNS) * (cell + gap);
    }

    private static void drawCardShapes(Card card, Geometry g, UxRender.Font title, UxRender.Font small, float pad, float cell, float gap,
                                       float s, float alpha) {
        // Soft white outline on the block.
        float o = 3.0F * s;
        float left = card.left() - o, top = card.top() - o, right = card.right() + o, bottom = card.bottom() + o;
        float radius = Math.min(8.0F * s, (right - left) / 4.0F);
        UxRender.roundStroke(left - 1.5F * s, top - 1.5F * s, right - left + 3.0F * s, bottom - top + 3.0F * s, radius + 1.5F * s, 2.0F * s,
                RenderUtil2.applyAlpha(0xFFFFFFFF, 0.18F * alpha));
        UxRender.roundStroke(left, top, right - left, bottom - top, radius, Math.max(1.0F, 0.75F * s), RenderUtil2.applyAlpha(0xFFFFFFFF, 0.85F * alpha));

        // Dashed leader from the block up to the card.
        float lineX = (left + right) / 2.0F;
        float from = top - 2.0F * s;
        float to = g.y() + g.h() + 2.0F * s;
        float dash = 3.0F * s;
        float width = Math.max(1.0F, 0.6F * s);
        for (float y = from; y - dash > to; y -= dash * 2.0F) {
            UxRender.rect(lineX - width / 2.0F, y - dash, width, dash, RenderUtil2.applyAlpha(0xFFFFFFFF, 0.75F * alpha));
        }

        // Card.
        UxRender.panel(g.x(), g.y(), g.w(), g.h(), 6.0F * s, alpha);
        float textW = g.w() - pad * 2;
        String seen = "seen " + ago(card.seenAt());
        int seenW = UxRender.width(small, seen);
        UxRender.textFit(title, g.x() + pad, g.y() + pad - 2.0F, card.title(), (int) (textW - seenW - 8.0F * s), RenderUtil2.applyAlpha(UxRender.TEXT, 0.9F * alpha));
        UxRender.text(small, g.x() + g.w() - pad - seenW, g.y() + pad + (g.titleH() - g.smallH()) / 2.0F, seen,
                RenderUtil2.applyAlpha(UxRender.TEXT, 0.45F * alpha));

        int cells = g.rows() * COLUMNS;
        for (int i = 0; i < cells; i++) {
            boolean filled = i < card.kinds().size();
            UxRender.round(cellX(g, pad, cell, gap, i), cellY(g, pad, cell, gap, i), cell, cell, 3.0F * s,
                    RenderUtil2.applyAlpha(UxRender.TEXT, (filled ? 0.07F : 0.035F) * alpha));
        }

        float footY = g.y() + g.h() - pad - g.smallH() + 1.0F;
        UxRender.text(small, g.x() + pad, footY, JelloText.t("containersearch.card.slotsUsed", "{0} of {1} slots used", card.used(), card.size()), RenderUtil2.applyAlpha(UxRender.TEXT, 0.5F * alpha));
        if (card.moreKinds() > 0) {
            String more = card.moreKinds() == 1 ? JelloText.t("containersearch.card.moreKind.one", "+ {0} more kind", card.moreKinds()) : JelloText.t("containersearch.card.moreKind.many", "+ {0} more kinds", card.moreKinds());
            UxRender.text(small, g.x() + g.w() - pad - UxRender.width(small, more), footY, more, RenderUtil2.applyAlpha(UxRender.TEXT, 0.5F * alpha));
        }
    }

    /** The tag's pill: {x, y, w, h}. */
    private static float[] tagBounds(Tag tag, UxRender.Font font, float s) {
        float padY = Math.round(2.5F * s);
        float h = UxRender.height(font) + padY * 2;
        float icon = h - Math.round(2.0F * s) * 2;
        float padX = Math.round(4.0F * s);
        float w = padX + icon + Math.round(3.0F * s) + UxRender.width(font, tag.text()) + UxRender.width(font, tag.distance()) + padX;
        return new float[]{tag.x() - w / 2.0F, tag.y() - h, w, h};
    }

    /** True when the tag, with a margin, covers the point (x, y): the crosshair. */
    private static boolean tagCovers(Tag tag, UxRender.Font font, float s, float x, float y) {
        float[] b = tagBounds(tag, font, s);
        float margin = CROSSHAIR_CLEAR * s;
        return x > b[0] - margin && x < b[0] + b[2] + margin && y > b[1] - margin && y < b[1] + b[3] + margin;
    }

    private static boolean tagHits(Tag tag, UxRender.Font font, float s, Geometry g) {
        float[] b = tagBounds(tag, font, s);
        float margin = 4.0F * s;
        return b[0] < g.x() + g.w() + margin && b[0] + b[2] > g.x() - margin && b[1] < g.y() + g.h() + margin && b[1] + b[3] > g.y() - margin;
    }

    /** A glass pill centred on the tag's point; returns the icon box {x, y, size}. */
    private static float[] drawTag(Tag tag, UxRender.Font font, float s) {
        float padY = Math.round(2.5F * s);
        float h = UxRender.height(font) + padY * 2;
        float icon = h - Math.round(2.0F * s) * 2;
        float padX = Math.round(4.0F * s);
        float textW = UxRender.width(font, tag.text());
        float distW = UxRender.width(font, tag.distance());
        float w = padX + icon + Math.round(3.0F * s) + textW + distW + padX;
        float x = tag.x() - w / 2.0F;
        float y = tag.y() - h;
        UxRender.round(x, y, w, h, h / 2.0F, RenderUtil2.applyAlpha(GLASS, 0.6F));
        UxRender.roundStroke(x, y, w, h, h / 2.0F, Math.max(1.0F, 0.5F * s), RenderUtil2.applyAlpha(0xFFFFFFFF, 0.12F));
        float textX = x + padX + icon + Math.round(3.0F * s);
        float textY = y + padY;
        UxRender.text(font, textX, textY, tag.text(), 0xF2FFFFFF);
        UxRender.text(font, textX + textW, textY, tag.distance(), 0x99FFFFFF);
        return new float[]{x + padX, y + (h - icon) / 2.0F, icon};
    }

    /** "just now", "12 min ago", "3 h ago", "2 days ago". */
    public static String ago(long atMillis) {
        long minutes = Math.max(0L, (System.currentTimeMillis() - atMillis) / 60_000L);
        if (atMillis <= 0L) {
            return JelloText.t("containersearch.ago.while", "a while ago");
        } else if (minutes < 1L) {
            return JelloText.t("containersearch.ago.now", "just now");
        } else if (minutes < 60L) {
            return JelloText.t("containersearch.ago.min", "{0} min ago", minutes);
        } else if (minutes < 60L * 24L) {
            return JelloText.t("containersearch.ago.hours", "{0} h ago", minutes / 60L);
        }
        long days = minutes / (60L * 24L);
        return days == 1L ? JelloText.t("containersearch.ago.day", "{0} day ago", days) : JelloText.t("containersearch.ago.days", "{0} days ago", days);
    }
}
