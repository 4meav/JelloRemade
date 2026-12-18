package com.mentalfrostbyte.jello.hud.party;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.module.impl.gui.jello.InfoHudPlayerModel;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.Member;
import com.mentalfrostbyte.jello.network.NetModels.Party;
import com.mentalfrostbyte.jello.network.NetModels.Position;
import com.mentalfrostbyte.jello.network.NetModels.ServerRef;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.NetworkPartyFeed;
import com.mentalfrostbyte.jello.network.ui.Avatars;
import com.mentalfrostbyte.jello.network.ui.Describe;
import com.mentalfrostbyte.jello.network.ui.NetIcons;
import com.mentalfrostbyte.jello.network.ui.NetStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import com.mentalfrostbyte.compat.HudCompat;

/**
 * The party list (boards "Party list HUD": MainJ6, MainJ5, Rows, Sizes, Empty, LegitAsk): who is in the party, the leader's
 * crown, and for each other member where they are: the way and distance, "In view" while their in-world tag is on screen,
 * another dimension or server, Away (their shared position has not moved for 5 minutes), "Position not shared", Offline.
 * Expanded (two lines a member, under a header) or Compact (one line, no header), and Compact by itself above five
 * members. In Jello Legit on a server not allowed yet it lists names and online or away only, over "Positions off on this
 * server". It takes a place in the HUD's left column (under MiniMap 2 or TabGUI); where the column has no room it sits
 * beside it. The options card opens by right-click in the HUD editor and from Orbit > Party.
 */
public final class PartyHud implements HudColumn.Member {
    public static final String ID = "network.party";
    private static final float WIDTH = 252.0F;
    private static final float COMPACT_WIDTH = 190.0F;
    /** Expanded: the header's band, a row, and what is left under the last row. */
    private static final float HEADER = 26.0F;
    private static final float ROW = 44.0F;
    private static final float BOTTOM = 7.0F;
    /** Compact: a row and the padding above and under the rows. */
    private static final float COMPACT_ROW = 28.0F;
    private static final float COMPACT_PAD = 4.0F;
    /** Legit's "Positions off on this server" line, with its divider. */
    private static final float FOOTER = 35.0F;
    private static final float PLACEHOLDER_H = 80.0F;
    /** Above this many members the list is Compact whatever the option says. */
    private static final int AUTO_COMPACT = 5;
    /** The place beside the column: right of TabGUI's lists and the player model's box, under the compass. */
    private static final int BESIDE_X = 400;
    private static final int BESIDE_Y = 106; // below the compass strip, which ends at 104 on 1080p
    /** What the bottom-left music player card takes. */
    private static final int MUSIC_CARD = 115;

    private static @Nullable PartyHud instance;
    private final Ui6Anim anim = new Ui6Anim();
    /** When the list last drew, so the compass knows to leave party heads to it. */
    private long drawnAt;

    private PartyHud() {
    }

    public static void register() {
        PartyHud element = new PartyHud();
        instance = element;
        HudRegistry.register(element);
        HudCompat.addLast(Identifier.fromNamespaceAndPath("sigma", "party_hud"), element::extract);
    }

    /**
     * Jello Orbit turned on or off ({@code BuiltInFeature.ORBIT}): the party list joins or leaves the HUD editor. Its
     * place and size stay saved under its id.
     */
    public static void setAvailable(boolean available) {
        PartyHud element = instance;
        if (element == null) {
            return;
        }
        if (available) {
            HudRegistry.register(element);
        } else {
            HudRegistry.unregister(ID);
        }
    }

    /** True while the list is on screen, so the compass strip can leave the party's heads out. */
    public static boolean shownNow() {
        PartyHud hud = instance;
        return hud != null && System.currentTimeMillis() - hud.drawnAt < 500L;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return JelloText.t("hud.party.title", "Party list");
    }

    /** In Jello Legit the list starts hidden; the HUD editor shows it. */
    @Override
    public boolean defaultShown() {
        return !NetworkClient.legit();
    }

    @Override
    public int defaultOffsetX() {
        return fitsColumn() ? HudColumn.Member.super.defaultOffsetX() : BESIDE_X;
    }

    @Override
    public int defaultOffsetY() {
        return fitsColumn() ? HudColumn.Member.super.defaultOffsetY() : BESIDE_Y;
    }

