package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderWorldLabels;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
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

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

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

    // ------------------------------------------------------------------------------------------------ world pass

    private static void world() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }

        JelloAi ai = JelloAi.get();
        AiStatus s = ai.status();
        RouteView route = ai.route();
        RouteView preview = ai.previewRoute();
        boolean job = drawsJob(s) && route != RouteView.NONE && here(route, mc.level.dimension());
        boolean look = preview.state() != RouteView.State.NONE && !preview.isEmpty() && here(preview, mc.level.dimension());
        if (!job && !look) {
            return;
        }

        AiSettings set = ai.settings();
        Vec3 cam = UxRender.camera();
        try (Ui6World w = Ui6World.begin()) {
            if (look) {
                if (set.showPath()) {
                    Line line = Line.of(preview.path(), 0, AHEAD * 2);
                    line.dashed(w, cam, WHITE, 0.95F, 5.0F);
                }

                if (set.showBreakPlace()) {
                    for (BlockPos p : preview.toPlace()) {
                        box(w, cam, p, GREEN, 0.28F, false);
                    }

                    for (BlockPos p : preview.toBreak()) {
                        box(w, cam, p, RED, 0.3F, false);
                    }
                }
            }

            if (job) {
                job(w, cam, s, route, set);
            }
        }
    }

    private static void job(Ui6World w, Vec3 cam, AiStatus s, RouteView route, AiSettings set) {
        int from = Math.max(0, Math.min(route.index(), route.path().size() - 1));
        switch (s.phase()) {
            case STUCK -> {
                if (set.showPath()) {
                    Line.of(route.path(), 0, route.path().size()).ribbon(w, cam, RED, 0.45F, false);
                    if (!route.withBreaking().isEmpty()) {
                        Line.of(route.withBreaking(), 0, AHEAD * 2).dashed(w, cam, WHITE, 0.95F, 4.0F);
                    }
                }

                return;
            }
            case GUIDING -> {
                if (set.showPath()) {
                    Line.of(route.path(), from, AHEAD * 2).dashed(w, cam, WHITE, 0.95F, 4.0F);
                }

                if (set.showGoalBeam() && route.goal() != null) {
                    beam(w, cam, route.goal(), WHITE);
                }

                return;
            }
            default -> {
            }
        }

        if (set.showPath()) {
            Line.of(route.path(), from, AHEAD).ribbon(w, cam, ACCENT, 0.55F, true);
            if (!route.rough().isEmpty()) {
                Line.of(route.rough(), 0, AHEAD * 4).dashed(w, cam, WHITE, 0.6F, 3.0F);
            }
        }

        if (set.showBreakPlace()) {
            for (BlockPos p : route.toBreak()) {
                box(w, cam, p, RED, 0.22F, false);
            }

            for (BlockPos p : route.toPlace()) {
                box(w, cam, p, GREEN, 0.22F, false);
            }

            for (BlockPos p : route.nextDig()) {
                box(w, cam, p, WHITE, 0.0F, true);
            }

            for (BlockPos p : route.seenOres()) {
                box(w, cam, p, ACCENT, 0.05F, false);
            }
        }

        if (set.showGoalBeam() && route.goal() != null) {
            beam(w, cam, route.goal(), ACCENT);
        }
    }

    static int argb(int rgb, float alpha) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F) << 24 | rgb & 0xFFFFFF;
    }

    /** A block outlined in {@code rgb}, filled at {@code fill} (0 for none), its edges dashed or solid. */
    private static void box(Ui6World w, Vec3 cam, BlockPos p, int rgb, float fill, boolean dashed) {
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

    /** The goal: a beam 40 blocks up, fading, wide enough to see from far, and a ring on the ground. */
    private static void beam(Ui6World w, Vec3 cam, BlockPos goal, int rgb) {
        double x = goal.getX() + 0.5 - cam.x;
        double y = goal.getY() - cam.y;
        double z = goal.getZ() + 0.5 - cam.z;
        double r = Math.max(0.16, Math.sqrt(x * x + z * z) / 240.0);
        // up to the sky, so it shows over hills from far away
        double h = Math.max(40.0, 330.0 - goal.getY());
        int bottom = argb(rgb, 0.9F);
        int top = argb(rgb, 0.0F);
        w.start(Ui6World.Mode.QUADS);
        w.vertex(x - r, y, z, bottom);
        w.vertex(x + r, y, z, bottom);
        w.vertex(x + r, y + h, z, top);
        w.vertex(x - r, y + h, z, top);
        w.vertex(x, y, z - r, bottom);
        w.vertex(x, y, z + r, bottom);
        w.vertex(x, y + h, z + r, top);
        w.vertex(x, y + h, z - r, top);
        w.end();
        w.lineWidth(2.0F).circle(x, y + 0.05, z, Math.max(0.7, r * 4.0), argb(WHITE, 0.9F));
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

            JelloAi ai = JelloAi.get();
            AiStatus s = ai.status();
            RouteView route = ai.route();
            RouteView preview = ai.previewRoute();
            boolean job = drawsJob(s) && route != RouteView.NONE && here(route, mc.level.dimension());
            boolean look = preview.state() != RouteView.State.NONE && !preview.isEmpty() && here(preview, mc.level.dimension());
            if (!job && !look) {
                return;
            }

            Projector p = new Projector();
            HudUx.frame(() -> {
                Ui6Canvas c = HudUx.canvas();
                if (look) {
                    JobSpec spec = ai.previewSpec();
                    if (preview.goal() != null && spec != null) {
                        goal(c, p, preview.goal(), spec.label(), preview.distance(), AiHudCard.ACCENT);
                    }

                    bridge(c, p, preview);
                }

                if (job) {
                    jobLabels(c, p, s, route, mc);
                }
            });
        }
    }

    private static void jobLabels(Ui6Canvas c, Projector p, AiStatus s, RouteView route, Minecraft mc) {
        JobSpec spec = s.job();
        if (s.phase() == AiStatus.Phase.STUCK) {
            if (route.blockedAt() != null) {
                float[] at = p.at(route.blockedAt(), 0.5);
                if (at != null) {
                    c.circle(at[0], at[1], 21.5F, 0xFFFFFFFF);
                    c.circle(at[0], at[1], 18.5F, AiHudCard.RED);
                    HudUx.line(at[0] - 7, at[1] - 7, at[0] + 7, at[1] + 7, 4.0F, 0xFFFFFFFF, true);
                    HudUx.line(at[0] + 7, at[1] - 7, at[0] - 7, at[1] + 7, 4.0F, 0xFFFFFFFF, true);
                }
            }

            return;
        }

        if (route.goal() != null && spec != null) {
            double left = s.distanceLeft() >= 0 ? s.distanceLeft() : Math.sqrt(mc.player.blockPosition().distSqr(route.goal()));
            goal(c, p, route.goal(), spec.label(), left, s.phase() == AiStatus.Phase.GUIDING ? 0xFFFFFFFF : AiHudCard.ACCENT);
        }

        ores(c, p, spec, route, mc);
        next(c, p, spec, route, mc);
    }

    /** "● Village 287 m" above the goal's beam (boards 20, 25, 26). */
    private static void goal(Ui6Canvas c, Projector p, BlockPos goal, String name, double distance, int dot) {
        float[] at = p.at(goal, 6.0);
        if (at == null) {
            return;
        }

        String dist = distance >= 0 ? AiWords.distance(distance) : "";
        float y = Math.max(8.0F, Math.min(p.height() - 60.0F, at[1] - 40.0F));
        tag(c, at[0], y, true, dot, name, dist);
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

    /** "■ Bridge · 7 blocks" under the blocks a preview places (board 25). */
    private static void bridge(Ui6Canvas c, Projector p, RouteView preview) {
        List<BlockPos> place = preview.toPlace();
        if (place.isEmpty()) {
            return;
        }

        Set<BlockPos> path = new HashSet<>(preview.path());
        int under = 0;
        for (BlockPos b : place) {
            if (path.contains(b.above())) {
                under++;
            }
        }

        BlockPos mid = place.get(place.size() / 2);
        float[] at = p.at(mid, 0.0);
        if (at == null) {
            return;
        }

        String words = under * 2 >= place.size() ? t("ai.world.bridge", "Bridge · {0} blocks", place.size())
                : t("ai.world.places", "Places {0} blocks", place.size());
        HudUx.Font font = HudUx.LIGHT14;
        float w = 20.0F + 15.0F + HudUx.advance(font, words);
        float bx = at[0] - 190.0F;
        float by = at[1] + 34.0F;
        c.rect(bx, by, w, 30.0F, 0xD1242424);
        c.rect(bx + 10.0F, by + 10.5F, 9.0F, 9.0F, AiHudCard.GREEN);
        HudUx.text(font, bx + 25.0F, by + (30.0F - HudUx.height(font)) / 2.0F, words, 0xFFFFFFFF);
    }

    /** "minecraft:deepslate_diamond_ore" → "deepslate diamond". */
    static String oreName(String id) {
        String name = AiKit.itemName(id).toLowerCase(Locale.ROOT);
        return name.endsWith(" ore") ? name.substring(0, name.length() - 4) : name;
    }
}
