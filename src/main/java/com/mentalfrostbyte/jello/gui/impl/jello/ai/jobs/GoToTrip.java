package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.render.AiRoute;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Go to's trip card (round 2 boards {@code r2-g1}, {@code r2-g3} and {@code r2-g4}): the facts, the trip timeline
 * (walk, bridge, break and swim in order, widths by time), the height profile, the options and the buttons; one look
 * per state of the plan, and Fly there's card from the autopilot's estimate.
 */
final class GoToTrip {
    static final float W = 500.0F;
    private static final float PAD = 20.0F;
    static final int WALK = 0xFF3B99FD;
    static final int MINT = 0xFF72C95C;
    static final int CORAL = 0xFFFF5D5D;
    static final int AMBER = 0xFFFFAA55;
    static final int VIOLET = 0xFFA889F5;

    /** A stretch of the timeline: what happens there and its share of the trip. */
    record Seg(int color, double weight) {
    }

    /** A legend entry: its words in its colour. */
    record Key(String words, int color) {
    }

    /** What the card's buttons asked for this frame. */
    enum Act { NONE, GO, QUEUE, PREVIEW, REPLACE, NEAREST, ALLOW_DIGGING, GUIDE, FLY }

    private GoToTrip() {
    }

    // ------------------------------------------------------------------------------------------------ the parts

    /**
     * The timeline: from the engine's parts and time per node when the route has them, else from the moves worked out
     * of the path, by distance. Neighbours of one kind merge.
     */
    static List<Seg> segments(RouteView r) {
        List<Seg> out = new ArrayList<>();
        RouteDetail d = r.detail();
        if (!d.isEmpty() && d.size() == r.path().size()) {
            for (RouteDetail.Part part : d.parts()) {
                add(out, color(part.move()), Math.max(1.0E-3, d.ticksBetween(part.from(), part.to())));
            }

            return out;
        }

        if (r.path().size() < 2) {
            return out;
        }

        AiRoute route = AiRoute.of(r);
        double at = 0.0;
        for (AiRoute.Move m : route.moves) {
            if (m.kind() == AiRoute.Kind.HILL) {
                continue;
            }

            double from = route.along(m.node());
            double to = route.along(Math.max(m.node(), m.end()));
            if (from > at) {
                add(out, WALK, from - at);
            }

            add(out, AiRoute.color(m.kind()), Math.max(1.0, to - from));
            at = Math.max(at, to);
        }

        if (route.length() > at) {
            add(out, WALK, route.length() - at);
        }

        return out;
    }

    private static void add(List<Seg> out, int color, double weight) {
        if (!out.isEmpty() && out.getLast().color() == color) {
            out.set(out.size() - 1, new Seg(color, out.getLast().weight() + weight));
        } else {
            out.add(new Seg(color, weight));
        }
    }

    static int color(RouteDetail.Move move) {
        return switch (move) {
            case PLACE -> MINT;
            case DIG -> CORAL;
            case SWIM, BOAT -> AMBER;
            case CLIMB -> VIOLET;
            case WALK, JUMP, FALL, DOOR -> WALK;
        };
    }

