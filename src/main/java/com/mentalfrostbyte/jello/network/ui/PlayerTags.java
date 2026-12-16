package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.cosmetics.Emote;
import com.mentalfrostbyte.jello.network.NetModels.Member;
import com.mentalfrostbyte.jello.network.NetModels.Party;
import com.mentalfrostbyte.jello.network.NetModels.Position;
import com.mentalfrostbyte.jello.network.NetModels.ServerRef;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkCosmetics;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The tags over other players' heads (boards "network-PartyHud" and "network-ThirdPerson"): party members with their
 * distance, even far away, and other Jello users in plain sight with the J badge, their emote and, under the crosshair,
 * a card with what they wear. Someone who is not in the party is only tagged while the player could see them anyway.
 */
public final class PlayerTags {
    private static final double USER_RANGE = 32.0;
    private static final Set<UUID> TAGGED = new HashSet<>();
    private static @Nullable UUID forced;

    private PlayerTags() {
    }

    /** True while this player has a Jello tag. */
    public static boolean tagged(UUID uuid) {
        return TAGGED.contains(uuid);
    }

    /** Mock only: whose card shows, instead of the player under the crosshair. */
    public static void forceCard(@Nullable UUID uuid) {
        forced = uuid;
    }

    static void clear() {
        TAGGED.clear();
    }

    static void draw(NetStyle.Ui ui, Minecraft mc, DeltaTracker delta) {
        TAGGED.clear();
        if (mc.level == null || mc.player == null) {
            return;
        }

        NetworkClient client = NetworkClient.get();
        float partial = delta.getGameTimeDeltaPartialTick(false);
        Projection screen = new Projection(mc.gameRenderer.mainCamera(), ui.c().rootWidth(), ui.c().rootHeight());
        Party party = client.party();
        ServerRef server = NetworkClient.currentServer();
        boolean restricted = server != null && !ServerRules.allowsPosition(server.address());
        for (AbstractClientPlayer player : mc.level.players()) {
            UUID uuid = player.getUUID();
            if (player == mc.player || party != null && party.member(uuid) != null || !client.isJelloUser(uuid)
                    || !inSight(mc, player, USER_RANGE)) {
                continue;
            }

            TAGGED.add(uuid);
            float[] at = screen.project(player.getPosition(partial).add(0.0, player.getBbHeight() + 0.45, 0.0));
            if (at != null) {
                userTag(ui.c(), client, uuid, player.getScoreboardName(), at[0], at[1]);
                if (forced == null ? underCrosshair(screen, player, partial) : forced.equals(uuid)) {
                    hoverCard(ui.c(), client, uuid, player.getScoreboardName(), screen);
                }
            }
        }

        if (party == null) {
            return;
        }

        for (Member member : party.members()) {
            if (client.isMe(member.uuid())) {
                continue;
            }

            Vec3 at = memberAt(mc, client, member, server, restricted, partial);
            if (at == null) {
                continue;
            }

            float[] point = screen.project(at);
            if (point != null) {
                AbstractClientPlayer here = player(mc, member.uuid());
                if (here != null) {
                    TAGGED.add(member.uuid());
                }

                partyTag(ui.c(), client, member, at.distanceTo(mc.player.position()), point[0], point[1]);
            }
        }
    }

    private static @Nullable AbstractClientPlayer player(Minecraft mc, UUID uuid) {
        for (AbstractClientPlayer player : mc.level.players()) {
            if (player.getUUID().equals(uuid)) {
                return player;
            }
        }

        return null;
    }

    private static boolean inSight(Minecraft mc, AbstractClientPlayer player, double range) {
        return !player.isInvisible() && !player.isDiscrete() && !player.isSpectator()
                && mc.player.distanceToSqr(player) <= range * range && mc.player.hasLineOfSight(player);
    }

