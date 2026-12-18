package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.cosmetics.Emote;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels.Party;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkCosmetics;
import com.mentalfrostbyte.jello.network.NetworkPartyFeed;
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
 * The tags over other players' heads (board "network-ThirdPerson"): Jello users in plain sight with the J badge, their
 * emote and, under the crosshair, a card with what they wear. Party members are marked by the Atlas HUD instead (board
 * "network-PartyHud"); here they only lose the game's own name tag.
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

        // The party's marker is the Atlas HUD's (WorldMarkers): one label each, so the game's own name tag goes.
        for (AbstractClientPlayer player : mc.level.players()) {
            if (player != mc.player && NetworkPartyFeed.marks(player.getUUID())) {
                TAGGED.add(player.getUUID());
            }
        }
    }

    private static boolean inSight(Minecraft mc, AbstractClientPlayer player, double range) {
        return !player.isInvisible() && !player.isDiscrete() && !player.isSpectator()
                && mc.player.distanceToSqr(player) <= range * range && mc.player.hasLineOfSight(player);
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

    /** The hover card's rows, in the board's order. */
    private static final CosmeticCategory[] CARD_ROWS = {CosmeticCategory.WINGS, CosmeticCategory.CAPES,
            CosmeticCategory.HATS, CosmeticCategory.HALOS, CosmeticCategory.PETS};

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
        float chip = 4.0F + 12.0F + 5.0F + NetStyle.width(c, NetStyle.medium(), JelloText.t("orbit.userChip", "Jello user"), 12.0F) + 8.0F;
        float width = Math.max(200.0F, 14.0F + NetStyle.width(c, NetStyle.medium(), name, 14.0F) + 8.0F + chip + 14.0F);
        float height = 12.0F + 20.0F + worn.size() * 24.0F + 12.0F;
        float left = Math.round(screen.width / 2.0F - 80.0F);
        float top = Math.round(screen.height / 2.0F + 50.0F);
        c.glass(left, top, width, height, NetStyle.toastRadius(), NetStyle.darkGlass());
        float nameWidth = NetStyle.line(c, NetStyle.medium(), name, left + 14.0F, top + 22.0F, 14.0F, NetStyle.onDark());
        NetStyle.userChip(c, left + 22.0F + nameWidth, top + 12.0F, NetStyle.onDark(0.16F), NetStyle.onDark());
        float row = top + 47.0F;
        for (CosmeticCategory category : CARD_ROWS) {
            Cosmetic cosmetic = worn.get(category);
            if (cosmetic == null) {
                continue;
            }

            String kind = switch (category) {
                case CAPES -> JelloText.t("orbit.tag.cape", "Cape");
                case WINGS -> JelloText.t("orbit.tag.wings", "Wings");
                case HATS -> JelloText.t("orbit.tag.hat", "Hat");
                case HALOS -> JelloText.t("orbit.tag.halo", "Halo");
                case PETS -> JelloText.t("orbit.tag.pet", "Pet");
                case EMOTES -> JelloText.t("orbit.tag.emote", "Emote");
            };
            NetStyle.line(c, NetStyle.body(), kind, left + 14.0F, row, 13.0F, NetStyle.onDark(0.82F));
            NetStyle.line(c, NetStyle.medium(), cosmetic.name(), left + width - 14.0F, row, 13.0F, NetStyle.onDark(),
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
