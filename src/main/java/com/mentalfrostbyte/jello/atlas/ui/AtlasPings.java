package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.impl.DimensionMath;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.DoubleConsumer;

/**
 * Orbit pings on the Atlas (board 07): each live ping as its kind's badge with a label on the map, a card for the one
 * clicked (On my way, Copy coordinates), the live list in the Party side and the kind chips of the "Ping here" bar. Only
 * for a feed with kinds ({@link AtlasPartyFeed#livePings()}); a plain feed keeps the map's own rings.
 */
final class AtlasPings {
    /** The kinds the bar offers, in the wheel's order (On my way is said to a ping, not placed). */
    private static final String[] KINDS = {"go", "danger", "loot", "help", "look"};
    private static final float BADGE = 12.5F;
    private static final float ROW = 40;
    private static final float CARD_W = 220;
    private static final float ITEM = 26;

    private static String kind = "go";
    private static @Nullable UUID open;

    private AtlasPings() {
    }

    private static @Nullable AtlasPartyFeed feed() {
        return AtlasParty.current();
    }

    /** The kind the bar has picked, for the next "Ping here" or right-click ping. */
    static String kind() {
        return kind;
    }

    // ------------------------------------------------------------------------------------------------ kinds

    private static String icon(String kind) {
        return switch (kind) {
            case "danger" -> "ping.danger";
            case "loot" -> "ping.loot";
            case "omw" -> "ping.omw";
            case "help" -> "plus";
            case "look" -> "eye";
            default -> "pinline";
        };
    }

    private static String kindLabel(String kind) {
        return JelloText.t("orbit.ping.kind." + kind, switch (kind) {
            case "danger" -> "Danger";
            case "loot" -> "Loot";
            case "omw" -> "On my way";
            case "help" -> "Help";
            case "look" -> "Look";
            default -> "Go here";
        });
    }

    /** The light colours (yellow, teal on white) carry a dark glyph, as in the game. */
    private static int glyphOn(int color) {
        int r = color >> 16 & 0xFF, g = color >> 8 & 0xFF, b = color & 0xFF;
        return 0.299 * r + 0.587 * g + 0.114 * b > 170 ? 0xFF1C2430 : 0xFFFFFFFF;
    }

    /** The kind's badge: a circle, Danger a triangle, Loot a diamond, white-rimmed with its glyph. */
    static void badge(Paint p, float cx, float cy, float r, String kind, int color) {
        int fill = color | 0xFF000000;
        p.shadow(cx - r, cy - r + 1, r * 2, r * 2, r, Style.Elevation.CARD);
        switch (kind) {
            case "danger" -> {
                float rim = r + 3.0F;
                p.triangle(cx, cy - rim * 1.05F, cx + rim * 1.08F, cy + rim * 0.8F, cx - rim * 1.08F, cy + rim * 0.8F, 0xFFFFFFFF);
                p.triangle(cx, cy - r * 1.02F, cx + r * 1.05F, cy + r * 0.78F, cx - r * 1.05F, cy + r * 0.78F, fill);
            }
            case "loot" -> {
                float rim = r + 2.5F;
                p.polygon(new float[]{cx, cx + rim, cx, cx - rim}, new float[]{cy - rim, cy, cy + rim, cy}, 4, 0xFFFFFFFF);
                p.polygon(new float[]{cx, cx + r, cx, cx - r}, new float[]{cy - r, cy, cy + r, cy}, 4, fill);
            }
            default -> {
                p.circle(cx, cy, r + 2.0F, 0xFFFFFFFF);
                p.circle(cx, cy, r, fill);
            }
        }
        float size = r * ("danger".equals(kind) || "loot".equals(kind) ? 0.95F : 1.1F);
        float dy = "danger".equals(kind) ? r * 0.15F : 0;
        p.icon(icon(kind), cx - size / 2, cy - size / 2 + dy, size, glyphOn(fill), 2.4F);
    }

    // ------------------------------------------------------------------------------------------------ the map