    /** Where a party member's tag points: over their head, or at the last position they sent. */
    private static @Nullable Vec3 memberAt(Minecraft mc, NetworkClient client, Member member, @Nullable ServerRef server,
                                           boolean restricted, float partial) {
        AbstractClientPlayer here = player(mc, member.uuid());
        if (here != null) {
            // On a server that bans it, no looking through walls for anyone.
            if (restricted && !inSight(mc, here, 64.0)) {
                return null;
            }

            return here.getPosition(partial).add(0.0, here.getBbHeight() + 0.1, 0.0);
        }

        Position position = client.positionOf(member.uuid());
        if (restricted || position == null || !position.dimension().equals(mc.level.dimension().identifier().toString())
                || !position.server().equals(server == null ? "" : server.address())) {
            return null;
        }

        return new Vec3(position.x(), position.y() + 1.9, position.z());
    }

    private static void partyTag(Ui6Canvas c, NetworkClient client, Member member, double distance, float x, float y) {
        String meters = Describe.distance(distance);
        float name = NetStyle.width(c, NetStyle.medium(), member.name(), 13.0F);
        float away = NetStyle.width(c, NetStyle.body(), meters, 13.0F);
        float width = 4.0F + 22.0F + 7.0F + name + 8.0F + away + 12.0F;
        float left = Math.round(x - width / 2.0F);
        float top = Math.round(y - 84.0F);
        c.glass(left, top, width, 30.0F, NetStyle.chipRadius(30.0F), NetStyle.darkGlass());
        Avatars.draw(c, member.uuid(), left + 4.0F, top + 4.0F, 22.0F, NetStyle.chipRadius(22.0F), -1);
        NetStyle.line(c, NetStyle.medium(), member.name(), left + 33.0F, top + 15.0F, 13.0F, NetStyle.onDark());
        NetStyle.line(c, NetStyle.body(), meters, left + 41.0F + name, top + 15.0F, 13.0F, NetStyle.onDark(0.82F));
        // The stem fades towards the head.
        for (int i = 0; i < 6; i++) {
            c.rect(x - 1.0F, top + 30.0F + i * 9.0F, 2.0F, 9.0F, Ui6Color.mulAlpha(NetStyle.onDark(), 0.85F - i * 0.14F));
        }
    }

    private static void userTag(Ui6Canvas c, NetworkClient client, UUID uuid, String name, float x, float y) {
        boolean friend = client.friend(uuid) != null;
        float text = NetStyle.width(c, NetStyle.medium(), name, 14.0F);
        float width = 8.0F + 16.0F + 7.0F + text + (friend ? 7.0F + 14.0F : 0.0F) + 12.0F;
        float left = Math.round(x - width / 2.0F);
        float top = Math.round(y - 28.0F);
        c.glass(left, top, width, 28.0F, NetStyle.chipRadius(28.0F), NetStyle.darkGlass());
        NetStyle.badge(c, left + 8.0F, top + 6.0F, 16.0F);
        NetStyle.line(c, NetStyle.medium(), name, left + 31.0F, top + 14.0F, 14.0F, NetStyle.onDark());
        if (friend) {
            NetIcons.USERS.draw(c, left + 38.0F + text, top + 7.0F, 14.0F, NetStyle.accentBright(0.5F));
        }

        Emote emote = playing(client, uuid);
        if (emote != null) {
            float label = NetStyle.width(c, NetStyle.medium(), emote.title, 13.5F);
            float chip = 8.0F + 12.0F + 8.0F + label + 14.0F;
            float chipLeft = Math.round(x - chip / 2.0F);
            c.roundRect(chipLeft, top - 36.0F, chip, 30.0F, NetStyle.chipRadius(30.0F), NetStyle.primary());
            NetIcons.PLAY.draw(c, chipLeft + 10.0F, top - 27.0F, 12.0F, NetStyle.onDark());
            NetStyle.line(c, NetStyle.medium(), emote.title, chipLeft + 28.0F, top - 21.0F, 13.5F, NetStyle.onDark());
        }
    }

