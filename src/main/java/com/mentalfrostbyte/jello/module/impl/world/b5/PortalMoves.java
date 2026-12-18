package com.mentalfrostbyte.jello.module.impl.world.b5;

import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * While you stand in a nether portal, keeps its waypoint current when the portal moved ({@link PortalMemory#tidy}):
 * the client's auto waypoints then save the trip on this waypoint instead of a second one. Works through the public
 * {@link WaypointStore} only. Checked as you step in (a creative trip is over in a tick) and every second after.
 */
final class PortalMoves {
    private static final int EVERY = 20;

    private PortalMemory.@Nullable Portal portal;
    private @Nullable ResourceKey<Level> portalDimension;
    private int ticks;

    void reset() {
        this.portal = null;
        this.portalDimension = null;
    }

    void tick(Minecraft mc) {
        ResourceKey<Level> here = mc.level.dimension();
        BlockPos in = here == Level.OVERWORLD || here == Level.NETHER ? touching(mc) : null;
        if (in == null) {
            this.reset();
            return;
        }
        boolean stepped = this.portal == null || this.portalDimension != here || !this.portal.contains(in);
        if (stepped) {
            this.portal = PortalMemory.shape(in, pos -> isPortal(mc, pos));
            this.portalDimension = here;
            this.ticks = 0;
        }
        if (this.portal != null && this.ticks++ % EVERY == 0) {
            apply(mc, here, this.portal);
        }
    }

    private static void apply(Minecraft mc, ResourceKey<Level> dimension, PortalMemory.Portal portal) {
        WaypointStore store = WaypointStore.current();
        List<PortalMemory.Saved> saved = new ArrayList<>();
        for (Waypoint waypoint : store.inDimension(dimension)) {
            if (waypoint.type() == Waypoint.Type.PORTAL) {
                saved.add(new PortalMemory.Saved(waypoint.id(), waypoint.pos(), PortalLinker.givenName(waypoint.name()) == null));
            }
        }
        PortalMemory.Tidy tidy = PortalMemory.tidy(portal, saved, pos -> stillAPortal(mc, pos));
        if (tidy.nothing()) {
            return;
        }
        if (tidy.move() != null) {
            store.byId(tidy.move()).ifPresent(waypoint -> store.update(waypoint.withPos(portal.spot(), true)));
        }
        for (var id : tidy.remove()) {
            store.remove(id);
        }
    }

    /** A nether portal block the player is in, or null. */
    private static @Nullable BlockPos touching(Minecraft mc) {
        AABB box = mc.player.getBoundingBox().inflate(0.05);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (isPortal(mc, pos)) {
                return pos.immutable();
            }
        }
        return null;
    }

    private static boolean isPortal(Minecraft mc, BlockPos pos) {
        return mc.level.getBlockState(pos).is(Blocks.NETHER_PORTAL);
    }

    /** True when a portal block is at or next to {@code pos}, or when that place isn't loaded. */
    private static boolean stillAPortal(Minecraft mc, BlockPos pos) {
        if (!mc.level.isLoaded(pos)) {
            return true;
        }
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 2, 1))) {
            if (isPortal(mc, near)) {
                return true;
            }
        }
        return false;
    }
}
