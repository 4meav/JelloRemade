package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.FriendProfile;
import com.mentalfrostbyte.jello.network.NetModels.ServerRef;
import com.mentalfrostbyte.jello.network.NetModels.SharedFolder;
import com.mentalfrostbyte.jello.network.NetModels.State;
import com.mentalfrostbyte.jello.network.NetModels.UserRef;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkCosmetics;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets.ButtonKind;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** The profile card (board "network-Profile"). */
public final class ProfileScreen extends NetScreen {
    private static final float WIDTH = 960.0F;
    private static final float HEIGHT = 600.0F;
    private static final float SIDE = 300.0F;
    /** In the hub: board pixels per unit. */
    private static final float HUB_SCALE = 1.15F;
    private static @Nullable Ui6Texture gradient;

    private final NetworkClient client = NetworkClient.get();
    private final UUID uuid;
    private final Screen parent;
    private @Nullable AvatarPreview preview;
    private float yaw = 24.0F;
    private boolean turning;
    private double turnFrom;
    private @Nullable String armed;

    /** The player's own card, opened from Orbit: what friends see, with no Block or Report. */
    private final boolean self;

    public ProfileScreen(UUID uuid, Screen parent) {
        this(uuid, parent, false);
    }

    private ProfileScreen(UUID uuid, Screen parent, boolean self) {
        super("Jello Profile", 1000.0F, 640.0F);
        this.uuid = uuid;
        this.parent = parent;
        this.self = self;
        if (!self) {
            this.client.loadProfile(uuid);
        }
    }

