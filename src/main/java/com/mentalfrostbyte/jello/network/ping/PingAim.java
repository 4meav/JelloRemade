package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetworkClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * What the crosshair is on, for a ping: every Minecraft call the pings make to find it is here. In order: the game's own
 * hit, then entities in a narrow cone (up to 128 m, in sight), then blocks in loaded chunks; in Jello, past the render
 * distance, the Atlas map's heights along the line of sight (the Overworld only: the Nether's map is its roof).
 */
public final class PingAim {
    public static final double ENTITY_REACH = 128.0;
    /** A ping this near the crosshair (board pixels at 1080p), or this near the block looked at, is aimed at. */
    public static final float PING_PIXELS = 24.0F;
    public static final double PING_BLOCKS = 2.5;
    /** A receiver follows the pinged entity only while it is this near the pinged spot. */
    public static final double FOLLOW_BLOCKS = 16.0;
    private static final double FAR_STEP = 2.0;

    private PingAim() {
    }

    /** What was found: where the ping lands, what is there, and whether the Atlas map found it. */
    public record Aim(PingRules.Aimed aimed, Vec3 at, String dimension, @Nullable PingTarget target, boolean far,
                      double distance) {
        public static Aim nothing(String dimension) {
            return new Aim(PingRules.Aimed.NOTHING, Vec3.ZERO, dimension, null, false, 0.0);
        }
    }

    public static String dimension(Minecraft mc) {
        return mc.level == null ? "" : mc.level.dimension().identifier().toString();
    }

    /** What the crosshair is on now. {@code atlas}: look past the render distance on the Atlas map (Jello only). */
    public static Aim aim(Minecraft mc, boolean atlas, int reach) {
        LocalPlayer player = mc.player;
        String dimension = dimension(mc);
        if (player == null || mc.level == null) {
            return Aim.nothing(dimension);
        }

        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getViewVector(1.0F);
        HitResult game = mc.hitResult;
        if (game instanceof EntityHitResult hit && game.getType() == HitResult.Type.ENTITY) {
            return entity(hit.getEntity(), eye, dimension);
        }

        double loaded = Math.min(reach, mc.options.getEffectiveRenderDistance() * 16.0);
        BlockHitResult block = mc.level.clip(new ClipContext(eye, eye.add(look.scale(loaded)), ClipContext.Block.OUTLINE,
                ClipContext.Fluid.SOURCE_ONLY, player));
        double blockDistance = block.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : block.getLocation().distanceTo(eye);

        Entity entity = cone(mc, player, eye, look, Math.min(ENTITY_REACH, blockDistance));
        if (entity != null) {
            return entity(entity, eye, dimension);
        }

        if (block.getType() == HitResult.Type.BLOCK) {
            return block(mc.level, block, eye, dimension);
        }

        if (atlas && mc.level.dimension() == Level.OVERWORLD) {
            Aim far = atlas(mc, eye, look, loaded, reach, dimension);
            if (far != null) {
                return far;
            }
        }

        return Aim.nothing(dimension);
    }

    /** The entity nearest the line of sight within the cone, in sight and nearer than {@code within}. */
    private static @Nullable Entity cone(Minecraft mc, LocalPlayer player, Vec3 eye, Vec3 look, double within) {
        Entity best = null;
        double bestAngle = Double.MAX_VALUE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity == player || entity.isSpectator() || entity.isInvisibleTo(player) || !entity.isAlive()) {
                continue;
            }

            AABB box = entity.getBoundingBox();
            Vec3 centre = box.getCenter();
            double distance = centre.distanceTo(eye);
            if (distance < 0.5 || distance > within) {
                continue;
            }

            Optional<Vec3> through = box.inflate(0.1).clip(eye, eye.add(look.scale(distance + 4.0)));
            double angle = Math.acos(Math.max(-1.0, Math.min(1.0, look.dot(centre.subtract(eye).scale(1.0 / distance)))));
            double allowed = Math.max(Math.toRadians(1.5), Math.atan(0.6 / distance));
            if (through.isEmpty() && angle > allowed || !player.hasLineOfSight(entity)) {
                continue;
            }

