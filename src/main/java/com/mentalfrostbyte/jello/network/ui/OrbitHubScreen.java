package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.cosmetics.CosmeticStore;
import com.mentalfrostbyte.jello.cosmetics.WardrobeScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.FriendRequest;
import com.mentalfrostbyte.jello.network.NetModels.Invite;
import com.mentalfrostbyte.jello.network.NetModels.Member;
import com.mentalfrostbyte.jello.network.NetModels.Message;
import com.mentalfrostbyte.jello.network.NetModels.Party;
import com.mentalfrostbyte.jello.network.NetModels.ServerRef;
import com.mentalfrostbyte.jello.network.NetModels.State;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkConfig;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.LegitServers;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets.ButtonKind;
import com.mentalfrostbyte.jello.hud.party.PartyListOptionsScreen;
import com.mentalfrostbyte.jello.welcome.WelcomeArt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Orbit, the one home of Jello's social side (boards "The hub", Hub, HubJ5, HubJoin, HubMap): a card with a side menu
 * (Home, Friends, Messages, Party; You: Your profile, Skins, Wardrobe and emotes; Settings: Privacy and visibility,
 * Account) and the page it picks. Opened by the main menu's round button and by the friends key. Until the player has
 * joined, Home is the Join step; Skins and Wardrobe work without joining. Friends, Messages, a profile, Skins and the
 * Wardrobe are their own screens, which come back here with Escape.
 *
 * <p>Drawn in the boards' 1280 x 720 units, as the other Network screens; the numbers are the 1920 x 1080 board's / 1.5.
 */
public class OrbitHubScreen extends NetScreen {
    /** The side menu's pages that draw here; the other rows open a screen. */
    public enum Page {
        HOME, PARTY, PRIVACY, ACCOUNT,
        /** Settings > Pings (b5-orbit). */
        PINGS,
        /** Privacy > Jello Legit: the servers decided so far. */
        LEGIT
    }

    private static final float CARD_W = 960.0F;
    private static final float CARD_H = 600.0F;
    private static final float RAIL = 233.0F;
    /** Where the page starts, from the card's left edge. */
    private static final float MAIN = 263.0F;
    private static final float MAIN_W = 667.0F;

    /** The page's width: {@link #MAIN_W}, or the hub's pane. */
    private float mainW = MAIN_W;

    private final NetworkClient client = NetworkClient.get();
    private final PingsPage pings = new PingsPage();
    private final @Nullable Screen parent;
    private Page page;
    private @Nullable String armed;
    /** The Join step's switches, before they are saved by Join. */
    private NetworkConfig.Account draft;

    public OrbitHubScreen() {
        this(Page.HOME, Minecraft.getInstance().gui.screen());
    }

    public OrbitHubScreen(Page page, @Nullable Screen parent) {
        super("Orbit", 1040.0F, 660.0F);
        this.page = page;
        this.parent = parent instanceof OrbitHubScreen hub ? hub.parent : parent;
        NetworkConfig.Account choices = this.client.choices();
        this.draft = new NetworkConfig.Account(false, choices.appearOffline(), choices.showServer(),
                choices.sharePosition(), choices.showCosmetics(), choices.cloudSync());
    }

    @Override
    public HubPage hubPage() {
        return switch (this.page) {
            case HOME -> HubPage.FRIENDS;
            case PARTY -> HubPage.PARTY;
            default -> HubPage.PRIVACY;
        };
    }

    @Override
    public @Nullable String hubTitle() {
        return switch (this.page) {
            case ACCOUNT -> JelloText.t("orbit.hub.account", "Account");
            case PINGS -> JelloText.t("orbit.hub.pings", "Pings");
            case LEGIT -> "Jello Legit";
            default -> null;
        };
    }

    @Override
    public void hubBack() {
        back();
    }

