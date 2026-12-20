package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ui6.gfx.RibbonStrip;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * The Ribbon path look in the world (round 2 boards {@code r2-w-ribbon-1} to {@code -5}), chosen in Settings › Look and
 * path: one smoothed strip 0.32 above the block tops, turned to face you, with a glow and pulses running toward the goal
 * and a soft dark copy on the ground that keeps it readable on snow and sand. Past 40 blocks it is beads, every 4 to 96;
 * the rough part past the loaded chunks is beads every 8.
 *
 * <p>A preview is the full ribbon, thinner and still, with a tick every 2 blocks; Jello Legit's guide is a thin white
 * pencil line with a dark edge; mining frames the face to dig next, draws the dig plan as a dotted line and haloes the
 * ores Jello has seen.
 */
final class AiRibbon {
    private static final double LIFT = 0.32;
    private static final double FULL = 40.0;
    private static final double BEADS = 96.0;
    private static final RibbonStrip.Profile GLOW = RibbonStrip.Profile.solid(AiWorld.argb(AiRoute.ACCENT, 0.2F), true);
    private static final RibbonStrip.Profile GLOW_PREVIEW = RibbonStrip.Profile.solid(AiWorld.argb(AiRoute.ACCENT, 0.16F), true);
    private static final RibbonStrip.Profile CORE = RibbonStrip.Profile.solid(AiWorld.argb(0x8CC6FF, 0.97F), false);
    private static final RibbonStrip.Profile PENCIL_EDGE = RibbonStrip.Profile.solid(AiWorld.argb(0x141414, 0.75F), false);
    private static final RibbonStrip.Profile PENCIL = RibbonStrip.Profile.solid(AiWorld.argb(0xFFFFFF, 0.97F), false);
    private static final RibbonStrip.Profile SHADOW = RibbonStrip.Profile.solid(AiWorld.argb(0x000000, 0.22F), false);
    /** Reused each frame (the render thread only). */
    private static final RibbonStrip STRIP = new RibbonStrip();
    private static final RibbonStrip GROUND = new RibbonStrip();

    private AiRibbon() {
    }

    static void draw(AiWorld.Pass p) {
        AiRoute r = p.route;
        boolean preview = p.mode == AiWorld.Mode.PREVIEW;
        boolean legit = p.mode == AiWorld.Mode.LEGIT;
        if (p.set.showPath() && r.sn > 1) {
            double me = p.me;
            double start = me + (preview ? 1.0 : 1.2);
            double full = Math.min(r.length(), me + (legit ? 24.0 : preview ? 74.0 : FULL));
            double far = Math.min(r.length(), me + (legit ? 48.0 : preview ? 200.0 : BEADS));
            p.w.depth(true);
            RibbonStrip strip = strip(p, start, full, !legit && !preview);
            if (legit) {
                strip.draw(p.w, 0.075, RibbonStrip.Facing.CAMERA, PENCIL_EDGE);
                strip.draw(p.w, 0.042, RibbonStrip.Facing.CAMERA, PENCIL);
                dashes(p, full, far, AiWorld.argb(0xFFFFFF, 0.85F));
            } else {
                shadow(p, start, full);
                strip.draw(p.w, preview ? 0.2 : 0.26, RibbonStrip.Facing.CAMERA, preview ? GLOW_PREVIEW : GLOW);
                strip.draw(p.w, preview ? 0.07 : 0.11, RibbonStrip.Facing.CAMERA, CORE);
                if (preview) {
                    ticks(p, start, full);
                }

                beadsAlong(p, full, far, 4.0);
                roughBeads(p);
            }

            p.w.depth(false);
        }

        if (p.goal && p.set.showGoalBeam() && p.view.goal() != null) {
            AiWorld.goalColumn(p.w, p.cam, p.view.goal(), legit ? 0xFFFFFF : AiRoute.ACCENT);
        }

        if (p.mining) {
            mining(p);
        }
    }

    /**
     * The line's height at smoothed point {@code k}: {@link #LIFT} above the ground, or above the water or slab at the feet
     * when seen from above it. A swimmer looks from below ({@code eye}), where the surface would hide it.
     */
    static double lift(AiRoute r, int k, double eye) {
        int node = r.smoothNode(k);
        double top = r.top(node);
        // a whole block of water at the feet is a dive: the line stays down there
        boolean above = top > r.y[node] && top < r.y[node] + 1.0 && eye > top;
        return (above ? Math.max(r.sy[k], top) : r.sy[k]) + LIFT;
    }

