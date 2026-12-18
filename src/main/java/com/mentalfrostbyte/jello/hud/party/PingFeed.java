package com.mentalfrostbyte.jello.hud.party;

import com.mentalfrostbyte.compat.HudCompat;
import com.mentalfrostbyte.jello.atlas.hud.gfx.PingBadge;
import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.ping.PingBook;
import com.mentalfrostbyte.jello.network.ping.PingColors;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.network.ping.PingOptions;
import com.mentalfrostbyte.jello.network.ping.PingText;
import com.mentalfrostbyte.jello.network.ping.Pings;
import com.mentalfrostbyte.jello.network.ui.Avatars;
import com.mentalfrostbyte.jello.network.ui.NetStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * The ping feed (board 06), in the Jello 5 HUD look: the last four pings, newest first, each fading after 6 s, every
 * ping also as text. Its own HUD element, under the party list in the left column, movable in the HUD editor.
 */
public final class PingFeed implements HudColumn.Member {
    public static final String ID = "network.pings";
    private static final float WIDTH = 252.0F;
    private static final float HEADER = 28.0F;
    private static final float ROW = 40.0F;
    /** The "Z on it: On my way" line under the newest party ping. */
    private static final float HINT = 17.0F;
    private static final float BOTTOM = 5.0F;
    private static final float FADE_MILLIS = 600.0F;
    private static final float PLACEHOLDER_H = 72.0F;

    /** When the feed last drew, so edge arrows can keep clear of it. */
    private static long drawnAt;

    private PingFeed() {
    }

    /** True while the feed is on screen. */
    public static boolean shownNow() {
        return System.currentTimeMillis() - drawnAt < 500L;
    }

    public static void register() {
        PingFeed element = new PingFeed();
        HudRegistry.register(element);
        HudCompat.addLast(Identifier.fromNamespaceAndPath("sigma", "ping_feed"), element::extract);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return JelloText.t("orbit.ping.feed.name", "Ping feed");
    }

    @Override
    public boolean hideInDebug() {
        return true;
    }

    private static boolean editing() {
        return Minecraft.getInstance().gui.screen() instanceof Ui6HudEditorScreen;
    }

    private static List<PingBook.Arrival> rows() {
        if (!Pings.showing() || !PingOptions.feed()) {
            return List.of();
        }
        boolean party = PingOptions.partyPings();
        NetworkClient client = NetworkClient.get();
        boolean allowed = client.positionAllowedHere();
        return client.pingBook().feed(System.currentTimeMillis()).stream()
                .filter(a -> a.ping().local() || client.isMe(a.ping().from()) || party && allowed)
                .toList();
    }

    @Override
    public boolean isVisible() {
        return Pings.showing() && PingOptions.feed() && (!rows().isEmpty() || editing());
    }

    private static boolean hinted(List<PingBook.Arrival> rows) {
        if (rows.isEmpty() || Pings.keyLabel().isEmpty()) {
            return false;
        }
        PartyPing newest = rows.getFirst().ping();
        return !newest.local() && !NetworkClient.get().isMe(newest.from()) && newest.kind() != PingKind.OMW
                && PingText.where(newest).isEmpty();
    }

    private static float height(List<PingBook.Arrival> rows) {
        return rows.isEmpty() ? PLACEHOLDER_H : HEADER + ROW * rows.size() + (hinted(rows) ? HINT : 0.0F) + BOTTOM;
    }

    @Override
    public Size size() {
        float s = NetStyle.BOARD;
        return new Size(Math.round(WIDTH * s), Math.round(height(rows()) * s));
    }

    @Override
    public void render(float partialTicks) {
    }

    private void extract(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        HudLayout layout = HudLayoutStore.get(this);
        Minecraft mc = Minecraft.getInstance();
        boolean editing = editing();
        List<PingBook.Arrival> rows = rows();
        if (mc.player == null || mc.level == null || rows.isEmpty() && !editing || !Pings.showing() || !PingOptions.feed()
                || !layout.shown() && !editing || HudState.isHudHidden() || HudState.isDebugOpen()) {
            return;
        }

        Size size = size();
        float s = NetStyle.BOARD;
        float x = layout.resolveX(HudState.width(), size.width()) / s;
        float y = layout.resolveY(HudState.height(), size.height()) / s;
        try (Ui6Canvas c = new Ui6Canvas(graphics, NetStyle.hudDensity())) {
            if (!c.isEnabled()) {
                return;
            }
            c.push();
            c.scaleAbout(layout.scale(), x, y);
            if (!layout.shown()) {
                c.opacity(0.45F);
            }
            if (rows.isEmpty()) {
                placeholder(c, x, y);
            } else {
                draw(c, rows, x, y);
                if (layout.shown()) {
                    drawnAt = System.currentTimeMillis();
                }
            }
            c.pop();
        }
    }

