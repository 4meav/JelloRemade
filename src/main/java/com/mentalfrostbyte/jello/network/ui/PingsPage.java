package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.LegitServers;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.ping.PingColors;
import com.mentalfrostbyte.jello.network.ping.PingOptions;
import com.mentalfrostbyte.jello.network.ping.PingRules.Route;
import com.mentalfrostbyte.jello.network.ping.Pings;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Orbit › Pings (boards 08 and 09, the key row and server card states of board 10): the ping key with Change, reach,
 * what the player sees and hears, and what happens on this server. Saved at once in {@code "orbitPings"}.
 *
 * <p>Drawn in the hub's 1280 x 720 units: the boards' 1920 x 1080 numbers / 1.5.
 */
public final class PingsPage {
    /** A key row state the next page opens in, for screenshots: null, "wait" or "clash". */
    private static @Nullable String demo;

    private static final float W = 662.0F;
    private static final float ROW_H = 42.0F;

    private enum KeyState {
        SET, WAITING, CLASH
    }

    private KeyState keyState = KeyState.SET;

    PingsPage() {
        if ("wait".equals(demo)) {
            this.keyState = KeyState.WAITING;
        } else if ("clash".equals(demo)) {
            this.keyState = KeyState.CLASH;
            this.clash = "Zoom";
        }
        demo = null;
    }

    /** Opens the next Pings page with its key row waiting ("wait") or clashing ("clash"); null for neither. */
    public static void demoKey(@Nullable String state) {
        demo = state;
    }
    /** The key before Change, for Esc. */
    private InputConstants.@Nullable Key before;
    /** The other bind on the chosen key, while it clashes. */
    private @Nullable String clash;

    // ------------------------------------------------------------------------------------------------ keys

    /** A key while the page waits for one: true when it took it. */
    boolean key(KeyEvent event) {
        if (this.keyState != KeyState.WAITING) {
            if (this.keyState == KeyState.CLASH && event.isEscape()) {
                this.keyState = KeyState.SET;
                return true;
            }
            return false;
        }
        if (event.isEscape()) {
            if (this.before != null) {
                bind(this.before);
            }
            this.keyState = KeyState.SET;
            return true;
        }
        InputConstants.Key key = InputConstants.getKey(event);
        bind(key);
        this.clash = clashWith(key);
        this.keyState = this.clash == null ? KeyState.SET : KeyState.CLASH;
        return true;
    }

    boolean waiting() {
        return this.keyState == KeyState.WAITING;
    }

    private static void bind(InputConstants.Key key) {
        Pings.KEY.setKey(key);
        KeyMapping.resetMapping();
        Minecraft.getInstance().options.save();
    }

