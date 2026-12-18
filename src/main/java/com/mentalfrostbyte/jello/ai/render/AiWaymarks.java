package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * The Waymarks path look in the world (round 2 boards {@code r2-w-waymarks-1} to {@code -5}), the default: flat chevron
 * decals on the block tops every 2 blocks with a light sweeping toward the goal, the next turn painted on the ground
 * when it is close, a ground ring under the goal pin. The signs and the pin are labels ({@link AiWorld.Labels}).
 *
 * <p>Jello Legit's guide is the same in white with a dark edge and no sweep; a preview has the marks the whole way,
 * still; mining puts them down the tunnel floor every 1.4 blocks, picks on the face still to dig and brackets on the
 * ores Jello has seen.
 */
final class AiWaymarks {
    /** Chevrons ahead while walking, and how far. */
    private static final int AHEAD_MARKS = 6;
    private static final double AHEAD = 12.0;
    /** Inside this, the next turn is painted on the ground; past it, it is a sign. */
    static final double PAINT = 12.0;
    private static final int EDGE = AiRoute.ACCENT;
    private static final int DARK_EDGE = 0xE01A1A1A;
    /** The chevron's outline in its own frame: u forward along the path, v to the left (blocks). */
    private static final double[] CHEVRON_U = {0.22, -0.16, -0.36, 0.02, -0.36, -0.16};
    private static final double[] CHEVRON_V = {0.0, 0.52, 0.52, 0.0, -0.52, -0.52};

    private AiWaymarks() {
    }

    static void draw(AiWorld.Pass p) {
        boolean legit = p.mode == AiWorld.Mode.LEGIT;
        boolean preview = p.mode == AiWorld.Mode.PREVIEW;
        AiRoute r = p.route;
        if (p.set.showPath() && r.n > 1) {
            p.w.depth(true);
            double step = p.mining ? 1.4 : 2.0;
            double first = Math.ceil((p.me + 0.6) / step) * step;
            double end = preview ? r.length() : Math.min(r.length(), p.me + AHEAD + 0.6);
            int count = 0;
            for (double d = first; d <= end - 0.4; ) {
                double ahead = d - p.me;
                float alpha = fade(ahead, 0.6, 1.8) * (preview ? (float) clamp((200.0 - ahead) / 40.0) : (float) clamp((AHEAD + 0.5 - ahead) / 2.0));
                if (alpha > 0.01F) {
                    float sweep = legit || preview ? 0.0F : sweep(ahead, p.time);
                    chevron(p, d, alpha, sweep, legit);
                }

                d += preview && ahead > 24.0 ? 4.0 : step;
                if (!preview && ++count >= AHEAD_MARKS) {
                    break;
                }
            }

            // the rough part past the loaded chunks: beads every 4 blocks
            if (preview || p.mode == AiWorld.Mode.DRIVE) {
                beads(p, p.view.rough(), 4, legit);
            }

            AiRoute.Move turn = nextTurn(r, p.index);
            if (turn != null) {
                double to = r.along(turn.node()) - p.me;
                if (to <= PAINT && to > 1.0) {
                    // in as its sign goes (12 blocks), out before you stand on it
                    paintArrow(p, turn, legit, (float) Math.min(clamp((PAINT - to) / 2.0), clamp((to - 1.0) / 2.5)));
                }
            }

            p.w.depth(false);
        }

        if (p.set.showGoalBeam() && p.view.goal() != null) {
            BlockPos g = p.view.goal();
            p.w.depth(true).lineWidth(2.5F).circle(g.getX() + 0.5 - p.cam.x, g.getY() + 0.03 - p.cam.y, g.getZ() + 0.5 - p.cam.z, 0.8,
                    AiWorld.argb(legit ? 0xFFFFFF : AiRoute.ACCENT, 0.95F));
            p.w.disc(g.getX() + 0.5 - p.cam.x, g.getY() + 0.02 - p.cam.y, g.getZ() + 0.5 - p.cam.z, 0.8,
                    AiWorld.argb(legit ? 0xFFFFFF : AiRoute.ACCENT, 0.18F));
            p.w.depth(false);
        }

        if (p.mining) {
            mining(p);
        }
    }

    /** The first turn still ahead of node {@code index}. */
    static AiRoute.Move nextTurn(AiRoute r, int index) {
        for (AiRoute.Move m : r.moves) {
            if (!m.kind().job() && m.node() >= index) {
                return m;
            }
        }

        return null;
    }

    /** 0 at {@code from} blocks ahead, 1 from {@code to} on. */
    static float fade(double ahead, double from, double to) {
        return (float) clamp((ahead - from) / (to - from));
    }