    /** Alpha where the strip starts near your feet (1.2 to 4 blocks) and toward its far end. */
    private static float fadeAt(AiWorld.Pass p, double d, double end) {
        double ahead = d - p.me;
        return AiWaymarks.fade(ahead, 1.2, 4.0) * (float) AiWaymarks.clamp((end - d) / 4.0 + 0.35);
    }

    /** The pulse running toward the goal: 0.7 to 1. */
    private static float pulse(AiWorld.Pass p, double d) {
        double phase = (d - p.me - p.time * 8.0) / 10.0;
        return 0.7F + 0.3F * (float) (0.5 + 0.5 * Math.cos(phase * Math.PI * 2.0));
    }

    /** The smoothed line from {@code from} to {@code to}, {@link #LIFT} above the tops, faded at its ends and pulsing. */
    private static RibbonStrip strip(AiWorld.Pass p, double from, double to, boolean pulses) {
        AiRoute r = p.route;
        RibbonStrip strip = STRIP.clear();
        int k0 = r.smoothAt(from);
        int k1 = Math.min(r.sn - 1, r.smoothAt(to) + 1);
        for (int k = k0; k <= k1 && k1 > k0; k++) {
            double d = r.salong[k];
            float alpha = fadeAt(p, d, to) * (pulses ? pulse(p, d) : 1.0F);
            strip.add(r.sx[k] - p.cam.x, lift(r, k, p.cam.y) - p.cam.y, r.sz[k] - p.cam.z, alpha);
        }

        return strip;
    }

    /** The soft dark copy lying on the ground, 0.2 each side. */
    private static void shadow(AiWorld.Pass p, double from, double to) {
        AiRoute r = p.route;
        RibbonStrip ground = GROUND.clear();
        int k0 = r.smoothAt(from);
        int k1 = Math.min(r.sn - 1, r.smoothAt(to) + 1);
        for (int k = k0; k <= k1 && k1 > k0; k++) {
            double y = r.top(r.smoothNode(k)) + 0.025 - p.cam.y;
            ground.add(r.sx[k] - p.cam.x, y, r.sz[k] - p.cam.z, fadeAt(p, r.salong[k], to));
        }

        ground.draw(p.w, 0.2, RibbonStrip.Facing.UP, SHADOW);
    }

    /** A preview's ruler: a white tick across the ribbon every 2 blocks. */
    private static void ticks(AiWorld.Pass p, double from, double to) {
        AiRoute r = p.route;
        p.w.lineWidth(1.5F).start(Ui6World.Mode.LINES);
        for (double d = Math.ceil(from / 2.0) * 2.0; d < to; d += 2.0) {
            int k = r.smoothAt(d);
            int b = Math.min(r.sn - 1, k + 1);
            double tx = r.sx[b] - r.sx[k];
            double tz = r.sz[b] - r.sz[k];
            double len = Math.max(1.0E-6, Math.sqrt(tx * tx + tz * tz));
            double lx = tz / len * 0.2;
            double lz = -tx / len * 0.2;
            double y = lift(r, k, p.cam.y) - p.cam.y;
            int c = AiWorld.argb(0xFFFFFF, 0.8F * AiWaymarks.fade(d - p.me, 1.2, 4.0));
            p.w.vertex(r.sx[k] - lx - p.cam.x, y, r.sz[k] - lz - p.cam.z, c);
            p.w.vertex(r.sx[k] + lx - p.cam.x, y, r.sz[k] + lz - p.cam.z, c);
        }

        p.w.end();
    }

    /** Jello Legit's dotted thread past the full line. */
    private static void dashes(AiWorld.Pass p, double from, double to, int color) {
        AiRoute r = p.route;
        p.w.lineWidth(2.0F).start(Ui6World.Mode.LINES);
        for (double d = from; d + 0.5 < to; d += 1.4) {
            int a = r.smoothAt(d);
            int b = r.smoothAt(d + 0.6);
            p.w.vertex(r.sx[a] - p.cam.x, lift(r, a, p.cam.y) - p.cam.y, r.sz[a] - p.cam.z, color);
            p.w.vertex(r.sx[b] - p.cam.x, lift(r, b, p.cam.y) - p.cam.y, r.sz[b] - p.cam.z, color);
        }

        p.w.end();
    }

