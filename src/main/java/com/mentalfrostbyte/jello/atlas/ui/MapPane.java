package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.hud.AtlasHudPanelScreen;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import com.mentalfrostbyte.jello.atlas.render.MapTextures;
import com.mentalfrostbyte.jello.atlas.render.Mesh;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.RouteOverlay;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The flat map: terrain, layers, pins, players, the route and the map's own controls. */
final class MapPane {
    /** What a right-click on a spot offers. Every one has "Add waypoint". */
    enum SpotMenu {
        /** Jello AI's menu with its Go to panel where it can take it, else the Atlas's own. */
        GO,
        /** The Route board: the stop first, and the board stays. */
        ROUTE,
        /** A board picking an area: only what leaves the area as it is. */
        KEEP
    }

    /** What a board wants drawn on the map. */
    static final class Options {
        boolean pins = true;
        boolean players = true;
        boolean buttons;
        boolean zoom = true;
        boolean coords = true;
        boolean scale = true;
        boolean toggle = true;
        boolean interactive = true;
        boolean route = true;
        /** The card over the selected waypoint. */
        boolean callout = true;
        /** Replaces the coordinate pill's second half. */
        @Nullable String coordsTail;
        /** Told where the right-click menu opens. */
        java.util.function.@Nullable Consumer<BlockPos> menuOpened;
        SpotMenu menu = SpotMenu.GO;
    }

    private record Shown(AtlasRaster.Request request, long since) {
    }

    private record Rect(float x, float y, float w, float h) {
        boolean overlaps(Rect o) {
            return this.x < o.x + o.w && o.x < this.x + this.w && this.y < o.y + o.h && o.y < this.y + this.h;
        }
    }

    private final AtlasScreen screen;
    private float x;
    private float y;
    private float w;
    private float h;
    private Shown current;
    private Shown previous;
    private Options options = new Options();
    private float dragX;
    private float dragY;
    private boolean dragMoved;
    private long biomeAt;
    private List<Object[]> biomeLabels = List.of();
    private int biomeCount;
    /** Land predicted from the world seed. */
    final SeedLayer seed;

    MapPane(AtlasScreen screen) {
        this.screen = screen;
        this.seed = new SeedLayer(screen, this);
    }

    float sx(double worldX) {
        return (float) (this.x + this.w / 2 + (worldX - this.screen.camera.x) * this.screen.camera.zoom);
    }

    float sy(double worldZ) {
        return (float) (this.y + this.h / 2 + (worldZ - this.screen.camera.z) * this.screen.camera.zoom);
    }

    double worldX(float sx) {
        return this.screen.camera.x + (sx - this.x - this.w / 2) / this.screen.camera.zoom;
    }

    double worldZ(float sy) {
        return this.screen.camera.z + (sy - this.y - this.h / 2) / this.screen.camera.zoom;
    }

    BlockPos blockAt(float px, float py) {
        int bx = (int) Math.floor(this.worldX(px));
        int bz = (int) Math.floor(this.worldZ(py));
        return new BlockPos(bx, this.screen.surfaceY(bx, bz, this.screen.dim), bz);
    }

    int biomeCount() {
        return this.biomeCount;
    }