    static double clamp(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    /** The light running through the marks toward the goal: 1 where it is now, falling off over a block. */
    private static float sweep(double ahead, float time) {
        double at = (time * 7.0) % 16.0 - 1.0;
        double d = ahead - at;
        return (float) Math.exp(-d * d / 1.6);
    }

    /** One chevron flat on the block top at {@code d} along the path, pointing along it. */
    private static void chevron(AiWorld.Pass p, double d, float alpha, float sweep, boolean legit) {
        double[] q = p.pt;
        p.route.pointAt(d, q);
        double cx = q[0] - p.cam.x;
        double cy = q[1] + 0.02 - p.cam.y;
        double cz = q[2] - p.cam.z;
        double fx = q[3];
        double fz = q[4];
        // left of the heading: (fz, -fx)
        double lx = fz;
        double lz = -fx;
        double[] px = p.ax;
        double[] pz = p.az;
        for (int i = 0; i < 6; i++) {
            px[i] = cx + fx * CHEVRON_U[i] + lx * CHEVRON_V[i];
            pz[i] = cz + fz * CHEVRON_U[i] + lz * CHEVRON_V[i];
        }

        int fill = AiWorld.argb(0xFFFFFF, alpha * (legit ? 0.92F : 0.8F + 0.2F * sweep));
        Ui6World w = p.w;
        w.start(Ui6World.Mode.QUADS);
        w.vertex(px[0], cy, pz[0], fill);
        w.vertex(px[1], cy, pz[1], fill);
        w.vertex(px[2], cy, pz[2], fill);
        w.vertex(px[3], cy, pz[3], fill);
        w.vertex(px[0], cy, pz[0], fill);
        w.vertex(px[3], cy, pz[3], fill);
        w.vertex(px[4], cy, pz[4], fill);
        w.vertex(px[5], cy, pz[5], fill);
        w.end();
        int edge = legit ? AiWorld.argb(DARK_EDGE, alpha * 0.85F) : AiWorld.argb(EDGE, alpha);
        w.lineWidth(legit ? 2.0F : 2.4F).start(Ui6World.Mode.LINE_LOOP);
        for (int i = 0; i < 6; i++) {
            w.vertex(px[i], cy + 0.003, pz[i], edge);
        }

        w.end();
        if (!legit && (sweep > 0.05F || p.night)) {
            // the sweep's glow, and at night a faint copy that reads like road paint in headlights
            float glow = Math.max(sweep * 0.45F, p.night ? 0.3F : 0.0F) * alpha;
            w.additive(true).start(Ui6World.Mode.QUADS);
            int k = AiWorld.argb(0xBFE0FF, glow);
            w.vertex(px[0], cy + 0.005, pz[0], k);
            w.vertex(px[1], cy + 0.005, pz[1], k);
            w.vertex(px[2], cy + 0.005, pz[2], k);
            w.vertex(px[3], cy + 0.005, pz[3], k);
            w.vertex(px[0], cy + 0.005, pz[0], k);
            w.vertex(px[3], cy + 0.005, pz[3], k);
            w.vertex(px[4], cy + 0.005, pz[4], k);
            w.vertex(px[5], cy + 0.005, pz[5], k);
            w.end();
            w.additive(false);
        }
    }

    /** Beads on the ground along {@code points}, one every {@code every} blocks. */
    static void beads(AiWorld.Pass p, List<BlockPos> points, int every, boolean legit) {
        if (points.isEmpty()) {
            return;
        }

        BlockPos last = null;
        int color = AiWorld.argb(legit ? 0xFFFFFF : 0xFFFFFF, 0.85F);
        int ring = AiWorld.argb(legit ? DARK_EDGE : EDGE, 0.9F);
        for (BlockPos b : points) {
            if (last != null && last.distSqr(b) < every * every) {
                continue;
            }

            last = b;
            double x = b.getX() + 0.5 - p.cam.x;
            double y = b.getY() + 0.03 - p.cam.y;
            double z = b.getZ() + 0.5 - p.cam.z;
            if (x * x + z * z > 200 * 200) {
                continue;
            }

            p.w.disc(x, y, z, 0.16, color);
            p.w.lineWidth(1.6F).circle(x, y + 0.003, z, 0.16, ring);
        }
    }

    /**
     * The next turn painted on the ground like road paint: an arrow 2 blocks wide, stretched 2.6 times along the path so
     * it reads at a low angle, bending over the block tops it covers.
     */
    private static void paintArrow(AiWorld.Pass p, AiRoute.Move turn, boolean legit, float alpha) {
        AiRoute r = p.route;
        double at = r.along(turn.node());
        double[] q = p.pt;
        r.pointAt(at - 3.0, q);
        double fx = q[3];
        double fz = q[4];
        r.pointAt(at, q);
        double ox = q[0] - fx * 0.6;
        double oz = q[2] - fz * 0.6;
        double theta = Math.toRadians(turn.angle());
        // the head in the glyph's own square: forward is +u, left is +v; a right turn goes to -v
        double hu = Math.cos(theta);
        double hv = -Math.sin(theta);
        int casing = legit ? AiWorld.argb(DARK_EDGE, alpha * 0.85F) : AiWorld.argb(EDGE, alpha);
        int paint = AiWorld.argb(0xFFFFFF, alpha * 0.95F);
        for (int layer = 0; layer < 2; layer++) {
            double grow = layer == 0 ? 0.09 : 0.0;
            double lift = layer == 0 ? 0.02 : 0.028;
            int k = layer == 0 ? casing : paint;
            stroke(p, at, ox, oz, fx, fz, -1.0, 0.0, 0.0, 0.0, 0.11 + grow, lift, k);
            stroke(p, at, ox, oz, fx, fz, 0.0, 0.0, hu * 0.5, hv * 0.5, 0.11 + grow, lift, k);
            // the arrowhead: tip, then the two corners of its base
            double tu = hu * 0.95;
            double tv = hv * 0.95;
            double bu = hu * 0.45;
            double bv = hv * 0.45;
            double nu = -hv * (0.34 + grow);
            double nv = hu * (0.34 + grow);
            tu += hu * grow * 1.6;
            tv += hv * grow * 1.6;
            bu -= hu * grow * 0.6;
            bv -= hv * grow * 0.6;
            p.w.start(Ui6World.Mode.TRIANGLES);
            vertex(p, at, ox, oz, fx, fz, tu, tv, lift, k);
            vertex(p, at, ox, oz, fx, fz, bu + nu, bv + nv, lift, k);
            vertex(p, at, ox, oz, fx, fz, bu - nu, bv - nv, lift, k);
            p.w.end();
        }
    }

    /** Glyph units to the world: u stretched 2.6 times along the path, both scaled by 1.4 blocks. */
    private static final double SCALE = 1.4;
    private static final double STRETCH = 2.6;

    private static void stroke(AiWorld.Pass p, double at, double ox, double oz, double fx, double fz, double u0, double v0, double u1,
                               double v1, double half, double lift, int color) {
        double du = u1 - u0;
        double dv = v1 - v0;
        double len = Math.sqrt(du * du + dv * dv);
        if (len < 1.0E-6) {
            return;
        }

        double nu = -dv / len * half;
        double nv = du / len * half;
        double eu = du / len * half;
        double ev = dv / len * half;
        p.w.start(Ui6World.Mode.QUADS);
        vertex(p, at, ox, oz, fx, fz, u0 - eu + nu, v0 - ev + nv, lift, color);
        vertex(p, at, ox, oz, fx, fz, u0 - eu - nu, v0 - ev - nv, lift, color);
        vertex(p, at, ox, oz, fx, fz, u1 + eu - nu, v1 + ev - nv, lift, color);
        vertex(p, at, ox, oz, fx, fz, u1 + eu + nu, v1 + ev + nv, lift, color);
        p.w.end();
    }

    private static void vertex(AiWorld.Pass p, double at, double ox, double oz, double fx, double fz, double u, double v, double lift,
                               int color) {
        double along = u * SCALE * STRETCH;
        double side = v * SCALE;
        double x = ox + fx * along + fz * side;
        double z = oz + fz * along - fx * side;
        // on the block top under this corner of the arrow
        double[] q = p.pt2;
        p.route.pointAt(at - 0.6 + along, q);
        p.w.vertex(x - p.cam.x, q[1] + lift - p.cam.y, z - p.cam.z, color);
    }

    // ------------------------------------------------------------------------------------------------ mining

    /** Picks on the face still to dig (the next block on a blue tile) and brackets on the ores Jello has seen. */
    private static void mining(AiWorld.Pass p) {
        if (!p.set.showBreakPlace()) {
            return;
        }

        List<BlockPos> next = p.view.nextDig();
        p.w.depth(true);
        for (int i = 0; i < next.size(); i++) {
            BlockPos b = next.get(i);
            AiWorld.Face f = AiWorld.Face.toward(p.level, b, p.eye);
            if (i == 0) {
                f.fill(p.w, p.cam, b, 0.12, AiWorld.argb(AiRoute.ACCENT, 0.85F));
            }

            f.pick(p.w, p.cam, b, AiWorld.argb(0xFFFFFF, 0.95F));
        }

        for (BlockPos ore : p.view.seenOres()) {
            if (ore.distSqr(BlockPos.containing(p.eye)) > 24 * 24) {
                continue;
            }

            AiWorld.Face.toward(p.level, ore, p.eye).brackets(p.w, p.cam, ore, AiWorld.argb(0xFFFFFF, 0.95F));
        }

        p.w.depth(false);
    }
}
