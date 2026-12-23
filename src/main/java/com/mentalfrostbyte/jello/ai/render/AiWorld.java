package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderWorldLabels;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiFarmWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * Jello AI in the world (HUD boards 20 to 23, 25, 26), seen through walls like the rest of Jello's world marks:
 * <ul>
 *   <li>a job's path as a ribbon on the ground with chevrons, the goal as a beam with a ring, the blocks the path breaks
 *       (red) and places (green), the part planned past loaded chunks dashed;</li>
 *   <li>mining: the target ores it knows outlined, the next blocks to dig dashed;</li>
 *   <li>stuck: the path red up to where it gave up (marked), the way with breaking allowed dashed;</li>
 *   <li>guide: a dashed line and a white beam, nothing more;</li>
 *   <li>a preview: a dashed line, green ghost blocks for bridges, red for blocks to break.</li>
 * </ul>
 * Labels (the goal, the ores, the next blocks, a bridge, the stuck mark) are drawn flat on the HUD layer at the
 * projected points, in the Jello 5 look. The Look settings ({@link AiSettings#showPath()} and the others) switch parts
 * off.
 */
public final class AiWorld {
    private static final int WHITE = 0xFFFFFF;
    private static final int ACCENT = AiHudCard.ACCENT & 0xFFFFFF;
    private static final int RED = AiHudCard.RED & 0xFFFFFF;
    private static final int GREEN = AiHudCard.GREEN & 0xFFFFFF;
    /** Blocks of path drawn ahead of the player; the last half fades out. */
    private static final int AHEAD = 128;
    private static final double FADE_FROM = 64.0;
    private static final double FADE_TO = 120.0;
    /** Lines fade in from here to here (blocks from the camera), so the part under the player does not fill the screen. */
    private static final double NEAR_FROM = 1.5;
    private static final double NEAR_TO = 5.0;
    private static boolean installed;

    private AiWorld() {
    }

    static void install() {
        if (!installed) {
            installed = true;
            UxRender.onWorldPass(AiWorld::world);
            team.sdhq.eventBus.EventBus.register(new Labels());
        }
    }

    private static boolean here(RouteView route, ResourceKey<Level> dimension) {
        return route.dimension() == null || route.dimension().equals(dimension);
    }

    /** Running, paused or asking: the job's own drawing shows. */
    private static boolean drawsJob(AiStatus s) {
        return s.active();
    }

    /** How a route is drawn this frame. */
    enum Mode {
        /** Jello drives. */
        DRIVE,
        /** Before Go: the whole route, still. */
        PREVIEW,
        /** Jello Legit's guide, or "Guide me": you walk. */
        LEGIT
    }

    /** One frame's drawing state: one instance, reused, so drawing allocates no state of its own each frame. */
    static final class Pass {
        Ui6World w;
        Level level;
        Vec3 cam;
        Vec3 eye;
        AiRoute route;
        RouteView view;
        AiSettings set;
        Mode mode;
        int index;
        /** Blocks along the route to where you stand. */
        double me;
        /** Seconds, for the sweep and the pulses. */
        float time;
        boolean night;
        boolean mining;
        /** A farm's marks instead of the route's: {@link AiFarmMarks}. */
        AiStatus farm;
        /** The goal's ring or beam: not at a farm, where it would jump from crop to crop. */
        boolean goal;
        final double[] pt = new double[5];
        final double[] ax = new double[6];
        final double[] az = new double[6];
    }

    private static final Pass PASS = new Pass();
    private static final long T0 = System.nanoTime();

    static boolean ribbon() {
        return AiLookPrefs.pathLook() == AiLookPrefs.PathLook.RIBBON;
    }

    // ------------------------------------------------------------------------------------------------ world pass

    private static void world() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }

        if (AiAreaPick.draws()) {
            try (Ui6World w = Ui6World.begin()) {
                AiAreaPick.world(w, UxRender.camera());
            }
        }

        JelloAi ai = JelloAi.get();
        AiStatus s = ai.status();
        RouteView route = ai.route();
        RouteView preview = ai.previewRoute();
        nextToPlace(ai, s);
        boolean job = drawsJob(s) && route != RouteView.NONE && here(route, mc.level.dimension());
        boolean farmLook = AiFarmMarks.previewing(ai);
        boolean look = (farmLook || preview.state() != RouteView.State.NONE && !preview.isEmpty()) && here(preview, mc.level.dimension());
        if (!job && !look) {
            return;
        }

        AiSettings set = ai.settings();
        Vec3 cam = UxRender.camera();
        boolean ribbon = ribbon();
        Pass p = PASS;
        try (Ui6World w = Ui6World.begin()) {
            p.w = w;
            p.level = mc.level;
            p.cam = cam;
            p.eye = mc.player.position();
            p.set = set;
            p.time = (System.nanoTime() - T0) / 1.0E9F;
            p.night = night(mc);
            if (look) {
                p.mode = Mode.PREVIEW;
                p.view = preview;
                p.farm = farmLook ? AiStatus.IDLE : null;
                p.goal = !farmLook;
                p.route = tops(AiRoute.of(preview), mc.level);
                p.index = 0;
                p.me = progress(p.route, 0, p.eye, true);
                p.mining = false;
                draw(p, ribbon);
            }

            if (job) {
                if (s.phase() == AiStatus.Phase.STUCK) {
                    stuck(w, cam, route, set);
                } else {
                    p.mode = s.phase() == AiStatus.Phase.GUIDING ? Mode.LEGIT : Mode.DRIVE;
                    p.view = route;
                    p.route = tops(AiRoute.of(route), mc.level);
                    p.index = Math.max(0, Math.min(route.index(), route.path().size() - 1));
                    p.me = progress(p.route, p.index, p.eye, false);
                    p.mining = AiWords.isMining(s.job());
                    p.farm = s.job() instanceof JobSpec.Farm ? s : null;
                    p.goal = (p.farm == null || AiFarmMarks.toChest(s)) && (s.building() == null || s.building().next() == null);
                    draw(p, ribbon);
                }
            }
        } finally {
            p.w = null;
            p.level = null;
            p.view = null;
            p.route = null;
            p.farm = null;
        }
    }

    /** A build's next block, green among the schematic's ghosts (board P7). */
    private static void nextToPlace(JelloAi ai, AiStatus s) {
        BlockPos next = s.building() != null ? s.building().next() : null;
        if (next == null || !drawsJob(s) || !ai.settings().showBreakPlace()) {
            return;
        }

        try (Ui6World w = Ui6World.begin()) {
            box(w, UxRender.camera(), next, GREEN, 0.5F, false);
        }
    }

    private static void draw(Pass p, boolean ribbon) {
        if (ribbon) {
            AiRibbon.draw(p);
        } else {
            AiWaymarks.draw(p);
        }

        // A guide line breaks and places nothing; a guided farm is all marks.
        if ((p.mode != Mode.LEGIT || p.farm != null) && p.set.showBreakPlace()) {
            if (p.farm != null) {
                AiFarmMarks.draw(p);
            } else {
                ghosts(p);
            }
        }
    }

    /** Fills the route's surface heights from the level, once per route: 4000 nodes at most, the rest as they are. */
    private static AiRoute tops(AiRoute route, Level level) {
        if (route.top == null) {
            double[] top = route.y.clone();
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int i = 0; i < Math.min(route.n, 4000); i++) {
                at.set(Mth.floor(route.x[i]), (int) route.y[i], Mth.floor(route.z[i]));
                top[i] = surface(level, at);
            }

            route.top = top;
        }

        return route;
    }

    /** The top of what is at {@code feet}: a snow layer, a slab or carpet, the water's surface; else the block below's top. */
    static double surface(Level level, BlockPos feet) {
        net.minecraft.world.level.block.state.BlockState state = level.getBlockState(feet);
        if (!state.getFluidState().isEmpty()) {
            return feet.getY() + state.getFluidState().getHeight(level, feet);
        }

        net.minecraft.world.phys.shapes.VoxelShape shape = state.getCollisionShape(level, feet);
        if (!shape.isEmpty()) {
            double top = shape.max(net.minecraft.core.Direction.Axis.Y);
            if (top < 1.0) {
                return feet.getY() + top;
            }
        }

        return feet.getY();
    }

    /** Dark enough for the night copy of the marks: the light at your eyes, sky and blocks, under 6. */
    private static boolean night(Minecraft mc) {
        return mc.level.getMaxLocalRawBrightness(BlockPos.containing(mc.player.getEyePosition())) < 6;
    }

    /**
     * Blocks along {@code route} to the point nearest {@code eye}: searched near node {@code index} while walking, over
     * the whole route ({@code wide}) for a preview.
     */
    static double progress(AiRoute route, int index, Vec3 eye, boolean wide) {
        if (route.n < 2) {
            return 0.0;
        }

        int from = wide ? 0 : Math.max(0, index - 6);
        int to = wide ? Math.min(route.n - 1, 4000) : Math.min(route.n - 1, index + 16);
        double best = Double.MAX_VALUE;
        double at = route.along(index);
        for (int i = from; i < to; i++) {
            double ax = route.x[i];
            double az = route.z[i];
            double bx = route.x[i + 1] - ax;
            double bz = route.z[i + 1] - az;
            double len2 = bx * bx + bz * bz;
            double t = len2 < 1.0E-9 ? 0 : Math.max(0, Math.min(1, ((eye.x - ax) * bx + (eye.z - az) * bz) / len2));
            double px = ax + bx * t;
            double pz = az + bz * t;
            double dy = Math.abs(eye.y - route.y[i]);
            double d = (eye.x - px) * (eye.x - px) + (eye.z - pz) * (eye.z - pz) + dy * dy * 0.25;
            if (d < best) {
                best = d;
                at = route.along(i) + (route.along(i + 1) - route.along(i)) * t;
            }
        }

        return at;
    }

    /** Stuck: the path red up to where it gave up, the way with breaking allowed dashed. */
    private static void stuck(Ui6World w, Vec3 cam, RouteView route, AiSettings set) {
        if (!set.showPath()) {
            return;
        }

        Line.of(route.path(), 0, route.path().size()).ribbon(w, cam, RED, 0.45F, false);
        if (!route.withBreaking().isEmpty()) {
            Line.of(route.withBreaking(), 0, AHEAD * 2).dashed(w, cam, WHITE, 0.95F, 4.0F);
        }
    }

    /** Mint ghosts where the route places blocks, coral outlines where it breaks them, within 48 blocks. */
    static void ghosts(Pass p) {
        BlockPos me = BlockPos.containing(p.eye);
        p.w.depth(true);
        for (BlockPos b : p.view.toPlace()) {
            if (b.distSqr(me) < 48 * 48) {
                box(p.w, p.cam, b, AiRoute.MINT, 0.3F, false);
            }
        }

        for (BlockPos b : p.view.toBreak()) {
            if (b.distSqr(me) < 48 * 48) {
                box(p.w, p.cam, b, AiRoute.CORAL, 0.12F, false);
            }
        }

        p.w.depth(false);
    }

    /** The goal: a thin light column up to the sky, at least 3 px wide from far away, and a ring on the ground. */
    static void goalColumn(Ui6World w, Vec3 cam, BlockPos goal, int rgb) {
        double x = goal.getX() + 0.5 - cam.x;
        double y = goal.getY() - cam.y;
        double z = goal.getZ() + 0.5 - cam.z;
        double r = Math.max(0.05, Math.sqrt(x * x + z * z) / 500.0);
        double h = Math.max(40.0, 330.0 - goal.getY());
        int bottom = argb(rgb, 0.85F);
        int top = argb(rgb, 0.0F);
        w.additive(true).start(Ui6World.Mode.QUADS);
        w.vertex(x - r, y, z, bottom);
        w.vertex(x + r, y, z, bottom);
        w.vertex(x + r, y + h, z, top);
        w.vertex(x - r, y + h, z, top);
        w.vertex(x, y, z - r, bottom);
        w.vertex(x, y, z + r, bottom);
        w.vertex(x, y + h, z + r, top);
        w.vertex(x, y + h, z - r, top);
        w.end();
        w.additive(false);
        w.depth(true).lineWidth(2.0F).circle(x, y + 0.03, z, 0.75, argb(WHITE, 0.9F));
        w.depth(false);
    }

    /** The face of a block that looks toward a point: decals are laid on it. {@code axis} 0 x, 1 y, 2 z. */
    record Face(int axis, int sign) {
        /** The face of {@code b} most toward {@code eye} that is open to the air (one hidden in rock shows nothing). */
        static Face toward(Level level, BlockPos b, Vec3 eye) {
            double dx = eye.x - (b.getX() + 0.5);
            double dy = eye.y - (b.getY() + 0.5);
            double dz = eye.z - (b.getZ() + 0.5);
            Face best = null;
            double bestDot = 0.0;
            Face any = new Face(0, dx > 0 ? 1 : -1);
            double anyDot = Math.abs(dx);
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                double dot = d.getStepX() * dx + d.getStepY() * dy + d.getStepZ() * dz;
                int axis = d.getAxis() == net.minecraft.core.Direction.Axis.X ? 0 : d.getAxis() == net.minecraft.core.Direction.Axis.Y ? 1 : 2;
                int sign = d.getAxisDirection() == net.minecraft.core.Direction.AxisDirection.POSITIVE ? 1 : -1;
                if (dot > anyDot) {
                    anyDot = dot;
                    any = new Face(axis, sign);
                }

                if (dot > bestDot && !level.getBlockState(b.relative(d)).canOcclude()) {
                    bestDot = dot;
                    best = new Face(axis, sign);
                }
            }

            return best != null ? best : any;
        }

        /** A vertex at (s, t) across the face of {@code b} (0 to 1, t up on the side faces), {@code off} out from it. */
        void vertex(Ui6World w, Vec3 cam, BlockPos b, double s, double t, double off, int color) {
            double plane = this.sign > 0 ? 1.0 + off : -off;
            double x;
            double y;
            double z;
            switch (this.axis) {
                case 0 -> {
                    x = b.getX() + plane;
                    y = b.getY() + t;
                    z = b.getZ() + s;
                }
                case 2 -> {
                    x = b.getX() + s;
                    y = b.getY() + t;
                    z = b.getZ() + plane;
                }
                default -> {
                    x = b.getX() + s;
                    y = b.getY() + plane;
                    z = b.getZ() + t;
                }
            }

            w.vertex(x - cam.x, y - cam.y, z - cam.z, color);
        }

        void fill(Ui6World w, Vec3 cam, BlockPos b, double inset, int color) {
            w.start(Ui6World.Mode.QUADS);
            this.vertex(w, cam, b, inset, inset, 0.01, color);
            this.vertex(w, cam, b, 1 - inset, inset, 0.01, color);
            this.vertex(w, cam, b, 1 - inset, 1 - inset, 0.01, color);
            this.vertex(w, cam, b, inset, 1 - inset, 0.01, color);
            w.end();
        }

        /** A small pick drawn on the face, turned as on the boards: the head's arc and the handle. */
        void pick(Ui6World w, Vec3 cam, BlockPos b, int color) {
            w.lineWidth(2.2F).start(Ui6World.Mode.LINE_STRIP);
            for (int i = 0; i <= 8; i++) {
                double a = Math.PI * (0.15 + 0.7 * i / 8.0);
                this.turned(w, cam, b, -Math.cos(a) * 0.2, 0.06 + Math.sin(a) * 0.15, color);
            }

            w.end();
            w.start(Ui6World.Mode.LINES);
            this.turned(w, cam, b, 0.0, 0.2, color);
            this.turned(w, cam, b, 0.0, -0.2, color);
            w.end();
        }

        /** A vertex at (u, v) from the face's middle, turned 45 degrees. */
        private void turned(Ui6World w, Vec3 cam, BlockPos b, double u, double v, int color) {
            double k = Math.sqrt(0.5);
            this.vertex(w, cam, b, 0.5 + (u - v) * k, 0.5 + (u + v) * k, 0.015, color);
        }

        /** Four corner brackets on the face. */
        void brackets(Ui6World w, Vec3 cam, BlockPos b, int color) {
            double e = 0.04;
            double l = 0.28;
            w.lineWidth(2.4F).start(Ui6World.Mode.LINES);
            for (int corner = 0; corner < 4; corner++) {
                double s = corner % 2 == 0 ? e : 1 - e;
                double t = corner < 2 ? e : 1 - e;
                double ds = corner % 2 == 0 ? l : -l;
                double dt = corner < 2 ? l : -l;
                this.vertex(w, cam, b, s, t, 0.015, color);
                this.vertex(w, cam, b, s + ds, t, 0.015, color);
                this.vertex(w, cam, b, s, t, 0.015, color);
                this.vertex(w, cam, b, s, t + dt, 0.015, color);
            }

            w.end();
        }

        /** A soft halo outline round the face. */
        void halo(Ui6World w, Vec3 cam, BlockPos b, int rgb) {
            w.additive(true).lineWidth(7.0F);
            this.outline(w, cam, b, 0, 0, 1, 1, argb(rgb, 0.28F));
            w.additive(false).lineWidth(2.0F);
            this.outline(w, cam, b, 0, 0, 1, 1, argb(0xFFFFFF, 0.9F));
        }

        private void outline(Ui6World w, Vec3 cam, BlockPos b, double s0, double t0, double s1, double t1, int color) {
            w.start(Ui6World.Mode.LINE_LOOP);
            this.vertex(w, cam, b, s0, t0, 0.015, color);
            this.vertex(w, cam, b, s1, t0, 0.015, color);
            this.vertex(w, cam, b, s1, t1, 0.015, color);
            this.vertex(w, cam, b, s0, t1, 0.015, color);
            w.end();
        }

        /** A glowing frame round the face {@code blocks} make together, thin lines between them. */
        void frame(Ui6World w, Vec3 cam, List<BlockPos> blocks, int rgb) {
            BlockPos o = blocks.getFirst();
            int smin = 0;
            int smax = 1;
            int tmin = 0;
            int tmax = 1;
            for (BlockPos b : blocks) {
                int s = this.axis == 0 ? b.getZ() - o.getZ() : b.getX() - o.getX();
                int t = this.axis == 1 ? b.getZ() - o.getZ() : b.getY() - o.getY();
                smin = Math.min(smin, s);
                smax = Math.max(smax, s + 1);
                tmin = Math.min(tmin, t);
                tmax = Math.max(tmax, t + 1);
            }

            w.depth(false).additive(true).lineWidth(9.0F);
            this.outline(w, cam, o, smin, tmin, smax, tmax, argb(rgb, 0.3F));
            w.additive(false).lineWidth(2.6F);
            this.outline(w, cam, o, smin, tmin, smax, tmax, argb(0xCFE6FF, 0.95F));
            w.lineWidth(1.2F).start(Ui6World.Mode.LINES);
            int thin = argb(0xCFE6FF, 0.5F);
            for (int s = smin + 1; s < smax; s++) {
                this.vertex(w, cam, o, s, tmin, 0.015, thin);
                this.vertex(w, cam, o, s, tmax, 0.015, thin);
            }

            for (int t = tmin + 1; t < tmax; t++) {
                this.vertex(w, cam, o, smin, t, 0.015, thin);
                this.vertex(w, cam, o, smax, t, 0.015, thin);
            }

            w.end();
        }
    }

    static int argb(int rgb, float alpha) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F) << 24 | rgb & 0xFFFFFF;
    }

    /** A block outlined in {@code rgb}, filled at {@code fill} (0 for none), its edges dashed or solid. */
    static void box(Ui6World w, Vec3 cam, BlockPos p, int rgb, float fill, boolean dashed) {
        AABB b = new AABB(p.getX() - cam.x, p.getY() - cam.y, p.getZ() - cam.z, p.getX() + 1 - cam.x, p.getY() + 1 - cam.y,
                p.getZ() + 1 - cam.z).inflate(0.004);
        if (fill > 0.0F) {
            w.box(b, argb(rgb, fill));
        }

        if (!dashed) {
            w.lineWidth(2.2F).wireBox(b, argb(rgb, 1.0F));
            return;
        }

        double[][] c = {{b.minX, b.minY, b.minZ}, {b.maxX, b.minY, b.minZ}, {b.maxX, b.minY, b.maxZ}, {b.minX, b.minY, b.maxZ},
                {b.minX, b.maxY, b.minZ}, {b.maxX, b.maxY, b.minZ}, {b.maxX, b.maxY, b.maxZ}, {b.minX, b.maxY, b.maxZ}};
        int[][] edges = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        w.lineWidth(2.2F).start(Ui6World.Mode.LINES);
        for (int[] e : edges) {
            double[] a = c[e[0]];
            double[] z = c[e[1]];
            for (int i = 0; i < 6; i += 2) {
                double t0 = (i + 0.25) / 6.0;
                double t1 = (i + 1.25) / 6.0;
                w.vertex(a[0] + (z[0] - a[0]) * t0, a[1] + (z[1] - a[1]) * t0, a[2] + (z[2] - a[2]) * t0, argb(rgb, 0.95F));
                w.vertex(a[0] + (z[0] - a[0]) * t1, a[1] + (z[1] - a[1]) * t1, a[2] + (z[2] - a[2]) * t1, argb(rgb, 0.95F));
            }
        }

        w.end();
    }

    /** A path smoothed for drawing: block centres on the ground, corners rounded, with the distance walked to each. */
    private record Line(double[] x, double[] y, double[] z, double[] along, int n) {
        static Line of(List<BlockPos> path, int from, int max) {
            int n = Math.max(0, Math.min(path.size() - from, max));
            double[] x = new double[n];
            double[] y = new double[n];
            double[] z = new double[n];
            for (int i = 0; i < n; i++) {
                BlockPos p = path.get(from + i);
                x[i] = p.getX() + 0.5;
                y[i] = p.getY() + 0.04;
                z[i] = p.getZ() + 0.5;
            }

            for (int pass = 0; pass < 2; pass++) {
                double[] sx = x.clone();
                double[] sz = z.clone();
                for (int i = 1; i < n - 1; i++) {
                    sx[i] = (x[i - 1] + 2 * x[i] + x[i + 1]) / 4.0;
                    sz[i] = (z[i - 1] + 2 * z[i] + z[i + 1]) / 4.0;
                }

                System.arraycopy(sx, 0, x, 0, n);
                System.arraycopy(sz, 0, z, 0, n);
            }

            double[] along = new double[n];
            for (int i = 1; i < n; i++) {
                along[i] = along[i - 1] + Math.sqrt(sq(x[i] - x[i - 1]) + sq(y[i] - y[i - 1]) + sq(z[i] - z[i - 1]));
            }

            return new Line(x, y, z, along, n);
        }

        private static double sq(double v) {
            return v * v;
        }

        float fade(int i, Vec3 cam) {
            double far = Math.max(0.0, Math.min(1.0, (FADE_TO - this.along[i]) / (FADE_TO - FADE_FROM)));
            return (float) (far * near(this.x[i], this.z[i], cam));
        }

        static double near(double x, double z, Vec3 cam) {
            double d = Math.sqrt(sq(x - cam.x) + sq(z - cam.z));
            return Math.max(0.0, Math.min(1.0, (d - NEAR_FROM) / (NEAR_TO - NEAR_FROM)));
        }

        /** Ground direction at point i (unit, x and z). */
        double[] dir(int i) {
            int a = Math.max(0, i - 1);
            int b = Math.min(this.n - 1, i + 1);
            double dx = this.x[b] - this.x[a];
            double dz = this.z[b] - this.z[a];
            double len = Math.sqrt(dx * dx + dz * dz);
            return len < 1.0E-6 ? new double[]{0, 1} : new double[]{dx / len, dz / len};
        }

        /** The ribbon 0.76 wide with white edges; chevrons every 3 blocks. */
        void ribbon(Ui6World w, Vec3 cam, int rgb, float fill, boolean chevrons) {
            if (this.n < 2) {
                return;
            }

            double half = 0.38;
            double[][] left = new double[this.n][];
            double[][] right = new double[this.n][];
            for (int i = 0; i < this.n; i++) {
                double[] d = dir(i);
                left[i] = new double[]{this.x[i] - d[1] * half - cam.x, this.y[i] - cam.y, this.z[i] + d[0] * half - cam.z};
                right[i] = new double[]{this.x[i] + d[1] * half - cam.x, this.y[i] - cam.y, this.z[i] - d[0] * half - cam.z};
            }

            w.start(Ui6World.Mode.TRIANGLE_STRIP);
            for (int i = 0; i < this.n; i++) {
                int k = argb(rgb, fill * fade(i, cam));
                w.vertex(left[i][0], left[i][1], left[i][2], k);
                w.vertex(right[i][0], right[i][1], right[i][2], k);
            }

            w.end();
            for (double[][] edge : new double[][][]{left, right}) {
                w.lineWidth(2.0F).start(Ui6World.Mode.LINE_STRIP);
                for (int i = 0; i < this.n; i++) {
                    w.vertex(edge[i][0], edge[i][1], edge[i][2], argb(WHITE, 0.85F * fade(i, cam)));
                }

                w.end();
            }

            if (!chevrons) {
                return;
            }

            w.lineWidth(2.5F);
            double next = 2.0;
            for (int i = 1; i < this.n; i++) {
                if (this.along[i] < next) {
                    continue;
                }

                next = this.along[i] + 3.0;
                double[] d = dir(i);
                double cx = this.x[i] - cam.x;
                double cy = this.y[i] + 0.01 - cam.y;
                double cz = this.z[i] - cam.z;
                int k = argb(WHITE, fade(i, cam));
                w.start(Ui6World.Mode.LINE_STRIP);
                w.vertex(cx - d[0] * 0.15 - d[1] * 0.22, cy, cz - d[1] * 0.15 + d[0] * 0.22, k);
                w.vertex(cx + d[0] * 0.2, cy, cz + d[1] * 0.2, k);
                w.vertex(cx - d[0] * 0.15 + d[1] * 0.22, cy, cz - d[1] * 0.15 - d[0] * 0.22, k);
                w.end();
            }
        }

        /** A dashed line, raised a little off the ground. */
        void dashed(Ui6World w, Vec3 cam, int rgb, float alpha, float width) {
            if (this.n < 2) {
                return;
            }

            double dash = 0.9;
            double gap = 0.7;
            w.lineWidth(width).start(Ui6World.Mode.LINES);
            for (double d = 0; d < this.along[this.n - 1]; d += dash + gap) {
                double[] a = this.at(d);
                double[] b = this.at(Math.min(this.along[this.n - 1], d + dash));
                double far = Math.max(0.0, Math.min(1.0, (FADE_TO * 2 - d) / FADE_TO));
                int k = argb(rgb, alpha * (float) (far * near(a[0], a[2], cam)));
                w.vertex(a[0] - cam.x, a[1] + 0.06 - cam.y, a[2] - cam.z, k);
                w.vertex(b[0] - cam.x, b[1] + 0.06 - cam.y, b[2] - cam.z, k);
            }

            w.end();
        }

        double[] at(double distance) {
            for (int i = 1; i < this.n; i++) {
                if (distance <= this.along[i]) {
                    double seg = this.along[i] - this.along[i - 1];
                    double t = seg <= 0 ? 0 : (distance - this.along[i - 1]) / seg;
                    return new double[]{this.x[i - 1] + (this.x[i] - this.x[i - 1]) * t, this.y[i - 1] + (this.y[i] - this.y[i - 1]) * t,
                            this.z[i - 1] + (this.z[i] - this.z[i - 1]) * t};
                }
            }

            return new double[]{this.x[this.n - 1], this.y[this.n - 1], this.z[this.n - 1]};
        }
    }

    // ------------------------------------------------------------------------------------------------ labels

    /** Projects world points to the HUD's Sigma units with this frame's camera (as {@code WorldLabels} does). */
    static final class Projector {
        private final Matrix4f matrix;
        private final Vec3 eye;
        private final float width;
        private final float height;
        private final Vector4f clip = new Vector4f();

        Projector() {
            Minecraft mc = Minecraft.getInstance();
            float partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            Camera camera = mc.gameRenderer.mainCamera();
            Matrix4f view = camera.getViewRotationMatrix(new Matrix4f());
            Matrix4f projection = camera.getViewRotationProjectionMatrix(new Matrix4f()).mul(new Matrix4f(view).invert());
            LocalPlayer player = mc.player;
            if (mc.options.bobView().get() && mc.getCameraEntity() == player && player != null) {
                float walk = player.avatarState().getBackwardsInterpolatedWalkDistance(partialTicks);
                float bob = player.avatarState().getInterpolatedBob(partialTicks);
                projection.translate(Mth.sin(walk * Mth.PI) * bob * 0.5F, -Math.abs(Mth.cos(walk * Mth.PI) * bob), 0.0F);
                projection.rotateZ(Mth.sin(walk * Mth.PI) * bob * 3.0F * Mth.DEG_TO_RAD);
                projection.rotateX(Math.abs(Mth.cos(walk * Mth.PI - 0.2F) * bob) * 5.0F * Mth.DEG_TO_RAD);
            }

            Window window = mc.getWindow();
            this.matrix = projection.mul(view);
            this.eye = camera.position();
            float unit = SigmaFrame.scaleFactor;
            this.width = window.getWidth() / unit;
            this.height = window.getHeight() / unit;
        }

        /** Screen x, y of the world point, or null when it is behind the camera. */
        float @Nullable [] at(double x, double y, double z) {
            this.clip.set((float) (x - this.eye.x), (float) (y - this.eye.y), (float) (z - this.eye.z), 1.0F);
            this.matrix.transform(this.clip);
            if (this.clip.w < 0.05F) {
                return null;
            }

            return new float[]{(this.clip.x / this.clip.w * 0.5F + 0.5F) * this.width, (0.5F - this.clip.y / this.clip.w * 0.5F) * this.height};
        }

        float @Nullable [] at(BlockPos p, double up) {
            return this.at(p.getX() + 0.5, p.getY() + up, p.getZ() + 0.5);
        }

        float width() {
            return this.width;
        }

        float height() {
            return this.height;
        }
    }

    public static final class Labels {
        @EventTarget
        public void onLabels(EventRenderWorldLabels event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null || HudState.isHudHidden()) {
                return;
            }

            if (AiAreaPick.active() && mc.gui.screen() == null) {
                HudUx.frame(() -> AiAreaPick.labels(HudUx.canvas(), new Projector()));
            }

            JelloAi ai = JelloAi.get();
            AiStatus s = ai.status();
            RouteView route = ai.route();
            RouteView preview = ai.previewRoute();
            boolean job = drawsJob(s) && route != RouteView.NONE && here(route, mc.level.dimension());
            // a farm's preview has no route to label: its marks and the bar say it all
            boolean look = preview.state() != RouteView.State.NONE && !preview.isEmpty() && here(preview, mc.level.dimension());
            if (!job && !look) {
                return;
            }

            Projector p = new Projector();
            boolean ribbon = ribbon();
            AiSettings set = ai.settings();
            HudUx.frame(() -> {
                Ui6Canvas c = HudUx.canvas();
                if (look) {
                    previewLabels(c, p, preview, ai.previewSpec(), set, ribbon, mc);
                }

                if (job) {
                    jobLabels(c, p, s, route, set, ribbon, mc);
                }
            });
        }
    }

    private static void jobLabels(Ui6Canvas c, Projector p, AiStatus s, RouteView view, AiSettings set, boolean ribbon, Minecraft mc) {
        JobSpec spec = s.job();
        if (s.phase() == AiStatus.Phase.STUCK) {
            if (view.blockedAt() != null) {
                float[] at = p.at(view.blockedAt(), 0.5);
                if (at != null) {
                    c.circle(at[0], at[1], 21.5F, 0xFFFFFFFF);
                    c.circle(at[0], at[1], 18.5F, AiHudCard.RED);
                    HudUx.line(at[0] - 7, at[1] - 7, at[0] + 7, at[1] + 7, 4.0F, 0xFFFFFFFF, true);
                    HudUx.line(at[0] + 7, at[1] - 7, at[0] - 7, at[1] + 7, 4.0F, 0xFFFFFFFF, true);
                }
            }

            return;
        }

        boolean legit = s.phase() == AiStatus.Phase.GUIDING;
        if (spec instanceof JobSpec.Farm) {
            if (AiFarmMarks.toChest(s) && s.farming() != null && s.farming().chest() != null) {
                BlockPos chest = s.farming().chest();
                goal(c, p, view.goal() != null ? view.goal() : chest, AiFarmWords.chestTitle(chest),
                        s.farming().chestDistance() >= 0 ? AiWords.distance(s.farming().chestDistance()) : "", AiHudCard.ACCENT, ribbon,
                        !ribbon && set.showGoalBeam(), new ArrayList<>());
            } else if (set.showBreakPlace()) {
                AiFarmMarks.labels(c, p, s, view, mc.player.position());
            }

            return;
        }

        AiRoute route = AiRoute.of(view);
        int index = Math.max(0, Math.min(view.index(), view.path().size() - 1));
        double me = progress(route, index, mc.player.position(), false);
        List<float[]> taken = new ArrayList<>();
        if (set.showPath() && !AiWords.isMining(spec)) {
            // the signs nearest you first, so they keep their place and further ones stand taller
            List<Sign> signs = new ArrayList<>();
            if (!legit) {
                int shown = 0;
                for (AiRoute.Move m : route.moves) {
                    double to = route.along(m.node()) - me;
                    if (!m.kind().work() || m.end() <= index || to > 96.0) {
                        continue;
                    }

                    String where = to > 1.0 ? AiWords.distance(to) : t("ai.world.here", "here");
                    if (ribbon) {
                        float[] at = p.at(route.x[m.node()], route.y[m.node()] + 1.2, route.z[m.node()]);
                        if (at != null) {
                            taken.add(squareTag(c, at[0], at[1] - 50.0F, true, m.color(), m.name(), m.sizeWords()));
                        }
                    } else {
                        signs.add(new Sign(m.node(), to, m.color(), m.icon(), m.name(), join(m.sizeWords(), where)));
                    }

                    if (++shown >= (ribbon ? 1 : 2)) {
                        break;
                    }
                }
            }

            signs.sort(java.util.Comparator.comparingDouble(Sign::distance));
            for (Sign sign : signs) {
                signAt(c, p, route, sign.node(), sign.distance(), sign.tab(), sign.icon(), sign.title(), sign.sub(), taken);
            }
        }

        if (view.goal() != null && spec != null) {
            double left = s.distanceLeft() >= 0 ? s.distanceLeft() : Math.sqrt(mc.player.blockPosition().distSqr(view.goal()));
            goal(c, p, view.goal(), spec.label(), AiWords.distance(left), legit ? 0xFFFFFFFF : AiHudCard.ACCENT, ribbon,
                    !ribbon && set.showGoalBeam(), taken);
        }

        ores(c, p, spec, view, mc);
        next(c, p, spec, view, mc);
    }

    /** A signpost to draw: at path node {@code node}, {@code distance} blocks ahead. */
    private record Sign(int node, double distance, int tab, AiIcon icon, String title, String sub) {
    }

    /**
     * Before Go: Waymarks numbers every job (the same numbers as on the Go to map) and the goal; Ribbon labels
     * its jobs with leader lines and marks the plan's time along the way.
     */
    private static void previewLabels(Ui6Canvas c, Projector p, RouteView view, @Nullable JobSpec spec, AiSettings set, boolean ribbon,
                                      Minecraft mc) {
        AiRoute route = AiRoute.of(view);
        String eta = view.etaTicks() > 0 ? AiWords.clock((long) (view.etaTicks() * 50.0)) : "";
        List<float[]> taken = new ArrayList<>();
        if (set.showPath()) {
            previewMarks(c, p, view, route, ribbon, mc, taken);
        }

        if (view.goal() != null && spec != null) {
            String name = !ribbon && !route.moves.isEmpty() ? (route.moves.size() + 1) + " · " + spec.label() : spec.label();
            goal(c, p, view.goal(), name, join(view.distance() >= 0 ? AiWords.distance(view.distance()) : "", eta), AiHudCard.ACCENT,
                    ribbon, !ribbon && set.showGoalBeam(), taken);
        }
    }

    private static void previewMarks(Ui6Canvas c, Projector p, RouteView view, AiRoute route, boolean ribbon, Minecraft mc, List<float[]> taken) {

        double me = progress(route, 0, mc.player.position(), true);
        for (AiRoute.Move m : route.moves) {
            double to = route.along(m.node()) - me;
            if (to < 1.0 || to > 160.0) {
                continue;
            }

            if (!ribbon) {
                signAt(c, p, route, m.node(), to, m.color(), m.icon(), m.number() + " · " + m.name(), m.sizeWords(), taken);
            } else if (m.kind().work()) {
                float[] at = p.at(route.x[m.node()], route.y[m.node()] + 0.5, route.z[m.node()]);
                if (at != null) {
                    String words = m.kind() == AiRoute.Kind.BRIDGE ? m.name() : m.name();
                    float side = m.kind() == AiRoute.Kind.BREAK ? -1.0F : 1.0F;
                    float[] box = squareTag(c, at[0] - 160.0F, at[1] + side * -70.0F - 17.0F, false, m.color(), words, m.sizeWords());
                    taken.add(box);
                    HudUx.line(box[0] + box[2], box[1] + box[3] / 2.0F, at[0], at[1], 1.5F, 0xE6FFFFFF, true);
                    c.circle(at[0], at[1], 3.5F, 0xFFFFFFFF);
                }
            }
        }

        if (ribbon && !view.detail().isEmpty() && view.detail().size() == route.n) {
            timeChips(c, p, route, view, me);
        }
    }

    /** The plan's time along a Ribbon preview: a blue chip each time another 3 seconds is reached, 74 blocks at most. */
    private static void timeChips(Ui6Canvas c, Projector p, AiRoute route, RouteView view, double me) {
        RouteDetail detail = view.detail();
        int shown = 0;
        int lastStep = 0;
        for (int i = 1; i < route.n && shown < 8; i++) {
            double to = route.along(i) - me;
            if (to > 74.0) {
                break;
            }

            int step = (int) (detail.ticksAt(i) / 60.0F);
            if (step <= lastStep) {
                continue;
            }

            lastStep = step;
            if (to < 3.0) {
                continue;
            }

            float[] at = p.at(route.x[i], route.y[i] + 0.32, route.z[i]);
            if (at == null) {
                continue;
            }

            String words = AiWords.clock(step * 3000L);
            HudUx.Font font = HudUx.LIGHT12;
            float w = HudUx.width(font, words) + 12.0F;
            HudUx.round(at[0] + 8.0F, at[1] - 10.0F, w, 18.0F, 4.0F, AiHudCard.ACCENT);
            HudUx.text(font, at[0] + 14.0F, at[1] - 10.0F + (18.0F - HudUx.height(font)) / 2.0F, words, 0xFFFFFFFF);
            shown++;
        }
    }

    /**
     * A signpost on a thin pole at path node {@code node}: a tab in {@code tab} with the glyph, a title and a dimmer
     * second line, smaller with distance (1.0 near, 0.78 from 96 blocks).
     */
    private static void signAt(Ui6Canvas c, Projector p, AiRoute route, int node, double distance, int tab, AiIcon icon, String title,
                               String sub, List<float[]> taken) {
        double x = route.x[node];
        double y = route.y[node];
        double z = route.z[node];
        float[] ground = p.at(x, y, z);
        float[] top = p.at(x, y + 2.4, z);
        if (ground == null || top == null) {
            return;
        }

        float scale = 1.0F - 0.22F * (float) AiWaymarks.clamp((distance - 16.0) / 80.0);
        HudUx.Font f1 = HudUx.LIGHT14;
        HudUx.Font f2 = HudUx.LIGHT12;
        float h = sub.isEmpty() ? 30.0F : 36.0F;
        float w = h + 10.0F + Math.max(HudUx.width(f1, title), sub.isEmpty() ? 0 : HudUx.width(f2, sub)) + 12.0F;
        // the box on screen once scaled about the pole's top: (top - h/2 .. + w) across, (top - h .. top) down
        float sx = top[0] - h / 2.0F * scale;
        float sw = w * scale;
        float sh = h * scale;
        float lift = 0.0F;
        for (int pass = 0; pass < 3; pass++) {
            boolean moved = false;
            for (float[] b : taken) {
                float sy = top[1] - lift - sh;
                if (sx < b[0] + b[2] && sx + sw > b[0] && sy < b[1] + b[3] && sy + sh > b[1]) {
                    lift = top[1] - (b[1] - 4.0F);
                    moved = true;
                }
            }

            if (!moved) {
                break;
            }
        }

        float px = top[0];
        float py = top[1] - lift;
        HudUx.line(px, py, ground[0], ground[1], 1.5F, 0xCCFFFFFF, true);
        c.push();
        c.scaleAbout(scale, px, py);
        float bx = px - h / 2.0F;
        float by = py - h;
        c.rect(bx, by, w, h, 0xD1242424);
        c.rect(bx, by, h, h, tab);
        icon.drawCentered(c, bx + h / 2.0F, by + h / 2.0F, h * 0.56F, 0xFFFFFFFF);
        float tx = bx + h + 10.0F;
        if (sub.isEmpty()) {
            HudUx.text(f1, tx, by + (h - HudUx.height(f1)) / 2.0F, title, 0xFFFFFFFF);
        } else {
            HudUx.text(f1, tx, by + 3.0F, title, 0xFFFFFFFF);
            HudUx.text(f2, tx, by + 4.0F + HudUx.height(f1), sub, HudLook.alpha(0xFFFFFF, 0.65F));
        }

        c.pop();
        taken.add(new float[]{sx, py - sh, sw, sh});
    }

    /**
     * The goal: "● Village 287 m" high above it (boards 20, 25, 26); Waymarks also pins it, never smaller than 14 px.
     */
    private static void goal(Ui6Canvas c, Projector p, BlockPos goal, String name, String dim, int dot, boolean square, boolean pin,
                             List<float[]> clear) {
        float[] at = p.at(goal, 6.0);
        if (at == null) {
            return;
        }

        float y = Math.max(8.0F, Math.min(p.height() - 60.0F, at[1] - 40.0F));
        // above the signs nearer you, which keep their place
        HudUx.Font font = square ? HudUx.LIGHT14 : HudUx.LIGHT18;
        float w = (square ? 36.0F : 42.0F) + HudUx.advance(font, name) + (dim.isEmpty() ? 0.0F : 8.0F + HudUx.advance(font, dim));
        float h = square ? 28.0F : 34.0F;
        for (int pass = 0; pass < 3; pass++) {
            boolean moved = false;
            for (float[] b : clear) {
                if (at[0] - w / 2.0F < b[0] + b[2] && at[0] + w / 2.0F > b[0] && y < b[1] + b[3] && y + h > b[1]) {
                    y = b[1] - h - 6.0F;
                    moved = true;
                }
            }

            if (!moved) {
                break;
            }
        }

        y = Math.max(8.0F, y);
        if (square) {
            squareTag(c, at[0], y, true, dot, name, dim);
        } else {
            tag(c, at[0], y, true, dot, name, dim);
        }

        if (pin) {
            float[] base = p.at(goal, 0.0);
            float[] up = p.at(goal, 1.6);
            if (base != null && up != null) {
                float size = Math.max(14.0F, Math.min(30.0F, Math.abs(base[1] - up[1]) * 0.9F));
                AiIcon.PIN.draw(c, base[0] - size / 2.0F, base[1] - size, size, dot);
            }
        }
    }

    /** {@link #tag} with a small square in place of the round dot (the Ribbon boards' labels). */
    static float[] squareTag(Ui6Canvas c, float x, float y, boolean centred, int dot, String name, String dim) {
        HudUx.Font font = HudUx.LIGHT14;
        float w = 22.0F + 14.0F + HudUx.advance(font, name) + (dim.isEmpty() ? 0.0F : 8.0F + HudUx.advance(font, dim));
        float h = 28.0F;
        float bx = centred ? x - w / 2.0F : x;
        c.rect(bx, y, w, h, 0xD1242424);
        c.rect(bx + 10.0F, y + h / 2.0F - 4.0F, 8.0F, 8.0F, dot);
        float tx = bx + 24.0F;
        float ty = y + (h - HudUx.height(font)) / 2.0F;
        HudUx.text(font, tx, ty, name, 0xFFFFFFFF);
        if (!dim.isEmpty()) {
            HudUx.text(font, tx + HudUx.advance(font, name) + 8.0F, ty, dim, HudLook.alpha(0xFFFFFF, 0.6F));
        }

        return new float[]{bx, y, w, h};
    }

    private static String join(String a, String b) {
        return a.isEmpty() ? b : b.isEmpty() ? a : a + " · " + b;
    }

    /**
     * A label in the Jello 5 look: a dark box 34 high, an optional dot, the name and a dimmer second part. {@code x} is
     * the centre when {@code centred}, else the left edge; returns the box's x, y, w, h.
     */
    static float[] tag(Ui6Canvas c, float x, float y, boolean centred, int dot, String name, String dim) {
        HudUx.Font font = HudUx.LIGHT18;
        float w = 24.0F + HudUx.advance(font, name) + (dim.isEmpty() ? 0.0F : 8.0F + HudUx.advance(font, dim)) + (dot != 0 ? 18.0F : 0.0F);
        float h = 34.0F;
        float bx = centred ? x - w / 2.0F : x;
        c.rect(bx, y, w, h, 0xD1242424);
        float tx = bx + 12.0F;
        float ty = y + (h - HudUx.height(font)) / 2.0F;
        if (dot != 0) {
            c.circle(tx + 5.0F, y + h / 2.0F, 5.0F, dot);
            tx += 18.0F;
        }

        HudUx.text(font, tx, ty, name, 0xFFFFFFFF);
        if (!dim.isEmpty()) {
            HudUx.text(font, tx + HudUx.advance(font, name) + 8.0F, ty, dim, HudLook.alpha(0xFFFFFF, 0.6F));
        }

        return new float[]{bx, y, w, h};
    }

    /** "● 2 deepslate diamond seen · next", with a line to the nearest known ore (board 21). */
    private static void ores(Ui6Canvas c, Projector p, @Nullable JobSpec spec, RouteView route, Minecraft mc) {
        BlockPos me = mc.player.blockPosition();
        BlockPos nearest = null;
        for (BlockPos ore : route.seenOres()) {
            if (ore.distSqr(me) < 144 && (nearest == null || ore.distSqr(me) < nearest.distSqr(me))) {
                nearest = ore;
            }
        }

        if (nearest == null) {
            return;
        }

        // what the block is now; the job's target when that is not an ore (an unloaded chunk, already dug)
        String id = BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(nearest).getBlock()).toString();
        if (!id.endsWith("_ore") && !id.endsWith("ancient_debris") && spec instanceof JobSpec.Mine m && !m.blocks().isEmpty()) {
            id = m.blocks().getFirst();
        }

        int count = 0;
        for (BlockPos ore : route.seenOres()) {
            if (ore.distSqr(nearest) < 16) {
                count++;
            }
        }

        float[] at = p.at(nearest, 0.5);
        if (at == null) {
            return;
        }

        String name = count + " " + oreName(id);
        float[] box = tag(c, at[0] - 100.0F - labelWidth(name, t("ai.world.seen", "seen · next")), at[1] - 88.0F, false, AiHudCard.ACCENT,
                name, t("ai.world.seen", "seen · next"));
        HudUx.line(box[0] + box[2] - 70.0F, box[1] + box[3], at[0], at[1], 2.0F, 0xFFFFFFFF, true);
        c.circle(at[0], at[1], 5.0F, 0xFFFFFFFF);
    }

    private static float labelWidth(String name, String dim) {
        return 24.0F + 18.0F + HudUx.advance(HudUx.LIGHT18, name) + 8.0F + HudUx.advance(HudUx.LIGHT18, dim);
    }

    /** "Next 2 wide · 3 high · then iron" beside the face it digs next (board 21). */
    private static void next(Ui6Canvas c, Projector p, @Nullable JobSpec spec, RouteView route, Minecraft mc) {
        if (route.nextDig().isEmpty() || !(spec instanceof JobSpec.Mine m)) {
            return;
        }

        double x = 0;
        double y = 0;
        double z = 0;
        String ore = null;
        for (BlockPos b : route.nextDig()) {
            x += b.getX() + 0.5;
            y += b.getY() + 0.5;
            z += b.getZ() + 0.5;
            String id = BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(b).getBlock()).getPath();
            if (ore == null && id.endsWith("_ore")) {
                ore = AiHudWords.shortName("minecraft:" + id).replace("deepslate ", "").replace(" ore", "");
            }
        }

        int n = route.nextDig().size();
        float[] at = p.at(x / n, y / n, z / n);
        if (at == null) {
            return;
        }

        String size = t("ai.world.size", "{0} wide · {1} high", m.width(), m.height());
        String dim = ore != null ? size + " · " + t("ai.world.then", "then {0}", ore) : size;
        tag(c, at[0] + 140.0F, at[1] - 118.0F, false, 0, t("ai.world.next", "Next"), dim);
    }

    /** "minecraft:deepslate_diamond_ore" → "deepslate diamond". */
    static String oreName(String id) {
        String name = AiWords.lowerName(AiKit.itemName(id));
        return name.endsWith(" ore") ? name.substring(0, name.length() - 4) : name;
    }
}