    /** Your own profile, as friends see it, with a way into the Wardrobe. */
    public static ProfileScreen self(Screen parent) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        UserRef me = NetworkClient.get().me();
        return new ProfileScreen(me != null ? me.uuid() : mc.getUser().getProfileId(), parent, true);
    }

    private Friend selfAsFriend() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        UserRef me = this.client.me();
        String name = me != null ? me.name() : mc.getUser().getName();
        boolean world = mc.level != null;
        State state = this.client.status() != NetworkClient.Status.ONLINE || this.client.choices().appearOffline()
                ? State.OFFLINE : world ? State.IN_GAME : State.ONLINE;
        ServerRef server = world ? NetworkClient.currentServer() : null;
        String dimension = world ? mc.level.dimension().identifier().toString() : "";
        return new Friend(this.uuid, name, 0L, new com.mentalfrostbyte.jello.network.NetModels.Presence(state,
                world ? (server == null ? "singleplayer" : "multiplayer") : "menu", server, dimension, 0,
                System.currentTimeMillis()), 0);
    }

    /** What this player has on, from the Wardrobe. */
    private static Map<CosmeticCategory, Cosmetic> ownOutfit() {
        Map<CosmeticCategory, Cosmetic> worn = new java.util.EnumMap<>(CosmeticCategory.class);
        for (CosmeticCategory category : CosmeticCategory.values()) {
            if (category != CosmeticCategory.EMOTES) {
                Cosmetic cosmetic = com.mentalfrostbyte.jello.cosmetics.CosmeticStore.equipped(category);
                if (cosmetic != null) {
                    worn.put(category, cosmetic);
                }
            }
        }

        return worn;
    }

    @Override
    public HubPage hubPage() {
        return this.self ? HubPage.PROFILE : HubPage.FRIENDS;
    }

    @Override
    public @Nullable String hubTitle() {
        if (this.self) {
            return null;
        }

        Friend friend = this.client.friend(this.uuid);
        return friend == null ? "" : friend.name();
    }

    @Override
    public void hubBack() {
        onClose();
    }

    @Override
    protected float pageScale() {
        return HUB_SCALE;
    }

    @Override
    public void onClose() {
        if (inHub()) {
            // Your own is a tab; a friend's goes back to where it was opened, else to Friends.
            if (this.self) {
                JelloHub.close();
                return;
            }

            if (this.parent == null) {
                JelloHub.go(HubPage.FRIENDS);
                return;
            }
        }

        this.minecraft.gui.setScreen(this.parent);
    }

    @Override
    protected boolean back() {
        if (this.armed != null) {
            this.armed = null;
            return true;
        }

        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        super.mouseClicked(event, doubleClick);
        if (event.button() == 0 && pointerX() >= this.sideX && pointerX() < this.sideX + SIDE && pointerY() > this.sideY + 56.0F
                && pointerY() < this.sideY + this.cardH - 56.0F) {
            this.turning = true;
            this.turnFrom = event.x();
        }

        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        this.turning = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.turning) {
            this.yaw += (float) (event.x() - this.turnFrom) * 1.6F;
            this.turnFrom = event.x();
        }

        return true;
    }

    /** Where the figure's side was drawn, and the size of the card: the hub's pane, or the screen's own. */
    private float sideX;
    private float sideY;
    private float cardW = WIDTH;
    private float cardH = HEIGHT;

    private static float cardTop(float height) {
        return Math.round((height - HEIGHT) / 2.0F - 8.0F);
    }

    @Override
    protected void paint(NetStyle.Ui ui, float width, float height) {
        Friend friend = this.self ? selfAsFriend() : this.client.friend(this.uuid);
        FriendProfile profile = this.self ? null : this.client.profile(this.uuid);
        if (friend == null) {
            onClose();
            return;
        }

        Ui6Canvas c = ui.c();
        c.glass(0.0F, 0.0F, width, height, 0.0F, NetStyle.backdrop(true));
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.hub.escClose", "Esc to close"), width - 30.0F, 28.0F, 15.0F, NetStyle.onDark(0.88F), Ui6Canvas.Align.RIGHT);
        float x = Math.round((width - WIDTH) / 2.0F);
        float y = cardTop(height);
        c.shadow(x, y, WIDTH, HEIGHT, NetStyle.cardRadius(), NetStyle.panelShadow());
        c.roundRect(x, y, WIDTH, HEIGHT, NetStyle.cardRadius(), NetStyle.white());
        drawCard(ui, friend, profile, x, y);
    }

    @Override
    protected void paintPage(NetStyle.Ui ui, JelloHub.Pane pane) {
        Friend friend = this.self ? selfAsFriend() : this.client.friend(this.uuid);
        if (friend == null) {
            this.minecraft.execute(() -> JelloHub.go(HubPage.FRIENDS));
            return;
        }

        this.cardW = pane.w() - 6.0F;
        this.cardH = pane.h();
        drawCard(ui, friend, this.self ? null : this.client.profile(this.uuid), pane.x() + 6.0F, pane.y());
    }

    private void drawCard(NetStyle.Ui ui, Friend friend, @Nullable FriendProfile profile, float x, float y) {
        this.sideX = x;
        this.sideY = y;
        Map<CosmeticCategory, Cosmetic> worn = this.self ? ownOutfit() : NetworkCosmetics.worn(
                profile != null && profile.loadout() != null ? profile.loadout() : this.client.loadoutOf(this.uuid));
        drawSide(ui, friend, worn, x, y);
        drawDetails(ui, friend, profile, x + SIDE + 34.0F, inHub() ? y - 24.0F : y);
    }

    private void drawSide(NetStyle.Ui ui, Friend friend, Map<CosmeticCategory, Cosmetic> worn, float x, float y) {
        Ui6Canvas c = ui.c();
        c.push();
        if (!inHub()) {
            c.clip(x, y, SIDE, this.cardH);
        }

        c.image(gradient(), x, y, inHub() ? SIDE : SIDE + 28.0F, this.cardH, 14.0F, Ui6Canvas.Fit.STRETCH, -1);
        c.pop();
        if (!inHub()) {
            drawBack(ui, x, y);
        }

        // The model is a GUI element of its own: submit what is under it first. It takes logical units.
        c.end();
        if (this.preview == null) {
            this.preview = new AvatarPreview(this.uuid, friend.name());
        }

        float d = density();
        this.preview.draw(kit().graphics(), (x + SIDE / 2.0F) * d, (y + 430.0F) * d, 148.0F * d, this.yaw, worn);

        List<String> chips = worn.values().stream().map(ProfileScreen::chip).toList();
        float chipY = y + this.cardH - 46.0F;
        float total = 0.0F;
        int shown = 0;
        for (String chip : chips) {
            float w = NetStyle.width(NetStyle.body(), chip, 13.0F) + 22.0F;
            if (total + w > SIDE - 32.0F) {
                break;
            }

            total += w + (shown == 0 ? 0.0F : 8.0F);
            shown++;
        }

        float chipX = x + (SIDE - total) / 2.0F;
        for (int i = 0; i < shown; i++) {
            float w = NetStyle.width(NetStyle.body(), chips.get(i), 13.0F) + 22.0F;
            c.roundRect(chipX, chipY, w, 26.0F, NetStyle.chipRadius(26.0F), NetStyle.white(), 1.0F, NetStyle.divider());
            NetStyle.line(c, NetStyle.body(), chips.get(i), chipX + 11.0F, chipY + 13.0F, 13.0F, NetStyle.text());
            chipX += w + 8.0F;
        }
    }

    private void drawBack(NetStyle.Ui ui, float x, float y) {
        Ui6Canvas c = ui.c();
        Ui6Input.State back = ui.widget("profile.back", x + 12.0F, y + 10.0F, 92.0F, 28.0F);
        int color = Ui6Color.lerp(NetStyle.sub(), NetStyle.text(), ui.hover("profile.back", back.hovered()));
        NetIcons.BACK.draw(c, x + 17.0F, y + 17.0F, 14.0F, color);
        NetStyle.line(c, NetStyle.body(), this.self ? "Orbit" : JelloText.t("orbit.friends.friends", "Friends"), x + 37.0F, y + 24.0F, 13.0F, color);
        if (back.clicked()) {
            onClose();
        }
    }

    /** "Dragon wings", "Top hat", "Sunset cape". */
    private static String chip(Cosmetic cosmetic) {
        String kind = switch (cosmetic.category()) {
            case CAPES -> JelloText.t("orbit.profile.kindCape", "cape");
            case WINGS -> JelloText.t("orbit.profile.kindWings", "wings");
            case HATS -> JelloText.t("orbit.profile.kindHat", "hat");
            case HALOS -> JelloText.t("orbit.profile.kindHalo", "halo");
            case PETS -> "";
            case EMOTES -> "";
        };
        String full = kind.isEmpty() || cosmetic.name().toLowerCase(java.util.Locale.ROOT).contains(kind)
                ? cosmetic.name() : cosmetic.name() + " " + kind;
        return full.charAt(0) + full.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    private static Ui6Texture gradient() {
        Ui6Texture texture = gradient;
        if (texture == null) {
            BufferedImage image = new BufferedImage(4, 128, BufferedImage.TYPE_INT_ARGB);
            for (int row = 0; row < 128; row++) {
                int color = Ui6Color.lerp(
                        Ui6Color.lerp(NetStyle.field(), NetStyle.accentWash(), 0.5F),
                        Ui6Color.lerp(NetStyle.softHover(), NetStyle.accentWash(), 0.3F), row / 127.0F);
                for (int column = 0; column < 4; column++) {
                    image.setRGB(column, row, color);
                }
            }

            texture = Ui6Texture.of("jello-network-profile-side", image);
            gradient = texture;
        }

        return texture;
    }

    private void drawDetails(NetStyle.Ui ui, Friend friend, @Nullable FriendProfile profile, float x, float y) {
        Ui6Canvas c = ui.c();
        float width = this.cardW - SIDE - 68.0F;
        State state = friend.presence().state();
        Avatars.draw(c, friend.uuid(), x, y + 30.0F, 64.0F);
        NetStyle.statusDot(c, x + 58.0F, y + 88.0F, 19.0F, state, NetStyle.white());
        float name = NetStyle.line(c, NetStyle.body(), friend.name(), x + 78.0F, y + 48.0F, 32.0F, NetStyle.text());
        NetStyle.userChip(c, x + 88.0F + name, y + 38.0F, NetStyle.accentWash(), NetStyle.accentInk());
        if (this.self) {
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.profile.selfSub", "This is how your friends see you"), x + 78.0F, y + 82.0F, 14.0F, NetStyle.sub());
        } else if (friend.since() > 0) {
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.profile.since", "Friends since {0}", Describe.month(friend.since())), x + 78.0F, y + 82.0F, 14.0F,
                    NetStyle.sub());
        }

        float top = y + 110.0F;
        top = drawNow(ui, friend, x, top, width) + 16.0F;
        if (profile != null && profile.mutualCount() > 0) {
            top = drawMutual(c, profile, x, top) + 16.0F;
        }

        if (profile != null) {
            top = drawShared(c, profile, x, top, width);
        }

        float buttons = top + 2.0F;
        if (this.self) {
            float edit = Ui6Widgets.buttonWidth(kit(), Ui6Icon.STAR, JelloText.t("orbit.profile.editWardrobe", "Edit wardrobe"), 42.0F);
            if (Ui6Widgets.button(kit(), "profile.wardrobe", Ui6Icon.STAR, JelloText.t("orbit.profile.editWardrobe", "Edit wardrobe"), x, buttons, edit, 42.0F,
                    ButtonKind.TONAL)) {
                if (inHub()) {
                    JelloHub.go(HubPage.COSMETICS);
                    return;
                }

                com.mentalfrostbyte.jello.network.NetworkEntry.reopenHubAfter(OrbitHubScreen.Page.HOME);
                com.mentalfrostbyte.jello.cosmetics.WardrobeScreen.open();
            }

            return;
        }

        float message = Ui6Widgets.buttonWidth(kit(), Ui6Icon.CHAT, JelloText.t("orbit.friends.message", "Message"), 42.0F);
        if (Ui6Widgets.button(kit(), "profile.message", Ui6Icon.CHAT, JelloText.t("orbit.friends.message", "Message"), x, buttons, message, 42.0F,
                ButtonKind.TONAL)) {
            this.minecraft.gui.setScreen(FriendsScreen.openThread(this.uuid));
            return;
        }

        String remove = "remove".equals(this.armed) ? JelloText.t("orbit.profile.removeSure", "Click again to remove") : JelloText.t("orbit.profile.remove", "Remove friend");
        textButton(ui, "profile.remove", x + message + 30.0F, buttons + 3.0F, null, remove, NetStyle.sub(), NetStyle.soft(),
                () -> {
                    if ("remove".equals(this.armed)) {
                        this.client.removeFriend(this.uuid);
                        onClose();
                    } else {
                        this.armed = "remove";
                    }
                });

        drawSafety(ui, x, this.sideY + this.cardH - 72.0F, width);
    }

    private float drawNow(NetStyle.Ui ui, Friend friend, float x, float top, float width) {
        Ui6Canvas c = ui.c();
        State state = friend.presence().state();
        ServerRef server = friend.presence().server();
        c.roundRect(x, top, width, 102.0F, NetStyle.cardRadius(), NetStyle.field());
        String header = state == State.IN_GAME ? JelloText.t("orbit.profile.playingNow", "PLAYING NOW") : state == State.ONLINE ? JelloText.t("orbit.friends.groupOnline", "ONLINE") : JelloText.t("orbit.friends.groupOffline", "OFFLINE");
        NetStyle.line(c, NetStyle.medium(), header, x + 18.0F, top + 24.0F, 12.0F, NetStyle.sub());

        float right = x + width - 18.0F;
        float buttonY = top + 46.0F;
        if (state != State.OFFLINE && !this.self) {
            float invite = Ui6Widgets.buttonWidth(kit(), Ui6Icon.USERS, JelloText.t("orbit.profile.inviteToParty", "Invite to party"), 40.0F);
            right -= invite;
            if (Ui6Widgets.button(kit(), "profile.invite", Ui6Icon.USERS, JelloText.t("orbit.profile.inviteToParty", "Invite to party"), right, buttonY, invite, 40.0F,
                    ButtonKind.SECONDARY)) {
                this.client.invite(friend);
            }

            right -= 10.0F;
            if (server != null && !server.address().isEmpty()) {
                float join = Ui6Widgets.buttonWidth(kit(), null, JelloText.t("orbit.friends.join", "Join"), 40.0F) + 10.0F;
                right -= join;
                if (Ui6Widgets.button(kit(), "profile.join", JelloText.t("orbit.friends.join", "Join"), right, buttonY, join, 40.0F, ButtonKind.PRIMARY)) {
                    this.client.connect(server);
                }
            }
        }

        String title = state == State.IN_GAME && server != null ? server.name()
                : state == State.OFFLINE ? Describe.lastSeen(friend.presence().lastSeenAt())
                : Describe.place(friend.presence());
        NetStyle.line(c, NetStyle.medium(), NetStyle.medium().fit(title, 19.0F, right - x - 36.0F), x + 18.0F, top + 54.0F,
                19.0F, NetStyle.text());
        StringBuilder detail = new StringBuilder();
        if (state == State.IN_GAME) {
            detail.append(Describe.dimension(friend.presence().dimension()));
            if (friend.presence().players() > 0 && server != null) {
                detail.append(detail.isEmpty() ? "" : " · ").append(friend.presence().players() == 1 ? JelloText.t("orbit.profile.onePlayer", "1 player") : JelloText.t("orbit.profile.players", "{0} players", friend.presence().players()));
            }
        }

        if (!detail.isEmpty()) {
            c.circle(x + 22.0F, top + 78.0F, 4.0F, NetStyle.online());
            NetStyle.line(c, NetStyle.body(), detail.toString(), x + 33.0F, top + 78.0F, 13.5F, NetStyle.sub());
        }

        return top + 102.0F;
    }

    private float drawMutual(Ui6Canvas c, FriendProfile profile, float x, float top) {
        int count = profile.mutualCount();
        NetStyle.line(c, NetStyle.medium(), count == 1 ? JelloText.t("orbit.profile.mutualOne", "1 MUTUAL FRIEND") : JelloText.t("orbit.profile.mutualMany", "{0} MUTUAL FRIENDS", count), x, top + 8.0F, 12.0F,
                NetStyle.sub());
        List<UserRef> mutual = profile.mutual().subList(0, Math.min(4, profile.mutual().size()));
        float face = x;
        for (UserRef user : mutual) {
            c.roundRect(face - 2.0F, top + 24.0F, 38.0F, 38.0F, NetStyle.avatarRadius(38.0F), NetStyle.white());
            Avatars.draw(c, user.uuid(), face, top + 26.0F, 34.0F, NetStyle.avatarRadius(34.0F), -1);
            face += 26.0F;
        }

        String names = mutual.stream().limit(2).map(UserRef::name).collect(Collectors.joining(", "));
        int more = count - Math.min(2, mutual.size());
        if (more > 0) {
            names = JelloText.t("orbit.profile.mutualMore", "{0} and {1} more", names, more);
        }

        NetStyle.line(c, NetStyle.body(), names, face + 20.0F, top + 43.0F, 14.0F, NetStyle.bodyText());
        return top + 60.0F;
    }

    private float drawShared(Ui6Canvas c, FriendProfile profile, float x, float top, float width) {
        List<SharedFolder> folders = profile.folders().subList(0, Math.min(2, profile.folders().size()));
        int rows = folders.size() + (profile.lastTogetherAt() > 0 ? 1 : 0);
        if (rows == 0) {
            return top;
        }

        float height = rows * 30.0F + (rows - 1) * 2.0F + 20.0F;
        c.roundRect(x, top, width, height, NetStyle.cardRadius(), 0, 1.0F, NetStyle.divider());
        float row = top + 25.0F;
        for (SharedFolder folder : folders) {
            NetIcons.FOLDER.draw(c, x + 16.0F, row - 8.0F, 16.0F, NetStyle.accentInk());
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.profile.sharedFolder", "{0}, a shared waypoint folder", folder.name()), x + 42.0F, row, 14.0F,
                    NetStyle.bodyText());
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.profile.waypoints", "{0} waypoints", folder.waypointCount()), x + width - 16.0F, row, 14.0F,
                    NetStyle.sub(), Ui6Canvas.Align.RIGHT);
            row += 32.0F;
        }

        if (profile.lastTogetherAt() > 0) {
            NetIcons.USERS.draw(c, x + 16.0F, row - 8.0F, 16.0F, NetStyle.accentInk());
            NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.profile.lastTogether", "Last played together"), x + 42.0F, row, 14.0F, NetStyle.bodyText());
            ServerRef server = profile.lastTogetherServer();
            String when = server == null ? Describe.day(profile.lastTogetherAt()) : JelloText.t("orbit.profile.dayAt", "{0}, {1}", Describe.day(profile.lastTogetherAt()), server.name());
            NetStyle.line(c, NetStyle.body(), when, x + width - 16.0F, row, 14.0F, NetStyle.sub(), Ui6Canvas.Align.RIGHT);
        }

        return top + height + 16.0F;
    }

    /** Block and Report along the bottom; each asks once more, or for a reason. */
    private void drawSafety(NetStyle.Ui ui, float x, float top, float width) {
        Ui6Canvas c = ui.c();
        c.rect(x, top, width, 1.0F, NetStyle.divider());
        float row = top + 14.0F;
        if ("report".equals(this.armed)) {
            String[][] reasons = {{"harassment", JelloText.t("orbit.friends.reasonHarassment", "Harassment")}, {"spam", JelloText.t("orbit.friends.reasonSpam", "Spam")}, {"offensive_name", JelloText.t("orbit.friends.reasonName", "Offensive name")},
                    {"cheating", JelloText.t("orbit.profile.reasonCheating", "Cheating")}, {"other", JelloText.t("orbit.profile.reasonOther", "Other")}};
            float at = x;
            for (String[] reason : reasons) {
                float w = Ui6Widgets.buttonWidth(kit(), null, reason[1], 30.0F);
                if (Ui6Widgets.button(kit(), "profile.report." + reason[0], reason[1], at, row + 3.0F, w, 30.0F,
                        ButtonKind.SECONDARY)) {
                    this.client.report(this.uuid, reason[0]);
                    this.armed = null;
                }

                at += w + 8.0F;
            }

            return;
        }

        String block = "block".equals(this.armed) ? JelloText.t("orbit.profile.blockSure", "Click again to block") : JelloText.t("orbit.friends.block", "Block");
        float after = textButton(ui, "profile.block", x, row, NetIcons.BLOCK, block, NetStyle.danger(), NetStyle.dangerWash(), () -> {
            if ("block".equals(this.armed)) {
                this.client.block(this.uuid);
                onClose();
            } else {
                this.armed = "block";
            }
        });
        textButton(ui, "profile.report", after + 22.0F, row, NetIcons.FLAG, JelloText.t("orbit.profile.report", "Report"), NetStyle.danger(), NetStyle.dangerWash(),
                () -> this.armed = "report");
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.profile.blocked1", "Blocked players can't see you,"), x + width, row + 9.0F, 13.0F, NetStyle.sub(),
                Ui6Canvas.Align.RIGHT);
        NetStyle.line(c, NetStyle.body(), JelloText.t("orbit.profile.blocked2", "invite you or message you."), x + width, row + 27.0F, 13.0F, NetStyle.sub(),
                Ui6Canvas.Align.RIGHT);
    }

    /** The card's quiet links (Block, Report, Remove friend): text that washes on hover. Returns its right edge. */
    private static float textButton(NetStyle.Ui ui, Object id, float x, float y, @Nullable NetIcons icon, String label,
                                    int color, int wash, Runnable action) {
        Ui6Canvas c = ui.c();
        float text = icon == null ? 0.0F : 23.0F;
        float width = text + NetStyle.width(NetStyle.medium(), label, 15.0F);
        Ui6Input.State state = ui.widget(id, x, y, width, 36.0F);
        float hover = ui.hover(id, state.hovered());
        c.roundRect(x - 8.0F, y, width + 16.0F, 36.0F, NetStyle.buttonRadius(36.0F), Ui6Color.mulAlpha(wash, hover));
        if (icon != null) {
            icon.draw(c, x, y + 10.0F, 16.0F, color);
        }

        NetStyle.line(c, NetStyle.medium(), label, x + text, y + 18.0F, 15.0F, color);
        if (state.clicked()) {
            action.run();
        }

        return x + width;
    }
}
