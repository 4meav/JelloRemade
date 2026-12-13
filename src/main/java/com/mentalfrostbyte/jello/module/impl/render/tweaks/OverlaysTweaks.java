package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.NoRender;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import org.jspecify.annotations.Nullable;

/**
 * The fair subset of NoRender: pumpkin, fire (opacity), portal, powder-snow, water and in-wall overlays, the totem
 * animation and the vignette. There is no option for blindness, darkness or nausea, so a legit client cannot see
 * through those effects. It reuses NoRender's switches in {@link VisualsHooks}: NoRender's
 * {@code syncHooks} calls {@link #merge} last, which turns on whatever this module asks for on top of NoRender's own
 * (and AntiBlind's, NoHurtCam's...) choices. With NoRender not registered, the same call still runs from here.
 */
public class OverlaysTweaks extends TweakModule {
    /** Vanilla's first-person fire alpha. */
    private static final float VANILLA_FIRE_ALPHA = 0.9F;

    public OverlaysTweaks() {
        super(ModuleCategory.RENDER, "Overlays", "Hides screen overlays that get in the way");
        this.registerSetting(new BooleanSetting("Pumpkin overlay", "Hides the carved pumpkin overlay", false));
        this.registerSetting(new NumberSetting<Integer>("Fire opacity", "Opacity of the fire on screen, in percent (0 hides it)", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Portal overlay", "Hides the nether portal overlay", false));
        this.registerSetting(new BooleanSetting("Powder snow overlay", "Hides the frost overlay", false));
        this.registerSetting(new BooleanSetting("Water overlay", "Hides the underwater overlay", false));
        this.registerSetting(new BooleanSetting("In-wall overlay", "Hides the block texture when your head is in a block", false));
        this.registerSetting(new BooleanSetting("Totem animation", "Hides the totem of undying animation", false));
        this.registerSetting(new BooleanSetting("Vignette", "Hides the dark vignette at the screen edges", false));

        for (Setting<?> setting : this.getSettingMap().values()) {
            setting.addObserver(changed -> {
                if (this.isEnabled()) {
                    NoRender.syncHooks(null);
                }
            });
        }
    }

    @Override
    protected void publish(boolean on) {
        if (on) {
            TweakHooks.overlays = this;
        } else if (TweakHooks.overlays == this) {
            TweakHooks.overlays = null;
        }
        NoRender.syncHooks(on ? null : this);
    }

    /** Whether the vignette is hidden; for {@code HudTweaksMixin}. */
    public boolean hidesVignette() {
        return this.getBooleanValueFromSettingName("Vignette");
    }

    /**
     * Called at the end of {@link NoRender#syncHooks}: ORs this module's choices into {@link VisualsHooks}.
     *
     * @param disabling a module being turned off whose enabled flag may still be set
     */
    public static void merge(@Nullable Module disabling) {
        OverlaysTweaks module = Client.getInstance().getModule(OverlaysTweaks.class);
        if (module == null || module == disabling || !module.isEnabled()) {
            return;
        }

        VisualsHooks.noPumpkinOverlay |= module.getBooleanValueFromSettingName("Pumpkin overlay");
        VisualsHooks.noPortalOverlay |= module.getBooleanValueFromSettingName("Portal overlay");
        VisualsHooks.noPowderSnowOverlay |= module.getBooleanValueFromSettingName("Powder snow overlay");
        VisualsHooks.noWaterOverlay |= module.getBooleanValueFromSettingName("Water overlay");
        VisualsHooks.noBlockOverlay |= module.getBooleanValueFromSettingName("In-wall overlay");
        VisualsHooks.noTotemAnimation |= module.getBooleanValueFromSettingName("Totem animation");

        float opacity = module.getNumberValueBySettingName("Fire opacity");
        if (opacity <= 0.0F) {
            VisualsHooks.noFireOverlay = true;
        } else if (opacity < 100.0F && !VisualsHooks.noFireOverlay) {
            float alpha = VANILLA_FIRE_ALPHA * opacity / 100.0F;
            VisualsHooks.fireOverlayAlpha = VisualsHooks.fireOverlayAlpha < 0.0F ? alpha : Math.min(VisualsHooks.fireOverlayAlpha, alpha);
        }
    }
}
