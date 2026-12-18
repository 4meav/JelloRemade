package com.mentalfrostbyte.jello.hud;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.module.Module;

import java.util.function.BooleanSupplier;

/**
 * Registry entry for a ported 1.16 HUD module (Coords, TabGUI, KeyStrokes, ...). M6-internal (not part of C8).
 * <p>
 * These modules keep drawing themselves from {@code EventRender2DOffset}, with the 1.16 layout math and
 * {@code yOffset} stacking, so an unmoved module is pixel-identical to the old client. Each frame the module reports
 * the rectangle it is about to draw ({@link #track}); if the user moved it in the editor, the module wraps its drawing
 * in {@link #pushPlacement()} / {@link #popPlacement()}, which translate it to the saved place, and no longer takes
 * space in the left-column stack.
 * <p>
 * The registry pass does not call {@link #render} for these; the editor draws their frame from the tracked size.
 */
public final class ModuleHudElement implements SigmaHudElement {
    private final Module module;
    private final String id;
    private final String displayName;
    /** Also needed for the element to show: false while the module draws in a style with its own element. */
    private final BooleanSupplier visible;
    private int defaultX;
    private int defaultY;
    private int width;
    private int height;
    private boolean pushed;
    /** True when this frame's 1.16 place was the next slot of the left-column stack. */
    private boolean stacked;

    public ModuleHudElement(Module module, String id) {
        this(module, id, () -> true);
    }

    /**
     * For a module with another style that draws its own element (beta 5: Scoreboard's Jello style): the editor lists
     * this element only while {@code visible} is true.
     */
    public ModuleHudElement(Module module, String id, BooleanSupplier visible) {
        this.module = module;
        this.id = id;
        this.displayName = module.getName();
        this.visible = visible;
    }

    /**
     * Records where the 1.16 code is about to draw this frame (Sigma units).
     *
     * @return true when the user moved the element: wrap the drawing in push/popPlacement and skip the yOffset update
     */
    public boolean track(int x, int y, int width, int height) {
        this.defaultX = x;
        this.defaultY = y;
        this.width = width;
        this.height = height;
        com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset offset = SigmaHudPass.currentOffset();
        this.stacked = offset != null && y == offset.getYOffset();
        boolean moved = this.isMoved();
        float scale = this.scale();
        if (!moved && this.stacked && scale != 1.0F) {
            // resized in its stack slot: the modules below move by the extra height (the module then adds its own)
            offset.addOffset(Math.round(height * scale) - height);
        }
        return moved;
    }

    public boolean isMoved() {
        return HudLayoutStore.getOverride(this.id) != null;
    }

    /** False when the user hid the element in the editor; the module then draws nothing. */
    public boolean isShown() {
        HudLayout layout = HudLayoutStore.getOverride(this.id);
        return layout == null || layout.shown();
    }

    /**
     * Moves (and, when the user resized it, scales) the 1.16 drawing to the saved place: the 1.16 top-left lands on the
     * saved top-left and the drawing is scaled about it.
     */
    public void pushPlacement() {
        float scale = this.scale();
        this.pushed = this.isMoved() || scale != 1.0F;
        if (this.pushed) {
            int x = this.currentX();
            int y = this.currentY();
            GL11.glPushMatrix();
            if (scale == 1.0F) {
                GL11.glTranslatef((float) (x - this.defaultX), (float) (y - this.defaultY), 0.0F);
            } else {
                GL11.glTranslatef((float) x, (float) y, 0.0F);
                GL11.glScalef(scale, scale, 1.0F);
                GL11.glTranslatef((float) -this.defaultX, (float) -this.defaultY, 0.0F);
            }
        }
    }

    /**
     * Ids whose drawing clips in screen space with only {@link #shiftX()}/{@link #shiftY()}, so they cannot be scaled
     * yet: the MiniMap's square clip (lane W2; switching it to {@link #screenX}/{@link #screenLen} lifts this).
     */
    private static final java.util.Set<String> FIXED_SIZE = java.util.Set.of("sigma.minimap");