    /** Metres of the route swum ({@code SWIM}) or rowed ({@code BOAT}). */
    static int metres(RouteView r, RouteDetail.Move how) {
        RouteDetail d = r.detail();
        List<BlockPos> path = r.path();
        double total = 0.0;
        if (!d.isEmpty() && d.size() == path.size()) {
            for (RouteDetail.Part part : d.parts()) {
                if (part.move() == how) {
                    for (int i = part.from() + 1; i <= part.to(); i++) {
                        total += Math.sqrt(path.get(i).distSqr(path.get(i - 1)));
                    }
                }
            }
        } else if (path.size() > 1) {
            AiRoute route = AiRoute.of(r);
            for (AiRoute.Move m : route.moves) {
                if (m.kind() == (how == RouteDetail.Move.BOAT ? AiRoute.Kind.BOAT : AiRoute.Kind.SWIM)) {
                    total += route.along(m.end()) - route.along(m.node());
                }
            }
        }

        return (int) Math.round(total);
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** The card's frosted panel. */
    static void panel(Ui6Context ui, float x, float y, float w, float h) {
        Ui6Canvas c = ui.canvas();
        float r = AiLook.six() ? 18.0F : 6.0F;
        c.shadow(x, y, w, h, r, AiLook.cardShadow());
        c.roundRect(x, y, w, h, r, AiLook.six() ? 0xF0F7F8FA : 0xF5F4F5F6);
    }

    /** The name line: a dot in the place's colour, the name big, {@code meta} small after it. Returns the next top. */
    static float title(Ui6Context ui, float x, float y, int color, String name, String meta) {
        ui.canvas().circle(x + 6.0F, y + 15.0F, 6.0F, color);
        float nw = AiKit.textFit(ui, AiLook.ui(), name, x + 22.0F, y, 24.0F, AiLook.ink(), 240.0F);
        AiKit.textFit(ui, AiLook.ui(), meta, x + 36.0F + nw, y + 8.0F, 13.0F, AiLook.muted(), W - 2.0F * PAD - 50.0F - nw);
        return y + 42.0F;
    }

    /** A row of facts, each a value over a label: {value, label, color or null}. Returns the next top. */
    static float facts(Ui6Context ui, float x, float y, String[][] facts, int[] colors) {
        float fx = x;
        for (int i = 0; i < facts.length; i++) {
            float vw = AiKit.text(ui, AiLook.ui(), facts[i][0], fx, y, 21.0F, colors[i] == 0 ? AiLook.ink() : colors[i]);
            float lw = ui.textWidth(AiLook.ui(), facts[i][1], 13.0F);
            AiKit.text(ui, AiLook.ui(), facts[i][1], fx, y + 26.0F, 13.0F, AiLook.muted());
            fx += Math.max(vw, lw) + 26.0F;
        }

        return y + 52.0F;
    }

    /** The trip timeline: the parts in order, widths by time, small gaps between. */
    static void timeline(Ui6Context ui, float x, float y, float w, List<Seg> segs) {
        Ui6Canvas c = ui.canvas();
        double total = 0.0;
        for (Seg s : segs) {
            total += s.weight();
        }

        if (total <= 0.0) {
            c.roundRect(x, y, w, 5.0F, 2.5F, AiLook.track());
            return;
        }

        float gap = 3.0F;
        float usable = w - gap * (segs.size() - 1);
        float at = x;
        for (Seg s : segs) {
            float sw = Math.max(4.0F, (float) (usable * s.weight() / total));
            c.roundRect(at, y, Math.min(sw, x + w - at), 5.0F, 2.5F, s.color());
            at += sw + gap;
            if (at >= x + w) {
                break;
            }
        }
    }

    /** The height profile from the path's Y: a line over a soft fill. */
    static void profile(Ui6Context ui, float x, float y, float w, float h, List<BlockPos> path) {
        if (path.size() < 2) {
            return;
        }

        int n = Math.min(120, path.size());
        float[] ys = new float[n];
        float lo = Float.MAX_VALUE;
        float hi = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            ys[i] = path.get(Math.round(i * (path.size() - 1) / (float) (n - 1))).getY();
            lo = Math.min(lo, ys[i]);
            hi = Math.max(hi, ys[i]);
        }

        float span = Math.max(12.0F, hi - lo);
        float mid = (lo + hi) / 2.0F;
        Ui6Canvas c = ui.canvas();
        float[] line = new float[n * 2];
        for (int i = 0; i < n; i++) {
            float px = x + w * i / (n - 1);
            float py = y + h * 0.5F - (ys[i] - mid) / span * h * 0.8F;
            line[i * 2] = px;
            line[i * 2 + 1] = py;
            if (i > 0) {
                float qx = line[i * 2 - 2];
                float qy = line[i * 2 - 1];
                c.triangle(qx, qy, px, py, qx, y + h, 0.0F, 0x1E3B99FD);
                c.triangle(px, py, px, y + h, qx, y + h, 0.0F, 0x1E3B99FD);
            }
        }

        c.polyline(line, 2.0F, 0.0F, 0.0F, WALK);
    }