    /**
     * Draws the live pings on the map. Returns false, drawing nothing, for a feed with plain pings: the map then draws
     * them as it always has.
     */
    static boolean draw(AtlasScreen screen, MapPane map, Paint p) {
        AtlasPartyFeed feed = feed();
        if (feed == null) {
            return false;
        }
        List<AtlasPartyFeed.LivePing> live = feed.livePings();
        if (live.isEmpty()) {
            return false;
        }
        long now = System.currentTimeMillis();
        for (AtlasPartyFeed.LivePing ping : live) {
            AtlasPartyFeed.Ping at = ping.ping();
            if ("omw".equals(ping.kind()) || !at.dimension().equals(screen.dim)) {
                continue;
            }
            float cx = map.sx(at.pos().getX() + 0.5);
            float cy = map.sy(at.pos().getZ() + 0.5);
            float fade = Math.min(1, Math.max(0, (at.expiresAtMillis() - now) / 1000.0F));
            p.push();
            p.alpha(fade);
            float t = ((now - at.atMillis()) % 2200L) / 2200.0F;
            float eased = 1 - (1 - t) * (1 - t);
            p.ring(cx, cy, BADGE + 4 + 22 * eased, 2, Ui6Color.withAlpha(ping.color(), 0.55F * (1 - t)));
            p.circle(cx, cy, BADGE + 10, Ui6Color.withAlpha(ping.color(), 0.12F));
            badge(p, cx, cy, BADGE, ping.kind(), ping.color());
            if (!at.id().equals(open)) {
                label(screen, p, ping, cx + BADGE + 9, cy);
            }
            p.pop();
            UUID id = at.id();
            screen.hits.add("ping:" + id, cx - BADGE - 3, cy - BADGE - 3, BADGE * 2 + 6, BADGE * 2 + 6)
                    .click(() -> open = id).rightClick((a, b) -> open = id);
        }
        return true;
    }

    /** "Danger · Zombie  38 m" with the sender's head, right of the badge. */
    private static void label(AtlasScreen screen, Paint p, AtlasPartyFeed.LivePing ping, float x, float cy) {
        AtlasPartyFeed.Ping at = ping.ping();
        Double distance = screen.distanceTo(at.pos(), at.dimension());
        String meters = distance == null ? "" : AtlasScreen.meters(distance);
        float tw = p.textWidth(ping.title(), 12.5F, Paint.Weight.MEDIUM);
        float mw = meters.isEmpty() ? 0 : p.textWidth(meters, 12, Paint.Weight.LIGHT) + 5;
        float w = 6 + 16 + 6 + tw + mw + 10;
        p.shadow(x, cy - 11, w, 22, 11, Style.Elevation.CARD);
        p.round(x, cy - 11, w, 22, 11, Style.card(0.95F));
        int px = Math.round(16 * p.pixels());
        p.sprite(Icons.head(ping.face(), ping.color() | 0xFF000000, px, who(at)), x + 4, cy - 8, 1);
        p.mid(ping.title(), x + 28, cy, 12.5F, Style.ink(), Paint.Weight.MEDIUM);
        if (!meters.isEmpty()) {
            p.mid(meters, x + 28 + tw + 5, cy + 0.5F, 12, Style.ink3(), Paint.Weight.LIGHT);
        }
    }

    /** "{who}", or "You" for the player's own. */
    private static String who(AtlasPartyFeed.Ping ping) {
        return ping.by() == null ? JelloText.t("orbit.ping.you", "You") : ping.byName();
    }

    private static String left(AtlasPartyFeed.Ping ping, long now) {
        long seconds = Math.max(0, (ping.expiresAtMillis() - now + 999) / 1000);
        return JelloText.t("orbit.ping.atlas.left", "{0} s left", seconds);
    }

    // ------------------------------------------------------------------------------------------------ the card