    private static void placeholder(Ui6Canvas c, float x, float y) {
        c.rect(x, y, WIDTH, PLACEHOLDER_H, 0x8C121212);
        NetStyle.line(c, NetStyle.medium(), JelloText.t("orbit.ping.feed.name", "Ping feed"), x + 12.0F, y + 22.0F, 13.0F,
                NetStyle.onDark(0.92F));
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.ping.feed.empty", "Party pings show here for 6 s."),
                x + 12.0F, y + 46.0F, 12.0F, NetStyle.onDark(0.7F));
    }

    private static void draw(Ui6Canvas c, List<PingBook.Arrival> rows, float x, float y) {
        long now = System.currentTimeMillis();
        boolean hint = hinted(rows);
        float h = height(rows);
        // the Jello 5 HUD: a flat dark panel, no glass
        c.rect(x, y, WIDTH, h, 0x8C121212);
        NetStyle.line(c, NetStyle.medium(), JelloText.t("orbit.ping.feed.title", "PINGS"), x + 12.0F, y + HEADER / 2.0F + 1.0F,
                13.0F, NetStyle.onDark(0.9F));
        float top = y + HEADER;
        for (int i = 0; i < rows.size(); i++) {
            PingBook.Arrival arrival = rows.get(i);
            float alpha = Math.max(0.0F, Math.min(1.0F, (PingBook.FEED_MILLIS - (now - arrival.at())) / FADE_MILLIS));
            c.push();
            c.opacity(alpha);
            row(c, arrival.ping(), x, top);
            if (i == 0 && hint) {
                hint(c, x + 46.0F, top + ROW + 1.0F);
            }
            c.pop();
            top += ROW + (i == 0 && hint ? HINT : 0.0F);
        }
    }

    private static void row(Ui6Canvas c, PartyPing ping, float x, float y) {
        boolean mine = ping.local() || NetworkClient.get().isMe(ping.from());
        float head = 26.0F;
        Avatars.draw(c, ping.from(), x + 12.0F, y + 7.0F, head, 3.0F, mine ? 0xC0FFFFFF : -1);
        String name = NetStyle.medium().fit(Pings.nameOf(ping.from()), NetStyle.size(13.0F), WIDTH - 46.0F - 70.0F);
        NetStyle.line(c, NetStyle.medium(), name, x + 46.0F, y + 13.0F, 13.0F, NetStyle.onDark(mine ? 0.8F : 1.0F));

        String where = PingText.where(ping);
        String title = where.isEmpty() ? PingText.title(ping) : ping.kind().label() + " · " + where;
        int color = PingColors.of(ping.from());
        PingBadge.draw(c, x + 52.0F, y + 29.0F, 11.0F, ping.kind(), color, 1.0F);
        String fitted = NetStyle.body().fit(title, NetStyle.size(12.0F), WIDTH - 62.0F - 14.0F);
        NetStyle.line(c, NetStyle.body(), fitted, x + 62.0F, y + 29.0F, 12.0F, NetStyle.onDark(mine ? 0.65F : 0.82F));

        double distance = PingText.distance(ping);
        if (distance >= 0) {
            NetStyle.line(c, NetStyle.medium(), PingText.distance(distance, ping.far()), x + WIDTH - 12.0F, y + 20.0F, 13.0F,
                    NetStyle.onDark(0.95F), Ui6Canvas.Align.RIGHT);
        }
    }

    /** "[Z] on it: On my way". */
    private static void hint(Ui6Canvas c, float x, float centre) {
        String key = Pings.keyLabel();
        float size = 13.0F;
        float w = Math.max(size, NetStyle.width(c, NetStyle.medium(), key, 10.0F) + 6.0F);
        c.roundRect(x, centre - size / 2.0F - 1.0F, w, size, 2.0F, 0x00000000, 1.0F, NetStyle.onDark(0.55F));
        NetStyle.line(c, NetStyle.medium(), key, x + w / 2.0F, centre - 1.0F, 10.0F, NetStyle.onDark(0.9F),
                Ui6Canvas.Align.CENTER);
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.ping.feed.hint", "on it: On my way"), x + w + 6.0F, centre - 1.0F,
                11.0F, NetStyle.onDark(0.7F));
    }

    /** For the toast: where a ping the world cannot show is. */
    public static String where(PartyPing ping) {
        String where = PingText.where(ping);
        String place = where.isEmpty() ? "" : where.substring(0, 1).toUpperCase() + where.substring(1);
        String what = PingText.what(ping);
        return what == null ? place : place.isEmpty() ? what : what + " · " + place;
    }
}
