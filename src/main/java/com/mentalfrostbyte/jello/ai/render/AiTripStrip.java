package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.atlas.hud.CompassMarks;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.impl.gui.jello.Compass;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.compat.MthCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * Jello AI's Trip strip (round 2 board {@code r2-t1}), an option off by default (Settings › Look and path › On screen ›
 * Trip strip): the trip under Jello's Compass. HUD only; the world keeps drawing the Path look.
 *
 * <ul>
 *   <li><b>Marks row</b> (the Compass's own, {@link CompassMarks}): the goal and, walking, the next turn, placed first.</li>
 *   <li><b>Timeline</b> (106 below the compass's label top, 600 wide, the compass's fade): a window on the trip around
 *   you, as the compass is a window on the bearings around your heading. You at the centre, behind on the left, ahead on
 *   the right, 4 units a second (75 s each way), a tick every 15 s. Walking: the parts (walk white; bridge, break, swim,
 *   climb in light tints), a glyph under each job, the ground's height above. Flying: flown and ahead, the landing
 *   ring, rough rocket marks, the ground. The goal's flag once it is within 75 s.</li>
 *   <li><b>Line</b> (147 below): place, distance, arrival, state and the next move; flying, the flight's.</li>
 * </ul>
 * Units are the Compass's (Sigma units). With the Compass module off, the strip draws the compass itself while a trip
 * runs ({@link Compass#paint()}), so there is never a second one. Jello Legit: the timeline all white. Jobs without a
 * route (mining, follow, explore): the compass, a goal mark if there is one, and the line; no timeline.
 */
public final class AiTripStrip {
    private static final float HALF = 300.0F;
    private static final float PER_SECOND = 4.0F;
    private static final float WINDOW = HALF / PER_SECOND;
    /** The bar's top under the compass's top: the board's place, just under the marks' distances. */
    private static final float TIMELINE = 124.0F;
    private static final float LINE = 147.0F;
    private static final float BAR = 3.0F;
    /** Walking speed (blocks a second) for a route without the engine's times. */
    private static final double WALK = 4.317;
    private static final int SHADOW = 0x66000000;
    private static final int BEHIND = 0x59FFFFFF;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BRIDGE = 0xFFA6E096;
    private static final int BREAK = 0xFFFF9696;
    private static final int SWIM = 0xFFFFCB96;
    private static final int CLIMB = 0xFFD2BEFF;
    private static final int SKY = 0xFF9CCBFF;
    private static final int LANDING = 0xFFA6E096;
    private static final int ROCKET = 0xD9FFC98A;
    private static final int GROUND = 0xBFFFFFFF;
    /** Points of the ground line, every {@link #SAMPLE} seconds across the window. */
    private static final float SAMPLE = 2.5F;
    private static final int SAMPLES = (int) (2 * WINDOW / SAMPLE) + 1;

    /** The walked route's seconds at each node, for {@link #timedView}. */
    private static double[] secs = new double[0];
    private static @Nullable RouteView timedView;
    /** The ground under a flight, a sample every half second: seconds since the flight began, and height. */
    private static final float[] flownAt = new float[160];
    private static final int[] flownY = new int[160];
    private static int flown;
    private static long flightStart;
    private static final float[] groundX = new float[SAMPLES];
    private static final float[] groundY = new float[SAMPLES];
    /** The line, kept until something in it changes. */
    private static long lineKey = Long.MIN_VALUE;
    private static String[] line = new String[0];
    private static boolean[] lineStrong = new boolean[0];

    private AiTripStrip() {
    }

    /** True while the switch is on and a trip runs: a Jello AI job, or an elytra flight. */
    public static boolean shows() {
        if (!AiLookPrefs.tripStrip()) {
            return false;
        }

        if (ElytraFlight.get().view().flying()) {
            return true;
        }

        return switch (JelloAi.get().status().phase()) {
            case PLANNING, RUNNING, PAUSED, SAFETY_STOP, STUCK, GUIDING -> true;
            default -> false;
        };
    }

    /** Once a tick: the ground under a flight, for the timeline's flown part. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        FlightView v = ElytraFlight.get().view();
        if (!v.flying() || mc.player == null || mc.level == null) {
            flightStart = 0L;
            flown = 0;
            return;
        }

        long now = System.currentTimeMillis();
        if (flightStart == 0L) {
            flightStart = now;
        }

        float at = (now - flightStart) / 1000.0F;
        if (flown > 0 && at - flownAt[(flown - 1) % flownAt.length] < 0.5F) {
            return;
        }

        int y = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, mc.player.getBlockX(), mc.player.getBlockZ());
        flownAt[flown % flownAt.length] = at;
        flownY[flown % flownAt.length] = y;
        flown++;
    }

    /** With the Compass module off, the strip draws the compass itself while a trip runs (from the HUD pass). */
    static void withoutCompass() {
        if (!shows()) {
            return;
        }

        ModuleManager modules = Client.getInstance().moduleManager;
        Compass compass = modules == null ? null : modules.getModuleByClass(Compass.class);
        if (compass != null && !compass.isEnabled()) {
            compass.paint();
        }
    }

    // ------------------------------------------------------------------------------------------------ marks

    /** The trip's goal and next turn for the compass's marks row, or null. */
    public static CompassMarks.@Nullable TripMarks marks() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return null;
        }

        FlightView v = ElytraFlight.get().view();
        if (v.flying()) {
            return new CompassMarks.TripMarks(v.targetX(), v.targetZ(), metres(shownDistance(v, player)), null, 0.0, 0.0, "");
        }

        JelloAi ai = JelloAi.get();
        RouteView view = ai.route();
        BlockPos goal = view.goal() != null ? view.goal() : view.path().isEmpty() ? null : view.path().getLast();
        if (goal == null) {
            return null;
        }

        String left = metres(walkLeft(ai.status(), view, player));
        if (view.path().size() < 2) {
            return new CompassMarks.TripMarks(goal.getX() + 0.5, goal.getZ() + 0.5, left, null, 0.0, 0.0, "");
        }

        AiRoute route = AiRoute.of(view);
        int index = index(view);
        AiRoute.Move turn = AiWaymarks.nextTurn(route, index);
        double to = turn == null ? -1 : route.along(turn.node()) - AiWorld.progress(route, index, player.position(), false);
        if (turn == null || to < 0) {
            return new CompassMarks.TripMarks(goal.getX() + 0.5, goal.getZ() + 0.5, left, null, 0.0, 0.0, "");
        }

        AiIcon glyph = turn.icon();
        return new CompassMarks.TripMarks(goal.getX() + 0.5, goal.getZ() + 0.5, left, glyph::drawCentered, route.x(turn.node()),
                route.z(turn.node()), metres(to));
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** Draws the timeline and the line under a compass centred on {@code centre} whose labels start at {@code top}. */
    public static void draw(Ui6Canvas c, float centre, float top) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }

        FlightView v = ElytraFlight.get().view();
        if (v.flying()) {
            flight(c, v, player, centre, top + TIMELINE);
            flightLine(v, player);
            text(c, centre, top + LINE);
            return;
        }

        JelloAi ai = JelloAi.get();
        AiStatus s = ai.status();
        RouteView view = ai.route();
        if (view.path().size() >= 2) {
            walk(c, view, player, ai.legit(), centre, top + TIMELINE);
        }

        walkLine(s, view, player);
        text(c, centre, top + LINE);
    }

    /** The walking timeline: parts, job glyphs, ticks, the ground's height, the goal's flag and you. */
    private static void walk(Ui6Canvas c, RouteView view, LocalPlayer player, boolean legit, float centre, float y) {
        AiRoute route = AiRoute.of(view);
        time(route);
        int index = index(view);
        double now = secondsAt(route, AiWorld.progress(route, index, player.position(), false));
        double end = secs[route.n - 1];
        float x0 = (float) ((0.0 - now) * PER_SECOND);
        float x1 = (float) ((end - now) * PER_SECOND);
        bar(c, centre, y, x0, Math.min(0.0F, x1), BEHIND);
        bar(c, centre, y, Math.max(0.0F, x0), x1, WHITE);
        for (AiRoute.Move m : route.moves) {
            if (!m.kind().work()) {
                continue;
            }

            float a = (float) ((secs[m.node()] - now) * PER_SECOND);
            float b = (float) ((secs[Math.min(route.n - 1, m.end())] - now) * PER_SECOND);
            if (!legit) {
                bar(c, centre, y, Math.max(0.0F, a), b, tint(m.kind()));
            }

            float mid = (Math.max(0.0F, a) + b) / 2.0F;
            if (b > 0.0F && Math.abs(mid) < HALF - 10.0F) {
                glyph(c, m.icon(), centre + mid, y + BAR + 10.0F, 13.0F, fade(mid));
            }
        }

        ticks(c, centre, y);
        // the ground's height along the route, above the bar
        int count = 0;
        for (int i = 0; i < SAMPLES; i++) {
            double at = now - WINDOW + i * SAMPLE;
            if (at < 0.0 || at > end) {
                continue;
            }

            groundX[count] = (float) ((at - now) * PER_SECOND);
            groundY[count] = (float) heightAt(route, at);
            count++;
        }

        ground(c, centre, y, count);
        if (x1 < HALF - 8.0F) {
            glyph(c, AiIcon.FLAG, centre + x1 + 3.0F, y - 8.0F, 12.0F, fade(x1));
        }

        you(c, centre, y);
    }

    /** The flying timeline: flown, ahead to the landing ring, rough rocket marks, the ground, you. */
    private static void flight(Ui6Canvas c, FlightView v, LocalPlayer player, float centre, float y) {
        float elapsed = flightStart == 0L ? 0.0F : (System.currentTimeMillis() - flightStart) / 1000.0F;
        float eta = Math.max(0, v.etaSeconds());
        float landing = eta * PER_SECOND;
        bar(c, centre, y, -Math.min(elapsed, WINDOW) * PER_SECOND, 0.0F, BEHIND);
        bar(c, centre, y, 0.0F, landing, SKY);
        double speed = eta > 0.0F ? Math.max(1.0, shownDistance(v, player) / eta) : 30.0;
        for (FlightView.RoughRocketPoint p : v.roughRocketPoints()) {
            float x = (float) (p.along() / speed * PER_SECOND);
            if (x > HALF - 9.0F) {
                break;
            }

            c.push();
            c.opacity(fade(x));
            c.glow(centre + x - 9.0F, y - 2.5F, 18.0F, 8.0F, 4.0F, 5.0F, ROCKET);
            c.pop();
        }

        ticks(c, centre, y);
        // the ground: flown over behind (kept from earlier samples), the profile ahead
        int count = 0;
        FlightView.Profile profile = v.profile();
        for (int i = 0; i < SAMPLES; i++) {
            float dt = -WINDOW + i * SAMPLE;
            int ground = FlightView.UNKNOWN;
            if (dt < 0.0F) {
                ground = flownAt(elapsed + dt);
            } else if (profile.step() > 0 && !profile.ground().isEmpty()) {
                int column = (int) Math.round(dt * speed / profile.step());
                if (column < profile.ground().size()) {
                    ground = profile.ground().get(column);
                }
            }

            if (dt * PER_SECOND > landing || !FlightView.known(ground)) {
                continue;
            }

            groundX[count] = dt * PER_SECOND;
            groundY[count] = ground;
            count++;
        }

        ground(c, centre, y, count);
        if (landing < HALF - 6.0F) {
            c.push();
            c.opacity(fade(landing));
            c.ring(centre + landing, y + BAR / 2.0F + 1.0F, 5.0F, 1.6F, SHADOW);
            c.ring(centre + landing, y + BAR / 2.0F, 5.0F, 1.6F, landingNow(v) ? BREAK : LANDING);
            c.pop();
        }

        you(c, centre, y);
    }

    /** A piece of the bar from {@code from} to {@code to} (units from the centre), cut to the window and faded by slices. */
    private static void bar(Ui6Canvas c, float centre, float y, float from, float to, int color) {
        float a = Math.max(-HALF, from);
        float b = Math.min(HALF, to);
        float step = 12.0F;
        for (float x = a; x < b; x += step) {
            float w = Math.min(step, b - x);
            float k = fade(x + w / 2.0F);
            if (k <= 0.02F) {
                continue;
            }

            c.rect(centre + x, y + 1.0F, w, BAR, HudLook.alpha(SHADOW, k * 0.4F));
            c.rect(centre + x, y, w, BAR, HudLook.alpha(color, k * ((color >>> 24) / 255.0F)));
        }
    }

    /** A 1 × 3 tick every 15 s, under the bar. */
    private static void ticks(Ui6Canvas c, float centre, float y) {
        for (int k = -5; k <= 5; k++) {
            if (k == 0) {
                continue;
            }

            float x = k * 15.0F * PER_SECOND;
            float f = fade(x);
            c.rect(centre + x - 0.5F, y + BAR + 2.0F, 1.0F, 3.0F, HudLook.alpha(WHITE, f * 0.6F));
        }
    }

    /** The ground line over the bar: {@code count} points in {@link #groundX}/{@link #groundY}, scaled to 10 units. */
    private static void ground(Ui6Canvas c, float centre, float y, int count) {
        if (count < 2) {
            return;
        }

        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            min = Math.min(min, groundY[i]);
            max = Math.max(max, groundY[i]);
        }

        float span = Math.max(8.0F, max - min);
        float mid = (min + max) / 2.0F;
        float base = y - 2.0F;
        for (int i = 1; i < count; i++) {
            float ax = groundX[i - 1];
            float bx = groundX[i];
            if (bx - ax > SAMPLE * PER_SECOND * 1.5F) {
                continue;
            }

            float ay = base - ((groundY[i - 1] - mid) / span + 0.5F) * 10.0F;
            float by = base - ((groundY[i] - mid) / span + 0.5F) * 10.0F;
            float k = fade((ax + bx) / 2.0F);
            c.line(centre + ax, ay + 1.0F, centre + bx, by + 1.0F, 1.2F, HudLook.alpha(SHADOW, k * 0.5F));
            c.line(centre + ax, ay, centre + bx, by, 1.2F, HudLook.alpha(GROUND, k * 0.75F));
        }
    }

    private static void you(Ui6Canvas c, float centre, float y) {
        c.circle(centre, y + BAR / 2.0F + 1.0F, 4.0F, SHADOW);
        c.circle(centre, y + BAR / 2.0F, 4.0F, WHITE);
    }

    private static void glyph(Ui6Canvas c, AiIcon icon, float x, float y, float size, float alpha) {
        if (alpha <= 0.05F) {
            return;
        }

        c.push();
        c.opacity(alpha);
        icon.drawCentered(c, x, y + 1.0F, size, SHADOW);
        icon.drawCentered(c, x, y, size, WHITE);
        c.pop();
    }

    /** The labels' fade on the compass: full in the middle, gone at the ends. */
    private static float fade(float off) {
        float in = MthCompat.clamp((off + 332.0F) / 300.0F, 0.0F, 1.0F);
        float out = MthCompat.clamp((343.0F - off) / 300.0F, 0.0F, 1.0F);
        return Math.min(in, out);
    }

    private static int tint(AiRoute.Kind kind) {
        return switch (kind) {
            case BRIDGE -> BRIDGE;
            case BREAK -> BREAK;
            case SWIM -> SWIM;
            default -> CLIMB;
        };
    }

    // ------------------------------------------------------------------------------------------------ the line

    /** The line, centred: its pieces alternate light and medium, each with the marks' shadow. */
    private static void text(Ui6Canvas c, float centre, float y) {
        if (line.length == 0) {
            return;
        }

        float size = 18.0F;
        float total = 0.0F;
        for (int i = 0; i < line.length; i++) {
            total += font(i).width(line[i], size);
        }

        float x = centre - total / 2.0F;
        for (int i = 0; i < line.length; i++) {
            Ui6Font f = font(i);
            c.text(f, line[i], x, y + 1.0F, size, SHADOW);
            c.text(f, line[i], x, y, size, 0xE6FFFFFF);
            x += f.width(line[i], size);
        }
    }

    private static Ui6Font font(int i) {
        return lineStrong[i] ? HudLook.strong() : HudLook.text();
    }

    /** "Village 412 m · arrive in 2:05 · Walking · Bear left in 19 m"; rebuilt only when a figure in it changes. */
    private static void walkLine(AiStatus s, RouteView view, LocalPlayer player) {
        double left = walkLeft(s, view, player);
        double eta = s.etaTicks() >= 0 ? s.etaTicks() : view.etaTicks();
        AiRoute.Move turn = null;
        double to = -1;
        if (view.path().size() >= 2) {
            AiRoute route = AiRoute.of(view);
            int index = index(view);
            turn = AiWaymarks.nextTurn(route, index);
            to = turn == null ? -1 : route.along(turn.node()) - AiWorld.progress(route, index, player.position(), false);
        }

        long key = s.jobId() * 31L + s.phase().ordinal();
        key = key * 31L + Math.round(left);
        key = key * 31L + Math.round(eta / 20.0);
        key = key * 31L + (turn == null ? -1 : turn.number());
        key = key * 31L + Math.round(to);
        if (key == lineKey) {
            return;
        }

        lineKey = key;
        JobSpec job = s.job();
        String place = job == null ? "" : place(job);
        String phase = AiWords.phase(s);
        if (view.path().size() < 2 && !(job instanceof JobSpec.GoTo)) {
            // a job without a route: what it is and what it is doing
            set(new String[]{place, " · " + phase}, new boolean[]{true, false});
            return;
        }

        StringBuilder mid = new StringBuilder(" ");
        if (left >= 0) {
            mid.append(metres(left)).append(" · ");
        }

        if (eta > 0) {
            mid.append(t("ai.trip.arrive", "arrive in {0}", AiWords.clock(Math.round(eta * 50.0)))).append(" · ");
        }

        mid.append(phase);
        if (turn != null && to >= 0) {
            set(new String[]{place, mid + " · ", turn.words(), " " + t("ai.trip.in", "in {0}", metres(to))},
                    new boolean[]{true, false, true, false});
        } else {
            set(new String[]{place, mid.toString()}, new boolean[]{true, false});
        }
    }

    /** "Home 1,240 m · 0:41 · Cruising · Y 186, 52 over the highest ground"; the note instead when there is one. */
    private static void flightLine(FlightView v, LocalPlayer player) {
        double left = shownDistance(v, player);
        long key = -7L * 31L + v.phase().ordinal();
        key = key * 31L + v.note().ordinal();
        key = key * 31L + Math.round(left);
        key = key * 31L + v.etaSeconds();
        key = key * 31L + v.cruiseY();
        key = key * 31L + v.highestAhead();
        if (key == lineKey) {
            return;
        }

        lineKey = key;
        String mid = " " + metres(left) + " · " + AiWords.clock(v.etaSeconds() * 1000L) + " · ";
        String tail;
        if (v.note() != FlightView.Note.NONE && !landingNow(v)) {
            tail = " · " + noteWords(v);
        } else if (v.note() == FlightView.Note.STOPPED) { // stopped mid-air: down on dry land first, then it lets go
            tail = " · " + t("ai.trip.stopped", "you stopped the flight");
        } else if (v.phase() == FlightView.Phase.CRUISE && FlightView.known(v.cruiseY())) {
            tail = FlightView.known(v.highestAhead())
                    ? " · " + t("ai.trip.cruise", "Y {0}, {1} over the highest ground", v.cruiseY(), v.cruiseY() - v.highestAhead())
                    : " · " + t("ai.trip.cruise_y", "Y {0}", v.cruiseY());
        } else {
            tail = " · " + t("ai.trip.y", "Y {0}", Math.round(player.getY()));
        }

        set(new String[]{v.label(), mid, stateWord(v), tail}, new boolean[]{true, false, true, false});
    }

    private static void set(String[] pieces, boolean[] strong) {
        line = pieces;
        lineStrong = strong;
    }

    /** The place a job goes: a Go to's choice, else the job's name. */
    private static String place(JobSpec job) {
        return switch (job) {
            case JobSpec.GoTo g -> g.label();
            case JobSpec.GoToBlock g -> g.label();
            case JobSpec.Fly f -> f.label();
            default -> AiWords.jobName(job);
        };
    }

    /** The flight's state word, as its card says it. */
    private static String stateWord(FlightView v) {
        if (landingNow(v)) {
            return JelloText.t("elytra.card.landingNow", "Landing now");
        }

        return switch (v.phase()) {
            case TAKE_OFF, CLIMB -> JelloText.t("elytra.card.climbing", "Climbing");
            case HOLD -> JelloText.t("elytra.card.holding", "Holding");
            case DESCEND, LAND -> JelloText.t("elytra.card.landing", "Landing");
            default -> JelloText.t("elytra.card.cruising", "Cruising");
        };
    }

    private static String noteWords(FlightView v) {
        return switch (v.note()) {
            case CHUNKS_NOT_LOADED -> JelloText.t("elytra.card.status.chunks", "Chunks ahead not loaded · slowing down");
            case WAITING_FOR_CHUNKS -> JelloText.t("elytra.card.status.waiting", "Waiting for chunks");
            case PULLING_UP -> JelloText.t("elytra.card.status.pullUp", "Pulling up");
            case CLIMBING -> JelloText.t("elytra.card.status.spiral", "Spiralling up beside the cliff");
            case OUT_OF_ROCKETS -> JelloText.t("elytra.card.status.rockets", "No spare rockets · gliding only");
            case FINDING_SPOT -> JelloText.t("elytra.card.status.finding", "Finding a landing spot");
            case NO_GOOD_SPOT -> JelloText.t("elytra.card.status.wider", "Looking wider for a flat spot");
            default -> "";
        };
    }

    // ------------------------------------------------------------------------------------------------ figures

    /** "1,240 m", as the board writes the trip's distances. */
    private static String metres(double blocks) {
        return blocks < 0 ? "–" : AiWords.num(Math.round(blocks)) + " m";
    }

    private static boolean landingNow(FlightView v) {
        return v.note() == FlightView.Note.ELYTRA_LOW || v.note() == FlightView.Note.NO_PROGRESS
                || v.note() == FlightView.Note.LANDING_SHORT || v.note() == FlightView.Note.STOPPED;
    }

    /** To where it lands; while landing now, to the target (the trip cut short), as the flight card shows it. */
    private static double shownDistance(FlightView v, LocalPlayer player) {
        return landingNow(v) ? Math.hypot(v.targetX() - player.getX(), v.targetZ() - player.getZ()) : v.distanceLeft();
    }

    private static double walkLeft(AiStatus s, RouteView view, LocalPlayer player) {
        if (s.distanceLeft() >= 0) {
            return s.distanceLeft();
        }

        BlockPos goal = view.goal();
        return goal == null ? -1 : Math.hypot(goal.getX() + 0.5 - player.getX(), goal.getZ() + 0.5 - player.getZ());
    }

    private static int index(RouteView view) {
        return Math.max(0, Math.min(view.index(), view.path().size() - 1));
    }

    /** Seconds at each node of {@code route}: the engine's times when the route carries them, else at walking speed. */
    private static void time(AiRoute route) {
        if (timedView == route.view && secs.length == route.n) {
            return;
        }

        RouteDetail d = route.view.detail();
        boolean timed = d.size() == route.n && d.totalTicks() > 0.0F;
        secs = new double[route.n];
        for (int i = 0; i < route.n; i++) {
            secs[i] = timed ? d.ticksAt(i) / 20.0 : route.along(i) / WALK;
        }

        timedView = route.view;
    }

    /** Seconds from the route's start to {@code along} blocks along it. */
    private static double secondsAt(AiRoute route, double along) {
        int lo = 0;
        int hi = route.n - 1;
        if (along <= 0.0) {
            return 0.0;
        }

        if (along >= route.along(hi)) {
            return secs[hi];
        }

        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (route.along(mid) <= along) {
                lo = mid;
            } else {
                hi = mid;
            }
        }

        double a = route.along(lo);
        double b = route.along(hi);
        double k = b > a ? (along - a) / (b - a) : 0.0;
        return secs[lo] + (secs[hi] - secs[lo]) * k;
    }

    /** The path's height at {@code seconds} into the route. */
    private static double heightAt(AiRoute route, double seconds) {
        int lo = 0;
        int hi = route.n - 1;
        if (seconds <= secs[0]) {
            return route.y[0];
        }

        if (seconds >= secs[hi]) {
            return route.y[hi];
        }

        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (secs[mid] <= seconds) {
                lo = mid;
            } else {
                hi = mid;
            }
        }

        double k = secs[hi] > secs[lo] ? (seconds - secs[lo]) / (secs[hi] - secs[lo]) : 0.0;
        return route.y[lo] + (route.y[hi] - route.y[lo]) * k;
    }

    /** The ground flown over {@code at} seconds into the flight, or {@link FlightView#UNKNOWN}. */
    private static int flownAt(float at) {
        int size = Math.min(flown, flownAt.length);
        int best = -1;
        float bestGap = 0.75F;
        for (int i = 0; i < size; i++) {
            float gap = Math.abs(flownAt[i] - at);
            if (gap < bestGap) {
                bestGap = gap;
                best = i;
            }
        }

        return best < 0 ? FlightView.UNKNOWN : flownY[best];
    }
}
