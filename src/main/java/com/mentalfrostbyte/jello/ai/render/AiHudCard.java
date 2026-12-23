package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiFarmWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKeysText;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * The Jello AI progress card on the HUD (boards 20 to 24, 26), in the Jello 5 look in both styles: frosted dark glass,
 * Helvetica light, a coloured dot and bar, the keys at the foot. {@code pathing.progress} draws it while Jello AI has
 * something to show. Sizes are window pixels, as on the boards.
 */
public final class AiHudCard {
    public static final int W = 360;
    static final int ACCENT = 0xFF3B99FD;
    static final int ORANGE = 0xFFFFAA55;
    static final int RED = 0xFFFF5555;
    static final int GREEN = 0xFF72C95C;
    private static final int PAD_X = 16;
    private static final int PAD_Y = 14;
    private static final HudUx.Font SMALL = HudUx.LIGHT14;
    private static final HudUx.Font NOTE = HudUx.LIGHT12;
    private static final HudUx.Font TITLE = HudUx.LIGHT25;
    private static final HudUx.Font MID = HudUx.LIGHT18;
    /** The mined count; drawn only, never measured for a line height. */
    private static final HudUx.Font BIG = new HudUx.Font(30);
    private static final GlassStyle GLASS = new GlassStyle(0xFF161618, 0.55F, 1.0F, 0.0F, 0.0F, null, false);

    /** Board P7: what a build places, in its own panel under the card. */
    private static final int BAG_GAP = 32;
    private static final int BAG_H = 45;
    private static final HudUx.Font BAG = new HudUx.Font(15);

    private AiHudCard() {
    }

    /** The card for Jello AI's state now, or null when there is nothing to show. */
    public static AiHudWords.@Nullable Card current() {
        if (!AiLookPrefs.pathCard()) {
            return null;
        }

        JelloAi ai = JelloAi.get();
        boolean legit = ai.legit();
        AiStatus status = ai.status();
        Permission.Activity does = status.job() instanceof com.mentalfrostbyte.jello.ai.api.JobSpec.Farm ? Permission.Activity.FARM : Permission.Activity.WALK;
        return AiHudWords.card(status, ai.route(), legit, legit ? ai.permission(does) : Permission.ALLOWED, System.currentTimeMillis());
    }

    /** Fades the "Nothing running" card out over its last half second. */
    public static float alpha(AiStatus status) {
        if (status.phase() != AiStatus.Phase.DONE || status.finished() == null) {
            return 1.0F;
        }

        long left = AiHudWords.LINGER_MS - (System.currentTimeMillis() - status.finished().endedAtMs());
        return Math.max(0.0F, Math.min(1.0F, left / 500.0F));
    }

    static int color(AiHudWords.Tone tone) {
        return switch (tone) {
            case ACCENT -> ACCENT;
            case WARN -> ORANGE;
            case BAD -> RED;
            case GOOD -> GREEN;
        };
    }

    /** The line under the title; a long one (a mob's name in it, a longer language) takes a second row. */
    private static List<String> sub(AiHudWords.Card c) {
        return rows(SMALL, c.sub(), W - PAD_X * 2, 2);
    }

    /**
     * {@code text} as one row, or as up to {@code most} when it is longer than {@code room}; only what is left after those
     * is cut where it is drawn. A dot between two parts isn't kept at a row's end or start.
     */
    static List<String> rows(HudUx.Font font, String text, int room, int most) {
        if (HudUx.width(font, text) <= room) {
            return List.of(text);
        }

        List<String> lines = AiToasts.wrap(font, text, room);
        List<String> out = new ArrayList<>(most);
        for (int i = 0; i < lines.size() && i < most; i++) {
            String row = i == most - 1 ? String.join(" ", lines.subList(i, lines.size())) : lines.get(i);
            row = i > 0 && row.startsWith("· ") ? row.substring(2) : row;
            out.add(row.endsWith(" ·") ? row.substring(0, row.length() - 2) : row);
        }

        return out;
    }

    public static int height(AiHudWords.Card c) {
        if (c.route()) {
            return AiRouteCard.height(AiRouteCard.model());
        }

        return cardHeight(c) + (c.bag() != null ? BAG_GAP + BAG_H : 0);
    }

    private static int cardHeight(AiHudWords.Card c) {
        int small = HudUx.height(SMALL);
        int h = PAD_Y + headerHeight(c.status()) + 6 + HudUx.height(TITLE) + 2 + small * sub(c).size();
        if (c.fraction() >= 0) {
            h += 12 + 3;
        }

        if (c.miningBlock() || c.farmBlock()) {
            h += 12 + 36 + 12 + 16;
        } else if (!c.facts().isEmpty()) {
            h += 10 + small;
        }

        if (c.footnote() != null) {
            h += 8 + HudUx.height(NOTE);
        }

        if (c.keys()) {
            h += 12 + 22;
        }

        return h + PAD_Y;
    }