    /** The name of another bind on {@code key}, or null. */
    private static @Nullable String clashWith(InputConstants.Key key) {
        for (KeyMapping other : Minecraft.getInstance().options.keyMappings) {
            if (other != Pings.KEY && !other.isUnbound() && other.same(Pings.KEY)) {
                return Component.translatable(other.getName()).getString();
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ the page

    /** {@code titled} is false in the Jello Hub, whose header has the title. */
    void draw(NetStyle.Ui ui, Ui6Context kit, Screen hub, Runnable openParty, boolean titled, float x, float y) {
        Ui6Canvas c = ui.c();
        if (titled) {
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.ping.settings.title", "Pings"), x, y + 38.0F, 27.0F,
                    NetStyle.text());
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.ping.settings.sub",
                    "Look at something and press a key: your party sees it at once"), x, y + 63.0F, 11.3F, NetStyle.sub());
        }

        caption(c, JelloText.t("orbit.ping.settings.your_key", "YOUR KEY"), x, y + 94.0F);
        keyRow(ui, kit, x, y + 104.0F);

        float top = y + 151.3F;
        row(c, NetIcons.TARGET, JelloText.t("orbit.ping.settings.reach", "Reach"), NetworkClient.legit()
                ? JelloText.t("orbit.ping.settings.reach_legit", "In Jello Legit a ping stops at your render distance.")
                : JelloText.t("orbit.ping.settings.reach_sub",
                "How far a ping can land. Past your render distance it lands on your Atlas map."), x, top);
        String[] reaches = {"256 m", "512 m", "1 km"};
        int reach = indexOf(PingOptions.REACHES, PingOptions.reach());
        float sx = x + W - 14.7F - 134.0F;
        if (NetworkClient.legit()) {
            c.push();
            c.opacity(0.5F);
            Ui6Controls.segmented(kit, "orbit.ping.reach.off", reaches, reach, sx, top + 9.5F, 134.0F, 23.0F);
            c.pop();
        } else {
            int chosen = Ui6Controls.segmented(kit, "orbit.ping.reach", reaches, reach, sx, top + 9.5F, 134.0F, 23.0F);
            if (chosen != reach) {
                PingOptions.setReach(PingOptions.REACHES[chosen]);
            }
        }

        caption(c, JelloText.t("orbit.ping.settings.what_you_see", "WHAT YOU SEE"), x, y + 209.0F);
        top = y + 219.3F;
        row(c, NetIcons.PING, JelloText.t("orbit.ping.settings.party", "Party pings"), JelloText.t(
                "orbit.ping.settings.party_sub", "Markers in the world, the compass, MiniMap 2 and the Atlas"), x, top);
        boolean party = toggle(kit, "orbit.ping.party", PingOptions.partyPings(), x, top);
        if (party != PingOptions.partyPings()) {
            PingOptions.setPartyPings(party);
        }

        top += 46.7F;
        row(c, NetIcons.MOVE, JelloText.t("orbit.ping.settings.arrows", "Edge arrows"), JelloText.t(
                "orbit.ping.settings.arrows_sub", "Where pings you cannot see point from"), x, top);
        String[] arrows = {JelloText.t("orbit.ping.settings.arrows_round", "Round the crosshair"),
                JelloText.t("orbit.ping.settings.arrows_edge", "Screen edge"), JelloText.t("orbit.ping.settings.off", "Off")};
        int arrow = PingOptions.arrows().ordinal();
        float arrowsW = fit(arrows, 213.0F);
        int pickedArrow = Ui6Controls.segmented(kit, "orbit.ping.arrows", arrows, arrow, x + W - 14.7F - arrowsW,
                top + 9.5F, arrowsW, 23.0F);
        if (pickedArrow != arrow) {
            PingOptions.setArrows(PingOptions.Arrows.values()[pickedArrow]);
        }

        top += 46.7F;
        row(c, NetIcons.VOLUME, JelloText.t("orbit.ping.settings.sound", "Sound"), JelloText.t(
                "orbit.ping.settings.sound_sub", "A soft pop when someone pings. Danger is sharper."), x, top);
        boolean sound = toggle(kit, "orbit.ping.sound", PingOptions.sound(), x, top);
        if (sound != PingOptions.sound()) {
            PingOptions.setSound(sound);
        }
        float tx = x + W - 16.0F - Ui6Controls.toggleWidth();
        String percent = Math.round(PingOptions.volume() * 100.0F) + "%";
        NetStyle.line(c, NetStyle.medium(), percent, tx - 12.0F, top + ROW_H / 2.0F, 10.0F, NetStyle.text(),
                Ui6Canvas.Align.RIGHT);
        float volume = Ui6Controls.slider(kit, "orbit.ping.volume", PingOptions.volume(), 0.0F, 1.0F, tx - 159.0F,
                top + ROW_H / 2.0F - 6.0F, 119.0F);
        if (Math.abs(volume - PingOptions.volume()) > 0.004F) {
            PingOptions.setVolume(Math.round(volume * 100.0F) / 100.0F);
        }

        top += 46.7F;
        row(c, NetIcons.PALETTE, JelloText.t("orbit.ping.settings.colours", "Colours"), JelloText.t(
                "orbit.ping.settings.colours_sub", "Each member keeps one colour. The kind is always the badge's shape."), x,
                top);
        String[] palettes = {JelloText.t("orbit.ping.settings.party_colours", "Party colours"),
                JelloText.t("orbit.ping.settings.colour_blind", "Colour-blind safe")};
        int palette = PingOptions.colourBlind() ? 1 : 0;
        float palettesW = fit(palettes, 169.0F);
        float px = x + W - 14.7F - palettesW;
        int pickedPalette = Ui6Controls.segmented(kit, "orbit.ping.palette", palettes, palette, px, top + 9.5F, palettesW,
                23.0F);
        if (pickedPalette != palette) {
            PingOptions.setColourBlind(pickedPalette == 1);
        }
        int[] colours = PingOptions.colourBlind() ? PingColors.COLOUR_BLIND : PingColors.PARTY;
        for (int i = 0; i < 5; i++) {
            c.circle(px - 12.0F - (4 - i) * 9.0F, top + ROW_H / 2.0F, 3.7F, colours[i]);
        }

        top += 46.7F;
        row(c, NetIcons.RESIZE, JelloText.t("orbit.ping.settings.markers", "Markers"), JelloText.t(
                "orbit.ping.settings.markers_sub", "Size of badges, labels and arrows. Calm: no pulsing."), x, top);
        boolean calm = toggle(kit, "orbit.ping.calm", PingOptions.calm(), x, top);
        if (calm != PingOptions.calm()) {
            PingOptions.setCalm(calm);
        }
        String calmText = JelloText.t("orbit.ping.settings.calm", "Calm");
        NetStyle.line(c, NetStyle.body(), calmText, tx - 9.0F, top + ROW_H / 2.0F, 10.0F, NetStyle.bodyText(),
                Ui6Canvas.Align.RIGHT);
        float calmW = NetStyle.width(c, NetStyle.body(), calmText, 10.0F);
        String[] sizes = {JelloText.t("orbit.ping.settings.small", "Small"), JelloText.t("orbit.ping.settings.normal", "Normal"),
                JelloText.t("orbit.ping.settings.large", "Large")};
        int size = PingOptions.size().ordinal();
        int pickedSize = Ui6Controls.segmented(kit, "orbit.ping.size", sizes, size, tx - 9.0F - calmW - 10.0F - 140.0F,
                top + 9.5F, 140.0F, 23.0F);
        if (pickedSize != size) {
            PingOptions.setSize(PingOptions.Size.values()[pickedSize]);
        }

        top += 46.7F;
        row(c, NetIcons.CHAT, JelloText.t("orbit.ping.settings.feed", "Ping feed"), JelloText.t(
                "orbit.ping.settings.feed_sub", "The last few pings, under the party list. Move it in the HUD editor."), x,
                top);
        boolean feed = toggle(kit, "orbit.ping.feed", PingOptions.feed(), x, top);
        if (feed != PingOptions.feed()) {
            PingOptions.setFeed(feed);
        }

        caption(c, JelloText.t("orbit.ping.settings.on_this_server", "ON THIS SERVER"), x, y + 510.0F);
        serverCard(ui, kit, hub, openParty, x, y + 520.7F);
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.ping.settings.footer",
                "Pings are never saved. Only your party sees them, and they fade after a few seconds."), x, y + 577.0F, 9.5F,
                NetStyle.sub());
    }

    private static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) {
                return i;
            }
        }
        return 1;
    }

    private static void caption(Ui6Canvas c, String text, float x, float centerY) {
        NetStyle.line(c, NetStyle.medium(), text, x + 1.0F, centerY, 8.7F, NetStyle.sub());
    }

    /** A grey row with its icon tile, name and line. */
    private static void row(Ui6Canvas c, NetIcons icon, String name, String text, float x, float y) {
        c.roundRect(x, y, W, ROW_H, NetStyle.cardRadius(), NetStyle.soft());
        c.roundRect(x + 11.0F, y + 6.0F, 30.0F, 30.0F, NetStyle.cardRadius() * 0.6F, NetStyle.white());
        icon.draw(c, x + 18.5F, y + 13.5F, 15.0F, NetStyle.accentInk());
        NetStyle.line(c, NetStyle.body(), name, x + 51.3F, y + 14.7F, 11.3F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), text, x + 51.3F, y + 30.0F, 9.3F, NetStyle.sub());
    }

    private static boolean toggle(Ui6Context kit, String id, boolean on, float x, float y) {
        return Ui6Controls.toggle(kit, id, on, x + W - 16.0F - Ui6Controls.toggleWidth(),
                y + (ROW_H - Ui6Controls.toggleHeight()) / 2.0F);
    }

    // ------------------------------------------------------------------------------------------------ the key row

    private void keyRow(NetStyle.Ui ui, Ui6Context kit, float x, float y) {
        Ui6Canvas c = ui.c();
        row(c, NetIcons.KEYBOARD, JelloText.t("orbit.ping.settings.key", "Ping key"), JelloText.t(
                "orbit.ping.settings.key_sub", "Tap: ping what you look at · Hold: the wheel · Tap twice: Danger"), x, y);
        float right = x + W - 14.7F;
        float mid = y + ROW_H / 2.0F;
        switch (this.keyState) {
            case SET -> {
                float bw = 56.0F;
                if (Ui6Widgets.button(kit, "orbit.ping.key.change", JelloText.t("orbit.ping.settings.change", "Change"),
                        right - bw, mid - 11.5F, bw, 23.0F, Ui6Widgets.ButtonKind.SECONDARY)) {
                    this.before = Pings.KEY.isUnbound() ? null : InputConstants.getKey(Pings.KEY.saveString());
                    this.keyState = KeyState.WAITING;
                }
                String key = Pings.keyLabel();
                String shown = key.isEmpty() ? JelloText.t("orbit.ping.settings.no_key", "None") : key;
                float kw = Math.max(25.0F, NetStyle.width(c, NetStyle.medium(), shown, 12.0F) + 14.0F);
                float kx = right - bw - 9.3F - kw;
                c.roundRect(kx, mid - 12.5F, kw, 25.0F, 4.0F, NetStyle.divider());
                c.roundRect(kx, mid - 12.5F, kw, 24.0F, 4.0F, NetStyle.white(), 1.0F, NetStyle.divider());
                NetStyle.line(c, NetStyle.medium(), shown, kx + kw / 2.0F, mid - 0.5F, 12.0F, NetStyle.text(),
                        Ui6Canvas.Align.CENTER);
            }
            case WAITING -> {
                String esc = JelloText.t("orbit.ping.settings.esc_cancel", "Esc to cancel");
                float ew = NetStyle.width(c, NetStyle.body(), esc, 9.3F);
                NetStyle.line(c, NetStyle.body(), esc, right, mid, 9.3F, NetStyle.sub(), Ui6Canvas.Align.RIGHT);
                float bw = 82.0F;
                float bx = right - ew - 9.0F - bw;
                c.roundRect(bx, mid - 12.0F, bw, 24.0F, NetStyle.buttonRadius(24.0F) * 0.35F, NetStyle.white(), 1.3F,
                        NetStyle.accent());
                NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.ping.settings.press_key", "Press a key…"),
                        bx + bw / 2.0F, mid, 10.0F, NetStyle.accentInk(), Ui6Canvas.Align.CENTER);
            }
            case CLASH -> {
                float pw = 78.0F;
                if (Ui6Widgets.button(kit, "orbit.ping.key.another", JelloText.t("orbit.ping.settings.pick_another",
                        "Pick another"), right - pw, mid - 11.5F, pw, 23.0F, Ui6Widgets.ButtonKind.PRIMARY)) {
                    this.keyState = KeyState.WAITING;
                }
                float bw = 77.0F;
                if (Ui6Widgets.button(kit, "orbit.ping.key.both", JelloText.t("orbit.ping.settings.use_both", "Use for both"),
                        right - pw - 7.0F - bw, mid - 11.5F, bw, 23.0F, Ui6Widgets.ButtonKind.SECONDARY)) {
                    this.keyState = KeyState.SET;
                }
                String text = JelloText.t("orbit.ping.settings.clash", "{0} is also {1}", Pings.keyLabel(),
                        this.clash == null ? "" : this.clash);
                float limit = W - 51.3F - 260.0F - pw - bw;
                text = c.fit(NetStyle.body(), text, NetStyle.size(9.3F), limit);
                float tw = NetStyle.width(c, NetStyle.body(), text, 9.3F) + 30.0F;
                float wx = right - pw - 7.0F - bw - 8.0F - tw;
                c.roundRect(wx, mid - 9.5F, tw, 19.0F, 9.5F, Ui6Color.withAlpha(NetStyle.warning(), 0.18F));
                NetIcons.ALERT.draw(c, wx + 8.0F, mid - 5.0F, 10.0F, NetStyle.warning());
                NetStyle.line(c, NetStyle.body(), text, wx + 22.0F, mid, 9.3F, NetStyle.text());
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ on this server

    /** Board 10's card: where pings go on this server, and the one thing to do about it. */
    private static void serverCard(NetStyle.Ui ui, Ui6Context kit, Screen hub, Runnable openParty, float x, float y) {
        Ui6Canvas c = ui.c();
        Minecraft mc = Minecraft.getInstance();
        NetModels.ServerRef server = NetworkClient.currentServer();
        String name = server == null ? mc.level != null ? JelloText.t("orbit.ping.settings.this_world", "This world")
                : null : server.name().isEmpty() ? server.address() : server.name();
        Route route = Pings.route();
        int wash;
        int ink;
        NetIcons icon;
        String title;
        String text;
        @Nullable String link = null;
        @Nullable String button = null;
        Runnable action = () -> {
        };
        if (name == null) {
            wash = NetStyle.soft();
            ink = NetStyle.accentInk();
            icon = NetIcons.SHIELD;
            title = JelloText.t("orbit.ping.settings.not_playing", "Not in a game");
            text = JelloText.t("orbit.ping.settings.not_playing_sub", "Pings work on servers and in your own worlds.");
        } else {
            switch (route) {
                case PARTY -> {
                    NetModels.Party party = NetworkClient.get().party();
                    int n = party == null ? 0 : party.members().size();
                    wash = NetStyle.accentWash();
                    ink = NetStyle.accentInk();
                    icon = NetIcons.SHIELD;
                    title = JelloText.t("orbit.ping.settings.card_party", "{0} · pings go to your party ({1})", name, n);
                    text = NetworkClient.legit()
                            ? JelloText.t("orbit.ping.settings.card_party_legit",
                            "Jello Legit: party positions are on here, so pings are too.")
                            : JelloText.t("orbit.ping.settings.card_party_sub",
                            "Party positions are on here, so pings are too. They follow the same switch.");
                    if (server != null && !server.address().isEmpty()) {
                        link = JelloText.t("orbit.ping.settings.server_rules", "Server rules");
                        action = () -> mc.gui.setScreen(new ServerRulesScreen(server.address(), hub));
                    }
                }
                case NOT_ALLOWED -> {
                    wash = Ui6Color.withAlpha(NetStyle.warning(), 0.12F);
                    ink = NetStyle.warning();
                    icon = NetIcons.SHIELD;
                    title = JelloText.t("orbit.ping.settings.card_off", "{0} · off until you allow it", name);
                    text = JelloText.t("orbit.ping.settings.card_off_sub",
                            "Jello Legit: pings follow \"Party positions here\". Yours stay on your screen.");
                    if (server != null && !server.address().isEmpty()) {
                        button = JelloText.t("orbit.ping.settings.allow", "Allow on this server");
                        action = () -> LegitServers.set(server.address(), true, LegitServers.How.SWITCH);
                    }
                }
                case SERVER_RULES, BANNED -> {
                    wash = NetStyle.dangerWash();
                    ink = NetStyle.danger();
                    icon = NetIcons.LOCK;
                    title = JelloText.t("orbit.ping.settings.card_rules", "{0} · off by its rules", name);
                    text = JelloText.t("orbit.ping.settings.card_rules_sub",
                            "Its rules ban showing other players on a map. No pings go out or come in.");
                    if (server != null && !server.address().isEmpty()) {
                        link = JelloText.t("orbit.ping.settings.read_rules", "Read the rules");
                        action = () -> mc.gui.setScreen(new ServerRulesScreen(server.address(), hub));
                    }
                }
                case SOLO -> {
                    wash = NetStyle.soft();
                    ink = NetStyle.accentInk();
                    icon = NetIcons.USERS;
                    title = JelloText.t("orbit.ping.settings.card_solo", "Not in a party · only you see your pings");
                    text = JelloText.t("orbit.ping.settings.card_solo_sub", "They stay on this PC. Start a party to share them.");
                    button = JelloText.t("orbit.ping.settings.start_party", "Start a party");
                    action = openParty;
                }
                case HIDDEN -> {
                    wash = NetStyle.soft();
                    ink = NetStyle.accentInk();
                    icon = NetIcons.EYE_OFF;
                    title = JelloText.t("orbit.ping.settings.card_hidden", "You appear offline · only you see your pings");
                    text = JelloText.t("orbit.ping.settings.card_hidden_sub",
                            "Turn off Appear offline in Privacy and visibility to share them.");
                }
                case OFF -> {
                    wash = NetStyle.soft();
                    ink = NetStyle.accentInk();
                    icon = NetIcons.EYE_OFF;
                    title = JelloText.t("orbit.ping.settings.card_disabled", "Pings are off");
                    text = JelloText.t("orbit.ping.settings.card_disabled_sub",
                            "They work in Jello and Jello Legit with Orbit on.");
                }
                default -> {
                    wash = NetStyle.soft();
                    ink = NetStyle.accentInk();
                    icon = NetIcons.CLOUD_OFF;
                    title = JelloText.t("orbit.ping.settings.card_offline", "Orbit is offline · only you see your pings");
                    text = JelloText.t("orbit.ping.settings.card_offline_sub",
                            "Sharing starts again by itself when Orbit is back.");
                }
            }
        }

        c.roundRect(x, y, W, ROW_H, NetStyle.cardRadius(), wash);
        c.roundRect(x + 11.0F, y + 6.0F, 30.0F, 30.0F, NetStyle.cardRadius() * 0.6F, NetStyle.white());
        icon.draw(c, x + 18.5F, y + 13.5F, 15.0F, ink);
        float room = W - 51.3F - 20.0F - (link != null ? 90.0F : button != null ? 120.0F : 0.0F);
        NetStyle.line(c, NetStyle.body(), c.fit(NetStyle.body(), title, NetStyle.size(11.3F), room), x + 51.3F, y + 14.7F,
                11.3F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), c.fit(NetStyle.body(), text, NetStyle.size(9.3F), room), x + 51.3F, y + 30.0F, 9.3F,
                NetStyle.sub());
        float mid = y + ROW_H / 2.0F;
        float right = x + W - 14.7F;
        if (link != null) {
            float lw = NetStyle.width(c, NetStyle.body(), link, 10.0F);
            Ui6Input.State state = ui.widget("orbit.ping.card.link", right - lw, mid - 9.0F, lw, 18.0F);
            float hover = ui.hover("orbit.ping.card.link", state.hovered());
            NetStyle.line(c, NetStyle.body(), link, right, mid, 10.0F, Ui6Color.lerp(ink, NetStyle.text(), hover * 0.3F),
                    Ui6Canvas.Align.RIGHT);
            if (state.clicked()) {
                action.run();
            }
        } else if (button != null) {
            float bw = NetStyle.width(c, NetStyle.medium(), button, 10.0F) + 26.0F;
            boolean primary = route == Route.NOT_ALLOWED;
            if (Ui6Widgets.button(kit, "orbit.ping.card.button", button, right - bw, mid - 11.5F, bw, 23.0F,
                    primary ? Ui6Widgets.ButtonKind.PRIMARY : Ui6Widgets.ButtonKind.SECONDARY)) {
                action.run();
            }
        }
    }

    /** Wide enough that no label of a segmented control is cut short (its segments are equal). */
    private static float fit(String[] labels, float least) {
        float size = Ui6Tokens.type("control").size() - 1.0F; // the control's size at 23 high
        float widest = 0.0F;
        for (String label : labels) {
            widest = Math.max(widest, Ui6Context.medium().width(label, size));
        }
        return Math.max(least, labels.length * (widest + 14.0F) + 4.0F);
    }
}
