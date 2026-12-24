package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.LegitServers;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.FriendRequest;
import com.mentalfrostbyte.jello.network.NetModels.Message;
import com.mentalfrostbyte.jello.network.NetModels.Party;
import com.mentalfrostbyte.jello.network.NetModels.ServerRef;
import com.mentalfrostbyte.jello.network.NetModels.State;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Dialog;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6List;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets.ButtonKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The friends sidebar on J (board "network-Friends"): my card and the key hints on the left, the list on the right, with
 * search, the In game / Online / Offline groups, messages, adding a friend, and "Appear offline". In a world it is the
 * Friends page of the Jello Hub (board S5): the list at the left and the messages at the right, both at once.
 */
public final class FriendsScreen extends NetScreen {
    private static final float PANEL_WIDTH = 420.0F;
    private static final float ROW = 52.0F;
    private static final float GROUP = 28.0F;
    /** In the hub: board pixels per unit, and the list's width. */
    private static final float HUB_SCALE = 1.15F;
    private static final float HUB_LIST = 352.0F;

    private enum View {
        LIST, THREAD, ADD
    }

    /** A line of the list. */
    private sealed interface Item {
        default float height() {
            return ROW + 2.0F;
        }
    }

    private record Group(String title) implements Item {
        @Override
        public float height() {
            return GROUP + 2.0F;
        }
    }

    private record FriendItem(Friend friend) implements Item {
    }

    private record RequestItem(FriendRequest request) implements Item {
    }

    private record LocalItem(String name) implements Item {
    }

    private record Note(String first, String second) implements Item {
    }

    private final NetworkClient client = NetworkClient.get();
    private final Ui6TextModel search = new Ui6TextModel().maxLength(32);
    private final Ui6TextModel message = new Ui6TextModel().maxLength(500);
    private final Ui6TextModel newName = new Ui6TextModel().maxLength(16);

    /** The width of the list or the thread being drawn: the sidebar's, or the hub's columns. */
    private float columnW = PANEL_WIDTH;
    private View view = View.LIST;
    private @Nullable UUID partner;
    private boolean settingsOpen;
    private @Nullable String confirm;
    /** What the dialog asked last, for while it animates away. */
    private String asked = "";
    private int threadSize = -1;

    /** Where Escape goes when the sidebar was opened from somewhere (the Orbit hub); null closes it. */
    private final @Nullable Screen parent;

    public FriendsScreen() {
        this(null);
    }

    public FriendsScreen(@Nullable Screen parent) {
        super("Jello Friends", 800.0F, 480.0F);
        this.parent = parent;
    }

    @Override
    public HubPage hubPage() {
        return HubPage.FRIENDS;
    }

    @Override
    public boolean hubModal() {
        return this.confirm != null;
    }

    @Override
    protected float pageScale() {
        return HUB_SCALE;
    }

    @Override
    public void onClose() {
        if (inHub()) {
            JelloHub.close();
        } else if (this.parent != null) {
            this.minecraft.gui.setScreen(this.parent);
        } else {
            super.onClose();
        }
    }

    /** The sidebar with one friend's messages open. */
    public static FriendsScreen openThread(UUID uuid) {
        return openThread(uuid, null);
    }

    public static FriendsScreen openThread(UUID uuid, @Nullable Screen parent) {
        FriendsScreen screen = new FriendsScreen(parent);
        screen.showThread(uuid);
        return screen;
    }

    /** With the gear's popover open, as the dev shots show it. */
    public FriendsScreen withSettingsOpen() {
        this.settingsOpen = true;
        return this;
    }

    public void showThread(UUID uuid) {
        this.view = View.THREAD;
        this.partner = uuid;
        this.threadSize = -1;
        this.confirm = null;
        this.message.setText("");
        this.client.openThread(uuid);
    }

    public void showAdd() {
        this.view = View.ADD;
        this.newName.setText("");
        kit().input.focus("add.name");
    }

    private void send() {
        if (this.partner != null) {
            this.client.sendMessage(this.partner, this.message.text());
            this.message.setText("");
        }
    }

    private void add() {
        this.client.addFriend(this.newName.text());
        this.newName.setText("");
    }

    /** Keeps the toasts off the sidebar. */
    @Override
    protected float toastInsetRight() {
        return inHub() ? 0.0F : 24.0F + PANEL_WIDTH;
    }

    @Override
    protected boolean back() {
        if (this.settingsOpen || this.confirm != null) {
            this.settingsOpen = false;
            this.confirm = null;
            return true;
        }

        if (inHub()) {
            // The list is always there: only "Add a friend" has something to go back to.
            boolean back = this.view == View.ADD && this.partner != null;
            this.view = back ? View.THREAD : this.view;
            return back;
        }

        if (this.view != View.LIST) {
            this.view = View.LIST;
            this.client.closeThread();
            return true;
        }

        return false;
    }

    @Override
    public void removed() {
        this.client.closeThread();
        super.removed();
    }

    @Override
    protected void paint(NetStyle.Ui ui, float width, float height) {
        Ui6Canvas c = ui.c();
        // The world behind, blurred and a little darker.
        c.glass(0.0F, 0.0F, width, height, 0.0F, NetStyle.backdrop(false));
        drawMyCard(ui);
        drawHints(c, height);

        float x = width - 24.0F - PANEL_WIDTH;
        float y = 24.0F;
        float h = height - 48.0F;
        c.shadow(x, y, PANEL_WIDTH, h, NetStyle.cardRadius(), NetStyle.panelShadow());
        c.roundRect(x, y, PANEL_WIDTH, h, NetStyle.cardRadius(), Ui6Color.withAlpha(NetStyle.white(), 0.95F));
        ui.widget("panel", x, y, PANEL_WIDTH, h);
        switch (this.view) {
            case LIST -> drawList(ui, x, y, h);
            case THREAD -> drawThread(ui, x, y, h);
            case ADD -> drawAdd(ui, x, y, h);
        }

        drawConfirm();
    }

    // ------------------------------------------------------------------------------------------------ in the Jello Hub

