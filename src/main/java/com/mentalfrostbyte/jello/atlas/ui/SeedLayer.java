package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.render.Mesh;
import com.mentalfrostbyte.jello.atlas.seed.SeedFit;
import com.mentalfrostbyte.jello.atlas.seed.SeedMap;
import com.mentalfrostbyte.jello.atlas.seed.SeedStructures;
import com.mentalfrostbyte.jello.atlas.seed.SeedTiles;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets.ButtonKind;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Land worked out from the world's seed on the flat map (boards 04 and 06 to 08): paler and striped where nothing has been
 * explored, with a line around what has, dashed pins for structures, the key, and cards while it is worked out or when the
 * seed doesn't fit. {@link MapPane} calls it between its own layers; what there is to draw comes from {@link SeedMap}.
 */
final class SeedLayer {
    /** The stripes' period and width in pixels of a 1080p screen, and the side of their texture. */
    private static final int STRIPE_PERIOD = 12;
    private static final int STRIPE_WIDTH = 2;
    private static final int STRIPE_SIDE = STRIPE_PERIOD * 21;
    private static final int WHITE = 0xFFFFFFFF;
    private static final float PIN = 30.7F;
    /** Pins closer together than this many board pixels are thinned out. */
    private static final int PIN_ROOM = 64;
    private static final double PINS_FROM = 0.18;
    private static final long CARD_AFTER_MS = 600;
    /** The order pins win their place in: the rarest kind, then by position. */
    private static final Comparator<SeedStructures.Site> FIRST = Comparator.comparing(SeedStructures.Site::kind)
            .thenComparingInt(SeedStructures.Site::x).thenComparingInt(SeedStructures.Site::z);

    private record Pin(SeedStructures.Site site, float x, float y) {
    }

    private final AtlasScreen screen;
    private final MapPane map;
    private float x;
    private float y;
    private float w;
    private float h;
    private SeedMap.State state = SeedMap.State.OFF;
    private @Nullable SeedTiles tiles;
    private boolean structuresComplete = true;
    private @Nullable Ui6Texture stripes;
    private int stripeScale;
    private long workingSince;
    /** Right of the Layers board's height pill, as it was drawn last. */
    private float besideLayers;
    /** Right of its height buttons. */
    private float besideHeights;
    /** Where the key ended, as it was drawn last. */
    private float keyRight;
    /** The coordinate pill's width over predicted land, as it was drawn last. */
    private float coordsW;

    SeedLayer(AtlasScreen screen, MapPane map) {
        this.screen = screen;
        this.map = map;
    }

    // ------------------------------------------------------------------------------------------------ land

    /** Before the explored map: the predicted squares with their stripes. */
    void under(Paint p, float x, float y, float w, float h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.tiles = null;
        if (this.screen.sliceY != null || this.screen.board() == AtlasScreen.Board.TIMELINE) {
            this.state = SeedMap.State.OFF; // under the ground, or a day long ago
            return;
        }
        SeedMap seed = SeedMap.get();
        this.state = seed.state(this.screen.dim);
        if (this.state != SeedMap.State.SHOWN) {
            return;
        }
        this.tiles = seed.tiles(this.screen.dim, this.map.worldX(x), this.map.worldZ(y), this.map.worldX(x + w), this.map.worldZ(y + h),
                this.screen.camera.targetZoom() * p.pixels());
        if (this.tiles == null) {
            return;
        }
        double zoom = this.screen.camera.zoom;
        for (SeedTiles.Picture picture : this.tiles.pictures()) {
            float side = (float) (picture.blocks() * zoom);
            p.tile(picture.texture(), this.map.sx(picture.x()), this.map.sy(picture.z()), side, side, 0, 0, 1, 1, picture.opacity());
        }
        this.stripes(p, this.tiles.striped());
    }

