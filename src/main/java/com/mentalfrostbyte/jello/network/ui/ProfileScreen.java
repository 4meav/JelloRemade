package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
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
import net.minecraft.client.gui.GuiGraphicsExtractor;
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
    private static @Nullable Ui6Texture gradient;

    private final NetworkClient client = NetworkClient.get();
    private final UUID uuid;
    private final Screen parent;
    private @Nullable AvatarPreview preview;
    private @Nullable GuiGraphicsExtractor graphics;
    private float yaw = 24.0F;
    private boolean turning;
    private double turnFrom;
    private @Nullable String armed;

    public ProfileScreen(UUID uuid, Screen parent) {
        super("Jello Profile");
        this.uuid = uuid;
        this.parent = parent;
        this.client.loadProfile(uuid);
    }

    @Override
    public void onClose() {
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
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        this.graphics = graphics;
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        this.graphics = null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        super.mouseClicked(event, doubleClick);
        float x = (this.lastWidth - WIDTH) / 2.0F;
        float y = cardTop(this.lastHeight);
        if (event.button() == 0 && pointerX() >= x && pointerX() < x + SIDE && pointerY() > y + 56.0F
                && pointerY() < y + HEIGHT - 56.0F) {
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

    private float lastWidth;
    private float lastHeight;

    private static float cardTop(float height) {
        return Math.round((height - HEIGHT) / 2.0F - 8.0F);
    }

    @Override
    protected void draw(NetStyle.Ui ui, float width, float height) {
        this.lastWidth = width;
        this.lastHeight = height;
        Friend friend = this.client.friend(this.uuid);
        FriendProfile profile = this.client.profile(this.uuid);
        if (friend == null) {
            onClose();
            return;
        }

        Ui6Canvas c = ui.c();
        c.glass(0.0F, 0.0F, width, height, 0.0F, NetStyle.backdrop(true));
        NetStyle.line(c, NetStyle.body(), "Esc to close", width - 30.0F, 28.0F, 15.0F, NetStyle.onDark(0.88F), Ui6Canvas.Align.RIGHT);
        float x = Math.round((width - WIDTH) / 2.0F);
        float y = cardTop(height);
        c.shadow(x, y, WIDTH, HEIGHT, NetStyle.cardRadius(), NetStyle.panelShadow());
        c.roundRect(x, y, WIDTH, HEIGHT, NetStyle.cardRadius(), NetStyle.white());
        Map<CosmeticCategory, Cosmetic> worn = NetworkCosmetics.worn(
                profile != null && profile.loadout() != null ? profile.loadout() : this.client.loadoutOf(this.uuid));
        drawSide(ui, friend, worn, x, y);
        drawDetails(ui, friend, profile, x + SIDE + 34.0F, y);
    }

    private void drawSide(NetStyle.Ui ui, Friend friend, Map<CosmeticCategory, Cosmetic> worn, float x, float y) {
        Ui6Canvas c = ui.c();
        c.push();
        c.clip(x, y, SIDE, HEIGHT);
        c.image(gradient(), x, y, SIDE + 28.0F, HEIGHT, 14.0F, Ui6Canvas.Fit.STRETCH, -1);
        c.pop();

        Ui6Input.State back = ui.widget("profile.back", x + 12.0F, y + 10.0F, 92.0F, 28.0F);
        int color = Ui6Color.lerp(NetStyle.sub(), NetStyle.text(), ui.hover("profile.back", back.hovered()));
        NetIcons.BACK.draw(c, x + 17.0F, y + 17.0F, 14.0F, color);
        NetStyle.line(c, NetStyle.body(), "Friends", x + 37.0F, y + 24.0F, 13.0F, color);
        if (back.clicked()) {
            onClose();
        }

        if (this.graphics != null) {
            // The model is a GUI element of its own: submit what is under it first.
            c.end();
            if (this.preview == null) {
                this.preview = new AvatarPreview(this.uuid, friend.name());
            }

            this.preview.draw(this.graphics, x + SIDE / 2.0F, y + 430.0F, 148.0F, this.yaw, worn);
        }

        List<String> chips = worn.values().stream().map(ProfileScreen::chip).toList();
        float chipY = y + HEIGHT - 46.0F;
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

    /** "Dragon wings", "Top hat", "Sunset cape". */
    private static String chip(Cosmetic cosmetic) {
        String kind = switch (cosmetic.category()) {
            case CAPES -> "cape";
            case WINGS -> "wings";
            case HATS -> "hat";
            case HALOS -> "halo";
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
        float width = WIDTH - SIDE - 68.0F;
        State state = friend.presence().state();
        Avatars.draw(c, friend.uuid(), x, y + 30.0F, 64.0F);
        NetStyle.statusDot(c, x + 58.0F, y + 88.0F, 19.0F, state, NetStyle.white());
        float name = NetStyle.line(c, NetStyle.body(), friend.name(), x + 78.0F, y + 48.0F, 32.0F, NetStyle.text());
        NetStyle.userChip(c, x + 88.0F + name, y + 38.0F, NetStyle.accentWash(), NetStyle.accentInk());
        if (friend.since() > 0) {
            NetStyle.line(c, NetStyle.body(), "Friends since " + Describe.month(friend.since()), x + 78.0F, y + 82.0F, 14.0F,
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
        float message = NetStyle.pillWidth("Message", 15.0F, NetStyle.Kind.SOFT, 22.0F, true);
        if (NetStyle.pill(ui, "profile.message", x, buttons, message, 42.0F, "Message", 15.0F, NetStyle.Kind.SOFT,
                NetIcons.CHAT)) {
            this.minecraft.gui.setScreen(FriendsScreen.openThread(this.uuid));
            return;
        }

        String remove = "remove".equals(this.armed) ? "Click again to remove" : "Remove friend";
        float removeWidth = NetStyle.pillWidth(remove, 15.0F, NetStyle.Kind.PLAIN, 20.0F, false);
        if (NetStyle.pill(ui, "profile.remove", x + message + 10.0F, buttons, removeWidth, 42.0F, remove, 15.0F,
                NetStyle.Kind.PLAIN, null)) {
            if ("remove".equals(this.armed)) {
                this.client.removeFriend(this.uuid);
                onClose();
                return;
            }

            this.armed = "remove";
        }

        drawSafety(ui, x, y + HEIGHT - 72.0F, width);
    }

    private float drawNow(NetStyle.Ui ui, Friend friend, float x, float top, float width) {
        Ui6Canvas c = ui.c();
        State state = friend.presence().state();
        ServerRef server = friend.presence().server();
        c.roundRect(x, top, width, 102.0F, NetStyle.cardRadius(), NetStyle.field());
        String header = state == State.IN_GAME ? "PLAYING NOW" : state == State.ONLINE ? "ONLINE" : "OFFLINE";
        NetStyle.line(c, NetStyle.medium(), header, x + 18.0F, top + 24.0F, 12.0F, NetStyle.sub());

        float right = x + width - 18.0F;
        float buttonY = top + 46.0F;
        if (state != State.OFFLINE) {
            float invite = NetStyle.pillWidth("Invite to party", 15.0F, NetStyle.Kind.OUTLINE, 18.0F, true);
            right -= invite;
            if (NetStyle.pill(ui, "profile.invite", right, buttonY, invite, 40.0F, "Invite to party", 15.0F,
                    NetStyle.Kind.OUTLINE, NetIcons.USER_PLUS)) {
                this.client.invite(friend);
            }

            right -= 10.0F;
            if (server != null && !server.address().isEmpty()) {
                float join = NetStyle.pillWidth("Join", 15.0F, NetStyle.Kind.PRIMARY, 24.0F, false);
                right -= join;
                if (NetStyle.pill(ui, "profile.join", right, buttonY, join, 40.0F, "Join", 15.0F, NetStyle.Kind.PRIMARY,
                        null)) {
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
                detail.append(detail.isEmpty() ? "" : " · ").append(friend.presence().players())
                        .append(friend.presence().players() == 1 ? " player" : " players");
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
        NetStyle.line(c, NetStyle.medium(), count + (count == 1 ? " MUTUAL FRIEND" : " MUTUAL FRIENDS"), x, top + 8.0F, 12.0F,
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
            names += " and " + more + " more";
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
            NetStyle.line(c, NetStyle.body(), folder.name() + ", a shared waypoint folder", x + 42.0F, row, 14.0F,
                    NetStyle.bodyText());
            NetStyle.line(c, NetStyle.body(), folder.waypointCount() + " waypoints", x + width - 16.0F, row, 14.0F,
                    NetStyle.sub(), Ui6Canvas.Align.RIGHT);
            row += 32.0F;
        }

        if (profile.lastTogetherAt() > 0) {
            NetIcons.USERS.draw(c, x + 16.0F, row - 8.0F, 16.0F, NetStyle.accentInk());
            NetStyle.line(c, NetStyle.body(), "Last played together", x + 42.0F, row, 14.0F, NetStyle.bodyText());
            ServerRef server = profile.lastTogetherServer();
            String when = Describe.day(profile.lastTogetherAt()) + (server == null ? "" : ", " + server.name());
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
            String[][] reasons = {{"harassment", "Harassment"}, {"spam", "Spam"}, {"offensive_name", "Offensive name"},
                    {"cheating", "Cheating"}, {"other", "Other"}};
            float at = x;
            for (String[] reason : reasons) {
                float w = NetStyle.pillWidth(reason[1], 13.0F, NetStyle.Kind.OUTLINE, 12.0F, false);
                if (NetStyle.pill(ui, "profile.report." + reason[0], at, row + 3.0F, w, 30.0F, reason[1], 13.0F,
                        NetStyle.Kind.OUTLINE, null)) {
                    this.client.report(this.uuid, reason[0]);
                    this.armed = null;
                }

                at += w + 8.0F;
            }

            return;
        }

        String block = "block".equals(this.armed) ? "Click again to block" : "Block";
        float after = dangerButton(ui, "profile.block", x, row, NetIcons.BLOCK, block, () -> {
            if ("block".equals(this.armed)) {
                this.client.block(this.uuid);
                onClose();
            } else {
                this.armed = "block";
            }
        });
        dangerButton(ui, "profile.report", after + 22.0F, row, NetIcons.FLAG, "Report", () -> this.armed = "report");
        NetStyle.line(c, NetStyle.body(), "Blocked players can't see you,", x + width, row + 9.0F, 13.0F, NetStyle.sub(),
                Ui6Canvas.Align.RIGHT);
        NetStyle.line(c, NetStyle.body(), "invite you or message you.", x + width, row + 27.0F, 13.0F, NetStyle.sub(),
                Ui6Canvas.Align.RIGHT);
    }

    private static float dangerButton(NetStyle.Ui ui, Object id, float x, float y, NetIcons icon, String label,
                                      Runnable action) {
        Ui6Canvas c = ui.c();
        float width = 23.0F + NetStyle.width(NetStyle.medium(), label, 15.0F);
        Ui6Input.State state = ui.widget(id, x, y, width, 36.0F);
        float hover = ui.hover(id, state.hovered());
        c.roundRect(x - 8.0F, y, width + 16.0F, 36.0F, NetStyle.buttonRadius(36.0F), Ui6Color.mulAlpha(NetStyle.dangerWash(), hover));
        icon.draw(c, x, y + 10.0F, 16.0F, NetStyle.danger());
        NetStyle.line(c, NetStyle.medium(), label, x + 23.0F, y + 18.0F, 15.0F, NetStyle.danger());
        if (state.clicked()) {
            action.run();
        }

        return x + width;
    }
}