    @Override
    protected void paintPage(NetStyle.Ui ui, JelloHub.Pane pane) {
        if (!this.client.joined()) {
            this.minecraft.execute(() -> this.minecraft.gui.setScreen(new OrbitHubScreen(OrbitHubScreen.Page.HOME, null)));
            return;
        }

        List<Friend> friends = this.client.friends();
        if (this.partner == null || this.client.friend(this.partner) == null) {
            this.partner = null;
            Friend first = first(friends);
            if (first != null && this.view != View.ADD) {
                showThread(first.uuid());
            }
        }

        Ui6Canvas c = ui.c();
        float x = pane.x();
        float y = pane.y();
        float h = pane.h();
        float top = y;
        if (friends.size() > 12 || !this.search.text().isEmpty()) {
            if (Ui6TextField.draw(kit(), "search", this.search, x + 6.0F, y + 2.0F, HUB_LIST - 20.0F, 36.0F,
                    JelloText.t("orbit.friends.search", "Search friends"), Ui6Icon.SEARCH)) {
                Ui6Scroll.of(kit(), "friends.list").scrollTo(0.0F);
            }

            top += 44.0F;
        }

        this.columnW = HUB_LIST;
        drawItems(ui, items(friends, true), x - 12.0F, top, y + h - 50.0F - top);
        String add = JelloText.t("orbit.hub.addAFriend", "Add a friend");
        if (Ui6Widgets.button(kit(), "hub.add", Ui6Icon.PLUS, add, x + 6.0F, y + h - 40.0F,
                Ui6Widgets.buttonWidth(kit(), Ui6Icon.PLUS, add, 36.0F), 36.0F, ButtonKind.TONAL)) {
            showAdd();
        }

        float line = x + HUB_LIST + 4.0F;
        c.rect(line, y, 1.0F, h, Ui6Color.withAlpha(NetStyle.text(), 0.1F));
        float right = line + 27.0F;
        float w = x + pane.w() - 6.0F - right;
        if (this.view == View.ADD || this.partner == null) {
            drawPageAdd(ui, right, y, Math.min(w, 460.0F), h);
        } else {
            drawPageThread(ui, right, y, w, h);
        }

        this.columnW = PANEL_WIDTH;
        drawConfirm();
    }

    /** Whose messages the page opens with: the first unread, else the first who is there, else the first. */
    private static @Nullable Friend first(List<Friend> friends) {
        Friend there = null;
        for (Friend friend : friends) {
            if (friend.unread() > 0) {
                return friend;
            }

            if (there == null && friend.presence().state() != State.OFFLINE) {
                there = friend;
            }
        }

        return there != null || friends.isEmpty() ? there : friends.getFirst();
    }

    private void drawPageThread(NetStyle.Ui ui, float x, float y, float w, float h) {
        Ui6Canvas c = ui.c();
        Friend friend = this.client.friend(this.partner);
        if (friend == null) {
            return;
        }

        State state = friend.presence().state();
        Avatars.draw(c, friend.uuid(), x, y + 4.0F, 34.0F, NetStyle.avatarRadius(34.0F), state == State.OFFLINE ? NetStyle.onDark(0.78F) : -1);
        NetStyle.statusDot(c, x + 31.0F, y + 35.0F, 10.0F, state, NetStyle.white());
        float right = x + w;
        String profile = JelloText.t("orbit.hub.profile", "Profile");
        float width = Ui6Widgets.buttonWidth(kit(), null, profile, 32.0F);
        right -= width;
        if (Ui6Widgets.button(kit(), "thread.profile", profile, right, y + 5.0F, width, 32.0F, ButtonKind.TONAL)) {
            this.minecraft.gui.setScreen(new ProfileScreen(friend.uuid(), this));
            return;
        }

        if (state != State.OFFLINE) {
            boolean join = joinable(friend);
            String invite = JelloText.t("orbit.profile.inviteToParty", "Invite to party");
            width = Ui6Widgets.buttonWidth(kit(), null, invite, 32.0F);
            right -= width + 8.0F;
            if (Ui6Widgets.button(kit(), "thread.invite", invite, right, y + 5.0F, width, 32.0F, join ? ButtonKind.TONAL : ButtonKind.PRIMARY)) {
                this.client.invite(friend);
            }

            if (join) {
                String label = JelloText.t("orbit.friends.join", "Join");
                width = Ui6Widgets.buttonWidth(kit(), null, label, 32.0F) + 10.0F;
                right -= width + 8.0F;
                if (Ui6Widgets.button(kit(), "thread.join", label, right, y + 5.0F, width, 32.0F, ButtonKind.PRIMARY)) {
                    this.client.connect(friend.presence().server());
                    return;
                }
            }
        }

        float text = right - x - 60.0F;
        NetStyle.line(c, NetStyle.medium(), NetStyle.medium().fit(friend.name(), 15.0F, text), x + 46.0F, y + 13.0F, 15.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(place(friend), 12.0F, text), x + 46.0F, y + 30.0F, 12.0F, NetStyle.sub());
        c.rect(x, y + 50.0F, w, 1.0F, Ui6Color.withAlpha(NetStyle.text(), 0.1F));

        float field = y + h - 42.0F;
        this.columnW = w + 28.0F;
        drawBubbles(ui, friend.uuid(), x - 14.0F, y + 51.0F, field - y - 61.0F);
        Ui6TextField.draw(kit(), "message", this.message, x, field, w - 46.0F, 38.0F,
                JelloText.t("orbit.friends.messageTo", "Message {0}", friend.name()), null);
        if (this.message.submitted()) {
            send();
        }

        if (NetStyle.iconButton(kit(), "message.send", x + w - 38.0F, field, 38.0F, NetIcons.SEND, 18.0F, ButtonKind.PRIMARY,
                Ui6Theme.onAccent())) {
            send();
            kit().input.focus("message");
        }
    }

