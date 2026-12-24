package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.exec.McProbe;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.plan.BreakTime;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.schematic.BlockMatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongToIntFunction;
import java.util.function.ToDoubleFunction;

/**
 * What a {@link JobSpec.Fill} would do in its box now, for the Area screen and the box in the world (boards Q1 to Q6).
 *
 * @param toPlace blocks to place; a box that isn't loaded counts as empty
 * @param toBreak blocks to take out first
 * @param dig     ticks to take those out with the tools carried
 * @param cells   where blocks go, or null when there are more than {@link #DRAWN}
 * @param min     the low corner of what is left to place or take out, or null when nothing is
 * @param tooBig  more blocks than a box may have: nothing was counted
 */
public record FillLook(long toPlace, long toBreak, double dig, BlockPos @Nullable [] cells, @Nullable BlockPos min, @Nullable BlockPos max,
                       boolean tooBig) {
    /** The most blocks drawn one by one. */
    public static final int DRAWN = 800;
    /** The most blocks a box may have. */
    public static final long MOST = FillPlan.MOST;

    /** One kind of block in a box. */
    public record Found(String id, int count) {
    }

    /** Anything to do at all. */
    public boolean work() {
        return this.toPlace + this.toBreak > 0;
    }

    /** Digging and placing, with a moment to turn to the next one. */
    public double etaTicks() {
        return this.dig + this.toBreak * 3.0 + this.toPlace * BuildJob.TICKS_EACH;
    }

    public static FillLook of(JobSpec.Fill fill) {
        if (fill.volume() > MOST) {
            return new FillLook(0, 0, 0, null, null, null, true);
        }
        ClientLevel level = Minecraft.getInstance().level;
        McProbe probe = new McProbe().level(level);
        FillPlan plan = level == null ? null : FillPlan.of(fill, level, p -> probe.entry(Pos.x(p), Pos.y(p), Pos.z(p)));
        return plan == null ? new FillLook(empty(fill), 0, 0, null, null, null, false)
                : of(plan, level, p -> probe.entry(Pos.x(p), Pos.y(p), Pos.z(p)));
    }

    static FillLook of(FillPlan plan, ClientLevel level, LongToIntFunction entry) {
        LocalPlayer player = Minecraft.getInstance().player;
        BreakTime time = player == null ? BreakTime.HAND : ToolPicker.breakTime(player.getInventory(), JelloAi.get().legit(),
                JelloAi.get().settings().toolFloor());
        return of(plan, level::getBlockState, player != null && player.hasInfiniteMaterials() ? p -> 1.0
                : p -> time.ticks(entry.applyAsInt(Pos.pack(p.getX(), p.getY(), p.getZ()))));
    }

    static FillLook of(FillPlan plan, Function<BlockPos, BlockState> world, ToDoubleFunction<BlockPos> digTicks) {
        BlockPos[] cells = new BlockPos[DRAWN];
        long place = 0;
        long broken = 0;
        double dig = 0;
        int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (BlockPos p : BlockPos.betweenClosed(plan.min(), plan.max())) {
            BlockState want = plan.desiredAt(p);
            BlockState now = want == null ? null : world.apply(p);
            if (now == null || BlockMatch.matches(now, want)) {
                continue;
            }
            boolean out = !now.isAir() && !now.canBeReplaced();
            if (!want.isAir()) {
                if (place < DRAWN) {
                    cells[(int) place] = p.immutable();
                }
                place++;
            } else if (!out) {
                continue;
            }
            if (out) {
                broken++;
                dig += digTicks.applyAsDouble(p);
            }
            lo = new int[]{Math.min(lo[0], p.getX()), Math.min(lo[1], p.getY()), Math.min(lo[2], p.getZ())};
            hi = new int[]{Math.max(hi[0], p.getX()), Math.max(hi[1], p.getY()), Math.max(hi[2], p.getZ())};
        }
        boolean some = place + broken > 0;
        return new FillLook(place, broken, dig, place > DRAWN ? null : Arrays.copyOf(cells, (int) place),
                some ? new BlockPos(lo[0], lo[1], lo[2]) : null, some ? new BlockPos(hi[0], hi[1], hi[2]) : null, false);
    }

    /** Blocks the shape takes in an empty box. */
    private static long empty(JobSpec.Fill f) {
        long inside = (long) Math.max(0, f.sizeX() - 2) * Math.max(0, f.sizeZ() - 2);
        return switch (f.shape()) {
            case FILL -> f.volume();
            case WALLS -> f.volume() - inside * f.sizeY();
            case SHELL -> f.volume() - inside * Math.max(0, f.sizeY() - 2);
            case REPLACE -> 0;
        };
    }

    /** The blocks in the box that can be taken out, most first; no air, water or lava, and nothing that is never broken. */
    public static List<Found> found(BlockPos a, BlockPos b) {
        ClientLevel level = Minecraft.getInstance().level;
        long volume = (Math.abs(a.getX() - b.getX()) + 1L) * (Math.abs(a.getY() - b.getY()) + 1L) * (Math.abs(a.getZ() - b.getZ()) + 1L);
        if (level == null || volume > MOST) {
            return List.of();
        }
        McProbe probe = new McProbe().level(level);
        Map<Block, Integer> counts = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(a, b)) {
            BlockState now = level.getBlockState(p);
            if (!now.isAir() && !(now.getBlock() instanceof LiquidBlock) && Nav.breakable(probe.entry(p.getX(), p.getY(), p.getZ()))) {
                counts.merge(now.getBlock(), 1, Integer::sum);
            }
        }
        List<Found> out = new ArrayList<>();
        counts.forEach((block, n) -> out.add(new Found(BuiltInRegistries.BLOCK.getKey(block).toString(), n)));
        out.sort((x, y) -> x.count() != y.count() ? Integer.compare(y.count(), x.count()) : x.id().compareTo(y.id()));
        return out;
    }

    /** {@code id} is a block Jello can build with: an item of the same name places it. */
    public static boolean placeable(String id) {
        return FillPlan.placeable(id);
    }
}
