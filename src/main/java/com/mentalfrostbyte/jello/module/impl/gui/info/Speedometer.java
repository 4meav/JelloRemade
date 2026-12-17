package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.Locale;

/**
 * How fast you move, as a big number with its unit ("5.6 m/s") and an optional thin bar under it. It measures what
 * you (or what you ride) actually moved last tick, at the server's tick rate, so it is right on ice, in water, on a
 * horse or with an elytra. Off by default; legit-safe (it only reads your own position).
 * <p>It starts beside the hotbar, on the side of the offhand slot, right-aligned to it: that spot is free of the held
 * item's name, the action bar and the grid of Mini Inventory, which all sit above the hotbar.
 */
public class Speedometer extends Module {
    static final String UNIT = "Unit";
    static final String SHOW_BAR = "Show bar";
    static final String HORIZONTAL_ONLY = "Horizontal only";

    /** The hotbar is 182 GUI pixels wide and its offhand slot sits 29 beyond it; one more for a gap. */
    private static final int BESIDE_HOTBAR_GUI = 91 + 29 + 1;
    private static final int ABOVE_BOTTOM_GUI = 3;
    /** The bar is full at this speed on foot (sprint-jumping is about 7 m/s), and at the larger one riding or gliding. */
    private static final float BAR_FULL_ON_FOOT = 10.0F;
    private static final float BAR_FULL_RIDING = 40.0F;
    /** Faster than this in one tick is a teleport, not movement. */
    private static final float TELEPORT = 200.0F;

    private final Spring speed = new Spring(0.0F, Spring.SOFT_OMEGA);
    private final Spring bar = new Spring(0.0F, Spring.SOFT_OMEGA);

    public Speedometer() {
        super(ModuleCategory.GUI, "Speedometer", "Shows how fast you are moving");
        this.registerSetting(new ModeSetting(UNIT, "The unit the speed is shown in", 0, "m/s", "km/h", "blocks/s"));
        this.registerSetting(new BooleanSetting(SHOW_BAR, "A thin bar under the number that fills with speed", true));
        this.registerSetting(new BooleanSetting(HORIZONTAL_ONLY, "Leaves out rising and falling", true));
        HudRegistry.register(new InfoText(this, "sigma.speedometer", SigmaHudElement.Anchor.BOTTOM_RIGHT, Speedometer::offsetX, Speedometer::offsetY,
                25, 14, true, this::line, this::sample));
    }

    /** Its right edge ends this far from the window's right edge: left of the hotbar and its offhand slot. */
    private static int offsetX() {
        return HudState.width() / 2 + (int) Math.ceil(BESIDE_HOTBAR_GUI * HudState.guiScale());
    }

    private static int offsetY() {
        return (int) Math.round(ABOVE_BOTTOM_GUI * HudState.guiScale());
    }

    private InfoText.Line line() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return null;
        }

        Entity moving = mc.player.getRootVehicle();
        double dx = moving.getX() - moving.xo;
        double dy = this.getBooleanValueFromSettingName(HORIZONTAL_ONLY) ? 0.0 : moving.getY() - moving.yo;
        double dz = moving.getZ() - moving.zo;
        float metresPerSecond = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * mc.level.tickRateManager().tickrate();
        if (metresPerSecond < TELEPORT) {
            boolean fast = moving != mc.player || moving instanceof LivingEntity living && living.isFallFlying();
            this.speed.target(metresPerSecond);
            this.bar.target(Math.min(1.0F, metresPerSecond / (fast ? BAR_FULL_RIDING : BAR_FULL_ON_FOOT)));
        }
        float now = Math.max(0.0F, this.speed.get());
        return this.format(now, this.getBooleanValueFromSettingName(SHOW_BAR) ? Math.max(0.0F, this.bar.get()) : -1.0F);
    }

    private InfoText.Line sample() {
        return this.format(5.6F, this.getBooleanValueFromSettingName(SHOW_BAR) ? 0.56F : -1.0F);
    }

    private InfoText.Line format(float metresPerSecond, float bar) {
        String unit = this.getStringSettingValueByName(UNIT);
        float value = "km/h".equals(unit) ? metresPerSecond * 3.6F : metresPerSecond;
        return new InfoText.Line(String.format(Locale.ROOT, "%.1f", value), unit, bar);
    }
}
