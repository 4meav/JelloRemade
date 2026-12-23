package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.exec.McProbe;
import com.mentalfrostbyte.jello.ai.exec.MoveSteer;
import com.mentalfrostbyte.jello.ai.mine.AreaPattern;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.exec.Probe;
import com.mentalfrostbyte.jello.ai.world.Nav;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * What an area job would clear in its box now: blocks, not air (the same ones {@link DigJob} goes for).
 *
 * @param blocks blocks to clear; what isn't loaded counts, a job finds out when it gets there
 * @param min    the low corner of the part that still has some, or null when nothing is left
 * @param lava   lava blocks in the box
 * @param exact  every block of the box was looked at, and loaded
 */
public record AreaLook(long blocks, @Nullable BlockPos min, @Nullable BlockPos max, int lava, boolean exact) {
    /** Boxes with more blocks than this are looked at in part. */
    private static final long MOST = 400_000L;

    /** A rough time: breaking a block and getting to the next. */
    public double etaTicks() {
        return this.blocks * 12.6;
    }

    /** @param stairs leave out the staircase the job would leave from where the player stands */
    public static AreaLook of(JobSpec.Area area, boolean stairs) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        BlockPos a = area.corner1();
        BlockPos b = area.corner2();
        if (level == null || player == null) {
            return new AreaLook(area.volume(), a, b, 0, false);
        }
        McProbe probe = new McProbe();
        probe.level(level);
        BlockPos feet = player.blockPosition();
        AreaPattern pattern = stairs && area.staircase() ? new AreaPattern(pack(a), pack(b), pack(feet), true,
                area.order() == JobSpec.AreaOrder.COLUMNS) : null;
        return of(area, probe, pattern, level.getMinY(), level.getMaxY());
    }

    static AreaLook of(JobSpec.Area area, Probe probe, @Nullable AreaPattern pattern, int lowest, int highest) {
        BlockPos a = area.corner1();
        BlockPos b = area.corner2();
        int x0 = Math.min(a.getX(), b.getX());
        int y0 = Math.max(lowest, Math.min(a.getY(), b.getY()));
        int z0 = Math.min(a.getZ(), b.getZ());
        int x1 = Math.max(a.getX(), b.getX());
        int y1 = Math.min(highest, Math.max(a.getY(), b.getY()));
        int z1 = Math.max(a.getZ(), b.getZ());
        // A big box: every n-th column of it stands for its neighbours.
        int every = (int) Math.max(1, Math.ceil(Math.sqrt(area.volume() / (double) MOST)));
        long seen = 0;
        long found = 0;
        int lava = 0;
        boolean exact = every == 1;
        int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x += every) {
                for (int z = z0; z <= z1; z += every) {
                    seen++;
                    int e = probe.entry(x, y, z);
                    if (Nav.has(e, Nav.F_LAVA)) {
                        lava++;
                    }
                    if (Nav.unknown(e)) {
                        exact = false;
                    } else if (MoveSteer.gone(e) || !Nav.breakable(e)) {
                        continue;
                    }
                    if (pattern != null && pattern.keep(Pos.pack(x, y, z))) {
                        continue;
                    }
                    found++;
                    lo[0] = Math.min(lo[0], x);
                    lo[1] = Math.min(lo[1], y);
                    lo[2] = Math.min(lo[2], z);
                    hi[0] = Math.max(hi[0], x);
                    hi[1] = Math.max(hi[1], y);
                    hi[2] = Math.max(hi[2], z);
                }
            }
        }
        if (found == 0) {
            return new AreaLook(0, null, null, lava, exact);
        }
        if (every == 1) {
            return new AreaLook(found, new BlockPos(lo[0], lo[1], lo[2]), new BlockPos(hi[0], hi[1], hi[2]), lava, exact);
        }
        long inside = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
        return new AreaLook(Math.round(found * (double) inside / seen), new BlockPos(x0, lo[1], z0), new BlockPos(x1, hi[1], z1),
                (int) Math.min(Integer.MAX_VALUE, Math.round(lava * (double) inside / seen)), false);
    }

    private static long pack(BlockPos p) {
        return Pos.pack(p.getX(), p.getY(), p.getZ());
    }
}