    /** White stripes over {@code parts}, tied to the world so that they move with the map. */
    private void stripes(Paint p, List<SeedTiles.Striped> parts) {
        double pixels = p.pixels();
        int scale = Math.max(1, (int) Math.round(pixels / 1.5));
        if (this.stripes == null || this.stripeScale != scale) {
            if (this.stripes != null) {
                this.stripes.release();
            }
            this.stripes = Ui6Texture.of("atlas stripes", stripes(scale));
            this.stripeScale = scale;
        }
        int side = STRIPE_SIDE * scale;
        double perBlock = this.screen.camera.zoom * pixels;
        // where block 0 lies, in pixels from the pane's corner
        double originX = this.w / 2 * pixels - this.screen.camera.x * perBlock;
        double originZ = this.h / 2 * pixels - this.screen.camera.z * perBlock;
        long anchorX = Math.round(originX);
        long anchorZ = Math.round(originZ);
        int fine = p.tint(Ui6Color.withAlpha(WHITE, 0.16F));
        int rough = p.tint(Ui6Color.withAlpha(WHITE, 0.10F));
        long right = Math.round(this.w * pixels);
        long bottom = Math.round(this.h * pixels);
        Mesh mesh = new Mesh(this.stripes);
        for (SeedTiles.Striped part : parts) {
            long x0 = Math.max(0, Math.round(originX + part.x0() * perBlock));
            long z0 = Math.max(0, Math.round(originZ + part.z0() * perBlock));
            long x1 = Math.min(right, Math.round(originX + part.x1() * perBlock));
            long z1 = Math.min(bottom, Math.round(originZ + part.z1() * perBlock));
            int color = part.rough() ? rough : fine;
            for (long cx = x0; cx < x1; ) {
                long cellX = Math.floorDiv(cx - anchorX, side) * side + anchorX;
                long toX = Math.min(x1, cellX + side);
                for (long cz = z0; cz < z1; ) {
                    long cellZ = Math.floorDiv(cz - anchorZ, side) * side + anchorZ;
                    long toZ = Math.min(z1, cellZ + side);
                    float l = p.guiX((float) (this.x + cx / pixels));
                    float t = p.guiY((float) (this.y + cz / pixels));
                    float r = p.guiX((float) (this.x + toX / pixels));
                    float b = p.guiY((float) (this.y + toZ / pixels));
                    float u0 = (cx - cellX) / (float) side;
                    float v0 = (cz - cellZ) / (float) side;
                    float u1 = (toX - cellX) / (float) side;
                    float v1 = (toZ - cellZ) / (float) side;
                    mesh.quad(l, t, color, u0, v0, l, b, color, u0, v1, r, b, color, u1, v1, r, t, color, u1, v0);
                    cz = toZ;
                }
                cx = toX;
            }
        }
        p.mesh(mesh);
    }

