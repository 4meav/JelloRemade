package com.mentalfrostbyte.jello.schematic.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.schematic.BlockMatch;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * The in-world preview of the active placement, drawn in Sigma's world pass ({@link EventRender3D}): the box of the
 * visible layers (seen through walls) with its origin marked, and, near the player, ghost blocks: blue where a block is
 * still missing, red where the wrong block (or orientation) stands, orange where the schematic wants air. Ghosts are
 * depth tested and refreshed every few ticks, not every frame.
 */
public final class PlacementPreview {
    private static final int GHOST_RADIUS = 12;
    private static final int MAX_GHOSTS = 2048;
    private static final int REFRESH_TICKS = 5;
    private static final int BOX_COLOR = 0xFF2A9BF7;
    private static final int ORIGIN_COLOR = 0xFFFFD000;
    private static final int MISSING_COLOR = 0x382A9BF7;
    private static final int WRONG_COLOR = 0x50FF4040;
    private static final int EXTRA_COLOR = 0x40FFA020;

    private record Ghost(int x, int y, int z, int color) {
    }

    private final SchematicManager manager;
    private List<Ghost> ghosts = List.of();
    private int refreshIn;

    public PlacementPreview(SchematicManager manager) {
        this.manager = manager;
    }

    /** Client tick: re-collects ghost blocks around the player every few ticks. */
    public void tick(Minecraft mc, PlacementView view) {
        if (!this.manager.ghostsEnabled() || mc.player == null || mc.level == null) {
            this.ghosts = List.of();
            return;
        }
        if (--this.refreshIn > 0) {
            return;
        }
        this.refreshIn = REFRESH_TICKS;
        this.ghosts = collect(mc.level, view, mc.player.blockPosition());
    }

    public void clear() {
        this.ghosts = List.of();
    }

    private static List<Ghost> collect(Level level, PlacementView view, BlockPos center) {
        BlockPos min = view.min();
        BlockPos max = view.max();
        int x0 = Math.max(min.getX(), center.getX() - GHOST_RADIUS);
        int y0 = Math.max(min.getY(), center.getY() - GHOST_RADIUS);
        int z0 = Math.max(min.getZ(), center.getZ() - GHOST_RADIUS);
        int x1 = Math.min(max.getX(), center.getX() + GHOST_RADIUS);
        int y1 = Math.min(max.getY(), center.getY() + GHOST_RADIUS);
        int z1 = Math.min(max.getZ(), center.getZ() + GHOST_RADIUS);
        List<Ghost> found = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    BlockState desired = view.desiredAt(x, y, z);
                    if (desired == null || !level.hasChunk(x >> 4, z >> 4)) {
                        continue;
                    }
                    BlockState world = level.getBlockState(pos.set(x, y, z));
                    if (BlockMatch.matches(world, desired)) {
                        continue;
                    }
                    int color;
                    if (desired.isAir()) {
                        color = EXTRA_COLOR;
                    } else if (world.isAir() || world.canBeReplaced()) {
                        color = MISSING_COLOR;
                    } else {
                        color = WRONG_COLOR;
                    }
                    found.add(new Ghost(x, y, z, color));
                    if (found.size() >= MAX_GHOSTS) {
                        return found;
                    }
                }
            }
        }
        return found;
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !this.manager.previewEnabled()) {
            return;
        }
        PlacementView view = this.manager.activeView();
        if (view == null) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        BlockPos min = view.min();
        BlockPos max = view.max();
        RenderUtil.renderWireframeBox(new AABB(min.getX() - cam.x, min.getY() - cam.y, min.getZ() - cam.z,
                max.getX() + 1 - cam.x, max.getY() + 1 - cam.y, max.getZ() + 1 - cam.z), 2.0F, BOX_COLOR);
        BlockPos origin = view.placement().origin();
        RenderUtil.renderWireframeBox(new AABB(origin.getX() + 0.3 - cam.x, origin.getY() + 0.3 - cam.y, origin.getZ() + 0.3 - cam.z,
                origin.getX() + 0.7 - cam.x, origin.getY() + 0.7 - cam.y, origin.getZ() + 0.7 - cam.z), 2.0F, ORIGIN_COLOR);

        List<Ghost> ghosts = this.ghosts;
        if (ghosts.isEmpty()) {
            return;
        }
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        for (Ghost ghost : ghosts) {
            double inset = 0.02;
            RenderUtil.render3DColoredBox(new AABB(ghost.x() + inset - cam.x, ghost.y() + inset - cam.y, ghost.z() + inset - cam.z,
                    ghost.x() + 1 - inset - cam.x, ghost.y() + 1 - inset - cam.y, ghost.z() + 1 - inset - cam.z), ghost.color());
        }
        GL11.glDisable(GL11.GL_DEPTH_TEST);
    }
}
