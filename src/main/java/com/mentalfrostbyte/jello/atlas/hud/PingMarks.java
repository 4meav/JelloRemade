package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.atlas.hud.gfx.PingBadge;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.party.PartyHud;
import com.mentalfrostbyte.jello.hud.party.PingFeed;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.network.ping.PingOptions;
import com.mentalfrostbyte.jello.network.ping.PingText;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Orbit pings in the world (boards 02 to 04). Near (24 m or less): a ground ring, a stem and a two-line label. Farther: a
 * badge and a distance, down to 60% at 256 m, whose label opens within 160 px of the crosshair. Behind blocks: dashed and
 * see-through. Past the render distance: "≈" and "on the Atlas map". Badges within 28 px stack into one with a count
 * that opens into a list near the crosshair. Off screen: an arrow on an oval round the crosshair, or at the screen edge.
 * The HUD's Jello 5 look in both styles.
 */
final class PingMarks {
    static final float NEAR = 24.0F;
    private static final float FAR = 256.0F;
    private static final float OPEN = 160.0F;
    private static final float BADGE = 30.0F;
    private static final float LABEL_H = 52.0F;
    private static final int LABEL_BG = 0xE62A2E36;
    /** Room between two edge arrows' badges, so their distances do not overlap. */
    private static final float SPREAD = 44.0F;
    /** Room between two near labels. */
    private static final float GAP = 4.0F;
    /**
     * The Orbit boards are drawn 1920 px wide and the painter's unit is a pixel of a 1280-wide board, so the sizes here
     * (taken from the boards) draw at 2/3, each about its own anchor.
     */
    static final float BOARD = 1280.0F / 1920.0F;

    private PingMarks() {
    }

    /** One mark's place this frame. */
    static final class Placed {
        PartySource.Mark mark;
        double distance;
        boolean onScreen;
        /** The ground point, and for far marks where the badge sits. */
        float x;
        float y;
        boolean near;
        /** Where a near mark's label sits (its bottom), after lifting it clear of nearer ones; NaN when unseen. */
        float top;
        boolean behind;
        boolean past;
        float k;
        float alpha;
    }

    /** This frame's marks of the player's dimension, placed. Empty when there are none. */
    static List<Placed> place(HudProjection projection, ClientLevel level) {
        List<PartySource.Mark> marks = PartySource.current().marks();
        if (marks.isEmpty()) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        double render = AtlasHudEntry.renderDistanceBlocks();
        float size = PingOptions.size().scale;
        float[] point = new float[2];
        List<Placed> out = new ArrayList<>();
        for (PartySource.Mark mark : marks) {
            if (!mark.dimension().equals(level.dimension())) {
                continue;
            }
            Placed s = new Placed();
            s.mark = mark;
            Vec3 pos = mark.pos();
            s.distance = pos.distanceTo(projection.camera);
            s.near = s.distance <= NEAR && !mark.far();
            s.past = mark.far() || s.distance > render;
            s.k = size * (s.near ? 1.0F : (float) Math.max(0.6, 1.0 - (s.distance - NEAR) / (FAR - NEAR) * 0.4));
            double lift = s.near ? 0.05 : 0.6;
            s.onScreen = projection.project(pos.x, pos.y + lift, pos.z, point)
                    && EdgeArrowMath.inside(point[0], point[1], projection.width(), projection.height(), 0.0F);
            s.x = point[0];
            s.y = point[1];
            s.behind = !s.past && blocked(level, projection.camera, pos.add(0.0, 0.6, 0.0), s.distance);
            s.alpha = mark.alpha(now) * (s.behind ? 0.7F : 1.0F);
            out.add(s);
        }
        return out;
    }

