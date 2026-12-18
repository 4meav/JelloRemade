package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.route.RoutePlanner;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.impl.AutoWaypoints;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The route planner: the stops in order, the leg times on the map, the death shortcut and Baritone walking it. */
final class RouteView extends View {
    private static final float ROW = 46;
    private static final float LEG = 22;
    private float scroll;
    private int dragging = -1;
    private float dragY;
    private float dragStart;

    RouteView(AtlasScreen screen) {
        super(screen);
    }

    @Override
    String subtitle() {
        return JelloText.t("atlas.route.subtitle", "Route planner");
    }

    @Override
    void opened() {
        this.scroll = 0;
        this.dragging = -1;
        List<RouteSession.Stop> stops = this.screen.atlas.route().stops();
        if (stops.size() < 2) {
            return;
        }
        // show the whole route
        double minX = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double minZ = Double.MAX_VALUE;
        double maxZ = -Double.MAX_VALUE;
        for (RouteSession.Stop stop : stops) {
            if (stop.dim().equals(this.screen.dim)) {
                minX = Math.min(minX, stop.pos().getX());
                maxX = Math.max(maxX, stop.pos().getX());
                minZ = Math.min(minZ, stop.pos().getZ());
                maxZ = Math.max(maxZ, stop.pos().getZ());
            }
        }
        if (minX <= maxX) {
            this.screen.camera.center((minX + maxX) / 2 + 0.5, (minZ + maxZ) / 2 + 0.5);
            double zoom = Math.min(640 / Math.max(80, maxX - minX), 420 / Math.max(60, maxZ - minZ));
            this.screen.camera.jumpZoom(Math.min(2.4, zoom));
        }
    }

    private static @Nullable Waypoint death() {
        return AutoWaypoints.latestDeath();
    }