    /** The frosted dark panel the card, the guide box and the labels sit on. */
    static void backdrop(Ui6Canvas c, float x, float y, float w, float h) {
        HudLook.softShadow(c, x, y, w, h, 10.0F, 0.6F);
        if (GuiManager.get().getHqIngameBlur()) {
            c.glass(x, y, w, h, 0.0F, GLASS);
        } else {
            c.rect(x, y, w, h, 0xC8161618);
        }
    }

    /** The room a status has when it takes the top row: all but the dot's. */
    private static final int STATUS_ROOM = W - PAD_X * 2 - 16;

    /** How high {@link #header} is with this status: one row, or two for one longer than the row. */
    static int headerHeight(String status) {
        return HudUx.height(SMALL) * rows(SMALL, status, STATUS_ROOM, 2).size();
    }

    /**
     * The top row: the dot, "Jello AI" and the status at the right. A status too long to stand beside the name takes the
     * row, and one longer than that a second row.
     */
    static void header(float y, int dot, String status, int ink) {
        int small = HudUx.height(SMALL);
        HudUx.circle(PAD_X + 4.0F, y + small / 2.0F, 4.0F, dot);
        List<String> rows = rows(SMALL, status, STATUS_ROOM, 2);
        if (rows.size() > 1) {
            for (String row : rows) {
                HudUx.textFit(SMALL, PAD_X + 16.0F, y, row, STATUS_ROOM, ink);
                y += small;
            }

            return;
        }

        String name = t("ai.card.name", "Jello AI");
        int w = HudUx.width(SMALL, status);
        if (HudUx.width(SMALL, name) + 12 + w <= STATUS_ROOM) {
            HudUx.text(SMALL, PAD_X + 16.0F, y, name, HudLook.alpha(0xFFFFFF, 0.75F));
        }

        HudUx.text(SMALL, W - PAD_X - w, y, status, ink);
    }

    /** Draws the card at the origin; call inside {@link HudUx#frame}. */
    public static void draw(AiHudWords.Card card, AiStatus status, float alpha) {
        if (card.route()) {
            AiRouteCard.draw(AiRouteCard.model(), alpha);
            return;
        }

        Ui6Canvas c = HudUx.canvas();
        int h = cardHeight(card);
        int color = color(card.tone());
        int small = HudUx.height(SMALL);
        float inner = W - PAD_X * 2;
        c.push();
        c.opacity(alpha);
        backdrop(c, 0.0F, 0.0F, W, h);

        float y = PAD_Y;
        header(y, color, card.status(), HudLook.alpha(0xFFFFFF, 0.75F));
        y += headerHeight(card.status()) + 6;
        HudUx.textFit(TITLE, PAD_X, y, card.title(), (int) inner, 0xFFFFFFFF);
        y += HudUx.height(TITLE) + 2;
        for (String line : sub(card)) {
            HudUx.textFit(SMALL, PAD_X, y, line, (int) inner, HudLook.alpha(0xFFFFFF, 0.7F));
            y += small;
        }

        if (card.fraction() >= 0) {
            y += 12;
            c.rect(PAD_X, y, inner, 3.0F, HudLook.alpha(0xFFFFFF, 0.18F));
            c.rect(PAD_X, y, inner * card.fraction(), 3.0F, color);
            y += 3;
        }

        if (card.miningBlock() || card.farmBlock()) {
            y += 12;
            if (card.farmBlock()) {
                farming(c, status, y);
            } else {
                mining(c, status, y);
            }

            y += 36 + 12 + 16;
        } else if (!card.facts().isEmpty()) {
            y += 10;
            HudUx.textFit(SMALL, PAD_X, y, card.facts(), (int) inner, 0xFFFFFFFF);
            y += small;
        }

        if (card.footnote() != null) {
            y += 8;
            int ink = status.againstRules() ? ORANGE : HudLook.alpha(0xFFFFFF, 0.6F);
            HudUx.textFit(NOTE, PAD_X, y, card.footnote(), (int) inner, ink);
            y += HudUx.height(NOTE);
        }

        if (card.keys()) {
            y += 12;
            List<String[]> keys = new ArrayList<>();
            if (canPause(status)) {
                keys.add(new String[]{AiKeysText.pause(), AiHudWords.wantsBlocks(status) ? t("ai.toast.go_on", "Go on")
                        : status.phase() == AiStatus.Phase.PAUSED ? t("ai.card.resume", "Resume") : t("ai.card.pause", "Pause")});
            }

            keys.add(new String[]{AiKeysText.stop(), t("ai.card.stop", "Stop")});
            keys.add(new String[]{AiKeysText.hub(), t("ai.card.hub", "Hub")});
            keyRow(c, PAD_X, y, keys, 0.8F);
        }

        if (card.bag() != null) {
            bag(c, card.bag(), h + BAG_GAP);
        }

        c.pop();
    }

