package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.atlas.seed.SeedMap;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.impl.DimensionMath;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/** What the map shows, and the Y slider that reads it underground. */
final class LayersView extends View {
    private static final int TOP = 64;
    private static final int BOTTOM = -60;
    private long biomeCountAt;
    private int biomeCount;
    private final java.util.Map<Long, long[]> masks = new java.util.HashMap<>();
    private long masksAt;

    LayersView(AtlasScreen screen) {
        super(screen);
    }

    @Override
    String subtitle() {
        return JelloText.t("atlas.layers.subtitle", "{0} · Layers", DimensionMath.displayName(this.screen.dim));
    }

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        AtlasSettings settings = this.screen.atlas.settings();
        SideParts.title(p, x, y, JelloText.t("atlas.layers.title", "Layers"), JelloText.t("atlas.layers.on", "{0} on", settings.layersOn() + (SeedMap.get().on() ? 1 : 0)));
        p.mid(JelloText.t("atlas.layers.showOnMap", "Show on the map"), x + 20, y + 72, 13, Style.ink3(), Paint.Weight.LIGHT);
        float at = y + 81;
        at = this.row(p, "waypoints", x, at, w, "pinline", Style.accent(), JelloText.t("atlas.layers.waypoints", "Waypoints"), false,
                Integer.toString(this.count(Waypoint.Type.MANUAL) + this.count(Waypoint.Type.STASH)), settings.waypoints,
                () -> settings.waypoints = !settings.waypoints);
        at = this.row(p, "deaths", x, at, w, "skull", Style.danger(), JelloText.t("atlas.layers.deaths", "Deaths"), false, Integer.toString(this.count(Waypoint.Type.DEATH)),
                settings.deaths, () -> settings.deaths = !settings.deaths);
        at = this.row(p, "portals", x, at, w, "portal", Style.portal(), JelloText.t("atlas.layers.portals", "Portals"), false, Integer.toString(this.count(Waypoint.Type.PORTAL)),
                settings.portals, () -> settings.portals = !settings.portals);
        at = this.row(p, "logouts", x, at, w, "power", Style.ink3(), JelloText.t("atlas.layers.logouts", "Logouts"), false, Integer.toString(this.count(Waypoint.Type.LOGOUT)),
                settings.logouts, () -> settings.logouts = !settings.logouts);
        at = this.row(p, "players", x, at, w, "users", Style.success(), JelloText.t("atlas.layers.players", "Players"), false, Integer.toString(this.playerCount()),
                settings.players, () -> settings.players = !settings.players);
        at = this.row(p, "routes", x, at, w, "route", Style.accent(), JelloText.t("atlas.layers.routes", "Routes"), false,
                this.screen.atlas.route().isEmpty() ? "0" : "1", settings.routes, () -> settings.routes = !settings.routes);
        at = this.row(p, "biomes", x, at, w, "mapfold", Style.warning(), JelloText.t("atlas.layers.biomes", "Biomes"), false, Integer.toString(this.biomes()), settings.biomes,
                () -> settings.biomes = !settings.biomes);
        at = this.row(p, "grid", x, at, w, "grid", Style.ink2(), JelloText.t("atlas.layers.grid", "Grid"), false, "50 m", settings.grid, () -> settings.grid = !settings.grid);
        at = this.row(p, "light", x, at, w, "sun", Style.yellow(), JelloText.t("atlas.layers.light", "Light level"), false, "", settings.light,
                () -> settings.light = !settings.light);

