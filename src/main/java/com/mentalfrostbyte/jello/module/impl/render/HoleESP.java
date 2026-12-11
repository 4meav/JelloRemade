package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * HoleESP (new parity module, no upstream code). Marks 1x1 "safe holes": an air block with air above it whose floor
 * and four sides are all blast-proof (bedrock, obsidian or crying obsidian). Green when all five are bedrock, which
 * nothing can break; orange when any is obsidian.
 * <p>
 * Look follows the other world modules (StorageESP Box): an α .14 box in the hole and a .6 wire. Depth-tested like
 * LightOverlay, so holes behind terrain are not drawn. Scanned on the client thread every {@link #SCAN_INTERVAL} ticks.
 */
public class HoleESP extends Module {
    private static final int SCAN_INTERVAL = 10;
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    private final NumberSetting<Integer> range;
    private final ColorSetting bedrockColor;
    private final ColorSetting obsidianColor;
    private final List<Hole> holes = new ArrayList<>();
    private int ticks = 0;

    /** A safe hole at {@code pos} (the air block a player stands in); {@code bedrock} when every wall is bedrock. */
    public record Hole(BlockPos pos, boolean bedrock) {
    }

    public HoleESP() {
        super(ModuleCategory.RENDER, "HoleESP", "Shows holes that protect you from explosions");
        this.registerSetting(this.range = new NumberSetting<>("Range", "Horizontal scan range in blocks", 8, 2, 16, 1));
        this.registerSetting(this.bedrockColor = new ColorSetting("Bedrock Color", "Holes walled with bedrock only", 0xFF3BFF6E));
        this.registerSetting(this.obsidianColor = new ColorSetting("Obsidian Color", "Holes with obsidian walls", 0xFFFF8A3B));
    }

    @Override
    public void onEnable() {
        this.holes.clear();
        this.ticks = 0;
    }

    @Override
    public void onDisable() {
        this.holes.clear();
    }

    /** The holes found by the last scan (client thread). */
    public List<Hole> holes() {
        return this.holes;
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.holes.clear();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null || this.ticks++ % SCAN_INTERVAL != 0) {
            return;
        }
        this.holes.clear();
        int r = this.range.getCurrentValue().intValue();
        int vertical = Math.max(4, r / 2);
        BlockPos center = mc.player.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -vertical; dy <= vertical; dy++) {
                    pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    Boolean bedrock = holeKind(mc.level, pos);
                    if (bedrock != null) {
                        this.holes.add(new Hole(pos.immutable(), bedrock));
                    }
                }
            }
        }
    }

    /** True for an all-bedrock hole at {@code pos}, false for one with obsidian, null when {@code pos} is not a hole. */
    static Boolean holeKind(Level level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)
                || !level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()) {
            return null;
        }
        boolean bedrock = true;
        BlockState floor = level.getBlockState(pos.below());
        if (!isBlastProof(floor)) {
            return null;
        }
        bedrock &= floor.is(Blocks.BEDROCK);
        for (Direction side : SIDES) {
            BlockState wall = level.getBlockState(pos.relative(side));
            if (!isBlastProof(wall)) {
                return null;
            }
            bedrock &= wall.is(Blocks.BEDROCK);
        }
        return bedrock;
    }

    private static boolean isBlastProof(BlockState state) {
        return state.is(Blocks.BEDROCK) || state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN);
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.holes.isEmpty()) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        int bedrock = this.bedrockColor.getCurrentValue();
        int obsidian = this.obsidianColor.getCurrentValue();

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);

        for (Hole hole : this.holes) {
            int color = hole.bedrock() ? bedrock : obsidian;
            double x = hole.pos().getX() - cam.x;
            double y = hole.pos().getY() - cam.y;
            double z = hole.pos().getZ() - cam.z;
            BoundingBox box = new BoundingBox(x, y, z, x + 1.0, y + 1.0, z + 1.0);
            RenderUtil.render3DColoredBox(box, RenderUtil.applyAlpha(color, 0.14F));
            RenderUtil.renderWireframeBox(box, 2.0F, RenderUtil.applyAlpha(color, 0.6F));
        }

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
    }
}