    private static @Nullable Emote playing(NetworkClient client, UUID uuid) {
        NetworkClient.RemoteEmote emote = client.emote(uuid);
        if (emote == null) {
            return null;
        }

        float seconds = (System.currentTimeMillis() - emote.startedAt()) / 1000.0F;
        return emote.emote().loops() || seconds < emote.emote().seconds ? emote.emote() : null;
    }

    /** True when the middle of the screen is on the player's body. */
    private static boolean underCrosshair(Projection screen, AbstractClientPlayer player, float partial) {
        Vec3 feet = player.getPosition(partial);
        float[] low = screen.project(feet);
        float[] high = screen.project(feet.add(0.0, player.getBbHeight(), 0.0));
        if (low == null || high == null) {
            return false;
        }

        float height = low[1] - high[1];
        return Math.abs(screen.width / 2.0F - high[0]) < height * 0.3F && screen.height / 2.0F > high[1] - 8.0F
                && screen.height / 2.0F < low[1] + 8.0F;
    }

    private static void hoverCard(Ui6Canvas c, NetworkClient client, UUID uuid, String name, Projection screen) {
        Map<CosmeticCategory, Cosmetic> worn = NetworkCosmetics.worn(client.loadoutOf(uuid));
        float chip = 4.0F + 12.0F + 5.0F + NetStyle.width(c, NetStyle.medium(), "Jello user", 12.0F) + 8.0F;
        float width = Math.max(200.0F, 14.0F + NetStyle.width(c, NetStyle.medium(), name, 14.0F) + 8.0F + chip + 14.0F);
        float height = 12.0F + 20.0F + worn.size() * 24.0F + 12.0F;
        float left = Math.round(screen.width / 2.0F - 80.0F);
        float top = Math.round(screen.height / 2.0F + 50.0F);
        c.glass(left, top, width, height, NetStyle.toastRadius(), NetStyle.darkGlass());
        float nameWidth = NetStyle.line(c, NetStyle.medium(), name, left + 14.0F, top + 22.0F, 14.0F, NetStyle.onDark());
        NetStyle.userChip(c, left + 22.0F + nameWidth, top + 12.0F, NetStyle.onDark(0.16F), NetStyle.onDark());
        float row = top + 47.0F;
        for (Map.Entry<CosmeticCategory, Cosmetic> entry : worn.entrySet()) {
            String kind = switch (entry.getKey()) {
                case CAPES -> "Cape";
                case WINGS -> "Wings";
                case HATS -> "Hat";
                case HALOS -> "Halo";
                case PETS -> "Pet";
                case EMOTES -> "Emote";
            };
            NetStyle.line(c, NetStyle.body(), kind, left + 14.0F, row, 13.0F, NetStyle.onDark(0.82F));
            NetStyle.line(c, NetStyle.medium(), entry.getValue().name(), left + width - 14.0F, row, 13.0F, NetStyle.onDark(),
                    Ui6Canvas.Align.RIGHT);
            row += 24.0F;
        }
    }

    /** World points to logical screen units, for this frame's camera. */
    private static final class Projection {
        final float width;
        final float height;
        private final Vec3 eye;
        private final Matrix4f matrix;

        Projection(Camera camera, float width, float height) {
            this.width = width;
            this.height = height;
            this.eye = camera.position();
            this.matrix = camera.getViewRotationProjectionMatrix(new Matrix4f());
        }

        /** Null when the point is behind the camera or well off the screen. */
        float @Nullable [] project(Vec3 point) {
            Vector4f v = this.matrix.transform(new Vector4f((float) (point.x - this.eye.x), (float) (point.y - this.eye.y),
                    (float) (point.z - this.eye.z), 1.0F));
            if (v.w <= 0.05F) {
                return null;
            }

            float x = (v.x / v.w * 0.5F + 0.5F) * this.width;
            float y = (0.5F - v.y / v.w * 0.5F) * this.height;
            if (x < -200.0F || x > this.width + 200.0F || y < -100.0F || y > this.height + 200.0F) {
                return null;
            }

            return new float[]{x, y};
        }
    }
}