    // ------------------------------------------------------------------------------------------------ side

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        RouteSession route = this.screen.atlas.route();
        int count = route.stops().size();
        SideParts.title(p, x, y, "Route", count == 0 ? JelloText.t("atlas.route.noStops", "No stops") : count == 1 ? JelloText.t("atlas.route.stopOne", "1 stop") : JelloText.t("atlas.route.stopMany", "{0} stops", count), Style.accent(0.12F),
                Style.accentText());
        float top = y + 67;
        Waypoint death = death();
        if (death != null) {
            this.deathCard(p, death, x + 14, top, w - 30);
            top += 80;
        }
        this.screen.widgets.section(p, JelloText.t("atlas.route.stops", "Stops"), x + 20, top + 10);
        top += 22;
        float bottomCard = y + h - 143;
        float listHeight = (route.isEmpty() ? y + h - 20 : bottomCard - 10) - top;
        this.stops(p, route, x, top, w, listHeight);
        if (!route.isEmpty()) {
            this.walkCard(p, route, x + 14, bottomCard, w - 29, 128);
        }
    }

    private void deathCard(Paint p, Waypoint death, float x, float y, float w) {
        p.round(x, y, w, 70, 14, Style.danger(0.12F), 1, Style.danger(0.4F));
        SideParts.disc(p, x + 27, y + 35, 15, Style.danger(), "skull", 15);
        String time = death.name().startsWith("Death ") ? JelloText.t("atlas.route.youDied", "You died {0}", death.name().substring(6)) : death.name();
        p.mid(time, x + 54, y + 19, 14, Style.ink(), Paint.Weight.MEDIUM);
        Double distance = this.screen.distanceTo(death.pos(), death.dim());
        String away = distance == null ? JelloText.t("atlas.route.inThe", "in the {0}", com.mentalfrostbyte.jello.waypoint.impl.DimensionMath.displayName(death.dim()))
                : JelloText.t("atlas.route.fromYou", "{0} from you", AtlasScreen.meters(distance));
        p.mid(JelloText.t("atlas.route.deathAway", "{0} · your", away), x + 54, y + 36, 11.5F, Style.ink2(), Paint.Weight.LIGHT);
        p.mid(JelloText.t("atlas.route.itemsThere", "items are there"), x + 54, y + 51, 11.5F, Style.ink2(), Paint.Weight.LIGHT);
        this.screen.widgets.button(p, "route-back", x + w - 90, y + 20, 77, 30, null, JelloText.t("atlas.route.goBack", "Go back"), Ui6Widgets.ButtonKind.DANGER, () -> {
            GotoHandle handle = AutoWaypoints.goBack(death);
            this.screen.toast(handle.accepted() ? (W2Services.hasBaritone() ? JelloText.t("atlas.route.goingBack", "Going back") : JelloText.t("atlas.route.guidingBack", "Guiding back"))
                    : String.valueOf(handle.failureReason()));
        });
    }

    private void stops(Paint p, RouteSession route, float x, float top, float w, float height) {
        List<RouteSession.Stop> stops = route.stops();
        float content = stops.isEmpty() ? 30 : stops.size() * ROW + Math.max(0, stops.size() - 1) * LEG;
        content += 44;
        float max = Math.max(0, content - height);
        this.scroll = Math.max(0, Math.min(max, this.scroll));
        this.screen.hits.add("route-list", x, top, w, height)
                .scroll(amount -> this.scroll = Math.max(0, Math.min(max, this.scroll - (float) amount * ROW)));
        p.push();
        p.clip(x, top, w, height);
        float at = top - this.scroll;
        if (stops.isEmpty()) {
            p.mid(JelloText.t("atlas.route.emptyHint", "Right-click the map to add a stop."), x + 20, at + 14, 13, Style.ink3(), Paint.Weight.LIGHT);
            at += 30;
        }
        for (int i = 0; i < stops.size(); i++) {
            float row = at + i * (ROW + LEG);
            if (i > 0) {
                this.legRow(p, route, i - 1, x, row - LEG);
            }
            if (i != this.dragging) {
                this.stopRow(p, route, i, x, row, w, top, height);
            }
        }
        if (this.dragging > 0 && this.dragging < stops.size()) {
            float row = at + this.dragging * (ROW + LEG) + this.dragY - this.dragStart;
            p.shadow(x + 10, row, w - 20, ROW, 12, Style.Elevation.CARD);
            p.round(x + 10, row, w - 20, ROW, 12, Style.card());
            this.stopRow(p, route, this.dragging, x, row, w, top, height);
        }
        float buttons = at + (stops.isEmpty() ? 0 : stops.size() * ROW + (stops.size() - 1) * LEG) + 6;
        float bw = this.screen.widgets.button(p, "route-add", x + 20, buttons, 26, "plus", JelloText.t("atlas.route.addStop", "Add stop"), Ui6Widgets.ButtonKind.TONAL,
                () -> this.addMenu(x + 20, buttons + 30));
        p.push();
        if (route.stops().size() - route.next() < 2) {
            p.alpha(0.55F); // nothing to put in order yet
        }
        this.screen.widgets.button(p, "route-best", x + 28 + bw, buttons, 26, "sync", JelloText.t("atlas.route.bestOrder", "Best order"), Ui6Widgets.ButtonKind.TONAL,
                () -> {
                    TerrainStore store = this.screen.store();
                    if (store != null) {
                        route.bestOrder(store);
                    }
                });
        p.pop();
        p.pop();
    }

    private void stopRow(Paint p, RouteSession route, int i, float x, float y, float w, float top, float height) {
        List<RouteSession.Stop> stops = route.stops();
        RouteSession.Stop stop = stops.get(i);
        boolean done = i < route.next();
        boolean current = i == route.next();
        String id = "route-stop:" + i;
        if (current && i != this.dragging) {
            p.round(x + 10, y, w - 21, ROW, 12, Style.accent(0.18F));
        }
        for (int dot = 0; dot < 6; dot++) {
            p.circle(x + 25 + (dot % 2) * 5, y + 18 + (dot / 2) * 5, 1.4F, Style.ink3());
        }
        float cy = y + ROW / 2;
        if (done) {
            p.circle(x + 58, cy, 13, Style.success());
            p.icon("check", x + 51, cy - 7, 14, Style.onAccent(), 2.4F);
        } else {
            p.circle(x + 58, cy, 13, Style.accent());
            p.mid(Integer.toString(i + 1), x + 58, cy, 13, Style.onAccent(), Paint.Weight.BOLD, Ui6Canvas.Align.CENTER);
        }
        p.mid(p.fit(stop.name(), 15, Paint.Weight.MEDIUM, w - 150), x + 82, y + 16, 15, Style.ink(), Paint.Weight.MEDIUM);
        RouteSession.Leg leg = i > 0 && i - 1 < route.legs().size() ? route.legs().get(i - 1) : null;
        String note;
        String right;
        if (done) {
            note = i == 0 ? JelloText.t("atlas.route.start", "Start") : JelloText.t("atlas.route.arrived", "Arrived");
            right = JelloText.t("atlas.route.done", "Done");
        } else if (current) {
            double remaining = route.remaining(Minecraft.getInstance());
            note = leg == null ? (route.isPlanning() ? JelloText.t("atlas.route.planning", "Planning…") : JelloText.t("atlas.route.noWay", "No way there"))
                    : JelloText.t("atlas.route.leftEta", "{0} left · ETA {1}", AtlasScreen.meters(remaining),
                            AtlasScreen.clock(remaining / RoutePlanner.WALK));
            right = JelloText.t("atlas.route.now", "Now");
        } else {
            note = i == stops.size() - 1 ? JelloText.t("atlas.route.lastStop", "Last stop") : JelloText.t("atlas.route.thenOn", "Then on");
            right = leg == null ? "" : AtlasScreen.clock(leg.seconds());
        }
        p.mid(note, x + 82, y + 33, 12, Style.ink3(), Paint.Weight.LIGHT);
        p.mid(right, x + w - 27, cy, 13, Style.ink(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);

        float from = Math.max(y, top);
        float tall = Math.max(0, Math.min(y + ROW, top + height) - from);
        this.screen.hits.add(id, x, from, w, tall).click(() -> {
            this.screen.showDimension(stop.dim());
            this.screen.camera.center(stop.pos().getX() + 0.5, stop.pos().getZ() + 0.5);
        }).rightClick((a, b) -> this.screen.openMenu(a, b, List.of(new AtlasScreen.Item("close", JelloText.t("atlas.route.removeStop", "Remove stop"), () -> {
            TerrainStore store = this.screen.store();
            if (store != null) {
                route.remove(store, i);
            }
        })))).scroll(amount -> this.scroll -= (float) amount * ROW);
        if (i > 0) {
            this.screen.hits.add("route-grip:" + i, x + 14, from, 26, tall).drag(new Hits.Drag() {
                @Override
                public void move(float mx, float my) {
                    if (RouteView.this.dragging != i) {
                        RouteView.this.dragging = i;
                        RouteView.this.dragStart = my;
                    }
                    RouteView.this.dragY = my;
                }

                @Override
                public void end(float mx, float my) {
                    int to = i + Math.round((my - RouteView.this.dragStart) / (ROW + LEG));
                    RouteView.this.dragging = -1;
                    TerrainStore store = RouteView.this.screen.store();
                    if (store != null) {
                        route.move(store, i, Math.max(1, Math.min(route.stops().size() - 1, to)));
                    }
                }
            });
        }
    }

    private void legRow(Paint p, RouteSession route, int index, float x, float y) {
        for (float dash = y + 1; dash < y + LEG - 2; dash += 6) {
            p.rect(x + 57, dash, 1.6F, 3.5F, Style.accent(0.6F));
        }
        String text = JelloText.t("atlas.route.planning", "Planning…");
        String icon = "walk";
        if (index < route.legs().size()) {
            RouteSession.Leg leg = route.legs().get(index);
            text = AtlasScreen.meters(leg.distance()) + " · " + AtlasScreen.clock(leg.seconds());
            if (leg.segments().size() > 1) {
                icon = "portal";
            }
        } else if (route.problem() != null) {
            text = route.problem();
        }
        p.icon(icon, x + 71, y + 5, 12, Style.ink3(), 2);
        p.mid(text, x + 90, y + 11, 12, Style.ink3(), Paint.Weight.LIGHT);
    }

    /** Places to add: the waypoints of this dimension, nearest first, and home. */
    private void addMenu(float x, float y) {
        List<AtlasScreen.Item> items = new ArrayList<>();
        List<Waypoint> waypoints = new ArrayList<>(this.screen.waypoints(this.screen.dim));
        waypoints.removeIf(w -> w.type() == Waypoint.Type.LOGOUT);
        waypoints.sort(java.util.Comparator.comparingDouble(w -> {
            Double distance = this.screen.distanceTo(w.pos(), w.dim());
            return distance == null ? Double.MAX_VALUE : distance;
        }));
        for (Waypoint waypoint : waypoints.subList(0, Math.min(7, waypoints.size()))) {
            items.add(new AtlasScreen.Item(SideParts.listIcon(waypoint), waypoint.name(),
                    () -> this.screen.addStop(RouteSession.Stop.of(waypoint))));
        }
        if (items.isEmpty()) {
            this.screen.toast(JelloText.t("atlas.route.addHint", "Right-click the map to add a stop"));
            return;
        }
        this.screen.openMenu(x, y - 30 - items.size() * 34, items);
    }

    private void walkCard(Paint p, RouteSession route, float x, float y, float w, float h) {
        p.shadow(x, y, w, h, 14, Style.Elevation.CARD);
        p.round(x, y, w, h, 14, Style.card());
        boolean baritone = W2Services.hasBaritone();
        String chip = !baritone ? JelloText.t("atlas.route.guideOnly", "Guide only") : route.isGoing() ? JelloText.t("atlas.route.baritonePathing", "Baritone · pathing") : JelloText.t("atlas.route.baritoneReady", "Baritone · ready");
        int chipColor = baritone ? Style.accent() : Style.ink3();
        float cw = p.textWidth(chip, 11.5F, Paint.Weight.MEDIUM) + 30;
        p.round(x + 14, y + 13, cw, 22, 11, baritone ? Style.accent(0.12F) : Style.wash(0.08F));
        p.circle(x + 24.5F, y + 24, 3.5F, chipColor);
        p.mid(chip, x + 32, y + 24, 11.5F, baritone ? Style.accentText() : Style.ink2(), Paint.Weight.MEDIUM);
        int legs = route.stops().size() - 1;
        int leg = Math.min(route.next(), legs);
        p.mid(JelloText.t("atlas.route.legOf", "Leg {0} of {1}", leg, legs), x + w - 14, y + 24, 11.5F, Style.ink3(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);

        boolean arrived = route.next() >= route.stops().size();
        String title;
        double remaining = 0;
        double whole = 0;
        if (arrived) {
            title = JelloText.t("atlas.route.arrived", "Arrived");
        } else {
            title = route.isGoing() ? JelloText.t("atlas.route.goingTo", "Going to {0}", route.stops().get(route.next()).name())
                    : JelloText.t("atlas.route.next", "Next: {0}", route.stops().get(route.next()).name());
            if (route.next() - 1 < route.legs().size()) {
                remaining = route.remaining(Minecraft.getInstance());
                whole = route.legs().get(route.next() - 1).distance();
            }
        }
        p.mid(p.fit(title, 17, Paint.Weight.LIGHT, w - 110), x + 14, y + 54, 17, Style.ink(), Paint.Weight.LIGHT);
        if (whole > 0) {
            p.mid(JelloText.t("atlas.route.eta", "ETA {0}", AtlasScreen.clock(remaining / RoutePlanner.WALK)), x + w - 14, y + 54, 14, Style.ink(), Paint.Weight.MEDIUM,
                    Ui6Canvas.Align.RIGHT);
        }
        float progress = arrived ? 1 : whole > 0 ? (float) Math.max(0, Math.min(1, 1 - remaining / whole)) : 0;
        float shown = this.screen.widgets.ease("route-progress", "value", progress);
        p.round(x + 14, y + 72, w - 28, 6, 3, Style.wash(0.08F));
        if (shown > 0.001F) {
            p.round(x + 14, y + 72, Math.max(6, (w - 28) * shown), 6, 3, Style.accent());
        }
        p.mid(JelloText.t("atlas.route.total", "Total {0} · {1}", AtlasScreen.meters(route.totalDistance()), AtlasScreen.clock(route.totalSeconds())), x + 14, y + 103,
                12, Style.ink3(), Paint.Weight.LIGHT);
        float hubX = x + w - 74;
        this.screen.widgets.button(p, "route-hub", hubX, y + 89, 60, 28, null, JelloText.t("atlas.route.hub", "Hub »"), Ui6Widgets.ButtonKind.TONAL,
                AiScreens::openHub); // B5-AI: the Jello AI Hub
        if (route.isGoing()) {
            this.screen.widgets.button(p, "route-stop", hubX - 79, y + 89, 71, 28, "stop", JelloText.t("atlas.route.stop", "Stop"), Ui6Widgets.ButtonKind.DANGER, route::stop);
        } else {
            this.screen.widgets.button(p, "route-go", hubX - 79, y + 89, 71, 28, "play", JelloText.t("atlas.route.go", "Go"), Ui6Widgets.ButtonKind.PRIMARY, () -> {
                if (!route.go() && route.problem() != null) {
                    this.screen.toast(route.problem());
                }
            });
        }
    }

    // ------------------------------------------------------------------------------------------------ pane

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        RouteSession route = this.screen.atlas.route();
        MapPane map = this.screen.map;
        MapPane.Options options = new MapPane.Options();
        options.pins = false;
        options.buttons = true;
        options.coords = false;
        options.rightClick = pos -> this.screen.addStop(new RouteSession.Stop("Stop " + Math.max(1, route.stops().size()),
                this.screen.dim, pos, Style.accent()));
        map.draw(p, x, y, w, h, options);
        this.legPills(p, route);
        this.deathMarker(p);
        this.stopMarkers(p, route);
        this.titlePill(p, route, x + 16, y + 16, w - 160);
        map.coords(p, x + 16, y + h - 16, JelloText.t("atlas.route.coordsHint", "Right-click to add a stop"));
    }

    private void titlePill(Paint p, RouteSession route, float x, float y, float max) {
        if (route.isEmpty()) {
            String text = JelloText.t("atlas.route.pickPlace", "Pick a place to go: right-click the map");
            this.screen.widgets.pill(p, x, y, p.textWidth(text, 13, Paint.Weight.LIGHT) + 50, 34);
            p.icon("route", x + 13, y + 10, 14, Style.accent(), 2);
            p.mid(text, x + 37, y + 17, 13, Style.ink(), Paint.Weight.LIGHT);
            return;
        }
        StringBuilder names = new StringBuilder();
        for (RouteSession.Stop stop : route.stops()) {
            names.append(names.isEmpty() ? "" : " → ").append(stop.name());
        }
        String tail = "· " + JelloText.t("atlas.route.tail", "{0} · ETA {1}", AtlasScreen.meters(route.totalDistance()), AtlasScreen.clock(route.totalSeconds()));
        float tw = p.textWidth(tail, 13, Paint.Weight.LIGHT);
        String head = p.fit(names.toString(), 14, Paint.Weight.MEDIUM, max - tw - 60);
        float hw = p.textWidth(head, 14, Paint.Weight.MEDIUM);
        this.screen.widgets.pill(p, x, y, hw + tw + 57, 34);
        p.icon("route", x + 13, y + 10, 14, Style.accent(), 2);
        p.mid(head, x + 37, y + 17, 14, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(tail, x + 45 + hw, y + 17.5F, 13, Style.ink2(), Paint.Weight.LIGHT);
    }

    private void legPills(Paint p, RouteSession route) {
        for (int i = 0; i < route.legs().size(); i++) {
            for (RouteSession.Segment segment : route.legs().get(i).segments()) {
                if (segment.portal() || !segment.dim().equals(this.screen.dim) || segment.points().size() < 2 || segment.distance() < 40) {
                    continue;
                }
                int[] mid = segment.points().get(segment.points().size() / 2);
                String text = AtlasScreen.clock(segment.seconds());
                float tw = p.textWidth(text, 12, Paint.Weight.MEDIUM) + 16;
                float cx = this.screen.map.sx(mid[0] + 0.5);
                float cy = this.screen.map.sy(mid[1] + 0.5);
                p.shadow(cx - tw / 2, cy - 11, tw, 22, 11, Style.Elevation.CARD);
                p.round(cx - tw / 2, cy - 11, tw, 22, 11, i + 1 < route.next() ? Style.ink3() : Style.accent());
                p.mid(text, cx, cy, 12, Style.onAccent(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
            }
        }
    }

    private void stopMarkers(Paint p, RouteSession route) {
        List<RouteSession.Stop> stops = route.stops();
        for (int i = 0; i < stops.size(); i++) {
            RouteSession.Stop stop = stops.get(i);
            if (!stop.dim().equals(this.screen.dim)) {
                continue;
            }
            float cx = this.screen.map.sx(stop.pos().getX() + 0.5);
            float cy = this.screen.map.sy(stop.pos().getZ() + 0.5);
            boolean done = i < route.next();
            p.shadow(cx - 14, cy - 14, 28, 28, 14, Style.Elevation.CARD);
            p.circle(cx, cy, 14, Style.card());
            p.circle(cx, cy, 11, done ? Style.success() : Style.accent());
            if (done) {
                p.icon("check", cx - 6.5F, cy - 6.5F, 13, Style.onAccent(), 2.6F);
            } else {
                p.mid(Integer.toString(i + 1), cx, cy, 13, Style.onAccent(), Paint.Weight.BOLD, Ui6Canvas.Align.CENTER);
            }
            this.screen.widgets.label(p, stop.name(), cx + 20, cy, Style.card(0.93F), Style.ink());
        }
    }

    private void deathMarker(Paint p) {
        Waypoint death = death();
        if (death == null || !death.dim().equals(this.screen.dim)) {
            return;
        }
        MapPane map = this.screen.map;
        float cx = map.sx(death.pos().getX() + 0.5);
        float cy = map.sy(death.pos().getZ() + 0.5);
        Minecraft mc = Minecraft.getInstance();
        Double distance = this.screen.distanceTo(death.pos(), death.dim());
        if (mc.player != null && mc.level != null && mc.level.dimension().equals(this.screen.dim)) {
            float px = map.sx(mc.player.getX());
            float py = map.sy(mc.player.getZ());
            p.polyline(new float[] {px, cx}, new float[] {py, cy}, 2, 5, Style.onDark(0.8F), 6, 6);
            p.polyline(new float[] {px, cx}, new float[] {py, cy}, 2, 3, Style.danger(), 6, 6);
        }
        float[] xs = new float[25];
        float[] ys = new float[25];
        for (int i = 0; i < 25; i++) {
            xs[i] = cx + (float) Math.cos(i * Math.PI / 12) * 13;
            ys[i] = cy + (float) Math.sin(i * Math.PI / 12) * 13;
        }
        p.polyline(xs, ys, 25, 1.6F, Style.danger(), 4, 3);
        p.sprite(Icons.pin("death", Style.danger(), p.pixels()), cx - Icons.PIN_TIP_X, cy - Icons.PIN_TIP_Y, 1);
        String text = death.name() + (distance == null ? "" : " · " + AtlasScreen.meters(distance));
        float tw = p.textWidth(text, 12, Paint.Weight.MEDIUM) + 36;
        float left = cx + 20;
        float top = cy - 33;
        p.shadow(left, top, tw, 22, 11, Style.Elevation.CARD);
        p.round(left, top, tw, 22, 11, Style.danger());
        p.icon("skull", left + 10, top + 5, 12, Style.onAccent(), 2);
        p.mid(text, left + 27, top + 11, 12, Style.onAccent(), Paint.Weight.MEDIUM);
    }

    @Override
    boolean key(int key) {
        if (key == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN) {
            RouteSession route = this.screen.atlas.route();
            if (route.isGoing()) {
                route.stop();
            } else {
                route.go();
            }
            return true;
        }
        return false;
    }
}