    private static void bag(Ui6Canvas c, AiStatus.Building b, float y) {
        backdrop(c, 0.0F, y, W, BAG_H);
        HudUx.item(AiKit.stack(b.item()), PAD_X, y + (BAG_H - 20) / 2.0F, 20.0F);
        float ty = y + (BAG_H - HudUx.height(SMALL)) / 2.0F - 1.0F;
        String counts = AiHudWords.bagWords(b);
        int w = HudUx.width(BAG, counts);
        HudUx.text(BAG, W - PAD_X - w, ty, counts, HudLook.alpha(0xFFFFFF, 0.8F));
        HudUx.textFit(BAG, PAD_X + 30.0F, ty, AiHudWords.itemName(b.item()), W - PAD_X * 2 - 30 - w - 10, 0xFFFFFFFF);
    }

    /** Only keys that work: a flight in the air can't pause (Stop ends it), so N isn't offered then. */
    static boolean canPause(AiStatus s) {
        return !(s.job() instanceof com.mentalfrostbyte.jello.ai.api.JobSpec.Fly && com.mentalfrostbyte.jello.ai.api.ElytraFlight.get().flying());
    }

    /** Board 21's counts: the item and how many of how many, the step and Y, then inventory, tool, torches and food. */
    private static void mining(Ui6Canvas c, AiStatus s, float y) {
        AiStatus.Mining m = s.mining();
        if (m == null) {
            return;
        }

        String icon = m.target() != null ? m.target() : s.job() != null ? AiWords.jobIcon(s.job()) : "minecraft:iron_pickaxe";
        HudUx.item(AiKit.stack(icon), PAD_X, y + 3.0F, 30.0F);
        String count = AiWords.num(m.gained());
        float x = PAD_X + 40.0F;
        HudUx.text(BIG, x, y - 1.0F, count, 0xFFFFFFFF);
        x += HudUx.advance(BIG, count) + 8.0F;
        if (m.wanted() > 0) {
            HudUx.text(MID, x, y + 10.0F, "/ " + AiWords.num(m.wanted()), HudLook.alpha(0xFFFFFF, 0.6F));
        }

        int dim = HudLook.alpha(0xFFFFFF, 0.75F);
        int small = HudUx.height(SMALL);
        String step = AiWords.step(s.stepKind(), s.step(), s.steps());
        String where = AiHudWords.join(m.y() != Integer.MIN_VALUE ? "Y " + AiWords.coord(m.y()) : "",
                s.startedAtMs() > 0 ? AiWords.clock(System.currentTimeMillis() - s.startedAtMs()) : "");
        HudUx.text(SMALL, W - PAD_X - HudUx.width(SMALL, step), y + 1.0F, step, dim);
        HudUx.text(SMALL, W - PAD_X - HudUx.width(SMALL, where), y + 1.0F + small, where, dim);

        float ry = y + 36 + 12;
        float rx = PAD_X;
        int ink = HudLook.alpha(0xFFFFFF, 0.85F);
        AiStatus.Supplies sup = s.supplies();
        if (sup != null) {
            AiIcon.BOX.draw(c, rx, ry, 16.0F, ink);
            rx = fact(rx + 22.0F, ry, sup.usedSlots() + "/" + sup.totalSlots(), ink);
            if (sup.tool() != null) {
                HudUx.item(AiKit.stack(sup.tool()), rx, ry, 16.0F);
                rx = fact(rx + 22.0F, ry, sup.toolUsesLeft() >= 0 ? AiWords.num(sup.toolUsesLeft()) : "∞", ink);
            }

            HudUx.item(AiKit.stack("minecraft:torch"), rx, ry, 16.0F);
            rx = fact(rx + 22.0F, ry, AiWords.num(sup.torches()), ink);
            if (sup.food() != null) {
                HudUx.item(AiKit.stack(sup.food()), rx, ry, 16.0F);
                fact(rx + 22.0F, ry, AiWords.num(sup.foodCount()), ink);
            }
        } else {
            AiIcon.BOX.draw(c, rx, ry, 16.0F, ink);
            fact(rx + 22.0F, ry, t("ai.card.broken", "{0} blocks broken", AiWords.num(m.blocksBroken())), ink);
        }
    }

