package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.Client;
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
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The friends sidebar on J (board "network-Friends"): my card and the key hints on the left, the list on the right, with
 * search, the In game / Online / Offline groups, messages, adding a friend, and "Appear offline".
 */
public final class FriendsScreen extends NetScreen {
    private static final float PANEL_WIDTH = 420.0F;
    private static final float ROW = 52.0F;
    private static final float GROUP = 28.0F;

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
    private final TextEntry search = new TextEntry(32);
    private final TextEntry message = new TextEntry(500);
    private final TextEntry newName = new TextEntry(16);

    private View view = View.LIST;
    private @Nullable UUID partner;
    private boolean settingsOpen;
    private @Nullable String confirm;
    private float scroll;
    private float maxScroll;
    private int threadSize = -1;

    public FriendsScreen() {
        super("Jello Friends");
    }

    /** The sidebar with one friend's messages open. */
    public static FriendsScreen openThread(UUID uuid) {
        FriendsScreen screen = new FriendsScreen();
        screen.showThread(uuid);
        return screen;
    }

    public void showThread(UUID uuid) {
        this.view = View.THREAD;
        this.partner = uuid;
        this.scroll = 0.0F;
        this.threadSize = -1;
        this.confirm = null;
        this.client.openThread(uuid);
    }

    public void showAdd() {
        this.view = View.ADD;
        this.newName.clear();
        this.newName.focus(true);
    }

    @Override
    protected List<TextEntry> fields() {
        return switch (this.view) {
            case LIST -> List.of(this.search);
            case THREAD -> List.of(this.message);
            case ADD -> List.of(this.newName);
        };
    }

    @Override
    protected void submit(TextEntry field) {
        if (field == this.message && this.partner != null) {
            this.client.sendMessage(this.partner, this.message.text());
            this.message.clear();
        } else if (field == this.newName) {
            this.client.addFriend(this.newName.text());
            this.newName.clear();
        }
    }