    private void drawPageAdd(NetStyle.Ui ui, float x, float y, float w, float h) {
        Ui6Canvas c = ui.c();
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.addTitle", "Add a friend"), x, y + 20.0F, 24.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.addSub", "They need to have joined Orbit too."), x, y + 48.0F, 14.0F,
                NetStyle.sub());
        String label = JelloText.t("orbit.friends.sendRequest", "Send request");
        float bw = Ui6Widgets.buttonWidth(kit(), null, label, 38.0F);
        Ui6TextField.draw(kit(), "add.name", this.newName, x, y + 68.0F, w - bw - 10.0F, 38.0F,
                JelloText.t("orbit.friends.addName", "Minecraft name"), null);
        if (this.newName.submitted() | Ui6Widgets.button(kit(), "add.send", label, x + w - bw, y + 68.0F, bw, 38.0F, ButtonKind.PRIMARY)) {
            add();
        }

        drawSent(ui, x, y + 146.0F, w, y + h);
    }

    private boolean joinable(Friend friend) {
        ServerRef server = friend.presence().server();
        ServerRef here = NetworkClient.currentServer();
        return friend.presence().state() == State.IN_GAME && server != null && !server.address().isEmpty()
                && this.client.distanceTo(friend.uuid()) == null
                && (here == null || Minecraft.getInstance().level == null || !here.address().equalsIgnoreCase(server.address()));
    }

    private String place(Friend friend) {
        Double distance = this.client.distanceTo(friend.uuid());
        ServerRef server = friend.presence().server();
        return distance != null && server != null
                ? JelloText.t("orbit.friends.distanceFrom", "{0} \u00b7 {1} from you", server.name(), Describe.distance(distance))
                : Describe.place(friend.presence());
    }

    /** A friend in the hub's list: a click shows their messages at the right. */
    private void drawPageFriend(NetStyle.Ui ui, Friend friend, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        String key = "friend." + friend.uuid();
        Ui6Input.State row = ui.widget(key, x, y, w, ROW);
        boolean on = this.view != View.ADD && friend.uuid().equals(this.partner);
        float hover = on ? 0.0F : ui.hover(key, row.hovered());
        if (on) {
            c.roundRect(x, y, w, ROW, 10.0F, Ui6Color.withAlpha(NetStyle.accent(), 0.12F));
        } else if (hover > 0.01F) {
            c.roundRect(x, y, w, ROW, 10.0F, Ui6Color.withAlpha(NetStyle.text(), 0.05F * hover));
        }

        State state = friend.presence().state();
        Avatars.draw(c, friend.uuid(), x + 10.0F, y + 9.0F, 34.0F, NetStyle.avatarRadius(34.0F), state == State.OFFLINE ? NetStyle.onDark(0.78F) : -1);
        NetStyle.statusDot(c, x + 41.0F, y + 40.0F, 10.0F, state, NetStyle.white());
        float right = x + w - 14.0F;
        if (friend.unread() > 0) {
            String count = friend.unread() > 99 ? "99+" : String.valueOf(friend.unread());
            float bw = Math.max(18.0F, NetStyle.width(NetStyle.medium(), count, 11.0F) + 11.0F);
            c.roundRect(right - bw, y + ROW / 2.0F - 9.0F, bw, 18.0F, 9.0F, NetStyle.accent());
            NetStyle.line(c, NetStyle.medium(), count, right - bw / 2.0F, y + ROW / 2.0F, 11.0F, Ui6Theme.onAccent(), Ui6Canvas.Align.CENTER);
            right -= bw + 8.0F;
        }

        float text = right - x - 56.0F;
        NetStyle.line(c, NetStyle.medium(), NetStyle.medium().fit(friend.name(), 15.0F, text), x + 56.0F, y + 18.0F, 15.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(place(friend), 12.0F, text), x + 56.0F, y + 35.0F, 12.0F, NetStyle.sub());
        if (row.clicked()) {
            showThread(friend.uuid());
        }
    }

    // ------------------------------------------------------------------------------------------------ left side

    private void drawMyCard(NetStyle.Ui ui) {
        Ui6Canvas c = ui.c();
        boolean on = this.client.status() != NetworkClient.Status.OFF;
        c.glass(24.0F, 24.0F, 300.0F, 100.0F, NetStyle.toastRadius(), NetStyle.darkGlass());
        UUID self = Minecraft.getInstance().getUser().getProfileId();
        String name = Minecraft.getInstance().getUser().getName();
        if (this.client.me() != null) {
            self = this.client.me().uuid();
            name = this.client.me().name();
        }

        Avatars.draw(c, self, 38.0F, 38.0F, 42.0F, NetStyle.avatarRadius(42.0F), -1);
        State state = !on || this.client.choices().appearOffline() ? State.OFFLINE
                : Minecraft.getInstance().level == null ? State.ONLINE : State.IN_GAME;
        NetStyle.statusDot(c, 76.0F, 76.0F, 13.0F, state, NetStyle.darkTint(0.9F));
        NetStyle.line(c, NetStyle.medium(), name, 92.0F, 49.0F, 16.0F, NetStyle.onDark());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(myPlace(), 13.0F, 218.0F), 92.0F, 69.0F, 13.0F,
                NetStyle.onDark(0.82F));

        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.party", "Party"), 38.0F, 101.0F, 13.0F, NetStyle.onDark(0.82F));
        Party party = this.client.party();
        if (party == null) {
            NetStyle.line(c, NetStyle.body(), on ? JelloText.t("orbit.friends.partyNone", "None · invite from the list") : JelloText.t("orbit.friends.joinFirst", "Join Orbit first"), 310.0F,
                    101.0F, 13.0F, NetStyle.onDark(), Ui6Canvas.Align.RIGHT);
            return;
        }

        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.partySize", "{0} of 8", party.members().size()), 254.0F, 101.0F, 13.0F, NetStyle.onDark(),
                Ui6Canvas.Align.RIGHT);
        if (Ui6Widgets.button(kit(), "party.leave", JelloText.t("orbit.friends.leave", "Leave"), 262.0F, 90.0F, 50.0F, 22.0F, ButtonKind.GLASS)) {
            this.client.leaveParty();
        }
    }

    private static String myPlace() {
        String fixed = NetworkClient.get().selfPlace();
        if (fixed != null) {
            return fixed;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return JelloText.t("orbit.friends.inMenu", "In the main menu");
        }

        ServerRef server = NetworkClient.currentServer();
        String where = server == null ? JelloText.t("orbit.friends.singleplayer", "Singleplayer") : server.name();
        return where + " · " + Describe.dimension(mc.level.dimension().identifier().toString());
    }

    private void drawHints(Ui6Canvas c, float height) {
        float y = height - 24.0F - 44.0F;
        Ui6Font font = NetStyle.body();
        String key = NetworkEntry.friendsKeyLabel();
        float width = 10.0F + capWidth(key) + 10.0F + NetStyle.width(font, JelloText.t("orbit.friends.friends", "Friends"), 13.0F) + 10.0F + 1.0F + 10.0F
                + capWidth("Esc") + 10.0F + NetStyle.width(font, JelloText.t("orbit.friends.close", "Close"), 13.0F) + 16.0F;
        c.glass(24.0F, y, width, 44.0F, NetStyle.chipRadius(44.0F), NetStyle.darkGlass());
        kit().setPalette(Ui6Palette.glass());
        float x = 34.0F;
        x += Ui6Widgets.keycap(kit(), key, x, y + 22.0F) + 10.0F;
        x += NetStyle.line(c, font, JelloText.t("orbit.friends.friends", "Friends"), x, y + 22.0F, 13.0F, NetStyle.onDark()) + 10.0F;
        c.rect(x, y + 13.0F, 1.0F, 18.0F, NetStyle.onDark(0.3F));
        x += 11.0F;
        x += Ui6Widgets.keycap(kit(), "Esc", x, y + 22.0F) + 10.0F;
        NetStyle.line(c, font, JelloText.t("orbit.friends.close", "Close"), x, y + 22.0F, 13.0F, NetStyle.onDark());
        kit().setPalette(Ui6Palette.light());
    }

    /** The width {@link Ui6Widgets#keycap} will take, to size the pill under it first. */
    private float capWidth(String key) {
        return Math.max(Ui6Tokens.size("keycapHeight"),
                kit().textWidth(Ui6Context.medium(), key, Ui6Tokens.type("small").size()) + 12.0F);
    }

    // ------------------------------------------------------------------------------------------------ the list

    private void drawList(NetStyle.Ui ui, float x, float y, float h) {
        Ui6Canvas c = ui.c();
        List<Friend> friends = this.client.friends();
        boolean joined = this.client.status() != NetworkClient.Status.OFF;
        long online = friends.stream().filter(friend -> friend.presence().state() != State.OFFLINE).count();
        long inGame = friends.stream().filter(friend -> friend.presence().state() == State.IN_GAME).count();

        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.friends", "Friends"), x + 22.0F, y + 36.0F, 28.0F, NetStyle.text());
        String summary = joined ? JelloText.t("orbit.friends.summary", "{0} online · {1} in game", online, inGame) : JelloText.t("orbit.friends.onThisComputer", "On this computer");
        NetStyle.line(c, NetStyle.body(), summary, x + 22.0F, y + 64.0F, 14.0F, NetStyle.sub());
        if (joined) {
            if (NetStyle.iconButton(kit(), "header.add", x + PANEL_WIDTH - 108.0F, y + 18.0F, 40.0F, NetIcons.USER_PLUS,
                    18.0F, ButtonKind.TONAL, NetStyle.text())) {
                showAdd();
                return;
            }

            if (NetStyle.iconButton(kit(), "header.settings", x + PANEL_WIDTH - 60.0F, y + 18.0F, 40.0F, NetIcons.GEAR,
                    18.0F, ButtonKind.TONAL, NetStyle.text())) {
                this.settingsOpen = !this.settingsOpen;
            }
        }

        if (Ui6TextField.draw(kit(), "search", this.search, x + 22.0F, y + 84.0F, PANEL_WIDTH - 44.0F, 38.0F,
                JelloText.t("orbit.friends.search", "Search friends"), Ui6Icon.SEARCH)) {
            Ui6Scroll.of(kit(), "friends.list").scrollTo(0.0F);
        }

        float top = y + 128.0F;
        float bottom = y + h - 56.0F;
        drawItems(ui, items(friends, joined), x, top, bottom - top);
        if (this.settingsOpen) {
            drawSettings(ui, x + PANEL_WIDTH - 312.0F, y + 66.0F);
        }

        drawFooter(ui, x, y + h - 56.0F, joined);
    }

    private List<Item> items(List<Friend> friends, boolean joined) {
        String query = this.search.text().trim().toLowerCase(Locale.ROOT);
        List<Item> items = new ArrayList<>();
        if (!joined) {
            items.add(new Note(JelloText.t("orbit.friends.joinNote", "Join Orbit to see who is online, party up and"), joinLead() + JelloText.t("orbit.friends.joinLink", "Open the Join step")));
        }

        List<FriendRequest> requests = this.client.incoming();
        if (!requests.isEmpty() && query.isEmpty()) {
            items.add(new Group(JelloText.t("orbit.friends.requests", "REQUESTS · {0}", requests.size())));
            requests.forEach(request -> items.add(new RequestItem(request)));
        }

        addGroup(items, JelloText.t("orbit.friends.groupInGame", "IN GAME"), friends, State.IN_GAME, query);
        addGroup(items, JelloText.t("orbit.friends.groupOnline", "ONLINE"), friends, State.ONLINE, query);
        addGroup(items, JelloText.t("orbit.friends.groupOffline", "OFFLINE"), friends, State.OFFLINE, query);

        // The names added with .friend or middle click keep working without the Network.
        Set<String> network = friends.stream().map(friend -> friend.name().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        List<String> local = Client.getInstance().friendManager.getFriends().stream()
                .filter(name -> !network.contains(name) && name.contains(query)).toList();
        if (!local.isEmpty()) {
            items.add(new Group(JelloText.t("orbit.friends.local", "ON THIS COMPUTER · {0}", local.size())));
            local.forEach(name -> items.add(new LocalItem(name)));
        }

        if (items.isEmpty()) {
            items.add(query.isEmpty() ? new Note(JelloText.t("orbit.friends.none", "No friends yet."), JelloText.t("orbit.friends.noneAdd", "Add one by their Minecraft name."))
                    : new Note(JelloText.t("orbit.friends.noMatch", "Nobody matches."), ""));
        }

        return items;
    }

    private static void addGroup(List<Item> items, String title, List<Friend> friends, State state, String query) {
        List<Friend> group = friends.stream().filter(friend -> friend.presence().state() == state
                && friend.name().toLowerCase(Locale.ROOT).contains(query)).toList();
        if (!group.isEmpty()) {
            items.add(new Group(JelloText.t("orbit.friends.groupCount", "{0} · {1}", title, group.size())));
            group.forEach(friend -> items.add(new FriendItem(friend)));
        }
    }

    private static String joinLead() {
        return JelloText.t("orbit.friends.joinLead", "message friends. ");
    }

    private void drawItems(NetStyle.Ui ui, List<Item> items, float x, float top, float height) {
        float content = 6.0F;
        for (Item item : items) {
            content += item.height();
        }

        Ui6Scroll scroll = Ui6Scroll.of(kit(), "friends.list");
        float y = top + 6.0F - scroll.begin(kit(), "friends.list", x, top, this.columnW, height, content);
        for (Item item : items) {
            if (y + item.height() > top && y < top + height) {
                drawItem(ui, item, x + 12.0F, y, this.columnW - 24.0F);
            }

            y += item.height();
        }

        scroll.end(kit());
    }

    private void drawItem(NetStyle.Ui ui, Item item, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        switch (item) {
            case Group group -> {
                float text = NetStyle.line(c, NetStyle.medium(), group.title(), x + 10.0F, y + GROUP / 2.0F, 12.0F,
                        NetStyle.sub());
                c.rect(x + 18.0F + text, y + GROUP / 2.0F, w - text - 28.0F, 1.0F, NetStyle.divider());
            }
            case FriendItem row -> {
                if (inHub()) {
                    drawPageFriend(ui, row.friend(), x, y, w);
                } else {
                    drawFriend(ui, row.friend(), x, y, w);
                }
            }
            case RequestItem row -> drawRequest(ui, row.request(), x, y, w);
            case LocalItem row -> drawLocal(ui, row.name(), x, y, w);
            case Note note -> {
                // The Join step is the Orbit hub's: the note opens it.
                Ui6Input.State link = ui.widget("friends.join", x, y, w, 50.0F);
                NetStyle.line(c, NetStyle.body(), note.first(), x + 10.0F, y + 18.0F, 14.0F, NetStyle.sub());
                String lead = joinLead();
                float after = NetStyle.line(c, NetStyle.body(), lead, x + 10.0F, y + 37.0F, 14.0F, NetStyle.sub());
                int color = Ui6Color.lerp(NetStyle.accentInk(), NetStyle.accent(), ui.hover("friends.join", link.hovered()));
                NetStyle.line(c, NetStyle.medium(), note.second().substring(lead.length()), x + 10.0F + after, y + 37.0F,
                        14.0F, color);
                if (link.clicked()) {
                    this.minecraft.gui.setScreen(new OrbitHubScreen(OrbitHubScreen.Page.HOME, this.parent));
                }
            }
        }
    }

    /** The row's highlight; returns the colour behind the avatar's status dot. */
    private int rowBackground(Object id, float x, float y, float w, boolean hovered) {
        Ui6List.highlight(kit(), id, new Ui6Rect(x, y, w, ROW), hovered, false);
        if (!hovered) {
            return NetStyle.white();
        }

        int selected = kit().palette().selected();
        return Ui6Color.lerp(NetStyle.white(), selected | 0xFF000000, Ui6Color.alpha(selected) / 255.0F);
    }

    private void drawFriend(NetStyle.Ui ui, Friend friend, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        String key = "friend." + friend.uuid();
        Ui6Input.State row = ui.widget(key, x, y, w, ROW);
        boolean inside = pointerX() >= x && pointerX() < x + w && pointerY() >= y && pointerY() < y + ROW;
        int behind = rowBackground(key, x, y, w, inside);
        State state = friend.presence().state();
        Avatars.draw(c, friend.uuid(), x + 10.0F, y + 7.0F, 38.0F, NetStyle.avatarRadius(38.0F), state == State.OFFLINE ? NetStyle.onDark(0.78F) : -1);
        NetStyle.statusDot(c, x + 45.0F, y + 42.0F, 11.0F, state, behind);

        ServerRef server = friend.presence().server();
        Double distance = this.client.distanceTo(friend.uuid());
        ServerRef here = NetworkClient.currentServer();
        boolean joinable = state == State.IN_GAME && server != null && !server.address().isEmpty() && distance == null
                && (here == null || Minecraft.getInstance().level == null
                || !here.address().equalsIgnoreCase(server.address()));

        float right = x + w - 10.0F;
        float buttonY = y + 9.0F;
        if (distance != null) {
            float width = Ui6Widgets.buttonWidth(kit(), Ui6Icon.CHAT, JelloText.t("orbit.friends.message", "Message"), 34.0F);
            right -= width;
            if (Ui6Widgets.button(kit(), key + ".message", Ui6Icon.CHAT, JelloText.t("orbit.friends.message", "Message"), right, buttonY, width, 34.0F,
                    ButtonKind.TONAL)) {
                showThread(friend.uuid());
            }

            unreadMark(c, friend, right + width - 3.0F, buttonY + 3.0F);
        } else {
            right -= 34.0F;
            if (Ui6Widgets.button(kit(), key + ".message", Ui6Icon.CHAT, "", right, buttonY, 34.0F, 34.0F,
                    ButtonKind.TONAL)) {
                showThread(friend.uuid());
            }

            unreadMark(c, friend, right + 31.0F, buttonY + 3.0F);
            right -= 8.0F;
            if (joinable) {
                float width = Ui6Widgets.buttonWidth(kit(), null, JelloText.t("orbit.friends.join", "Join"), 34.0F);
                right -= width;
                if (Ui6Widgets.button(kit(), key + ".join", JelloText.t("orbit.friends.join", "Join"), right, buttonY, width, 34.0F, ButtonKind.PRIMARY)) {
                    this.client.connect(server);
                }
            } else if (state != State.OFFLINE) {
                float width = Ui6Widgets.buttonWidth(kit(), null, JelloText.t("orbit.friends.invite", "Invite"), 34.0F);
                right -= width;
                if (Ui6Widgets.button(kit(), key + ".invite", JelloText.t("orbit.friends.invite", "Invite"), right, buttonY, width, 34.0F, ButtonKind.SECONDARY)) {
                    this.client.invite(friend);
                }
            }
        }

        float textWidth = right - (x + 60.0F) - 8.0F;
        NetStyle.line(c, NetStyle.medium(), NetStyle.medium().fit(friend.name(), 16.0F, textWidth), x + 60.0F, y + 17.0F,
                16.0F, NetStyle.text());
        String status = distance != null && server != null ? JelloText.t("orbit.friends.distanceFrom", "{0} · {1} from you", server.name(), Describe.distance(distance)) : Describe.place(friend.presence());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(status, 13.0F, textWidth), x + 60.0F, y + 35.5F, 13.0F,
                NetStyle.sub());
        if (row.clicked()) {
            this.minecraft.gui.setScreen(new ProfileScreen(friend.uuid(), this));
        }
    }

    private static void unreadMark(Ui6Canvas c, Friend friend, float x, float y) {
        if (friend.unread() > 0) {
            c.circle(x, y, 6.0F, NetStyle.white());
            c.circle(x, y, 4.5F, NetStyle.primary());
        }
    }

    private void drawRequest(NetStyle.Ui ui, FriendRequest request, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        Avatars.draw(c, request.from().uuid(), x + 10.0F, y + 7.0F, 38.0F, NetStyle.avatarRadius(38.0F), -1);
        NetStyle.line(c, NetStyle.medium(), request.from().name(), x + 60.0F, y + 17.0F, 16.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.toast.wantsFriend", "Wants to be your friend"), x + 60.0F, y + 35.5F, 13.0F, NetStyle.sub());
        if (NetStyle.iconButton(kit(), "request.no." + request.id(), x + w - 44.0F, y + 9.0F, 34.0F, NetIcons.CLOSE, 14.0F,
                ButtonKind.TONAL, NetStyle.text())) {
            this.client.declineRequest(request);
        }

        float width = Ui6Widgets.buttonWidth(kit(), null, JelloText.t("orbit.friends.accept", "Accept"), 34.0F);
        if (Ui6Widgets.button(kit(), "request.yes." + request.id(), JelloText.t("orbit.friends.accept", "Accept"), x + w - 52.0F - width, y + 9.0F, width, 34.0F,
                ButtonKind.PRIMARY)) {
            this.client.acceptRequest(request);
        }
    }

    private void drawLocal(NetStyle.Ui ui, String name, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        UUID placeholder = UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Avatars.draw(c, placeholder, x + 10.0F, y + 7.0F, 38.0F, NetStyle.avatarRadius(38.0F), -1);
        NetStyle.line(c, NetStyle.medium(), name, x + 60.0F, y + 17.0F, 16.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.localFriend", "Friend on this computer"), x + 60.0F, y + 35.5F, 13.0F, NetStyle.sub());
        if (this.client.status() == NetworkClient.Status.ONLINE && Ui6Widgets.button(kit(), "local." + name, JelloText.t("orbit.friends.add", "Add"),
                x + w - 78.0F, y + 9.0F, 68.0F, 34.0F, ButtonKind.SECONDARY)) {
            this.client.addFriend(name);
        }
    }

    private void drawFooter(NetStyle.Ui ui, float x, float y, boolean joined) {
        Ui6Canvas c = ui.c();
        c.rect(x, y, PANEL_WIDTH, 1.0F, NetStyle.divider());
        if (!joined) {
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.orbitOff", "Orbit is off"), x + 20.0F, y + 28.0F, 13.0F, NetStyle.sub());
            return;
        }

        boolean offline = this.client.choices().appearOffline();
        boolean wanted = Ui6Controls.toggle(kit(), "appear.offline", offline, x + 20.0F, y + 18.0F);
        if (wanted != offline) {
            this.client.setAppearOffline(wanted);
        }

        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.appearOffline", "Appear offline"), x + 64.0F, y + 28.0F, 14.0F, NetStyle.text());
        String status = switch (this.client.status()) {
            case ONLINE -> this.client.latency() < 0 ? JelloText.t("orbit.friends.connected", "Connected") : JelloText.t("orbit.friends.connectedMs", "Connected · {0} ms", this.client.latency());
            case CONNECTING -> JelloText.t("orbit.friends.connecting", "Connecting…");
            default -> JelloText.t("orbit.friends.orbitOffline", "Orbit is offline");
        };
        int dot = switch (this.client.status()) {
            case ONLINE -> NetStyle.online();
            case CONNECTING -> NetStyle.warning();
            default -> NetStyle.offlineRing();
        };
        float text = NetStyle.line(c, NetStyle.body(), status, x + PANEL_WIDTH - 20.0F, y + 28.0F, 13.0F, NetStyle.sub(),
                Ui6Canvas.Align.RIGHT);
        c.circle(x + PANEL_WIDTH - 31.0F - text, y + 28.0F, 4.0F, dot);
    }

    /**
     * The gear's popover: the switches the game itself may change. In Jello Legit on a server the first row is that server's
     * "Party positions here" (board LegitSwitch), off until allowed and locked off where the server's rules ban maps.
     */
    private void drawSettings(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        ServerRef server = NetworkClient.currentServer();
        boolean onServer = server != null && !server.address().isEmpty();
        boolean legit = NetworkClient.legit() && onServer;
        boolean here = onServer && !legit && this.client.choices().sharePosition();
        float h = legit ? 162.0F : here ? 154.0F : 96.0F;
        c.shadow(x, y, 292.0F, h, NetStyle.cardRadius(), NetStyle.panelShadow());
        c.roundRect(x, y, 292.0F, h, NetStyle.cardRadius(), NetStyle.white(), 1.0F, NetStyle.divider());
        ui.widget("settings", x, y, 292.0F, h);
        float row = y + 12.0F;
        if (legit) {
            String host = LegitServers.host(server.address());
            NetStyle.line(c, NetStyle.medium(), host.toUpperCase(java.util.Locale.ROOT), x + 16.0F, row + 8.0F, 10.0F,
                    NetStyle.sub());
            row += 18.0F;
            boolean locked = ServerRules.restricted(server.address());
            boolean allowed = LegitServers.allowed(server.address());
            String sub = locked ? JelloText.t("orbit.friends.legitLocked", "Off on {0}: its rules ban minimaps and radars.", host)
                    : allowed ? JelloText.t("orbit.friends.legitOn", "On for this server: your position, shared pins and the party list.")
                    : JelloText.t("orbit.friends.legitOff", "Jello Legit keeps this off until you allow it for this server.");
            NetStyle.line(c, NetStyle.medium(), JelloText.t("orbit.friends.positionsHere", "Party positions here"), x + 16.0F, row + 9.0F, 14.0F,
                    locked ? NetStyle.sub() : NetStyle.text());
            List<String> lines = c.wrap(NetStyle.body(), sub, NetStyle.size(12.0F), 214.0F, 2);
            for (int i = 0; i < lines.size(); i++) {
                NetStyle.line(c, NetStyle.body(), lines.get(i), x + 16.0F, row + 28.0F + i * 15.0F, 12.0F, NetStyle.sub());
            }

            if (locked) {
                float tw = Ui6Controls.toggleWidth();
                float th = Ui6Controls.toggleHeight();
                c.push();
                c.opacity(0.5F);
                c.roundRect(x + 242.0F, row + 8.0F, tw, th, th / 2.0F, NetStyle.divider());
                c.circle(x + 242.0F + th / 2.0F, row + 8.0F + th / 2.0F, th * 0.4F, NetStyle.white());
                c.pop();
            } else if (Ui6Controls.toggle(kit(), "settings.legit", allowed, x + 242.0F, row + 8.0F) != allowed) {
                LegitServers.set(server.address(), !allowed, LegitServers.How.SWITCH);
                Toasts.closeAsk(server.address());
            }

            row += 62.0F;
        } else if (here) {
            NetStyle.line(c, NetStyle.medium(), JelloText.t("orbit.friends.sharePosition", "Share my position here"), x + 16.0F, row + 9.0F, 14.0F, NetStyle.text());
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.sharePositionSub", "With your party, on this server"), x + 16.0F, row + 28.0F, 12.0F,
                    NetStyle.sub());
            boolean allowed = ServerRules.allowsPosition(server.address());
            if (Ui6Controls.toggle(kit(), "settings.position", allowed, x + 242.0F, row + 8.0F) != allowed) {
                ServerRules.setAllowsPosition(server.address(), !allowed);
            }

            row += 58.0F;
        }

        NetStyle.line(c, NetStyle.medium(), JelloText.t("orbit.friends.showCosmetics", "Show my cosmetics"), x + 16.0F, row + 9.0F, 14.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.showCosmeticsSub", "To other Jello users"), x + 16.0F, row + 28.0F, 12.0F, NetStyle.sub());
        boolean cosmetics = this.client.choices().showCosmetics();
        if (Ui6Controls.toggle(kit(), "settings.cosmetics", cosmetics, x + 242.0F, row + 8.0F) != cosmetics) {
            this.client.setShowCosmetics(!cosmetics);
        }

        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.otherChoices", "Other choices are in Orbit > Privacy."), x + 16.0F, row + 56.0F, 12.0F,
                NetStyle.sub());
    }

    // ------------------------------------------------------------------------------------------------ messages

    private void drawThread(NetStyle.Ui ui, float x, float y, float h) {
        Ui6Canvas c = ui.c();
        UUID uuid = this.partner;
        Friend friend = uuid == null ? null : this.client.friend(uuid);
        if (friend == null) {
            this.view = View.LIST;
            return;
        }

        if (NetStyle.iconButton(kit(), "thread.back", x + 14.0F, y + 20.0F, 34.0F, NetIcons.BACK, 16.0F, ButtonKind.TONAL,
                NetStyle.text())) {
            back();
            return;
        }

        Avatars.draw(c, friend.uuid(), x + 58.0F, y + 18.0F, 38.0F, NetStyle.avatarRadius(38.0F), -1);
        NetStyle.statusDot(c, x + 93.0F, y + 53.0F, 11.0F, friend.presence().state(), NetStyle.white());
        NetStyle.line(c, NetStyle.medium(), friend.name(), x + 108.0F, y + 28.0F, 16.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(Describe.place(friend.presence()), 13.0F, 160.0F),
                x + 108.0F, y + 47.0F, 13.0F, NetStyle.sub());
        if (NetStyle.iconButton(kit(), "thread.report", x + PANEL_WIDTH - 48.0F, y + 20.0F, 34.0F, NetIcons.FLAG, 16.0F,
                ButtonKind.TONAL, NetStyle.danger())) {
            this.confirm = "report";
        }

        if (NetStyle.iconButton(kit(), "thread.block", x + PANEL_WIDTH - 90.0F, y + 20.0F, 34.0F, NetIcons.BLOCK, 16.0F,
                ButtonKind.TONAL, NetStyle.danger())) {
            this.confirm = "block";
        }

        c.rect(x, y + 72.0F, PANEL_WIDTH, 1.0F, NetStyle.divider());
        float fieldY = y + h - 52.0F;
        drawBubbles(ui, uuid, x, y + 73.0F, fieldY - (y + 73.0F) - 10.0F);

        Ui6TextField.draw(kit(), "message", this.message, x + 14.0F, fieldY, PANEL_WIDTH - 72.0F, 38.0F,
                JelloText.t("orbit.friends.messageTo", "Message {0}", friend.name()), null);
        if (this.message.submitted()) {
            send();
        }

        if (NetStyle.iconButton(kit(), "message.send", x + PANEL_WIDTH - 52.0F, fieldY, 38.0F, NetIcons.SEND, 18.0F,
                ButtonKind.PRIMARY, Ui6Theme.onAccent())) {
            send();
            kit().input.focus("message");
        }
    }

    private void drawBubbles(NetStyle.Ui ui, UUID uuid, float x, float top, float height) {
        Ui6Canvas c = ui.c();
        List<Message> thread = this.client.thread(uuid);
        if (thread.isEmpty()) {
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.noMessages", "No messages yet."), x + this.columnW / 2.0F, top + 34.0F, 14.0F,
                    NetStyle.sub(), Ui6Canvas.Align.CENTER);
            return;
        }

        Ui6Font font = NetStyle.body();
        List<List<String>> wrapped = new ArrayList<>(thread.size());
        float content = 8.0F;
        for (Message entry : thread) {
            List<String> lines = wrap(font, entry.text(), 14.0F, Math.max(270.0F, this.columnW * 0.62F));
            wrapped.add(lines);
            content += lines.size() * 19.0F + 22.0F;
        }

        Ui6Scroll scroll = Ui6Scroll.of(kit(), "friends.thread");
        if (thread.size() != this.threadSize) {
            this.threadSize = thread.size();
            scroll.scrollTo(content); // stay at the newest
        }

        // Short threads sit at the bottom too.
        float offset = scroll.begin(kit(), "friends.thread", x, top, this.columnW, height, content);
        float bottom = top + Math.max(height, content) - offset;
        for (int i = thread.size() - 1; i >= 0 && bottom > top; i--) {
            Message entry = thread.get(i);
            List<String> lines = wrapped.get(i);
            float textWidth = 0.0F;
            for (String text : lines) {
                textWidth = Math.max(textWidth, NetStyle.width(font, text, 14.0F));
            }

            float w = textWidth + 28.0F;
            float h = lines.size() * 19.0F + 14.0F;
            boolean mine = this.client.isMe(entry.from());
            float left = mine ? x + this.columnW - 14.0F - w : x + 14.0F;
            bottom -= h + 8.0F;
            c.roundRect(left, bottom, w, h, Math.min(17.0F, NetStyle.buttonRadius(h)), mine ? NetStyle.primary() : inHub() ? NetStyle.white() : NetStyle.soft());
            for (int line = 0; line < lines.size(); line++) {
                NetStyle.line(c, font, lines.get(line), left + 14.0F, bottom + 16.5F + line * 19.0F, 14.0F,
                        mine ? Ui6Theme.onAccent() : NetStyle.text());
            }
        }

        scroll.end(kit());
    }

    /** Greedy word wrap; a word longer than the line is cut. */
    private static List<String> wrap(Ui6Font font, String text, float size, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String candidate = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (NetStyle.width(font, candidate, size) <= width) {
                line.setLength(0);
                line.append(candidate);
                continue;
            }

            if (!line.isEmpty()) {
                lines.add(line.toString());
                line.setLength(0);
            }

            String rest = word;
            while (!rest.isEmpty() && NetStyle.width(font, rest, size) > width) {
                int cut = rest.length();
                while (cut > 1 && NetStyle.width(font, rest.substring(0, cut), size) > width) {
                    cut--;
                }

                lines.add(rest.substring(0, cut));
                rest = rest.substring(cut);
            }

            line.append(rest);
        }

        if (!line.isEmpty()) {
            lines.add(line.toString());
        }

        return lines;
    }

    /** Block and Report ask first, in the kit's dialog. Called every frame, so that it can animate away. */
    private void drawConfirm() {
        if (this.confirm != null) {
            this.asked = this.confirm;
        }

        UUID uuid = this.partner;
        Friend friend = uuid == null ? null : this.client.friend(uuid);
        boolean report = "report".equals(this.asked);
        float w = PANEL_WIDTH - 32.0F;
        Ui6Dialog.show(kit(), "friends.confirm", this.confirm != null && friend != null, w, report ? 270.0F : 152.0F, rect -> {
            if (friend == null) {
                return;
            }

            Ui6Canvas c = kit().canvas();
            float left = rect.x();
            float top = rect.y();
            NetStyle.line(c, NetStyle.medium(), (report ? JelloText.t("orbit.friends.reportTitle", "Report {0}?", friend.name()) : JelloText.t("orbit.friends.blockTitle", "Block {0}?", friend.name())), left + 18.0F,
                    top + 24.0F, 16.0F, NetStyle.text());
            NetStyle.line(c, NetStyle.body(), report ? JelloText.t("orbit.friends.reportBody", "Your recent messages with them are sent to the moderators.")
                    : JelloText.t("orbit.friends.blockBody", "Blocked players can't see you, invite you or message you."), left + 18.0F, top + 48.0F, 13.0F,
                    NetStyle.sub());
            if (report) {
                String[][] reasons = {{"harassment", JelloText.t("orbit.friends.reasonHarassment", "Harassment")}, {"spam", JelloText.t("orbit.friends.reasonSpam", "Spam")}, {"offensive_name", JelloText.t("orbit.friends.reasonName", "Offensive name")},
                        {"other", JelloText.t("orbit.friends.reasonOther", "Something else")}};
                for (int i = 0; i < reasons.length; i++) {
                    if (Ui6Widgets.button(kit(), "report." + reasons[i][0], reasons[i][1], left + 18.0F, top + 66.0F + i * 40.0F,
                            w - 36.0F, 34.0F, ButtonKind.SECONDARY)) {
                        this.client.report(friend.uuid(), reasons[i][0]);
                        this.confirm = null;
                    }
                }

                if (Ui6Widgets.button(kit(), "report.cancel", JelloText.t("orbit.friends.cancel", "Cancel"), left + 18.0F, top + 228.0F, w - 36.0F, 30.0F,
                        ButtonKind.TONAL)) {
                    this.confirm = null;
                }

                return;
            }

            float button = (w - 44.0F) / 2.0F;
            if (Ui6Widgets.button(kit(), "block.yes", JelloText.t("orbit.friends.block", "Block"), left + 18.0F, top + 96.0F, button, 38.0F, ButtonKind.DANGER)) {
                this.client.block(friend.uuid());
                this.confirm = null;
                this.view = View.LIST;
            }

            if (Ui6Widgets.button(kit(), "block.no", JelloText.t("orbit.friends.cancel", "Cancel"), left + 26.0F + button, top + 96.0F, button, 38.0F,
                    ButtonKind.TONAL)) {
                this.confirm = null;
            }
        }, () -> this.confirm = null);
    }

    // ------------------------------------------------------------------------------------------------ adding

    private void drawAdd(NetStyle.Ui ui, float x, float y, float h) {
        Ui6Canvas c = ui.c();
        if (NetStyle.iconButton(kit(), "add.back", x + 14.0F, y + 20.0F, 34.0F, NetIcons.BACK, 16.0F, ButtonKind.TONAL,
                NetStyle.text())) {
            back();
            return;
        }

        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.addTitle", "Add a friend"), x + 60.0F, y + 37.0F, 24.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.addSub", "They need to have joined Orbit too."), x + 22.0F, y + 84.0F, 14.0F,
                NetStyle.sub());
        float fieldY = y + 104.0F;
        Ui6TextField.draw(kit(), "add.name", this.newName, x + 22.0F, fieldY, PANEL_WIDTH - 44.0F, 38.0F, JelloText.t("orbit.friends.addName", "Minecraft name"),
                null);
        if (this.newName.submitted() | Ui6Widgets.button(kit(), "add.send", JelloText.t("orbit.friends.sendRequest", "Send request"), x + 22.0F, fieldY + 50.0F,
                PANEL_WIDTH - 44.0F, 38.0F, ButtonKind.PRIMARY)) {
            add();
        }

        drawSent(ui, x + 22.0F, fieldY + 116.0F, PANEL_WIDTH - 44.0F, y + h);
    }

    /** The requests still waiting, with a way to take each back. */
    private void drawSent(NetStyle.Ui ui, float x, float y, float w, float bottom) {
        Ui6Canvas c = ui.c();
        List<FriendRequest> sent = this.client.outgoing();
        if (!sent.isEmpty()) {
            NetStyle.line(c, NetStyle.medium(), JelloText.t("orbit.friends.sent", "SENT \u00b7 {0}", sent.size()), x, y, 12.0F, NetStyle.sub());
            float row = y + 14.0F;
            for (FriendRequest request : sent) {
                if (row + ROW > bottom) {
                    break;
                }

                Avatars.draw(c, request.to().uuid(), x, row + 7.0F, 38.0F, NetStyle.avatarRadius(38.0F), -1);
                NetStyle.line(c, NetStyle.medium(), request.to().name(), x + 50.0F, row + 17.0F, 16.0F, NetStyle.text());
                NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.friends.waiting", "Waiting for them"), x + 50.0F, row + 35.5F, 13.0F, NetStyle.sub());
                if (Ui6Widgets.button(kit(), "sent." + request.id(), JelloText.t("orbit.friends.cancel", "Cancel"), x + w - 80.0F, row + 9.0F, 80.0F,
                        34.0F, ButtonKind.SECONDARY)) {
                    this.client.declineRequest(request);
                }

                row += ROW + 2.0F;
            }
        }
    }
}