    @Override
    public void onClose() {
        Minecraft mc = Minecraft.getInstance();
        if (inHub()) {
            JelloHub.close();
            return;
        }

        if (this.parent != null && !(this.parent instanceof OrbitHubScreen)) {
            mc.gui.setScreen(this.parent);
        } else {
            mc.gui.setScreen(mc.level == null ? new TitleScreen() : null);
        }
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (this.page == Page.PINGS && this.pings.key(event)) {
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    protected boolean back() {
        if (this.armed != null) {
            this.armed = null;
            return true;
        }

        if (inHub()) {
            // In the Jello Hub these three open from Privacy; the other pages are its tabs.
            if (hubTitle() == null) {
                return false;
            }

            this.page = Page.PRIVACY;
            return true;
        }

        if (this.page == Page.LEGIT) {
            this.page = Page.PRIVACY;
            return true;
        }

        if (this.page != Page.HOME) {
            this.page = Page.HOME;
            return true;
        }

        return false;
    }

    private boolean joined() {
        return this.client.joined();
    }

    // ------------------------------------------------------------------------------------------------ the frame

    @Override
    protected void paint(NetStyle.Ui ui, float width, float height) {
        Ui6Canvas c = ui.c();
        if (Minecraft.getInstance().level == null) {
            WelcomeArt.background(kit());
        } else {
            c.glass(0.0F, 0.0F, width, height, 0.0F, NetStyle.backdrop(false));
        }

        NetStyle.line(c, Ui6Font.get("body"), "Jello", 16.0F, 32.0F, 30.0F, NetStyle.onDark(0.95F));
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.escClose", "Esc to close"), width - 30.0F, 33.0F, 15.0F, NetStyle.onDark(0.88F),
                Ui6Canvas.Align.RIGHT);

        float x = Math.round((width - CARD_W) / 2.0F);
        float y = Math.round((height - CARD_H) / 2.0F);
        c.shadow(x, y, CARD_W, CARD_H, NetStyle.cardRadius(), NetStyle.panelShadow());
        c.roundRect(x, y, CARD_W, CARD_H, NetStyle.cardRadius(), NetStyle.white());
        ui.widget("hub.card", x, y, CARD_W, CARD_H);
        drawRail(ui, x, y);
        float main = x + MAIN;
        if (!joined()) {
            switch (this.page) {
                case PARTY, PRIVACY, ACCOUNT, LEGIT -> this.page = Page.HOME;
                default -> {
                }
            }
        }

        switch (this.page) {
            case HOME -> {
                if (joined()) {
                    drawHome(ui, main, y);
                } else {
                    drawJoin(ui, main, y);
                }
            }
            case PARTY -> drawParty(ui, main, y);
            case PRIVACY -> drawPrivacy(ui, main, y);
            case LEGIT -> drawLegit(ui, main, y);
            case ACCOUNT -> drawAccount(ui, main, y);
            case PINGS -> this.pings.draw(ui, kit(), this, () -> this.page = Page.PARTY, true, main, y);
        }
    }

    // ------------------------------------------------------------------------------------------------ in the Jello Hub

    /** The hub has the title, the menu and the tabs, so only the page's own part is drawn, from its first row. */
    @Override
    protected void paintPage(NetStyle.Ui ui, JelloHub.Pane pane) {
        boolean on = joined();
        if (this.page == Page.HOME ? on : !on && this.page != Page.PINGS) {
            // Joined just now, or signed out: the Friends tab has the other page.
            this.minecraft.execute(() -> JelloHub.go(HubPage.FRIENDS));
            return;
        }

        float x = pane.x() + 6.0F;
        float y = pane.y() - 80.0F;
        this.mainW = pane.w() - 12.0F;
        switch (this.page) {
            case HOME -> {
                drawJoin(ui, x, pane.y() - 22.0F);
                drawLocalFriends(ui, x + 690.0F, pane.y() + 10.0F, this.mainW - 690.0F, pane.h() - 20.0F);
            }
            case PARTY -> drawParty(ui, x, y);
            case PRIVACY -> {
                drawPrivacy(ui, x, y);
                drawPrivacyMore(ui, x + 677.0F, pane.y() + 5.0F, this.mainW - 677.0F);
            }
            case LEGIT -> drawLegit(ui, x, pane.y() - 58.0F);
            case ACCOUNT -> drawAccount(ui, x, y);
            case PINGS -> this.pings.draw(ui, kit(), this, () -> this.page = Page.PARTY, false, x, pane.y() - 86.0F);
        }
    }

    /** Beside the Join step: the names added with .friend or a middle click, which work without Orbit. */
    private void drawLocalFriends(NetStyle.Ui ui, float x, float y, float w, float h) {
        Ui6Canvas c = ui.c();
        c.roundRect(x, y, w, h, NetStyle.cardRadius(), NetStyle.soft());
        List<String> names = com.mentalfrostbyte.Client.getInstance().friendManager.getFriends();
        caption(c, JelloText.t("orbit.friends.local", "ON THIS COMPUTER \u00b7 {0}", names.size()), x + 14.0F, y + 20.0F, NetStyle.sub());
        if (names.isEmpty()) {
            List<String> lines = c.wrap(NetStyle.body(), JelloText.t("orbit.hub.localNone",
                    "Middle-click a player to add them as a friend here. That works without Orbit."), NetStyle.size(10.0F), w - 28.0F, 3);
            for (int i = 0; i < lines.size(); i++) {
                NetStyle.line(c, NetStyle.body(), lines.get(i), x + 14.0F, y + 44.0F + i * 14.0F, 10.0F, NetStyle.sub());
            }

            return;
        }

        float row = y + 36.0F;
        for (int i = 0; i < names.size(); i++) {
            if (row + 60.0F > y + h && i < names.size() - 1) {
                NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.andMore", "and {0} more", names.size() - i), x + 14.0F, row + 12.0F,
                        9.5F, NetStyle.sub());
                return;
            }

            String name = names.get(i);
            UUID placeholder = UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Avatars.draw(c, placeholder, x + 14.0F, row, 25.0F, NetStyle.avatarRadius(25.0F), -1);
            NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(name, NetStyle.size(11.3F), w - 64.0F), x + 49.0F, row + 12.5F, 11.3F,
                    NetStyle.text());
            row += 34.0F;
        }
    }

    /** Beside the Privacy switches: this server's own switch, Pings, Account, and the connection. */
    private void drawPrivacyMore(NetStyle.Ui ui, float x, float y, float w) {
        float top = y;
        if (smallRow(ui, "more.pings", NetIcons.PING, JelloText.t("orbit.hub.pings", "Pings"),
                JelloText.t("orbit.hub.pingsSub", "Your key, sounds and markers"), x, top, w)) {
            this.page = Page.PINGS;
        }

        top += 54.7F;
        if (smallRow(ui, "more.account", NetIcons.KEY, JelloText.t("orbit.hub.account", "Account"),
                JelloText.t("orbit.hub.accountTileSub", "Sign out, your data, the server"), x, top, w)) {
            this.page = Page.ACCOUNT;
        }

        top += 54.7F;
        Ui6Canvas c = ui.c();
        ServerRef server = NetworkClient.currentServer();
        if (server != null && !server.address().isEmpty() && !NetworkClient.legit() && this.client.choices().sharePosition()) {
            c.roundRect(x, top, w, 47.0F, NetStyle.cardRadius(), NetStyle.soft());
            float text = w - 40.0F - Ui6Controls.toggleWidth();
            NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(JelloText.t("orbit.friends.sharePosition", "Share my position here"),
                    NetStyle.size(11.3F), text), x + 14.0F, top + 17.0F, 11.3F, NetStyle.text());
            NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(JelloText.t("orbit.friends.sharePositionSub", "With your party, on this server"),
                    NetStyle.size(9.3F), text), x + 14.0F, top + 32.0F, 9.3F, NetStyle.sub());
            boolean allowed = ServerRules.allowsPosition(server.address());
            if (Ui6Controls.toggle(kit(), "hub.more.position", allowed, x + w - 14.0F - Ui6Controls.toggleWidth(),
                    top + (47.0F - Ui6Controls.toggleHeight()) / 2.0F) != allowed) {
                ServerRules.setAllowsPosition(server.address(), !allowed);
            }

            top += 54.7F;
        }

        int dot = switch (this.client.status()) {
            case ONLINE -> NetStyle.online();
            case CONNECTING -> NetStyle.warning();
            default -> NetStyle.offlineRing();
        };
        c.circle(x + 7.0F, top + 12.0F, 3.0F, dot);
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(footerLine(), NetStyle.size(9.5F), w - 18.0F), x + 15.0F, top + 12.0F, 9.5F,
                NetStyle.sub());
    }

    private boolean smallRow(NetStyle.Ui ui, String id, NetIcons icon, String name, String text, float x, float y, float w) {
        float before = this.mainW;
        this.mainW = w;
        boolean clicked = row(ui, id, icon, name, text, false, true, x, y);
        this.mainW = before;
        return clicked;
    }

    // ------------------------------------------------------------------------------------------------ side menu

    private void drawRail(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        boolean six = GuiUx.six();
        c.push();
        c.clip(x, y, RAIL, CARD_H);
        c.roundRect(x, y, RAIL + NetStyle.cardRadius() * 2.0F, CARD_H, NetStyle.cardRadius(),
                Ui6Color.lerp(NetStyle.field(), NetStyle.accent(), 0.05F) | 0xFF000000);
        c.pop();

        NetStyle.orbitTile(c, x + 15.0F, y + 21.0F, 24.0F);
        NetStyle.line(c, NetStyle.medium(), "Orbit", x + 47.0F, y + 33.0F, 15.0F, NetStyle.text());

        // You
        float card = six ? 15.0F : 9.0F;
        c.roundRect(x + card, y + 59.0F, RAIL - card * 2.0F, 53.0F, NetStyle.cardRadius() * 0.7F, NetStyle.white());
        Minecraft mc = Minecraft.getInstance();
        UUID self = this.client.me() != null ? this.client.me().uuid() : mc.getUser().getProfileId();
        String name = this.client.me() != null ? this.client.me().name() : mc.getUser().getName();
        Avatars.draw(c, self, x + card + 9.0F, y + 68.0F, 35.0F, NetStyle.avatarRadius(35.0F), -1);
        if (joined()) {
            NetStyle.statusDot(c, x + card + 42.0F, y + 101.0F, 8.0F, selfState(), NetStyle.white());
        }

        NetStyle.line(c, NetStyle.medium(), name, x + card + 53.0F, y + 79.0F, 13.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(selfLine(), NetStyle.size(10.0F), RAIL - card * 2.0F - 62.0F),
                x + card + 53.0F, y + 95.0F, 10.0F, NetStyle.sub());

        boolean on = joined();
        float row = y + 140.0F;
        int unread = 0;
        for (Friend friend : this.client.friends()) {
            unread += friend.unread();
        }

        if (navRow(ui, "home", NetIcons.HOME, JelloText.t("orbit.hub.home", "Home"), 0, this.page == Page.HOME, true, x, row)) {
            this.page = Page.HOME;
        }

        if (navRow(ui, "friends", NetIcons.USERS, JelloText.t("orbit.hub.friends", "Friends"), on ? this.client.incoming().size() : 0, false, on, x,
                row + 31.3F)) {
            openFriends();
        }

        if (navRow(ui, "messages", NetIcons.CHAT, JelloText.t("orbit.hub.messages", "Messages"), on ? unread : 0, false, on, x, row + 62.7F)) {
            openMessages();
        }

        if (navRow(ui, "party", NetIcons.USER_PLUS, JelloText.t("orbit.hub.party", "Party"), on ? this.client.invites().size() : 0, this.page == Page.PARTY,
                on, x, row + 94.0F)) {
            this.page = Page.PARTY;
        }

        group(c, JelloText.t("orbit.hub.groupYou", "YOU"), x, y + 263.0F);
        if (navRow(ui, "profile", NetIcons.USER, JelloText.t("orbit.hub.yourProfile", "Your profile"), 0, false, on, x, y + 287.0F)) {
            openProfile();
        }

        if (navRow(ui, "skins", NetIcons.SHIRT, JelloText.t("orbit.hub.skins", "Skins"), 0, false, true, x, y + 319.0F)) {
            openSkins();
        }

        if (navRow(ui, "wardrobe", NetIcons.SPARKLE, JelloText.t("orbit.hub.wardrobeEmotes", "Wardrobe and emotes"), 0, false, true, x, y + 350.0F)) {
            openWardrobe();
        }

        group(c, JelloText.t("orbit.hub.groupSettings", "SETTINGS"), x, y + 379.0F);
        if (navRow(ui, "privacy", NetIcons.SHIELD, JelloText.t("orbit.hub.privacyVisibility", "Privacy and visibility"), 0,
                this.page == Page.PRIVACY || this.page == Page.LEGIT, on, x,
                y + 403.0F)) {
            this.page = Page.PRIVACY;
        }

        if (navRow(ui, "pings", NetIcons.PING, JelloText.t("orbit.hub.pings", "Pings"), 0, this.page == Page.PINGS, true, x, y + 434.0F)) {
            this.page = Page.PINGS;
        }
        newBadge(c, x + RAIL - 32.0F, y + 434.0F, this.page == Page.PINGS && !six);

        if (navRow(ui, "account", NetIcons.KEY, JelloText.t("orbit.hub.account", "Account"), 0, this.page == Page.ACCOUNT, on, x, y + 465.0F)) {
            this.page = Page.ACCOUNT;
        }

        // Footer: the connection, and the keys that close.
        int dot = !on ? NetStyle.offlineRing() : switch (this.client.status()) {
            case ONLINE -> NetStyle.online();
            case CONNECTING -> NetStyle.warning();
            default -> NetStyle.offlineRing();
        };
        c.circle(x + 21.0F, y + 555.0F, 3.0F, dot);
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(footerLine(), NetStyle.size(9.5F), RAIL - 41.0F), x + 29.0F,
                y + 555.0F, 9.5F, NetStyle.sub());
        float at = x + 18.0F;
        String key = NetworkEntry.friendsKeyLabel();
        if (!key.isEmpty()) {
            at += Ui6Widgets.keycap(kit(), key, at, y + 575.0F) + 6.0F;
            at += NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.or", "or"), at, y + 575.0F, 9.5F, NetStyle.sub()) + 6.0F;
        }

        at += Ui6Widgets.keycap(kit(), "Esc", at, y + 575.0F) + 6.0F;
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.toClose", "to close"), at, y + 575.0F, 9.5F, NetStyle.sub());
    }

    private State selfState() {
        if (this.client.status() != NetworkClient.Status.ONLINE || this.client.choices().appearOffline()) {
            return State.OFFLINE;
        }

        return Minecraft.getInstance().level == null ? State.ONLINE : State.IN_GAME;
    }

    private String selfLine() {
        return switch (OrbitMenuButton.look(this.client)) {
            case NO_ACCOUNT -> JelloText.t("orbit.menu.noAccount", "Needs a Microsoft account");
            case NOT_JOINED -> JelloText.t("orbit.hub.notJoined", "Not joined yet");
            case SIGNING_IN -> JelloText.t("orbit.menu.signingIn", "Signing in...");
            case OFFLINE -> JelloText.t("orbit.menu.offline", "Offline · retrying");
            case ONLINE -> this.client.choices().appearOffline() ? JelloText.t("orbit.hub.appearingOffline", "Appearing offline")
                    : Minecraft.getInstance().level == null ? JelloText.t("orbit.hub.onlineMenu", "Online · in the main menu") : JelloText.t("orbit.hub.onlineGame", "Online · in game");
        };
    }

    private String footerLine() {
        NetworkConfig.Server server = this.client.orbitServer();
        switch (server.kind()) {
            case NONE -> {
                return JelloText.t("orbit.hub.noServer", "No Orbit server");
            }
            case REFUSED -> {
                return JelloText.t("orbit.hub.serverRefused", "Orbit server address not allowed");
            }
            default -> {
            }
        }

        if (!joined()) {
            return JelloText.t("orbit.hub.nothingSent", "Nothing is sent until you join");
        }

        String name = server.name();
        return switch (this.client.status()) {
            case ONLINE -> this.client.latency() >= 0 ? JelloText.t("orbit.hub.footerLatency", "{0} · {1} ms", name, this.client.latency()) : name;
            case CONNECTING -> JelloText.t("orbit.hub.connectingTo", "Connecting to {0}", name);
            case OFFLINE -> JelloText.t("orbit.hub.cantReach", "Can’t reach {0}", name);
            case OFF -> JelloText.t("orbit.hub.notConnected", "Not connected");
        };
    }

    private static void group(Ui6Canvas c, String title, float x, float centerY) {
        NetStyle.line(c, NetStyle.medium(), title, x + (GuiUx.six() ? 24.0F : 18.0F), centerY, 8.7F, NetStyle.sub());
    }

    /** One side-menu row; true when it was clicked. A row that waits for Join is faded and does nothing. */
    /** The "NEW" chip on the Pings row, right-aligned at {@code right}. */
    private static void newBadge(Ui6Canvas c, float right, float centerY, boolean onAccent) {
        String text = JelloText.t("orbit.hub.newBadge", "NEW");
        float w = NetStyle.width(c, NetStyle.medium(), text, 7.3F) + 10.0F;
        c.roundRect(right - w + 7.0F, centerY - 6.5F, w, 13.0F, NetStyle.chipRadius(13.0F),
                onAccent ? NetStyle.white() : NetStyle.accentWash());
        NetStyle.line(c, NetStyle.medium(), text, right + 7.0F - w / 2.0F, centerY, 7.3F, NetStyle.accentInk(),
                Ui6Canvas.Align.CENTER);
    }

    private boolean navRow(NetStyle.Ui ui, String id, NetIcons icon, String label, int count, boolean selected,
                           boolean enabled, float x, float centerY) {
        Ui6Canvas c = ui.c();
        boolean six = GuiUx.six();
        float left = six ? x + 15.0F : x;
        float width = six ? RAIL - 30.0F : RAIL;
        float top = centerY - 14.5F;
        Ui6Input.State state = ui.widget("hub.nav." + id, left, top, width, 29.0F);
        float hover = enabled ? ui.hover("hub.nav." + id, state.hovered()) : 0.0F;
        int ink;
        if (selected) {
            if (six) {
                c.shadow(left, top, width, 29.0F, NetStyle.buttonRadius(29.0F), NetStyle.panelShadow());
                c.roundRect(left, top, width, 29.0F, NetStyle.buttonRadius(29.0F), NetStyle.white());
                ink = NetStyle.accentInk();
            } else {
                c.rect(left, top, width, 29.0F, NetStyle.accent());
                ink = NetStyle.onDark();
            }
        } else {
            c.roundRect(left, top, width, 29.0F, six ? NetStyle.buttonRadius(29.0F) : 0.0F,
                    Ui6Color.mulAlpha(NetStyle.softHover(), hover));
            ink = enabled ? NetStyle.text() : Ui6Color.withAlpha(NetStyle.sub(), 0.6F);
        }

        float pad = six ? 16.0F : 25.0F;
        icon.draw(c, left + pad - (six ? 0.0F : 9.0F), centerY - 6.0F, 12.0F, selected ? ink
                : enabled ? NetStyle.bodyText() : Ui6Color.withAlpha(NetStyle.sub(), 0.6F));
        NetStyle.line(c, NetStyle.body(), label, left + pad + (six ? 16.0F : 7.0F), centerY, 11.3F, ink);
        if (count > 0) {
            countBadge(c, x + RAIL - 32.0F, centerY, String.valueOf(Math.min(99, count)), selected && !six);
        }

        return enabled && state.clicked();
    }

    /** The accent count: a circle in Jello 6, a small square in Jello 5. */
    private static void countBadge(Ui6Canvas c, float cx, float cy, String text, boolean onAccent) {
        float side = 14.7F;
        float w = Math.max(side, NetStyle.width(c, NetStyle.medium(), text, 9.5F) + 8.0F);
        int fill = onAccent ? NetStyle.onDark() : NetStyle.accent();
        int ink = onAccent ? NetStyle.accent() : NetStyle.onDark();
        c.roundRect(cx - w / 2.0F, cy - side / 2.0F, w, side, GuiUx.six() ? side / 2.0F : 2.5F, fill);
        NetStyle.line(c, NetStyle.medium(), text, cx, cy, 9.5F, ink, Ui6Canvas.Align.CENTER);
    }

    // ------------------------------------------------------------------------------------------------ Home

    private void drawHome(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        List<Friend> friends = this.client.friends();
        int inGame = 0;
        for (Friend friend : friends) {
            if (friend.presence().state() == State.IN_GAME) {
                inGame++;
            }
        }

        title(c, JelloText.t("orbit.hub.home", "Home"), JelloText.t("orbit.hub.homeSub", "{0} in orbit · {1} in game", OrbitMenuButton.inOrbit(this.client), inGame), x, y);
        float add = Ui6Widgets.buttonWidth(kit(), Ui6Icon.PLUS, JelloText.t("orbit.hub.addFriend", "Add friend"), 26.0F);
        if (Ui6Widgets.button(kit(), "hub.add", Ui6Icon.PLUS, JelloText.t("orbit.hub.addFriend", "Add friend"), x + MAIN_W - add, y + 44.0F, add, 26.0F,
                ButtonKind.SECONDARY)) {
            FriendsScreen screen = new FriendsScreen(this);
            this.minecraft.gui.setScreen(screen);
            screen.showAdd();
            return;
        }

        List<Invite> invites = this.client.invites();
        float left = y + 85.0F;
        if (!invites.isEmpty()) {
            drawInvite(ui, invites.getFirst(), x, left, 370.0F);
            left += 132.0F;
        }

        drawPlaying(ui, friends, x, left, 370.0F, y + 510.0F - left);
        float right = x + 383.0F;
        drawRequests(ui, right, y + 85.0F, 284.0F);
        drawPartyCard(ui, right, y + 210.0F, 284.0F);
        drawMessages(ui, friends, right, y + 299.0F, 284.0F, 211.0F);

        float tile = y + 525.0F;
        int worn = 0;
        String wornLine = "";
        for (CosmeticCategory category : new CosmeticCategory[]{CosmeticCategory.WINGS, CosmeticCategory.HATS,
                CosmeticCategory.CAPES, CosmeticCategory.HALOS, CosmeticCategory.PETS}) {
            var cosmetic = CosmeticStore.equipped(category);
            if (cosmetic != null) {
                wornLine += (worn++ == 0 ? "" : ", ") + cosmetic.name();
            }
        }

        if (tile(ui, "profile", NetIcons.USER, JelloText.t("orbit.hub.yourProfile", "Your profile"), JelloText.t("orbit.hub.tileProfileSub", "How friends see you"), x, tile)) {
            openProfile();
        }

        if (tile(ui, "skins", NetIcons.SHIRT, JelloText.t("orbit.hub.skins", "Skins"), JelloText.t("orbit.hub.tileSkinsSub", "Your skin library"), x + 169.3F, tile)) {
            openSkins();
        }

        if (tile(ui, "wardrobe", NetIcons.SPARKLE, JelloText.t("orbit.hub.wardrobe", "Wardrobe"), worn == 0 ? JelloText.t("orbit.hub.tileWardrobeSub", "Wings, capes, hats, emotes") : wornLine,
                x + 338.7F, tile)) {
            openWardrobe();
        }

        NetworkConfig.Account choices = this.client.choices();
        int shared = (choices.appearOffline() ? 0 : 1) + (choices.showServer() ? 1 : 0) + (choices.sharePosition() ? 1 : 0)
                + (choices.showCosmetics() ? 1 : 0) + (choices.cloudSync() ? 1 : 0);
        if (tile(ui, "privacy", NetIcons.SHIELD, JelloText.t("orbit.hub.privacy", "Privacy"), JelloText.t("orbit.hub.tilePrivacySub", "{0} of 5 shared", shared), x + 508.0F, tile)) {
            this.page = Page.PRIVACY;
        }
    }

    private void title(Ui6Canvas c, String title, @Nullable String sub, float x, float y) {
        if (inHub()) {
            return;
        }

        NetStyle.line(c, NetStyle.body(), title, x, y + 38.0F, 27.0F, NetStyle.text());
        if (sub != null) {
            NetStyle.line(c, NetStyle.body(), sub, x, y + 63.0F, 11.3F, NetStyle.sub());
        }
    }

    private static void caption(Ui6Canvas c, String text, float x, float centerY, int color) {
        NetStyle.line(c, NetStyle.medium(), text, x, centerY, 8.7F, color);
    }

    private void drawInvite(NetStyle.Ui ui, Invite invite, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        c.roundRect(x, y, w, 119.0F, NetStyle.cardRadius(), NetStyle.accentWash());
        caption(c, JelloText.t("orbit.hub.partyInvite", "PARTY INVITE"), x + 14.0F, y + 20.0F, NetStyle.sub());
        NetStyle.line(c, NetStyle.body(), ago(invite.expiresAt() - 60_000L), x + w - 14.0F, y + 20.0F, 9.5F, NetStyle.sub(),
                Ui6Canvas.Align.RIGHT);
        Avatars.draw(c, invite.from().uuid(), x + 14.0F, y + 36.0F, 37.0F, NetStyle.avatarRadius(37.0F), -1);
        NetStyle.statusDot(c, x + 48.0F, y + 70.0F, 7.0F, State.IN_GAME, NetStyle.accentWash());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.invite.invitedYou", "{0} invited you", invite.from().name()), x + 62.0F, y + 47.0F, 13.3F, NetStyle.text());
        String where = invite.server() == null ? JelloText.t("orbit.hub.theirParty", "Their party") : invite.server().name();
        NetStyle.line(c, NetStyle.body(), where, x + 62.0F, y + 64.0F, 10.0F, NetStyle.sub());
        float decline = 58.0F;
        float accept = 55.0F;
        if (Ui6Widgets.button(kit(), "hub.invite.decline", JelloText.t("orbit.hub.decline", "Decline"), x + w - 14.0F - decline, y + 41.0F, decline, 27.0F,
                ButtonKind.SECONDARY)) {
            this.client.declineInvite(invite);
        }

        if (Ui6Widgets.button(kit(), "hub.invite.accept", JelloText.t("orbit.hub.accept", "Accept"), x + w - 14.0F - decline - 8.0F - accept, y + 41.0F, accept,
                27.0F, ButtonKind.PRIMARY)) {
            this.client.acceptInvite(invite);
        }

        NetIcons.MAP.draw(c, x + 20.0F, y + 89.0F, 10.0F, NetStyle.sub());
        String server = invite.server() == null ? JelloText.t("orbit.hub.theirServer", "their server") : invite.server().name();
        List<String> lines = c.wrap(NetStyle.body(), JelloText.t("orbit.hub.acceptConnects", "Accept connects you to {0}. Live positions and Ping here start once you are in their world.", server), NetStyle.size(9.5F), w - 50.0F, 2);
        for (int i = 0; i < lines.size(); i++) {
            NetStyle.line(c, NetStyle.body(), lines.get(i), x + 32.0F, y + 94.0F + i * 12.0F, 9.5F, NetStyle.sub());
        }
    }

    private void drawPlaying(NetStyle.Ui ui, List<Friend> friends, float x, float y, float w, float h) {
        Ui6Canvas c = ui.c();
        c.roundRect(x, y, w, h, NetStyle.cardRadius(), NetStyle.soft());
        caption(c, JelloText.t("orbit.hub.playingNow", "FRIENDS PLAYING NOW"), x + 14.0F, y + 20.0F, NetStyle.sub());
        if (link(ui, "hub.allfriends", JelloText.t("orbit.hub.allFriends", "All friends"), x + w - 14.0F, y + 20.0F)) {
            openFriends();
            return;
        }

        List<Friend> online = new ArrayList<>();
        List<Friend> offline = new ArrayList<>();
        for (Friend friend : friends) {
            (friend.presence().state() == State.OFFLINE ? offline : online).add(friend);
        }

        float row = y + 36.0F;
        int fit = Math.max(0, (int) ((h - 36.0F - 44.0F) / 38.7F));
        if (online.isEmpty()) {
            NetStyle.line(c, NetStyle.body(), friends.isEmpty() ? JelloText.t("orbit.hub.noFriends", "No friends yet. Add one by their Minecraft name.")
                    : JelloText.t("orbit.hub.noneOnline", "No friends online right now."), x + 14.0F, row + 14.0F, 10.0F, NetStyle.sub());
        }

        for (int i = 0; i < Math.min(fit, online.size()); i++) {
            Friend friend = online.get(i);
            Avatars.draw(c, friend.uuid(), x + 14.0F, row, 29.0F, NetStyle.avatarRadius(29.0F), -1);
            NetStyle.statusDot(c, x + 41.0F, row + 27.0F, 6.0F, friend.presence().state(), NetStyle.soft());
            NetStyle.line(c, NetStyle.body(), friend.name(), x + 53.0F, row + 8.0F, 11.3F, NetStyle.text());
            String place = Describe.place(friend.presence());
            if (invitedBy(friend.uuid())) {
                place = JelloText.t("orbit.hub.placeInInvite", "{0} · in your invite", place);
            }

            NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(place, NetStyle.size(9.5F), w - 120.0F), x + 53.0F,
                    row + 22.0F, 9.5F, NetStyle.sub());
            ServerRef server = friend.presence().server();
            boolean join = friend.presence().state() == State.IN_GAME && server != null && !server.address().isEmpty();
            String label = join ? JelloText.t("orbit.hub.join", "Join") : JelloText.t("orbit.hub.invite", "Invite");
            float bw = 42.0F;
            if (Ui6Widgets.button(kit(), "hub.play." + friend.uuid(), label, x + w - 14.0F - bw, row + 2.0F, bw, 24.0F,
                    join ? ButtonKind.PRIMARY : ButtonKind.SECONDARY)) {
                if (join) {
                    this.client.connect(server);
                } else {
                    this.client.invite(friend);
                }
            }

            row += 38.7F;
        }

        if (!offline.isEmpty()) {
            float line = y + h - 34.0F;
            c.rect(x + 14.0F, line, w - 28.0F, 1.0F, NetStyle.divider());
            float face = x + 14.0F;
            for (int i = 0; i < Math.min(2, offline.size()); i++) {
                Avatars.draw(c, offline.get(i).uuid(), face, line + 9.0F, 16.0F, NetStyle.avatarRadius(16.0F), 0x90FFFFFF);
                face += 11.0F;
            }

            String names = offline.size() == 1 ? JelloText.t("orbit.hub.offlineOne", "{0} is offline", offline.getFirst().name())
                    : offline.size() == 2 ? JelloText.t("orbit.hub.offlineTwo", "{0} and {1} are offline", offline.get(0).name(), offline.get(1).name())
                    : JelloText.t("orbit.hub.offlineMany", "{0} and {1} more are offline", offline.get(0).name(), offline.size() - 1);
            NetStyle.line(c, NetStyle.body(), names, face + 14.0F, line + 17.0F, 10.0F, NetStyle.sub());
        }
    }

    private boolean invitedBy(UUID uuid) {
        for (Invite invite : this.client.invites()) {
            if (invite.from().uuid().equals(uuid)) {
                return true;
            }
        }

        return false;
    }

    private void drawRequests(NetStyle.Ui ui, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        List<FriendRequest> requests = this.client.incoming();
        c.roundRect(x, y, w, 112.0F, NetStyle.cardRadius(), NetStyle.soft());
        caption(c, requests.isEmpty() ? JelloText.t("orbit.hub.requestsNone", "FRIEND REQUESTS") : requests.size() == 1 ? JelloText.t("orbit.hub.requestsOne", "1 FRIEND REQUEST")
                : JelloText.t("orbit.hub.requestsMany", "{0} FRIEND REQUESTS", requests.size()), x + 14.0F, y + 20.0F, NetStyle.sub());
        if (requests.isEmpty()) {
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.noRequests", "No requests waiting."), x + 14.0F, y + 52.0F, 10.0F, NetStyle.sub());
            return;
        }

        float row = y + 35.0F;
        for (int i = 0; i < Math.min(2, requests.size()); i++) {
            FriendRequest request = requests.get(i);
            Avatars.draw(c, request.from().uuid(), x + 14.0F, row, 27.0F, NetStyle.avatarRadius(27.0F), -1);
            NetStyle.line(c, NetStyle.body(), request.from().name(), x + 50.0F, row + 6.0F, 11.3F, NetStyle.text());
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.asked", "Asked {0}", ago(request.createdAt())), x + 50.0F, row + 21.0F, 9.3F,
                    NetStyle.sub());
            if (NetStyle.iconButton(kit(), "hub.req.ok." + request.id(), x + w - 55.0F, row + 1.0F, 24.0F, NetIcons.CHECK,
                    13.0F, ButtonKind.PRIMARY, NetStyle.onDark())) {
                this.client.acceptRequest(request);
            }

            if (NetStyle.iconButton(kit(), "hub.req.no." + request.id(), x + w - 27.0F, row + 1.0F, 24.0F, NetIcons.CLOSE,
                    12.0F, ButtonKind.GHOST, NetStyle.text())) {
                this.client.declineRequest(request);
            }

            row += 37.0F;
        }
    }

    private void drawPartyCard(NetStyle.Ui ui, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        c.roundRect(x, y, w, 76.0F, NetStyle.cardRadius(), NetStyle.soft());
        caption(c, JelloText.t("orbit.hub.partyCaption", "PARTY"), x + 14.0F, y + 19.0F, NetStyle.sub());
        Party party = this.client.party();
        if (party == null) {
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.notInParty", "Not in a party"), x + 14.0F, y + 41.0F, 11.3F, NetStyle.text());
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.inviteJoin", "Friends you invite join your server."), x + 14.0F, y + 56.0F, 9.3F,
                    NetStyle.sub());
            float bw = Ui6Widgets.buttonWidth(kit(), null, JelloText.t("orbit.hub.startParty", "Start a party"), 24.0F);
            if (Ui6Widgets.button(kit(), "hub.party.start", JelloText.t("orbit.hub.startParty", "Start a party"), x + w - 14.0F - bw, y + 36.0F, bw, 24.0F,
                    ButtonKind.SECONDARY)) {
                openFriends();
            }

            return;
        }

        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.inYourParty", "{0} in your party", party.members().size()), x + 14.0F, y + 41.0F, 11.3F,
                NetStyle.text());
        String where = party.server() == null ? JelloText.t("orbit.hub.noServerYet", "No server yet") : party.server().name();
        NetStyle.line(c, NetStyle.body(), where, x + 14.0F, y + 56.0F, 9.3F, NetStyle.sub());
        float face = x + w - 14.0F - 22.0F;
        List<Member> members = party.members();
        for (int i = Math.min(4, members.size()) - 1; i >= 0; i--) {
            c.roundRect(face - 1.5F, y + 35.5F, 25.0F, 25.0F, NetStyle.avatarRadius(25.0F), NetStyle.soft());
            Avatars.draw(c, members.get(i).uuid(), face, y + 37.0F, 22.0F, NetStyle.avatarRadius(22.0F), -1);
            face -= 16.0F;
        }

        if (link(ui, "hub.party.open", JelloText.t("orbit.hub.open", "Open"), x + w - 14.0F, y + 19.0F)) {
            this.page = Page.PARTY;
        }
    }

    private void drawMessages(NetStyle.Ui ui, List<Friend> friends, float x, float y, float w, float h) {
        Ui6Canvas c = ui.c();
        c.roundRect(x, y, w, h, NetStyle.cardRadius(), NetStyle.soft());
        caption(c, JelloText.t("orbit.hub.messagesCaption", "MESSAGES"), x + 14.0F, y + 20.0F, NetStyle.sub());
        if (link(ui, "hub.messages.open", JelloText.t("orbit.hub.open", "Open"), x + w - 14.0F, y + 20.0F)) {
            openMessages();
            return;
        }

        List<Friend> rows = new ArrayList<>();
        for (Friend friend : friends) {
            if (friend.unread() > 0) {
                rows.add(friend);
            }
        }

        for (Friend friend : friends) {
            if (friend.unread() == 0 && !this.client.thread(friend.uuid()).isEmpty()) {
                rows.add(friend);
            }
        }

        if (rows.isEmpty()) {
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.noMessages", "No messages yet."), x + 14.0F, y + 52.0F, 10.0F, NetStyle.sub());
            return;
        }

        float row = y + 36.0F;
        for (int i = 0; i < Math.min(4, rows.size()); i++) {
            Friend friend = rows.get(i);
            Ui6Input.State state = ui.widget("hub.msg." + friend.uuid(), x + 6.0F, row - 3.0F, w - 12.0F, 34.0F);
            c.roundRect(x + 6.0F, row - 3.0F, w - 12.0F, 34.0F, NetStyle.buttonRadius(34.0F),
                    Ui6Color.mulAlpha(NetStyle.softHover(), ui.hover("hub.msg." + friend.uuid(), state.hovered())));
            Avatars.draw(c, friend.uuid(), x + 14.0F, row, 27.0F, NetStyle.avatarRadius(27.0F), -1);
            NetStyle.statusDot(c, x + 38.0F, row + 25.0F, 5.0F, friend.presence().state(), NetStyle.soft());
            NetStyle.line(c, NetStyle.body(), friend.name(), x + 50.0F, row + 6.0F, 11.3F, NetStyle.text());
            NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(preview(friend), NetStyle.size(9.5F), w - 80.0F),
                    x + 50.0F, row + 21.0F, 9.5F, NetStyle.sub());
            if (friend.unread() > 0) {
                c.circle(x + w - 18.0F, row + 13.0F, 3.3F, NetStyle.accent());
            }

            if (state.clicked()) {
                this.minecraft.gui.setScreen(FriendsScreen.openThread(friend.uuid(), this));
                return;
            }

            row += 37.0F;
        }
    }

    private String preview(Friend friend) {
        List<Message> thread = this.client.thread(friend.uuid());
        if (!thread.isEmpty()) {
            Message last = thread.getLast();
            return (this.client.isMe(last.from()) ? JelloText.t("orbit.hub.youPrefix", "You: ") : "") + last.text();
        }

        return friend.unread() == 1 ? JelloText.t("orbit.hub.newMessageOne", "1 new message") : JelloText.t("orbit.hub.newMessageMany", "{0} new messages", friend.unread());
    }

    /** One of the four tiles along the bottom of Home; true when clicked. */
    private boolean tile(NetStyle.Ui ui, String id, NetIcons icon, String title, String sub, float x, float y) {
        Ui6Canvas c = ui.c();
        float w = 159.0F;
        Ui6Input.State state = ui.widget("hub.tile." + id, x, y, w, 50.0F);
        float hover = ui.hover("hub.tile." + id, state.hovered());
        c.roundRect(x, y, w, 50.0F, NetStyle.cardRadius() * 0.8F, Ui6Color.lerp(NetStyle.white(), NetStyle.soft(), hover), 1.0F,
                NetStyle.divider());
        c.roundRect(x + 13.0F, y + 11.5F, 27.0F, 27.0F, NetStyle.cardRadius() * 0.5F, NetStyle.accentWash());
        icon.draw(c, x + 19.5F, y + 18.0F, 14.0F, NetStyle.accentInk());
        NetStyle.line(c, NetStyle.body(), title, x + 49.0F, y + 19.0F, 10.7F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(sub, NetStyle.size(9.0F), w - 58.0F), x + 49.0F, y + 33.0F,
                9.0F, NetStyle.sub());
        return state.clicked();
    }

    /** A right-aligned accent text link; true when clicked. */
    private static boolean link(NetStyle.Ui ui, String id, String label, float right, float centerY) {
        Ui6Canvas c = ui.c();
        float w = NetStyle.width(c, NetStyle.body(), label, 10.0F);
        Ui6Input.State state = ui.widget(id, right - w - 4.0F, centerY - 8.0F, w + 8.0F, 16.0F);
        int color = Ui6Color.lerp(NetStyle.accentInk(), NetStyle.accent(), ui.hover(id, state.hovered()));
        NetStyle.line(c, NetStyle.body(), label, right, centerY, 10.0F, color, Ui6Canvas.Align.RIGHT);
        return state.clicked();
    }

    private static String ago(long at) {
        long minutes = Math.max(0L, (System.currentTimeMillis() - at) / 60_000L);
        if (minutes < 1) {
            return JelloText.t("orbit.hub.agoNow", "just now");
        }

        if (minutes < 60) {
            return JelloText.t("orbit.hub.agoMin", "{0} min ago", minutes);
        }

        long hours = minutes / 60;
        return hours < 24 ? JelloText.t("orbit.hub.agoHour", "{0} h ago", hours) : hours / 24 == 1 ? JelloText.t("orbit.hub.agoDay", "1 day ago") : JelloText.t("orbit.hub.agoDays", "{0} days ago", hours / 24);
    }

    // ------------------------------------------------------------------------------------------------ the Join step

    private void drawJoin(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        boolean able = this.client.signInPossible();
        caption(c, JelloText.t("orbit.hub.notJoinedYet", "NOT JOINED YET"), x + 2.0F, y + 31.0F, NetStyle.accentInk());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.joinOrbit", "Join Orbit"), x + 2.0F, y + 56.0F, 27.0F, NetStyle.text());
        paragraph(c, JelloText.t("orbit.hub.joinIntro", "Friends, parties, one-click join and cosmetics other Jello users can see. It is optional, and Jello works the same without it."), x + 2.0F, y + 84.0F, 541.0F);

        float row = y + 123.0F;
        Minecraft mc = Minecraft.getInstance();
        c.roundRect(x + 2.0F, row, 662.0F, 46.0F, NetStyle.cardRadius(), NetStyle.white(), 1.0F, NetStyle.divider());
        Avatars.draw(c, mc.getUser().getProfileId(), x + 15.0F, row + 10.0F, 27.0F, NetStyle.avatarRadius(27.0F), -1);
        NetStyle.line(c, NetStyle.body(), mc.getUser().getName(), x + 51.0F, row + 16.0F, 11.3F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), able ? JelloText.t("orbit.hub.accountNote", "Minecraft account from the launcher. No password is typed into Jello.")
                        : JelloText.t("orbit.hub.needLauncher", "Start the game from the Jello launcher with a Microsoft account to use Orbit."), x + 51.0F,
                row + 31.0F, 9.3F, NetStyle.sub());
        if (able) {
            NetIcons.CHECK.draw(c, x + 637.0F, row + 16.0F, 14.0F, NetStyle.online());
        }

        NetworkConfig.Account d = this.draft;
        float top = y + 183.0F;
        c.push();
        if (!able) {
            c.opacity(0.5F);
        }

        boolean offline = share(ui, "offline", NetIcons.EYE_OFF, JelloText.t("orbit.hub.appearOffline", "Appear offline"), JelloText.t("orbit.hub.appearOfflineSub", "Friends see you as offline. You still see them."),
                d.appearOffline(), able, x + 2.0F, top);
        boolean server = share(ui, "server", NetIcons.SERVER, JelloText.t("orbit.hub.showServer", "Show my server to friends"),
                JelloText.t("orbit.hub.showServerSub", "Friends see your server and dimension, never your coordinates."), d.showServer(), able, x + 2.0F,
                top + 54.7F);
        boolean legit = NetworkClient.legit();
        boolean position = share(ui, "position", NetIcons.PIN, JelloText.t("orbit.hub.sharePosition", "Share my position with my party"), legit
                        ? JelloText.t("orbit.hub.sharePositionLegit", "In Jello Legit, only on the servers you allow. Each starts off.")
                        : JelloText.t("orbit.hub.sharePositionSub", "Only your party sees where you are, and only while you are in it."), d.sharePosition(),
                able, x + 2.0F, top + 109.3F);
        boolean cosmetics = share(ui, "cosmetics", NetIcons.SPARKLE, JelloText.t("orbit.hub.showCosmetics", "Show my cosmetics to Jello users"),
                JelloText.t("orbit.hub.showCosmeticsSub", "Wings, capes and emotes. Everyone else sees your normal skin."), d.showCosmetics(), able, x + 2.0F,
                top + 164.0F);
        c.pop();
        this.draft = new NetworkConfig.Account(false, offline, server, position, cosmetics,
                d.cloudSync());

        float box = y + 409.0F;
        c.roundRect(x + 2.0F, box, 662.0F, 49.0F, NetStyle.cardRadius(), 0, 1.0F, NetStyle.divider());
        String first = JelloText.t("orbit.hub.pressJoin", "Nothing is sent until you press Join. ");
        float lead = NetStyle.line(c, NetStyle.medium(), first, x + 15.0F, box + 16.0F, 10.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.keeps1", "Orbit keeps your Minecraft name and your choices. It never keeps passwords,"),
                x + 15.0F + lead, box + 16.0F, 10.0F, NetStyle.sub());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.keeps2", "tokens or chat from servers. Cloud sync stays off until you turn it on in Privacy."),
                x + 15.0F, box + 32.0F, 10.0F, NetStyle.sub());

        if (inHub()) {
            // Skins and the Wardrobe are in the hub's own menu.
            if (able && Ui6Widgets.button(kit(), "hub.join", JelloText.t("orbit.hub.joinOrbit", "Join Orbit"), x + 564.0F, y + 476.0F, 100.0F,
                    32.0F, ButtonKind.PRIMARY)) {
                join();
            }

            return;
        }

        caption(c, JelloText.t("orbit.hub.worksWithout", "WORKS WITHOUT JOINING"), x + 2.0F, y + 476.0F, NetStyle.sub());
        if (wideTile(ui, "join.skins", NetIcons.SHIRT, JelloText.t("orbit.hub.skins", "Skins"), JelloText.t("orbit.hub.wideSkinsSub", "Your skin library, on this computer"), x + 2.0F, y + 488.0F)) {
            openSkins();
        }

        if (wideTile(ui, "join.wardrobe", NetIcons.SPARKLE, JelloText.t("orbit.hub.wardrobeEmotes", "Wardrobe and emotes"), JelloText.t("orbit.hub.wideWardrobeSub", "Others see them only after you join"),
                x + 337.0F, y + 488.0F)) {
            openWardrobe();
        }

        float buttons = y + 545.0F;
        if (Ui6Widgets.button(kit(), "hub.join.later", JelloText.t("orbit.hub.notNow", "Not now"), x + 504.0F, buttons, 72.0F, 30.0F, ButtonKind.SECONDARY)) {
            onClose();
            return;
        }

        if (able && Ui6Widgets.button(kit(), "hub.join", JelloText.t("orbit.hub.joinOrbit", "Join Orbit"), x + 584.0F, buttons, 80.0F, 30.0F,
                ButtonKind.PRIMARY)) {
            join();
        }
    }

    private void join() {
        this.client.join(new NetworkConfig.Account(true, this.draft.appearOffline(), this.draft.showServer(),
                this.draft.sharePosition(), this.draft.showCosmetics(), this.draft.cloudSync()));
    }

    private static void paragraph(Ui6Canvas c, String text, float x, float firstCenterY, float width) {
        List<String> lines = c.wrap(NetStyle.body(), text, NetStyle.size(11.3F), width, 3);
        for (int i = 0; i < lines.size(); i++) {
            NetStyle.line(c, NetStyle.body(), lines.get(i), x, firstCenterY + i * 16.7F, 11.3F, NetStyle.sub());
        }
    }

    /** A switch row as on the Join step and in Privacy; returns the switch's value after this frame. */
    private boolean share(NetStyle.Ui ui, String id, NetIcons icon, String name, String text, boolean on, boolean able,
                          float x, float y) {
        Ui6Canvas c = ui.c();
        c.roundRect(x, y, 662.0F, 47.0F, NetStyle.cardRadius(), NetStyle.soft());
        c.roundRect(x + 12.0F, y + 9.0F, 29.0F, 29.0F, NetStyle.cardRadius() * 0.6F, NetStyle.white());
        icon.draw(c, x + 19.0F, y + 16.0F, 15.0F, NetStyle.accentInk());
        NetStyle.line(c, NetStyle.body(), name, x + 52.0F, y + 17.0F, 11.3F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), text, x + 52.0F, y + 32.0F, 9.3F, NetStyle.sub());
        float tx = x + 662.0F - 16.0F - Ui6Controls.toggleWidth();
        float ty = y + (47.0F - Ui6Controls.toggleHeight()) / 2.0F;
        if (!able) {
            // A dead switch: drawn as it is, not clickable.
            c.push();
            c.opacity(0.5F);
            float knob = Ui6Controls.toggleHeight();
            c.roundRect(tx, ty, Ui6Controls.toggleWidth(), knob, knob / 2.0F, on ? NetStyle.accent() : NetStyle.divider());
            c.circle(on ? tx + Ui6Controls.toggleWidth() - knob / 2.0F : tx + knob / 2.0F, ty + knob / 2.0F, knob * 0.4F,
                    NetStyle.white());
            c.pop();
            return on;
        }

        return Ui6Controls.toggle(kit(), "hub.share." + id, on, tx, ty);
    }

    private boolean wideTile(NetStyle.Ui ui, String id, NetIcons icon, String title, String sub, float x, float y) {
        Ui6Canvas c = ui.c();
        float w = 327.0F;
        Ui6Input.State state = ui.widget("hub." + id, x, y, w, 43.0F);
        float hover = ui.hover("hub." + id, state.hovered());
        c.roundRect(x, y, w, 43.0F, NetStyle.cardRadius() * 0.8F, Ui6Color.lerp(NetStyle.white(), NetStyle.soft(), hover), 1.0F,
                NetStyle.divider());
        c.roundRect(x + 11.0F, y + 8.0F, 27.0F, 27.0F, NetStyle.cardRadius() * 0.5F, NetStyle.accentWash());
        icon.draw(c, x + 17.5F, y + 14.5F, 14.0F, NetStyle.accentInk());
        NetStyle.line(c, NetStyle.body(), title, x + 47.0F, y + 15.0F, 10.7F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), sub, x + 47.0F, y + 29.0F, 9.0F, NetStyle.sub());
        NetIcons.ARROW_RIGHT.draw(c, x + w - 24.0F, y + 16.0F, 11.0F, NetStyle.sub());
        return state.clicked();
    }

    // ------------------------------------------------------------------------------------------------ Party

    private void drawParty(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        Party party = this.client.party();
        title(c, JelloText.t("orbit.hub.party", "Party"), party == null ? JelloText.t("orbit.hub.notInParty", "Not in a party") : JelloText.t("orbit.hub.inYourParty", "{0} in your party", party.members().size()), x, y);
        float ow = Ui6Widgets.buttonWidth(kit(), null, JelloText.t("orbit.hub.partyListOptions", "Party list options"), 26.0F);
        // In the hub it stands in the bottom corner: the tabs are where the title was.
        float oy = inHub() ? JelloHub.pane(kit().density()).y() + JelloHub.pane(kit().density()).h() - 34.0F : y + 37.0F;
        if (Ui6Widgets.button(kit(), "hub.party.list", JelloText.t("orbit.hub.partyListOptions", "Party list options"), inHub() ? x : x + this.mainW - ow, oy, ow, 26.0F,
                ButtonKind.SECONDARY)) {
            PartyListOptionsScreen.open(this);
            return;
        }
        float top = y + 85.0F;
        for (Invite invite : this.client.invites()) {
            if (top > y + 400.0F) {
                break;
            }

            drawInvite(ui, invite, x, top, this.mainW);
            top += 132.0F;
        }

        if (party == null) {
            c.roundRect(x, top, this.mainW, 76.0F, NetStyle.cardRadius(), NetStyle.soft());
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.startFromFriends", "Start one from Friends"), x + 14.0F, top + 28.0F, 11.3F, NetStyle.text());
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.startFromFriendsSub", "Invite a friend and they join your server. In a world, the party sees each other on the Atlas and the HUD."), x + 14.0F, top + 46.0F, 9.5F, NetStyle.sub());
            float bw = Ui6Widgets.buttonWidth(kit(), null, JelloText.t("orbit.hub.openFriends", "Open Friends"), 26.0F);
            if (Ui6Widgets.button(kit(), "hub.party.friends", JelloText.t("orbit.hub.openFriends", "Open Friends"), x + this.mainW - 14.0F - bw, top + 24.0F, bw, 26.0F,
                    ButtonKind.SECONDARY)) {
                openFriends();
            }

            return;
        }

        float h = 44.0F + party.members().size() * 38.7F;
        c.roundRect(x, top, this.mainW, h, NetStyle.cardRadius(), NetStyle.soft());
        String where = party.server() == null ? JelloText.t("orbit.hub.noServerYet", "No server yet") : party.server().name();
        caption(c, JelloText.t("orbit.hub.members", "MEMBERS · {0}", where.toUpperCase(java.util.Locale.ROOT)), x + 14.0F, top + 20.0F, NetStyle.sub());
        float row = top + 36.0F;
        for (Member member : party.members()) {
            Avatars.draw(c, member.uuid(), x + 14.0F, row, 29.0F, NetStyle.avatarRadius(29.0F), member.online() ? -1 : 0x90FFFFFF);
            String name = this.client.isMe(member.uuid()) ? JelloText.t("orbit.hub.memberYou", "{0} (you)", member.name()) : member.name();
            NetStyle.line(c, NetStyle.body(), name, x + 53.0F, row + 8.0F, 11.3F, NetStyle.text());
            boolean leader = member.uuid().equals(party.leader());
            NetStyle.line(c, NetStyle.body(), leader ? JelloText.t("orbit.hub.leader", "Leader") : member.online() ? JelloText.t("orbit.hub.inParty", "In the party") : JelloText.t("orbit.hub.away", "Away"), x + 53.0F,
                    row + 22.0F, 9.5F, NetStyle.sub());
            if (leader) {
                NetIcons.CROWN.draw(c, x + this.mainW - 30.0F, row + 8.0F, 13.0F, NetStyle.warning());
            }

            row += 38.7F;
        }

        float bw = Ui6Widgets.buttonWidth(kit(), null, JelloText.t("orbit.hub.leaveParty", "Leave party"), 26.0F);
        if (Ui6Widgets.button(kit(), "hub.party.leave", JelloText.t("orbit.hub.leaveParty", "Leave party"), x + this.mainW - bw, top + h + 14.0F, bw, 26.0F,
                ButtonKind.SECONDARY)) {
            this.client.leaveParty();
        }

        ServerRef server = party.server();
        if (server != null && !server.address().isEmpty()) {
            float jw = Ui6Widgets.buttonWidth(kit(), null, JelloText.t("orbit.hub.joinTheirServer", "Join their server"), 26.0F);
            if (Ui6Widgets.button(kit(), "hub.party.join", JelloText.t("orbit.hub.joinTheirServer", "Join their server"), x + this.mainW - bw - 10.0F - jw, top + h + 14.0F,
                    jw, 26.0F, ButtonKind.PRIMARY)) {
                this.client.connect(server);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ Privacy

    private void drawPrivacy(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        title(c, JelloText.t("orbit.hub.privacyVisibility", "Privacy and visibility"), JelloText.t("orbit.hub.privacySub", "What friends and other Jello users see"), x, y);
        NetworkConfig.Account d = this.client.choices();
        float top = y + 85.0F;
        boolean offline = share(ui, "p.offline", NetIcons.EYE_OFF, JelloText.t("orbit.hub.appearOffline", "Appear offline"),
                JelloText.t("orbit.hub.appearOfflineSub", "Friends see you as offline. You still see them."), d.appearOffline(), true, x, top);
        boolean server = share(ui, "p.server", NetIcons.SERVER, JelloText.t("orbit.hub.showServer", "Show my server to friends"),
                JelloText.t("orbit.hub.showServerSub", "Friends see your server and dimension, never your coordinates."), d.showServer(), true, x, top + 54.7F);
        boolean legit = NetworkClient.legit();
        boolean position = share(ui, "p.position", NetIcons.PIN, JelloText.t("orbit.hub.sharePosition", "Share my position with my party"), legit
                        ? JelloText.t("orbit.hub.sharePositionLegitBelow", "In Jello Legit, only on the servers you allow in Jello Legit below.")
                        : JelloText.t("orbit.hub.sharePositionSub", "Only your party sees where you are, and only while you are in it."), d.sharePosition(),
                true, x, top + 109.3F);
        boolean cosmetics = share(ui, "p.cosmetics", NetIcons.SPARKLE, JelloText.t("orbit.hub.showCosmetics", "Show my cosmetics to Jello users"),
                JelloText.t("orbit.hub.showCosmeticsSub", "Wings, capes and emotes. Everyone else sees your normal skin."), d.showCosmetics(), true, x, top + 164.0F);
        boolean sync = share(ui, "p.sync", NetIcons.CLOUD, JelloText.t("orbit.hub.cloudSync", "Cloud sync"),
                JelloText.t("orbit.hub.cloudSyncSub", "Keeps your Jello setup in your account for your other computers. Off until you turn it on."),
                d.cloudSync(), true, x, top + 218.7F);
        int servers = LegitServers.all().size();
        if (action(ui, "legit", NetIcons.SERVER, "Jello Legit",
                servers == 0 ? JelloText.t("orbit.hub.legitSub", "Party positions per server in a Jello Legit profile")
                        : servers == 1 ? JelloText.t("orbit.hub.legitSubOne", "Party positions per server in a Jello Legit profile · 1 server decided")
                        : JelloText.t("orbit.hub.legitSubMany", "Party positions per server in a Jello Legit profile · {0} servers decided", servers), false, x,
                top + 273.4F)) {
            this.page = Page.LEGIT;
        }
        if (offline != d.appearOffline()) {
            this.client.setAppearOffline(offline);
        }

        if (server != d.showServer()) {
            this.client.setShowServer(server);
        }

        if (position != d.sharePosition()) {
            this.client.setSharePosition(position);
        }

        if (cosmetics != d.showCosmetics()) {
            this.client.setShowCosmetics(cosmetics);
        }

        if (sync != d.cloudSync()) {
            this.client.setCloudSync(sync);
        }

        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.launcherSame", "The launcher shows the same switches. A change here is saved at once."), x,
                top + 345.0F, 9.5F, NetStyle.sub());
    }

    /**
     * Privacy > Jello Legit (board LegitSwitch, "Orbit > Privacy and visibility"): every server decided so far with its
     * switch, the ones whose rules ban maps locked off, and "Ask when I join a party on a new server".
     */
    private void drawLegit(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        caption(c, JelloText.t("orbit.hub.legitCaption", "ORBIT · PRIVACY AND VISIBILITY"), x, y + 22.0F, NetStyle.accentInk());
        NetStyle.line(c, NetStyle.body(), "Jello Legit", x, y + 46.0F, 22.0F, NetStyle.text());
        String about = JelloText.t("orbit.hub.legitAbout", "In a Jello Legit profile, live party positions, shared pins and the party list start off on every server. Turn them on for the servers where your party plays, such as an SMP. Large servers whose rules ban minimaps stay off.");
        List<String> lines = c.wrap(NetStyle.body(), about, NetStyle.size(10.7F), MAIN_W - 20.0F, 3);
        for (int i = 0; i < lines.size(); i++) {
            NetStyle.line(c, NetStyle.body(), lines.get(i), x, y + 76.0F + i * 16.0F, 10.7F, NetStyle.sub());
        }

        float top = y + 76.0F + lines.size() * 16.0F + 8.0F;
        List<LegitServers.Entry> entries = LegitServers.all();
        if (entries.isEmpty()) {
            c.roundRect(x, top, MAIN_W, 47.0F, NetStyle.cardRadius(), NetStyle.soft());
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.legitNone", "No server decided yet. Orbit asks when you are in a party on a new server."),
                    x + 14.0F, top + 23.5F, 10.7F, NetStyle.sub());
            top += 55.0F;
        }

        int shown = 0;
        for (LegitServers.Entry entry : entries) {
            if (shown == 6) {
                NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.andMore", "and {0} more", entries.size() - 6), x + 14.0F, top + 8.0F, 9.5F,
                        NetStyle.sub());
                top += 20.0F;
                break;
            }

            boolean locked = ServerRules.restricted(entry.host());
            String sub = locked ? JelloText.t("orbit.hub.legitBanned", "Its rules ban minimaps and radars")
                    : entry.allowed() ? JelloText.t("orbit.hub.legitAllowed", "Allowed {0} · positions, pins and the party list", ago(entry.at()))
                    : entry.how() == LegitServers.How.NOT_NOW ? JelloText.t("orbit.hub.legitAskedOnce", "Asked once, not now")
                    : JelloText.t("orbit.hub.legitTurnedOff", "Turned off {0}", ago(entry.at()));
            boolean on = share(ui, "legit." + entry.host(), NetIcons.SERVER, entry.host(), sub, entry.allowed() && !locked,
                    !locked, x, top);
            if (!locked && on != entry.allowed()) {
                LegitServers.set(entry.host(), on, LegitServers.How.SWITCH);
                Toasts.closeAsk(entry.host());
            }

            top += 54.7F;
            shown++;
        }

        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.legitAsk", "Ask when I join a party on a new server"), x + 14.0F, top + 18.0F, 11.3F,
                NetStyle.text());
        boolean ask = LegitServers.ask();
        float tx = x + MAIN_W - 16.0F - Ui6Controls.toggleWidth();
        if (Ui6Controls.toggle(kit(), "hub.legit.ask", ask, tx, top + 18.0F - Ui6Controls.toggleHeight() / 2.0F) != ask) {
            LegitServers.setAsk(!ask);
        }
    }

    // ------------------------------------------------------------------------------------------------ Account

    private void drawAccount(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        title(c, JelloText.t("orbit.hub.account", "Account"), JelloText.t("orbit.hub.accountSub", "Sign-in stays the launcher's account"), x, y);
        Minecraft mc = Minecraft.getInstance();
        float top = y + 85.0F;
        c.roundRect(x, top, this.mainW, 46.0F, NetStyle.cardRadius(), NetStyle.white(), 1.0F, NetStyle.divider());
        UUID self = this.client.me() != null ? this.client.me().uuid() : mc.getUser().getProfileId();
        Avatars.draw(c, self, x + 13.0F, top + 10.0F, 27.0F, NetStyle.avatarRadius(27.0F), -1);
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.signedInAs", "Signed in as {0}", mc.getUser().getName()), x + 49.0F, top + 16.0F, 11.3F,
                NetStyle.text());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.accountNoteMs", "Microsoft account from the launcher. No password is typed into Jello."), x + 49.0F,
                top + 31.0F, 9.3F, NetStyle.sub());

        if (action(ui, "signout", NetIcons.LOGOUT, JelloText.t("orbit.hub.signOut", "Sign out of Orbit"),
                JelloText.t("orbit.hub.signOutSub", "Friends stop seeing you. Skins and Wardrobe keep working, and you can join again."), false, x, top + 60.0F)) {
            this.client.leave();
            this.page = Page.HOME;
            Toasts.notice(JelloText.t("orbit.hub.signedOut", "You signed out of Orbit."));
            return;
        }

        if (action(ui, "export", NetIcons.DOWNLOAD, JelloText.t("orbit.hub.download", "Download my data"),
                JelloText.t("orbit.hub.downloadSub", "Everything Orbit keeps about you, saved as a zip in the Jello folder."), false, x, top + 114.7F)) {
            this.client.exportData();
        }

        boolean armed = "delete".equals(this.armed);
        if (action(ui, "delete", NetIcons.CLOSE, armed ? JelloText.t("orbit.hub.deleteSure", "Click again to delete") : JelloText.t("orbit.hub.delete", "Delete my Orbit account"), armed
                        ? JelloText.t("orbit.hub.deleteSureSub", "This removes your friends, messages and choices from Orbit at once. It cannot be undone.")
                        : JelloText.t("orbit.hub.deleteSub", "Removes your Orbit account and everything in it. Your game files stay."), true, x,
                top + 169.3F)) {
            if (armed) {
                this.armed = null;
                this.page = Page.HOME;
                this.client.deleteAccount();
                return;
            }

            this.armed = "delete";
        }

        // The server in use: read only, the launcher changes it.
        NetworkConfig.Server server = this.client.orbitServer();
        String name;
        String text;
        switch (server.kind()) {
            case NONE -> {
                name = JelloText.t("orbit.hub.noServer", "No Orbit server");
                text = JelloText.t("orbit.hub.addInLauncher", "Add one in the launcher, Settings → Orbit.");
            }
            case REFUSED -> {
                name = JelloText.t("orbit.hub.serverRefused", "Orbit server address not allowed");
                text = JelloText.t("orbit.hub.httpsOnly", "Jello signs in over https, or http to this PC or your home network.");
            }
            default -> {
                name = JelloText.t("orbit.hub.serverName", "Orbit server: {0}", server.name());
                text = JelloText.t("orbit.hub.serverLine", "{0} · {1}. Change it in the launcher, Settings → Orbit.", server.host(), switch (server.kind()) {
                    case THIS_PC -> JelloText.t("orbit.hub.kindThisPc", "this PC");
                    case UNENCRYPTED -> JelloText.t("orbit.hub.kindUnencrypted", "not encrypted on your network");
                    default -> JelloText.t("orbit.hub.kindPrivate", "private");
                });
            }
        }

        row(ui, "server", NetIcons.SERVER, name, text, false, false, x, top + 224.0F);
    }

    /** An Account row; true when clicked. */
    private boolean action(NetStyle.Ui ui, String id, NetIcons icon, String name, String text, boolean danger, float x,
                           float y) {
        return row(ui, id, icon, name, text, danger, true, x, y);
    }

    /** An Account row; one that is not {@code clickable} has no hover and no arrow, and is never clicked. */
    private boolean row(NetStyle.Ui ui, String id, NetIcons icon, String name, String text, boolean danger,
                        boolean clickable, float x, float y) {
        Ui6Canvas c = ui.c();
        Ui6Input.@Nullable State state = clickable ? ui.widget("hub.account." + id, x, y, this.mainW, 47.0F) : null;
        float hover = state != null ? ui.hover("hub.account." + id, state.hovered()) : 0.0F;
        c.roundRect(x, y, this.mainW, 47.0F, NetStyle.cardRadius(),
                Ui6Color.lerp(NetStyle.soft(), danger ? NetStyle.dangerWash() : NetStyle.softHover(), hover));
        c.roundRect(x + 12.0F, y + 9.0F, 29.0F, 29.0F, NetStyle.cardRadius() * 0.6F, NetStyle.white());
        int ink = danger ? NetStyle.danger() : NetStyle.accentInk();
        icon.draw(c, x + 19.0F, y + 16.0F, 15.0F, ink);
        NetStyle.line(c, NetStyle.body(), name, x + 52.0F, y + 17.0F, 11.3F, danger ? NetStyle.danger() : NetStyle.text());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(text, NetStyle.size(9.3F), this.mainW - 64.0F), x + 52.0F,
                y + 32.0F, 9.3F, NetStyle.sub());
        if (state == null) {
            return false;
        }

        NetIcons.ARROW_RIGHT.draw(c, x + this.mainW - 28.0F, y + 18.0F, 11.0F, NetStyle.sub());
        return state.clicked();
    }

    // ------------------------------------------------------------------------------------------------ the other screens

    private void openFriends() {
        if (inHub()) {
            JelloHub.go(HubPage.FRIENDS);
            return;
        }

        this.minecraft.gui.setScreen(new FriendsScreen(this));
    }

    /** The newest unread thread, else the friends list. */
    private void openMessages() {
        for (Friend friend : this.client.friends()) {
            if (friend.unread() > 0) {
                this.minecraft.gui.setScreen(FriendsScreen.openThread(friend.uuid(), this));
                return;
            }
        }

        openFriends();
    }

    private void openProfile() {
        this.minecraft.gui.setScreen(ProfileScreen.self(this));
    }

    /** Skins and the Wardrobe close to the menu or the game; Orbit opens again when they do. */
    private void openSkins() {
        NetworkEntry.reopenHubAfter(this.page);
        UxScreens.open(SkinsScreen::new);
    }

    private void openWardrobe() {
        NetworkEntry.reopenHubAfter(this.page);
        WardrobeScreen.open();
    }
}
