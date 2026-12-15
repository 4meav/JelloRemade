package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudTextures;
import com.mentalfrostbyte.jello.atlas.hud.map.HudMapTexture;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.RouteOverlay;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * MiniMap 2 as on the Hud board: a 176 unit map turned with the view, round or square, with a white ring, the route,
 * waypoints and party heads on it, arrows on the edge to what is off it, a north marker, the view cone and player
 * arrow, and the coordinates pill under it.
 */
final class MiniMapView {
    static final float SIZE = 176.0F;
    private static final float HALF = SIZE / 2.0F;
    private static final float RIGHT = 28.0F;
    private static final float TOP = 20.0F;
    private static final float COORDS_TOP = 188.0F;
    private static final float SQUARE_RADIUS = 22.0F;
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

    /** Where the map was last drawn, in logical units (x, y, size), for clicks; size 0 when not drawn. */
    private static final float[] PLACE = new float[3];
    private static long drawnAt;

    private MiniMapView() {
    }

    /** True when (x, y), logical units, is on the map drawn this frame. */
    static boolean contains(float x, float y) {
        return System.currentTimeMillis() - drawnAt < 250L && x >= PLACE[0] && y >= PLACE[1]
                && x <= PLACE[0] + PLACE[2] && y <= PLACE[1] + PLACE[2];
    }