        at = this.row(p, "seed", x, at, w, "sprout", Style.success(), JelloText.t("atlas.seed.land", "Predicted land"), true, "",
                SeedMap.get().on(), () -> SeedView.of(this.screen).flipLand(), () -> this.screen.show(AtlasScreen.Board.SEED));
        float line = at + 14;
        for (String text : StorageView.wrap(p, JelloText.t("atlas.seed.layerNote", "From the world seed. Click it to set the seed and the version."),
                11, Paint.Weight.LIGHT, w - 40)) {
            if (line < y + h - 55) {
                p.mid(text, x + 20, line, 11, Style.ink3(), Paint.Weight.LIGHT);
            }
            line += 14.7F;
        }
        SideParts.footer(this.screen, p, x, y, w, h);
    }

    private float row(Paint p, String key, float x, float y, float w, String icon, int color, String name, boolean isNew,
                      String count, boolean on, Runnable flip) {
        return this.row(p, key, x, y, w, icon, color, name, isNew, count, on, flip, null);
    }

    /** With {@code open}, the row has a chevron and opens something; only its switch flips. */
    private float row(Paint p, String key, float x, float y, float w, String icon, int color, String name, boolean isNew,
                      String count, boolean on, Runnable flip, @Nullable Runnable open) {
        String id = "layer:" + key;
        SideParts.rowBackground(this.screen, p, id, x, y, w, 37, false);
        p.icon(icon, x + 23, y + 10, 17, color);
        float nw = p.mid(name, x + 54, y + 18.5F, 15, Style.ink(), Paint.Weight.LIGHT);
        float end = x + 61 + nw;
        if (isNew) {
            String newText = JelloText.t("atlas.layers.new", "New");
            float cw = p.textWidth(newText, 10, Paint.Weight.MEDIUM) + 12;
            p.round(x + 61 + nw, y + 10.5F, cw, 16, 8, Style.accent(0.14F));
            p.mid(newText, x + 61 + nw + cw / 2, y + 18.5F, 10, Style.accentText(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
            end += cw + 4;
        }
        if (open != null) {
            p.icon("chev", end, y + 12.5F, 12, this.screen.hits.hover(id) ? Style.ink() : Style.ink3(), 2);
        }
        p.mid(count, x + w - 64, y + 18.5F, 13, Style.ink3(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
        this.screen.hits.add(id, x, y, w, 37).click(open == null ? flip : open);
        this.screen.widgets.toggle(p, id, x + w - 18, y + 18.5F, on, flip);
        return y + 37;
    }

    private int count(Waypoint.Type type) {
        int n = 0;
        for (Waypoint waypoint : this.screen.waypoints(this.screen.dim)) {
            n += waypoint.type() == type ? 1 : 0;
        }
        return n;
    }

    private int playerCount() {
        AtlasPartyFeed feed = AtlasParty.current();
        Minecraft mc = Minecraft.getInstance();
        Set<String> names = new HashSet<>();
        if (feed != null && feed.connected()) {
            feed.members().stream().filter(m -> m.dimension().equals(this.screen.dim)).forEach(m -> names.add(m.name()));
        }
        if (mc.level != null && mc.level.dimension().equals(this.screen.dim)) {
            mc.level.players().stream().filter(q -> q != mc.player).forEach(q -> names.add(q.getGameProfile().name()));
        }
        return names.size();
    }

    /** Biomes around the view. */
    private int biomes() {
        long now = System.currentTimeMillis();
        TerrainStore store = this.screen.store();
        if (now - this.biomeCountAt > 1000 && store != null) {
            this.biomeCountAt = now;
            Set<Short> found = new HashSet<>();
            int cx = (int) Math.floor(this.screen.camera.x) >> 4;
            int cz = (int) Math.floor(this.screen.camera.z) >> 4;
            for (int dx = -13; dx <= 13; dx++) {
                for (int dz = -9; dz <= 9; dz++) {
                    if (store.isLoaded(this.screen.dimensionId(), cx + dx, cz + dz)) {
                        ChunkData chunk = store.peek(this.screen.dimensionId(), cx + dx, cz + dz);
                        if (chunk != null) {
                            for (short biome : chunk.biome) {
                                found.add(biome);
                            }
                        }
                    }
                }
            }
            this.biomeCount = found.size();
        }
        return this.biomeCount;
    }

    @Override
    boolean key(int key) {
        if (key == com.mojang.blaze3d.platform.InputConstants.KEY_UP) {
            this.set((this.screen.sliceY == null ? TOP : this.screen.sliceY) + 4);
            return true;
        }
        if (key == com.mojang.blaze3d.platform.InputConstants.KEY_DOWN) {
            this.set((this.screen.sliceY == null ? TOP : this.screen.sliceY) - 4);
            return true;
        }
        return false;
    }

    /** Shows the slice at {@code level}; near the top that is the surface. */
    void set(int level) {
        int y = Math.max(BOTTOM, Math.min(TOP, level));
        this.screen.sliceY = y >= 52 ? null : y;
    }

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        MapPane.Options options = new MapPane.Options();
        Integer slice = this.screen.sliceY;
        options.buttons = true;
        options.coords = false;
        options.callout = false; // the card would cover the height slider
        this.screen.map.draw(p, x, y, w, h, options);
        this.slider(p, x + 16, y + 16, h - 72);
        float presets = this.presets(p, x + 68, y + 56);

        String name = slice == null ? JelloText.t("atlas.layers.surface", "Surface")
                : JelloText.t("atlas.layers.sliceY", "Slice Y {0}", AtlasScreen.number(slice));
        String note = slice == null ? JelloText.t("atlas.layers.topDown", "Top-down, as today")
                : JelloText.t("atlas.layers.openOnly", "Open space only. No ore highlighting.");
        float nw = p.textWidth(name, 13, Paint.Weight.MEDIUM);
        float total = nw + p.textWidth(note, 13, Paint.Weight.LIGHT) + 34;
        this.screen.widgets.pill(p, x + 68, y + 16, total, 30);
        this.screen.map.seed.besideLayers(x + 68 + total + 8, presets + 8);
        p.mid(name, x + 81, y + 31, 13, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(note, x + 89 + nw, y + 31, 13, Style.ink2(), Paint.Weight.LIGHT);

        this.screen.map.coords(p, x + 68, y + h - 16, slice == null ? null : this.at(slice));
    }

    /** "Y −20 · stone" for the column under the pointer. */
    private String at(int slice) {
        MapPane map = this.screen.map;
        Minecraft mc = Minecraft.getInstance();
        boolean over = this.screen.hits.hover("map");
        int bx = over ? (int) Math.floor(map.worldX(this.screen.hits.mouseX())) : mc.player == null ? 0 : mc.player.getBlockX();
        int bz = over ? (int) Math.floor(map.worldZ(this.screen.hits.mouseY())) : mc.player == null ? 0 : mc.player.getBlockZ();
        String head = JelloText.t("atlas.layers.atY", "Y {0} · ", AtlasScreen.number(slice));
        TerrainStore store = this.screen.store();
        String dimension = this.screen.dimensionId();
        if (store == null || !store.has(dimension, bx >> 4, bz >> 4)) {
            return head + JelloText.t("atlas.layers.notExplored", "not explored");
        }
        ChunkData chunk = store.peekWithSlices(dimension, bx >> 4, bz >> 4);
        if (chunk == null) {
            return head + "…"; // the caves are loading
        }
        if (!chunk.hasSlices()) {
            return head + JelloText.t("atlas.layers.notExplored", "not explored");
        }
        long now = System.currentTimeMillis();
        if (now - this.masksAt > 2000) {
            this.masks.clear();
            this.masksAt = now;
        }
        long[] bits = this.masks.computeIfAbsent((long) (bx >> 4) << 32 | (bz >> 4) & 0xFFFFFFFFL, k -> chunk.unpackSlices());
        int column = (bx & 15) + (bz & 15) * 16;
        if (bits == null || chunk.height[column] < slice) {
            return head + JelloText.t("atlas.layers.openSky", "open sky");
        }
        if (ChunkData.sliceBit(bits, 2, slice, column)) {
            return head + JelloText.t("atlas.layers.built", "built");
        }
        if (ChunkData.sliceBit(bits, 1, slice, column)) {
            return head + JelloText.t("atlas.layers.fluid", "water or lava");
        }
        return head + (ChunkData.sliceBit(bits, 0, slice, column) ? JelloText.t("atlas.layers.openSpace", "open space")
                : slice < 0 ? JelloText.t("atlas.layers.deepslate", "deepslate") : JelloText.t("atlas.layers.stone", "stone"));
    }

    private void slider(Paint p, float x, float y, float h) {
        this.screen.widgets.pill(p, x, y, 44, h);
        p.mid("Y 64", x + 22, y + 18, 11, Style.ink2(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
        p.mid("−60", x + 22, y + h - 18, 11, Style.ink2(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
        float top = y + 31;
        float bottom = y + h - 31;
        int value = this.screen.sliceY == null ? TOP : this.screen.sliceY;
        float t = (TOP - value) / (float) (TOP - BOTTOM);
        p.gradient(x + 20, top, 4, bottom - top, Style.accent(), Style.accentDeep());
        float knob = top + (bottom - top) * t;
        p.shadow(x + 12, knob - 10, 20, 20, 10, Style.Elevation.CARD);
        p.circle(x + 22, knob, 10, Style.card());
        p.ring(x + 22, knob, 10, 2.5F, Ui6Color.withAlpha(Style.accent(), 0.9F));
        this.screen.hits.add("yslider", x, top - 8, 44, bottom - top + 16)
                .drag((mx, my) -> this.set(Math.round(TOP - Math.max(0, Math.min(1, (my - top) / (bottom - top))) * (TOP - BOTTOM))))
                .scroll(amount -> this.set(value + (int) Math.signum(amount) * 2));
    }

    /** The heights to jump to; returns the right edge of the widest. */
    private float presets(Paint p, float x, float y) {
        Integer[] values = {null, 40, 0, -20};
        String[] names = {"Surface", "Y 40", "Y 0", "Y −20"};
        String[] labels = {JelloText.t("atlas.layers.surface", "Surface"), "Y 40", "Y 0", "Y −20"};
        float at = y;
        float right = x;
        for (int i = 0; i < values.length; i++) {
            Integer value = values[i];
            boolean on = java.util.Objects.equals(this.screen.sliceY, value);
            String id = "preset:" + names[i];
            float w = p.textWidth(labels[i], 13, Paint.Weight.LIGHT) + 22;
            p.shadow(x, at, w, 26, 13, Style.Elevation.CARD);
            p.round(x, at, w, 26, 13, on ? Style.accent() : this.screen.hits.hover(id) ? Style.card() : Style.card(0.9F));
            p.mid(labels[i], x + w / 2, at + 13, 13, on ? Style.onAccent() : Style.ink(),
                    on ? Paint.Weight.MEDIUM : Paint.Weight.LIGHT, Ui6Canvas.Align.CENTER);
            this.screen.hits.add(id, x, at, w, 26).click(() -> this.screen.sliceY = value);
            right = Math.max(right, x + w);
            at += 32;
        }
        return right;
    }
}