    /** Beads every {@code every} blocks from {@code from} to {@code to}: small diamonds facing you. */
    private static void beadsAlong(AiWorld.Pass p, double from, double to, double every) {
        AiRoute r = p.route;
        for (double d = Math.ceil(from / every) * every; d < to; d += every) {
            int k = r.smoothAt(d);
            bead(p, r.sx[k], lift(r, k, p.cam.y), r.sz[k], AiWorld.argb(0x8CC6FF, 0.9F));
        }
    }

    private static void roughBeads(AiWorld.Pass p) {
        BlockPos last = null;
        for (BlockPos b : p.view.rough()) {
            if (last != null && last.distSqr(b) < 64) {
                continue;
            }

            last = b;
            bead(p, b.getX() + 0.5, b.getY() + LIFT, b.getZ() + 0.5, AiWorld.argb(0xFFFFFF, 0.7F));
        }
    }

    private static void bead(AiWorld.Pass p, double x, double y, double z, int color) {
        double px = x - p.cam.x;
        double py = y - p.cam.y;
        double pz = z - p.cam.z;
        double dist = Math.sqrt(px * px + py * py + pz * pz);
        if (dist > 220.0) {
            return;
        }

        double s = Math.max(0.12, dist / 260.0);
        // a diamond in the plane facing the camera: right is horizontal across the view, up is world up
        double rx = -pz;
        double rz = px;
        double rl = Math.max(1.0E-6, Math.sqrt(rx * rx + rz * rz));
        rx = rx / rl * s;
        rz = rz / rl * s;
        p.w.start(Ui6World.Mode.QUADS);
        p.w.vertex(px, py + s, pz, color);
        p.w.vertex(px - rx, py, pz - rz, color);
        p.w.vertex(px, py - s, pz, color);
        p.w.vertex(px + rx, py, pz + rz, color);
        p.w.end();
    }

    // ------------------------------------------------------------------------------------------------ mining

    /** A glowing frame round the face to dig next, the dig plan as a dotted line, haloes on the ores Jello has seen. */
    private static void mining(AiWorld.Pass p) {
        if (!p.set.showBreakPlace()) {
            return;
        }

        List<BlockPos> next = p.view.nextDig();
        if (!next.isEmpty()) {
            AiWorld.Face f = AiWorld.Face.toward(p.level, next.getFirst(), p.eye);
            f.frame(p.w, p.cam, next, AiRoute.ACCENT);
        }

        BlockPos me = BlockPos.containing(p.eye);
        p.w.depth(true);
        for (BlockPos ore : p.view.seenOres()) {
            if (ore.distSqr(me) <= 24 * 24) {
                AiWorld.Face.toward(p.level, ore, p.eye).halo(p.w, p.cam, ore, AiRoute.ACCENT);
            }
        }

        p.w.depth(false);
        plan(p);
    }

    /** The dig plan from the engine's boxes: a dotted ghost line through the tunnels ahead, 16 blocks at most. */
    private static void plan(AiWorld.Pass p) {
        List<RouteDetail.DigBox> boxes = p.view.detail().digBoxes();
        if (boxes.isEmpty()) {
            return;
        }

        int color = AiWorld.argb(0xFFFFFF, 0.8F);
        p.w.depth(false).lineWidth(2.0F).start(Ui6World.Mode.LINES);
        double budget = 16.0;
        for (RouteDetail.DigBox box : boxes) {
            if (box.kind() != RouteDetail.DigBox.Kind.TUNNEL || budget <= 0) {
                continue;
            }

            double ax = box.min().getX() + 0.5;
            double az = box.min().getZ() + 0.5;
            double bx = box.max().getX() + 0.5;
            double bz = box.max().getZ() + 0.5;
            double y = box.min().getY() + 0.5;
            boolean alongX = Math.abs(bx - ax) >= Math.abs(bz - az);
            double cx = alongX ? 0 : (ax + bx) / 2.0;
            double cz = alongX ? (az + bz) / 2.0 : 0;
            double from = alongX ? ax : az;
            double to = alongX ? bx : bz;
            double len = Math.min(Math.abs(to - from), budget);
            double dir = Math.signum(to - from);
            for (double t = 0; t + 0.4 < len; t += 1.0) {
                double s0 = from + dir * t;
                double s1 = from + dir * (t + 0.45);
                p.w.vertex((alongX ? s0 : cx) - p.cam.x, y - p.cam.y, (alongX ? cz : s0) - p.cam.z, color);
                p.w.vertex((alongX ? s1 : cx) - p.cam.x, y - p.cam.y, (alongX ? cz : s1) - p.cam.z, color);
            }

            budget -= len;
        }

        p.w.end();
    }
}