    /** False when the HUD editor must not resize this element. */
    public boolean scalable() {
        return !FIXED_SIZE.contains(this.id);
    }

    /** The user's size from the HUD editor (1 when never resized). */
    public float scale() {
        return this.scalable() ? HudLayoutStore.scaleOf(this.id) : 1.0F;
    }

    /**
     * The corner a resize grows from: the saved anchor once moved; the top-left in the left-column stack; otherwise the
     * anchor nearest the 1.16 place, so a top-right module grows toward the screen.
     */
    public Anchor growsFrom() {
        HudLayout layout = HudLayoutStore.getOverride(this.id);
        if (layout != null) {
            return layout.anchor();
        }
        return this.stacked ? Anchor.TOP_LEFT : this.defaultLayout().anchor();
    }

    /** Where a 1.16 screen x of this element's drawing lands on screen after the user's move and resize. */
    public int screenX(int x) {
        return this.currentX() + Math.round((x - this.defaultX) * this.scale());
    }

    public int screenY(int y) {
        return this.currentY() + Math.round((y - this.defaultY) * this.scale());
    }

    /** A 1.16 length of this element's drawing, on screen. */
    public int screenLen(int length) {
        return Math.round(length * this.scale());
    }

    /** The 1.16 top-left this frame (before the user's move), Sigma units. */
    public int defaultX() {
        return this.defaultX;
    }

    public int defaultY() {
        return this.defaultY;
    }

    public void popPlacement() {
        if (this.pushed) {
            GL11.glPopMatrix();
            this.pushed = false;
        }
    }

    /** Top-left on screen this frame: the saved place, or the 1.16 place. */
    public int currentX() {
        HudLayout layout = this.unmovedLayout();
        return layout != null ? layout.resolveX(HudState.width(), this.width) : this.defaultX;
    }

    public int currentY() {
        HudLayout layout = this.unmovedLayout();
        return layout != null ? layout.resolveY(HudState.height(), this.height) : this.defaultY;
    }

    /** The saved placement; for a resized, unmoved element its 1.16 place grown from {@link #growsFrom()}; else null. */
    private HudLayout unmovedLayout() {
        HudLayout layout = HudLayoutStore.getOverride(this.id);
        if (layout != null) {
            return layout;
        }
        float scale = this.scale();
        if (scale == 1.0F) {
            return null;
        }
        HudLayout place = this.stacked
                ? new HudLayout(Anchor.TOP_LEFT, this.defaultX, this.defaultY, 0, true)
                : this.defaultLayout();
        return place.withScale(scale);
    }

    /**
     * Screen-space shift from the 1.16 place to the saved place this frame (0 when unmoved). For code that passes
     * screen coordinates outside the matrix: {@code BlurEngine.drawBlur}, colour sampling. Ignores the user's size:
     * scalable elements use {@link #screenX}/{@link #screenY}/{@link #screenLen} instead.
     */
    public int shiftX() {
        return this.currentX() - this.defaultX;
    }

    public int shiftY() {
        return this.currentY() - this.defaultY;
    }

    public Module getModule() {
        return this.module;
    }

    @Override
    public String id() {
        return this.id;
    }

    @Override
    public String displayName() {
        return this.displayName;
    }

    @Override
    public Anchor defaultAnchor() {
        return this.defaultLayout().anchor();
    }

    /** Where the 1.16 code draws this frame, as a layout (the editor starts a drag from it). */
    public HudLayout defaultLayout() {
        return HudLayout.placedAt(this.defaultX, this.defaultY, this.width, this.height, HudState.width(), HudState.height(), 0, true);
    }

    @Override
    public Size size() {
        return new Size(this.width, this.height);
    }

    @Override
    public boolean isVisible() {
        return this.module.isEnabled() && this.visible.getAsBoolean();
    }

    /** Drawn by the module itself from {@code EventRender2DOffset}. */
    @Override
    public void render(float partialTicks) {
    }

}
