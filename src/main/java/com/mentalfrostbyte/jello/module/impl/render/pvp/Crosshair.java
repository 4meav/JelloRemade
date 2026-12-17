package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.legit.HitMarkers;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.GameType;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Crosshair (PvP visuals, cosmetic only): a custom crosshair in the HUD layer, drawn with plain GUI fills at the
 * moment vanilla would draw its own ({@code mixin.pvpvisuals.PvpHudMixin}). Styles: Cross (four arms), Dot, Circle,
 * Cross + Dot. "Dynamic" opens the gap while you move.
 * <p>Attack indicator (Jello Legit visuals): "Indicator" replaces vanilla's crosshair attack indicator (the small sword
 * bar under the crosshair) with a ring around the crosshair, a bar or a dot that fills as your weapon charges, or hides
 * it. It is drawn in the HUD layer in UI 6, in "Indicator colour" over a light track with round ends in Jello 6 and
 * a dark track with square ends in Jello 5; "Ready flash" rings once when the charge is full. While a Hit Markers mark
 * is on screen the indicator waits, as the mark sits where the ring is. Only where vanilla would draw its crosshair indicator: with vanilla's option on Hotbar
 * or Off nothing changes ({@code mixin.pvpvisuals.PvpHudMixin}).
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
    private final ModeSetting indicator;
    private final ColorSetting indicatorColor;
    private final ModeSetting indicatorShow;
    private final BooleanSetting readyFlash;

    private float dynamicGap;
    /** The charge seen last frame, and when it last reached full: for the ready flash. */
    private float lastCharge = 1.0F;
    private long readyAt;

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
        this.registerSetting(this.indicator = new ModeSetting("Indicator", "The attack indicator's look", "Ring", "Vanilla", "Ring", "Bar", "Dot", "Hidden"));
        this.registerSetting(this.indicatorColor = new ColorSetting("Indicator colour", "The attack indicator's fill", 0xFF3D99F6));
        this.registerSetting(this.indicatorShow = new ModeSetting("Show", "When the attack indicator shows", "While charging", "While charging", "Always"));
        this.registerSetting(this.readyFlash = new BooleanSetting("Ready flash", "A short flash when the attack is fully charged", true));
    }

    /** For the HUD mixin: whether vanilla's crosshair attack indicator gives way to this module's. */
    public static boolean replacesIndicator() {
        Crosshair module = active;
        return module != null && module.isEnabled() && !module.indicator.getCurrentValue().equals("Vanilla");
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

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        String look = this.indicator.getCurrentValue();
        if (look.equals("Vanilla") || look.equals("Hidden") || mc.player == null || mc.gameMode == null
                || mc.options.attackIndicator().get() != AttackIndicatorStatus.CROSSHAIR || !mc.options.getCameraType().isFirstPerson()
                || mc.gameMode.getPlayerMode() == GameType.SPECTATOR) {
            return;
        }
        float charge = Math.min(1.0F, mc.player.getAttackStrengthScale(0.0F));
        long now = SigmaClock.millis();
        if (charge >= 1.0F && this.lastCharge < 1.0F) {
            this.readyAt = now;
        }
        this.lastCharge = charge;
        boolean flash = this.readyFlash.getCurrentValue() && now - this.readyAt < 250L;
        boolean always = this.indicatorShow.getCurrentValue().equals("Always");
        // a hit mark sits where the ring is: the ring waits for it
        if (charge >= 1.0F && !always && !flash || HitMarkers.showing()) {
            return;
        }
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            float cx = c.rootWidth() / 2.0F;
            float cy = c.rootHeight() / 2.0F;
            if (flash) {
                float fade = 1.0F - (now - this.readyAt) / 250.0F;
                this.flash(cx, cy, fade);
            } else {
                this.indicator(c, look, cx, cy, charge);
            }
        });
    }

    /** The charge as a ring, bar or dot, in window pixels around the crosshair. */
    private void indicator(Ui6Canvas c, String look, float cx, float cy, float charge) {
        boolean six = HudLook.six();
        int fill = this.indicatorColor.getCurrentValue() | 0xFF000000;
        int track = six ? 0x47FFFFFF : 0x73010101;
        switch (look) {
            case "Ring" -> {
                float width = six ? 2.6F : 2.0F;
                HudUx.arc(cx, cy, 14.0F, width, 0.0F, 360.0F, track);
                if (charge > 0.0F) {
                    HudUx.arc(cx, cy, 14.0F, width, 0.0F, 360.0F * charge, fill);
                }
            }
            case "Bar" -> {
                float w = 26.0F;
                float h = 3.0F;
                float top = cy + 14.0F;
                float radius = six ? 1.5F : 0.0F;
                c.roundRect(cx - w / 2.0F, top, w, h, radius, track);
                if (charge > 0.0F) {
                    c.roundRect(cx - w / 2.0F, top, Math.max(radius * 2.0F, w * charge), h, radius, fill);
                }
            }
            case "Dot" -> {
                float r = 5.5F;
                float y = cy + 17.0F;
                c.circle(cx, y, r, track);
                if (charge > 0.0F) {
                    HudUx.sector(cx, y, 0.0F, r, 0.0F, 360.0F * charge, 1.0F, fill);
                }
            }
            default -> {
            }
        }
    }

    /** The full ring: a glow and a white ring in Jello 6, a plain white ring in Jello 5. */
    private void flash(float cx, float cy, float fade) {
        if (HudLook.six()) {
            HudUx.arc(cx, cy, 14.0F, 5.0F, 0.0F, 360.0F, HudUx.alpha(this.indicatorColor.getCurrentValue() | 0xFF000000, 0.55F * fade));
            HudUx.arc(cx, cy, 14.0F, 2.6F, 0.0F, 360.0F, CombatDraw.alpha(0xFFFFFF, fade));
        } else {
            HudUx.arc(cx, cy, 14.0F, 2.4F, 0.0F, 360.0F, CombatDraw.alpha(0xFEFEFE, fade));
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
