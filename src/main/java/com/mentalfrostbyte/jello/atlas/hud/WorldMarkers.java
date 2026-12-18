package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.module.impl.render.beacons.Beacons;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The in-world markers of the Hud board: for each waypoint a soft beam, a glowing ground ring with a turning dashed
 * circle and four bobbing spikes, and a glass name pill; party members get a pill over their head and their pings a
 * pulse. Sizes are the board's at 38 m and shrink with distance (.42 at 180 m).
 */
final class WorldMarkers {
    private static final int SEGMENTS = 40;
    private static final float PILL_HEIGHT = 46.0F;

    private WorldMarkers() {
    }

    /** A marker's screen geometry for this frame. */
    private static final class Shown {
        HudWaypoints.Marked marked;
        /** The board scale of the ground shapes. */
        float k;
        boolean onScreen;
        float baseX;
        float baseY;
        float topX;
        float topY;
        /** The pill: centre x, bottom of its stem, its scale and width. */
        float pillX;
        float pillBottom;
        float pillScale;
        float pillWidth;
        String distance;
    }

    static void draw(HudPainter p, float partial, boolean labels) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        HudProjection projection = HudProjection.current(partial);
        List<HudWaypoints.Marked> marked = HudWaypoints.inWorld(level, projection.camera);
        List<Shown> shown = new ArrayList<>(marked.size());
        float[] point = new float[2];
        for (HudWaypoints.Marked m : marked) {
            shown.add(place(projection, m, point));
        }

        for (Shown s : shown) {
            if (s.onScreen) {
                p.push();
                p.opacity(s.marked.alpha());
                beam(p, s);
                ground(p, projection, s);
                p.pop();
            }
        }
        for (PartySource.Ping ping : PartySource.current().pings()) {
            ping(p, projection, ping, level);
        }
        List<PingMarks.Placed> pings = PingMarks.place(projection, level);
        PingMarks.ground(p, projection, pings);