    /** Boards f03 and f04: the crop and how many of how many (or the chest, or the wait), then slots, seeds, bone meal, food. */
    private static void farming(Ui6Canvas c, AiStatus s, float y) {
        AiHudWords.FarmRow row = AiHudWords.farmRow(s, System.currentTimeMillis());
        if (row == null || !(s.job() instanceof com.mentalfrostbyte.jello.ai.api.JobSpec.Farm farm)) {
            return;
        }

        float x = PAD_X + 40.0F;
        if (row.item() == null) {
            AiIcon.CLOCK.draw(c, PAD_X, y + 3.0F, 30.0F, 0xFFFFFFFF);
            HudUx.text(TITLE, x, y + 18.0F - HudUx.height(TITLE) / 2.0F, row.big(), 0xFFFFFFFF);
            x += HudUx.advance(TITLE, row.big());
        } else {
            HudUx.item(AiKit.stack(row.item()), PAD_X, y + 3.0F, 30.0F);
            HudUx.text(BIG, x, y - 1.0F, row.big(), 0xFFFFFFFF);
            x += HudUx.advance(BIG, row.big()) + 8.0F;
            HudUx.text(MID, x, y + 10.0F, row.mid(), HudLook.alpha(0xFFFFFF, 0.6F));
            x += HudUx.advance(MID, row.mid());
        }

        int dim = HudLook.alpha(0xFFFFFF, 0.75F);
        int small = HudUx.height(SMALL);
        float ly = y + 1.0F;
        for (String line : new String[]{row.top(), row.bottom()}) {
            float w = HudUx.width(SMALL, line);
            if (!line.isEmpty() && W - PAD_X - w > x + 8.0F) { // a long chest name leaves no room: the count matters more
                HudUx.text(SMALL, W - PAD_X - w, ly, line, dim);
            }

            ly += small;
        }

        float ry = y + 36 + 12;
        float rx = PAD_X;
        int ink = HudLook.alpha(0xFFFFFF, 0.85F);
        AiStatus.Supplies sup = s.supplies();
        if (sup != null) {
            AiIcon.BOX.draw(c, rx, ry, 16.0F, ink);
            rx = fact(rx + 22.0F, ry, sup.usedSlots() + "/" + sup.totalSlots(), ink);
        }

        net.minecraft.world.item.Item seed = AiFarmWords.seed(farm, AiFarmWords.seedCrop(s.farming()));
        if (seed != null) {
            HudUx.item(new net.minecraft.world.item.ItemStack(seed), rx, ry, 16.0F);
            rx = fact(rx + 22.0F, ry, AiWords.num(AiFarmWords.carried(seed)), ink);
        }

        HudUx.item(AiKit.stack("minecraft:bone_meal"), rx, ry, 16.0F);
        rx = fact(rx + 22.0F, ry, AiWords.num(AiFarmWords.boneMeal()), ink);
        if (sup != null && sup.food() != null) {
            HudUx.item(AiKit.stack(sup.food()), rx, ry, 16.0F);
            fact(rx + 22.0F, ry, AiWords.num(sup.foodCount()), ink);
        }
    }

    private static float fact(float x, float y, String text, int ink) {
        HudUx.text(SMALL, x, y, text, ink);
        return x + HudUx.width(SMALL, text) + 14.0F;
    }

    /**
     * A row of Jello 5 keycaps with their words ({"N", "Pause"}), 22 high; returns the width taken. Unbound keys (an empty
     * name) are left out.
     */
    static float keyRow(Ui6Canvas c, float x, float y, List<String[]> keys, float labelAlpha) {
        float start = x;
        for (String[] k : keys) {
            if (k[0] == null || k[0].isEmpty()) {
                continue;
            }

            x += keycap(c, x, y, k[0]) + 8.0F;
            HudUx.text(SMALL, x, y + (22 - HudUx.height(SMALL)) / 2.0F, k[1], HudLook.alpha(0xFFFFFF, labelAlpha));
            x += HudUx.width(SMALL, k[1]) + 8.0F;
        }

        return x - start;
    }

    /** One keycap, 22 high; returns its width. */
    static float keycap(Ui6Canvas c, float x, float y, String key) {
        float w = Math.max(22.0F, HudUx.width(NOTE, key) + 12.0F);
        HudUx.roundStroke(x, y, w, 22.0F, 0.0F, 1.0F, HudLook.alpha(0xFFFFFF, 0.45F));
        HudUx.text(NOTE, x + (w - HudUx.width(NOTE, key)) / 2.0F, y + (22 - HudUx.height(NOTE)) / 2.0F, key, 0xFFFFFFFF);
        return w;
    }
}