    void draw(Paint p, float x, float y, float w, float h, Options options) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.options = options;
        AtlasSettings settings = this.screen.atlas.settings();
        this.terrain(p, settings);
        float shade = h * 0.38F;
        p.gradient(x, y + h - shade, w, shade, Ui6Color.withAlpha(Style.mapVignette(), 0), Style.mapVignette());
        if (options.interactive) {
            this.input(options);
        }
        if (settings.biomes) {
            this.biomes(p);
        } else {
            this.biomeLabels = List.of();
        }
        if (settings.grid) {
            this.grid(p);
        }
        if (options.route && settings.routes) {
            this.route(p);
            this.liveRoute(p);
        }
        AiAtlas.map(p, this, this.screen, options, x, y, w, h); // B5-AI: Jello AI's path and area box
        if (options.players) {
            this.players(p, settings);
        }
        this.me(p);
        this.seed.pins(p);
        Waypoint open = options.pins ? this.pins(p, settings) : null;
        if (options.players) {
            this.pings(p); // over the pins: a ping has to be read
        }
        if (open != null && options.callout) {
            this.callout(p, open); // its card lies over everything on the map
        }
        this.controls(p, options);
    }

    // ------------------------------------------------------------------------------------------------ terrain

    private AtlasRaster.Request request(AtlasSettings settings) {
        String dimension = this.screen.dimensionId();
        if (this.screen.sliceY != null) {
            return new AtlasRaster.Request(dimension, AtlasRaster.Mode.SLICE, this.screen.sliceY);
        }
        return settings.light ? new AtlasRaster.Request(dimension, AtlasRaster.Mode.LIGHT, 0) : AtlasRaster.Request.surface(dimension);
    }

    private void terrain(Paint p, AtlasSettings settings) {
        // faint squares where nothing has been explored
        double step = 64 * this.screen.camera.zoom;
        if (step > 14) {
            for (double gx = Math.floor(this.worldX(this.x) / 64) * 64; this.sx(gx) < this.x + this.w; gx += 64) {
                p.rect(this.sx(gx), this.y, 1, this.h, Style.onDark(0.04F));
            }
            for (double gz = Math.floor(this.worldZ(this.y) / 64) * 64; this.sy(gz) < this.y + this.h; gz += 64) {
                p.rect(this.x, this.sy(gz), this.w, 1, Style.onDark(0.04F));
            }
        }
        if (this.screen.textures == null) {
            return;
        }
        AtlasRaster.Request request = this.request(settings);
        long now = System.currentTimeMillis();
        if (this.current == null || !this.current.request().equals(request)) {
            boolean sameDimension = this.current != null && this.current.request().dimension().equals(request.dimension());
            this.previous = sameDimension ? this.current : null;
            this.current = new Shown(request, now);
        }
        float fade = Math.min(1, (now - this.current.since()) / 350.0F);
        if (this.previous != null && fade < 1) {
            this.tiles(p, this.previous.request(), 1);
        } else {
            this.previous = null;
            fade = 1;
        }
        this.seed.under(p, this.x, this.y, this.w, this.h); // predicted land lies under what is explored
        this.tiles(p, request, fade);
        this.seed.over(p);
    }

    /** The tiles of one request that cover the pane. */
    void tiles(Paint p, AtlasRaster.Request request, float opacity) {
        MapTextures textures = this.screen.textures;
        double zoom = this.screen.camera.zoom;
        double pixels = zoom * p.pixels();
        int level = MapTextures.levelFor(pixels);
        int scale = MapTextures.scaleFor(pixels);
        int span = MapTextures.span(level);
        int tx0 = (int) Math.floor(this.worldX(this.x) / span);
        int tx1 = (int) Math.floor(this.worldX(this.x + this.w) / span);
        int tz0 = (int) Math.floor(this.worldZ(this.y) / span);
        int tz1 = (int) Math.floor(this.worldZ(this.y + this.h) / span);
        for (int tx = tx0; tx <= tx1; tx++) {
            for (int tz = tz0; tz <= tz1; tz++) {
                Ui6Texture texture = textures.get(request, level, scale, tx, tz);
                if (texture != null) {
                    float left = this.sx((double) tx * span);
                    float top = this.sy((double) tz * span);
                    float size = (float) (span * zoom);
                    p.tile(texture, left, top, size, size, 0, 0, 1, 1, opacity);
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ input

    private void input(Options options) {
        this.screen.hits.add("map", this.x, this.y, this.w, this.h).drag(new Hits.Drag() {
            private boolean started;

            @Override
            public void move(float mx, float my) {
                MapPane pane = MapPane.this;
                if (!this.started) {
                    this.started = true;
                    pane.dragX = mx;
                    pane.dragY = my;
                    pane.dragMoved = false;
                    return;
                }
                if (Math.abs(mx - pane.dragX) + Math.abs(my - pane.dragY) > 0) {
                    pane.dragMoved |= Math.abs(mx - pane.dragX) + Math.abs(my - pane.dragY) > 1;
                    double zoom = pane.screen.camera.zoom;
                    pane.screen.camera.pan(-(mx - pane.dragX) / zoom, -(my - pane.dragY) / zoom);
                    pane.dragX = mx;
                    pane.dragY = my;
                }
            }

            @Override
            public void end(float mx, float my) {
                if (!MapPane.this.dragMoved) {
                    MapPane.this.screen.selected = null;
                }
            }
        }).rightClick((px, py) -> {
            if (options.menuOpened != null) {
                options.menuOpened.accept(this.blockAt(px, py));
            }
            this.contextMenu(px, py);
        }).scroll(amount -> this.screen.camera.zoomAt(Math.pow(1.2, amount),
                this.screen.hits.mouseX() - this.x - this.w / 2, this.screen.hits.mouseY() - this.y - this.h / 2));
    }

    /** The right-click menu for the spot under {@code (px, py)}, as the board drawn last wants it. */
    void contextMenu(float px, float py) {
        SpotMenu menu = this.options.menu;
        if (menu == SpotMenu.GO && AiAtlas.menu(this.screen, this, px, py)) { // B5-AI: Jello AI's menu and Go to panel
            return;
        }
        this.spotMenu(this.blockAt(px, py), px, py, menu);
    }

    /** The Atlas's own menu for {@code pos}, opened at {@code (px, py)}. */
    void spotMenu(BlockPos pos, float px, float py, SpotMenu menu) {
        List<AtlasScreen.Item> items = new ArrayList<>();
        if (menu == SpotMenu.GO && AtlasParty.active()) {
            items.add(new AtlasScreen.Item("ping", JelloText.t("atlas.menu.pingHere", "Ping here"), JelloText.t("atlas.menu.party", "Party"), true, () -> this.screen.ping(pos, this.screen.dim)));
        }
        AtlasScreen.Item stop = new AtlasScreen.Item("route", this.screen.atlas.route().isEmpty() ? JelloText.t("atlas.menu.routeHere", "Route here")
                        : JelloText.t("atlas.menu.addStopHere", "Add stop here"),
                () -> this.screen.addStop(new RouteSession.Stop(
                        JelloText.t("atlas.map.stopN", "Stop {0}", Math.max(1, this.screen.atlas.route().stops().size())),
                        this.screen.dim, pos, Style.accent())));
        if (menu == SpotMenu.ROUTE) {
            items.add(stop);
        } else if (menu == SpotMenu.GO) {
            items.add(new AtlasScreen.Item("play", JelloText.t("atlas.menu.goHere", "Go here"), () -> this.goTo(pos)));
        }
        items.add(new AtlasScreen.Item("plus", JelloText.t("atlas.menu.addWaypoint", "Add waypoint"), () -> this.screen.addWaypoint(pos, this.screen.dim)));
        if (menu == SpotMenu.GO) {
            items.add(stop);
        }
        if (menu == SpotMenu.GO && AtlasParty.active()) {
            items.add(new AtlasScreen.Item("share", JelloText.t("atlas.menu.shareWithParty", "Share with party"), () -> {
                Waypoint waypoint = Waypoint.create(JelloText.t("atlas.map.sharedSpot", "Shared spot"), pos, this.screen.dim, Style.accent(), WaypointIcons.PIN, Waypoint.Type.MANUAL);
                this.screen.share(waypoint);
            }));
        }
        items.add(new AtlasScreen.Item("copy", JelloText.t("atlas.menu.copyCoords", "Copy coordinates"), () -> this.screen.copyCoords(pos)));
        this.screen.openMenu(px + 2, py + 2, items);
    }

    /** Opens the right-click menu over a column, as a click there would (screenshot scenarios). */
    void openMenuAt(int blockX, int blockZ) {
        this.contextMenu(this.sx(blockX + 0.5), this.sy(blockZ + 0.5));
    }

    void goTo(BlockPos pos) {
        var handle = PathingService.get().goTo(pos, this.screen.dim,
                new GotoOptions(GotoOptions.Precision.XZ_ONLY, 2, false, false, JelloText.t("atlas.map.mapPoint", "Map point")));
        this.screen.toast(handle.accepted() ? (W2Services.hasBaritone() ? JelloText.t("atlas.map.goingThere", "Going there")
                : JelloText.t("atlas.map.guidingThere", "Guiding there"))
                : String.valueOf(handle.failureReason()));
    }

    // ------------------------------------------------------------------------------------------------ layers

    private void grid(Paint p) {
        int every = this.screen.camera.zoom < 0.7 ? 200 : 50;
        float[] xs = new float[2];
        float[] ys = new float[2];
        for (double gx = Math.ceil(this.worldX(this.x) / every) * every; this.sx(gx) < this.x + this.w; gx += every) {
            xs[0] = xs[1] = this.sx(gx);
            ys[0] = this.y;
            ys[1] = this.y + this.h;
            p.polyline(xs, ys, 2, 1, Style.onDark(0.35F), 4, 4);
            p.mid(AtlasScreen.number((int) gx), xs[0] + 4, this.y + 10, 10, Style.card(0.9F), Paint.Weight.MEDIUM);
        }
        for (double gz = Math.ceil(this.worldZ(this.y) / every) * every; this.sy(gz) < this.y + this.h; gz += every) {
            xs[0] = this.x;
            xs[1] = this.x + this.w;
            ys[0] = ys[1] = this.sy(gz);
            p.polyline(xs, ys, 2, 1, Style.onDark(0.35F), 4, 4);
            p.mid(AtlasScreen.number((int) gz), this.x + 4, ys[0] - 8, 10, Style.card(0.9F), Paint.Weight.MEDIUM);
        }
    }

    private void biomes(Paint p) {
        TerrainStore store = this.screen.store();
        if (store == null) {
            return;
        }
        String dimension = this.screen.dimensionId();
        int cx0 = (int) Math.floor(this.worldX(this.x)) >> 4;
        int cx1 = (int) Math.floor(this.worldX(this.x + this.w)) >> 4;
        int cz0 = (int) Math.floor(this.worldZ(this.y)) >> 4;
        int cz1 = (int) Math.floor(this.worldZ(this.y + this.h)) >> 4;
        if ((long) (cx1 - cx0) * (cz1 - cz0) > 6000) {
            return;
        }
        Mesh mesh = new Mesh();
        Map<Integer, double[]> sums = new HashMap<>();
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                if (!store.isLoaded(dimension, cx, cz)) {
                    store.request(dimension, cx, cz);
                    continue;
                }
                ChunkData chunk = store.peek(dimension, cx, cz);
                if (chunk == null) {
                    continue;
                }
                for (int i = 0; i < 16; i++) {
                    int id = chunk.biome[i];
                    double wx = cx * 16 + (i & 3) * 4;
                    double wz = cz * 16 + (i >> 2) * 4;
                    int color = p.tint(Ui6Color.withAlpha(Biomes.color(store.biomeName(id)), 0.3F));
                    float l = p.guiX(this.sx(wx));
                    float t = p.guiY(this.sy(wz));
                    float r = p.guiX(this.sx(wx + 4));
                    float b = p.guiY(this.sy(wz + 4));
                    mesh.quad(l, t, color, l, b, color, r, b, color, r, t, color);
                    double[] sum = sums.computeIfAbsent(id, k -> new double[3]);
                    sum[0] += wx + 2;
                    sum[1] += wz + 2;
                    sum[2]++;
                }
            }
        }
        p.mesh(mesh);
        long now = System.currentTimeMillis();
        if (now - this.biomeAt > 700) {
            this.biomeAt = now;
            List<Object[]> labels = new ArrayList<>();
            sums.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue()[2], a.getValue()[2])).limit(6).forEach(e -> {
                double[] sum = e.getValue();
                String id = store.biomeName(e.getKey());
                labels.add(new Object[] {sum[0] / sum[2], sum[1] / sum[2], Biomes.name(id), Biomes.color(id)});
            });
            this.biomeLabels = labels;
            this.biomeCount = sums.size();
        }
        for (Object[] label : this.biomeLabels) {
            float lx = this.sx((double) label[0]);
            float ly = this.sy((double) label[1]);
            String name = (String) label[2];
            float width = p.textWidth(name, 12, Paint.Weight.MEDIUM) + 24;
            p.shadow(lx - width / 2, ly - 11, width, 22, 11, Style.Elevation.CARD);
            p.round(lx - width / 2, ly - 11, width, 22, 11, Style.card(0.93F));
            p.circle(lx - width / 2 + 10, ly, 3.5F, (int) label[3]);
            p.mid(name, lx - width / 2 + 17, ly, 12, Style.ink(), Paint.Weight.MEDIUM);
        }
    }

    // ------------------------------------------------------------------------------------------------ route

    /** The planned route in the shown dimension: walked legs faded, the current one solid, later ones dashed. */
    void route(Paint p) {
        RouteSession route = this.screen.atlas.route();
        List<RouteSession.Leg> legs = route.legs();
        for (int i = 0; i < legs.size(); i++) {
            boolean done = i + 1 < route.next();
            boolean later = i + 1 > route.next();
            for (RouteSession.Segment segment : legs.get(i).segments()) {
                if (segment.portal() || !segment.dim().equals(this.screen.dim)) {
                    continue;
                }
                this.path(p, segment.points(), done, later);
                for (int[] crossing : segment.crossings()) {
                    float cx = this.sx(crossing[0] + 0.5);
                    float cy = this.sy(crossing[1] + 0.5);
                    String waterText = JelloText.t("atlas.map.water", "Water");
                    float tw = p.textWidth(waterText, 10, Paint.Weight.MEDIUM) + 12;
                    p.round(cx - tw / 2, cy - 19, tw, 16, 8, Style.card(0.92F));
                    p.mid(waterText, cx, cy - 11, 10, Style.ink2(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
                }
            }
        }
    }

    /**
     * A goto that is not an Atlas route (a waypoint's Go, Go here, a command): the path Baritone plans, as the mini-map
     * draws it, dashed while it is only the straight line to the goal, with the goal as a dot.
     */
    private void liveRoute(Paint p) {
        Minecraft mc = Minecraft.getInstance();
        if (this.screen.atlas.route().isGoing() || mc.level == null || !mc.level.dimension().equals(this.screen.dim)
                || AiAtlas.drawsRoute(this.screen)) { // B5-AI: a Jello AI job's path is drawn once, in its own look
            return;
        }
        RouteOverlay.Route route = RouteOverlay.current();
        if (route == null || route.points().size() < 2) {
            return;
        }
        List<Vec3> points = route.points();
        float[] xs = new float[points.size()];
        float[] ys = new float[points.size()];
        int n = 0;
        for (Vec3 point : points) {
            float x = this.sx(point.x), y = this.sy(point.z);
            // a long path has a node every block: keep one every few pixels
            if (n == 0 || Math.hypot(x - xs[n - 1], y - ys[n - 1]) > 2.0F) {
                xs[n] = x;
                ys[n] = y;
                n++;
            }
        }
        if (n < 2) {
            return;
        }
        Vec3 last = points.get(points.size() - 1); // the line ends on the last node even when it was skipped as too close
        xs[n - 1] = this.sx(last.x);
        ys[n - 1] = this.sy(last.z);
        float dash = route.planned() ? 0 : 11;
        p.polyline(xs, ys, n, 14, Style.accent(0.24F), 0, 0);
        p.polyline(xs, ys, n, 8.5F, Style.card(0.9F), dash, 9);
        p.polyline(xs, ys, n, 6, Style.accent(), dash, 9);
        Vec3 goal = RouteOverlay.goal();
        if (goal != null) {
            float gx = this.sx(goal.x), gy = this.sy(goal.z);
            p.circle(gx, gy, 8, Style.card(0.95F));
            p.circle(gx, gy, 5.5F, Style.accent());
        }
    }

    void path(Paint p, List<int[]> points, boolean done, boolean dashed) {
        int n = points.size();
        float[] xs = new float[n];
        float[] ys = new float[n];
        for (int i = 0; i < n; i++) {
            xs[i] = this.sx(points.get(i)[0] + 0.5);
            ys[i] = this.sy(points.get(i)[1] + 0.5);
        }
        float dash = dashed ? 11 : 0;
        if (!done && !dashed) {
            p.polyline(xs, ys, n, 14, Style.accent(0.24F), 0, 0);
        }
        p.polyline(xs, ys, n, done ? 6 : 8.5F, done ? Style.card(0.6F) : Style.card(0.9F), dash, 9);
        p.polyline(xs, ys, n, done ? 4 : 6, done ? Style.accentMuted() : Style.accent(), dash, 9);
    }

    // ------------------------------------------------------------------------------------------------ people

    private void players(Paint p, AtlasSettings settings) {
        if (!settings.players) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        AtlasPartyFeed feed = AtlasParty.current();
        List<String> drawn = new ArrayList<>();
        if (feed != null && feed.connected()) {
            for (AtlasPartyFeed.Member member : feed.members()) {
                drawn.add(member.name());
                if (member.online() && member.dimension().equals(this.screen.dim)) {
                    Double distance = this.screen.distanceTo(member.pos(), member.dimension());
                    String label = member.name() + (this.screen.board() == AtlasScreen.Board.PARTY && distance != null
                            ? " · " + AtlasScreen.meters(distance) : "");
                    this.head(p, this.sx(member.pos().getX() + 0.5), this.sy(member.pos().getZ() + 0.5), member.face(),
                            member.color(), member.name(), label);
                }
            }
        }
        if (mc.level != null && mc.player != null && mc.level.dimension().equals(this.screen.dim)) {
            for (AbstractClientPlayer other : mc.level.players()) {
                String name = other.getGameProfile().name();
                if (other != mc.player && !drawn.contains(name)) {
                    this.head(p, this.sx(other.getX()), this.sy(other.getZ()), null, Style.success(), name, name);
                }
            }
        }
    }

    void head(Paint p, float cx, float cy, java.awt.image.BufferedImage face, int color, String id, String label) {
        if (cx < this.x - 40 || cx > this.x + this.w + 40 || cy < this.y - 40 || cy > this.y + this.h + 40) {
            return;
        }
        int px = Math.round(32 * p.pixels());
        p.shadow(cx - 16, cy - 16, 32, 32, 7, Style.Elevation.CARD);
        p.sprite(Icons.head(face, color | 0xFF000000, px, id), cx - 16, cy - 16, 1);
        this.screen.widgets.label(p, label, cx + 20, cy, Style.card(0.93F), Style.ink());
    }

    /** Party pings: three rings spreading from the spot, and who sent it. */
    private void pings(Paint p) {
        if (AtlasPings.draw(this.screen, this, p)) return; // Orbit pings with their kinds (b5-orbit)
        AtlasPartyFeed feed = AtlasParty.current();
        if (feed == null || !feed.connected()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (AtlasPartyFeed.Ping ping : feed.pings()) {
            if (!ping.dimension().equals(this.screen.dim)) {
                continue;
            }
            float cx = this.sx(ping.pos().getX() + 0.5);
            float cy = this.sy(ping.pos().getZ() + 0.5);
            int color = ping.by() == null ? Style.accent() : Style.success();
            for (int i = 0; i < 3; i++) {
                float t = ((now - ping.atMillis()) % 2200L) / 2200.0F - i * 0.318F;
                t -= (float) Math.floor(t);
                float eased = 1 - (1 - t) * (1 - t);
                p.ring(cx, cy, 6 + 36 * eased, 3, Ui6Color.withAlpha(color, 0.9F * (1 - t)));
            }
            p.circle(cx, cy, 6, Style.card());
            p.circle(cx, cy, 4, color);
            String text = ping.by() == null ? JelloText.t("atlas.map.youPinged", "You pinged")
                    : JelloText.t("atlas.map.pingedHere", "{0} pinged here", ping.byName());
            float tw = p.textWidth(text, 12, Paint.Weight.MEDIUM) + 18;
            p.shadow(cx - tw / 2, cy - 49, tw, 22, 11, Style.Elevation.CARD);
            p.round(cx - tw / 2, cy - 49, tw, 22, 11, color);
            p.mid(text, cx, cy - 38, 12, Style.onAccent(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
        }
    }

    private void me(Paint p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.level.dimension().equals(this.screen.dim)) {
            return;
        }
        float cx = this.sx(mc.player.getX());
        float cy = this.sy(mc.player.getZ());
        double yaw = Math.toRadians(mc.player.getYRot());
        double facing = Math.atan2(Math.cos(yaw), -Math.sin(yaw));
        Mesh cone = new Mesh();
        int near = p.tint(Style.accent(0.55F));
        int far = p.tint(Style.accent(0F));
        for (int i = 0; i < 8; i++) {
            double a = facing - 0.6 + 1.2 * i / 8;
            double b = facing - 0.6 + 1.2 * (i + 1) / 8;
            cone.triangle(p.guiX(cx), p.guiY(cy), near,
                    p.guiX(cx + (float) Math.cos(a) * 40), p.guiY(cy + (float) Math.sin(a) * 40), far,
                    p.guiX(cx + (float) Math.cos(b) * 40), p.guiY(cy + (float) Math.sin(b) * 40), far);
        }
        p.mesh(cone);
        p.shadow(cx - 9, cy - 9, 18, 18, 9, Style.Elevation.CARD);
        p.circle(cx, cy, 9, Style.card());
        p.circle(cx, cy, 6, Style.accent());
    }

    // ------------------------------------------------------------------------------------------------ pins

    private boolean shown(Waypoint waypoint, AtlasSettings settings) {
        return switch (waypoint.type()) {
            case DEATH -> settings.deaths;
            case PORTAL -> settings.portals;
            case LOGOUT -> settings.logouts;
            default -> settings.waypoints;
        };
    }

    static String glyph(Waypoint waypoint) {
        return waypoint.type() == Waypoint.Type.DEATH ? "death" : waypoint.type() == Waypoint.Type.PORTAL ? "portal" : waypoint.icon();
    }

    /** Draws the pins and returns the selected waypoint, if it is one of them. */
    private Waypoint pins(Paint p, AtlasSettings settings) {
        List<Waypoint> list = new ArrayList<>(this.screen.waypoints(this.screen.dim));
        AtlasPartyFeed feed = AtlasParty.current();
        if (feed != null && feed.connected() && settings.waypoints) {
            for (AtlasPartyFeed.Folder folder : feed.folders()) {
                for (AtlasPartyFeed.Shared shared : folder.waypoints()) {
                    if (shared.waypoint().dim().equals(this.screen.dim)
                            && list.stream().noneMatch(a -> a.id().equals(shared.waypoint().id()))) {
                        list.add(shared.waypoint());
                    }
                }
            }
        }
        Waypoint selected = null;
        List<Rect> labels = new ArrayList<>();
        Integer slice = this.screen.sliceY;
        for (Waypoint waypoint : list) {
            boolean isSelected = waypoint.id().equals(this.screen.selected);
            if (!isSelected && !this.shown(waypoint, settings)) {
                continue;
            }
            // underground, only what is at or below the slice is marked
            boolean deep = slice != null && waypoint.yKnown() && waypoint.pos().getY() <= slice + 8;
            if (slice != null && !deep && !isSelected) {
                continue;
            }
            if (isSelected) {
                selected = waypoint;
                continue;
            }
            this.pin(p, waypoint, false, labels);
        }
        if (selected != null) {
            this.pin(p, selected, true, labels);
        }
        return selected;
    }

    private void pin(Paint p, Waypoint waypoint, boolean selected, List<Rect> labels) {
        float cx = this.sx(waypoint.pos().getX() + 0.5);
        float cy = this.sy(waypoint.pos().getZ() + 0.5);
        if (cx < this.x - 30 || cx > this.x + this.w + 30 || cy < this.y - 10 || cy > this.y + this.h + 44) {
            return;
        }
        String id = "pin:" + waypoint.id();
        boolean hover = this.screen.hits.hover(id);
        float size = this.screen.widgets.ease(id, "size", selected || hover ? 1.1F : 1.0F);
        if (selected) {
            p.ring(cx, cy, 17, 2, Style.card());
            p.ring(cx, cy, 20, 3, Ui6Color.withAlpha(waypoint.color(), 0.55F));
        }
        float unit = size * p.pixels();
        p.sprite(Icons.pin(glyph(waypoint), waypoint.color() | 0xFF000000, unit),
                cx - Icons.PIN_TIP_X * size, cy - Icons.PIN_TIP_Y * size, waypoint.visible() ? 1 : 0.65F);
        boolean deep = this.screen.sliceY != null;
        String text = deep ? waypoint.name() + " · Y " + AtlasScreen.number(waypoint.pos().getY()) : waypoint.name();
        float width = p.textWidth(text, 12, Paint.Weight.MEDIUM) + 18;
        float ly = cy - 26 * size;
        Rect right = new Rect(cx + 17, ly - 11, width, 22);
        Rect left = new Rect(cx - 17 - width, ly - 11, width, 22);
        Rect pick = right;
        for (Rect other : labels) {
            if (other.overlaps(pick)) {
                pick = left;
                break;
            }
        }
        labels.add(pick);
        this.screen.widgets.label(p, text, pick.x(), ly, deep ? waypoint.color() | 0xFF000000 : Style.card(0.93F), deep ? Style.card() : Style.ink());
        this.screen.hits.add(id, cx - 16, cy - 40, 32, 42).click(() -> this.screen.selected = waypoint.id())
                .rightClick((a, b) -> this.screen.waypointMenu(a, b, waypoint));
    }

    /** The card above the selected pin. */
    private void callout(Paint p, Waypoint waypoint) {
        float cx = this.sx(waypoint.pos().getX() + 0.5);
        float tip = this.sy(waypoint.pos().getZ() + 0.5);
        if (cx < this.x || cx > this.x + this.w || tip < this.y || tip > this.y + this.h) {
            return;
        }
        float w = 262;
        float h = 112;
        boolean below = tip - 52 - h < this.y + 8;
        float left = Math.max(this.x + 8, Math.min(cx - w / 2, this.x + this.w - w - 8));
        float top = below ? tip + 20 : tip - 52 - h;
        float t = this.screen.anim.value("callout:" + waypoint.id(), 0, 1, com.mentalfrostbyte.jello.gui.base.animations.Spring.BOUNCY);
        p.push();
        p.alpha(Math.min(1, t * 1.3F));
        p.scaleAbout(0.9F + 0.1F * t, cx, below ? top : top + h);
        this.screen.hits.block("callout", left, top, w, h);
        p.shadow(left, top, w, h, 14, Style.Elevation.POPOVER);
        p.round(left, top, w, h, 14, Style.card(0.97F));
        if (below) {
            p.triangle(cx - 8, top + 0.5F, cx, top - 8, cx + 8, top + 0.5F, Style.card(0.97F));
        } else {
            p.triangle(cx - 8, top + h - 0.5F, cx + 8, top + h - 0.5F, cx, top + h + 8, Style.card(0.97F));
        }
        p.circle(left + 22, top + 25, 6, waypoint.color() | 0xFF000000);
        String dimension = com.mentalfrostbyte.jello.waypoint.impl.DimensionMath.displayName(waypoint.dim());
        float chipW = p.textWidth(dimension, 11, Paint.Weight.LIGHT) + 14;
        p.round(left + w - 14 - chipW, top + 16, chipW, 18, 9, Style.wash(0.07F));
        p.mid(dimension, left + w - 14 - chipW / 2, top + 25, 11, Style.ink2(), Paint.Weight.LIGHT, Ui6Canvas.Align.CENTER);
        p.mid(p.fit(waypoint.name(), 20, Paint.Weight.LIGHT, w - chipW - 60), left + 36, top + 25, 20, Style.ink(), Paint.Weight.LIGHT);
        Double distance = this.screen.distanceTo(waypoint.pos(), waypoint.dim());
        float at = left + 16;
        if (distance != null) {
            p.icon("pinline", at, top + 49, 12, Style.ink2());
            at += 17;
            at += p.mid(AtlasScreen.meters(distance), at, top + 55, 14, Style.ink2(), Paint.Weight.LIGHT) + 14;
            p.icon("clock", at, top + 49, 12, Style.ink2());
            at += 17;
            at += p.mid("~" + AtlasScreen.clock(distance / com.mentalfrostbyte.jello.atlas.route.RoutePlanner.WALK), at, top + 55, 14,
                    Style.ink2(), Paint.Weight.LIGHT) + 14;
        }
        if (waypoint.yKnown()) {
            p.mid("Y " + AtlasScreen.number(waypoint.pos().getY()), at, top + 55, 14, Style.ink2(), Paint.Weight.LIGHT);
        }
        boolean going = W2Services.isActiveGoal(waypoint);
        float bw = this.screen.widgets.button(p, "callout-go", left + 14, top + 70, 30, going ? "stop" : "play",
                going ? JelloText.t("atlas.map.stop", "Stop") : waypoint.type() == Waypoint.Type.DEATH
                        ? JelloText.t("atlas.map.goBack", "Go back") : JelloText.t("atlas.menu.goHere", "Go here"),
                going ? Ui6Widgets.ButtonKind.DANGER : Ui6Widgets.ButtonKind.PRIMARY, () -> this.screen.goTo(waypoint));
        float mx = left + 14 + bw + 8;
        boolean hover = this.screen.hits.hover("callout-more");
        p.circle(mx + 15, top + 85, 15, hover ? Style.wash(0.13F) : Style.wash(0.07F));
        p.icon("more", mx + 7, top + 77, 16, Style.ink());
        this.screen.hits.add("callout-more", mx, top + 70, 30, 30).click(() -> this.screen.waypointMenu(mx, top + 104, waypoint));
        p.mid(AtlasScreen.number(waypoint.pos().getX()) + " · " + AtlasScreen.number(waypoint.pos().getZ()), left + w - 14, top + 86,
                11, Style.ink3(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
        p.pop();
    }

    // ------------------------------------------------------------------------------------------------ controls

    void controls(Paint p, Options options) {
        Widgets widgets = this.screen.widgets;
        this.seed.controls(p);
        float right = this.x + this.w - 16;
        if (options.toggle) {
            this.dimensionToggle(p, right, this.y + 16);
        }
        if (options.buttons) {
            float bx = right - 36;
            this.seed.layersButton(p, bx, this.y + 62);
            widgets.roundButton(p, "btn-timeline", bx, this.y + 106, "clock", Style.ink(), () -> this.screen.show(AtlasScreen.Board.TIMELINE));
            widgets.roundButton(p, "btn-poster", bx, this.y + 150, "camera", Style.ink(), () -> this.screen.show(AtlasScreen.Board.POSTER));
            // north is always up
            float cx = bx + 18;
            float cy = this.y + 208;
            p.shadow(bx, cy - 18, 36, 36, 18, Style.Elevation.CARD);
            p.circle(cx, cy, 18, Style.card(0.94F));
            p.triangle(cx, cy - 8.25F, cx + 2.9F, cy, cx - 2.9F, cy, Style.danger());
            p.triangle(cx, cy + 8.25F, cx - 2.9F, cy, cx + 2.9F, cy, Style.ink3());
            p.circle(cx, cy, 1.3F, Style.card());
            if (!this.screen.atlas.route().isEmpty()) {
                widgets.roundButton(p, "btn-route", bx, this.y + 234, "route", Style.accent(), () -> this.screen.show(AtlasScreen.Board.ROUTE));
            }
        }
        if (options.zoom) {
            float bx = right - 36;
            float top = this.y + this.h - 180;
            widgets.roundButton(p, "btn-locate", bx, top, "locate", Style.accent(), this.screen::centreOnPlayer);
            if (options.buttons && AtlasHudPanelScreen.available()) { // MiniMap 2's options (jello.atlas.hud)
                widgets.roundButton(p, "btn-minimap", bx, top - 44, "mapfold", Style.ink(), () -> AtlasHudPanelScreen.open(this.screen));
            }
            p.shadow(bx, top + 44, 36, 73, 18, Style.Elevation.CARD);
            p.round(bx, top + 44, 36, 73, 18, Style.card(0.94F));
            if (this.screen.hits.hover("btn-zoom-in")) {
                p.circle(bx + 18, top + 62, 17, Style.wash(0.08F));
            }
            if (this.screen.hits.hover("btn-zoom-out")) {
                p.circle(bx + 18, top + 99, 17, Style.wash(0.08F));
            }
            p.icon("plus", bx + 9, top + 53, 18, Style.ink(), 2);
            p.rect(bx + 8, top + 80, 20, 1, Style.divider());
            p.icon("minus", bx + 9, top + 90, 18, Style.ink(), 2);
            this.screen.hits.add("btn-zoom-in", bx, top + 44, 36, 36).click(() -> this.screen.camera.zoomAt(1.5, 0, 0));
            this.screen.hits.add("btn-zoom-out", bx, top + 81, 36, 36).click(() -> this.screen.camera.zoomAt(1 / 1.5, 0, 0));
        }
        if (options.coords) {
            this.coords(p, this.x + 16, this.y + this.h - 16, options.coordsTail);
        }
        if (options.scale) {
            this.scaleBar(p, right, this.y + this.h - 18);
        }
    }

    /** The 2D | 3D switch with its right edge at {@code right}. */
    void dimensionToggle(Paint p, float right, float top) {
        float w = 120;
        float left = right - w;
        boolean threeD = this.screen.board() == AtlasScreen.Board.RELIEF;
        this.screen.widgets.pill(p, left, top, w, 36);
        float at = this.screen.widgets.ease("toggle3d", "at", threeD ? 1 : 0);
        p.shadow(left + 3 + at * 57, top + 3, 57, 30, 15, Style.Elevation.KNOB);
        p.round(left + 3 + at * 57, top + 3, 57, 30, 15, Style.card());
        p.icon("square", left + 14, top + 11.5F, 13, threeD ? Style.ink2() : Style.ink(), 2);
        p.mid("2D", left + 32, top + 18, 13, threeD ? Style.ink2() : Style.ink(), Paint.Weight.MEDIUM);
        p.icon("cube", left + 71, top + 11.5F, 13, threeD ? Style.ink() : Style.ink2(), 2);
        p.mid("3D", left + 89, top + 18, 13, threeD ? Style.ink() : Style.ink2(), Paint.Weight.MEDIUM);
        this.screen.hits.add("to2d", left, top, 60, 36).click(() -> {
            if (this.screen.board() == AtlasScreen.Board.RELIEF) {
                this.screen.flat();
            }
        });
        this.screen.hits.add("to3d", left + 60, top, 60, 36).click(() -> this.screen.show(AtlasScreen.Board.RELIEF));
    }

    /** The pill with the pointer's (or the player's) position, its bottom left at (left, bottom). */
    void coords(Paint p, float left, float bottom, @Nullable String tail) {
        boolean overMap = this.screen.hits.hover("map");
        Minecraft mc = Minecraft.getInstance();
        int bx;
        int bz;
        if (overMap) {
            bx = (int) Math.floor(this.worldX(this.screen.hits.mouseX()));
            bz = (int) Math.floor(this.worldZ(this.screen.hits.mouseY()));
        } else if (mc.player != null && this.screen.dim.equals(this.screen.playerDim())) {
            bx = mc.player.getBlockX();
            bz = mc.player.getBlockZ();
        } else {
            bx = (int) Math.floor(this.screen.camera.x);
            bz = (int) Math.floor(this.screen.camera.z);
        }
        String position = "X " + AtlasScreen.number(bx) + "   Z " + AtlasScreen.number(bz);
        if (tail == null && this.seed.coords(p, left, bottom, position, bx, bz)) {
            return;
        }
        String rest = tail != null ? tail : this.describe(bx, bz);
        float positionW = p.textWidth(position, 13, Paint.Weight.LIGHT);
        float restW = p.textWidth(rest, 13, Paint.Weight.LIGHT);
        float w = positionW + restW + 43;
        this.screen.widgets.pill(p, left, bottom - 28, w, 28);
        p.mid(position, left + 12, bottom - 14, 13, Style.ink(), Paint.Weight.LIGHT);
        p.circle(left + 12 + positionW + 9.5F, bottom - 14, 1.5F, Style.ink3());
        p.mid(rest, left + 12 + positionW + 19, bottom - 14, 13, Style.ink2(), Paint.Weight.LIGHT);
    }

    private String describe(int bx, int bz) {
        TerrainStore store = this.screen.store();
        String dimension = this.screen.dimensionId();
        if (store == null || !store.has(dimension, bx >> 4, bz >> 4)) {
            return JelloText.t("atlas.map.notExplored", "Not explored");
        }
        if (!store.isLoaded(dimension, bx >> 4, bz >> 4)) {
            store.request(dimension, bx >> 4, bz >> 4);
            return "…";
        }
        ChunkData chunk = store.peek(dimension, bx >> 4, bz >> 4);
        if (chunk == null) {
            return JelloText.t("atlas.map.notExplored", "Not explored");
        }
        String biome = Biomes.name(store.biomeName(chunk.biome[(bx & 15) >> 2 | (bz & 15) >> 2 << 2]));
        return biome + " · Y " + AtlasScreen.number(chunk.height[(bx & 15) + (bz & 15) * 16] + 1);
    }

    /** A bar of a round number of metres, about 200 px wide, its right end at (right, bottom). */
    void scaleBar(Paint p, float right, float bottom) {
        double zoom = this.screen.camera.zoom;
        double wanted = 200 / zoom;
        double magnitude = Math.pow(10, Math.floor(Math.log10(wanted)));
        double metres = wanted / magnitude >= 5 ? 5 * magnitude : wanted / magnitude >= 2 ? 2 * magnitude : magnitude;
        float length = (float) (metres * zoom);
        p.rect(right - length, bottom - 1, length, 2, Style.card());
        p.rect(right - length, bottom - 7, 2, 7, Style.card());
        p.rect(right - 2, bottom - 7, 2, 7, Style.card());
        String label = metres >= 1000 ? Math.round(metres / 1000) + " km" : Math.round(metres) + " m";
        p.mid(label, right, bottom - 14, 12, Style.onAccent(), Paint.Weight.MEDIUM, Ui6Canvas.Align.RIGHT);
    }
}
