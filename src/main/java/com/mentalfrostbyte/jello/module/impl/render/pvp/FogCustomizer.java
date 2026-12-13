package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import org.jspecify.annotations.Nullable;

/**
 * Fog Customizer (PvP visuals, cosmetic only): scales the environmental fog start and end per environment and can
 * replace the fog color. The render-distance fog that hides unloaded terrain is left alone, so nothing beyond what
 * the server sent becomes visible. Hook: {@code mixin.pvpvisuals.PvpFogRendererMixin}.
 */
public class FogCustomizer extends Module {
    /** The module while it is on, for the fog mixin. */
    public static volatile @Nullable FogCustomizer active;

    private final NumberSetting<Float> overworld;
    private final NumberSetting<Float> nether;
    private final NumberSetting<Float> water;
    private final NumberSetting<Float> lava;
    private final BooleanSetting overrideColor;
    private final ColorSetting color;

    public FogCustomizer() {
        super(ModuleCategory.RENDER, "Fog Customizer", "Changes fog distance and color");
        this.registerSetting(this.overworld = new NumberSetting<Float>("Overworld", "Fog distance multiplier in the overworld and the end", 1.0F, 0.1F, 4.0F, 0.1F));
        this.registerSetting(this.nether = new NumberSetting<Float>("Nether", "Fog distance multiplier in the nether", 1.0F, 0.1F, 4.0F, 0.1F));
        this.registerSetting(this.water = new NumberSetting<Float>("Water", "Fog distance multiplier under water", 1.0F, 0.1F, 4.0F, 0.1F));
        this.registerSetting(this.lava = new NumberSetting<Float>("Lava", "Fog distance multiplier in lava", 1.0F, 0.1F, 4.0F, 0.1F));
        this.registerSetting(this.overrideColor = new BooleanSetting("Override Color", "Replaces the fog color", false));
        this.registerSetting(this.color = new ColorSetting("Color", "The fog color", 0xFF8FB8FF));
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

    /** Applies the settings to the fog the game computed for this frame. */
    public static void modify(FogData fog, Camera camera, ClientLevel level) {
        FogCustomizer module = active;
        if (module == null || !module.isEnabled()) {
            return;
        }

        FogType type = camera.getFluidInCamera();
        float scale;
        if (type == FogType.WATER) {
            scale = module.water.getCurrentValue();
        } else if (type == FogType.LAVA) {
            scale = module.lava.getCurrentValue();
        } else if (type == FogType.NONE || type == FogType.ATMOSPHERIC) {
            scale = level.dimension() == Level.NETHER ? module.nether.getCurrentValue() : module.overworld.getCurrentValue();
        } else {
            scale = 1.0F;
        }

        if (scale != 1.0F) {
            fog.environmentalStart *= scale;
            fog.environmentalEnd *= scale;
        }

        if (module.overrideColor.getCurrentValue()) {
            int argb = module.color.getCurrentValue();
            fog.color.set((argb >> 16 & 0xFF) / 255.0F, (argb >> 8 & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F, 1.0F);
        }
    }
}
