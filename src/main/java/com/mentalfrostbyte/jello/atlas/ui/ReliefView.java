package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import com.mentalfrostbyte.jello.atlas.render.Mesh;
import com.mentalfrostbyte.jello.atlas.render.ReliefField;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The terrain standing up: an orbiting perspective view of the height field, with sun and cast shadows. */
final class ReliefView extends View {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "atlas-relief");
        thread.setDaemon(true);
        return thread;
    });
    private static final float PITCH = 52;
    /** Sun presets: name, where it shines from (x, z), degrees above the horizon, what the panel says. */
    private static String[] sunNames() {
        return new String[] {JelloText.t("atlas.relief.sunMorning", "Morning"), JelloText.t("atlas.relief.sunNoon", "Noon"), JelloText.t("atlas.relief.sunDusk", "Dusk")};
    }
    private static final double[] SUN_AZIMUTH = {112.5, 180, 247.5};
    private static final double[] SUN_ELEVATION = {22, 66, 24};
    private static String[] sunFrom() {
        return new String[] {JelloText.t("atlas.relief.fromESE", "from the east-southeast"), JelloText.t("atlas.relief.fromS", "from the south"),
                JelloText.t("atlas.relief.fromWSW", "from the west-southwest")};
    }

    private float yaw;
    private float pitch = PITCH;
    private int extent;
    private long openedAt;
    private volatile @Nullable ReliefField field;
    private volatile float[] light;
    private volatile boolean sampling;
    private String lightKey = "";
    private String fieldKey = "";
    private long sampledAt;
    private @Nullable Ui6Texture surface;
    private @Nullable Ui6Texture preview;
    private @Nullable ReliefField textured;
    private float dragX;
    private float dragY;
    private boolean dragStarted;
    private long[] order = new long[0];
    /** The camera drawn last, for what a right-click is on. */
    private @Nullable Camera camera;

    ReliefView(AtlasScreen screen) {
        super(screen);
    }

    @Override
    String subtitle() {
        return com.mentalfrostbyte.jello.waypoint.impl.DimensionMath.displayName(this.screen.dim) + " · " + JelloText.t("atlas.relief.relief3d", "3D relief");
    }

    @Override
    void opened() {
        this.openedAt = System.currentTimeMillis();
        this.yaw = 0;
        this.pitch = PITCH;
        this.extent = (int) Math.max(192, Math.min(1024, 800 / this.screen.camera.zoom));
    }

    /** True while the terrain is still being read. */
    boolean busy() {
        return this.sampling || this.field == null;
    }

    private void ensureField() {
        TerrainStore store = this.screen.store();
        if (store == null || this.sampling) {
            return;
        }
        int cx = (int) Math.floor(this.screen.camera.x) & ~7;
        int cz = (int) Math.floor(this.screen.camera.z) & ~7;
        String dimension = this.screen.dimensionId();
        String key = dimension + ":" + cx + ":" + cz + ":" + this.extent;
        if (key.equals(this.fieldKey) && System.currentTimeMillis() - this.sampledAt < 4000) {
            return;
        }
        boolean moved = !key.equals(this.fieldKey);
        this.fieldKey = key;
        this.sampledAt = System.currentTimeMillis();
        if (!moved && this.field != null) {
            return;
        }
        this.sampling = true;
        int wide = this.extent;
        WORKER.execute(() -> {
            try {
                this.field = ReliefField.sample(store, dimension, cx, cz, wide);
                this.lightKey = "";
            } catch (RuntimeException e) {
                Client.logger.warn("Atlas: could not build the relief", e);
            } finally {
                this.sampling = false;
            }
        });
    }

    private int sunIndex() {
        float sun = this.screen.atlas.settings().sun;
        return sun < 0.33F ? 0 : sun < 0.66F ? 1 : 2;
    }

    private float[] sunVector() {
        int i = this.sunIndex();
        double azimuth = Math.toRadians(SUN_AZIMUTH[i]);
        double elevation = Math.toRadians(SUN_ELEVATION[i]);
        // azimuth clockwise from north (-Z), x east
        return new float[] {(float) (Math.sin(azimuth) * Math.cos(elevation)), (float) Math.sin(elevation),
                (float) (-Math.cos(azimuth) * Math.cos(elevation))};
    }

    private float[] lightFor(ReliefField field) {
        AtlasSettings settings = this.screen.atlas.settings();
        String key = System.identityHashCode(field) + ":" + this.sunIndex() + ":" + settings.shadows;
        float[] current = this.light;
        if (!key.equals(this.lightKey) || current == null || current.length != field.width * field.depth) {
            float[] sun = this.sunVector();
            current = field.light(sun[0], sun[1], sun[2], settings.shadows);
            this.light = current;
            this.lightKey = key;
        }
        return current;
    }

    private void textures(ReliefField field) {
        if (this.textured != field) {
            this.release();
            this.textured = field;
            this.surface = Ui6Texture.of("atlas relief", field.surface);
            this.preview = Ui6Texture.of("atlas heights", field.preview);
        }
    }

    void release() {
        if (this.surface != null) {
            this.surface.release();
            this.surface = null;
        }
        if (this.preview != null) {
            this.preview.release();
            this.preview = null;
        }
        this.textured = null;
    }

    // ------------------------------------------------------------------------------------------------ side

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        AtlasSettings settings = this.screen.atlas.settings();
        SideParts.title(p, x, y, JelloText.t("atlas.relief.title", "Relief"), JelloText.t("atlas.relief.subtitle", "Real heights"), Style.accent(0.12F), Style.accentText());
        ReliefField field = this.field;
        float boxY = y + 66;
        p.round(x + 20, boxY, w - 41, 132, 12, Style.voidColor());
        if (field != null && this.preview != null) {
            p.image(this.preview, x + 20, boxY, w - 41, 132, 12, Ui6Canvas.Fit.COVER, 1);
            p.mid("Y " + Math.round(field.minY), x + 30, boxY + 15, 11, Style.card(), Paint.Weight.MEDIUM);
            p.mid("Y " + Math.round(field.maxY), x + w - 31, boxY + 15, 11, Style.card(), Paint.Weight.MEDIUM, Ui6Canvas.Align.RIGHT);
        }
        p.round(x + 27, boxY + 116, w - 55, 10, 5, Style.card(0.4F));
        p.gradientAcross(x + 29, boxY + 118, w - 59, 6, 0xFF000000, 0xFFFFFFFF);

        p.mid(JelloText.t("atlas.relief.exaggeration", "Height exaggeration"), x + 20, y + 221, 13, Style.ink(), Paint.Weight.LIGHT);
        p.mid("×" + JelloNumbers.decimal(settings.exaggeration, 1), x + w - 21, y + 221, 13, Style.ink(),
                Paint.Weight.MEDIUM, Ui6Canvas.Align.RIGHT);
        this.screen.widgets.slider(p, "exaggeration", x + 20, y + 238, w - 41, (settings.exaggeration - 0.5F) / 2.5F,
                v -> settings.exaggeration = Math.round((0.5F + (float) v * 2.5F) * 10) / 10.0F);

        int sun = this.sunIndex();
        SideParts.rowBackground(this.screen, p, "sun", x, y + 252, w, 26, false);
        p.icon("sun", x + 20, y + 258, 14, Style.ink());
        p.mid(JelloText.t("atlas.relief.sun", "Sun"), x + 44, y + 265, 13, Style.ink(), Paint.Weight.LIGHT);
        p.mid(sunNames()[sun] + " · " + sunFrom()[sun], x + w - 21, y + 265, 13, Style.ink3(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
        this.screen.hits.add("sun", x, y + 252, w, 26).click(() -> settings.sun = new float[] {0.5F, 0.82F, 0.15F}[sun]);

        this.check(p, "shadows", x + 20, y + 293, JelloText.t("atlas.relief.shadows", "Cast shadows"), settings.shadows, () -> settings.shadows = !settings.shadows);
        this.check(p, "water", x + 196, y + 293, JelloText.t("atlas.relief.water", "Water"), settings.water, () -> settings.water = !settings.water);
        this.check(p, "contours", x + 20, y + 324, JelloText.t("atlas.relief.contours", "Contour lines"), settings.contours, () -> settings.contours = !settings.contours);
        this.check(p, "labels", x + 192, y + 324, JelloText.t("atlas.relief.labels", "Labels"), settings.reliefLabels, () -> settings.reliefLabels = !settings.reliefLabels);

        this.screen.widgets.section(p, JelloText.t("atlas.relief.peaks", "Peaks and lookouts"), x + 20, y + 354);
        float at = y + 365;
        for (Peak peak : this.peaks(field)) {
            if (at + 38 > y + h - 55) {
                break;
            }
            String id = "peak:" + peak.name() + peak.x() + ":" + peak.z();
            SideParts.rowBackground(this.screen, p, id, x, at, w, 38, false);
            SideParts.disc(p, x + 31, at + 19, 13, peak.color(), peak.icon(), 13);
            p.mid(p.fit(peak.name(), 14, Paint.Weight.MEDIUM, w - 120), x + 55, at + 19, 14, Style.ink(), Paint.Weight.MEDIUM);
            p.mid("Y " + AtlasScreen.number(peak.y()), x + w - 17, at + 19, 13, Style.ink3(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
            this.screen.hits.add(id, x, at, w, 38).click(() -> this.screen.camera.center(peak.x() + 0.5, peak.z() + 0.5));
            at += 38;
        }
        SideParts.footer(this.screen, p, x, y, w, h);
    }

    private record Peak(String name, int x, int y, int z, int color, String icon) {
    }

    /** The highest explored point in view and the highest waypoints. */
    private List<Peak> peaks(@Nullable ReliefField field) {
        List<Peak> out = new ArrayList<>();
        if (field == null) {
            return out;
        }
        for (int n = 0; n < field.height.length; n++) {
            if (field.known[n] && field.height[n] == field.maxY) {
                out.add(new Peak(JelloText.t("atlas.relief.summit", "Summit"), field.x0 + n % field.width * field.cell, Math.round(field.maxY) + 1,
                        field.z0 + n / field.width * field.cell, Style.accentMuted(), "mapfold"));
                break;
            }
        }
        this.screen.waypoints(this.screen.dim).stream().filter(Waypoint::yKnown)
                .filter(w -> w.type() == Waypoint.Type.MANUAL)
                .sorted(Comparator.comparingInt((Waypoint w) -> w.pos().getY()).reversed()).limit(3)
                .forEach(w -> out.add(new Peak(w.name(), w.pos().getX(), w.pos().getY(), w.pos().getZ(), w.color(), SideParts.listIcon(w))));
        out.sort((a, b) -> b.y() - a.y());
        return out;
    }

    private void check(Paint p, String key, float x, float cy, String label, boolean on, Runnable flip) {
        this.screen.widgets.toggle(p, "relief:" + key, x + 34, cy, on, flip);
        p.mid(label, x + 43, cy, 13, Style.ink(), Paint.Weight.LIGHT);
        this.screen.hits.add("relief:" + key, x, cy - 12, 43 + p.textWidth(label, 13, Paint.Weight.LIGHT), 24).click(flip);
    }

    // ------------------------------------------------------------------------------------------------ the view

    /** Perspective projection into the pane. */
    static final class Camera {
        final float cx;
        final float cy;
        final float centreX;
        final float centreZ;
        final float base;
        final float exaggeration;
        final float cosYaw;
        final float sinYaw;
        final float cosPitch;
        final float sinPitch;
        final float distance;
        final float focal;

        Camera(float x0, float z0, float span, float deep, float minY, float meanY, float maxY, float exaggeration, float turned,
               float x, float y, float w, float h, float pitch) {
            this.cx = x + w / 2;
            this.centreX = x0 + span / 2.0F;
            this.centreZ = z0 + deep / 2.0F;
            this.base = minY;
            this.exaggeration = exaggeration;
            double yaw = Math.toRadians(turned);
            double tilt = Math.toRadians(pitch);
            this.cosYaw = (float) Math.cos(yaw);
            this.sinYaw = (float) Math.sin(yaw);
            this.cosPitch = (float) Math.cos(tilt);
            this.sinPitch = (float) Math.sin(tilt);
            this.distance = span * 1.7F;
            // fit the whole block into the pane, measured looking straight north so the size holds while orbiting
            float halfWide = span / 2;
            float halfDeep = deep / 2.0F;
            float top = (meanY + (maxY - meanY) * 0.5F - this.base) * this.exaggeration;
            float right = 0;
            float high = -Float.MAX_VALUE;
            float low = Float.MAX_VALUE;
            for (float corner : new float[] {-halfDeep, halfDeep}) {
                for (float level : new float[] {-4 * this.exaggeration, top}) {
                    float depth = Math.max(1, this.distance - (level * this.sinPitch + corner * this.cosPitch));
                    float up = (level * this.cosPitch - corner * this.sinPitch) / depth;
                    right = Math.max(right, halfWide / depth);
                    high = Math.max(high, up);
                    low = Math.min(low, up);
                }
            }
            this.focal = Math.min(w * 0.45F / right, h * 0.78F / (high - low));
            this.cy = y + h * 0.53F + this.focal * (high + low) / 2;
        }

        /** Writes the screen position and depth of a world point into {@code out[at..at+2]}. */
        void project(double wx, double wy, double wz, float[] out, int at) {
            float x = (float) (wx - this.centreX);
            float y = (float) (wy - this.base) * this.exaggeration;
            float z = (float) (wz - this.centreZ);
            float x1 = x * this.cosYaw - z * this.sinYaw;
            float z1 = x * this.sinYaw + z * this.cosYaw;
            float up = y * this.cosPitch - z1 * this.sinPitch;
            float depth = Math.max(1, this.distance - (y * this.sinPitch + z1 * this.cosPitch));
            out[at] = this.cx + this.focal * x1 / depth;
            out[at + 1] = this.cy - this.focal * up / depth;
            out[at + 2] = depth;
        }

        /**
         * The world (x, z) at height {@code wy} that {@link #project} puts at {@code (sx, sy)}, into {@code out}; false
         * when the line of sight there never comes down to that height (over the horizon).
         */
        boolean unproject(float sx, float sy, double wy, double[] out) {
            double u = (sx - this.cx) / this.focal;
            double v = (this.cy - sy) / this.focal;
            double y = (wy - this.base) * this.exaggeration;
            double slope = v * this.cosPitch - this.sinPitch;
            if (slope >= -1.0E-4) {
                return false;
            }
            double z1 = (v * this.distance - y * (v * this.sinPitch + this.cosPitch)) / slope;
            double depth = this.distance - (y * this.sinPitch + z1 * this.cosPitch);
            if (depth < 1) {
                return false;
            }
            double x1 = u * depth;
            out[0] = this.centreX + x1 * this.cosYaw + z1 * this.sinYaw;
            out[1] = this.centreZ - x1 * this.sinYaw + z1 * this.cosYaw;
            return true;
        }
    }

    /** The block of the terrain under {@code (sx, sy)}: the first ground the line of sight comes down to, or null. */
    private @Nullable BlockPos pick(float sx, float sy) {
        ReliefField field = this.field;
        Camera camera = this.camera;
        if (field == null || camera == null) {
            return null;
        }
        double[] at = new double[2];
        for (float y = field.maxY + 1; y >= field.minY; y -= 0.5F) {
            if (camera.unproject(sx, sy, y, at) && field.contains(at[0], at[1]) && field.heightAt(at[0], at[1]) + 1 >= y) {
                int bx = (int) Math.floor(at[0]);
                int bz = (int) Math.floor(at[1]);
                return new BlockPos(bx, this.screen.surfaceY(bx, bz, this.screen.dim), bz);
            }
        }
        return null;
    }

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        this.ensureField();
        p.gradient(x, y, w, h * 0.55F, Style.skyTop(), Style.skyMiddle());
        p.gradient(x, y + h * 0.55F, w, h * 0.45F, Style.skyMiddle(), Style.skyBottom());
        for (float gx = x + 22; gx < x + w; gx += 44) {
            p.rect(gx, y, 1, h, Style.onDark(0.04F));
        }
        for (float gy = y + 22; gy < y + h; gy += 44) {
            p.rect(x, gy, w, 1, Style.onDark(0.04F));
        }
        this.input(x, y, w, h);
        // the flat map tips over into the relief
        float t = Math.min(1, (System.currentTimeMillis() - this.openedAt) / 800.0F);
        float eased = 1 - (1 - t) * (1 - t) * (1 - t);
        ReliefField field = this.field;
        boolean ready = field != null && field.dimension.equals(this.screen.dimensionId());
        if (ready && eased < 1 && this.screen.textures != null) {
            p.push();
            p.alpha(1 - eased);
            p.scaleAbout(1 - 0.18F * eased, x + w / 2, y + h / 2);
            this.screen.map.draw(p, x, y, w, h, this.flatOptions());
            p.pop();
        }
        if (ready) {
            this.textures(field);
            float pitchNow = 89 + (this.pitch - 89) * eased;
            p.push();
            p.alpha(Math.min(1, Math.max(0, (t - 0.12F) / 0.5F)));
            p.scaleAbout(1.06F - 0.06F * eased, x + w / 2, y + h / 2);
            Camera camera = new Camera(field.x0, field.z0, field.width * field.cell, field.depth * field.cell, field.minY, field.meanY,
                    field.maxY, this.screen.atlas.settings().exaggeration, this.yaw, x, y, w, h, pitchNow);
            this.camera = camera;
            this.terrain(p, field, camera);
            this.pins(p, field, camera);
            p.pop();
        } else {
            p.mid(this.screen.store() == null ? JelloText.t("atlas.footer.nothing", "Nothing explored yet") : JelloText.t("atlas.relief.raising", "Raising the terrain…"), x + w / 2, y + h / 2, 16,
                    Style.onDark(0.8F), Paint.Weight.LIGHT, Ui6Canvas.Align.CENTER);
        }
        this.overlay(p, x, y, w, h);
    }

    private MapPane.Options flatOptions() {
        MapPane.Options options = new MapPane.Options();
        options.pins = false;
        options.players = false;
        options.zoom = false;
        options.coords = false;
        options.scale = false;
        options.toggle = false;
        options.interactive = false;
        options.route = false;
        return options;
    }

    private void input(float x, float y, float w, float h) {
        this.screen.hits.add("relief", x, y, w, h).drag(new Hits.Drag() {
            private boolean started;

            @Override
            public void move(float mx, float my) {
                ReliefView view = ReliefView.this;
                if (this.started) {
                    view.yaw = (view.yaw + (mx - view.dragX) * 0.35F) % 360;
                    view.pitch = Math.max(18, Math.min(85, view.pitch + (my - view.dragY) * 0.3F));
                }
                this.started = true;
                view.dragX = mx;
                view.dragY = my;
            }
        }).rightClick(this::menuAt).scroll(amount -> this.zoom(amount > 0 ? 1 / 1.2F : 1.2F));
    }

    /** The Atlas's menu for the ground under a right-click; the relief stays. */
    private void menuAt(float px, float py) {
        BlockPos pos = this.pick(px, py);
        if (pos != null) {
            this.screen.map.spotMenu(pos, px, py, MapPane.SpotMenu.GO);
        }
    }

    private void zoom(float factor) {
        this.extent = (int) Math.max(96, Math.min(1152, this.extent * factor));
    }

    private void terrain(Paint p, ReliefField field, Camera camera) {
        AtlasSettings settings = this.screen.atlas.settings();
        float[] light = this.lightFor(field);
        int width = field.width;
        int depth = field.depth;
        int cells = width * depth;
        if (this.order.length != cells) {
            this.order = new long[cells];
        }
        float[] probe = new float[3];
        int n = 0;
        for (int j = 0; j < depth; j++) {
            for (int i = 0; i < width; i++) {
                if (!field.known[i + j * width]) {
                    continue;
                }
                camera.project(field.x0 + (i + 0.5) * field.cell, field.minY, field.z0 + (j + 0.5) * field.cell, probe, 0);
                this.order[n++] = (long) Float.floatToIntBits(probe[2]) << 32 | i + j * width;
            }
        }
        Arrays.sort(this.order, 0, n);

        // one textured mesh for tops and sides, so the far-to-near order costs one draw
        Mesh mesh = new Mesh(this.surface);
        float[] v = new float[12];
        float texW = width * field.cell;
        float texH = depth * field.cell + ReliefField.PATCH;
        float plainU = 0.5F;
        float plainV = 1 - ReliefField.PATCH / 2.0F / texH;
        float base = field.minY - 4;
        // which sides can be seen from this yaw
        boolean south = camera.cosYaw > 0.02F;
        boolean north = camera.cosYaw < -0.02F;
        boolean east = camera.sinYaw > 0.02F;
        boolean west = camera.sinYaw < -0.02F;
        for (int k = n - 1; k >= 0; k--) { // far to near
            int at = (int) this.order[k];
            int i = at % width;
            int j = at / width;
            boolean wet = field.water[at];
            float top = wet && !settings.water ? field.bed[at] : field.height[at];
            float lit = light[at];
            double x0 = field.x0 + i * field.cell;
            double x1 = x0 + field.cell;
            double z0 = field.z0 + j * field.cell;
            double z1 = z0 + field.cell;
            int color = wet && !settings.water ? 0x9A8660 : field.color[at];
            if (south) {
                this.side(p, mesh, camera, v, plainU, plainV, x0, x1, z1, z1, top, this.neighbour(field, i, j + 1, base, settings),
                        color, lit * 0.74F, j == depth - 1 || !field.known[at + width], wet);
            }
            if (north) {
                this.side(p, mesh, camera, v, plainU, plainV, x1, x0, z0, z0, top, this.neighbour(field, i, j - 1, base, settings),
                        color, lit * 0.74F, j == 0 || !field.known[at - width], wet);
            }
            if (east) {
                this.side(p, mesh, camera, v, plainU, plainV, x1, x1, z1, z0, top, this.neighbour(field, i + 1, j, base, settings),
                        color, lit * 0.6F, i == width - 1 || !field.known[at + 1], wet);
            }
            if (west) {
                this.side(p, mesh, camera, v, plainU, plainV, x0, x0, z0, z1, top, this.neighbour(field, i - 1, j, base, settings),
                        color, lit * 0.6F, i == 0 || !field.known[at - 1], wet);
            }
            camera.project(x0, top + 1, z0, v, 0);
            camera.project(x0, top + 1, z1, v, 3);
            camera.project(x1, top + 1, z1, v, 6);
            camera.project(x1, top + 1, z0, v, 9);
            boolean plain = wet && !settings.water;
            int c = p.tint(plain ? 0xFF000000 | AtlasRaster.shade(color, lit - 1) : grey(lit));
            float u0 = plain ? plainU : i * field.cell / texW;
            float u1 = plain ? plainU : (i + 1) * field.cell / texW;
            float t0 = plain ? plainV : j * field.cell / texH;
            float t1 = plain ? plainV : (j + 1) * field.cell / texH;
            mesh.quad(p.guiX(v[0]), p.guiY(v[1]), c, u0, t0, p.guiX(v[3]), p.guiY(v[4]), c, u0, t1,
                    p.guiX(v[6]), p.guiY(v[7]), c, u1, t1, p.guiX(v[9]), p.guiY(v[10]), c, u1, t0);
            if (settings.contours && !wet) {
                this.contour(p, mesh, plainU, plainV, field, at, i, j, v);
            }
        }
        p.mesh(mesh);
    }

    private static int grey(float light) {
        int v = Math.round(Math.max(0, Math.min(1, light)) * 255);
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    /** How far down the side of a cell goes: the neighbour's top, or the base at the edge of the map. */
    private float neighbour(ReliefField field, int i, int j, float base, AtlasSettings settings) {
        if (i < 0 || j < 0 || i >= field.width || j >= field.depth || !field.known[i + j * field.width]) {
            return base;
        }
        int n = i + j * field.width;
        return field.water[n] && !settings.water ? field.bed[n] : field.height[n];
    }

    private void side(Paint p, Mesh mesh, Camera camera, float[] v, float u, float t, double xa, double xb, double za, double zb,
                      float top, float bottom, int color, float light, boolean edge, boolean wet) {
        if (bottom >= top) {
            return;
        }
        camera.project(xa, top + 1, za, v, 0);
        camera.project(xa, bottom + 1, za, v, 3);
        camera.project(xb, bottom + 1, zb, v, 6);
        camera.project(xb, top + 1, zb, v, 9);
        // the cut edges of the slab show earth, or deep water
        int a = p.tint(0xFF000000 | AtlasRaster.shade(edge ? (wet ? 0x2E64A8 : 0x6B4C36) : color, light - 1));
        int b = p.tint(0xFF000000 | AtlasRaster.shade(edge ? (wet ? 0x1B3F74 : 0x3E2C20) : color, light - 1.12F));
        mesh.quad(p.guiX(v[0]), p.guiY(v[1]), a, u, t, p.guiX(v[3]), p.guiY(v[4]), b, u, t,
                p.guiX(v[6]), p.guiY(v[7]), b, u, t, p.guiX(v[9]), p.guiY(v[10]), a, u, t);
    }

    /** Lines where the ground crosses every eighth block of height, drawn with the cell so nearer hills hide them. */
    private void contour(Paint p, Mesh mesh, float u, float t, ReliefField field, int at, int i, int j, float[] v) {
        int band = (int) Math.floor(field.height[at] / 8);
        boolean south = j + 1 < field.depth && field.known[at + field.width] && (int) Math.floor(field.height[at + field.width] / 8) != band;
        boolean east = i + 1 < field.width && field.known[at + 1] && (int) Math.floor(field.height[at + 1] / 8) != band;
        if (south) {
            stroke(p, mesh, u, t, v[3], v[4], v[6], v[7]);
        }
        if (east) {
            stroke(p, mesh, u, t, v[9], v[10], v[6], v[7]);
        }
    }

    private static void stroke(Paint p, Mesh mesh, float u, float t, float x0, float y0, float x1, float y1) {
        float length = (float) Math.max(0.001, Math.hypot(x1 - x0, y1 - y0));
        float nx = -(y1 - y0) / length * 0.45F;
        float ny = (x1 - x0) / length * 0.45F;
        int c = p.tint(0x8CFFFFFF);
        mesh.quad(p.guiX(x0 + nx), p.guiY(y0 + ny), c, u, t, p.guiX(x1 + nx), p.guiY(y1 + ny), c, u, t,
                p.guiX(x1 - nx), p.guiY(y1 - ny), c, u, t, p.guiX(x0 - nx), p.guiY(y0 - ny), c, u, t);
    }

    private void pins(Paint p, ReliefField field, Camera camera) {
        AtlasSettings settings = this.screen.atlas.settings();
        float[] v = new float[3];
        List<Waypoint> waypoints = new ArrayList<>(this.screen.waypoints(this.screen.dim));
        waypoints.removeIf(w -> !field.contains(w.pos().getX(), w.pos().getZ()) || w.type() == Waypoint.Type.DEATH && !settings.deaths
                || w.type() == Waypoint.Type.PORTAL && !settings.portals || w.type() == Waypoint.Type.LOGOUT && !settings.logouts);
        // far pins first
        waypoints.sort(Comparator.comparingDouble(w -> {
            camera.project(w.pos().getX(), field.minY, w.pos().getZ(), v, 0);
            return -v[2];
        }));
        for (Waypoint waypoint : waypoints) {
            float ground = field.heightAt(waypoint.pos().getX(), waypoint.pos().getZ()) + 1;
            camera.project(waypoint.pos().getX() + 0.5, ground, waypoint.pos().getZ() + 0.5, v, 0);
            float bx = v[0];
            float by = v[1];
            float tip = by - 22;
            boolean selected = waypoint.id().equals(this.screen.selected);
            if (selected) {
                p.ring(bx, by, 17, 2, Style.card());
                p.ring(bx, by, 20, 3, Ui6Color.withAlpha(waypoint.color(), 0.55F));
            }
            p.line(bx, by, bx, tip, 2, Style.card());
            float size = selected ? 1.1F : 1;
            p.sprite(Icons.pin(MapPane.glyph(waypoint), waypoint.color() | 0xFF000000, size * p.pixels()),
                    bx - Icons.PIN_TIP_X * size, tip - Icons.PIN_TIP_Y * size, 1);
            if (settings.reliefLabels) {
                String text = selected ? waypoint.name() + " · Y " + AtlasScreen.number(waypoint.pos().getY()) : waypoint.name();
                this.screen.widgets.label(p, text, bx + 17, tip - 27, selected ? waypoint.color() | 0xFF000000 : Style.card(0.93F),
                        selected ? Style.card() : Style.ink());
            }
            this.screen.hits.add("relief-pin:" + waypoint.id(), bx - 16, tip - 40, 32, 44).click(() -> this.screen.selected = waypoint.id())
                    .rightClick((a, b) -> this.screen.waypointMenu(a, b, waypoint));
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && this.screen.dim.equals(this.screen.playerDim()) && field.contains(mc.player.getX(), mc.player.getZ())) {
            camera.project(mc.player.getX(), field.heightAt(mc.player.getX(), mc.player.getZ()) + 2, mc.player.getZ(), v, 0);
            p.shadow(v[0] - 8, v[1] - 8, 16, 16, 8, Style.Elevation.CARD);
            p.circle(v[0], v[1], 8, Style.card());
            p.circle(v[0], v[1], 5.5F, Style.accent());
        }
    }

    private void overlay(Paint p, float x, float y, float w, float h) {
        float lead = p.textWidth(JelloText.t("atlas.relief.relief3d", "3D relief"), 13, Paint.Weight.MEDIUM);
        String rest = JelloText.t("atlas.relief.hint", "· drag to orbit · scroll to zoom");
        float total = 34 + lead + 7 + p.textWidth(rest, 13, Paint.Weight.LIGHT) + 14;
        p.round(x + 16, y + 16, total, 30, 15, Style.darkFill(0.7F), 1, Style.onDark(0.2F));
        p.icon("cube", x + 29, y + 24, 14, Style.onAccent(), 2);
        p.mid(JelloText.t("atlas.relief.relief3d", "3D relief"), x + 50, y + 31, 13, Style.onAccent(), Paint.Weight.MEDIUM);
        p.mid(rest, x + 57 + lead, y + 31, 13, Style.onDark(0.85F), Paint.Weight.LIGHT);

        int sun = this.sunIndex();
        String left = JelloText.t("atlas.relief.pitchYaw", "Pitch {0}° · Yaw {1}°", Math.round(this.pitch), Math.round((this.yaw % 360 + 360) % 360));
        String right = JelloText.t("atlas.relief.sunAbove", "Sun {0}° above the horizon", Math.round(SUN_ELEVATION[sun]));
        float lw = p.textWidth(left, 13, Paint.Weight.LIGHT);
        float rw = p.textWidth(right, 13, Paint.Weight.LIGHT);
        this.screen.widgets.pill(p, x + 16, y + h - 44, lw + rw + 43, 28);
        p.mid(left, x + 28, y + h - 30, 13, Style.ink(), Paint.Weight.LIGHT);
        p.circle(x + 28 + lw + 9.5F, y + h - 30, 1.5F, Style.ink3());
        p.mid(right, x + 28 + lw + 19, y + h - 30, 13, Style.ink2(), Paint.Weight.LIGHT);

        this.screen.map.dimensionToggle(p, x + w - 16, y + 16);
        float bx = x + w - 52;
        this.screen.widgets.roundButton(p, "btn-layers", bx, y + 62, "layers", Style.ink(),
                () -> this.screen.show(AtlasScreen.Board.LAYERS));
        this.screen.widgets.roundButton(p, "btn-timeline", bx, y + 106, "clock", Style.ink(),
                () -> this.screen.show(AtlasScreen.Board.TIMELINE));
        this.screen.widgets.roundButton(p, "btn-poster", bx, y + 150, "camera", Style.ink(),
                () -> this.screen.show(AtlasScreen.Board.POSTER));
        float top = y + h - 180;
        this.screen.widgets.roundButton(p, "btn-locate", bx, top, "locate", Style.accent(), () -> {
            this.screen.centreOnPlayer();
            this.yaw = 0;
            this.pitch = PITCH;
        });
        p.shadow(bx, top + 44, 36, 73, 18, Style.Elevation.CARD);
        p.round(bx, top + 44, 36, 73, 18, Style.card(0.94F));
        p.icon("plus", bx + 9, top + 53, 18, Style.ink(), 2);
        p.rect(bx + 8, top + 80, 20, 1, Style.divider());
        p.icon("minus", bx + 9, top + 90, 18, Style.ink(), 2);
        this.screen.hits.add("btn-zoom-in", bx, top + 44, 36, 36).click(() -> this.zoom(1 / 1.3F));
        this.screen.hits.add("btn-zoom-out", bx, top + 81, 36, 36).click(() -> this.zoom(1.3F));
    }
}
