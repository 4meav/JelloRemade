package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.atlas.hud.gfx.PingBadge;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.network.ping.PingOptions;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudTextures;
import com.mentalfrostbyte.jello.atlas.hud.map.HudMapTexture;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.RouteOverlay;
import com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap;
import com.mentalfrostbyte.jello.module.impl.world.Timeline;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.timeline.TimelineRecorder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * MiniMap 2 as on the Hud board: a map turned with the view, round or square, with a white ring, the route, waypoints
 * and party heads on it, arrows on the edge to what is off it, a north marker, the view cone and player arrow, and the
 * coordinates pill under it. The Timeline module's trail shows on it too, as on the old minimap.
 *
 * <p>Drawn in 176 units (the board's) scaled into the old minimap's place and size in the left module column.
 */
final class MiniMapView {
    static final float SIZE = 176.0F;
    private static final float HALF = SIZE / 2.0F;
    private static final float COORDS_TOP = 181.0F;
    private static final float COORDS_HEIGHT = 22.0F;
    private static final int MAX_ARROWS = 4;

    private static final HudMapTexture MAP = new HudMapTexture();
    private static final HudStyle.Smooth ZOOM = new HudStyle.Smooth(12.0F);
    private static final HudStyle.Smooth CORNER = new HudStyle.Smooth(14.0F);

    // world -> map for this frame: the player at the centre, turned by angle
    private static float cos;
    private static float sin;
    private static float perBlock;
    private static double originX;
    private static double originZ;

    /** Where the map was last drawn, in board pixels (x, y, size). */
    private static final float[] PLACE = new float[3];
    private static long drawnAt;

    private MiniMapView() {
    }

    private static boolean drawn() {
        return System.currentTimeMillis() - drawnAt < 250L;
    }

    /** True when (x, y), board pixels, is on the map drawn this frame. */
    static boolean contains(float x, float y) {
        return drawn() && x >= PLACE[0] && y >= PLACE[1] && x <= PLACE[0] + PLACE[2] && y <= PLACE[1] + PLACE[2];
    }

    static void draw(HudPainter painter, MiniMap module, float partial) {
        int[] slot = module.hudSlot();
        if (slot == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        float ratio = (float) mc.getWindow().getWidth() / Math.max(1, SigmaFrame.getWindowWidth());
        // the column is laid out in Sigma units (window pixels)
        float toSigma = painter.unit() / ratio;
        float x = slot[0] / toSigma;
        float y = slot[1] / toSigma;
        float scale = module.hudSize() / (SIZE * toSigma);

        painter.push();
        painter.translate(x, y);
        painter.scale(scale, 0.0F, 0.0F);
        render(painter, module, module.atlas(), partial);
        painter.pop();

        PLACE[0] = x;
        PLACE[1] = y;
        PLACE[2] = SIZE * scale;
        drawnAt = System.currentTimeMillis();
    }

    private static void render(HudPainter p, MiniMap module, HudSettings settings, float partial) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        boolean round = settings.round();
        boolean rotate = settings.rotate.getCurrentValue();

        double px = Mth.lerp(partial, player.xo, player.getX());
        double py = Mth.lerp(partial, player.yo, player.getY());
        double pz = Mth.lerp(partial, player.zo, player.getZ());
        float yaw = player.getViewYRot(partial);
        float bearing = Mth.positiveModulo(yaw + 180.0F, 360.0F);
        float angle = rotate ? (float) Math.toRadians(-bearing) : 0.0F;
        cos = Mth.cos(angle);
        sin = Mth.sin(angle);
        perBlock = ZOOM.to(settings.zoom.getCurrentValue());
        originX = px;
        originZ = pz;
        float radius = CORNER.to(round ? HALF : HudStyle.mapRadius());

        Ui6Canvas c = p.canvas();
        c.shadow(-4, -4, SIZE + 8, SIZE + 8, radius + 4, HudStyle.mapShadow());
        c.roundRect(-4, -4, SIZE + 8, SIZE + 8, radius + 4, HudStyle.surface(0.92F));

        // ---- inside the map, clipped to its shape
        p.mask(0, 0, SIZE, SIZE, radius);
        int ground = HudMapTexture.EMPTY;
        p.gradient(0, 0, ground, SIZE, 0, ground, SIZE, SIZE, ground, 0, SIZE, ground);
        MAP.update(level, px, py, pz);
        if (MAP.view() != null) {
            double x0 = MAP.originX(), z0 = MAP.originZ();
            double x1 = x0 + HudMapTexture.BLOCKS, z1 = z0 + HudMapTexture.BLOCKS;
            float[] quad = {sx(x0, z0), sy(x0, z0), sx(x1, z0), sy(x1, z0), sx(x1, z1), sy(x1, z1), sx(x0, z1), sy(x0, z1)};
            p.image(MAP.view(), HudTextures.linear(), quad, new float[]{0, 0, 1, 0, 1, 1, 0, 1}, 0xFFFFFFFF);
        }
        // vignette: clear to 60 % of the way to the corner, then up to the vignette colour
        float corner = HALF * 1.4142F;
        int vignette = HudStyle.vignette();
        p.ring(HALF, HALF, corner * 0.6F, corner, Ui6Color.withAlpha(vignette, 0.0F), vignette, false);

        trail(p);
        if (settings.route.getCurrentValue()) {
            route(p);
        }
        List<Waypoint> off = new ArrayList<>();
        for (Waypoint waypoint : HudWaypoints.visible(level)) {
            double wx = waypoint.pos().getX() + 0.5, wz = waypoint.pos().getZ() + 0.5;
            float x = sx(wx, wz), y = sy(wx, wz);
            boolean home = AtlasIcons.of(waypoint).equals("home");
            if (inside(round, x, y, home ? 10.0F : 9.0F)) {
                marker(p, x, y, waypoint, home);
            } else {
                off.add(waypoint);
            }
        }
        if (module.showsOtherPlayers()) {
            var friends = Client.getInstance().friendManager;
            for (Player other : level.players()) {
                if (other == player || other.isSpectator() || other.isInvisibleTo(player)) {
                    continue;
                }
                Vec3 at = other.getPosition(partial);
                float x = sx(at.x, at.z), y = sy(at.x, at.z);
                if (inside(round, x, y, 5.0F)) {
                    boolean friend = friends != null && friends.isFriend(other);
                    p.disc(x, y, 4.0F, HudStyle.surface());
                    p.disc(x, y, 2.6F, friend ? HudStyle.party() : Ui6Color.withAlpha(HudStyle.ink(), 1.0F));
                }
            }
        }
        List<PartySource.Member> party = new ArrayList<>();
        if (settings.party.getCurrentValue()) {
            for (PartySource.Member member : PartySource.current().members()) {
                if (!member.dimension().equals(level.dimension())) {
                    continue;
                }
                float x = sx(member.pos().x, member.pos().z), y = sy(member.pos().x, member.pos().z);
                if (inside(round, x, y, 9.0F)) {
                    head(p, member, x, y);
                    p.mask(0, 0, SIZE, SIZE, radius);
                } else {
                    party.add(member);
                }
            }
            for (PartySource.Ping ping : PartySource.current().pings()) {
                long age = System.currentTimeMillis() - ping.at();
                if (age < PartySource.Ping.SHOW_MS && ping.dimension().equals(level.dimension())) {
                    pulse(p, sx(ping.pos().x, ping.pos().z), sy(ping.pos().x, ping.pos().z), age);
                }
            }
        }
        // Orbit pings: the same badges as in the world, pulsing; one off the map waits on the rim with an arrow
        List<PartySource.Mark> offPings = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (PartySource.Mark mark : PartySource.current().marks()) {
            if (!mark.dimension().equals(level.dimension()) || mark.kind() == PingKind.OMW) {
                continue;
            }
            float x = sx(mark.pos().x, mark.pos().z), y = sy(mark.pos().x, mark.pos().z);
            if (!inside(round, x, y, 10.0F)) {
                offPings.add(mark);
                continue;
            }
            if (!PingOptions.calm()) {
                float t = (now - mark.at()) % 1600L / 1600.0F;
                int rim = Ui6Color.withAlpha(mark.color(), 0.6F * (1.0F - t));
                p.ring(x, y, 8.0F + 10.0F * t, 9.5F + 10.0F * t, rim, rim, true);
            }
            PingBadge.draw(p.canvas(), p.pixels(), x, y, 16.0F * PingOptions.size().scale, mark.kind(), mark.color(),
                    mark.alpha(now));
            p.mask(0, 0, SIZE, SIZE, radius);
        }
        p.noMask();
        for (PartySource.Mark mark : offPings) {
            float x = sx(mark.pos().x, mark.pos().z), y = sy(mark.pos().x, mark.pos().z);
            float dx = x - HALF, dy = y - HALF;
            float length = (float) Math.hypot(dx, dy);
            if (length < 1.0F) {
                continue;
            }
            float[] at = edgePoint(round, dx / length, dy / length);
            edgeArrow(p, round, x, y, mark.color());
            PingBadge.draw(p.canvas(), p.pixels(), at[0] - dx / length * 14.0F, at[1] - dy / length * 14.0F, 15.0F,
                    mark.kind(), mark.color(), mark.alpha(now));
        }

        // ---- the view cone and you
        playerMark(p, rotate ? 0.0F : (float) Math.toRadians(bearing));

        // ---- on the edge
        if (settings.arrows.getCurrentValue()) {
            off.sort(Comparator.comparingDouble(w -> w.pos().distToCenterSqr(px, py, pz)));
            for (int i = 0; i < Math.min(MAX_ARROWS, off.size()); i++) {
                Waypoint w = off.get(i);
                edgeArrow(p, round, sx(w.pos().getX() + 0.5, w.pos().getZ() + 0.5),
                        sy(w.pos().getX() + 0.5, w.pos().getZ() + 0.5), w.color() | 0xFF000000);
            }
            for (PartySource.Member member : party) {
                edgeArrow(p, round, sx(member.pos().x, member.pos().z), sy(member.pos().x, member.pos().z),
                        HudStyle.party());
            }
        }
        if (settings.route.getCurrentValue()) {
            goal(p, round, px, pz);
        }
        if (settings.north.getCurrentValue()) {
            float[] at = edgePoint(round, sin, -cos);
            p.disc(at[0], at[1], 10.0F, HudStyle.surface(0.85F));
            p.disc(at[0], at[1], 8.5F, Ui6Color.withAlpha(HudStyle.dark().tint(), 0.78F));
            float size = HudStyle.small();
            p.text(HudStyle.medium(), "N", at[0], at[1] - HudStyle.medium().lineHeight(size) / 2.0F, size,
                    HudStyle.onDark(), Ui6Canvas.Align.CENTER);
        }
        if (settings.coordinates.getCurrentValue()) {
            coordinates(p, px, py, pz);
        }
    }

    private static float sx(double wx, double wz) {
        return HALF + (float) ((wx - originX) * cos - (wz - originZ) * sin) * perBlock;
    }

    private static float sy(double wx, double wz) {
        return HALF + (float) ((wx - originX) * sin + (wz - originZ) * cos) * perBlock;
    }

    private static boolean inside(boolean round, float x, float y, float margin) {
        float dx = x - HALF, dy = y - HALF, r = HALF - margin;
        return round ? dx * dx + dy * dy <= r * r : Math.abs(dx) <= r && Math.abs(dy) <= r;
    }

    /** The point 9 units inside the edge in the direction (ux, uy) from the centre. */
    private static float[] edgePoint(boolean round, float ux, float uy) {
        float reach = HALF - 9.0F;
        float t = reach;
        if (!round) {
            float corner = HudStyle.mapRadius();
            t = reach / Math.max(1.0E-4F, Math.max(Math.abs(ux), Math.abs(uy)));
            // keep clear of the rounded corners
            t = Math.min(t, (reach - corner + 9.0F) * 1.4142F + corner - 9.0F);
        }
        return new float[]{HALF + ux * t, HALF + uy * t};
    }

    /** The Timeline module's recent trail, when it is on for the minimap: fading with age. */
    private static void trail(HudPainter p) {
        int minutes = Timeline.miniMapMinutes();
        if (minutes <= 0) {
            return;
        }
        List<TimelineRecorder.Point> points = TimelineRecorder.points();
        long now = System.currentTimeMillis(), span = minutes * 60_000L;
        int from = points.size();
        while (from > 0 && points.get(from - 1).t() >= now - span) {
            from--;
        }
        float[] xy = new float[26];
        while (from < points.size() - 1) {
            int to = Math.min(points.size() - 1, from + 12);
            int count = 0;
            boolean seen = false;
            for (int i = from; i <= to; i++) {
                if (i > from && TimelineRecorder.gap(points.get(i - 1), points.get(i))) {
                    to = i - 1;
                    break;
                }
                TimelineRecorder.Point point = points.get(i);
                float x = sx(point.x(), point.z()), y = sy(point.x(), point.z());
                seen |= Math.abs(x - HALF) < SIZE && Math.abs(y - HALF) < SIZE;
                xy[count * 2] = x;
                xy[count * 2 + 1] = y;
                count++;
            }
            if (count >= 2 && seen) {
                float age = (float) (now - points.get((from + to) / 2).t()) / span;
                p.stroke(xy, count, 2.0F, HudStyle.surface((0.2F + 0.7F * (1.0F - MthCompat.clamp(age, 0.0F, 1.0F))) * 0.9F),
                        false);
            }
            from = Math.max(to, from + 1);
        }
    }

    private static void route(HudPainter p) {
        if (AiMiniMap.draws()) { // B5-AI: a Jello AI job's route, once, in Jello AI's look
            AiMiniMap.draw(p, MiniMapView::sx, MiniMapView::sy);
            return;
        }
        RouteOverlay.Route route = RouteOverlay.current();
        if (route == null || route.points().size() < 2) {
            return;
        }
        List<Vec3> points = route.points();
        float[] xy = new float[points.size() * 2 + 2];
        int n = 0;
        float lastX = Float.NaN, lastY = Float.NaN;
        for (Vec3 point : points) {
            float x = sx(point.x, point.z), y = sy(point.x, point.z);
            // thin the path: a long route has a point every block
            if (Float.isNaN(lastX) || Math.hypot(x - lastX, y - lastY) > 3.0F) {
                xy[n * 2] = x;
                xy[n * 2 + 1] = y;
                lastX = x;
                lastY = y;
                n++;
            }
            if (n > 1 && Math.hypot(x - HALF, y - HALF) > SIZE) {
                break;
            }
        }
        p.stroke(xy, n, 6.0F, HudStyle.surface(), false);
        p.stroke(xy, n, 3.4F, HudStyle.accent(), false);
    }

    /** The route's goal: a dot on the map, or an edge arrow with the distance beside it. */
    private static void goal(HudPainter p, boolean round, double px, double pz) {
        Vec3 goal = AiMiniMap.goal(RouteOverlay.goal()); // B5-AI: Jello AI's goal while it draws its route
        if (goal == null) {
            return;
        }
        float x = sx(goal.x, goal.z), y = sy(goal.x, goal.z);
        if (inside(round, x, y, 6.0F)) {
            p.disc(x, y, 7.0F, HudStyle.surface());
            p.disc(x, y, 4.6F, HudStyle.accent());
            return;
        }
        edgeArrow(p, round, x, y, HudStyle.accent());
        float ux = x - HALF, uy = y - HALF;
        float length = (float) Math.sqrt(ux * ux + uy * uy);
        ux /= length;
        uy /= length;
        float[] at = edgePoint(round, ux, uy);
        String distance = W2Services.formatDistance((int) Math.round(Math.hypot(goal.x - px, goal.z - pz)));
        float size = HudStyle.small();
        float width = HudStyle.light().width(distance, size) + 10.0F;
        float tx = at[0] - ux * (14.0F + width / 2.0F) - width / 2.0F, ty = at[1] - uy * 22.0F - 8.0F;
        Ui6Canvas c = p.canvas();
        c.roundRect(tx, ty, width, 16, HudStyle.pillRadius(16), HudStyle.surface(0.9F));
        p.text(HudStyle.light(), distance, tx + width / 2.0F, ty + 8 - HudStyle.light().lineHeight(size) / 2.0F, size,
                HudStyle.accent(), Ui6Canvas.Align.CENTER);
    }

    private static void marker(HudPainter p, float x, float y, Waypoint waypoint, boolean home) {
        float r = home ? 9.0F : 8.0F;
        HudStyle.discShadow(p, x, y, r);
        p.disc(x, y, r, HudStyle.surface());
        p.disc(x, y, r - 2.0F, waypoint.color() | 0xFF000000);
        AtlasIcons.draw(p.canvas(), p.pixels(), AtlasIcons.of(waypoint), x, y, home ? 10.0F : 9.0F, HudStyle.onDark());
    }

    private static void head(HudPainter p, PartySource.Member member, float x, float y) {
        p.noMask();
        Ui6Canvas c = p.canvas();
        c.shadow(x - 8, y - 8, 16, 16, HudStyle.headRadius(16), HudStyle.markerShadow());
        c.roundRect(x - 8, y - 8, 16, 16, HudStyle.headRadius(16), HudStyle.party());
        Heads.draw(p, member.uuid(), x - 6, y - 6, 12, HudStyle.headRadius(10));
    }

    /** The "ping here" rings (the party board's pulse). */
    static void pulse(HudPainter p, float x, float y, long ageMillis) {
        int accent = HudStyle.accent();
        for (int i = 0; i < 3; i++) {
            float t = ((ageMillis - i * 700L) % 2200L) / 2200.0F;
            if (t < 0.0F) {
                continue;
            }
            float eased = 1.0F - (1.0F - t) * (1.0F - t);
            float radius = 4.0F + 20.0F * eased;
            float alpha = 0.9F * (1.0F - eased);
            int fill = Ui6Color.withAlpha(accent, alpha * 0.2F);
            int rim = Ui6Color.withAlpha(accent, alpha);
            p.ring(x, y, 0, radius, fill, fill, false);
            p.ring(x, y, radius - 1.6F, radius, rim, rim, true);
        }
        p.disc(x, y, 4.5F, HudStyle.surface());
        p.disc(x, y, 3.0F, HudStyle.party());
    }

    /** The view cone and the player arrow, turned by {@code heading} radians (0 = up). */
    private static void playerMark(HudPainter p, float heading) {
        float hc = Mth.cos(heading), hs = Mth.sin(heading);
        // cone: apex 4 units above the centre, 60 wide at 60 up, fading out at 48
        float ax = HALF + 4.0F * hs, ay = HALF - 4.0F * hc;
        float spread = (float) Math.atan2(30.0, 60.0);
        float previousX = 0, previousY = 0;
        int near = HudStyle.surface(0.5F), far = HudStyle.surface(0.0F);
        for (int i = 0; i <= 8; i++) {
            float a = heading - spread + spread * 2.0F * i / 8.0F;
            float x = ax + Mth.sin(a) * 48.0F, y = ay - Mth.cos(a) * 48.0F;
            if (i > 0) {
                p.triangle(ax, ay, near, previousX, previousY, far, x, y, far);
            }
            previousX = x;
            previousY = y;
        }
        // arrow: 18 x 20, points (50% 0, 100% 100%, 50% 78%, 0 100%) about the centre
        float[][] shape = {{0, -10}, {9, 10}, {0, 5.6F}, {-9, 10}};
        float[] xy = new float[8];
        float[] shadow = new float[8];
        for (int i = 0; i < 4; i++) {
            xy[i * 2] = HALF + shape[i][0] * hc - shape[i][1] * hs;
            xy[i * 2 + 1] = HALF + shape[i][0] * hs + shape[i][1] * hc;
            shadow[i * 2] = xy[i * 2];
            shadow[i * 2 + 1] = xy[i * 2 + 1] + 1.5F;
        }
        p.polygon(shadow, 4, HudStyle.shade(0.4F));
        p.stroke(shadow, 4, 1.6F, HudStyle.shade(0.2F), true);
        p.polygon(xy, 4, HudStyle.accent());
    }

    private static void edgeArrow(HudPainter p, boolean round, float targetX, float targetY, int color) {
        float ux = targetX - HALF, uy = targetY - HALF;
        float length = (float) Math.sqrt(ux * ux + uy * uy);
        if (length < 1.0E-3F) {
            return;
        }
        ux /= length;
        uy /= length;
        float[] at = edgePoint(round, ux, uy);
        HudStyle.discShadow(p, at[0], at[1], 10.0F);
        p.disc(at[0], at[1], 10.0F, HudStyle.surface());
        p.disc(at[0], at[1], 8.4F, color);
        // the board's arrowhead, M10 4.5 14.6 13 10 10.8 5.4 13z in a 20 box, pointing outward
        float[][] head = {{0, -5.5F}, {4.6F, 3.0F}, {0, 0.8F}, {-4.6F, 3.0F}};
        float[] xy = new float[8];
        for (int i = 0; i < 4; i++) {
            // rotate "up" onto (ux, uy)
            xy[i * 2] = at[0] - head[i][0] * uy - head[i][1] * ux;
            xy[i * 2 + 1] = at[1] + head[i][0] * ux - head[i][1] * uy;
        }
        p.polygon(xy, 4, HudStyle.onDark());
    }

    private static void coordinates(HudPainter p, double x, double y, double z) {
        Ui6Canvas c = p.canvas();
        c.glass(8, COORDS_TOP, SIZE - 16, COORDS_HEIGHT, HudStyle.pillRadius(COORDS_HEIGHT), HudStyle.dark());
        String text = "X " + number(x) + "  Y " + number(y) + "  Z " + number(z);
        float size = HudStyle.caption() + 3.0F;
        float width = HudStyle.light().width(text, size);
        if (width > SIZE - 26) {
            size *= (SIZE - 26) / width;
        }
        p.text(HudStyle.light(), text, HALF, COORDS_TOP + COORDS_HEIGHT / 2.0F - HudStyle.light().lineHeight(size) / 2.0F,
                size, HudStyle.onDark(), Ui6Canvas.Align.CENTER);
    }

    private static String number(double value) {
        int block = Mth.floor(value);
        return block < 0 ? "−" + -block : Integer.toString(block);
    }
}