    private boolean fitsColumn() {
        if (HudColumn.Member.super.defaultOffsetX() != HudColumn.X) {
            return false; // the column wrapped, to where TabGUI opens its lists
        }

        int bottom = HudState.height() - MUSIC_CARD;
        SigmaHudElement model = HudRegistry.get(InfoHudPlayerModel.ID);
        if (model != null && model.isVisible() && HudLayoutStore.getOverride(InfoHudPlayerModel.ID) == null) {
            bottom = HudState.height() - model.defaultOffsetY() - model.size().height() - HudColumn.GAP;
        }

        return HudColumn.Member.super.defaultOffsetY() + size().height() <= bottom;
    }

    @Override
    public boolean hideInDebug() {
        return true;
    }

    @Override
    public boolean openOptions() {
        PartyListOptionsScreen.open(Minecraft.getInstance().gui.screen());
        return true;
    }

    private static @Nullable Party party() {
        NetworkClient client = NetworkClient.get();
        return NetworkEntry.active() && client.me() != null ? client.party() : null;
    }

    private static boolean editing() {
        return Minecraft.getInstance().gui.screen() instanceof Ui6HudEditorScreen;
    }

    @Override
    public boolean isVisible() {
        return party() != null || editing();
    }

    // ------------------------------------------------------------------------------------------------ what a row says

    /** What a member's row shows, from the most to the least known. */
    enum Kind {
        HERE, IN_VIEW, AWAY, OTHER_DIMENSION, OTHER_SERVER, NOT_SHARED, OFFLINE,
        /** Jello Legit, server not allowed: online or away only. */
        ONLINE_ONLY
    }

    record Row(Member member, Kind kind, @Nullable Double distance, @Nullable String dimension, @Nullable String server,
               int awayMinutes) {
        boolean isAway() {
            return this.awayMinutes >= 0;
        }
    }

    private static List<Row> rows(Party party) {
        NetworkClient client = NetworkClient.get();
        boolean legitOff = client.legitPositionsOff();
        boolean allowed = client.positionAllowedHere();
        Set<java.util.UUID> inView = PartySource.onScreen();
        Minecraft mc = Minecraft.getInstance();
        String here = mc.level == null ? "" : mc.level.dimension().identifier().toString();
        List<Row> out = new ArrayList<>();
        for (Member member : party.members()) {
            if (client.isMe(member.uuid())) {
                continue;
            }

            int away = member.online() ? client.awayMinutes(member.uuid()) : -1;
            if (!member.online()) {
                out.add(new Row(member, Kind.OFFLINE, null, null, null, -1));
                continue;
            }

            if (legitOff) {
                out.add(new Row(member, Kind.ONLINE_ONLY, null, null, null, away));
                continue;
            }

            Position position = client.positionOf(member.uuid());
            // Where maps are banned only someone in plain sight has a place, as on the Atlas.
            Double distance = allowed || NetworkPartyFeed.marks(member.uuid()) ? client.distanceTo(member.uuid()) : null;
            if (distance != null) {
                Kind kind = inView.contains(member.uuid()) ? Kind.IN_VIEW : away >= 0 ? Kind.AWAY : Kind.HERE;
                out.add(new Row(member, kind, distance, here, null, away));
            } else if (allowed && position != null && !client.sameWorld(position.server())) {
                out.add(new Row(member, Kind.OTHER_SERVER, null, null, serverName(client, member, position), away));
            } else if (allowed && position != null && !position.dimension().equals(here)) {
                out.add(new Row(member, Kind.OTHER_DIMENSION, null, position.dimension(), null, away));
            } else {
                out.add(new Row(member, Kind.NOT_SHARED, null, null, null, -1));
            }
        }

        if (!PartyListOptions.awayAndOffline()) {
            out.removeIf(row -> row.kind() == Kind.OFFLINE || row.isAway() && row.kind() != Kind.IN_VIEW);
        }

        if (PartyListOptions.nearestFirst()) {
            out.sort(Comparator.comparingInt((Row row) -> rank(row.kind()))
                    .thenComparingDouble(row -> row.distance() == null ? 0.0 : row.distance()));
        }

        return out;
    }