    /** Stripes rising to the right, their edges smoothed; a whole number of periods, so squares of it join up. */
    private static BufferedImage stripes(int scale) {
        int side = STRIPE_SIDE * scale;
        int period = STRIPE_PERIOD * scale;
        double half = STRIPE_WIDTH * scale * Math.sqrt(2) / 2;
        int[] cover = new int[period];
        for (int i = 0; i < period; i++) {
            int in = 0;
            for (int sub = 0; sub < 256; sub++) {
                double at = (i + (sub % 16 + 0.5) / 16 + (sub / 16 + 0.5) / 16) % period;
                in += Math.abs(at - period / 2.0) < half ? 1 : 0;
            }
            cover[i] = Math.min(255, in);
        }
        int[] argb = new int[side * side];
        for (int i = 0; i < argb.length; i++) {
            argb[i] = cover[(i % side + i / side) % period] << 24 | 0xFFFFFF;
        }
        BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, side, side, argb, 0, side);
        return image;
    }

    /** After the explored map: the line around it. */
    void over(Paint p) {
        if (this.tiles == null) {
            return;
        }
        double pixels = p.pixels();
        int[] outline = this.tiles.outline(this.screen.camera.targetZoom() * pixels);
        if (outline == null) {
            return;
        }
        float unit = (float) (Math.max(1, Math.round(pixels / 1.5)) / pixels);
        int color = p.tint(Style.card(0.85F));
        Mesh mesh = new Mesh();
        for (int i = 0; i < outline.length; i += 4) {
            float x0 = snap(this.map.sx(outline[i] * 16.0), pixels) - unit;
            float z0 = snap(this.map.sy(outline[i + 1] * 16.0), pixels) - unit;
            float x1 = snap(this.map.sx(outline[i + 2] * 16.0), pixels) + unit;
            float z1 = snap(this.map.sy(outline[i + 3] * 16.0), pixels) + unit;
            if (x1 < this.x || z1 < this.y || x0 > this.x + this.w || z0 > this.y + this.h) {
                continue;
            }
            float l = p.guiX(x0);
            float t = p.guiY(z0);
            float r = p.guiX(x1);
            float b = p.guiY(z1);
            mesh.quad(l, t, color, l, b, color, r, b, color, r, t, color);
        }
        p.mesh(mesh);
    }

    private static float snap(float at, double pixels) {
        return (float) (Math.round(at * pixels) / pixels);
    }

    // ------------------------------------------------------------------------------------------------ structures

    /** Dashed pins where the seed puts structures, under the player's own pins. */
    void pins(Paint p) {
        this.structuresComplete = true;
        SeedStructures structures = this.tiles == null ? null : SeedMap.get().structures(this.screen.dim);
        double zoom = this.screen.camera.zoom;
        if (structures == null || zoom * p.pixels() < PINS_FROM) {
            return;
        }
        // one pin to a square of the world, so that the choice stays the same while the map moves
        int cell = 16;
        while (cell * this.screen.camera.targetZoom() < PIN_ROOM) {
            cell *= 2;
        }
        double margin = cell + 240 / zoom;
        Map<Long, SeedStructures.Site> best = new HashMap<>();
        for (SeedStructures.Site site : structures.between(this.map.worldX(this.x) - margin, this.map.worldZ(this.y) - margin,
                this.map.worldX(this.x + this.w) + margin, this.map.worldZ(this.y + this.h) + margin)) {
            if (!this.tiles.isExplored(site.x(), site.z())) {
                best.merge(key(Math.floorDiv(site.x(), cell), Math.floorDiv(site.z(), cell)), site, (a, b) -> FIRST.compare(a, b) <= 0 ? a : b);
            }
        }
        this.structuresComplete = structures.complete();
        List<Pin> pins = new ArrayList<>();
        double near = PIN_ROOM * 0.7 / this.screen.camera.targetZoom();
        for (SeedStructures.Site site : best.values()) {
            if (!crowded(best, site, cell, near)) {
                pins.add(new Pin(site, this.map.sx(site.x()), this.map.sy(site.z())));
            }
        }
        pins.sort((a, b) -> FIRST.compare(a.site(), b.site()));

        boolean over = this.screen.hits.hover("map");
        float r = PIN / 2;
        String rest = " · " + JelloText.t("atlas.seed.pin.predicted", "predicted");
        float restW = p.textWidth(rest, 12, Paint.Weight.LIGHT);
        List<float[]> controls = this.controlAreas();
        List<float[]> taken = new ArrayList<>(controls);
        for (Pin pin : pins) {
            taken.add(new float[] {pin.x() - r - 2, pin.y() - r - 2, pin.x() + r + 2, pin.y() + r + 2});
        }
        Ui6Texture disc = Icons.dashedPin("tower", p.pixels(), JelloUi.isUi6());
        Pin hovered = null;
        for (Pin pin : pins) {
            p.sprite(disc, pin.x() - disc.width() / p.pixels() / 2, pin.y() - disc.height() / p.pixels() / 2, 1);
            if (over && Math.hypot(this.screen.hits.mouseX() - pin.x(), this.screen.hits.mouseY() - pin.y()) <= r) {
                hovered = pin;
            }
        }
        int own = controls.size() - 1;
        for (Pin pin : pins) {
            own++; // this pin's box in taken
            if (pin.x() < this.x || pin.x() > this.x + this.w || pin.y() < this.y || pin.y() > this.y + this.h) {
                continue;
            }
            float width = p.textWidth(pin.site().kind().label(), 12, Paint.Weight.MEDIUM) + restW + 18;
            float left = pin.x() + r + 5.5F;
            if (!this.free(taken, left, width, pin.y(), own)) {
                left = pin.x() - r - 5.5F - width;
                if (!this.free(taken, left, width, pin.y(), own)) {
                    continue; // its name shows when it is pointed at
                }
            }
            taken.add(new float[] {left, pin.y() - 11, left + width, pin.y() + 11});
            if (pin != hovered) {
                label(p, pin.site().kind().label(), rest, left, pin.y(), width);
            }
        }
        if (hovered != null) {
            String name = hovered.site().kind().label();
            float width = p.textWidth(name, 12, Paint.Weight.MEDIUM) + restW + 18;
            float left = hovered.x() + r + 5.5F;
            label(p, name, rest, left + width > this.x + this.w - 60 ? hovered.x() - r - 5.5F - width : left, hovered.y(), width);
        }
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** Whether the pin of a neighbouring square that comes first stands too near. */
    private static boolean crowded(Map<Long, SeedStructures.Site> best, SeedStructures.Site site, int cell, double near) {
        int cx = Math.floorDiv(site.x(), cell);
        int cz = Math.floorDiv(site.z(), cell);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                SeedStructures.Site other = best.get(key(cx + dx, cz + dz));
                if (other != null && other != site && FIRST.compare(other, site) < 0
                        && Math.hypot(other.x() - site.x(), other.z() - site.z()) < near) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Where the map's buttons and pills are, as far as every board has them: names keep out of there. */
    private List<float[]> controlAreas() {
        float right = this.x + this.w;
        float bottom = this.y + this.h;
        return List.of(new float[] {right - 60, this.y, right, bottom}, new float[] {right - 144, this.y, right, this.y + 56},
                new float[] {this.x, this.y, Math.max(this.x + 292, this.keyRight + 8), this.y + 88},
                new float[] {this.x, bottom - 48, this.x + Math.max(252, 16 + this.coordsW), bottom},
                new float[] {right - 220, bottom - 44, right, bottom});
    }

    /** Whether a label at {@code cy} is on the map and lies over none of {@code taken} but its own pin. */
    private boolean free(List<float[]> taken, float left, float width, float cy, int own) {
        float top = cy - 11;
        if (left < this.x + 4 || left + width > this.x + this.w - 4 || top < this.y + 2 || top + 22 > this.y + this.h - 2) {
            return false;
        }
        for (int i = 0; i < taken.size(); i++) {
            float[] box = taken.get(i);
            if (i != own && left < box[2] && box[0] < left + width && top < box[3] && box[1] < top + 22) {
                return false;
            }
        }
        return true;
    }

    private static void label(Paint p, String name, String rest, float left, float cy, float width) {
        p.shadow(left, cy - 11, width, 22, 11, Style.Elevation.CARD);
        p.round(left, cy - 11, width, 22, 11, Style.darkFill(0.85F));
        float nameW = p.mid(name, left + 9, cy, 12, Style.onDark(), Paint.Weight.MEDIUM);
        p.mid(rest, left + 9 + nameW, cy, 12, Style.onDark(0.92F), Paint.Weight.LIGHT);
    }

    // ------------------------------------------------------------------------------------------------ key and cards

    /** The key at the map's top left, and under it what there is to say. */
    void controls(Paint p) {
        AtlasScreen.Board board = this.screen.board();
        if (board == AtlasScreen.Board.RELIEF || board == AtlasScreen.Board.TIMELINE) {
            return;
        }
        float left = this.x + 16;
        float top = this.y + switch (board) {
            case SEED -> 16;
            case ROUTE, PARTY -> 58;
            default -> 54; // under the Atlas's own pill
        };
        boolean working = this.state == SeedMap.State.STARTING || this.tiles != null && !this.tiles.settled();
        long now = System.currentTimeMillis();
        if (!working) {
            this.workingSince = now;
        }
        if (this.state == SeedMap.State.SHOWN || this.state == SeedMap.State.STARTING) {
            if (board == AtlasScreen.Board.LAYERS) {
                // beside the height pill where there is room, else beside the height buttons
                boolean room = this.besideLayers > 0 && this.besideLayers + this.key(p, 0, 0, false) < this.x + this.w - 16 - 120 - 8;
                left = room ? this.besideLayers : Math.max(this.x + 152, this.besideHeights);
                top = this.y + (room ? 17 : 56);
            }
            this.keyRight = left + this.key(p, left, top, true);
            float shown = this.screen.anim.appear("seed-working", 0, working && now - this.workingSince > CARD_AFTER_MS, Spring.SNAPPY);
            if (shown > 0.01F) {
                this.workingCard(p, left, top + 36, shown);
            }
        } else if (this.state == SeedMap.State.WRONG && !AiAtlas.owns(this.screen)
                && (board == AtlasScreen.Board.HOME || board == AtlasScreen.Board.LAYERS || board == AtlasScreen.Board.STORAGE)) {
            this.wrongCard(p, board == AtlasScreen.Board.LAYERS ? Math.max(this.x + 152, this.besideHeights) : left, top);
        }
        if (board == AtlasScreen.Board.SEED && this.state == SeedMap.State.SHOWN && !this.screen.dim.equals(Level.OVERWORLD)) {
            this.about(p, this.x + 16, this.y + this.h - 16 - 28 - 8);
        }
    }

    /** "Explored · Predicted from the seed"; returns its width. */
    private float key(Paint p, float left, float top, boolean draw) {
        String explored = JelloText.t("atlas.seed.key.explored", "Explored");
        String predicted = JelloText.t("atlas.seed.key.predicted", "Predicted");
        String from = JelloText.t("atlas.seed.key.from", "from the seed");
        float exploredW = p.textWidth(explored, 12, Paint.Weight.MEDIUM);
        float predictedW = p.textWidth(predicted, 12, Paint.Weight.MEDIUM);
        float swatch = Icons.SWATCH_W + 6.5F;
        float width = 11 + swatch + exploredW + 18 + swatch + predictedW + 6.5F + p.textWidth(from, 12, Paint.Weight.LIGHT) + 11;
        if (!draw) {
            return width;
        }
        boolean nether = this.screen.dim.equals(Level.NETHER);
        boolean end = this.screen.dim.equals(Level.END);
        this.screen.widgets.pill(p, left, top, width, 28);
        float at = left + 11;
        float cy = top + 14;
        p.sprite(Icons.swatch(nether ? 0x7B1010 : end ? 0xEADFA0 : 0x8FBB5C, false, p.pixels(), JelloUi.isUi6()), at, cy - 6, 1);
        at += swatch;
        p.mid(explored, at, cy, 12, Style.ink(), Paint.Weight.MEDIUM);
        at += exploredW + 18;
        p.sprite(Icons.swatch(nether ? 0x7A4650 : end ? 0xA9A793 : 0x59695F, true, p.pixels(), JelloUi.isUi6()), at, cy - 6, 1);
        at += swatch;
        p.mid(predicted, at, cy, 12, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(from, at + predictedW + 6.5F, cy, 12, Style.ink3(), Paint.Weight.LIGHT);
        return width;
    }

    private void workingCard(Paint p, float left, float top, float shown) {
        String title = JelloText.t("atlas.seed.working.title", "Working out land");
        int total = this.tiles == null ? 0 : this.tiles.total();
        int done = this.tiles == null ? 0 : this.tiles.finished();
        String count = total == 0 ? "" : JelloText.t("atlas.seed.working.count", "{0} of {1}", done, total);
        float width = Math.max(248, p.textWidth(title, 12, Paint.Weight.MEDIUM) + p.textWidth(count, 12, Paint.Weight.LIGHT) + 44);
        p.push();
        p.alpha(shown);
        this.card(p, left, top, width, 46);
        p.mid(title, left + 12, top + 17, 12, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(count, left + width - 12, top + 17, 12, Style.ink3(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
        p.round(left + 12, top + 31, width - 24, 4, 2, Style.wash(0.14F));
        float part = this.screen.widgets.ease("seed-working", "bar", total == 0 ? 0 : done / (float) total);
        if (part > 0.01F) {
            p.round(left + 12, top + 31, Math.max(4, (width - 24) * Math.min(1, part)), 4, 2, Style.accent());
        }
        p.pop();
    }

    /** A card over the map, in the look of its pills. */
    private void card(Paint p, float left, float top, float width, float height) {
        p.shadow(left, top, width, height, 12, Style.Elevation.CARD);
        p.round(left, top, width, height, 12, Style.panel(0.92F), 1, Style.card(0.25F));
    }

    /** Board 07: the seed doesn't fit, so nothing predicted is shown. */
    private void wrongCard(Paint p, float left, float top) {
        boolean own = SeedMap.get().ownWorld();
        SeedFit.Result fit = SeedMap.get().fit(this.screen.dim);
        String title = own ? JelloText.t("atlas.seed.wrong.ownTitle", "Your map doesn’t fit this version")
                : JelloText.t("atlas.seed.wrong.title", "This seed doesn’t fit your map");
        String body = JelloText.t("atlas.seed.wrong.body", "Only {0} of {1} chunks match, so predicted land is hidden.", fit.matched(), fit.checked());
        float width = Math.min(373, this.x + this.w - 80 - left);
        List<String> lines = StorageView.wrap(p, body, 11.5F, Paint.Weight.LIGHT, width - 27);
        float height = 77 + lines.size() * 16;
        this.card(p, left, top, width, height);
        this.screen.hits.block("seed-wrong", left, top, width, height);
        p.icon("alert", left + 13, top + 12, 15, SeedView.dangerText(), 2);
        p.mid(title, left + 36, top + 20, 13, Style.ink(), Paint.Weight.MEDIUM);
        float at = top + 41;
        for (String line : lines) {
            p.mid(line, left + 13, at, 11.5F, Style.ink2(), Paint.Weight.LIGHT);
            at += 16;
        }
        SeedView view = SeedView.of(this.screen);
        this.screen.widgets.button(p, "seed-wrong-change", left + 13, top + height - 36, 24, null,
                own ? JelloText.t("atlas.seed.changeVersion", "Change version") : JelloText.t("atlas.seed.changeSeed", "Change seed"),
                ButtonKind.PRIMARY, own ? view::showVersions : view::showEdit);
    }

    /** Board 08: what predicted land leaves out in the Nether and the End. */
    private void about(Paint p, float left, float bottom) {
        boolean nether = this.screen.dim.equals(Level.NETHER);
        String lead = nether ? JelloText.t("atlas.dimension.nether", "Nether") : JelloText.t("atlas.dimension.end", "End");
        String rest = " · " + (nether ? JelloText.t("atlas.seed.aboutNether", "the ground below the roof, lava included")
                : JelloText.t("atlas.seed.aboutEnd", "the tiniest islands aren’t predicted"));
        float leadW = p.textWidth(lead, 13, Paint.Weight.MEDIUM);
        this.screen.widgets.pill(p, left, bottom - 28, leadW + p.textWidth(rest, 13, Paint.Weight.LIGHT) + 24, 28);
        p.mid(lead, left + 12, bottom - 14, 13, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(rest, left + 12 + leadW, bottom - 14, 13, Style.ink2(), Paint.Weight.LIGHT);
    }

    /** Tells the key where the Layers board's height pill and its height buttons end. */
    void besideLayers(float right, float heights) {
        this.besideLayers = right;
        this.besideHeights = heights;
    }

    /** The map's Layers button, lit while Layers or the seed panel is open. */
    void layersButton(Paint p, float bx, float by) {
        AtlasScreen.Board board = this.screen.board();
        if (board == AtlasScreen.Board.LAYERS || board == AtlasScreen.Board.SEED) {
            p.shadow(bx, by, 36, 36, 18, Style.Elevation.ACCENT);
            p.circle(bx + 18, by + 18, 18, Style.accent());
            p.icon("layers", bx + 9, by + 9, 18, Style.onAccent(), 2);
            this.screen.hits.add("btn-layers", bx, by, 36, 36).click(() -> this.screen.show(AtlasScreen.Board.HOME));
        } else {
            this.screen.widgets.roundButton(p, "btn-layers", bx, by, "layers", Style.ink(), () -> this.screen.show(AtlasScreen.Board.LAYERS));
        }
    }

    // ------------------------------------------------------------------------------------------------ coordinates

    /**
     * The coordinate pill over predicted land, its bottom left at (left, bottom); false where the map's own pill says what
     * there is.
     */
    boolean coords(Paint p, float left, float bottom, String position, int bx, int bz) {
        TerrainStore store = this.screen.store();
        if (store == null || store.has(this.screen.dimensionId(), bx >> 4, bz >> 4)) {
            return false;
        }
        String lead;
        String rest = "";
        SeedTiles.Spot spot = this.tiles == null ? null : this.tiles.spot(bx, bz);
        if (spot != null) {
            if (spot.biome() == null) {
                lead = JelloText.t("atlas.seed.workingOut", "Working it out");
            } else {
                lead = JelloText.t("atlas.seed.key.predicted", "Predicted");
                rest = " · " + (spot.biome().isEmpty() ? JelloText.t("atlas.seed.emptySpace", "empty space")
                        : JelloText.t("atlas.seed.spot", "{0}, Y {1}", Biomes.name(spot.biome()), AtlasScreen.number(spot.y() + 1)));
            }
        } else if (this.state == SeedMap.State.TOO_OLD && this.screen.board() == AtlasScreen.Board.SEED) {
            lead = JelloText.t("atlas.seed.notYet", "Not explored yet");
        } else {
            return false;
        }
        float positionW = p.textWidth(position, 13, Paint.Weight.LIGHT);
        float leadW = p.textWidth(lead, 13, Paint.Weight.MEDIUM);
        this.coordsW = positionW + leadW + p.textWidth(rest, 13, Paint.Weight.LIGHT) + 43;
        this.screen.widgets.pill(p, left, bottom - 28, this.coordsW, 28);
        p.mid(position, left + 12, bottom - 14, 13, Style.ink(), Paint.Weight.LIGHT);
        p.circle(left + 12 + positionW + 9.5F, bottom - 14, 1.5F, Style.ink3());
        p.mid(lead, left + 12 + positionW + 19, bottom - 14, 13, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(rest, left + 12 + positionW + 19 + leadW, bottom - 14, 13, Style.ink2(), Paint.Weight.LIGHT);
        return true;
    }

    // ------------------------------------------------------------------------------------------------ state

    /** True while land or structures in view are still worked out (screenshot scenarios). */
    boolean busy() {
        return this.state == SeedMap.State.STARTING || this.tiles != null && (!this.tiles.settled() || !this.structuresComplete);
    }

    /** The map is closed. */
    void release() {
        if (this.stripes != null) {
            this.stripes.release();
            this.stripes = null;
        }
        this.tiles = null;
        SeedMap.get().rest();
    }
}