    /** The open ping's card, beside its badge: the screen draws it over the views, under its menus. */
    static void card(AtlasScreen screen, Paint p) {
        UUID id = open;
        AtlasPartyFeed feed = feed();
        AtlasPartyFeed.LivePing ping = id == null || feed == null ? null : find(feed, id);
        if (ping == null || !ping.ping().dimension().equals(screen.dim)) {
            open = null;
            return;
        }
        AtlasPartyFeed.Ping at = ping.ping();
        boolean mine = at.by() == null;
        List<Object[]> items = new ArrayList<>();
        if (!mine) {
            items.add(new Object[]{"ping.omw", ping.meOnTheWay()
                    ? JelloText.t("orbit.ping.atlas.omw_back", "Take back On my way")
                    : JelloText.t("orbit.ping.kind.omw", "On my way"), (Runnable) () -> feed.onMyWay(id), !ping.meOnTheWay()});
        }
        items.add(new Object[]{"copy", JelloText.t("orbit.ping.atlas.copy", "Copy coordinates"),
                (Runnable) () -> screen.copyCoords(at.pos()), false});
        if (mine) {
            items.add(new Object[]{"close", JelloText.t("orbit.ping.atlas.take_back", "Take back"),
                    (Runnable) () -> feed.undoPing(id), false});
        }

        float cx = screen.map.sx(at.pos().getX() + 0.5);
        float cy = screen.map.sy(at.pos().getZ() + 0.5);
        float h = 44 + items.size() * ITEM + 6;
        float x = Math.min(cx + BADGE + 14, p.width - CARD_W - 8);
        float y = Math.max(8, Math.min(cy - 18, p.height - h - 8));

        screen.hits.block("ping-card-scrim", 0, 0, p.width, p.height).click(() -> open = null)
                .rightClick((a, b) -> open = null);
        screen.hits.block("ping-card", x, y, CARD_W, h);
        p.shadow(x, y, CARD_W, h, 12, Style.Elevation.POPOVER);
        p.round(x, y, CARD_W, h, 12, Style.card(0.97F));
        badge(p, x + 20, y + 22, 9, ping.kind(), ping.color());
        String title = ping.label() + " · " + who(at);
        p.mid(p.fit(title, 13, Paint.Weight.MEDIUM, CARD_W - 50), x + 38, y + 16, 13, Style.ink(), Paint.Weight.MEDIUM);
        Double distance = screen.distanceTo(at.pos(), at.dimension());
        String sub = (distance == null ? "" : AtlasScreen.meters(distance) + " · ") + left(at, System.currentTimeMillis());
        p.mid(sub, x + 38, y + 31, 11, Style.ink3(), Paint.Weight.LIGHT);
        p.rect(x, y + 42, CARD_W, 1, Style.divider());

        float row = y + 46;
        for (Object[] item : items) {
            String label = (String) item[1];
            boolean primary = (Boolean) item[3];
            String hit = "ping-card:" + label;
            boolean hover = screen.hits.hover(hit);
            if (primary) {
                p.round(x + 5, row, CARD_W - 10, ITEM, 8, hover ? Ui6Color.lerp(Style.accent(), 0xFFFFFFFF, 0.1F) : Style.accent());
            } else if (hover) {
                p.round(x + 5, row, CARD_W - 10, ITEM, 8, Style.wash(0.07F));
            }
            int color = primary ? Style.onAccent() : Style.ink();
            p.icon((String) item[0], x + 16, row + ITEM / 2 - 7, 14, color, 2);
            p.mid(label, x + 40, row + ITEM / 2, 13, color, primary ? Paint.Weight.MEDIUM : Paint.Weight.LIGHT);
            if (primary) {
                String chip = JelloText.t("orbit.ping.atlas.party", "Party");
                float cw = p.textWidth(chip, 10, Paint.Weight.MEDIUM) + 14;
                p.round(x + CARD_W - 14 - cw, row + 5, cw, 16, 8, Ui6Color.withAlpha(Style.onAccent(), 0.22F));
                p.mid(chip, x + CARD_W - 14 - cw / 2, row + ITEM / 2, 10, Style.onAccent(), Paint.Weight.MEDIUM,
                        Ui6Canvas.Align.CENTER);
            }
            Runnable action = (Runnable) item[2];
            screen.hits.add(hit, x + 5, row, CARD_W - 10, ITEM).click(() -> {
                open = null;
                action.run();
            });
            row += ITEM;
        }
    }