    /** Is there a block between the camera and the ping? Markers show through walls; this only changes their look. */
    private static boolean blocked(ClientLevel level, Vec3 camera, Vec3 at, double distance) {
        if (distance < 1.5) {
            return false;
        }
        HitResult hit = level.clip(new ClipContext(camera, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
        return hit.getType() == HitResult.Type.BLOCK && hit.getLocation().distanceTo(camera) < distance - 1.2;
    }

    // ------------------------------------------------------------------------------------------------ ground

    /** The near marks' ground rings, under every label. */
    static void ground(HudPainter p, HudProjection projection, List<Placed> placed) {
        long now = System.currentTimeMillis();
        boolean calm = PingOptions.calm();
        for (Placed s : placed) {
            if (!s.near || !s.onScreen || s.mark.kind() == PingKind.OMW) {
                continue;
            }
            Vec3 pos = s.mark.pos();
            float radius = 0.75F * s.k;
            p.push();
            p.opacity(s.alpha);
            if (!calm) {
                float t = (now - s.mark.at()) % 1600L / 1600.0F;
                float eased = 1.0F - (1.0F - t) * (1.0F - t);
                ring(p, projection, pos, radius * (1.0F + 0.9F * eased), 1.5F, Ui6Color.withAlpha(s.mark.color(), 0.55F * (1.0F - eased)),
                        0);
            }
            ring(p, projection, pos, radius * 1.45F, 1.2F, Ui6Color.withAlpha(s.mark.color(), 0.35F), 0);
            ring(p, projection, pos, radius, 4.0F, s.mark.color(), Ui6Color.withAlpha(s.mark.color(), 0.16F));
            p.disc(s.x, s.y, 6.0F, s.mark.color());
            p.disc(s.x, s.y, 4.0F, 0xFFFFFFFF);
            p.pop();
        }
    }

    /** A circle on the ground round {@code pos}, as the camera sees it. */
    private static void ring(HudPainter p, HudProjection projection, Vec3 pos, float radius, float width, int color, int fill) {
        int n = 28;
        float[] xy = new float[n * 2];
        float[] point = new float[2];
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2.0 * i / n;
            if (!projection.project(pos.x + Math.cos(a) * radius, pos.y + 0.05, pos.z + Math.sin(a) * radius, point)) {
                return;
            }
            xy[i * 2] = point[0];
            xy[i * 2 + 1] = point[1];
        }
        if (Ui6Color.alpha(fill) > 0) {
            p.polygon(xy, n, fill);
        }
        p.stroke(xy, n, width, color, true);
    }

    // ------------------------------------------------------------------------------------------------ labels

    /** Badges, labels, stacks and edge arrows, over the waypoints' pills. */
    static void labels(HudPainter p, HudProjection projection, List<Placed> placed, boolean labels) {
        if (placed.isEmpty()) {
            return;
        }
        List<Placed> on = new ArrayList<>();
        List<Placed> off = new ArrayList<>();
        for (Placed s : placed) {
            if (s.onScreen) {
                on.add(s);
            } else if (labels && PingOptions.arrows() != PingOptions.Arrows.OFF) {
                off.add(s);
            }
        }
        arrows(p, projection, off);
        if (on.isEmpty()) {
            return;
        }
        // near marks keep their own labels, lifted clear of each other; far badges that touch on screen stack
        List<Placed> near = new ArrayList<>();
        List<Placed> far = new ArrayList<>();
        for (Placed s : on) {
            (s.near ? near : far).add(s);
        }
        lift(projection, near, labels);
        for (int i = near.size() - 1; i >= 0; i--) {
            near(p, near.get(i), labels); // the nearest last, on top
        }
        float[] xs = new float[far.size()];
        float[] ys = new float[far.size()];
        for (int i = 0; i < far.size(); i++) {
            xs[i] = far.get(i).x;
            ys[i] = far.get(i).y;
        }
        // badges whose distances would run into each other stack (28 painter units, about 42 screen pixels)
        List<List<Integer>> groups = PingCluster.groups(xs, ys, PingCluster.RADIUS);
        // only the one nearest the crosshair opens, so the screen stays quiet
        float cx = projection.width() / 2.0F;
        float cy = projection.height() / 2.0F;
        int open = -1;
        double best = OPEN * BOARD;
        for (int g = 0; labels && g < groups.size(); g++) {
            float gx = 0.0F;
            float gy = 0.0F;
            for (int i : groups.get(g)) {
                gx += xs[i] / groups.get(g).size();
                gy += ys[i] / groups.get(g).size();
            }
            double d = Math.hypot(gx - cx, gy - cy);
            if (d <= best) {
                best = d;
                open = g;
            }
        }
        for (int g = 0; g < groups.size(); g++) {
            List<Integer> group = groups.get(g);
            if (group.size() == 1) {
                badge(p, far.get(group.getFirst()), g == open);
            } else {
                List<Placed> stack = new ArrayList<>();
                group.forEach(i -> stack.add(far.get(i)));
                stack(p, stack, g == open);
            }
        }
    }

    /**
     * Where each near label sits: above its ground point, and raised over the label of a nearer mark it would cover.
     * Sorts {@code near} nearest first.
     */
    private static void lift(HudProjection projection, List<Placed> near, boolean labels) {
        near.sort(Comparator.comparingDouble(s -> s.distance));
        float[] point = new float[2];
        List<float[]> taken = new ArrayList<>();
        for (Placed s : near) {
            Vec3 pos = s.mark.pos();
            float lift = s.mark.following() ? 2.6F : 1.9F;
            if (!projection.project(pos.x, pos.y + lift, pos.z, point)) {
                s.top = Float.NaN;
                continue;
            }
            float top = Math.min(point[1], s.y - 60.0F);
            float w = (labels ? labelWidth(s) : BADGE) * BOARD;
            float h = (labels ? LABEL_H : BADGE) * BOARD;
            float left = labels ? s.x - (BADGE / 2.0F + 12.0F) * BOARD : s.x - w / 2.0F;
            for (int tries = 0; tries < 6; tries++) {
                float[] hit = null;
                for (float[] r : taken) {
                    if (left < r[2] + GAP && left + w > r[0] - GAP && top - h < r[3] + GAP && top > r[1] - GAP) {
                        hit = r;
                        break;
                    }
                }
                if (hit == null) {
                    break;
                }
                top = hit[1] - GAP;
            }
            s.top = top;
            taken.add(new float[]{left, top - h, left + w, top});
        }
    }

    /** Ground point, stem and the two-line label above it. */
    private static void near(HudPainter p, Placed s, boolean labels) {
        if (Float.isNaN(s.top)) {
            return;
        }
        p.push();
        p.opacity(s.alpha);
        p.canvas().rect(s.x - 0.7F, s.top, 1.4F, s.y - s.top - 6.0F, Ui6Color.withAlpha(s.mark.color(), 0.9F));
        p.scale(BOARD, s.x, s.top);
        if (labels) {
            label(p, s, s.x, s.top, true);
        } else {
            PingBadge.draw(p.canvas(), p.pixels(), s.x, s.top - BADGE / 2.0F, BADGE, s.mark.kind(), s.mark.color(), 1.0F);
        }
        p.pop();
    }

    /** The label's width, board pixels. */
    private static float labelWidth(Placed s) {
        String chip = s.mark.following() ? JelloText.t("orbit.ping.following", "following") : null;
        float chipW = chip == null ? 0.0F : HudStyle.light().width(chip, 12.0F) + 16.0F;
        return 12.0F + BADGE + 12.0F + labelText(s) + (chip == null ? 0.0F : 12.0F + chipW) + 18.0F;
    }

    private static float labelText(Placed s) {
        String second = s.mark.who() + " · " + PingText.distance(s.distance, s.past);
        return Math.max(HudStyle.medium().width(s.mark.title(), 18.0F), HudStyle.light().width(second, 14.0F));
    }

    /** The dark two-line pill: badge, "Kind · what", "who · distance", and "following" on a mob it follows. */
    private static void label(HudPainter p, Placed s, float x, float bottom, boolean stem) {
        Ui6Canvas c = p.canvas();
        float title = 18.0F;
        float line = 14.0F;
        String first = s.mark.title();
        String second = s.mark.who() + " · " + PingText.distance(s.distance, s.past);
        String chip = s.mark.following() ? JelloText.t("orbit.ping.following", "following") : null;
        float textW = labelText(s);
        float chipW = chip == null ? 0.0F : HudStyle.light().width(chip, 12.0F) + 16.0F;
        float w = labelWidth(s);
        float left = x - (stem ? BADGE / 2.0F + 12.0F : w / 2.0F);
        float top = bottom - LABEL_H;
        c.roundRect(left, top, w, LABEL_H, LABEL_H / 2.0F, LABEL_BG);
        float middle = top + LABEL_H / 2.0F;
        PingBadge.draw(c, p.pixels(), left + 12.0F + BADGE / 2.0F, middle, BADGE, s.mark.kind(), s.mark.color(), 1.0F);
        float tx = left + 12.0F + BADGE + 12.0F;
        p.text(HudStyle.medium(), first, tx, middle - 20.0F, title, 0xFFFFFFFF);
        p.text(HudStyle.light(), second, tx, middle + 1.0F, line, HudStyle.onDark(0.75F));
        if (chip != null) {
            float chipX = tx + textW + 12.0F;
            c.roundRect(chipX, middle - 10.0F, chipW, 20.0F, 10.0F, HudStyle.onDark(0.16F));
            p.text(HudStyle.light(), chip, chipX + chipW / 2.0F, middle - HudStyle.light().lineHeight(12.0F) / 2.0F, 12.0F,
                    0xFFFFFFFF, Ui6Canvas.Align.CENTER);
        }
    }

    /** A far mark: badge and distance, "behind blocks" or "on the Atlas map" under it; the label when open. */
    private static void badge(HudPainter p, Placed s, boolean open) {
        Ui6Canvas c = p.canvas();
        float size = BADGE * s.k;
        p.push();
        p.opacity(s.alpha);
        p.scale(BOARD, s.x, s.y);
        PingBadge.draw(c, p.pixels(), s.x, s.y, size, s.mark.kind(), s.mark.color(), s.behind ? 0.75F : 1.0F);
        if (s.behind) {
            dashed(c, s.x, s.y, size / 2.0F + 3.0F);
        }
        if (open) {
            c.ring(s.x, s.y, size / 2.0F + 8.0F, 1.5F, Ui6Color.withAlpha(s.mark.color(), 0.6F));
        }
        float chipY = s.y + size / 2.0F + 6.0F;
        chip(p, PingText.distance(s.distance, s.past), s.x, chipY);
        if (s.behind || s.past) {
            String text = s.past ? JelloText.t("orbit.ping.on_map", "on the Atlas map")
                    : JelloText.t("orbit.ping.behind", "behind blocks");
            float w = HudStyle.light().width(text, 14.0F);
            float iy = chipY + 30.0F;
            HudStyle.shadowText(p, HudStyle.light(), text, s.x + 10.0F, iy - 8.0F, 14.0F, 0xFFFFFFFF);
            AtlasIcons.draw(c, p.pixels(), s.past ? "flag" : "pin", s.x - w / 2.0F, iy, 13.0F, 0xFFFFFFFF);
        }
        p.pop();
        if (open) {
            // the open label is what you are looking at: never see-through, even behind blocks
            p.push();
            p.opacity(s.mark.alpha(System.currentTimeMillis()));
            p.scale(BOARD, s.x, s.y);
            label(p, s, s.x, s.y - size / 2.0F - 14.0F, false);
            p.pop();
        }
    }

    /** A dashed white ring: the ping is behind blocks. */
    private static void dashed(Ui6Canvas c, float x, float y, float r) {
        for (int i = 0; i < 12; i++) {
            c.arc(x, y, r + 1.0F, 2.0F, i * 30.0F, 17.0F, 0xE6FFFFFF);
        }
    }

    /** The small dark chip with a distance. */
    private static void chip(HudPainter p, String text, float x, float top) {
        float w = HudStyle.medium().width(text, 14.0F) + 14.0F;
        p.canvas().roundRect(x - w / 2.0F, top, w, 20.0F, 10.0F, 0xB31C1F26);
        p.text(HudStyle.medium(), text, x, top + 10.0F - HudStyle.medium().lineHeight(14.0F) / 2.0F, 14.0F, 0xFFFFFFFF,
                Ui6Canvas.Align.CENTER);
    }

    /** Several badges in one place: overlapped, with a count; near the crosshair a list opens beside them. */
    private static void stack(HudPainter p, List<Placed> stack, boolean open) {
        Ui6Canvas c = p.canvas();
        float x = 0.0F;
        float y = 0.0F;
        double nearest = Double.MAX_VALUE;
        for (Placed s : stack) {
            x += s.x / stack.size();
            y += s.y / stack.size();
            nearest = Math.min(nearest, s.distance);
        }
        Placed first = stack.getFirst();
        float size = BADGE * first.k;
        p.push();
        p.scale(BOARD, x, y);
        int shown = Math.min(3, stack.size());
        float step = size * 0.45F;
        float left = x - step * (shown - 1) / 2.0F;
        for (int i = 0; i < shown; i++) {
            Placed s = stack.get(i);
            PingBadge.draw(c, p.pixels(), left + step * i, y, size, s.mark.kind(), s.mark.color(), s.alpha);
        }
        String count = String.valueOf(stack.size());
        float bx = left + step * (shown - 1) + size / 2.0F + 2.0F;
        float by = y - size / 2.0F;
        c.circle(bx, by, 10.0F, 0xFFFFFFFF);
        p.text(HudStyle.medium(), count, bx, by - HudStyle.medium().lineHeight(12.0F) / 2.0F, 12.0F, 0xFF1F2330,
                Ui6Canvas.Align.CENTER);
        chip(p, PingText.distance(nearest, first.past), x, y + size / 2.0F + 6.0F);
        if (open) {
            list(p, stack, x + size + 24.0F, y);
        }
        p.pop();
    }

    /** "N PINGS HERE · CROSSHAIR NEAR", one row a ping. */
    private static void list(HudPainter p, List<Placed> stack, float left, float middle) {
        Ui6Canvas c = p.canvas();
        float row = 47.0F;
        float w = 380.0F;
        float h = 40.0F + row * stack.size() + 8.0F;
        float top = middle - h / 2.0F;
        c.roundRect(left, top, w, h, 14.0F, 0xE62A2E36);
        p.text(HudStyle.light(), JelloText.t("orbit.ping.stack", "{0} PINGS HERE · CROSSHAIR NEAR", stack.size()),
                left + 18.0F, top + 12.0F, 13.0F, HudStyle.onDark(0.7F));
        for (int i = 0; i < stack.size(); i++) {
            Placed s = stack.get(i);
            float ry = top + 40.0F + row * i;
            PingBadge.draw(c, p.pixels(), left + 32.0F, ry + row / 2.0F, 26.0F, s.mark.kind(), s.mark.color(), 1.0F);
            p.text(HudStyle.medium(), s.mark.title(), left + 60.0F, ry + 6.0F, 16.0F, 0xFFFFFFFF);
            p.text(HudStyle.light(), s.mark.who() + " · " + PingText.distance(s.distance, s.past), left + 60.0F, ry + 26.0F,
                    13.0F, HudStyle.onDark(0.7F));
            Heads.draw(c, s.mark.from(), left + w - 40.0F, ry + row / 2.0F - 11.0F, 22.0F, 3.0F, 0xFFFFFFFF);
        }
    }

    // ------------------------------------------------------------------------------------------------ arrows

    /** Pings off screen, nearest first: one that would sit on a nearer one's arrow slides along the oval. */
    private static void arrows(HudPainter p, HudProjection projection, List<Placed> off) {
        if (off.isEmpty()) {
            return;
        }
        off.sort(Comparator.comparingDouble(s -> s.distance));
        float w = projection.width();
        float h = projection.height();
        List<float[]> panels = panels(w / Math.max(1, HudState.width()));
        float size = BADGE * PingOptions.size().scale;
        // how far an arrow reaches up or down: its badge and the distance above or under it
        float reach = (size / 2.0F + 8.0F + 20.0F) * BOARD + 4.0F;
        float[] point = new float[2];
        List<float[]> taken = new ArrayList<>();
        for (Placed s : off) {
            Vec3 pos = s.mark.pos();
            float[] dir = new float[2];
            projection.direction(pos.x, pos.y + 0.6, pos.z, dir);
            boolean behindYou = !projection.project(pos.x, pos.y, pos.z, point);
            if (behindYou) {
                dir[1] = Math.abs(dir[1]); // what is behind you comes round the bottom (board 04)
            }
            String text = arrowText(s, behindYou);
            // how far it reaches sideways: the badge with its chevron, or its distance if wider
            float half = Math.max(size / 2.0F + 20.0F, (HudStyle.medium().width(text, 14.0F) + 14.0F) / 2.0F) * BOARD + 6.0F;
            float[] at = clear(spot(dir[0], dir[1], w, h), panels, half, reach, w);
            double base = Math.atan2(dir[1], dir[0]);
            for (int i = 1; i <= 12 && clash(at, taken); i++) {
                double a = base + Math.toRadians(7.0 * ((i + 1) / 2) * (i % 2 == 0 ? -1 : 1));
                at = clear(spot((float) Math.cos(a), (float) Math.sin(a), w, h), panels, half, reach, w);
            }
            taken.add(at);
            arrow(p, s, dir, at[0], at[1], text, w, h);
        }
    }

    /** The party list and the ping feed while they show, painter units: arrows never cover them. */
    private static List<float[]> panels(float k) {
        List<float[]> out = new ArrayList<>();
        if (PartyHud.shownNow()) {
            panel(out, PartyHud.ID, k);
        }
        if (PingFeed.shownNow()) {
            panel(out, PingFeed.ID, k);
        }
        return out;
    }

    private static void panel(List<float[]> out, String id, float k) {
        SigmaHudElement element = HudRegistry.get(id);
        if (element == null) {
            return;
        }
        HudLayout layout = HudLayoutStore.get(element);
        SigmaHudElement.Size size = element.size();
        float x = layout.resolveX(HudState.width(), size.width());
        float y = layout.resolveY(HudState.height(), size.height());
        out.add(new float[]{x * k, y * k, (x + size.width() * layout.scale()) * k, (y + size.height() * layout.scale()) * k});
    }

    /** An arrow that would cover a panel moves beside it, on the side towards the middle of the screen. */
    private static float[] clear(float[] at, List<float[]> panels, float half, float reach, float w) {
        for (float[] r : panels) {
            if (at[0] + half > r[0] && at[0] - half < r[2] && at[1] + reach > r[1] && at[1] - reach < r[3]) {
                at[0] = (r[0] + r[2]) / 2.0F < w / 2.0F ? r[2] + half : r[0] - half;
            }
        }
        return at;
    }

    /** The arrow's distance, with who for Danger and Help, or "behind you". */
    private static String arrowText(Placed s, boolean behindYou) {
        String text = PingText.distance(s.distance, s.past);
        if (s.mark.kind() == PingKind.DANGER || s.mark.kind() == PingKind.HELP) {
            return text + " · " + s.mark.who();
        }
        return behindYou ? text + " · " + JelloText.t("orbit.ping.behind_you", "behind you") : text;
    }

    /** Where an arrow pointing (dx, dy) sits: on the oval round the crosshair, or at the screen edge. */
    private static float[] spot(float dx, float dy, float w, float h) {
        float[] at;
        if (PingOptions.arrows() == PingOptions.Arrows.EDGE) {
            // clear of the compass at the top and the hotbar at the bottom
            at = EdgeArrowMath.onBox(dx, dy, w / 2.0F - 60.0F, h / 2.0F - 100.0F);
        } else {
            float[] oval = EdgeArrowMath.oval(h);
            at = EdgeArrowMath.onOval(dx, dy, oval[0], oval[1]);
        }
        return new float[]{w / 2.0F + at[0], h / 2.0F + at[1]};
    }

    private static boolean clash(float[] at, List<float[]> taken) {
        for (float[] t : taken) {
            if (Math.hypot(at[0] - t[0], at[1] - t[1]) < SPREAD) {
                return true;
            }
        }
        return false;
    }

    /** A ping off screen: its badge at (x, y), a chevron pointing the way {@code dir} says, and its distance. */
    private static void arrow(HudPainter p, Placed s, float[] dir, float x, float y, String text, float w, float h) {
        float size = BADGE * PingOptions.size().scale;
        Ui6Canvas c = p.canvas();
        p.push();
        p.opacity(s.mark.alpha(System.currentTimeMillis()));
        p.scale(BOARD, x, y);
        PingBadge.draw(c, p.pixels(), x, y, size, s.mark.kind(), s.mark.color(), 1.0F);
        // the chevron, just outside the badge, pointing away from the crosshair
        float ux = dir[0];
        float uy = dir[1];
        float tipX = x + ux * (size / 2.0F + 16.0F);
        float tipY = y + uy * (size / 2.0F + 16.0F);
        float arm = 9.0F;
        float[] chevron = {
                tipX - ux * arm - uy * arm, tipY - uy * arm + ux * arm,
                tipX, tipY,
                tipX - ux * arm + uy * arm, tipY - uy * arm - ux * arm};
        p.stroke(chevron, 3, 3.5F, s.mark.color(), false);

        // the distance stays on screen at the edges
        float half = (HudStyle.medium().width(text, 14.0F) + 14.0F) * BOARD / 2.0F + 6.0F;
        float chipX = Math.max(half, Math.min(w - half, x));
        float chipTop = y < h / 2.0F ? y + size / 2.0F + 8.0F : y - size / 2.0F - 28.0F;
        chip(p, text, x + (chipX - x) / BOARD, chipTop);
        p.pop();
    }
}
