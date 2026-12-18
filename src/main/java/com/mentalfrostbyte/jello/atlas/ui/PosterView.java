package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.render.PosterRenderer;
import com.mentalfrostbyte.jello.screenshots.ShotActions;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Poster export: a live preview of the sheet, its style, area and size, and saving it. */
final class PosterView extends View {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "atlas-poster");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private static String[] styleNames() {
        return new String[] {JelloText.t("atlas.poster.styleClassic", "Classic"), JelloText.t("atlas.poster.stylePaper", "Paper"),
                JelloText.t("atlas.poster.styleBlueprint", "Blueprint"), JelloText.t("atlas.poster.styleNight", "Night")};
    }
    private static final int PRINT_WIDTH = 4961;
    private static final int PRINT_HEIGHT = 3508;
    private static final int SCREEN_WIDTH = 3840;
    private static final int SCREEN_HEIGHT = 2160;

    private String previewKey = "";
    private long previewAt;
    private volatile boolean previewing;
    private volatile @Nullable BufferedImage pending;
    private @Nullable Ui6Texture preview;
    private String thumbKey = "";
    private volatile boolean thumbing;
    private volatile BufferedImage @Nullable [] pendingThumbs;
    private final Ui6Texture[] thumbs = new Ui6Texture[4];
    private volatile boolean exporting;
    private volatile @Nullable Path saved;
    private String savedKey = "";

    PosterView(AtlasScreen screen) {
        super(screen);
    }

    @Override
    String subtitle() {
        return JelloText.t("atlas.poster.subtitle", "Poster export");
    }

    @Override
    float sideWidth() {
        return 380;
    }

    @Override
    void opened() {
        this.previewKey = "";
        this.thumbKey = "";
        this.saved = null;
    }

    boolean busy() {
        return this.previewing || this.thumbing || this.exporting || this.preview == null;
    }

    void release() {
        if (this.preview != null) {
            this.preview.release();
            this.preview = null;
        }
        for (int i = 0; i < this.thumbs.length; i++) {
            if (this.thumbs[i] != null) {
                this.thumbs[i].release();
                this.thumbs[i] = null;
            }
        }
        this.previewKey = "";
        this.thumbKey = "";
    }

    // ------------------------------------------------------------------------------------------------ what

    /** The area in blocks: west, north, width, height, fitted to the sheet's shape. */
    private double[] area(AtlasSettings settings) {
        double aspect = settings.print ? (double) PRINT_WIDTH / PRINT_HEIGHT : (double) SCREEN_WIDTH / SCREEN_HEIGHT;
        TerrainStore store = this.screen.store();
        double cx = this.screen.camera.x;
        double cz = this.screen.camera.z;
        double width = 844 / this.screen.camera.zoom;
        double height = 568 / this.screen.camera.zoom;
        if (settings.area == AtlasSettings.Area.EXPLORED && store != null) {
            int[] bounds = store.bounds(this.screen.dimensionId());
            if (bounds != null) {
                width = (bounds[2] - bounds[0] + 1) * 16.0;
                height = (bounds[3] - bounds[1] + 1) * 16.0;
                cx = bounds[0] * 16.0 + width / 2;
                cz = bounds[1] * 16.0 + height / 2;
            }
        } else if (settings.area == AtlasSettings.Area.HOME) {
            BlockPos home = this.home();
            cx = home.getX();
            cz = home.getZ();
            width = 420;
            height = 300;
        }
        width = Math.max(120, width);
        height = Math.max(80, height);
        if (width / height < aspect) {
            width = height * aspect;
        } else {
            height = width / aspect;
        }
        return new double[] {Math.floor(cx - width / 2), Math.floor(cz - height / 2), Math.ceil(width), Math.ceil(height)};
    }

    private BlockPos home() {
        var snapshots = this.screen.atlas.snapshots();
        if (snapshots != null && snapshots.latest() != null) {
            return new BlockPos(snapshots.latest().homeX(), 64, snapshots.latest().homeZ());
        }
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? BlockPos.ZERO : Atlas.home(mc.player.blockPosition());
    }

    private PosterRenderer.@Nullable Spec spec(AtlasSettings.Style style, boolean overlays) {
        TerrainStore store = this.screen.store();
        if (store == null) {
            return null;
        }
        AtlasSettings settings = this.screen.atlas.settings();
        double[] area = this.area(settings);
        List<PosterRenderer.Pin> places = new ArrayList<>();
        if (overlays && (settings.posterPins || settings.posterLabels)) {
            for (Waypoint waypoint : this.screen.waypoints(this.screen.dim)) {
                if (waypoint.visible() && waypoint.type() != Waypoint.Type.DEATH && waypoint.type() != Waypoint.Type.LOGOUT) {
                    places.add(new PosterRenderer.Pin(waypoint.name(), waypoint.pos().getX(), waypoint.pos().getZ(), waypoint.color()));
                }
            }
        }
        Minecraft mc = Minecraft.getInstance();
        BlockPos home = this.home();
        boolean showsHome = home.getX() >= area[0] && home.getX() <= area[0] + area[2]
                && home.getZ() >= area[1] && home.getZ() <= area[1] + area[3];
        String caption = (showsHome ? JelloText.t("atlas.poster.homeBase", "Home base") : com.mentalfrostbyte.jello.waypoint.impl.DimensionMath.displayName(this.screen.dim))
                + (mc.level == null ? "" : " · " + JelloText.t("atlas.poster.day", "Day {0}", Atlas.day(mc.level)))
                + " · " + JelloText.t("atlas.poster.explored", "{0} explored",
                        SideParts.area(store.chunkCount(this.screen.dimensionId()) * 256.0 / 1.0E6));
        return new PosterRenderer.Spec(store, this.screen.dimensionId(), area[0], area[1], area[2], area[3], style,
                overlays && settings.posterGrid, overlays && settings.posterLabels, overlays && settings.posterPins,
                overlays && settings.posterTitle, this.screen.worldLabel(), caption, places);
    }

    private void refresh(int previewWidth, int previewHeight) {
        AtlasSettings settings = this.screen.atlas.settings();
        double[] area = this.area(settings);
        String where = settings.print + ":" + (long) area[0] + ":" + (long) area[1] + ":" + (long) area[2] + ":" + this.screen.dimensionId();
        String key = where + ":" + settings.style + settings.posterGrid + settings.posterLabels + settings.posterPins
                + settings.posterTitle + ":" + previewWidth;
        BufferedImage ready = this.pending;
        if (ready != null) {
            this.pending = null;
            if (this.preview != null) {
                this.preview.release();
            }
            this.preview = Ui6Texture.of("atlas poster", ready);
        }
        BufferedImage[] small = this.pendingThumbs;
        if (small != null) {
            this.pendingThumbs = null;
            for (int i = 0; i < small.length; i++) {
                if (this.thumbs[i] != null) {
                    this.thumbs[i].release();
                }
                this.thumbs[i] = Ui6Texture.of("atlas style", small[i]);
            }
        }
        long now = System.currentTimeMillis();
        if (!this.previewing && (!key.equals(this.previewKey) || now - this.previewAt > 6000)) {
            PosterRenderer.Spec spec = this.spec(settings.style, true);
            if (spec != null) {
                this.previewKey = key;
                this.previewAt = now;
                this.previewing = true;
                WORKER.execute(() -> {
                    try {
                        this.pending = PosterRenderer.render(spec, previewWidth, previewHeight);
                    } catch (RuntimeException | OutOfMemoryError e) {
                        Client.logger.warn("Atlas: could not draw the poster preview", e);
                    } finally {
                        this.previewing = false;
                    }
                });
            }
        }
        if (!this.thumbing && !where.equals(this.thumbKey)) {
            List<PosterRenderer.Spec> specs = new ArrayList<>();
            for (AtlasSettings.Style style : AtlasSettings.Style.values()) {
                PosterRenderer.Spec spec = this.spec(style, false);
                if (spec != null) {
                    specs.add(spec);
                }
            }
            if (specs.size() == 4) {
                this.thumbKey = where;
                this.thumbing = true;
                WORKER.execute(() -> {
                    try {
                        BufferedImage[] out = new BufferedImage[4];
                        for (int i = 0; i < 4; i++) {
                            out[i] = PosterRenderer.render(specs.get(i), 158, 116);
                        }
                        this.pendingThumbs = out;
                    } catch (RuntimeException | OutOfMemoryError e) {
                        Client.logger.warn("Atlas: could not draw the style thumbnails", e);
                    } finally {
                        this.thumbing = false;
                    }
                });
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ side

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        AtlasSettings settings = this.screen.atlas.settings();
        SideParts.title(p, x, y, JelloText.t("atlas.poster.title", "Poster"), null);
        p.mid(JelloText.t("atlas.poster.lead", "Turn the Atlas into a print or a wallpaper."), x + 20, y + 61, 13, Style.ink3(), Paint.Weight.LIGHT);

        this.screen.widgets.section(p, JelloText.t("atlas.poster.style", "Style"), x + 20, y + 91);
        AtlasSettings.Style[] styles = AtlasSettings.Style.values();
        for (int i = 0; i < styles.length; i++) {
            AtlasSettings.Style style = styles[i];
            boolean on = settings.style == style;
            float tx = x + 20 + i * 87;
            String id = "poster-style:" + i;
            if (on) {
                p.shadow(tx, y + 104, 79, 58, 11, Style.Elevation.ACCENT);
                p.round(tx - 3, y + 101, 85, 64, 13, Style.accent());
            }
            p.round(tx, y + 104, 79, 58, 10, Style.wash(0.4F));
            if (this.thumbs[i] != null) {
                p.image(this.thumbs[i], tx, y + 104, 79, 58, 10, Ui6Canvas.Fit.COVER, 1);
            }
            p.mid(styleNames()[i], tx + 39.5F, y + 174, 12, on ? Style.accentText() : Style.ink2(),
                    on ? Paint.Weight.MEDIUM : Paint.Weight.LIGHT, Ui6Canvas.Align.CENTER);
            this.screen.hits.add(id, tx, y + 104, 79, 78).click(() -> settings.style = style);
        }

        this.screen.widgets.section(p, JelloText.t("atlas.poster.area", "Area"), x + 20, y + 203);
        this.screen.widgets.segmented(p, "poster-area", x + 20, y + 216, w - 40, 34, new String[] {JelloText.t("atlas.poster.areaExplored", "Explored"), JelloText.t("atlas.poster.areaScreen", "On screen"),
                JelloText.t("atlas.poster.areaHome", "Around Home")},
                settings.area.ordinal(), i -> settings.area = AtlasSettings.Area.values()[i]);
        double[] area = this.area(settings);
        String size = Math.round(area[2]) + " × " + Math.round(area[3]);
        String what = switch (settings.area) {
            case EXPLORED -> JelloText.t("atlas.poster.whatExplored", "Everything you have explored: {0} blocks", size);
            case SCREEN -> JelloText.t("atlas.poster.whatScreen", "What is on screen right now: {0} blocks", size);
            case HOME -> JelloText.t("atlas.poster.whatHome", "Home base and its farms: {0} blocks", size);
        };
        p.mid(what, x + 21, y + 264, 12, Style.ink3(), Paint.Weight.LIGHT);

        this.screen.widgets.section(p, JelloText.t("atlas.poster.size", "Size"), x + 20, y + 292);
        this.screen.widgets.segmented(p, "poster-size", x + 20, y + 306, w - 40, 34, new String[] {JelloText.t("atlas.poster.sizeA3", "A3 print"), JelloText.t("atlas.poster.size4k", "4K wallpaper")},
                settings.print ? 0 : 1, i -> settings.print = i == 0);

        this.screen.widgets.section(p, JelloText.t("atlas.poster.show", "Show"), x + 20, y + 360);
        this.show(p, "grid", x + 20, y + 373, JelloText.t("atlas.poster.grid", "Grid"), settings.posterGrid, () -> settings.posterGrid = !settings.posterGrid);
        this.show(p, "labels", x + 192, y + 373, JelloText.t("atlas.poster.labels", "Labels"), settings.posterLabels, () -> settings.posterLabels = !settings.posterLabels);
        this.show(p, "pins", x + 20, y + 415, JelloText.t("atlas.poster.pins", "Pins"), settings.posterPins, () -> settings.posterPins = !settings.posterPins);
        this.show(p, "title", x + 192, y + 415, JelloText.t("atlas.poster.titleBlock", "Title block"), settings.posterTitle, () -> settings.posterTitle = !settings.posterTitle);

        float foot = y + h - 92;
        p.rect(x, foot, w, 1, Style.divider());
        int pw = settings.print ? PRINT_WIDTH : SCREEN_WIDTH;
        int ph = settings.print ? PRINT_HEIGHT : SCREEN_HEIGHT;
        float lead = p.mid(pw + " × " + ph + " px", x + 20, foot + 21, 13, Style.ink(), Paint.Weight.MEDIUM);
        String about = (settings.print ? "PNG · 300 dpi" : "PNG") + " · "
                + JelloText.t("atlas.poster.about", "about {0} MB", Math.max(1, Math.round(pw * (long) ph * 0.75 / 1.0E6)));
        p.mid(about, x + 33 + lead, foot + 21.5F, 13, Style.ink3(), Paint.Weight.LIGHT);

        this.screen.widgets.button(p, "poster-copy", x + 20, foot + 38, 88, 38, "copy", JelloText.t("atlas.poster.copy", "Copy"), Ui6Widgets.ButtonKind.TONAL, this::copy);
        String key = this.exportKey();
        boolean done = this.saved != null && key.equals(this.savedKey);
        String label = this.exporting ? JelloText.t("atlas.poster.drawing", "Drawing…")
                : done ? JelloText.t("atlas.poster.savedShow", "Saved · show file") : JelloText.t("atlas.poster.save", "Save poster");
        p.push();
        if (this.exporting) {
            p.alpha(0.6F);
        }
        this.screen.widgets.button(p, "poster-save", x + 116, foot + 38, w - 137, 38, done ? "folder" : "download", label,
                Ui6Widgets.ButtonKind.PRIMARY, () -> {
                    Path file = this.saved;
                    if (done && file != null) {
                        ShotActions.showInFolder(file, ok -> {
                            if (!ok) {
                                this.screen.toast(JelloText.t("atlas.poster.folderFailed", "Could not open the folder"));
                            }
                        });
                    } else {
                        this.save();
                    }
                });
        p.pop();
    }

    private void show(Paint p, String key, float x, float y, String label, boolean on, Runnable flip) {
        String id = "poster-show:" + key;
        p.round(x, y, 164, 36, 11, this.screen.hits.hover(id) ? Style.wash(0.08F) : Style.wash(0.05F));
        p.mid(label, x + 12, y + 18, 14, Style.ink(), Paint.Weight.LIGHT);
        this.screen.hits.add(id, x, y, 164, 36).click(flip);
        this.screen.widgets.toggle(p, id, x + 153, y + 18, on, flip);
    }

    // ------------------------------------------------------------------------------------------------ pane

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        AtlasSettings settings = this.screen.atlas.settings();
        p.gradient(x, y, w, h, Style.stageTop(), Style.stageBottom());
        float sw = w - 76;
        float sh = settings.print ? sw * PRINT_HEIGHT / PRINT_WIDTH : sw * SCREEN_HEIGHT / SCREEN_WIDTH;
        float sx = x + 38;
        float sy = y + 35 + Math.max(0, (h - 70 - sh) / 2);
        float lead = p.mid(JelloText.t("atlas.poster.preview", "Preview · "), sx, sy - 16, 13, Style.onDark(0.65F), Paint.Weight.LIGHT);
        p.mid(settings.print ? JelloText.t("atlas.poster.previewA3", "A3 print, landscape") : JelloText.t("atlas.poster.preview4k", "4K wallpaper, 16:9"), sx + lead, sy - 16, 13, Style.onAccent(), Paint.Weight.MEDIUM);
        this.refresh(Math.round(sw * p.pixels()), Math.round(sh * p.pixels()));
        p.shadow(sx, sy, sw, sh, 3, Style.Elevation.POPOVER);
        p.round(sx, sy, sw, sh, 3, Style.onDark(0.08F));
        if (this.preview != null) {
            p.image(this.preview, sx, sy, sw, sh, 3, Ui6Canvas.Fit.STRETCH, 1);
        } else {
            p.mid(this.screen.store() == null ? JelloText.t("atlas.footer.nothing", "Nothing explored yet") : JelloText.t("atlas.poster.drawingPreview", "Drawing the preview…"), sx + sw / 2, sy + sh / 2, 15,
                    Style.onDark(0.8F), Paint.Weight.LIGHT, Ui6Canvas.Align.CENTER);
        }
    }

    // ------------------------------------------------------------------------------------------------ export

    private String exportKey() {
        AtlasSettings settings = this.screen.atlas.settings();
        return "" + settings.style + settings.area + settings.print + settings.posterGrid + settings.posterLabels
                + settings.posterPins + settings.posterTitle;
    }

    /** Draws the full-size sheet into {@code file} and hands it back on the client thread; null when it failed. */
    private void export(Path file, Consumer<@Nullable Path> done) {
        AtlasSettings settings = this.screen.atlas.settings();
        PosterRenderer.Spec spec = this.spec(settings.style, true);
        if (spec == null || this.exporting) {
            return;
        }
        boolean print = settings.print;
        this.exporting = true;
        WORKER.execute(() -> {
            Path result = null;
            try {
                BufferedImage image = PosterRenderer.render(spec, print ? PRINT_WIDTH : SCREEN_WIDTH, print ? PRINT_HEIGHT : SCREEN_HEIGHT);
                PosterRenderer.write(image, file, print);
                result = file;
            } catch (Exception | OutOfMemoryError e) {
                Client.logger.warn("Atlas: could not save the poster", e);
            }
            Path out = result;
            Minecraft.getInstance().execute(() -> {
                this.exporting = false;
                done.accept(out);
            });
        });
    }

    void save() {
        String name = "atlas-poster-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")) + ".png";
        Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots").resolve(name);
        String key = this.exportKey();
        this.export(file, result -> {
            if (result == null) {
                this.screen.toast(JelloText.t("atlas.poster.saveFailed", "Could not save the poster"));
            } else {
                this.saved = result;
                this.savedKey = key;
                this.screen.toast(JelloText.t("atlas.poster.saved", "Poster saved to your screenshots"));
            }
        });
    }

    private void copy() {
        // a passing file for the clipboard: kept out of the Atlas folder, which cloud sync uploads
        Path temp = Path.of(System.getProperty("java.io.tmpdir"), "jello-atlas-clipboard.png");
        this.export(temp, result -> {
            if (result == null) {
                this.screen.toast(JelloText.t("atlas.poster.drawFailed", "Could not draw the poster"));
            } else {
                ShotActions.copyImage(result, ok -> this.screen.toast(ok ? JelloText.t("atlas.poster.copied", "Poster copied") : JelloText.t("atlas.poster.copyFailed", "Could not copy the image")));
            }
        });
    }
}