            double score = through.isPresent() ? 0.0 : angle;
            if (score < bestAngle || score == bestAngle && best != null && distance < best.distanceTo(player)) {
                best = entity;
                bestAngle = score;
            }
        }
        return best;
    }

    private static Aim entity(Entity entity, Vec3 eye, String dimension) {
        Vec3 at = entity.position();
        double distance = at.distanceTo(eye);
        String key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        if (entity instanceof Player other) {
            boolean party = isPartyMember(other);
            return new Aim(party ? PingRules.Aimed.PARTY_PLAYER : PingRules.Aimed.OTHER_PLAYER, at, dimension,
                    PingTarget.player(other.getUUID(), other.getId()), false, distance);
        }
        if (entity instanceof ItemEntity item) {
            String itemKey = BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).toString();
            return new Aim(PingRules.Aimed.ITEM, at, dimension, PingTarget.item(itemKey, item.getId(), item.getItem().getCount()),
                    false, distance);
        }
        PingRules.Aimed aimed = entity instanceof Enemy ? PingRules.Aimed.HOSTILE
                : entity instanceof Mob ? PingRules.Aimed.PASSIVE : PingRules.Aimed.OTHER_ENTITY;
        return new Aim(aimed, at, dimension, PingTarget.entity(key, entity.getId()), false, distance);
    }

    private static Aim block(Level level, BlockHitResult hit, Vec3 eye, String dimension) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        String key = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        boolean loot = PingRules.lootBlock(key);
        // a loot block's ping sits on the block; anything else where the crosshair met it
        Vec3 at = loot ? Vec3.atBottomCenterOf(pos).add(0.0, 1.0, 0.0) : hit.getLocation();
        return new Aim(loot ? PingRules.Aimed.LOOT_BLOCK : PingRules.Aimed.BLOCK, at, dimension, PingTarget.block(key), false,
                at.distanceTo(eye));
    }

    /** Steps along the line of sight from {@code from} to {@code reach} against the Atlas map's surface heights. */
    private static @Nullable Aim atlas(Minecraft mc, Vec3 eye, Vec3 look, double from, int reach, String dimension) {
        TerrainStore store = Atlas.get().store();
        if (store == null) {
            return null;
        }

        String map = RouteSession.dimensionId(mc.level.dimension());
        int top = mc.level.getMaxY();
        for (double t = from; t <= reach; t += FAR_STEP) {
            Vec3 p = eye.add(look.scale(t));
            if (look.y > 0 && p.y > top) {
                return null;
            }

            int x = (int) Math.floor(p.x);
            int z = (int) Math.floor(p.z);
            if (!store.isLoaded(map, x >> 4, z >> 4)) {
                store.request(map, x >> 4, z >> 4);
                continue;
            }

            Integer height = AtlasRaster.height(store, map, x, z);
            if (height != null && p.y <= height + 1.0) {
                Vec3 at = new Vec3(x + 0.5, height + 1.0, z + 0.5);
                return new Aim(PingRules.Aimed.BLOCK, at, dimension, null, true, at.distanceTo(eye));
            }
        }
        return null;
    }

    private static boolean isPartyMember(Player player) {
        NetModels.Party party = NetworkClient.get().party();
        return party != null && party.member(player.getUUID()) != null;
    }

    /**
     * The live ping the crosshair is on: within {@link #PING_PIXELS} of the screen's centre, or {@link #PING_BLOCKS} of
     * where the crosshair lands. The nearest to the crosshair wins.
     */
    public static NetModels.@Nullable PartyPing under(Minecraft mc, List<NetModels.PartyPing> pings, @Nullable Aim aim) {
        LocalPlayer player = mc.player;
        if (player == null || pings.isEmpty()) {
            return null;
        }

        String dimension = dimension(mc);
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getViewVector(1.0F);
        double halfFov = Math.toRadians(mc.options.fov().get() / 2.0);
        NetModels.PartyPing best = null;
        double bestPixels = Double.MAX_VALUE;
        for (NetModels.PartyPing ping : pings) {
            if (!ping.dimension().equals(dimension)) {
                continue;
            }

            Vec3 at = new Vec3(ping.x(), ping.y() + 0.5, ping.z());
            Vec3 to = at.subtract(eye);
            double distance = to.length();
            double angle = distance < 1.0E-3 ? 0.0 : Math.acos(Math.max(-1.0, Math.min(1.0, look.dot(to.scale(1.0 / distance)))));
            double pixels = angle >= Math.PI / 2 ? Double.MAX_VALUE : Math.tan(angle) / Math.tan(halfFov) * 540.0;
            boolean near = aim != null && aim.aimed() != PingRules.Aimed.NOTHING
                    && aim.at().distanceTo(new Vec3(ping.x(), ping.y(), ping.z())) <= PING_BLOCKS;
            if ((pixels <= PING_PIXELS || near) && pixels < bestPixels) {
                best = ping;
                bestPixels = pixels;
            }
        }
        return best;
    }

    /**
     * The entity a ping is on, to draw the marker on it as it moves: only of the pinged type and within 16 blocks of the
     * pinged spot (an entity id means nothing on another server), and in Jello Legit only while in sight.
     */
    public static @Nullable Entity followed(Minecraft mc, NetModels.PartyPing ping) {
        PingTarget target = ping.target();
        if (mc.level == null || mc.player == null || target == null || target.entity() == null
                || !ping.dimension().equals(dimension(mc))) {
            return null;
        }

        Entity entity = mc.level.getEntity(target.entity());
        if (entity == null || !entity.isAlive()) {
            return null;
        }

        String key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        boolean same = target.what() == PingTarget.What.PLAYER ? entity.getUUID().equals(target.uuid()) : key.equals(target.key());
        if (!same || entity.position().distanceTo(new Vec3(ping.x(), ping.y(), ping.z())) > FOLLOW_BLOCKS) {
            return null;
        }

        return NetworkClient.legit() && !mc.player.hasLineOfSight(entity) ? null : entity;
    }
}
