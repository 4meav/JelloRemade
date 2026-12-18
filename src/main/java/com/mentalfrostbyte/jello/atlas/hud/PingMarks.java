package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.atlas.hud.gfx.PingBadge;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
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
        float cx = projection.width() / 2.0F;
        float cy = projection.height() / 2.0F;
        List<Placed> on = new ArrayList<>();
        for (Placed s : placed) {
            if (s.onScreen) {
                on.add(s);
            } else if (labels && PingOptions.arrows() != PingOptions.Arrows.OFF) {
                arrow(p, projection, s);
            }
        }
        if (on.isEmpty()) {
            return;
        }
        // near marks keep their own labels; far badges that touch on screen stack
        List<Placed> far = new ArrayList<>();
        for (Placed s : on) {
            if (s.near) {
                near(p, projection, s, labels);
            } else {
                far.add(s);
            }
        }
        float[] xs = new float[far.size()];
        float[] ys = new float[far.size()];
        for (int i = 0; i < far.size(); i++) {
            xs[i] = far.get(i).x;
            ys[i] = far.get(i).y;
        }
        for (List<Integer> group : PingCluster.groups(xs, ys, PingCluster.RADIUS)) {
            if (group.size() == 1) {
                Placed s = far.get(group.getFirst());
                boolean open = labels && Math.hypot(s.x - cx, s.y - cy) <= OPEN;
                badge(p, s, open);
            } else {
                List<Placed> stack = new ArrayList<>();
                group.forEach(i -> stack.add(far.get(i)));
                stack(p, stack, cx, cy, labels);
            }
        }
    }

    /** Ground point, stem and the two-line label above it. */
    private static void near(HudPainter p, HudProjection projection, Placed s, boolean labels) {
        Vec3 pos = s.mark.pos();
        float[] point = new float[2];
        float lift = s.mark.following() ? 2.6F : 1.9F;
        if (!projection.project(pos.x, pos.y + lift, pos.z, point)) {
            return;
        }
        float top = Math.min(point[1], s.y - 60.0F);
        p.push();
        p.opacity(s.alpha);
        p.canvas().rect(s.x - 1.0F, top, 2.0F, s.y - top - 6.0F, Ui6Color.withAlpha(s.mark.color(), 0.9F));
        if (labels) {
            label(p, s, s.x, top, true);
        } else {
            PingBadge.draw(p.canvas(), p.pixels(), s.x, top - BADGE / 2.0F, BADGE, s.mark.kind(), s.mark.color(), 1.0F);
        }
        p.pop();
    }

    /** The dark two-line pill: badge, "Kind · what", "who · distance", and "following" on a mob it follows. */
    private static void label(HudPainter p, Placed s, float x, float bottom, boolean stem) {
        Ui6Canvas c = p.canvas();
        float title = 18.0F;
        float line = 14.0F;
        String first = s.mark.title();
        String second = s.mark.who() + " · " + PingText.distance(s.distance, s.past);
        String chip = s.mark.following() ? JelloText.t("orbit.ping.following", "following") : null;
        float textW = Math.max(HudStyle.medium().width(first, title), HudStyle.light().width(second, line));
        float chipW = chip == null ? 0.0F : HudStyle.light().width(chip, 12.0F) + 16.0F;
        float w = 12.0F + BADGE + 12.0F + textW + (chip == null ? 0.0F : 12.0F + chipW) + 18.0F;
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
        PingBadge.draw(c, p.pixels(), s.x, s.y, size, s.mark.kind(), s.mark.color(), s.behind ? 0.75F : 1.0F);
        if (s.behind) {
            dashed(c, s.x, s.y, size / 2.0F + 3.0F);
        }
        if (open) {
            c.ring(s.x, s.y, size / 2.0F + 8.0F, 1.5F, Ui6Color.withAlpha(s.mark.color(), 0.6F));
            label(p, s, s.x, s.y - size / 2.0F - 14.0F, false);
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
    private static void stack(HudPainter p, List<Placed> stack, float cx, float cy, boolean labels) {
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
        if (labels && Math.hypot(x - cx, y - cy) <= OPEN) {
            list(p, stack, x + size + 24.0F, y);
        }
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

    /** A ping off screen: its badge on the oval round the crosshair (or at the edge), a chevron pointing the way. */
    private static void arrow(HudPainter p, HudProjection projection, Placed s) {
        Vec3 pos = s.mark.pos();
        float[] dir = new float[2];
        projection.direction(pos.x, pos.y + 0.6, pos.z, dir);
        float w = projection.width();
        float h = projection.height();
        float[] at;
        if (PingOptions.arrows() == PingOptions.Arrows.EDGE) {
            at = EdgeArrowMath.onBox(dir[0], dir[1], w / 2.0F - 46.0F, h / 2.0F - 46.0F);
        } else {
            float[] oval = EdgeArrowMath.oval(h);
            at = EdgeArrowMath.onOval(dir[0], dir[1], oval[0], oval[1]);
        }
        float x = w / 2.0F + at[0];
        float y = h / 2.0F + at[1];
        float size = BADGE * PingOptions.size().scale;
        Ui6Canvas c = p.canvas();
        p.push();
        p.opacity(s.mark.alpha(System.currentTimeMillis()));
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

        boolean behindYou = !projection.project(pos.x, pos.y, pos.z, new float[2]);
        String text = PingText.distance(s.distance, s.past);
        if (s.mark.kind() == PingKind.DANGER || s.mark.kind() == PingKind.HELP) {
            text += " · " + s.mark.who();
        } else if (behindYou) {
            text += " · " + JelloText.t("orbit.ping.behind_you", "behind you");
        }
        float chipTop = y < h / 2.0F ? y + size / 2.0F + 8.0F : y - size / 2.0F - 28.0F;
        chip(p, text, x, chipTop);
        p.pop();
    }
}
