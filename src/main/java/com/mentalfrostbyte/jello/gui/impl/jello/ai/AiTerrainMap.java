package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import com.mentalfrostbyte.jello.atlas.render.MapTextures;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The Atlas map inside a Jello AI screen (round 2 Go to boards {@code r2-g1…g7}): the explored terrain from the Atlas's
 * own tiles, your places as pins and you, under a camera of its own. Drag to move, scroll or + and − to zoom, the arrow
 * back to you; a click without a drag is handed back as the block clicked. The pin set with {@link #grabbable} drags
 * instead: a press on it moves it, handing back the block under its point as it goes. Close it with the screen: it
 * holds textures.
 */
public final class AiTerrainMap implements AutoCloseable {
    private static final double MIN_ZOOM = 0.12;
    private static final double MAX_ZOOM = 8.0;
    /** How tall the bands are that follow the rounded corners, in pixels. */
    private static final float CORNER_STEP = 2.0F;

    /** A pin: {@code label} in a white tag over it when it is selected or {@code labelled}. */
    public record Pin(BlockPos pos, int color, String label, @Nullable String sub, boolean selected, boolean labelled) {
    }

    private @Nullable MapTextures textures;
    private @Nullable TerrainStore texturesStore;
    /** The world point at the middle of the map, and design units per block. */
    private double cx;
    private double cz;
    private double zoom = 1.5;
    private boolean placed;
    /** The camera was moved by hand: framing waits until {@link #release()}. */
    private boolean moved;
    private float x;
    private float y;
    private float w;
    private float h;
    private boolean dragging;
    private boolean dragMoved;
    private float lastX;
    private float lastY;
    /** The pin a press can grab (drawn at 1.15, as the goal), the press holding it, and its point's offset from the pointer. */
    private @Nullable BlockPos grabbable;
    private boolean pinHeld;
    private boolean pinGrabbed;
    private float grabDX;
    private float grabDY;
    private @Nullable BlockPos pinAt;

    public float sx(double worldX) {
        return (float) (this.x + this.w / 2.0F + (worldX - this.cx) * this.zoom);
    }

    public float sy(double worldZ) {
        return (float) (this.y + this.h / 2.0F + (worldZ - this.cz) * this.zoom);
    }

    public double worldX(float px) {
        return this.cx + (px - this.x - this.w / 2.0F) / this.zoom;
    }

    public double worldZ(float py) {
        return this.cz + (py - this.y - this.h / 2.0F) / this.zoom;
    }

    public double zoom() {
        return this.zoom;
    }

    /** The pin a press on the map can drag this frame (the target, when it is a pin dropped on the map), or null. */
    public void grabbable(@Nullable BlockPos pin) {
        this.grabbable = pin;
    }

    /** True from a press on the pin until the next press: the target moves by hand, so framing leaves the camera. */
    public boolean pinGrabbed() {
        return this.pinGrabbed;
    }

    /** Lets {@link #frame} move the camera again (a new target, or the arrow pressed). */
    public void release() {
        this.moved = false;
    }

    /**
     * Frames the box {@code [minX, maxX] × [minZ, maxZ]} in the part of the map not under panels, {@code (fx, fy, fw,
     * fh)} in screen units, unless the camera was moved by hand. Call after {@link #draw} set the map's place.
     */
    public void frame(double minX, double minZ, double maxX, double maxZ, float fx, float fy, float fw, float fh) {
        if (this.moved || fw <= 8.0F || fh <= 8.0F) {
            return;
        }

        double spanX = Math.max(48.0, maxX - minX);
        double spanZ = Math.max(48.0, maxZ - minZ);
        this.zoom = clamp(Math.min(fw / spanX, fh / spanZ) * 0.86, MIN_ZOOM, 4.0);
        double midX = (minX + maxX) / 2.0;
        double midZ = (minZ + maxZ) / 2.0;
        this.cx = midX - (fx + fw / 2.0F - this.x - this.w / 2.0F) / this.zoom;
        this.cz = midZ - (fy + fh / 2.0F - this.y - this.h / 2.0F) / this.zoom;
        this.placed = true;
    }

    /**
     * Fits the box {@code [minX, maxX] × [minZ, maxZ]} into a map {@code w} by {@code h}, however small the box is, with a
     * little room around it (the farm's map, which isn't moved by hand). Call before {@link #draw}.
     */
    public void fit(double minX, double minZ, double maxX, double maxZ, float w, float h) {
        this.zoom = clamp(Math.min(w / Math.max(1.0, maxX - minX), h / Math.max(1.0, maxZ - minZ)) * 0.94, MIN_ZOOM, MAX_ZOOM);
        this.cx = (minX + maxX) / 2.0;
        this.cz = (minZ + maxZ) / 2.0;
        this.placed = true;
    }

    /**
     * Draws the terrain of {@code dim} in {@code (x, y, w, h)} with corners of {@code radius}, then the pins and you.
     *
     * @return the block clicked on this frame (a click without a drag), or null
     */
    public @Nullable BlockPos draw(Ui6Context ui, Object id, float x, float y, float w, float h, float radius,
                                   ResourceKey<Level> dim, List<Pin> pins, boolean interactive) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        Minecraft mc = Minecraft.getInstance();
        if (!this.placed && mc.player != null) {
            this.cx = mc.player.getX();
            this.cz = mc.player.getZ();
            this.placed = true;
        }

        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, w, h, radius, AiLook.six() ? 0xFF2E3640 : 0xFF2A2F35);
        this.terrain(ui, dim, radius);
        BlockPos clicked = interactive ? this.input(ui, id, dim) : null;
        c.push();
        c.clip(x, y, w, h);
        for (Pin pin : pins) {
            if (!pin.selected()) {
                this.pin(ui, pin);
            }
        }

        for (Pin pin : pins) {
            if (pin.selected()) {
                this.pin(ui, pin);
            }
        }

        if (mc.player != null && mc.player.level().dimension().equals(dim)) {
            this.me(c, this.sx(mc.player.getX()), this.sy(mc.player.getZ()));
        }

        c.pop();
        return clicked;
    }

    /** The +, − and back-to-you buttons down the right edge, top {@code top}. */
    public void controls(Ui6Context ui, Object id, float right, float top) {
        float size = 40.0F;
        float bx = right - size;
        for (int i = 0; i < 3; i++) {
            float by = top + i * 52.0F;
            Ui6Input.State st = ui.input.widget(AiKit.part(id, i), bx, by, size, size, false);
            if (st.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            Ui6Canvas c = ui.canvas();
            float r = AiLook.six() ? size / 2.0F : 6.0F;
            c.shadow(bx, by, size, size, r, AiLook.cardShadow());
            c.roundRect(bx, by, size, size, r, st.hovered() ? 0xFFF2F4F7 : 0xFFFFFFFF);
            int ink = 0xFF1D2733;
            float mx = bx + size / 2.0F;
            float my = by + size / 2.0F;
            switch (i) {
                case 0 -> {
                    c.rect(mx - 7.0F, my - 1.0F, 14.0F, 2.0F, ink);
                    c.rect(mx - 1.0F, my - 7.0F, 2.0F, 14.0F, ink);
                }
                case 1 -> c.rect(mx - 7.0F, my - 1.0F, 14.0F, 2.0F, ink);
                default -> AiIcon.NAV.draw(c, mx - 9.0F, my - 9.0F, 18.0F, AiLook.accent());
            }

            if (st.clicked()) {
                switch (i) {
                    case 0 -> this.zoomAbout(1.5, this.x + this.w / 2.0F, this.y + this.h / 2.0F);
                    case 1 -> this.zoomAbout(1.0 / 1.5, this.x + this.w / 2.0F, this.y + this.h / 2.0F);
                    default -> {
                        Minecraft mc = Minecraft.getInstance();
                        if (mc.player != null) {
                            this.cx = mc.player.getX();
                            this.cz = mc.player.getZ();
                        }

                        this.moved = false;
                    }
                }
            }
        }
    }

    /** Whether the Atlas has explored the column, so {@link #surfaceY} is its real height. */
    public boolean knows(int bx, int bz, ResourceKey<Level> dim) {
        TerrainStore store = Atlas.get().store();
        return store != null && store.peek(RouteSession.dimensionId(dim), bx >> 4, bz >> 4) != null;
    }

    /** The surface height the Atlas knows at a column, or the player's height where it was never explored. */
    public int surfaceY(int bx, int bz, ResourceKey<Level> dim) {
        TerrainStore store = Atlas.get().store();
        if (store != null) {
            ChunkData chunk = store.peek(RouteSession.dimensionId(dim), bx >> 4, bz >> 4);
            if (chunk != null) {
                return chunk.height[(bx & 15) + (bz & 15) * 16] + 1;
            }
        }

        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? 64 : mc.player.getBlockY();
    }

    @Override
    public void close() {
        if (this.textures != null) {
            this.textures.close();
            this.textures = null;
        }

        this.texturesStore = null;
    }

    // ------------------------------------------------------------------------------------------------ terrain

    private void terrain(Ui6Context ui, ResourceKey<Level> dim, float radius) {
        TerrainStore store = Atlas.get().store();
        if (store != this.texturesStore) {
            this.close();
            this.textures = store == null ? null : new MapTextures(store);
            this.texturesStore = store;
        }

        MapTextures tex = this.textures;
        if (tex == null) {
            return;
        }

        tex.beginFrame();
        Ui6Canvas c = ui.canvas();
        AtlasRaster.Request request = AtlasRaster.Request.surface(RouteSession.dimensionId(dim));
        double pixels = this.zoom * c.unit();
        int level = MapTextures.levelFor(pixels);
        int scale = MapTextures.scaleFor(pixels);
        int span = MapTextures.span(level);
        int tx0 = (int) Math.floor(this.worldX(this.x) / span);
        int tx1 = (int) Math.floor(this.worldX(this.x + this.w) / span);
        int tz0 = (int) Math.floor(this.worldZ(this.y) / span);
        int tz1 = (int) Math.floor(this.worldZ(this.y + this.h) / span);
        // a middle band, and thin ones over and under it that follow the card's rounded corners
        float r = Math.min(radius, Math.min(this.w, this.h) / 2.0F);
        int steps = Math.round(r / CORNER_STEP);
        float tall = steps == 0 ? 0.0F : r / steps + 0.5F; // half a pixel over the next band, so no line shows between them
        List<float[]> bands = new ArrayList<>();
        bands.add(new float[]{this.x, this.y + r, this.w, this.h - 2.0F * r});
        for (int i = 0; i < steps; i++) {
            float at = r * i / steps; // from the card's edge
            float in = r - (float) Math.sqrt(r * r - (r - at) * (r - at));
            bands.add(new float[]{this.x + in, this.y + at, this.w - 2.0F * in, tall});
            bands.add(new float[]{this.x + in, this.y + this.h - at - tall, this.w - 2.0F * in, tall});
        }

        for (float[] band : bands) {
            if (band[2] <= 0.0F || band[3] <= 0.0F) {
                continue;
            }

            c.push();
            c.clip(band[0], band[1], band[2], band[3]);
            for (int tx = tx0; tx <= tx1; tx++) {
                for (int tz = tz0; tz <= tz1; tz++) {
                    Ui6Texture texture = tex.get(request, level, scale, tx, tz);
                    if (texture != null) {
                        float size = (float) (span * this.zoom);
                        c.image(texture, this.sx((double) tx * span), this.sy((double) tz * span), size, size, 0.0F,
                                Ui6Canvas.Fit.STRETCH, 0xFFFFFFFF);
                    }
                }
            }

            c.pop();
        }
    }

    // ------------------------------------------------------------------------------------------------ input

    private @Nullable BlockPos input(Ui6Context ui, Object id, ResourceKey<Level> dim) {
        Ui6Input.State st = ui.input.widget(id, this.x, this.y, this.w, this.h, false);
        float px = ui.input.pointerX();
        float py = ui.input.pointerY();
        float wheel = ui.input.scroll(id, this.x, this.y, this.w, this.h);
        if (wheel != 0.0F) {
            this.zoomAbout(Math.pow(1.2, wheel > 0.0F ? 1.0 : -1.0), px, py);
        }

        boolean overPin = this.overPin(px, py);
        if (st.pressedNow()) {
            this.dragging = true;
            this.dragMoved = false;
            this.lastX = px;
            this.lastY = py;
            this.pinHeld = overPin;
            this.pinGrabbed = overPin;
            if (overPin && this.grabbable != null) {
                this.moved = true; // the camera holds still under the pin as it moves (framing would follow the target)
                this.grabDX = this.sx(this.grabbable.getX() + 0.5) - px;
                this.grabDY = this.sy(this.grabbable.getZ() + 0.5) - py;
                this.pinAt = this.grabbable;
            }
        }

        if (this.pinHeld) {
            BlockPos moved = null;
            if (st.held() || st.clicked()) {
                ui.input.ownDrag(id);
                ui.cursor(CursorTypes.RESIZE_ALL);
                int bx = (int) Math.floor(this.worldX(px + this.grabDX));
                int bz = (int) Math.floor(this.worldZ(py + this.grabDY));
                if (this.pinAt == null || bx != this.pinAt.getX() || bz != this.pinAt.getZ()) {
                    this.pinAt = new BlockPos(bx, this.surfaceY(bx, bz, dim), bz);
                    moved = this.pinAt;
                }
            }

            if (!st.held()) {
                this.pinHeld = false;
                this.dragging = false;
            }

            return moved;
        }

        if (this.dragging && st.held()) {
            ui.input.ownDrag(id);
            float dx = px - this.lastX;
            float dy = py - this.lastY;
            if (Math.abs(px - ui.input.pressX()) + Math.abs(py - ui.input.pressY()) > 4.0F) {
                this.dragMoved = true;
            }

            if (this.dragMoved && (dx != 0.0F || dy != 0.0F)) {
                this.cx -= dx / this.zoom;
                this.cz -= dy / this.zoom;
                this.moved = true;
                ui.cursor(CursorTypes.RESIZE_ALL);
            }

            this.lastX = px;
            this.lastY = py;
        }

        BlockPos clicked = null;
        if (st.clicked() && !this.dragMoved) {
            int bx = (int) Math.floor(this.worldX(px));
            int bz = (int) Math.floor(this.worldZ(py));
            clicked = new BlockPos(bx, this.surfaceY(bx, bz, dim), bz);
        }

        if (!st.held()) {
            this.dragging = false;
        }

        if (st.hovered() && !this.dragging) {
            ui.cursor(overPin ? CursorTypes.POINTING_HAND : CursorTypes.CROSSHAIR);
        }

        return clicked;
    }

    /** Over the grabbable pin's head or stem, as {@code AiRouteMap.goal} draws it (1.15 times a pin). */
    private boolean overPin(float px, float py) {
        if (this.grabbable == null) {
            return false;
        }

        float gx = this.sx(this.grabbable.getX() + 0.5);
        float gy = this.sy(this.grabbable.getZ() + 0.5);
        return Math.abs(px - gx) <= 14.0F && py >= gy - 33.0F && py <= gy + 4.0F;
    }

    private void zoomAbout(double k, float px, float py) {
        double wx = this.worldX(px);
        double wz = this.worldZ(py);
        this.zoom = clamp(this.zoom * k, MIN_ZOOM, MAX_ZOOM);
        this.cx = wx - (px - this.x - this.w / 2.0F) / this.zoom;
        this.cz = wz - (py - this.y - this.h / 2.0F) / this.zoom;
        this.moved = true;
    }

    // ------------------------------------------------------------------------------------------------ marks

    /** You: a blue dot in a white ring with a soft halo. */
    public void me(Ui6Canvas c, float px, float py) {
        c.circle(px, py, 15.0F, AiLook.accent(0.22F));
        c.circle(px, py, 9.0F, 0xFFFFFFFF);
        c.circle(px, py, 6.5F, AiLook.accent());
    }

    private void pin(Ui6Context ui, Pin pin) {
        float px = this.sx(pin.pos().getX() + 0.5);
        float py = this.sy(pin.pos().getZ() + 0.5);
        if (px < this.x - 40.0F || px > this.x + this.w + 40.0F || py < this.y - 10.0F || py > this.y + this.h + 60.0F) {
            return;
        }

        pinAt(ui.canvas(), px, py, pin.color(), pin.selected() ? 1.15F : 1.0F);
        if (pin.selected() || pin.labelled()) {
            tag(ui, pin.label(), pin.sub(), px, py - (pin.selected() ? 44.0F : 40.0F));
        }
    }

    /** A map pin whose point is at {@code (px, py)}. */
    public static void pinAt(Ui6Canvas c, float px, float py, int color, float k) {
        float r = 10.0F * k;
        float cy = py - 16.0F * k;
        c.circle(px, py, 3.0F * k, 0x33000000);
        c.triangle(px - r * 0.78F, cy + r * 0.55F, px + r * 0.78F, cy + r * 0.55F, px, py - 1.0F, 1.0F, color);
        c.circle(px, cy, r, color);
        c.circle(px, cy, r * 0.42F, 0xFFFFFFFF);
    }

    /** A white tag centred over {@code (cx, bottom)}: the label, and {@code sub} lighter after it. */
    public static void tag(Ui6Context ui, String label, @Nullable String sub, float cx, float bottom) {
        Ui6Canvas c = ui.canvas();
        float size = 14.0F;
        float lw = ui.textWidth(AiLook.medium(), label, size);
        float sw = sub == null ? 0.0F : ui.textWidth(AiLook.ui(), sub, size);
        float w = lw + (sub == null ? 0.0F : sw + 6.0F) + 24.0F;
        float h = 28.0F;
        float x = cx - w / 2.0F;
        float y = bottom - h;
        c.shadow(x, y, w, h, h / 2.0F, AiLook.cardShadow());
        c.roundRect(x, y, w, h, AiLook.six() ? h / 2.0F : 5.0F, 0xFFFFFFFF);
        ui.textMiddle(AiLook.medium(), label, x + 12.0F, y + h / 2.0F, size, 0xFF1D2733);
        if (sub != null) {
            ui.textMiddle(AiLook.ui(), sub, x + 18.0F + lw, y + h / 2.0F, size, 0xFF6B7684);
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
