package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.atlas.data.TerrainSampler;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import com.mentalfrostbyte.jello.atlas.render.MapTextures;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.world.level.Level;

import java.util.List;

/** The Nether board: the floor below the roof, linked portals and the route through them, with the Overworld inset. */
final class NetherView extends View {
    private static final float INSET_W = 300;
    private static final float INSET_H = 202;

    NetherView(AtlasScreen screen) {
        super(screen);
    }

    @Override
    String subtitle() {
        return JelloText.t("atlas.dimension.nether", "Nether");
    }

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        SideParts.title(p, x, y, JelloText.t("atlas.dimension.nether", "Nether"), JelloText.t("atlas.nether.belowRoof", "Below the roof"), Style.portal(0.14F), Style.portalText());
        SideParts.dimensionChips(this.screen, p, x, y + 66);
        List<RouteSession.Portal> portals = RouteSession.portals();
        p.icon("portal", x + 20, y + 101, 13, Style.ink3(), 2);
        this.screen.widgets.section(p, JelloText.t("atlas.nether.linkedPortals", "Linked portals · {0}", portals.size()), x + 40, y + 108);
        float at = y + 119;
        if (portals.isEmpty()) {
            p.mid(JelloText.t("atlas.nether.walkThrough", "Walk through a portal and it shows up here."), x + 20, at + 14, 12, Style.ink3(), Paint.Weight.LIGHT);
            at += 30;
        }
        for (int i = 0; i < Math.min(3, portals.size()); i++) {
            RouteSession.Portal portal = portals.get(i);
            String id = "portal:" + i;
            SideParts.rowBackground(this.screen, p, id, x, at, w, 42, false);
            SideParts.disc(p, x + 33, at + 21, 14, Style.portal(), "portal", 14);
            p.mid(p.fit(portal.name(), 14, Paint.Weight.MEDIUM, w - 130), x + 58, at + 13, 14, Style.ink(), Paint.Weight.MEDIUM);
            String left = AtlasScreen.number(portal.overworld().getX()) + " · " + AtlasScreen.number(portal.overworld().getZ());
            float lw = p.mid(left, x + 58, at + 30, 11.5F, Style.ink3(), Paint.Weight.LIGHT);
            float aw = p.mid(" ⇄ ", x + 58 + lw, at + 30, 11.5F, Style.portal(), Paint.Weight.MEDIUM);
            p.mid(AtlasScreen.number(portal.nether().getX()) + " · " + AtlasScreen.number(portal.nether().getZ()), x + 58 + lw + aw,
                    at + 30, 11.5F, Style.ink3(), Paint.Weight.LIGHT);
            p.round(x + w - 51, at + 12, 30, 18, 9, Style.portal(0.14F));
            p.mid("÷ 8", x + w - 36, at + 21, 11, Style.portalText(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
            this.screen.hits.add(id, x, at, w, 42).click(() -> {
                this.screen.showDimension(Level.NETHER);
                this.screen.camera.center(portal.nether().getX() + 0.5, portal.nether().getZ() + 0.5);
            });
            at += 42;
        }
        float cardTop = at + 12;
        float cardBottom = y + h - 55;
        RouteSession route = this.screen.atlas.route();
        if (route.legs().isEmpty()) {
            this.waypoints(p, x, cardTop - 4, w, cardBottom - cardTop);
        } else {
            this.routeCard(p, route, x + 14, cardTop, w - 28, cardBottom - cardTop);
        }
        this.footer(p, route, x, y + h - 43, w);
    }

    /** With no route planned, the Nether's waypoints. */
    private void waypoints(Paint p, float x, float top, float w, float h) {
        List<Waypoint> waypoints = this.screen.waypoints(Level.NETHER);
        this.screen.widgets.section(p, JelloText.t("atlas.nether.waypoints", "Waypoints · {0}", waypoints.size()), x + 20, top + 10);
        float at = top + 22;
        for (Waypoint waypoint : waypoints) {
            if (at + 40 > top + h) {
                break;
            }
            String id = "nether-row:" + waypoint.id();
            SideParts.rowBackground(this.screen, p, id, x, at, w, 40, waypoint.id().equals(this.screen.selected));
            SideParts.disc(p, x + 33, at + 20, 13, waypoint.color(), SideParts.listIcon(waypoint), 13);
            p.mid(p.fit(waypoint.name(), 14, Paint.Weight.MEDIUM, w - 130), x + 58, at + 20, 14, Style.ink(), Paint.Weight.MEDIUM);
            Double distance = this.screen.distanceTo(waypoint.pos(), waypoint.dim());
            if (distance != null) {
                p.mid(AtlasScreen.meters(distance), x + w - 17, at + 20, 12, Style.ink2(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
            }
            this.screen.hits.add(id, x, at, w, 40).click(() -> this.screen.select(waypoint, true))
                    .rightClick((a, b) -> this.screen.waypointMenu(a, b, waypoint));
            at += 40;
        }
        if (waypoints.isEmpty()) {
            p.mid(JelloText.t("atlas.home.rightClickAdd", "Right-click the map to add one."), x + 20, at + 10, 12, Style.ink3(), Paint.Weight.LIGHT);
        }
    }

    private void routeCard(Paint p, RouteSession route, float x, float y, float w, float h) {
        p.shadow(x, y, w, h, 14, Style.Elevation.CARD);
        p.round(x, y, w, h, 14, Style.card());
        RouteSession.Stop target = route.stops().get(route.stops().size() - 1);
        p.mid(p.fit(target.name(), 17, Paint.Weight.LIGHT, w - 110), x + 14, y + 26, 17, Style.ink(), Paint.Weight.LIGHT);
        String eta = JelloText.t("atlas.nether.eta", "ETA {0}", AtlasScreen.clock(route.totalSeconds()));
        float ew = p.textWidth(eta, 12, Paint.Weight.MEDIUM) + 22;
        p.round(x + w - 14 - ew, y + 14, ew, 24, 12, Style.accent(0.12F));
        p.mid(eta, x + w - 14 - ew / 2, y + 26, 12, Style.accentText(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
        float at = y + 48;
        List<RouteSession.Segment> segments = route.legs().stream().flatMap(leg -> leg.segments().stream()).toList();
        int shown = Math.max(1, (int) ((h - 92) / 44));
        for (int i = 0; i < Math.min(shown, segments.size()); i++) {
            RouteSession.Segment segment = segments.get(i);
            int color = segment.portal() ? Style.portal() : i == segments.size() - 1 ? target.color() : Style.accent();
            SideParts.disc(p, x + 27, at + 16, 14, color, segment.portal() ? "portal" : "walk", 15);
            if (i + 1 < Math.min(shown, segments.size())) {
                for (float dash = at + 33; dash < at + 43; dash += 5) {
                    p.rect(x + 26.2F, dash, 1.6F, 3, Style.accent(0.5F));
                }
            }
            p.mid(p.fit(segment.title(), 14, Paint.Weight.MEDIUM, w - 100), x + 52, at + 9, 14, Style.ink(), Paint.Weight.MEDIUM);
            p.mid(segment.detail(), x + 52, at + 26, 12, Style.ink3(), Paint.Weight.LIGHT);
            p.mid(AtlasScreen.clock(segment.seconds()), x + w - 14, at + 9, 12, Style.ink2(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
            at += 44;
        }
        double saved = route.directSeconds() - route.totalSeconds();
        if (saved > 30) {
            float bottom = y + h;
            p.rect(x + 14, bottom - 50, w - 28, 1, Style.divider());
            p.icon("bolt", x + 14, bottom - 36, 13, Style.success(), 2);
            String amount = saved >= 90 ? JelloText.t("atlas.nether.minutes", "{0} min", Math.round(saved / 60))
                    : JelloText.t("atlas.nether.seconds", "{0} s", Math.round(saved));
            float lead = p.mid(JelloText.t("atlas.nether.savesAbout", "Saves about "), x + 36, bottom - 34, 12, Style.ink2(), Paint.Weight.LIGHT);
            float bold = p.mid(amount, x + 36 + lead, bottom - 34, 12, Style.ink(), Paint.Weight.MEDIUM);
            p.mid(JelloText.t("atlas.nether.againstWalking", " against walking it"), x + 36 + lead + bold, bottom - 34, 12, Style.ink2(), Paint.Weight.LIGHT);
            p.mid(JelloText.t("atlas.nether.inOverworld", "in the Overworld"), x + 36, bottom - 18, 12, Style.ink2(), Paint.Weight.LIGHT);
        }
    }

    private void footer(Paint p, RouteSession route, float x, float y, float w) {
        boolean baritone = W2Services.hasBaritone();
        String text = baritone ? JelloText.t("atlas.nether.baritoneReady", "Baritone ready") : JelloText.t("atlas.nether.guideOnly", "Guide only");
        float cw = p.textWidth(text, 13, Paint.Weight.LIGHT) + 34;
        p.round(x + 14, y + 3, cw, 28, 14, baritone ? Style.success(0.16F) : Style.wash(0.08F));
        p.circle(x + 28, y + 17, 3.5F, baritone ? Style.success() : Style.ink3());
        p.mid(text, x + 37, y + 17, 13, baritone ? Style.successText() : Style.ink2(), Paint.Weight.LIGHT);
        if (!route.isEmpty()) {
            this.screen.widgets.button(p, "nether-go", x + w - 89, y, 75, 34, route.isGoing() ? "stop" : "play",
                    route.isGoing() ? JelloText.t("atlas.screen.stop", "Stop") : JelloText.t("atlas.nether.go", "Go"), route.isGoing() ? Ui6Widgets.ButtonKind.DANGER : Ui6Widgets.ButtonKind.PRIMARY, () -> {
                        if (route.isGoing()) {
                            route.stop();
                        } else if (!route.go() && route.problem() != null) {
                            this.screen.toast(route.problem());
                        }
                    });
        }
    }

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        MapPane map = this.screen.map;
        MapPane.Options options = new MapPane.Options();
        options.buttons = true;
        options.coords = false;
        map.draw(p, x, y, w, h, options);

        // the band the Nether is mapped in
        String lead = JelloText.t("atlas.nether.sliceBand", "Slice Y {0}–{1}", TerrainSampler.NETHER_BOTTOM, TerrainSampler.NETHER_TOP);
        String rest = JelloText.t("atlas.nether.mappedBelowRoof", "· mapped below the roof");
        float lw = p.textWidth(lead, 13, Paint.Weight.MEDIUM);
        float total = 36 + lw + 6 + p.textWidth(rest, 13, Paint.Weight.LIGHT) + 14;
        float left = x + (w - total) / 2;
        p.round(left, y + 16, total, 30, 15, Style.darkFill(0.78F), 1, Style.onDark(0.2F));
        p.icon("layers", left + 13, y + 24, 14, Style.onAccent(), 2);
        p.mid(lead, left + 34, y + 31, 13, Style.onAccent(), Paint.Weight.MEDIUM);
        p.mid(rest, left + 40 + lw, y + 31, 13, Style.onDark(0.85F), Paint.Weight.LIGHT);

        this.routePill(p);
        this.inset(p, x + 16, y + h - INSET_H - 50);
        this.coords(p, x + 16 + INSET_W + 16, y + h - 16);
    }

    /** "87 m · 0:20" on the longest Nether stretch of the route. */
    private void routePill(Paint p) {
        for (RouteSession.Leg leg : this.screen.atlas.route().legs()) {
            for (RouteSession.Segment segment : leg.segments()) {
                if (segment.portal() || !segment.dim().equals(Level.NETHER) || segment.points().size() < 2) {
                    continue;
                }
                int[] mid = segment.points().get(segment.points().size() / 2);
                String text = Math.round(segment.distance()) + " m · " + AtlasScreen.clock(segment.seconds());
                float tw = p.textWidth(text, 12, Paint.Weight.MEDIUM) + 18;
                float cx = this.screen.map.sx(mid[0] + 0.5);
                float cy = this.screen.map.sy(mid[1] + 0.5);
                p.shadow(cx - tw / 2, cy - 11, tw, 22, 11, Style.Elevation.CARD);
                p.round(cx - tw / 2, cy - 11, tw, 22, 11, Style.accent());
                p.mid(text, cx, cy, 12, Style.onAccent(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
                return;
            }
        }
    }

    /** The Overworld around the linked portals, at an eighth of the scale, with each pair joined up. */
    private void inset(Paint p, float x, float y) {
        List<RouteSession.Portal> portals = RouteSession.portals();
        double cx = this.screen.camera.x * 8;
        double cz = this.screen.camera.z * 8;
        double span = 600;
        if (!portals.isEmpty()) {
            double minX = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double minZ = Double.MAX_VALUE;
            double maxZ = -Double.MAX_VALUE;
            for (RouteSession.Portal portal : portals) {
                minX = Math.min(minX, portal.overworld().getX());
                maxX = Math.max(maxX, portal.overworld().getX());
                minZ = Math.min(minZ, portal.overworld().getZ());
                maxZ = Math.max(maxZ, portal.overworld().getZ());
            }
            cx = (minX + maxX) / 2;
            cz = (minZ + maxZ) / 2;
            span = Math.max(240, Math.max(maxX - minX, (maxZ - minZ) * INSET_W / INSET_H) * 1.5);
        }
        double zoom = INSET_W / span;
        p.shadow(x, y, INSET_W, INSET_H, 14, Style.Elevation.POPOVER);
        p.round(x - 3, y - 3, INSET_W + 6, INSET_H + 6, 16, Style.card(0.9F));
        p.push();
        p.clip(x, y, INSET_W, INSET_H);
        p.rect(x, y, INSET_W, INSET_H, Style.voidColor());
        this.overworld(p, x, y, cx, cz, zoom);
        for (RouteSession.Leg leg : this.screen.atlas.route().legs()) {
            for (RouteSession.Segment segment : leg.segments()) {
                if (!segment.portal() && segment.dim().equals(Level.OVERWORLD)) {
                    int n = segment.points().size();
                    float[] xs = new float[n];
                    float[] ys = new float[n];
                    for (int i = 0; i < n; i++) {
                        xs[i] = (float) (x + INSET_W / 2 + (segment.points().get(i)[0] - cx) * zoom);
                        ys[i] = (float) (y + INSET_H / 2 + (segment.points().get(i)[1] - cz) * zoom);
                    }
                    p.polyline(xs, ys, n, 6, Style.card(0.9F), 0, 0);
                    p.polyline(xs, ys, n, 3.5F, Style.accent(), 7, 6);
                }
            }
        }
        p.pop();
        p.round(x + 10, y + 10, 100, 22, 11, Style.card(0.93F));
        p.mid(JelloText.t("atlas.nether.overworldX8", "Overworld · ×8"), x + 60, y + 21, 12, Style.ink(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
        for (RouteSession.Portal portal : portals) {
            float ox = (float) (x + INSET_W / 2 + (portal.overworld().getX() - cx) * zoom);
            float oy = (float) (y + INSET_H / 2 + (portal.overworld().getZ() - cz) * zoom);
            float nx = this.screen.map.sx(portal.nether().getX() + 0.5);
            float ny = this.screen.map.sy(portal.nether().getZ() + 0.5);
            p.polyline(new float[] {ox, nx}, new float[] {oy, ny}, 2, 1.6F, com.mentalfrostbyte.jello.ui6.Ui6Color.withAlpha(com.mentalfrostbyte.jello.ui6.Ui6Color.lighten(Style.portal(), 0.6F), 0.85F), 4, 5);
            p.circle(ox, oy, 6, Style.card());
            p.circle(ox, oy, 4, Style.portal());
        }
        if (!portals.isEmpty()) {
            p.round(x + INSET_W + 12, y + 6, 36, 20, 10, Style.card(0.93F));
            p.mid("÷ 8", x + INSET_W + 30, y + 16, 11, Style.ink(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
        }
        this.screen.hits.block("inset", x, y, INSET_W, INSET_H).click(() -> {
            this.screen.showDimension(Level.OVERWORLD);
        });
    }

    private void overworld(Paint p, float x, float y, double cx, double cz, double zoom) {
        if (this.screen.textures == null) {
            return;
        }
        AtlasRaster.Request request = AtlasRaster.Request.surface(RouteSession.dimensionId(Level.OVERWORLD));
        double pixels = zoom * p.pixels();
        int level = MapTextures.levelFor(pixels);
        int span = MapTextures.span(level);
        double left = cx - INSET_W / 2 / zoom;
        double top = cz - INSET_H / 2 / zoom;
        for (int tx = (int) Math.floor(left / span); tx <= (int) Math.floor((left + INSET_W / zoom) / span); tx++) {
            for (int tz = (int) Math.floor(top / span); tz <= (int) Math.floor((top + INSET_H / zoom) / span); tz++) {
                Ui6Texture texture = this.screen.textures.get(request, level, 1, tx, tz);
                if (texture != null) {
                    float size = (float) (span * zoom);
                    p.tile(texture, (float) (x + ((double) tx * span - left) * zoom), (float) (y + ((double) tz * span - top) * zoom),
                            size, size, 0, 0, 1, 1, 1);
                }
            }
        }
    }

    private void coords(Paint p, float left, float bottom) {
        MapPane map = this.screen.map;
        int bx;
        int bz;
        if (this.screen.hits.hover("map")) {
            bx = (int) Math.floor(map.worldX(this.screen.hits.mouseX()));
            bz = (int) Math.floor(map.worldZ(this.screen.hits.mouseY()));
        } else {
            bx = (int) Math.floor(this.screen.camera.x);
            bz = (int) Math.floor(this.screen.camera.z);
        }
        String nether = JelloText.t("atlas.nether.netherXZ", "Nether X {0}   Z {1}", AtlasScreen.number(bx), AtlasScreen.number(bz));
        String overworld = JelloText.t("atlas.nether.overworldEq", "= Overworld {0}, {1}", AtlasScreen.number(bx * 8), AtlasScreen.number(bz * 8));
        float nw = p.textWidth(nether, 13, Paint.Weight.LIGHT);
        float ow = p.textWidth(overworld, 13, Paint.Weight.LIGHT);
        this.screen.widgets.pill(p, left, bottom - 28, nw + ow + 43, 28);
        p.mid(nether, left + 12, bottom - 14, 13, Style.ink(), Paint.Weight.LIGHT);
        p.circle(left + 12 + nw + 9.5F, bottom - 14, 1.5F, Style.ink3());
        p.mid(overworld, left + 12 + nw + 19, bottom - 14, 13, Style.ink2(), Paint.Weight.LIGHT);
    }
}