    @Override
    protected boolean back() {
        if (this.settingsOpen || this.confirm != null) {
            this.settingsOpen = false;
            this.confirm = null;
            return true;
        }

        if (this.view != View.LIST) {
            this.view = View.LIST;
            this.scroll = 0.0F;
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
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        // The thread scrolls up into the past; the lists scroll down.
        float step = (float) vertical * 40.0F;
        this.scroll = Math.clamp(this.scroll + (this.view == View.THREAD ? step : -step), 0.0F, this.maxScroll);
        return true;
    }

    @Override
    protected void draw(NetStyle.Ui ui, float width, float height) {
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

        if (this.confirm != null) {
            drawConfirm(ui, x, y, h);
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

        NetStyle.line(c, NetStyle.body(), "Party", 38.0F, 101.0F, 13.0F, NetStyle.onDark(0.82F));
        Party party = this.client.party();
        if (party == null) {
            NetStyle.line(c, NetStyle.body(), on ? "None · invite from the list" : "Join Jello Network first", 310.0F,
                    101.0F, 13.0F, NetStyle.onDark(), Ui6Canvas.Align.RIGHT);
            return;
        }

        Ui6Input.State leave = ui.widget("party.leave", 268.0F, 90.0F, 44.0F, 22.0F);
        float hover = ui.hover("party.leave", leave.hovered());
        c.roundRect(268.0F, 90.0F, 44.0F, 22.0F, NetStyle.buttonRadius(22.0F),
                    Ui6Color.lerp(NetStyle.onDark(0.18F), NetStyle.onDark(0.32F), hover));
        NetStyle.line(c, NetStyle.medium(), "Leave", 290.0F, 101.0F, 12.0F, NetStyle.onDark(), Ui6Canvas.Align.CENTER);
        NetStyle.line(c, NetStyle.body(), party.members().size() + " of 8", 260.0F, 101.0F, 13.0F, NetStyle.onDark(),
                Ui6Canvas.Align.RIGHT);
        if (leave.clicked()) {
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
            return "In the main menu";
        }

        ServerRef server = NetworkClient.currentServer();
        String where = server == null ? "Singleplayer" : server.name();
        return where + " · " + Describe.dimension(mc.level.dimension().identifier().toString());
    }

    private void drawHints(Ui6Canvas c, float height) {
        float y = height - 24.0F - 44.0F;
        Ui6Font font = NetStyle.body();
        String key = NetworkEntry.friendsKeyLabel();
        float keyWidth = Math.max(24.0F, NetStyle.width(NetStyle.medium(), key, 12.0F) + 14.0F);
        float escWidth = Math.max(24.0F, NetStyle.width(NetStyle.medium(), "Esc", 12.0F) + 14.0F);
        float width = 10.0F + keyWidth + 10.0F + NetStyle.width(font, "Friends", 13.0F) + 10.0F + 1.0F + 10.0F + escWidth + 10.0F
                + NetStyle.width(font, "Close", 13.0F) + 16.0F;
        c.glass(24.0F, y, width, 44.0F, NetStyle.chipRadius(44.0F), NetStyle.darkGlass());
        float x = 34.0F;
        x += NetStyle.keycap(c, x, y + 10.0F, key) + 10.0F;
        x += NetStyle.line(c, font, "Friends", x, y + 22.0F, 13.0F, NetStyle.onDark()) + 10.0F;
        c.rect(x, y + 13.0F, 1.0F, 18.0F, NetStyle.onDark(0.3F));
        x += 11.0F;
        x += NetStyle.keycap(c, x, y + 10.0F, "Esc") + 10.0F;
        NetStyle.line(c, font, "Close", x, y + 22.0F, 13.0F, NetStyle.onDark());
    }

    // ------------------------------------------------------------------------------------------------ the list

    private void drawList(NetStyle.Ui ui, float x, float y, float h) {
        Ui6Canvas c = ui.c();
        List<Friend> friends = this.client.friends();
        boolean joined = this.client.status() != NetworkClient.Status.OFF;
        long online = friends.stream().filter(friend -> friend.presence().state() != State.OFFLINE).count();
        long inGame = friends.stream().filter(friend -> friend.presence().state() == State.IN_GAME).count();

        c.text(NetStyle.body(), "Friends", x + 22.0F, y + 18.0F, NetStyle.size(28.0F), NetStyle.text());
        String summary = joined ? online + " online · " + inGame + " in game" : "On this computer";
        NetStyle.line(c, NetStyle.body(), summary, x + 22.0F, y + 64.0F, 14.0F, NetStyle.sub());
        if (joined) {
            if (NetStyle.roundButton(ui, "header.add", x + PANEL_WIDTH - 108.0F, y + 18.0F, 40.0F, NetIcons.USER_PLUS,
                    18.0F, NetStyle.field(), NetStyle.text())) {
                showAdd();
                return;
            }

            if (NetStyle.roundButton(ui, "header.settings", x + PANEL_WIDTH - 60.0F, y + 18.0F, 40.0F, NetIcons.GEAR,
                    18.0F, NetStyle.field(), NetStyle.text())) {
                this.settingsOpen = !this.settingsOpen;
            }
        }

        float searchY = y + 84.0F;
        c.roundRect(x + 22.0F, searchY, PANEL_WIDTH - 44.0F, 38.0F, NetStyle.buttonRadius(38.0F), NetStyle.field(), 1.0F,
                this.search.focused() ? NetStyle.accent() : NetStyle.field());
        NetIcons.SEARCH.draw(c, x + 36.0F, searchY + 11.5F, 15.0F, NetStyle.sub());
        this.search.draw(c, NetStyle.body(), x + 59.0F, searchY + 19.0F, PANEL_WIDTH - 96.0F, NetStyle.size(14.0F), NetStyle.text(),
                NetStyle.sub(), "Search friends");
        if (ui.widget("search", x + 22.0F, searchY, PANEL_WIDTH - 44.0F, 38.0F).clicked()) {
            this.search.focus(true);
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
            items.add(new Note("Join Jello Network in the launcher to see who is", "online, party up and message friends."));
        }

        List<FriendRequest> requests = this.client.incoming();
        if (!requests.isEmpty() && query.isEmpty()) {
            items.add(new Group("REQUESTS · " + requests.size()));
            requests.forEach(request -> items.add(new RequestItem(request)));
        }

        addGroup(items, "IN GAME", friends, State.IN_GAME, query);
        addGroup(items, "ONLINE", friends, State.ONLINE, query);
        addGroup(items, "OFFLINE", friends, State.OFFLINE, query);

        // The names added with .friend or middle click keep working without the Network.
        Set<String> network = friends.stream().map(friend -> friend.name().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        List<String> local = Client.getInstance().friendManager.getFriends().stream()
                .filter(name -> !network.contains(name) && name.contains(query)).toList();
        if (!local.isEmpty()) {
            items.add(new Group("ON THIS COMPUTER · " + local.size()));
            local.forEach(name -> items.add(new LocalItem(name)));
        }

        if (items.isEmpty()) {
            items.add(query.isEmpty() ? new Note("No friends yet.", "Add one by their Minecraft name.")
                    : new Note("Nobody matches.", ""));
        }

        return items;
    }

    private static void addGroup(List<Item> items, String title, List<Friend> friends, State state, String query) {
        List<Friend> group = friends.stream().filter(friend -> friend.presence().state() == state
                && friend.name().toLowerCase(Locale.ROOT).contains(query)).toList();
        if (!group.isEmpty()) {
            items.add(new Group(title + " · " + group.size()));
            group.forEach(friend -> items.add(new FriendItem(friend)));
        }
    }

    private void drawItems(NetStyle.Ui ui, List<Item> items, float x, float top, float height) {
        Ui6Canvas c = ui.c();
        float content = 6.0F;
        for (Item item : items) {
            content += item.height();
        }

        this.maxScroll = Math.max(0.0F, content - height);
        this.scroll = Math.min(this.scroll, this.maxScroll);
        c.push();
        c.clip(x, top, PANEL_WIDTH, height);
        float y = top + 6.0F - this.scroll;
        for (Item item : items) {
            float h = item.height();
            // Rows cut by the edge are drawn but not clickable.
            if (y + h > top && y < top + height) {
                boolean whole = y >= top - 1.0F && y + h - 2.0F <= top + height + 1.0F;
                NetStyle.Ui row = whole ? ui : new NetStyle.Ui(c, null, ui.anim());
                drawItem(row, item, x + 12.0F, y, PANEL_WIDTH - 24.0F);
            }

            y += h;
        }

        c.pop();
    }

    private void drawItem(NetStyle.Ui ui, Item item, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        switch (item) {
            case Group group -> {
                float text = NetStyle.line(c, NetStyle.medium(), group.title(), x + 10.0F, y + GROUP / 2.0F, 12.0F,
                        NetStyle.sub());
                c.rect(x + 18.0F + text, y + GROUP / 2.0F, w - text - 28.0F, 1.0F, NetStyle.divider());
            }
            case FriendItem row -> drawFriend(ui, row.friend(), x, y, w);
            case RequestItem row -> drawRequest(ui, row.request(), x, y, w);
            case LocalItem row -> drawLocal(ui, row.name(), x, y, w);
            case Note note -> {
                NetStyle.line(c, NetStyle.body(), note.first(), x + 10.0F, y + 18.0F, 14.0F, NetStyle.sub());
                NetStyle.line(c, NetStyle.body(), note.second(), x + 10.0F, y + 37.0F, 14.0F, NetStyle.sub());
            }
        }
    }

    /** The row's background and hover; returns the colour behind the avatar's status dot. */
    private static int rowBackground(NetStyle.Ui ui, Object id, float x, float y, float w, boolean hovered) {
        int fill = Ui6Color.lerp(NetStyle.white(), NetStyle.hoverRow(), ui.hover(id, hovered));
        ui.c().roundRect(x, y, w, ROW, NetStyle.rowRadius(), fill);
        return fill;
    }

    private void drawFriend(NetStyle.Ui ui, Friend friend, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        String key = "friend." + friend.uuid();
        Ui6Input.State row = ui.widget(key, x, y, w, ROW);
        boolean inside = ui.in() != null && ui.in().pointerX() >= x && ui.in().pointerX() < x + w
                && ui.in().pointerY() >= y && ui.in().pointerY() < y + ROW;
        int behind = rowBackground(ui, key, x, y, w, inside);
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
        boolean acted = false;
        if (distance != null) {
            float width = NetStyle.pillWidth("Message", 14.0F, NetStyle.Kind.SOFT, 14.0F, true);
            right -= width;
            if (NetStyle.pill(ui, key + ".message", right, buttonY, width, 34.0F, "Message", 14.0F, NetStyle.Kind.SOFT,
                    NetIcons.CHAT)) {
                showThread(friend.uuid());
                acted = true;
            }

            unreadMark(c, friend, right + width - 3.0F, buttonY + 3.0F);
        } else {
            right -= 34.0F;
            if (NetStyle.roundButton(ui, key + ".message", right, buttonY, 34.0F, NetIcons.CHAT, 16.0F, NetStyle.soft(),
                    NetStyle.text())) {
                showThread(friend.uuid());
                acted = true;
            }

            unreadMark(c, friend, right + 31.0F, buttonY + 3.0F);
            right -= 8.0F;
            if (joinable) {
                float width = NetStyle.pillWidth("Join", 14.0F, NetStyle.Kind.PRIMARY, 16.0F, false);
                right -= width;
                if (NetStyle.pill(ui, key + ".join", right, buttonY, width, 34.0F, "Join", 14.0F, NetStyle.Kind.PRIMARY,
                        null)) {
                    this.client.connect(server);
                    acted = true;
                }
            } else if (state != State.OFFLINE) {
                float width = NetStyle.pillWidth("Invite", 14.0F, NetStyle.Kind.OUTLINE, 14.0F, false);
                right -= width;
                if (NetStyle.pill(ui, key + ".invite", right, buttonY, width, 34.0F, "Invite", 14.0F,
                        NetStyle.Kind.OUTLINE, null)) {
                    this.client.invite(friend);
                    acted = true;
                }
            }
        }

        float textWidth = right - (x + 60.0F) - 8.0F;
        NetStyle.line(c, NetStyle.medium(), NetStyle.medium().fit(friend.name(), 16.0F, textWidth), x + 60.0F, y + 17.0F,
                16.0F, NetStyle.text());
        String status = distance != null && server != null ? server.name() + " · " + Describe.distance(distance)
                + " from you" : Describe.place(friend.presence());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(status, 13.0F, textWidth), x + 60.0F, y + 35.5F, 13.0F,
                NetStyle.sub());
        if (!acted && row.clicked()) {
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
        NetStyle.line(c, NetStyle.body(), "Wants to be your friend", x + 60.0F, y + 35.5F, 13.0F, NetStyle.sub());
        if (NetStyle.roundButton(ui, "request.no." + request.id(), x + w - 44.0F, y + 9.0F, 34.0F, NetIcons.CLOSE, 14.0F,
                NetStyle.soft(), NetStyle.text())) {
            this.client.declineRequest(request);
        }

        float width = NetStyle.pillWidth("Accept", 14.0F, NetStyle.Kind.PRIMARY, 16.0F, false);
        if (NetStyle.pill(ui, "request.yes." + request.id(), x + w - 52.0F - width, y + 9.0F, width, 34.0F, "Accept",
                14.0F, NetStyle.Kind.PRIMARY, null)) {
            this.client.acceptRequest(request);
        }
    }

    private void drawLocal(NetStyle.Ui ui, String name, float x, float y, float w) {
        Ui6Canvas c = ui.c();
        UUID placeholder = UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Avatars.draw(c, placeholder, x + 10.0F, y + 7.0F, 38.0F, NetStyle.avatarRadius(38.0F), -1);
        NetStyle.line(c, NetStyle.medium(), name, x + 60.0F, y + 17.0F, 16.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), "Friend on this computer", x + 60.0F, y + 35.5F, 13.0F, NetStyle.sub());
        if (this.client.status() == NetworkClient.Status.ONLINE && NetStyle.pill(ui, "local." + name, x + w - 78.0F,
                y + 9.0F, 68.0F, 34.0F, "Add", 14.0F, NetStyle.Kind.OUTLINE, null)) {
            this.client.addFriend(name);
        }
    }

    private void drawFooter(NetStyle.Ui ui, float x, float y, boolean joined) {
        Ui6Canvas c = ui.c();
        c.rect(x, y, PANEL_WIDTH, 1.0F, NetStyle.divider());
        if (!joined) {
            NetStyle.line(c, NetStyle.body(), "Jello Network is off", x + 20.0F, y + 28.0F, 13.0F, NetStyle.sub());
            return;
        }

        boolean offline = this.client.choices().appearOffline();
        if (NetStyle.toggle(ui, "appear.offline", x + 20.0F, y + 14.0F, offline)) {
            this.client.setAppearOffline(!offline);
        }

        NetStyle.line(c, NetStyle.body(), "Appear offline", x + 76.0F, y + 28.0F, 14.0F, NetStyle.text());
        String status = switch (this.client.status()) {
            case ONLINE -> this.client.latency() < 0 ? "Connected" : "Connected · " + this.client.latency() + " ms";
            case CONNECTING -> "Connecting…";
            default -> "Network is offline";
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

    /** The gear's popover: the two switches the game itself may change. */
    private void drawSettings(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        ServerRef server = NetworkClient.currentServer();
        boolean here = server != null && !server.address().isEmpty() && this.client.choices().sharePosition();
        float h = here ? 154.0F : 96.0F;
        c.shadow(x, y, 292.0F, h, NetStyle.cardRadius(), NetStyle.panelShadow());
        c.roundRect(x, y, 292.0F, h, NetStyle.cardRadius(), NetStyle.white(), 1.0F, NetStyle.divider());
        ui.widget("settings", x, y, 292.0F, h);
        float row = y + 12.0F;
        if (here) {
            NetStyle.line(c, NetStyle.medium(), "Share my position here", x + 16.0F, row + 9.0F, 14.0F, NetStyle.text());
            NetStyle.line(c, NetStyle.body(), "With your party, on this server", x + 16.0F, row + 28.0F, 12.0F,
                    NetStyle.sub());
            boolean allowed = ServerRules.allowsPosition(server.address());
            if (NetStyle.toggle(ui, "settings.position", x + 230.0F, row + 5.0F, allowed)) {
                ServerRules.setAllowsPosition(server.address(), !allowed);
            }

            row += 58.0F;
        }

        NetStyle.line(c, NetStyle.medium(), "Show my cosmetics", x + 16.0F, row + 9.0F, 14.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), "To other Jello users", x + 16.0F, row + 28.0F, 12.0F, NetStyle.sub());
        boolean cosmetics = this.client.choices().showCosmetics();
        if (NetStyle.toggle(ui, "settings.cosmetics", x + 230.0F, row + 5.0F, cosmetics)) {
            this.client.setShowCosmetics(!cosmetics);
        }

        NetStyle.line(c, NetStyle.body(), "Other privacy choices are in the launcher.", x + 16.0F, row + 56.0F, 12.0F,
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

        if (NetStyle.roundButton(ui, "thread.back", x + 14.0F, y + 20.0F, 34.0F, NetIcons.BACK, 16.0F, NetStyle.field(),
                NetStyle.text())) {
            back();
            return;
        }

        Avatars.draw(c, friend.uuid(), x + 58.0F, y + 18.0F, 38.0F, NetStyle.avatarRadius(38.0F), -1);
        NetStyle.statusDot(c, x + 93.0F, y + 53.0F, 11.0F, friend.presence().state(), NetStyle.white());
        NetStyle.line(c, NetStyle.medium(), friend.name(), x + 108.0F, y + 28.0F, 16.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(Describe.place(friend.presence()), 13.0F, 160.0F),
                x + 108.0F, y + 47.0F, 13.0F, NetStyle.sub());
        if (NetStyle.roundButton(ui, "thread.report", x + PANEL_WIDTH - 48.0F, y + 20.0F, 34.0F, NetIcons.FLAG, 16.0F,
                NetStyle.field(), NetStyle.danger())) {
            this.confirm = "report";
        }

        if (NetStyle.roundButton(ui, "thread.block", x + PANEL_WIDTH - 90.0F, y + 20.0F, 34.0F, NetIcons.BLOCK, 16.0F,
                NetStyle.field(), NetStyle.danger())) {
            this.confirm = "block";
        }

        c.rect(x, y + 72.0F, PANEL_WIDTH, 1.0F, NetStyle.divider());
        float fieldY = y + h - 52.0F;
        drawBubbles(ui, uuid, x, y + 73.0F, fieldY - (y + 73.0F) - 10.0F);

        c.roundRect(x + 14.0F, fieldY, PANEL_WIDTH - 72.0F, 38.0F, NetStyle.buttonRadius(38.0F), NetStyle.field(), 1.0F,
                this.message.focused() ? NetStyle.accent() : NetStyle.field());
        this.message.draw(c, NetStyle.body(), x + 30.0F, fieldY + 19.0F, PANEL_WIDTH - 104.0F, NetStyle.size(14.0F), NetStyle.text(),
                NetStyle.sub(), "Message " + friend.name());
        if (ui.widget("message", x + 14.0F, fieldY, PANEL_WIDTH - 72.0F, 38.0F).clicked()) {
            this.message.focus(true);
        }

        if (NetStyle.roundButton(ui, "message.send", x + PANEL_WIDTH - 52.0F, fieldY, 38.0F, NetIcons.SEND, 18.0F,
                NetStyle.primary(), NetStyle.white())) {
            submit(this.message);
            this.message.focus(true);
        }
    }

    private void drawBubbles(NetStyle.Ui ui, UUID uuid, float x, float top, float height) {
        Ui6Canvas c = ui.c();
        List<Message> thread = this.client.thread(uuid);
        if (thread.size() != this.threadSize) {
            this.threadSize = thread.size();
            this.scroll = 0.0F; // stay at the newest
        }

        if (thread.isEmpty()) {
            NetStyle.line(c, NetStyle.body(), "No messages yet.", x + PANEL_WIDTH / 2.0F, top + 34.0F, 14.0F,
                    NetStyle.sub(), Ui6Canvas.Align.CENTER);
            this.maxScroll = 0.0F;
            return;
        }

        Ui6Font font = NetStyle.body();
        List<List<String>> wrapped = new ArrayList<>(thread.size());
        float content = 8.0F;
        for (Message entry : thread) {
            List<String> lines = wrap(font, entry.text(), 14.0F, 270.0F);
            wrapped.add(lines);
            content += lines.size() * 19.0F + 22.0F;
        }

        this.maxScroll = Math.max(0.0F, content - height);
        this.scroll = Math.min(this.scroll, this.maxScroll);
        c.push();
        c.clip(x, top, PANEL_WIDTH, height);
        float bottom = top + height + this.scroll;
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
            float left = mine ? x + PANEL_WIDTH - 14.0F - w : x + 14.0F;
            bottom -= h + 8.0F;
            c.roundRect(left, bottom, w, h, Math.min(17.0F, NetStyle.buttonRadius(h)), mine ? NetStyle.primary() : NetStyle.soft());
            for (int line = 0; line < lines.size(); line++) {
                NetStyle.line(c, font, lines.get(line), left + 14.0F, bottom + 16.5F + line * 19.0F, 14.0F,
                        mine ? NetStyle.white() : NetStyle.text());
            }
        }

        c.pop();
    }

    /** Greedy word wrap; a word longer than the line is cut. */
    private static List<String> wrap(Ui6Font font, String text, float size, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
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

    private void drawConfirm(NetStyle.Ui ui, float x, float y, float h) {
        Ui6Canvas c = ui.c();
        UUID uuid = this.partner;
        Friend friend = uuid == null ? null : this.client.friend(uuid);
        if (friend == null) {
            this.confirm = null;
            return;
        }

        boolean report = "report".equals(this.confirm);
        float height = report ? 250.0F : 152.0F;
        float left = x + 16.0F;
        float top = y + 80.0F;
        float w = PANEL_WIDTH - 32.0F;
        c.shadow(left, top, w, height, NetStyle.cardRadius(), NetStyle.panelShadow());
        c.roundRect(left, top, w, height, NetStyle.cardRadius(), NetStyle.white(), 1.0F, NetStyle.divider());
        ui.widget("confirm", left, top, w, height);
        NetStyle.line(c, NetStyle.medium(), (report ? "Report " : "Block ") + friend.name() + "?", left + 18.0F,
                top + 24.0F, 16.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), report ? "Your recent messages with them are sent to the moderators."
                : "Blocked players can't see you, invite you or message you.", left + 18.0F, top + 48.0F, 13.0F,
                NetStyle.sub());
        if (report) {
            String[][] reasons = {{"harassment", "Harassment"}, {"spam", "Spam"}, {"offensive_name", "Offensive name"},
                    {"other", "Something else"}};
            for (int i = 0; i < reasons.length; i++) {
                if (NetStyle.pill(ui, "report." + reasons[i][0], left + 18.0F, top + 64.0F + i * 40.0F, w - 36.0F, 34.0F,
                        reasons[i][1], 14.0F, NetStyle.Kind.OUTLINE, null)) {
                    this.client.report(friend.uuid(), reasons[i][0]);
                    this.confirm = null;
                }
            }

            if (NetStyle.pill(ui, "report.cancel", left + 18.0F, top + 222.0F, w - 36.0F, 22.0F, "Cancel", 13.0F,
                    NetStyle.Kind.PLAIN, null)) {
                this.confirm = null;
            }

            return;
        }

        float button = (w - 44.0F) / 2.0F;
        if (NetStyle.pill(ui, "block.yes", left + 18.0F, top + 96.0F, button, 38.0F, "Block", 14.0F,
                NetStyle.Kind.PRIMARY, null)) {
            this.client.block(friend.uuid());
            this.confirm = null;
            this.view = View.LIST;
        }

        if (NetStyle.pill(ui, "block.no", left + 26.0F + button, top + 96.0F, button, 38.0F, "Cancel", 14.0F,
                NetStyle.Kind.OUTLINE, null)) {
            this.confirm = null;
        }
    }

    // ------------------------------------------------------------------------------------------------ adding

    private void drawAdd(NetStyle.Ui ui, float x, float y, float h) {
        Ui6Canvas c = ui.c();
        if (NetStyle.roundButton(ui, "add.back", x + 14.0F, y + 20.0F, 34.0F, NetIcons.BACK, 16.0F, NetStyle.field(),
                NetStyle.text())) {
            back();
            return;
        }

        NetStyle.line(c, NetStyle.body(), "Add a friend", x + 60.0F, y + 37.0F, 24.0F, NetStyle.text());
        NetStyle.line(c, NetStyle.body(), "They need to have joined Jello Network too.", x + 22.0F, y + 84.0F, 14.0F,
                NetStyle.sub());
        float fieldY = y + 104.0F;
        c.roundRect(x + 22.0F, fieldY, PANEL_WIDTH - 44.0F, 38.0F, NetStyle.buttonRadius(38.0F), NetStyle.field(), 1.0F,
                this.newName.focused() ? NetStyle.accent() : NetStyle.field());
        this.newName.draw(c, NetStyle.body(), x + 38.0F, fieldY + 19.0F, PANEL_WIDTH - 76.0F, NetStyle.size(14.0F), NetStyle.text(),
                NetStyle.sub(), "Minecraft name");
        if (ui.widget("add.name", x + 22.0F, fieldY, PANEL_WIDTH - 44.0F, 38.0F).clicked()) {
            this.newName.focus(true);
        }

        if (NetStyle.pill(ui, "add.send", x + 22.0F, fieldY + 50.0F, PANEL_WIDTH - 44.0F, 38.0F, "Send request", 14.0F,
                NetStyle.Kind.PRIMARY, null)) {
            submit(this.newName);
        }

        List<FriendRequest> sent = this.client.outgoing();
        if (!sent.isEmpty()) {
            NetStyle.line(c, NetStyle.medium(), "SENT · " + sent.size(), x + 22.0F, fieldY + 116.0F, 12.0F, NetStyle.sub());
            float row = fieldY + 130.0F;
            for (FriendRequest request : sent) {
                if (row + ROW > y + h) {
                    break;
                }

                Avatars.draw(c, request.to().uuid(), x + 22.0F, row + 7.0F, 38.0F, NetStyle.avatarRadius(38.0F), -1);
                NetStyle.line(c, NetStyle.medium(), request.to().name(), x + 72.0F, row + 17.0F, 16.0F, NetStyle.text());
                NetStyle.line(c, NetStyle.body(), "Waiting for them", x + 72.0F, row + 35.5F, 13.0F, NetStyle.sub());
                if (NetStyle.pill(ui, "sent." + request.id(), x + PANEL_WIDTH - 102.0F, row + 9.0F, 80.0F, 34.0F, "Cancel",
                        14.0F, NetStyle.Kind.OUTLINE, null)) {
                    this.client.declineRequest(request);
                }

                row += ROW + 2.0F;
            }
        }
    }
}