    private static int rank(Kind kind) {
        return switch (kind) {
            case HERE, IN_VIEW, AWAY, ONLINE_ONLY -> 0;
            case OTHER_DIMENSION -> 1;
            case OTHER_SERVER -> 2;
            case NOT_SHARED -> 3;
            case OFFLINE -> 4;
        };
    }

    /** The server's name as friends see it, else the party's, else the address. */
    private static String serverName(NetworkClient client, Member member, Position position) {
        Friend friend = client.friend(member.uuid());
        ServerRef server = friend == null ? null : friend.presence().server();
        if (server != null && !server.name().isEmpty()) {
            return server.name();
        }

        Party party = client.party();
        if (party != null && party.server() != null && party.server().address().equalsIgnoreCase(position.server())) {
            return party.server().name();
        }

        return position.server();
    }

    private static String dimensionWord(String id) {
        String name = Describe.dimension(id);
        return name.startsWith("The ") ? name.substring(4) : name;
    }

    // ------------------------------------------------------------------------------------------------ size

    private static boolean compact(Party party, boolean legitOff) {
        return legitOff || PartyListOptions.compact() || party.members().size() > AUTO_COMPACT;
    }

    private static float width(boolean compact) {
        return compact ? COMPACT_WIDTH : WIDTH;
    }

    private static float height(List<Row> rows, boolean compact, boolean legitOff) {
        if (rows.isEmpty()) {
            return HEADER + ROW + BOTTOM;
        }

        if (compact) {
            return COMPACT_PAD * 2.0F + COMPACT_ROW * rows.size() + (legitOff ? FOOTER - COMPACT_PAD : 0.0F);
        }

        return HEADER + ROW * rows.size() + BOTTOM;
    }

    @Override
    public Size size() {
        float s = NetStyle.BOARD; // window pixels, as the old HUD around it
        Party party = party();
        if (party == null) {
            return new Size(Math.round(WIDTH * s), Math.round(PLACEHOLDER_H * s));
        }

        boolean legitOff = NetworkClient.get().legitPositionsOff();
        List<Row> rows = rows(party);
        boolean compact = compact(party, legitOff);
        return new Size(Math.round((rows.isEmpty() ? WIDTH : width(compact)) * s),
                Math.round(height(rows, compact, legitOff) * s));
    }

    /** Sigma's HUD pass only reserves the place; {@link #extract} draws. */
    @Override
    public void render(float partialTicks) {
    }

