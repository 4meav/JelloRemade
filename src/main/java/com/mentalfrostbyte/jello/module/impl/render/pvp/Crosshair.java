package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/**
 * Crosshair (PvP visuals, cosmetic only): a custom crosshair in the HUD layer, drawn with plain GUI fills at the
 * moment vanilla would draw its own ({@code mixin.pvpvisuals.PvpHudMixin}). Styles: Cross (four arms), Dot, Circle,
 * Cross + Dot. "Dynamic" opens the gap while you move. The attack indicator stays vanilla's.
 */
public class Crosshair extends Module {
    /** The module while it is on, for the HUD mixin. */
    public static volatile @Nullable Crosshair active;

    private final ModeSetting style;
    private final NumberSetting<Float> size;
    private final NumberSetting<Float> gap;
    private final NumberSetting<Float> thickness;
    private final ColorSetting color;
    private final BooleanSetting outline;
    private final BooleanSetting hideVanilla;
    private final BooleanSetting dynamic;
    private final NumberSetting<Float> spread;

    private float dynamicGap;

    public Crosshair() {
        super(ModuleCategory.RENDER, "Crosshair", "Draws a custom crosshair");
        this.registerSetting(this.style = new ModeSetting("Style", "The crosshair shape", 0, "Cross", "Dot", "Circle", "Cross + Dot"));
        this.registerSetting(this.size = new NumberSetting<Float>("Size", "Arm length or circle radius in pixels", 5.0F, 1.0F, 20.0F, 1.0F));
        this.registerSetting(this.gap = new NumberSetting<Float>("Gap", "Space between the center and the arms", 2.0F, 0.0F, 15.0F, 1.0F));
        this.registerSetting(this.thickness = new NumberSetting<Float>("Thickness", "Line thickness in pixels", 1.0F, 1.0F, 5.0F, 1.0F));
        this.registerSetting(this.color = new ColorSetting("Color", "The crosshair color", 0xFFFFFFFF));
        this.registerSetting(this.outline = new BooleanSetting("Outline", "Draws a black outline", true));
        this.registerSetting(this.hideVanilla = new BooleanSetting("Hide Vanilla", "Hides the vanilla crosshair", true));
        this.registerSetting(this.dynamic = new BooleanSetting("Dynamic", "The gap grows while you move", false));
        this.registerSetting(this.spread = new NumberSetting<Float>("Spread", "How far the gap grows when moving", 1.0F, 0.2F, 3.0F, 0.1F));
    }

    @Override
    public void onEnable() {
        active = this;
    }

    @Override
    public void onDisable() {
        active = null;
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    /**
     * Draws the custom crosshair in place of vanilla's sprite.
     *
     * @return whether vanilla should still draw its own crosshair
     */
    public static boolean draw(GuiGraphicsExtractor graphics) {
        Crosshair module = active;
        if (module == null || !module.isEnabled()) {
            return true;
        }

        module.render(graphics);
        return !module.hideVanilla.getCurrentValue();
    }

    private void render(GuiGraphicsExtractor g) {
        int cx = g.guiWidth() / 2;
        int cy = g.guiHeight() / 2;
        int t = Math.round(this.thickness.getCurrentValue());
        int length = Math.round(this.size.getCurrentValue());
        int base = this.color.getCurrentValue() | 0xFF000000;
        boolean outlined = this.outline.getCurrentValue();
        int gapPx = Math.round(this.gap.getCurrentValue() + this.currentSpread());
        String mode = this.style.getCurrentValue();

        if (mode.equals("Circle")) {
            this.ring(g, cx, cy, length, t, outlined, base);
            return;
        }

        if (mode.equals("Dot")) {
            this.dot(g, cx, cy, t, outlined, base);
            return;
        }

        // Cross and Cross + Dot: four arms, drawn as outline first, then color.
        int half = t / 2;
        for (int pass = outlined ? 0 : 1; pass < 2; pass++) {
            int grow = pass == 0 ? 1 : 0;
            int c = pass == 0 ? 0xFF000000 : base;
            // left, right
            g.fill(cx - gapPx - length - grow, cy - half - grow, cx - gapPx + grow, cy - half + t + grow, c);
            g.fill(cx + gapPx - grow, cy - half - grow, cx + gapPx + length + grow, cy - half + t + grow, c);
            // up, down
            g.fill(cx - half - grow, cy - gapPx - length - grow, cx - half + t + grow, cy - gapPx + grow, c);
            g.fill(cx - half - grow, cy + gapPx - grow, cx - half + t + grow, cy + gapPx + length + grow, c);
        }

        if (mode.equals("Cross + Dot")) {
            this.dot(g, cx, cy, t, outlined, base);
        }
    }

    private void dot(GuiGraphicsExtractor g, int cx, int cy, int t, boolean outlined, int base) {
        int size = Math.max(2, t + 1);
        int x0 = cx - size / 2;
        int y0 = cy - size / 2;
        if (outlined) {
            g.fill(x0 - 1, y0 - 1, x0 + size + 1, y0 + size + 1, 0xFF000000);
        }

        g.fill(x0, y0, x0 + size, y0 + size, base);
    }

    /** A ring of radius {@code radius} and thickness {@code t}, filled row by row. */
    private void ring(GuiGraphicsExtractor g, int cx, int cy, int radius, int t, boolean outlined, int base) {
        float outer = radius + t / 2.0F;
        float inner = Math.max(0.0F, radius - t / 2.0F);
        if (outlined) {
            ringRows(g, cx, cy, outer + 1.0F, Math.max(0.0F, inner - 1.0F), 0xFF000000);
        }

        ringRows(g, cx, cy, outer, inner, base);
    }

    private static void ringRows(GuiGraphicsExtractor g, int cx, int cy, float outer, float inner, int color) {
        int reach = (int) Math.ceil(outer);
        for (int dy = -reach; dy <= reach; dy++) {
            // The row covers the pixel band [dy, dy + 1); sample its middle.
            float y = dy + 0.5F;
            if (Math.abs(y) > outer) {
                continue;
            }

            int xo = (int) Math.round(Math.sqrt(outer * outer - y * y));
            if (Math.abs(y) < inner) {
                int xi = (int) Math.round(Math.sqrt(inner * inner - y * y));
                if (xi < xo) {
                    g.fill(cx - xo, cy + dy, cx - xi, cy + dy + 1, color);
                    g.fill(cx + xi, cy + dy, cx + xo, cy + dy + 1, color);
                }
            } else if (xo > 0) {
                g.fill(cx - xo, cy + dy, cx + xo, cy + dy + 1, color);
            }
        }
    }

    /** Extra gap from movement, eased so it opens fast and closes slowly. */
    private float currentSpread() {
        float target = 0.0F;
        if (this.dynamic.getCurrentValue() && mc.player != null) {
            double speed = mc.player.getDeltaMovement().horizontalDistance();
            target = (float) Math.min(8.0, speed * 40.0);
            if (!mc.player.onGround()) {
                target += 2.0F;
            }

            target *= this.spread.getCurrentValue();
        }

        this.dynamicGap += (target - this.dynamicGap) * (target > this.dynamicGap ? 0.35F : 0.15F);
        return this.dynamicGap;
    }
}
