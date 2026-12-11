package com.mentalfrostbyte.jello.hud;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.module.Module;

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
    private int defaultX;
    private int defaultY;
    private int width;
    private int height;
    private boolean pushed;

    public ModuleHudElement(Module module, String id) {
        this.module = module;
        this.id = id;
        this.displayName = module.getName();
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
        return this.isMoved();
    }

    public boolean isMoved() {
        return HudLayoutStore.getOverride(this.id) != null;
    }

    /** False when the user hid the element in the editor; the module then draws nothing. */
    public boolean isShown() {
        HudLayout layout = HudLayoutStore.getOverride(this.id);
        return layout == null || layout.shown();
    }

    public void pushPlacement() {
        HudLayout layout = HudLayoutStore.getOverride(this.id);
        this.pushed = layout != null;
        if (this.pushed) {
            int x = layout.resolveX(HudState.width(), this.width);
            int y = layout.resolveY(HudState.height(), this.height);
            GL11.glPushMatrix();
            GL11.glTranslatef((float) (x - this.defaultX), (float) (y - this.defaultY), 0.0F);
        }
    }

    public void popPlacement() {
        if (this.pushed) {
            GL11.glPopMatrix();
            this.pushed = false;
        }
    }

    /** Top-left on screen this frame: the saved place, or the 1.16 place. */
    public int currentX() {
        HudLayout layout = HudLayoutStore.getOverride(this.id);
        return layout != null ? layout.resolveX(HudState.width(), this.width) : this.defaultX;
    }

    public int currentY() {
        HudLayout layout = HudLayoutStore.getOverride(this.id);
        return layout != null ? layout.resolveY(HudState.height(), this.height) : this.defaultY;
    }

    /**
     * Screen-space shift from the 1.16 place to the saved place this frame (0 when unmoved). For code that passes
     * screen coordinates outside the matrix: {@code BlurEngine.drawBlur}, colour sampling.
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
    public HudAnchor defaultAnchor() {
        return this.defaultLayout().anchor();
    }

    @Override
    public int defaultOffsetX() {
        return this.defaultLayout().offsetX();
    }

    @Override
    public int defaultOffsetY() {
        return this.defaultLayout().offsetY();
    }

    private HudLayout defaultLayout() {
        return HudLayout.placedAt(this.defaultX, this.defaultY, this.width, this.height, HudState.width(), HudState.height(), 0, true);
    }

    @Override
    public int width() {
        return this.width;
    }

    @Override
    public int height() {
        return this.height;
    }

    @Override
    public boolean isActive() {
        return this.module.isEnabled();
    }

    /** Drawn by the module itself from {@code EventRender2DOffset}. */
    @Override
    public void render(float partialTicks) {
    }

    @Override
    public void renderPreview(float partialTicks) {
    }
}
