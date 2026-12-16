package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Ore Outlines (Jello Legit): outlines ores you can already see, never hidden ones. Servers like Hypixel treat seeing
 * ores through blocks as X-ray, so an ore is only marked when both hold:
 * <ol>
 *   <li>one of its faces is exposed: the block next to that face is not a solid opaque cube (air, water, glass,
 *   slabs...), and</li>
 *   <li>your eyes can see that face: a ray from your eyes to a point just outside the face meets no block on the
 *   way ({@link ClipContext.Block#VISUAL}, so glass does not block it), tried at the face's centre and four points
 *   around it. Your eyes must be on the face's open side.</li>
 * </ol>
 * The check runs on the client thread every {@link #SCAN_INTERVAL} ticks, and an ore that stops passing it loses its
 * outline at the next scan. Outlines are depth-tested, so between scans one is still hidden by anything in front of
 * it. Nothing is sent to the server.
 */
public class OreOutlines extends Module {
    private static final int SCAN_INTERVAL = 10;
    /** Rays per scan at most, so a huge open cave cannot stall a tick. */
    private static final int RAY_BUDGET = 4000;
    /** Ray targets on a face: the centre and four points 0.3 from it along the face. */
    private static final double[][] FACE_POINTS = {{0, 0}, {0.3, 0.3}, {-0.3, 0.3}, {0.3, -0.3}, {-0.3, -0.3}};
    private static final double OUTSIDE = 0.05;
    private static final TagKey<Block> DIAMOND_ORES = BlockItemTags.DIAMOND_ORES.block();
    private static final TagKey<Block> EMERALD_ORES = BlockItemTags.EMERALD_ORES.block();
    private static final TagKey<Block> GOLD_ORES = BlockItemTags.GOLD_ORES.block();
    private static final TagKey<Block> IRON_ORES = BlockItemTags.IRON_ORES.block();
    private static final TagKey<Block> COPPER_ORES = BlockItemTags.COPPER_ORES.block();
    private static final TagKey<Block> REDSTONE_ORES = BlockItemTags.REDSTONE_ORES.block();
    private static final TagKey<Block> LAPIS_ORES = BlockItemTags.LAPIS_ORES.block();
    private static final TagKey<Block> COAL_ORES = BlockItemTags.COAL_ORES.block();

    private final NumberSetting<Float> range;
    private final BooleanSetting fill;
    private final BooleanSetting diamond;
    private final BooleanSetting emerald;
    private final BooleanSetting gold;
    private final BooleanSetting iron;
    private final BooleanSetting copper;
    private final BooleanSetting redstone;
    private final BooleanSetting lapis;
    private final BooleanSetting coal;
    private final BooleanSetting quartz;
    private final BooleanSetting debris;

    private final List<Ore> ores = new ArrayList<>();
    private int ticks;
    private int rays;

    private record Ore(BlockPos pos, int color) {
    }

    public OreOutlines() {
        super(ModuleCategory.RENDER, "Ore Outlines", "Outlines ores you can already see");
        this.registerSetting(this.range = new NumberSetting<Float>("Range", "How far away ores are outlined, in blocks", 16.0F, 4.0F, 32.0F, 1.0F));
        this.registerSetting(this.fill = new BooleanSetting("Fill", "Tint the ore's faces as well as outlining it", false));
        this.registerSetting(this.diamond = new BooleanSetting("Diamond", "Outline diamond ore", true));
        this.registerSetting(this.emerald = new BooleanSetting("Emerald", "Outline emerald ore", true));
        this.registerSetting(this.gold = new BooleanSetting("Gold", "Outline gold and nether gold ore", true));
        this.registerSetting(this.iron = new BooleanSetting("Iron", "Outline iron ore", true));
        this.registerSetting(this.copper = new BooleanSetting("Copper", "Outline copper ore", false));
        this.registerSetting(this.redstone = new BooleanSetting("Redstone", "Outline redstone ore", true));
        this.registerSetting(this.lapis = new BooleanSetting("Lapis", "Outline lapis ore", true));
        this.registerSetting(this.coal = new BooleanSetting("Coal", "Outline coal ore", false));
        this.registerSetting(this.quartz = new BooleanSetting("Nether Quartz", "Outline nether quartz ore", false));
        this.registerSetting(this.debris = new BooleanSetting("Ancient Debris", "Outline ancient debris", true));
    }

    @Override
    public void onEnable() {
        this.ores.clear();
        this.ticks = 0;
    }

    @Override
    public void onDisable() {
        this.ores.clear();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.ores.clear();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null || this.ticks++ % SCAN_INTERVAL != 0) {
            return;
        }
        this.ores.clear();
        this.rays = 0;

        int r = Math.round(this.range.getCurrentValue());
        double maxSq = (r + 0.5) * (r + 0.5);
        Vec3 eye = mc.player.getEyePosition();
        BlockPos center = mc.player.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (mc.level.isOutsideBuildHeight(pos) || !mc.level.hasChunkAt(pos)) {
                        continue;
                    }
                    BlockState state = mc.level.getBlockState(pos);
                    int color = this.color(state);
                    if (color == 0 || pos.distToCenterSqr(eye) > maxSq) {
                        continue;
                    }
                    if (this.rays < RAY_BUDGET && this.seen(pos, eye)) {
                        this.ores.add(new Ore(pos.immutable(), color));
                    }
                }
            }
        }
    }

    /** True when an exposed face of the ore at {@code pos} is in plain view from {@code eye}. */
    private boolean seen(BlockPos pos, Vec3 eye) {
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        for (Direction face : Direction.values()) {
            next.setWithOffset(pos, face);
            if (mc.level.getBlockState(next).isSolidRender()) {
                continue;
            }

            // The face's plane, and the eyes on its open side.
            double nx = face.getStepX();
            double ny = face.getStepY();
            double nz = face.getStepZ();
            double cx = pos.getX() + 0.5 + nx * 0.5;
            double cy = pos.getY() + 0.5 + ny * 0.5;
            double cz = pos.getZ() + 0.5 + nz * 0.5;
            if ((eye.x - cx) * nx + (eye.y - cy) * ny + (eye.z - cz) * nz <= 0.0) {
                continue;
            }

            for (double[] point : FACE_POINTS) {
                if (this.rays++ >= RAY_BUDGET) {
                    return false;
                }
                // Spread the points along the two axes the face lies in.
                double u = point[0];
                double v = point[1];
                double tx = cx + nx * OUTSIDE + (nx == 0 ? u : 0);
                double ty = cy + ny * OUTSIDE + (ny == 0 ? (nx == 0 ? v : u) : 0);
                double tz = cz + nz * OUTSIDE + (nz == 0 ? v : 0);
                HitResult hit = mc.level.clip(new ClipContext(eye, new Vec3(tx, ty, tz), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
                if (hit.getType() == HitResult.Type.MISS) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The outline colour for this block (opaque RGB), or 0 when it is not an ore being outlined. */
    private int color(BlockState state) {
        if (state.is(DIAMOND_ORES)) {
            return this.diamond.getCurrentValue() ? 0xFF4AEDD9 : 0;
        }
        if (state.is(EMERALD_ORES)) {
            return this.emerald.getCurrentValue() ? 0xFF17DD62 : 0;
        }
        if (state.is(GOLD_ORES)) {
            return this.gold.getCurrentValue() ? 0xFFFCEE4B : 0;
        }
        if (state.is(IRON_ORES)) {
            return this.iron.getCurrentValue() ? 0xFFD8AF93 : 0;
        }
        if (state.is(COPPER_ORES)) {
            return this.copper.getCurrentValue() ? 0xFFE0734D : 0;
        }
        if (state.is(REDSTONE_ORES)) {
            return this.redstone.getCurrentValue() ? 0xFFFF3030 : 0;
        }
        if (state.is(LAPIS_ORES)) {
            return this.lapis.getCurrentValue() ? 0xFF3F6FE0 : 0;
        }
        if (state.is(COAL_ORES)) {
            return this.coal.getCurrentValue() ? 0xFF8C8C8C : 0;
        }
        if (state.is(Blocks.NETHER_QUARTZ_ORE)) {
            return this.quartz.getCurrentValue() ? 0xFFF0E8E0 : 0;
        }
        if (state.is(Blocks.ANCIENT_DEBRIS)) {
            return this.debris.getCurrentValue() ? 0xFFB06A4F : 0;
        }
        return 0;
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.ores.isEmpty()) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        boolean fill = this.fill.getCurrentValue();
        try (Ui6World world = Ui6World.begin()) {
            // Depth-tested: an outline never shows through the blocks in front of it.
            world.depth(true);
            world.lineWidth(2.0F);
            for (Ore ore : this.ores) {
                double x = ore.pos().getX() - cam.x;
                double y = ore.pos().getY() - cam.y;
                double z = ore.pos().getZ() - cam.z;
                AABB box = new AABB(x, y, z, x + 1.0, y + 1.0, z + 1.0).inflate(0.003);
                if (fill) {
                    world.box(box, RenderUtil.applyAlpha(ore.color(), 0.14F));
                }
                world.wireBox(box, RenderUtil.applyAlpha(ore.color(), 0.85F));
            }
        }
    }
}
