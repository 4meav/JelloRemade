package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Ribbon's sky form (round 2 boards {@code r2-f1…f4-flight-*}): Elytra Autopilot's course drawn in the world while it
 * flies. A strip 1.7 blocks wide turned to face you, blue with a glow and pulses, at your body's height (feet + 0.6):
 * <ul>
 *   <li>{@code STRAIGHT}: from you to the cruise height, level towards the destination, then down to the landing spot at
 *   1 in 8 over the last stretch ({@link FlightCardProfile#course}, the card's side view).</li>
 *   <li>{@code SPIRAL} / {@code CIRCLE}: a ring of 32 segments a turn round the centre, anticlockwise as the pilot flies
 *   it: rising 1½ turns to the cruise height, or level at your height; then straight on from where it leaves.</li>
 *   <li>Loaded edge: the strip to {@link #FULL} blocks or the loaded edge, beads every {@link #BEAD_STEP} up to the
 *   edge, nothing past it.</li>
 *   <li>The landing ring on the spot (mint; coral when landing now; dashed while still a guess), or a pin on the target
 *   when no spot is chosen.</li>
 * </ul>
 * It fades out near the crosshair (flying straight on, the course meets it) and within 30 blocks of the camera. The course is worked out once
 * a tick from {@link FlightView}; a frame only moves its start to where you are and runs the pulses. Shown when Jello
 * AI's "Show the path" is on.
 */
final class SkyRibbon {
    static final double HALF_WIDTH = 0.85;
    /** Your body while gliding: the strip runs this far above feet height. */
    static final double BODY = 0.6;
    static final double FULL = 230.0;
    static final double BEAD_STEP = 14.0;
    static final int RING_SEGMENTS = 32;
    static final double SPIRAL_TURNS = 1.5;
    static final double CIRCLE_TURNS = 1.0;
    private static final double LAND_RADIUS = 1.6;
    private static final int BLUE = 0xFF3B99FD;
    private static final int CORE = 0xFFDDEEFF;
    private static final int GOAL = 0xFFB48CFF;
    /** The crosshair fade in pixels of a 1080-high window: gone inside the first, full outside the second. */
    private static final float CROSSHAIR_IN = 16.0F;
    private static final float CROSSHAIR_OUT = 48.0F;
    /**
     * The strip runs through your body, so close by it would fill the view: it fades in from the first distance from the
     * camera and is full from the second.
     */
    private static final double NEAR_IN = 6.0;
    private static final double NEAR_FULL = 30.0;
    private static final double PULSE_PERIOD = 40.0;
    private static final double PULSE_SPEED = 26.0;
    private static final double[] ROWS = {-1.0, -0.55, 0.0, 0.55, 1.0};
    private static final float[] ROW_ALPHA = {0.0F, 0.85F, 1.0F, 0.85F, 0.0F};

    /** A point of the course, feet height, with its distance along the course from you. */
    record Point(double x, double y, double z, double s) {
    }

    /**
     * What one snapshot draws.
     *
     * @param strip    the strip's points, from you to the loaded edge or {@link #FULL}
     * @param beads    the beads past the strip, up to the loaded edge
     * @param edge     where the loaded ground ends on the course, or null when the course ends before it
     * @param pinY     the pin's head when there is no landing spot
     */
    record Plan(List<Point> strip, List<Point> beads, @Nullable Point edge, FlightView.@Nullable Landing landing, int ring,
                double targetX, double targetZ, double pinY, boolean notLoaded) {
    }

    private static @Nullable ElytraAutopilot owner;

    private SkyRibbon() {
    }

    /** Hooks the world pass once; the pass draws while {@code module} flies. */
    static void install(ElytraAutopilot module) {
        if (owner == null) {
            UxRender.onWorldPass(SkyRibbon::drawInWorld);
        }
        owner = module;
    }

    // ---- the course ---------------------------------------------------------------------------------------------------

    /** The plan for {@code v} with you at {@code (px, py, pz)}, or null when nothing flies. */
    static @Nullable Plan plan(FlightView v, double px, double py, double pz) {
        if (!v.flying()) {
            return null;
        }
        List<Point> fine = subdivide(course(v, px, py, pz));
        double loaded = Math.max(0, v.loadedAhead());
        double full = Math.min(FULL, loaded);

        // the strip to the full reach, then beads to the loaded edge (reach: straight-line distance from you)
        List<Point> strip = new ArrayList<>();
        List<Point> beads = new ArrayList<>();
        Point edge = null;
        double nextBead = Double.NaN;
        for (int i = 0; i < fine.size(); i++) {
            Point p = fine.get(i);
            double reach = Math.hypot(p.x() - px, p.z() - pz);
            if (reach <= full) {
                strip.add(p);
                continue;
            }
            Point prev = i > 0 ? fine.get(i - 1) : p;
            double prevReach = Math.hypot(prev.x() - px, prev.z() - pz);
            if (Double.isNaN(nextBead)) {
                Point cut = between(prev, p, prevReach, reach, full);
                if (!strip.isEmpty()) {
                    strip.add(cut);
                }
                nextBead = cut.s() + BEAD_STEP;
            }
            if (reach > loaded) {
                edge = between(prev, p, prevReach, reach, loaded);
                while (nextBead <= edge.s() + 1.0E-6) {
                    beads.add(at(fine, nextBead));
                    nextBead += BEAD_STEP;
                }
                break;
            }
            while (nextBead <= p.s()) {
                beads.add(at(fine, nextBead));
                nextBead += BEAD_STEP;
            }
        }
        if (strip.size() < 2 || strip.getLast().s() - strip.getFirst().s() < 0.5) {
            strip.clear();
        }

        int ring = FlightCardText.landingNow(v) ? FlightCardText.Tone.CORAL.argb : FlightCardText.Tone.MINT.argb;
        double pinY = (FlightView.known(v.cruiseY()) ? v.cruiseY() : py) + 3.0;
        boolean notLoaded = v.note() == FlightView.Note.CHUNKS_NOT_LOADED || v.note() == FlightView.Note.WAITING_FOR_CHUNKS;
        return new Plan(strip, beads, edge, v.landing(), ring, v.targetX(), v.targetZ(), pinY, notLoaded);
    }

    /** The course's corners from you: the ring when circling or spiralling, then the straight part. */
    static List<Point> course(FlightView v, double px, double py, double pz) {
        List<Point> out = new ArrayList<>();
        out.add(new Point(px, py, pz, 0.0));
        FlightView.Landing landing = v.landing();
        double endX = landing != null ? landing.x() + 0.5 : v.course().toX();
        double endZ = landing != null ? landing.z() + 0.5 : v.course().toZ();
        double x = px;
        double y = py;
        double z = pz;
        double s = 0.0;
        FlightView.Phase phase = v.phase();
        FlightView.Course c = v.course();
        if (c.shape() != FlightView.Course.Shape.STRAIGHT && c.radius() > 0.5) {
            boolean spiral = c.shape() == FlightView.Course.Shape.SPIRAL;
            double top = spiral && FlightView.known(v.cruiseY()) ? Math.max(py, v.cruiseY()) : py;
            double a0 = Math.atan2(pz - c.centreZ(), px - c.centreX());
            double sweep = (spiral ? SPIRAL_TURNS : CIRCLE_TURNS) * Math.PI * 2.0;
            double dx = endX - c.centreX();
            double dz = endZ - c.centreZ();
            if (Math.hypot(dx, dz) > c.radius()) {
                // on round to where the anticlockwise orbit's heading points at the destination
                double exit = Math.atan2(-dx, dz);
                double past = (exit - (a0 + sweep)) % (Math.PI * 2.0);
                sweep += past < 0.0 ? past + Math.PI * 2.0 : past;
            }
            int n = Math.max(1, (int) Math.ceil(sweep / (Math.PI * 2.0 / RING_SEGMENTS) - 1.0E-9));
            for (int k = 1; k <= n; k++) {
                double a = a0 + sweep * k / n;
                double nx = c.centreX() + c.radius() * Math.cos(a);
                double nz = c.centreZ() + c.radius() * Math.sin(a);
                double ny = py + (top - py) * k / n;
                s += Math.hypot(nx - x, nz - z);
                out.add(new Point(nx, ny, nz, s));
                x = nx;
                y = ny;
                z = nz;
            }
            if (spiral) {
                phase = FlightView.Phase.CRUISE;
            }
        }
        double length = Math.hypot(endX - x, endZ - z);
        boolean inside = c.shape() != FlightView.Course.Shape.STRAIGHT && Math.hypot(endX - c.centreX(), endZ - c.centreZ()) <= c.radius() + 1.0;
        // circling the destination itself: the ring is the course
        if (length > 0.5 && !inside) {
            double[] heights = FlightCardProfile.course(phase, v.cruiseY(), landing != null ? length : Double.NaN,
                    landing != null ? landing.y() : Double.NaN, y, length);
            for (int i = 2; i + 1 < heights.length; i += 2) {
                double ahead = heights[i];
                if (ahead <= out.get(out.size() - 1).s() - s + 1.0E-6) {
                    continue;
                }
                double t = ahead / length;
                out.add(new Point(x + (endX - x) * t, heights[i + 1], z + (endZ - z) * t, s + ahead));
            }
        }
        return out;
    }

    /** Points close together near you, further apart away from you: about 1.5 blocks at first, at most 10. */
    static List<Point> subdivide(List<Point> corners) {
        List<Point> out = new ArrayList<>();
        if (corners.isEmpty()) {
            return out;
        }
        out.add(corners.get(0));
        for (int i = 1; i < corners.size(); i++) {
            Point a = corners.get(i - 1);
            Point b = corners.get(i);
            double length = b.s() - a.s();
            if (length <= 1.0E-6) {
                continue;
            }
            double at = a.s();
            while (true) {
                double piece = Math.max(1.5, Math.min(10.0, at * 0.06));
                at += piece;
                if (at >= b.s() - 0.25) {
                    break;
                }
                out.add(lerp(a, b, (at - a.s()) / length));
            }
            out.add(b);
        }
        return out;
    }

    /** The point {@code s} along the course. */
    static Point at(List<Point> points, double s) {
        for (int i = 1; i < points.size(); i++) {
            Point b = points.get(i);
            if (b.s() >= s) {
                Point a = points.get(i - 1);
                double length = b.s() - a.s();
                return length <= 1.0E-9 ? b : lerp(a, b, (s - a.s()) / length);
            }
        }
        return points.get(points.size() - 1);
    }

    /** The point between a and b where the reach (straight-line distance from you) is {@code to}. */
    private static Point between(Point a, Point b, double reachA, double reachB, double to) {
        double t = reachB - reachA <= 1.0E-9 ? 1.0 : (to - reachA) / (reachB - reachA);
        return lerp(a, b, Math.max(0.0, Math.min(1.0, t)));
    }

    private static Point lerp(Point a, Point b, double t) {
        return new Point(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t,
                a.s() + (b.s() - a.s()) * t);
    }

    // ---- drawing --------------------------------------------------------------------------------------------------------

    private static boolean shown(@Nullable ElytraAutopilot module) {
        return module != null && module.isEnabled() && module.ribbon() != null && JelloAi.get().settings().showPath();
    }

    /** The world pass: the strip and beads hidden behind the world, the landing ring and pin through it. */
    private static void drawInWorld() {
        ElytraAutopilot module = owner;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !shown(module)) {
            return;
        }
        Plan plan = module.ribbon();
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 me = player.getPosition(partial);
        Vec3 cam = UxRender.camera();
        Window window = mc.getWindow();
        Fade fade = new Fade(SigmaFrame.worldMatrix(new Matrix4f()), window.getWidth(), window.getHeight());
        double time = System.nanoTime() / 1.0E9;
        try (Ui6World w = Ui6World.begin()) {
            w.depth(true);
            if (!plan.strip().isEmpty()) {
                strip(w, plan.strip(), me, cam, fade, time);
            }
            for (Point bead : plan.beads()) {
                bead(w, bead, cam, fade);
            }
            w.depth(false);
            FlightView.Landing landing = plan.landing();
            if (landing != null) {
                ring(w, landing, plan.ring(), cam);
            } else {
                pin(w, plan.targetX(), plan.pinY(), plan.targetZ(), cam);
            }
        }
    }

    /** The strip: five rows across (soft edges, a light core), then the same strip wider, added on as its glow. */
    private static void strip(Ui6World w, List<Point> points, Vec3 me, Vec3 cam, Fade fade, double time) {
        int n = points.size();
        double[] cx = new double[n];
        double[] cy = new double[n];
        double[] cz = new double[n];
        float[] alpha = new float[n];
        for (int i = 0; i < n; i++) {
            Point p = points.get(i);
            // the start follows you between ticks
            double x = i == 0 ? me.x : p.x();
            double y = (i == 0 ? me.y : p.y()) + BODY;
            double z = i == 0 ? me.z : p.z();
            cx[i] = x - cam.x;
            cy[i] = y - cam.y;
            cz[i] = z - cam.z;
            double distance = Math.sqrt(cx[i] * cx[i] + cy[i] * cy[i] + cz[i] * cz[i]);
            double phase = (p.s() - time * PULSE_SPEED) / PULSE_PERIOD;
            double pulse = Math.pow(0.5 + 0.5 * Math.cos(phase * Math.PI * 2.0), 8.0);
            alpha[i] = (float) (smooth(NEAR_IN, NEAR_FULL, distance) * fade.at(cx[i], cy[i], cz[i]) * (0.72 + 0.28 * pulse));
        }

        // across the strip at each point, turned to face you
        double[] sx = new double[n];
        double[] sy = new double[n];
        double[] sz = new double[n];
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 1);
            int b = Math.min(n - 1, i + 1);
            double tx = cx[b] - cx[a];
            double ty = cy[b] - cy[a];
            double tz = cz[b] - cz[a];
            double ax = ty * cz[i] - tz * cy[i];
            double ay = tz * cx[i] - tx * cz[i];
            double az = tx * cy[i] - ty * cx[i];
            double length = Math.sqrt(ax * ax + ay * ay + az * az);
            if (length < 1.0E-6) {
                // looking straight along it: across on the level
                ax = -tz;
                ay = 0.0;
                az = tx;
                length = Math.max(1.0E-6, Math.sqrt(ax * ax + az * az));
            }
            sx[i] = ax / length;
            sy[i] = ay / length;
            sz[i] = az / length;
        }

        for (int lane = 0; lane + 1 < ROWS.length; lane++) {
            w.start(Ui6World.Mode.TRIANGLE_STRIP);
            for (int i = 0; i < n; i++) {
                for (int row = lane; row <= lane + 1; row++) {
                    double k = ROWS[row] * HALF_WIDTH;
                    int color = row == 2 ? CORE : BLUE;
                    w.vertex(cx[i] + sx[i] * k, cy[i] + sy[i] * k, cz[i] + sz[i] * k, UxRender.alpha(color, alpha[i] * ROW_ALPHA[row]));
                }
            }
            w.end();
        }

        w.additive(true);
        for (int side = -1; side <= 1; side += 2) {
            w.start(Ui6World.Mode.TRIANGLE_STRIP);
            for (int i = 0; i < n; i++) {
                double k = side * HALF_WIDTH * 1.9;
                w.vertex(cx[i], cy[i], cz[i], UxRender.alpha(BLUE, alpha[i] * 0.24F));
                w.vertex(cx[i] + sx[i] * k, cy[i] + sy[i] * k, cz[i] + sz[i] * k, UxRender.alpha(BLUE, 0.0F));
            }
            w.end();
        }
        w.additive(false);
    }

    /** A bead: a small round dot facing you, big enough to see far off. */
    private static void bead(Ui6World w, Point p, Vec3 cam, Fade fade) {
        double x = p.x() - cam.x;
        double y = p.y() + BODY - cam.y;
        double z = p.z() - cam.z;
        double distance = Math.sqrt(x * x + y * y + z * z);
        float alpha = (float) (0.85 * fade.at(x, y, z));
        if (alpha < 0.01F) {
            return;
        }
        dot(w, x, y, z, Math.max(0.45, distance * 0.0055), UxRender.alpha(BLUE, alpha), UxRender.alpha(BLUE, alpha * 0.4F));
    }

    /** The landing ring: a glow, a light fill and the ring, dashed while the spot is still a guess. */
    private static void ring(Ui6World w, FlightView.Landing landing, int color, Vec3 cam) {
        double x = landing.x() + 0.5 - cam.x;
        double y = landing.y() + 0.06 - cam.y;
        double z = landing.z() + 0.5 - cam.z;
        w.disc(x, y, z, LAND_RADIUS, UxRender.alpha(color, 0.16F));
        w.additive(true);
        w.lineWidth(10.0F).circle(x, y, z, LAND_RADIUS, UxRender.alpha(color, 0.28F));
        w.additive(false);
        w.lineWidth(3.0F);
        if (!landing.provisional()) {
            w.circle(x, y, z, LAND_RADIUS, color);
            return;
        }
        int segments = 48;
        w.start(Ui6World.Mode.LINES);
        for (int i = 0; i < segments; i += 2) {
            double a = Math.PI * 2.0 * i / segments;
            double b = Math.PI * 2.0 * (i + 1) / segments;
            w.vertex(x + Math.cos(a) * LAND_RADIUS, y, z + Math.sin(a) * LAND_RADIUS, color);
            w.vertex(x + Math.cos(b) * LAND_RADIUS, y, z + Math.sin(b) * LAND_RADIUS, color);
        }
        w.end();
    }

    /** The pin on the target when no landing spot is chosen yet: a head and a line fading down from it. */
    private static void pin(Ui6World w, double tx, double ty, double tz, Vec3 cam) {
        double x = tx - cam.x;
        double y = ty - cam.y;
        double z = tz - cam.z;
        double distance = Math.sqrt(x * x + y * y + z * z);
        w.lineWidth(3.0F);
        w.start(Ui6World.Mode.LINE_STRIP);
        w.vertex(x, y, z, GOAL);
        w.vertex(x, y - 40.0, z, UxRender.alpha(GOAL, 0.0F));
        w.end();
        double size = Math.max(0.7, distance * 0.012);
        dot(w, x, y, z, size, GOAL, UxRender.alpha(GOAL, 0.5F));
        dot(w, x, y, z, size * 0.45, 0xFFFFFFFF, 0xFFFFFFFF);
    }

    /** A disc of {@code radius} facing the camera: {@code centre} colour in the middle, {@code rim} at the edge. */
    private static void dot(Ui6World w, double x, double y, double z, double radius, int centre, int rim) {
        double length = Math.sqrt(x * x + z * z);
        double rx = length < 1.0E-6 ? 1.0 : -z / length;
        double rz = length < 1.0E-6 ? 0.0 : x / length;
        // up, across the view: right × view
        double ux = -rz * y;
        double uy = rz * x - rx * z;
        double uz = rx * y;
        double ul = Math.max(1.0E-6, Math.sqrt(ux * ux + uy * uy + uz * uz));
        ux /= ul;
        uy /= ul;
        uz /= ul;
        int segments = 10;
        w.start(Ui6World.Mode.TRIANGLE_FAN);
        w.vertex(x, y, z, centre);
        for (int i = 0; i <= segments; i++) {
            double a = Math.PI * 2.0 * i / segments;
            double c = Math.cos(a) * radius;
            double s = Math.sin(a) * radius;
            w.vertex(x + rx * c + ux * s, y + uy * s, z + rz * c + uz * s, rim);
        }
        w.end();
    }

    /** Hermite step from 0 at {@code a} to 1 at {@code b}. */
    static double smooth(double a, double b, double v) {
        double t = Math.max(0.0, Math.min(1.0, (v - a) / (b - a)));
        return t * t * (3.0 - 2.0 * t);
    }

    /** The crosshair fade: projects a camera-relative point and dims it near the middle of the window. */
    private static final class Fade {
        private final Matrix4f matrix;
        private final float width;
        private final float height;
        private final float px;
        private final Vector4f clip = new Vector4f();

        Fade(Matrix4f matrix, int width, int height) {
            this.matrix = matrix;
            this.width = width;
            this.height = height;
            this.px = height / 1080.0F;
        }

        double at(double x, double y, double z) {
            this.clip.set((float) x, (float) y, (float) z, 1.0F);
            this.matrix.transform(this.clip);
            if (this.clip.w < 0.05F) {
                return 1.0;
            }
            float sx = (this.clip.x / this.clip.w * 0.5F) * this.width;
            float sy = (this.clip.y / this.clip.w * 0.5F) * this.height;
            double off = Math.sqrt(sx * sx + sy * sy) / this.px;
            return smooth(CROSSHAIR_IN, CROSSHAIR_OUT, off);
        }
    }

    // ---- labels -----------------------------------------------------------------------------------------------------

    /** On the HUD layer: "Not loaded past here" at the loaded edge, "Finding a spot" by a guessed landing spot. */
    static void labels() {
        ElytraAutopilot module = owner;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || HudState.isHudHidden() || !shown(module)) {
            return;
        }
        Plan plan = module.ribbon();
        Point edge = plan.edge();
        FlightView.Landing landing = plan.landing();
        boolean guess = landing != null && landing.provisional();
        if (!(plan.notLoaded() && edge != null) && !guess) {
            return;
        }
        Projector projector = new Projector(mc);
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            if (plan.notLoaded() && edge != null) {
                tag(c, projector.at(edge.x(), edge.y() + BODY + 1.5, edge.z()), FlightCardText.Tone.AMBER.argb,
                        JelloText.t("elytra.ribbon.notLoaded", "Not loaded past here"));
            }
            if (guess) {
                tag(c, projector.at(landing.x() + 0.5, landing.y() + 2.5, landing.z() + 0.5), plan.ring(),
                        JelloText.t("elytra.ribbon.finding", "Finding a spot"));
            }
        });
    }

    /** A Jello 5 tag centred above {@code at}: the dark box, a dot in {@code color}, the words. */
    private static void tag(Ui6Canvas c, float @Nullable [] at, int color, String words) {
        if (at == null) {
            return;
        }
        HudUx.Font font = HudUx.LIGHT14;
        float w = 35.0F + HudUx.advance(font, words);
        float x = at[0] - w / 2.0F;
        float y = at[1] - 30.0F;
        c.rect(x, y, w, 30.0F, 0xD1242424);
        c.rect(x + 10.0F, y + 10.5F, 9.0F, 9.0F, color);
        HudUx.text(font, x + 25.0F, y + (30.0F - HudUx.height(font)) / 2.0F, words, 0xFFFFFFFF);
    }

    /** World points to the HUD's units with this frame's camera, as {@code WorldLabels} projects them. */
    private static final class Projector {
        private final Matrix4f matrix;
        private final Vec3 eye;
        private final float width;
        private final float height;
        private final Vector4f clip = new Vector4f();

        Projector(Minecraft mc) {
            Camera camera = mc.gameRenderer.mainCamera();
            Matrix4f view = camera.getViewRotationMatrix(new Matrix4f());
            Matrix4f projection = camera.getViewRotationProjectionMatrix(new Matrix4f()).mul(new Matrix4f(view).invert());
            this.matrix = projection.mul(view);
            this.eye = camera.position();
            float unit = SigmaFrame.scaleFactor;
            this.width = mc.getWindow().getWidth() / unit;
            this.height = mc.getWindow().getHeight() / unit;
        }

        float @Nullable [] at(double x, double y, double z) {
            this.clip.set((float) (x - this.eye.x), (float) (y - this.eye.y), (float) (z - this.eye.z), 1.0F);
            this.matrix.transform(this.clip);
            if (this.clip.w < 0.05F) {
                return null;
            }
            return new float[]{(this.clip.x / this.clip.w * 0.5F + 0.5F) * this.width, (0.5F - this.clip.y / this.clip.w * 0.5F) * this.height};
        }
    }
}