    private void extract(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        HudLayout layout = HudLayoutStore.get(this);
        Minecraft mc = Minecraft.getInstance();
        Party party = party();
        boolean editing = editing();
        if (mc.player == null || mc.level == null || party == null && !editing
                || !layout.shown() && !editing || HudState.isHudHidden() || HudState.isDebugOpen()) {
            return;
        }

        Size size = size();
        float s = NetStyle.BOARD;
        float x = layout.resolveX(HudState.width(), size.width()) / s;
        float y = layout.resolveY(HudState.height(), size.height()) / s;
        try (Ui6Canvas c = new Ui6Canvas(graphics, NetStyle.hudDensity())) {
            if (c.isEnabled()) {
                c.push();
                c.scaleAbout(layout.scale(), x, y);
                if (!layout.shown()) {
                    c.opacity(0.45F);
                }

                if (party == null) {
                    placeholder(c, x, y);
                } else {
                    draw(c, party, x, y);
                    if (layout.shown()) {
                        this.drawnAt = System.currentTimeMillis();
                    }
                }

                c.pop();
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** The HUD editor with no party: a dashed box that says what goes there. */
    private static void placeholder(Ui6Canvas c, float x, float y) {
        c.roundRect(x, y, WIDTH, PLACEHOLDER_H, NetStyle.toastRadius() * 0.4F, NetStyle.darkTint(0.35F));
        int dash = NetStyle.onDark(0.55F);
        for (float at = x; at < x + WIDTH; at += 8.0F) {
            float w = Math.min(4.0F, x + WIDTH - at);
            c.rect(at, y, w, 1.0F, dash);
            c.rect(at, y + PLACEHOLDER_H - 1.0F, w, 1.0F, dash);
        }

        for (float at = y; at < y + PLACEHOLDER_H; at += 8.0F) {
            float h = Math.min(4.0F, y + PLACEHOLDER_H - at);
            c.rect(x, at, 1.0F, h, dash);
            c.rect(x + WIDTH - 1.0F, at, 1.0F, h, dash);
        }

        NetStyle.line(c, NetStyle.medium(), JelloText.t("hud.party.title", "Party list"), x + 14.0F, y + 26.0F, 14.0F, NetStyle.onDark(0.92F));
        List<String> lines = c.wrap(NetStyle.body(), JelloText.t("hud.party.placeholder", "Shows while you are in a party. Right-click for options."),
                NetStyle.size(12.0F), WIDTH - 28.0F, 2);
        for (int i = 0; i < lines.size(); i++) {
            NetStyle.line(c, NetStyle.body(), lines.get(i), x + 14.0F, y + 48.0F + i * 17.0F, 12.0F, NetStyle.onDark(0.78F));
        }
    }

    private void draw(Ui6Canvas c, Party party, float x, float y) {
        NetworkClient client = NetworkClient.get();
        boolean legitOff = client.legitPositionsOff();
        List<Row> rows = rows(party);
        boolean compact = !rows.isEmpty() && compact(party, legitOff);
        float w = rows.isEmpty() ? WIDTH : width(compact);
        float h = height(rows, compact, legitOff);
        c.glass(x, y, w, h, NetStyle.toastRadius(), NetStyle.darkGlass());
        if (!compact) {
            NetStyle.line(c, NetStyle.medium(), JelloText.t("hud.party.header", "PARTY · {0} OF 8", party.members().size()), x + 14.0F, y + 13.5F, 12.0F,
                    NetStyle.onDark(0.82F));
        }

        if (rows.isEmpty()) {
            alone(c, x, y + HEADER);
            return;
        }

        float top = compact ? y + COMPACT_PAD : y + HEADER;
        for (Row row : rows) {
            if (compact) {
                compactRow(c, party, row, x, top, w);
                top += COMPACT_ROW;
            } else {
                row(c, party, row, x, top);
                top += ROW;
            }
        }

        if (legitOff) {
            footer(c, x, top, w);
        }
    }

    /** A party of one: "Just you so far". */
    private static void alone(Ui6Canvas c, float x, float y) {
        float cx = x + 14.0F + 15.0F;
        float cy = y + ROW / 2.0F;
        c.circle(cx, cy, 15.0F, NetStyle.onDark(0.35F));
        c.circle(cx, cy, 14.0F, NetStyle.darkTint(0.9F));
        NetIcons.USER_PLUS.draw(c, cx - 7.5F, cy - 7.5F, 15.0F, NetStyle.onDark(0.85F));
        NetStyle.line(c, NetStyle.medium(), JelloText.t("hud.party.alone", "Just you so far"), x + 54.0F, y + 14.0F, 14.0F, NetStyle.onDark());
        String key = NetworkEntry.friendsKeyLabel();
        NetStyle.line(c, NetStyle.body(), key.isEmpty()
                ? JelloText.t("hud.party.inviteOrbit", "Invite friends from Orbit")
                : JelloText.t("hud.party.inviteKey", "Press {0} to invite friends", key),
                x + 54.0F, y + 31.0F, 12.0F, NetStyle.onDark(0.78F));
    }

    private void head(Ui6Canvas c, Row row, float x, float y, float size) {
        boolean offline = row.kind() == Kind.OFFLINE;
        Avatars.draw(c, row.member().uuid(), x, y, size, NetStyle.avatarRadius(size), offline ? 0x80B0B0B0 : -1);
        // the dot on the head's corner: green online, amber away, hollow offline
        float d = size * 0.3F;
        float cx = x + size - d * 0.25F;
        float cy = y + size - d * 0.25F;
        c.circle(cx, cy, d / 2.0F + 1.5F, NetStyle.darkTint(0.95F));
        if (offline) {
            c.circle(cx, cy, d / 2.0F, NetStyle.onDark(0.6F));
            c.circle(cx, cy, d / 2.0F - 1.5F, NetStyle.darkTint(1.0F));
        } else {
            c.circle(cx, cy, d / 2.0F, row.isAway() ? NetStyle.warning() : NetStyle.online());
        }
    }

    /** The name, and the crown after it on the leader's row; returns where the name ends. */
    private static float name(Ui6Canvas c, Party party, Row row, float x, float centerY, float maxWidth) {
        boolean offline = row.kind() == Kind.OFFLINE;
        String text = NetStyle.medium().fit(row.member().name(), NetStyle.size(14.0F), maxWidth);
        float width = NetStyle.line(c, NetStyle.medium(), text, x, centerY, 14.0F, NetStyle.onDark(offline ? 0.55F : 1.0F));
        if (row.member().uuid().equals(party.leader())) {
            NetIcons.CROWN.draw(c, x + width + 6.0F, centerY - 6.0F, 12.0F, NetStyle.warningBright(0.35F));
            width += 18.0F;
        }

        return x + width;
    }

    private void row(Ui6Canvas c, Party party, Row row, float x, float y) {
        head(c, row, x + 14.0F, y + 7.0F, 30.0F);
        name(c, party, row, x + 54.0F, y + 14.0F, 118.0F);
        String second = switch (row.kind()) {
            case HERE -> JelloText.t("hud.party.online", "Online");
            case IN_VIEW -> JelloText.t("hud.party.inView", "In view");
            case AWAY -> JelloText.t("hud.party.awayMinutes", "Away · {0} min", row.awayMinutes());
            case OTHER_DIMENSION -> JelloText.t("hud.party.inDimension", "In the {0}", dimensionWord(row.dimension()));
            case OTHER_SERVER -> JelloText.t("hud.party.onServer", "On {0}", row.server());
            case NOT_SHARED -> JelloText.t("hud.party.notShared", "Position not shared");
            case OFFLINE -> JelloText.t("hud.party.offline", "Offline");
            case ONLINE_ONLY -> row.isAway() ? JelloText.t("hud.party.away", "Away") : JelloText.t("hud.party.online", "Online");
        };
        int secondColor = row.kind() == Kind.OTHER_DIMENSION ? NetStyle.warningBright(0.25F)
                : NetStyle.onDark(row.kind() == Kind.OFFLINE ? 0.5F : 0.72F);
        String fitted = NetStyle.body().fit(second, NetStyle.size(12.0F), WIDTH - 54.0F - 90.0F);
        NetStyle.line(c, NetStyle.body(), fitted, x + 54.0F, y + 31.0F, 12.0F, secondColor);
        rightEnd(c, row, x + WIDTH - 14.0F, y + ROW / 2.0F, false);
    }

    private void compactRow(Ui6Canvas c, Party party, Row row, float x, float y, float w) {
        head(c, row, x + 10.0F, y + 5.0F, 18.0F);
        name(c, party, row, x + 35.0F, y + COMPACT_ROW / 2.0F, 82.0F);
        float right = x + w - 10.0F;
        float middle = y + COMPACT_ROW / 2.0F;
        switch (row.kind()) {
            case ONLINE_ONLY -> NetStyle.line(c, NetStyle.body(), row.isAway() ? JelloText.t("hud.party.away", "Away") : JelloText.t("hud.party.online", "Online"), right, middle, 13.0F,
                    NetStyle.onDark(0.6F), Ui6Canvas.Align.RIGHT);
            case OFFLINE -> NetStyle.line(c, NetStyle.body(), JelloText.t("hud.party.offline", "Offline"), right, middle, 12.0F, NetStyle.onDark(0.5F),
                    Ui6Canvas.Align.RIGHT);
            case OTHER_SERVER -> NetIcons.SERVER.draw(c, right - 13.0F, middle - 6.5F, 13.0F, NetStyle.onDark(0.55F));
            default -> rightEnd(c, row, right, middle, true);
        }
    }

    /** The row's right end: the way and the distance, an eye in view, the dimension, or the eye struck out. */
    private void rightEnd(Ui6Canvas c, Row row, float right, float middle, boolean compact) {
        switch (row.kind()) {
            case HERE, IN_VIEW, AWAY -> {
                boolean dim = row.kind() == Kind.AWAY;
                float width = 0.0F;
                if (PartyListOptions.distances() && row.distance() != null) {
                    width = NetStyle.line(c, NetStyle.medium(), Describe.distance(row.distance()), right, middle, 14.0F,
                            NetStyle.onDark(dim ? 0.55F : 1.0F), Ui6Canvas.Align.RIGHT);
                }

                float gap = width > 0.0F ? 8.0F : 0.0F;
                float icon = compact ? 14.0F : 18.0F;
                if (row.kind() == Kind.IN_VIEW) {
                    NetIcons.EYE.draw(c, right - width - gap - icon, middle - icon / 2.0F, icon, NetStyle.onDark(0.85F));
                } else if (PartyListOptions.arrows()) {
                    Float bearing = bearing(row.member());
                    if (bearing != null) {
                        // The icon points straight up; it turns to the member, springing on first show.
                        float turn = this.anim.value01(row.member().uuid(), 0, 1.0F, Ui6Tokens.spring("quick"));
                        int color = dim ? NetStyle.onDark(0.5F) : NetStyle.accentBright(0.3F);
                        NetIcons.ARROW.drawRotated(c, right - width - gap - icon, middle - icon / 2.0F, icon, color,
                                bearing * turn);
                    }
                }
            }
            case OTHER_DIMENSION -> {
                int color = NetStyle.warningBright(0.25F);
                String word = dimensionWord(row.dimension());
                float width = NetStyle.line(c, NetStyle.medium(), word, right, middle, compact ? 13.0F : 14.0F, color,
                        Ui6Canvas.Align.RIGHT);
                float icon = compact ? 13.0F : 16.0F;
                NetIcons.LOGIN.draw(c, right - width - 6.0F - icon, middle - icon / 2.0F, icon, color);
            }
            case NOT_SHARED -> {
                float icon = compact ? 13.0F : 16.0F;
                NetIcons.EYE_OFF.draw(c, right - icon, middle - icon / 2.0F, icon, NetStyle.onDark(0.5F));
            }
            default -> {
            }
        }
    }

    /** Legit before the server is allowed: "Positions off on this server", with the key that opens Orbit. */
    private static void footer(Ui6Canvas c, float x, float rowsEnd, float w) {
        float line = rowsEnd + 3.5F;
        c.rect(x + 10.0F, line, w - 20.0F, 1.0F, NetStyle.onDark(0.16F));
        float middle = rowsEnd + 19.0F;
        NetIcons.LOCK.draw(c, x + 12.0F, middle - 5.0F, 10.0F, NetStyle.onDark(0.6F));
        String key = NetworkEntry.friendsKeyLabel();
        float kw = key.isEmpty() ? 0.0F : Math.max(16.0F, NetStyle.width(c, NetStyle.medium(), key, 11.0F) + 8.0F);
        // Jello 5's font is wider: smaller, so it stays clear of the key
        String text = JelloText.t("hud.party.positionsOff", "Positions off on this server");
        float room = w - 10.0F - kw - 6.0F - 29.0F;
        float size = Math.min(11.0F, 11.0F * room / Math.max(1.0F, NetStyle.width(c, NetStyle.body(), text, 11.0F)));
        NetStyle.line(c, NetStyle.body(), text, x + 29.0F, middle, size, NetStyle.onDark(0.72F));
        if (!key.isEmpty()) {
            float kx = x + w - 10.0F - kw;
            c.roundRect(kx, middle - 8.0F, kw, 16.0F, Math.min(4.0F, NetStyle.toastRadius() * 0.3F), NetStyle.onDark(0.16F));
            NetStyle.line(c, NetStyle.medium(), key, kx + kw / 2.0F, middle, 11.0F, NetStyle.onDark(0.9F),
                    Ui6Canvas.Align.CENTER);
        }
    }

    /** Degrees clockwise from straight ahead to the member, or null when only the distance is known. */
    private static @Nullable Float bearing(Member member) {
        Minecraft mc = Minecraft.getInstance();
        double dx;
        double dz;
        Player entity = mc.level.getPlayerByUUID(member.uuid());
        Position position = NetworkClient.get().positionOf(member.uuid());
        if (entity != null) {
            dx = entity.getX() - mc.player.getX();
            dz = entity.getZ() - mc.player.getZ();
        } else if (position != null) {
            dx = position.x() - mc.player.getX();
            dz = position.z() - mc.player.getZ();
        } else {
            return null;
        }

        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return Mth.wrapDegrees(yaw - mc.player.getYRot());
    }
}