    /** The legend under the timeline: a coloured square and words per kind present. */
    static float legend(Ui6Context ui, float x, float y, List<Key> items) {
        Ui6Canvas c = ui.canvas();
        float at = x;
        for (Key item : items) {
            int color = item.color() == WALK ? AiLook.muted() : item.color();
            c.rect(at, y + 5.0F, 7.0F, 7.0F, color);
            at += 11.0F + AiKit.text(ui, AiLook.ui(), item.words(), at + 11.0F, y, 13.0F, color) + 16.0F;
        }

        return y + 26.0F;
    }

    /** An on/off chip: accent with a tick when on, white with a cross when off. Returns the new value. */
    static boolean switchChip(Ui6Context ui, Object id, String label, float x, float y, boolean on, boolean enabled) {
        Ui6Canvas c = ui.canvas();
        float h = 32.0F;
        float w = ui.textWidth(AiLook.medium(), label, 13.0F) + 46.0F;
        Ui6Input.State st = ui.input.widget(id, x, y, w, h, enabled);
        if (enabled && st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        float r = AiLook.six() ? h / 2.0F : 4.0F;
        c.roundRect(x, y, w, h, r, on ? AiLook.accent() : st.hovered() && enabled ? 0xFFF0F2F5 : 0xFFFFFFFF);
        (on ? AiIcon.CHECK : AiIcon.X).draw(c, x + 12.0F, y + 9.0F, 14.0F, on ? 0xFFFFFFFF : AiLook.muted());
        ui.textMiddle(AiLook.medium(), label, x + 32.0F, y + h / 2.0F, 13.0F, on ? 0xFFFFFFFF : AiLook.ink());
        return enabled && st.clicked() ? !on : on;
    }

    static float switchWidth(Ui6Context ui, String label) {
        return ui.textWidth(AiLook.medium(), label, 13.0F) + 46.0F;
    }

    /** A boxed message: a title in {@code ink} over the words, on {@code fill}. Returns its height. */
    static float notice(Ui6Context ui, float x, float y, float w, @Nullable AiIcon icon, String title, String words,
                        int fill, int ink) {
        Ui6Canvas c = ui.canvas();
        float tx = x + (icon == null ? 16.0F : 50.0F);
        float textW = w - (tx - x) - 16.0F;
        float bodyH = AiKit.paraHeight(ui, words, textW, 13.0F, 19.0F, 3, AiLook.ui());
        float h = 22.0F + 20.0F + bodyH + 12.0F;
        c.roundRect(x, y, w, h, AiLook.six() ? 12.0F : 4.0F, fill);
        if (icon != null) {
            icon.draw(c, x + 16.0F, y + 18.0F, 22.0F, ink);
        }

        AiKit.text(ui, AiLook.ui(), title, tx, y + 14.0F, 17.0F, ink);
        AiKit.para(ui, words, tx, y + 40.0F, textW, 13.0F, 19.0F, AiLook.ink(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());
        return h;
    }

    // ------------------------------------------------------------------------------------------------ fly there

    /**
     * Fly there's side view: the ground from the estimate (grey; hatched where not loaded), the course climbing to the
     * cruise height and gliding down to land, and a soft amber mark where each rocket roughly goes.
     */
    static void flightProfile(Ui6Context ui, float x, float y, float w, float h, FlightEstimate e, double fromY) {
        Ui6Canvas c = ui.canvas();
        List<Integer> ground = e.profile().ground();
        int n = ground.size();
        float lo = Float.MAX_VALUE;
        float hi = e.cruiseY() == FlightView.UNKNOWN ? (float) fromY + 40.0F : e.cruiseY();
        for (int g : ground) {
            if (g != FlightView.UNKNOWN && g != FlightView.VOID) {
                lo = Math.min(lo, g);
                hi = Math.max(hi, g);
            }
        }

        float bottom = Math.min(lo == Float.MAX_VALUE ? (float) fromY - 20.0F : lo, (float) fromY) - 6.0F;
        float span = Math.max(20.0F, hi + 12.0F - bottom);
        java.util.function.DoubleUnaryOperator yAt = v -> y + h - (float) ((v - bottom) / span * h);
        // the ground
        for (int i = 0; i + 1 < n; i++) {
            int a = ground.get(i);
            int b = ground.get(i + 1);
            float x0 = x + w * i / Math.max(1, n - 1);
            float x1 = x + w * (i + 1) / Math.max(1, n - 1);
            if (a == FlightView.UNKNOWN || b == FlightView.UNKNOWN) {
                for (float hx = x0; hx < x1; hx += 4.0F) {
                    c.line(hx, y + h, Math.min(x1, hx + 6.0F), y + h - 8.0F, 1.0F, 0x33000000);
                }

                continue;
            }

            float ya = (float) yAt.applyAsDouble(a == FlightView.VOID ? bottom : a);
            float yb = (float) yAt.applyAsDouble(b == FlightView.VOID ? bottom : b);
            c.triangle(x0, ya, x1, yb, x0, y + h, 0.0F, 0x26000000);
            c.triangle(x1, yb, x1, y + h, x0, y + h, 0.0F, 0x26000000);
        }

        // the course: up to the cruise height over the first sixth, level, then down over the last eighth
        double cruise = e.cruiseY() == FlightView.UNKNOWN ? fromY + 40.0 : e.cruiseY();
        int last = n == 0 ? FlightView.UNKNOWN : ground.get(n - 1);
        double land = last == FlightView.UNKNOWN || last == FlightView.VOID ? fromY : last;
        float[] course = new float[2 * 34];
        for (int i = 0; i <= 33; i++) {
            float t = i / 33.0F;
            double v = t < 0.16F ? fromY + (cruise - fromY) * smooth(t / 0.16F)
                    : t > 0.86F ? cruise + (land - cruise) * smooth((t - 0.86F) / 0.14F) : cruise;
            course[i * 2] = x + w * t;
            course[i * 2 + 1] = (float) yAt.applyAsDouble(v);
        }

        double total = Math.max(1.0, e.distance());
        for (FlightView.RoughRocketPoint rocket : e.roughRocketPoints()) {
            float t = (float) Math.max(0.0, Math.min(1.0, rocket.along() / total));
            int i = Math.min(33, Math.round(t * 33.0F));
            float px = x + w * t;
            c.glow(px - 7.5F, course[i * 2 + 1] - 7.5F, 15.0F, 15.0F, 7.5F, 9.0F, 0xF2FFAA55);
        }

        c.polyline(course, 2.4F, 0.0F, 0.0F, WALK);
        c.circle(course[0], course[1], 4.5F, 0xFFFFFFFF);
        c.ring(course[0], course[1], 4.5F, 1.8F, WALK);
        c.ring(course[66], course[67], 5.0F, 1.8F, MINT);
    }

    private static float smooth(float t) {
        float k = Math.max(0.0F, Math.min(1.0F, t));
        return k * k * (3.0F - 2.0F * k);
    }

    /** "~2 of 23" for rockets; amber when the spare ones are not enough. */
    static int rocketColor(FlightEstimate e) {
        return e.rockets() - e.rocketsKept() < e.rocketsNeeded() ? AMBER : 0;
    }

    static int elytraColor(FlightEstimate e) {
        return e.elytraSeconds() < e.elytraSecondsNeeded() ? CORAL : 0;
    }
}