    private static AtlasPartyFeed.@Nullable LivePing find(AtlasPartyFeed feed, UUID id) {
        for (AtlasPartyFeed.LivePing ping : feed.livePings()) {
            if (ping.ping().id().equals(id)) {
                return ping;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ the side

    /** What the member row says the member is doing with pings, or their status. */
    static String doing(AtlasPartyFeed feed, AtlasPartyFeed.Member member) {
        List<AtlasPartyFeed.LivePing> live = feed.livePings();
        if (live.isEmpty()) {
            boolean pinged = feed.pings().stream().anyMatch(ping -> member.id().equals(ping.by()));
            return pinged ? JelloText.t("atlas.pings.pingedMap", "pinged the map") : member.status();
        }
        AtlasPartyFeed.LivePing newest = null;
        for (AtlasPartyFeed.LivePing ping : live) {
            if (!member.id().equals(ping.ping().by()) || "omw".equals(ping.kind())) {
                continue;
            }
            if ("help".equals(ping.kind())) {
                return JelloText.t("orbit.ping.atlas.needs_help", "needs help");
            }
            if (newest == null || ping.ping().atMillis() > newest.ping().atMillis()) {
                newest = ping;
            }
        }
        for (AtlasPartyFeed.LivePing ping : live) {
            if (ping.onTheWay().contains(member.id())) {
                return ping.ping().by() == null ? JelloText.t("orbit.ping.atlas.going_yours", "on the way to your ping")
                        : JelloText.t("orbit.ping.atlas.going", "on the way to {0}'s ping", ping.ping().byName());
            }
        }
        return newest != null ? JelloText.t("orbit.ping.atlas.pinged", "pinged {0}", newest.label()) : member.status();
    }

    private static List<AtlasPartyFeed.LivePing> listed(AtlasPartyFeed feed) {
        return feed.livePings().stream().filter(ping -> !"omw".equals(ping.kind())).toList();
    }

    /** The height the live list takes in the side's scrolling list. */
    static float height(AtlasPartyFeed feed) {
        int n = listed(feed).size();
        return n == 0 ? 0 : 34 + n * ROW;
    }

    /** "LIVE PINGS · 4" with Clear mine, and a row per ping, from {@code y}. Returns the y after it. */
    static float list(AtlasScreen screen, Paint p, AtlasPartyFeed feed, List<AtlasPartyFeed.Member> members, float x, float y,
                      float w, float top, float height, DoubleConsumer scroll) {
        List<AtlasPartyFeed.LivePing> rows = listed(feed);
        if (rows.isEmpty()) {
            return y;
        }
        screen.widgets.section(p, JelloText.t("orbit.ping.atlas.live", "Live pings · {0}", rows.size()), x + 20, y + 18);
        if (rows.stream().anyMatch(ping -> ping.ping().by() == null)) {
            String clear = JelloText.t("orbit.ping.atlas.clear_mine", "Clear mine");
            float cw = p.textWidth(clear, 12.5F, Paint.Weight.MEDIUM);
            boolean hover = screen.hits.hover("pings-clear");
            p.mid(clear, x + w - 20, y + 18, 12.5F, hover ? Style.accent() : Style.accentText(), Paint.Weight.MEDIUM,
                    Ui6Canvas.Align.RIGHT);
            screen.hits.add("pings-clear", x + w - 24 - cw, y + 8, cw + 8, 20).click(feed::clearMine).scroll(scroll);
        }
        float at = y + 34;
        long now = System.currentTimeMillis();
        for (AtlasPartyFeed.LivePing ping : rows) {
            row(screen, p, members, ping, x, at, w, top, height, now, scroll);
            at += ROW;
        }
        return at;
    }

    private static void row(AtlasScreen screen, Paint p, List<AtlasPartyFeed.Member> members, AtlasPartyFeed.LivePing ping,
                            float x, float y, float w, float top, float height, long now, DoubleConsumer scroll) {
        AtlasPartyFeed.Ping at = ping.ping();
        String id = "pings-row:" + at.id();
        SideParts.rowBackground(screen, p, id, x, y, w, ROW, at.id().equals(open));
        badge(p, x + 33, y + ROW / 2, 10, ping.kind(), ping.color());
        String title = ping.title();
        if (!at.dimension().equals(screen.playerDim())) {
            title = ping.label() + " · " + JelloText.t("orbit.ping.where.in", "in the {0}", DimensionMath.displayName(at.dimension()));
        }
        float tx = x + 56;
        float tw = p.textWidth(title, 14, Paint.Weight.MEDIUM);
        p.mid(p.fit(title, 14, Paint.Weight.MEDIUM, w - 150), tx, y + 14, 14, Style.ink(), Paint.Weight.MEDIUM);
        List<AtlasPartyFeed.Member> going = members.stream().filter(m -> ping.onTheWay().contains(m.id())).toList();
        if ((!going.isEmpty() || ping.meOnTheWay()) && tw < w - 230) {
            float hx = tx + tw + 5;
            for (int i = 0; i < Math.min(3, going.size()); i++) {
                AtlasPartyFeed.Member member = going.get(i);
                int px = Math.round(14 * p.pixels());
                p.sprite(Icons.head(member.face(), Style.card(), px, member.name()), hx, y + 7, 1);
                hx += 11;
            }
            String text = going.isEmpty() ? JelloText.t("orbit.ping.atlas.you_going", "you're on the way")
                    : JelloText.t("orbit.ping.atlas.on_the_way", "on the way");
            p.mid(text, hx + (going.isEmpty() ? 0 : 5), y + 14, 11.5F, Style.successText(), Paint.Weight.MEDIUM);
        }
        p.mid(who(at) + " · " + left(at, now), tx, y + 30, 11.5F, Style.ink3(), Paint.Weight.LIGHT);
        Double distance = screen.distanceTo(at.pos(), at.dimension());
        boolean here = at.dimension().equals(screen.playerDim());
        p.mid(here && distance != null ? AtlasScreen.meters(distance) : "—", x + w - 20, y + ROW / 2, 13, Style.ink2(),
                Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
        float from = Math.max(y, top);
        float tall = Math.max(0, Math.min(y + ROW, top + height) - from);
        UUID ping0 = at.id();
        BlockPos pos = at.pos();
        screen.hits.add(id, x, from, w, tall).click(() -> {
            screen.showDimension(at.dimension());
            screen.camera.center(pos.getX() + 0.5, pos.getZ() + 0.5);
            open = ping0;
        }).scroll(scroll);
    }

    // ------------------------------------------------------------------------------------------------ the bar

    /**
     * The bottom bar of the Party map, its right edge at {@code right}: how to ping, the kind chips and Ping here.
     *
     */
    static void bar(AtlasScreen screen, Paint p, float right, float y, AtlasPartyFeed feed, Runnable pingHere) {
        String key = feed.pingKey();
        String first = JelloText.t("orbit.ping.atlas.hint", "Right-click the map to ping.");
        String second = key == null ? JelloText.t("orbit.ping.atlas.hint_kind", "Pick a kind first.")
                : JelloText.t("orbit.ping.atlas.hint_key", "Pick a kind first, or press {0} in the game.", key);
        float tw = Math.max(p.textWidth(first, 12.5F, Paint.Weight.LIGHT), p.textWidth(second, 12.5F, Paint.Weight.LIGHT));
        float chips = KINDS.length * 26;
        float w = 19 + tw + 24 + chips + 12 + 121 + 6;
        float x = right - w;
        screen.hits.block("party-card", x, y, w, 46);
        screen.widgets.pill(p, x, y, w, 46);
        p.mid(first, x + 19, y + 15, 12.5F, Style.ink(), Paint.Weight.LIGHT);
        p.mid(second, x + 19, y + 31, 12.5F, Style.ink2(), Paint.Weight.LIGHT);
        float cx = x + 19 + tw + 24 + 13;
        for (String each : KINDS) {
            String hit = "ping-kind:" + each;
            boolean on = each.equals(kind);
            if (on) {
                p.ring(cx, y + 23, 12.5F, 2, Style.accent());
            } else if (screen.hits.hover(hit)) {
                p.circle(cx, y + 23, 12.5F, Style.wash(0.08F));
            }
            badge(p, cx, y + 23, 7.5F, each, feed.pingColor());
            screen.hits.add(hit, cx - 13, y + 10, 26, 26).click(() -> kind = each);
            cx += 26;
        }
        screen.widgets.tinted(p, "party-ping", x + w - 127, y + 6, 121, 34, "ping",
                JelloText.t("orbit.ping.atlas.ping_here", "Ping here"), Style.accent(), Style.onAccent(), pingHere);
    }
}