    static void draw(HudPainter painter, MiniMap module, float partial) {
        Minecraft mc = Minecraft.getInstance();
        ModuleHudElement element = module.hudElement();
        if (!element.isShown()) {
            return;
        }
        HudSettings settings = module.atlas();
        float unit = painter.unit();
        float ratio = (float) mc.getWindow().getWidth() / Math.max(1, SigmaFrame.getWindowWidth());
        float logicalWidth = mc.getWindow().getWidth() / unit;
        float defaultX = logicalWidth - RIGHT - SIZE;
        float height = settings.coordinates.getCurrentValue() ? COORDS_TOP + 26.0F : SIZE;

        // the HUD editor works in Sigma units (window pixels)
        float toSigma = unit / ratio;
        element.track(Math.round(defaultX * toSigma), Math.round(TOP * toSigma), Math.round(SIZE * toSigma),
                Math.round(height * toSigma));
        float x = defaultX;
        float y = TOP;
        if (element.isMoved()) {
            x = element.currentX() / toSigma;
            y = element.currentY() / toSigma;
        }
        float scale = HudLayoutStore.scaleOf(element.id());

        painter.push();
        painter.translate(x, y);
        if (scale != 1.0F) {
            painter.scale(scale, 0.0F, 0.0F);
        }
        render(painter, module, settings, partial);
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
        float radius = CORNER.to(round ? HALF : SQUARE_RADIUS);

        Ui6Canvas c = p.canvas();
        c.shadow(-4, -4, SIZE + 8, SIZE + 8, radius + 4, new ShadowStyle(0, 14, 34, 0, 0x80000000));
        c.roundRect(-4, -4, SIZE + 8, SIZE + 8, radius + 4, HudStyle.white(0.92F));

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
        // vignette: clear to 60 % of the way to the corner, then up to rgba(8,14,28,.28)
        float corner = HALF * 1.4142F;
        p.ring(HALF, HALF, corner * 0.6F, corner, 0x00080E1C, 0x47080E1C, false);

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
                    p.disc(x, y, 4.0F, HudStyle.WHITE);
                    p.disc(x, y, 2.6F, friend ? HudStyle.PARTY : 0xFF4C4D55);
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
        p.noMask();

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
                edgeArrow(p, round, sx(member.pos().x, member.pos().z), sy(member.pos().x, member.pos().z), HudStyle.PARTY);
            }
        }
        if (settings.route.getCurrentValue()) {
            Vec3 goal = RouteOverlay.goal();
            if (goal != null) {
                float x = sx(goal.x, goal.z), y = sy(goal.x, goal.z);
                if (inside(round, x, y, 6.0F)) {
                    p.disc(x, y, 7.0F, HudStyle.WHITE);
                    p.disc(x, y, 4.6F, HudStyle.BLUE);
                } else {
                    edgeArrow(p, round, x, y, HudStyle.BLUE);
                }
            }
        }
        if (settings.north.getCurrentValue()) {
            float[] at = edgePoint(round, sin, -cos);
            p.disc(at[0], at[1], 10.0F, HudStyle.white(0.85F));
            p.disc(at[0], at[1], 8.5F, 0xC7121826);
            Ui6Canvas over = p.canvas();
            over.text(HudStyle.medium(), "N", at[0], at[1] - HudStyle.medium().lineHeight(11) / 2.0F, 11, HudStyle.WHITE,
                    Ui6Canvas.Align.CENTER);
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
            t = reach / Math.max(1.0E-4F, Math.max(Math.abs(ux), Math.abs(uy)));
            // keep clear of the rounded corners
            t = Math.min(t, (reach - SQUARE_RADIUS + 9.0F) * 1.4142F + SQUARE_RADIUS - 9.0F);
        }
        return new float[]{HALF + ux * t, HALF + uy * t};
    }

    private static void route(HudPainter p) {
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
        p.stroke(xy, n, 6.0F, HudStyle.WHITE, false);
        p.stroke(xy, n, 3.4F, HudStyle.BLUE, false);
    }

    private static void marker(HudPainter p, float x, float y, Waypoint waypoint, boolean home) {
        float r = home ? 9.0F : 8.0F;
        HudStyle.discShadow(p, x, y, r, 2.0F, 5.0F, 0.45F);
        p.disc(x, y, r, HudStyle.WHITE);
        p.disc(x, y, r - 2.0F, waypoint.color() | 0xFF000000);
        AtlasIcons.draw(p.canvas(), p.pixels(), AtlasIcons.of(waypoint), x, y, home ? 10.0F : 9.0F, HudStyle.WHITE);
    }

    private static void head(HudPainter p, PartySource.Member member, float x, float y) {
        p.noMask();
        Ui6Canvas c = p.canvas();
        c.shadow(x - 8, y - 8, 16, 16, 5, new ShadowStyle(0, 2, 5, 0, 0x80000000));
        c.roundRect(x - 8, y - 8, 16, 16, 5, HudStyle.PARTY);
        Heads.draw(p, member.uuid(), x - 6, y - 6, 12, 3);
    }

    /** The "ping here" rings (the party board's pulse). */
    static void pulse(HudPainter p, float x, float y, long ageMillis) {
        for (int i = 0; i < 3; i++) {
            float t = ((ageMillis - i * 700L) % 2200L) / 2200.0F;
            if (t < 0.0F) {
                continue;
            }
            float eased = 1.0F - (1.0F - t) * (1.0F - t);
            float radius = 4.0F + 20.0F * eased;
            float alpha = 0.9F * (1.0F - eased);
            p.ring(x, y, 0, radius, Ui6Color.withAlpha(HudStyle.BLUE, alpha * 0.2F), Ui6Color.withAlpha(HudStyle.BLUE, alpha * 0.2F), false);
            p.ring(x, y, radius - 1.6F, radius, Ui6Color.withAlpha(HudStyle.BLUE, alpha), Ui6Color.withAlpha(HudStyle.BLUE, alpha), true);
        }
        p.disc(x, y, 4.5F, HudStyle.WHITE);
        p.disc(x, y, 3.0F, HudStyle.PARTY);
    }

    /** The view cone and the player arrow, turned by {@code heading} radians (0 = up). */
    private static void playerMark(HudPainter p, float heading) {
        float hc = Mth.cos(heading), hs = Mth.sin(heading);
        // cone: apex 4 units above the centre, 60 wide at 60 up, fading out at 48
        float ax = HALF + 4.0F * hs, ay = HALF - 4.0F * hc;
        float spread = (float) Math.atan2(30.0, 60.0);
        float previousX = 0, previousY = 0;
        for (int i = 0; i <= 8; i++) {
            float a = heading - spread + spread * 2.0F * i / 8.0F;
            float x = ax + Mth.sin(a) * 48.0F, y = ay - Mth.cos(a) * 48.0F;
            if (i > 0) {
                p.triangle(ax, ay, 0x80FFFFFF, previousX, previousY, 0x00FFFFFF, x, y, 0x00FFFFFF);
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
        p.polygon(shadow, 4, 0x66000000);
        p.stroke(shadow, 4, 1.6F, 0x33000000, true);
        p.polygon(xy, 4, HudStyle.BLUE);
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
        HudStyle.discShadow(p, at[0], at[1], 10.0F, 2.0F, 5.0F, 0.4F);
        p.disc(at[0], at[1], 10.0F, HudStyle.WHITE);
        p.disc(at[0], at[1], 8.4F, color);
        // the board's arrowhead, M10 4.5 14.6 13 10 10.8 5.4 13z in a 20 box, pointing outward
        float[][] head = {{0, -5.5F}, {4.6F, 3.0F}, {0, 0.8F}, {-4.6F, 3.0F}};
        float[] xy = new float[8];
        for (int i = 0; i < 4; i++) {
            // rotate "up" onto (ux, uy)
            xy[i * 2] = at[0] - head[i][0] * uy - head[i][1] * ux;
            xy[i * 2 + 1] = at[1] + head[i][0] * ux - head[i][1] * uy;
        }
        p.polygon(xy, 4, HudStyle.WHITE);
    }

    private static void coordinates(HudPainter p, double x, double y, double z) {
        Ui6Canvas c = p.canvas();
        c.glass(8, COORDS_TOP, SIZE - 16, 26, 13, HudStyle.DARK);
        String text = "X " + number(x) + "  Y " + number(y) + "  Z " + number(z);
        float size = 12.0F;
        float width = HudStyle.light().width(text, size);
        if (width > SIZE - 26) {
            size *= (SIZE - 26) / width;
        }
        c.text(HudStyle.light(), text, HALF, COORDS_TOP + 13 - HudStyle.light().lineHeight(size) / 2.0F, size,
                HudStyle.WHITE, Ui6Canvas.Align.CENTER);
    }

    private static String number(double value) {
        int block = Mth.floor(value);
        return block < 0 ? "−" + -block : Integer.toString(block);
    }
}