        Beacons beacons = HudWaypoints.beacons();
        LookCard card = LookCard.INSTANCE;
        if (!labels) {
            PartySource.markOnScreen(java.util.Set.of());
            card.update(null);
            PingMarks.labels(p, projection, pings, false);
            return;
        }
        stack(shown);
        Shown looked = null;
        for (Shown s : shown) {
            if (s.onScreen) {
                pill(p, s);
                // shown is far first, so the nearest marker under the crosshair wins
                if (beacons != null && underCrosshair(projection, s)) {
                    looked = s;
                }
            } else if (beacons != null && beacons.getBooleanValueFromSettingName("Edge arrows")) {
                edgeArrow(p, projection, s);
            }
        }
        party(p, projection, level, partial, shown);
        // after the pills, so that none of them covers a ping's label
        for (PartySource.Ping ping : PartySource.current().pings()) {
            pingLabel(p, projection, ping, level, shown);
        }
        PingMarks.labels(p, projection, pings, true);
        card.update(beacons == null || looked == null ? null : looked.marked.waypoint());
        card.draw(p, projection, marked);
    }

    private static float nameSize() {
        return HudStyle.title() - 2.0F;
    }

    private static float distanceSize() {
        return HudStyle.body() + 1.0F;
    }

    // ------------------------------------------------------------------------------------------------ geometry

    private static Shown place(HudProjection projection, HudWaypoints.Marked marked, float[] point) {
        Shown s = new Shown();
        s.marked = marked;
        Vec3 base = marked.base();
        double reach = Math.max(1.0, base.distanceTo(projection.camera));
        s.k = (float) Math.max(0.3, Math.min(1.25, Math.pow(38.0 / reach, 0.55)));
        float perBlock = projection.unitsPerBlock(reach);
        double beamHeight = 250.0F * s.k / perBlock;
        s.distance = W2Services.formatDistance((int) Math.round(marked.distance()));
        if (projection.project(base.x, base.y, base.z, point)) {
            s.baseX = point[0];
            s.baseY = point[1];
            if (projection.project(base.x, base.y + beamHeight, base.z, point)) {
                s.topX = point[0];
                s.topY = point[1];
                float margin = 200.0F * s.k;
                s.onScreen = s.baseX > -margin && s.baseX < projection.width() + margin
                        && s.baseY > -margin && s.topY < projection.height() + margin;
            }
        }
        s.pillScale = (float) Math.max(0.72, Math.min(1.0, Math.pow(38.0 / reach, 0.16)));
        float name = HudStyle.light().width(marked.waypoint().name(), nameSize());
        float distance = HudStyle.light().width(s.distance, distanceSize());
        s.pillWidth = 10 + 26 + 10 + name + 10 + distance + 18;
        s.pillX = s.topX;
        s.pillBottom = s.topY - 10.0F * s.k;
        // a pill stays readable when the beam top leaves the top of the screen, and never goes under the compass
        s.pillBottom = Math.max(s.pillBottom, Math.min(s.baseY - 60.0F, tall(s) + 90.0F));
        s.pillBottom = Math.max(s.pillBottom, ceiling(s) + tall(s));
        return s;
    }

    /** A pill's height with its stem, at its scale. */
    private static float tall(Shown s) {
        return (PILL_HEIGHT + 12.0F) * s.pillScale;
    }

    private static float ceiling(Shown s) {
        float half = s.pillWidth * s.pillScale / 2.0F;
        return CompassStrip.clearBelow(s.pillX - half, s.pillX + half);
    }

    /** Nearer pills keep their place; farther ones that would cover them move up, or down when there is no room. */
    private static void stack(List<Shown> shown) {
        for (int i = shown.size() - 2; i >= 0; i--) {
            Shown s = shown.get(i);
            if (!s.onScreen) {
                continue;
            }
            float ceiling = ceiling(s);
            boolean down = false;
            boolean moved = true;
            for (int guard = 0; moved && guard < 8; guard++) {
                moved = false;
                for (int j = i + 1; j < shown.size(); j++) {
                    Shown near = shown.get(j);
                    if (near.onScreen && Math.abs(near.pillX - s.pillX) < (near.pillWidth * near.pillScale + s.pillWidth * s.pillScale) / 2.0F
                            && s.pillBottom > near.pillBottom - tall(near)
                            && s.pillBottom - tall(s) < near.pillBottom) {
                        float above = near.pillBottom - tall(near) - 4.0F;
                        down |= above - tall(s) < ceiling;
                        s.pillBottom = down ? near.pillBottom + tall(s) + 4.0F : above;
                        moved = true;
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ the marker

    private static void beam(HudPainter p, Shown s) {
        int color = s.marked.waypoint().color() | 0xFF000000;
        float wide = 16.0F * s.k;
        // glow: .816 at the ground, .4 half way, gone at the top; soft sides
        float midX = (s.baseX + s.topX) / 2.0F, midY = (s.baseY + s.topY) / 2.0F;
        softStrip(p, s.baseX, s.baseY, midX, midY, wide, Ui6Color.withAlpha(color, 0.816F), Ui6Color.withAlpha(color, 0.4F));
        softStrip(p, midX, midY, s.topX, s.topY, wide, Ui6Color.withAlpha(color, 0.4F), Ui6Color.withAlpha(color, 0.0F));
        float coreX = s.baseX + (s.topX - s.baseX) * 0.89F, coreY = s.baseY + (s.topY - s.baseY) * 0.89F;
        softStrip(p, s.baseX, s.baseY, coreX, coreY, 6.0F * s.k, HudStyle.surface(0.85F), HudStyle.surface(0.0F));
    }

    /** A vertical-ish band from (x0, y0) to (x1, y1), {@code half} wide each side, fading out sideways. */
    private static void softStrip(HudPainter p, float x0, float y0, float x1, float y1, float half, int c0, int c1) {
        float inner = half * 0.45F;
        int clear0 = Ui6Color.withAlpha(c0, 0.0F), clear1 = Ui6Color.withAlpha(c1, 0.0F);
        p.gradient(x0 - inner, y0, c0, x1 - inner, y1, c1, x1 + inner, y1, c1, x0 + inner, y0, c0);
        p.gradient(x0 - half, y0, clear0, x1 - half, y1, clear1, x1 - inner, y1, c1, x0 - inner, y0, c0);
        p.gradient(x0 + inner, y0, c0, x1 + inner, y1, c1, x1 + half, y1, clear1, x0 + half, y0, clear0);
    }

    /** Points of a circle on the ground around the marker; NaN where behind the camera. */
    private static float[] circle(HudProjection projection, Vec3 base, double radius, double turn, int n) {
        float[] xy = new float[n * 2];
        float[] point = new float[2];
        for (int i = 0; i < n; i++) {
            double a = turn + Math.PI * 2 * i / n;
            if (projection.project(base.x + Math.cos(a) * radius, base.y + 0.02, base.z + Math.sin(a) * radius, point)) {
                xy[i * 2] = point[0];
                xy[i * 2 + 1] = point[1];
            } else {
                xy[i * 2] = Float.NaN;
                xy[i * 2 + 1] = Float.NaN;
            }
        }
        return xy;
    }

    private static void band(HudPainter p, float[] inner, float[] outer, int innerColor, int outerColor) {
        int n = inner.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            if (Float.isNaN(inner[i * 2]) || Float.isNaN(inner[j * 2]) || Float.isNaN(outer[i * 2]) || Float.isNaN(outer[j * 2])) {
                continue;
            }
            p.gradient(inner[i * 2], inner[i * 2 + 1], innerColor, outer[i * 2], outer[i * 2 + 1], outerColor,
                    outer[j * 2], outer[j * 2 + 1], outerColor, inner[j * 2], inner[j * 2 + 1], innerColor);
        }
    }

    private static void ground(HudPainter p, HudProjection projection, Shown s) {
        Vec3 base = s.marked.base();
        int color = s.marked.waypoint().color() | 0xFF000000;
        double reach = Math.max(1.0, base.distanceTo(projection.camera));
        double radius = Math.min(12.0, 84.0F * s.k / projection.unitsPerBlock(reach));
        float[] centre = new float[2];
        if (!projection.project(base.x, base.y + 0.02, base.z, centre)) {
            return;
        }
        float[] mid = circle(projection, base, radius * 0.55, 0, SEGMENTS);
        float[] edge = circle(projection, base, radius, 0, SEGMENTS);
        float[] glow = circle(projection, base, radius * 1.34, 0, SEGMENTS);

        // the disc: .8 at the middle, .47 at 55 %, .13 at the edge, and a glow past it
        float[] middle = new float[SEGMENTS * 2];
        for (int i = 0; i < SEGMENTS; i++) {
            middle[i * 2] = centre[0];
            middle[i * 2 + 1] = centre[1];
        }
        band(p, middle, mid, Ui6Color.withAlpha(color, 0.8F), Ui6Color.withAlpha(color, 0.47F));
        band(p, mid, edge, Ui6Color.withAlpha(color, 0.47F), Ui6Color.withAlpha(color, 0.13F));
        band(p, edge, glow, Ui6Color.withAlpha(color, 0.5F), Ui6Color.withAlpha(color, 0.0F));
        ringStroke(p, edge, Math.max(1.0F, 2.0F * s.k), HudStyle.surface(0.9F));

        // the dashed circle, one turn every 8 s
        double turn = (System.currentTimeMillis() % 8000L) / 8000.0 * Math.PI * 2;
        double dashed = radius * 0.74;
        double thick = radius * 6.0 / 84.0;
        for (int dash = 0; dash < 16; dash++) {
            double from = turn + Math.PI * 2 * dash / 16;
            double step = Math.PI * 2 / 16 * 0.55 / 3;
            float[] a = new float[2], b = new float[2], c = new float[2], d = new float[2];
            for (int i = 0; i < 3; i++) {
                double u = from + step * i, v = from + step * (i + 1);
                if (ground(projection, base, dashed - thick / 2, u, a) && ground(projection, base, dashed + thick / 2, u, b)
                        && ground(projection, base, dashed + thick / 2, v, c) && ground(projection, base, dashed - thick / 2, v, d)) {
                    int white = HudStyle.surface(0.97F);
                    p.gradient(a[0], a[1], white, b[0], b[1], white, c[0], c[1], white, d[0], d[1], white);
                }
            }
        }

        // four spikes on the dashed circle, at the screen's diagonals, bobbing
        double facing = Math.atan2(base.z - projection.camera.z, base.x - projection.camera.x);
        float bob = (float) (1.0 - Math.cos((System.currentTimeMillis() % 2600L) / 2600.0 * Math.PI * 2)) * 3.0F * s.k;
        float[] foot = new float[2];
        // far pair first
        for (int pair = 0; pair < 2; pair++) {
            for (int side = -1; side <= 1; side += 2) {
                double angle = facing + side * (pair == 0 ? Math.PI / 4 : Math.PI * 3 / 4);
                if (!ground(projection, base, radius * 0.74, angle, foot)) {
                    continue;
                }
                float tall = (pair == 0 ? 34.0F : 46.0F) * s.k;
                float half = 8.0F * s.k;
                float[] spike = {foot[0], foot[1] - tall - bob, foot[0] + half, foot[1] - bob, foot[0] - half, foot[1] - bob};
                p.polygon(spike, 3, HudStyle.surface(0.9F));
                p.stroke(spike, 3, Math.max(1.0F, 2.4F * s.k), color, true);
            }
        }
    }

    private static boolean ground(HudProjection projection, Vec3 base, double radius, double angle, float[] out) {
        return projection.project(base.x + Math.cos(angle) * radius, base.y + 0.04, base.z + Math.sin(angle) * radius, out);
    }

    /** A closed stroke that skips the parts behind the camera (no caps: the points are close together). */
    private static void ringStroke(HudPainter p, float[] xy, float width, int color) {
        int n = xy.length / 2;
        float[] segment = new float[4];
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            if (Float.isNaN(xy[i * 2]) || Float.isNaN(xy[j * 2])) {
                continue;
            }
            segment[0] = xy[i * 2];
            segment[1] = xy[i * 2 + 1];
            segment[2] = xy[j * 2];
            segment[3] = xy[j * 2 + 1];
            p.stroke(segment, 2, width, color, false);
        }
    }

    // ------------------------------------------------------------------------------------------------ labels

    private static void pill(HudPainter p, Shown s) {
        Waypoint waypoint = s.marked.waypoint();
        p.push();
        p.opacity(s.marked.alpha());
        p.translate(s.pillX, s.pillBottom);
        p.scale(s.pillScale, 0.0F, 0.0F);
        Ui6Canvas c = p.canvas();
        float left = -s.pillWidth / 2.0F;
        float top = -12.0F - PILL_HEIGHT;
        c.glass(left, top, s.pillWidth, PILL_HEIGHT, HudStyle.pillRadius(PILL_HEIGHT), HudStyle.dark());
        c.rect(-1.0F, -12.0F, 2.0F, 12.0F, HudStyle.onDark(0.75F));
        float middle = top + PILL_HEIGHT / 2.0F;
        float iconX = left + 10 + 13;
        c.circle(iconX, middle, 13, waypoint.color() | 0xFF000000);
        AtlasIcons.draw(c, p.pixels(), AtlasIcons.of(waypoint), iconX, middle, 14, HudStyle.onDark());
        float textX = iconX + 13 + 10;
        float nameSize = nameSize(), distanceSize = distanceSize();
        float name = p.text(HudStyle.light(), waypoint.name(), textX,
                middle - HudStyle.light().lineHeight(nameSize) / 2.0F, nameSize, HudStyle.onDark());
        p.text(HudStyle.light(), s.distance, textX + name + 10,
                middle - HudStyle.light().lineHeight(distanceSize) / 2.0F + 1, distanceSize, HudStyle.onDark(0.85F));
        p.pop();
    }

    private static boolean underCrosshair(HudProjection projection, Shown s) {
        float cx = projection.width() / 2.0F, cy = projection.height() / 2.0F;
        // near the beam
        float dx = s.topX - s.baseX, dy = s.topY - s.baseY;
        float length = dx * dx + dy * dy;
        float t = length < 1.0F ? 0.0F : Math.max(0.0F, Math.min(1.0F, ((cx - s.baseX) * dx + (cy - s.baseY) * dy) / length));
        if (Math.hypot(cx - s.baseX - dx * t, cy - s.baseY - dy * t) < 26.0F) {
            return true;
        }
        float half = s.pillWidth * s.pillScale / 2.0F;
        float top = s.pillBottom - tall(s);
        return cx > s.pillX - half && cx < s.pillX + half && cy > top && cy < s.pillBottom;
    }

    /** Beacons' "Edge arrows": off-screen waypoints point the way from the screen's edge. */
    private static void edgeArrow(HudPainter p, HudProjection projection, Shown s) {
        Vec3 base = s.marked.base();
        float[] direction = new float[2];
        projection.direction(base.x, base.y + 1.5, base.z, direction);
        float cx = projection.width() / 2.0F, cy = projection.height() / 2.0F;
        float t = Math.min((cx - 48.0F) / Math.max(1.0E-4F, Math.abs(direction[0])),
                (cy - 48.0F) / Math.max(1.0E-4F, Math.abs(direction[1])));
        float x = cx + direction[0] * t, y = cy + direction[1] * t;
        int color = s.marked.waypoint().color() | 0xFF000000;
        p.push();
        p.opacity(s.marked.alpha());
        float ux = direction[0], uy = direction[1];
        p.polygon(new float[]{x + ux * 24, y + uy * 24, x + ux * 15 - uy * 8, y + uy * 15 + ux * 8,
                x + ux * 15 + uy * 8, y + uy * 15 - ux * 8}, 3, HudStyle.surface());
        HudStyle.discShadow(p, x, y, 14);
        p.disc(x, y, 14, HudStyle.surface());
        p.disc(x, y, 12, color);
        Ui6Canvas c = p.canvas();
        AtlasIcons.draw(c, p.pixels(), AtlasIcons.of(s.marked.waypoint()), x, y, 13, HudStyle.onDark());
        HudStyle.shadowText(p, HudStyle.light(), s.distance, x - ux * 6, y + (uy > 0.5F ? -32 : 17), HudStyle.caption(),
                HudStyle.onDark());
        p.pop();
    }

    // ------------------------------------------------------------------------------------------------ party

    /** Where a party pill or ping label starts: clear of the compass and of the waypoint pills, above them when there is room. */
    private static float partyTop(List<Shown> shown, float left, float width, float wanted) {
        float ceiling = CompassStrip.clearBelow(left, left + width);
        float top = Math.max(wanted, ceiling);
        boolean down = false;
        boolean moved = true;
        for (int guard = 0; moved && guard < 8; guard++) {
            moved = false;
            for (Shown s : shown) {
                float half = s.pillWidth * s.pillScale / 2.0F;
                float pillTop = s.pillBottom - tall(s), pillEnd = s.pillBottom - 12.0F * s.pillScale;
                if (s.onScreen && left < s.pillX + half && left + width > s.pillX - half
                        && top < pillEnd && top + 30.0F > pillTop) {
                    float above = pillTop - 34.0F;
                    down |= above < ceiling;
                    top = down ? pillEnd + 4.0F : above;
                    moved = true;
                }
            }
        }
        return top;
    }

    private static void party(HudPainter p, HudProjection projection, ClientLevel level, float partial,
                              List<Shown> shown) {
        List<PartySource.Member> members = new ArrayList<>(PartySource.current().members());
        members.removeIf(member -> !member.dimension().equals(level.dimension()));
        members.sort(Comparator.comparingDouble((PartySource.Member m) -> m.pos().distanceToSqr(projection.camera)).reversed());
        float[] point = new float[2];
        java.util.Set<java.util.UUID> inView = new java.util.HashSet<>();
        for (PartySource.Member member : members) {
            // the entity, when the client has it, moves smoothly
            Player entity = level.getPlayerByUUID(member.uuid());
            Vec3 feet = entity != null ? entity.getPosition(partial) : member.pos();
            if (!projection.project(feet.x, feet.y + 2.4, feet.z, point)) {
                continue;
            }
            if (point[0] >= 0 && point[0] <= projection.width() && point[1] >= 0 && point[1] <= projection.height()) {
                inView.add(member.uuid());
            }
            String name = member.name();
            String distance = W2Services.formatDistance((int) Math.round(feet.distanceTo(projection.camera)));
            float size = HudStyle.text();
            float nameWidth = HudStyle.medium().width(name, size);
            float width = 4 + 22 + 8 + nameWidth + 8 + HudStyle.light().width(distance, size) + 12;
            float left = point[0] - width / 2.0F;
            float top = partyTop(shown, left, width, point[1] - 30 - 30);
            Ui6Canvas c = p.canvas();
            c.glass(left, top, width, 30, HudStyle.pillRadius(30), HudStyle.dark());
            // the stem, down to just above the head while the pill is over it
            float stem = point[1] - (top + 30);
            if (stem > 0.0F) {
                c.rect(point[0] - 1, top + 30, 2, Math.min(30.0F, stem), HudStyle.onDark(0.6F));
            }
            c.roundRect(left + 4, top + 4, 22, 22, HudStyle.headRadius(22), HudStyle.party());
            Heads.draw(p, member.uuid(), left + 6, top + 6, 18, HudStyle.headRadius(16));
            c = p.canvas();
            float textX = left + 4 + 22 + 8;
            p.text(HudStyle.medium(), name, textX, top + 15 - HudStyle.medium().lineHeight(size) / 2.0F, size,
                    HudStyle.onDark());
            p.text(HudStyle.light(), distance, textX + nameWidth + 8,
                    top + 15 - HudStyle.light().lineHeight(size) / 2.0F, size, HudStyle.onDark(0.82F));
        }
        PartySource.markOnScreen(inView);
    }

    /** Where a live ping of this dimension is on screen, or null. */
    private static float @Nullable [] pingPoint(HudProjection projection, PartySource.Ping ping, ClientLevel level) {
        if (System.currentTimeMillis() - ping.at() >= PartySource.Ping.SHOW_MS || !ping.dimension().equals(level.dimension())) {
            return null;
        }
        float[] point = new float[2];
        Vec3 pos = ping.pos();
        return projection.project(pos.x, pos.y + 0.1, pos.z, point) ? point : null;
    }

    private static float pingFade(long age) {
        return Math.min(1.0F, (PartySource.Ping.SHOW_MS - age) / 600.0F);
    }

    private static void ping(HudPainter p, HudProjection projection, PartySource.Ping ping, ClientLevel level) {
        float[] point = pingPoint(projection, ping, level);
        if (point == null) {
            return;
        }
        long age = System.currentTimeMillis() - ping.at();
        Vec3 pos = ping.pos();
        double reach = Math.max(1.0, pos.distanceTo(projection.camera));
        float k = (float) Math.max(0.45, Math.min(1.1, Math.pow(25.0 / reach, 0.4)));
        p.push();
        p.opacity(pingFade(age));
        // .pulse: a 150 px circle growing from .15 while it fades, three of them .7 s apart
        for (int i = 0; i < 3; i++) {
            long since = age - i * 700L;
            if (since < 0) {
                continue;
            }
            float t = since % 2200L / 2200.0F;
            float eased = 1.0F - (1.0F - t) * (1.0F - t);
            float radius = 75.0F * k * (0.15F + 0.85F * eased);
            float alpha = 0.9F * (1.0F - eased);
            int fill = Ui6Color.withAlpha(HudStyle.accent(), 0.18F * alpha);
            p.ring(point[0], point[1], 0, radius, fill, fill, false);
            int rim = Ui6Color.withAlpha(HudStyle.accent(), alpha);
            p.ring(point[0], point[1], radius - 4.0F * k, radius, rim, rim, true);
            int line = HudStyle.surface(alpha);
            p.ring(point[0], point[1], radius, radius + 1.5F, line, line, true);
        }
        p.disc(point[0], point[1], 6, HudStyle.surface());
        p.disc(point[0], point[1], 4, HudStyle.party());
        p.pop();
    }

    private static void pingLabel(HudPainter p, HudProjection projection, PartySource.Ping ping, ClientLevel level,
                                  List<Shown> shown) {
        float[] point = pingPoint(projection, ping, level);
        if (point == null) {
            return;
        }
        String text = JelloText.t("atlas.hud.pingedHere", "{0} pinged here", ping.name());
        float size = HudStyle.text();
        float width = HudStyle.medium().width(text, size) + 24;
        float left = point[0] - width / 2.0F;
        float top = partyTop(shown, left, width, point[1] - 48);
        p.push();
        p.opacity(pingFade(System.currentTimeMillis() - ping.at()));
        p.canvas().roundRect(left, top, width, 26, HudStyle.pillRadius(26), HudStyle.party());
        p.text(HudStyle.medium(), text, point[0], top + 13 - HudStyle.medium().lineHeight(size) / 2.0F, size,
                HudStyle.onDark(), Ui6Canvas.Align.CENTER);
        p.pop();
    }
}
