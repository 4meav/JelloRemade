package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.OverlaysTweaks;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New P0 parity module (Meteor's NoRender). The 1.16 modules AntiBlind, NoHurtCam, LowFire and NoServerInfo stay as
 * their own modules and drive the same flags; {@link #syncHooks} combines them. Every option only flips a flag in
 * {@link VisualsHooks}; the mixins in {@code mixin.visuals} read them:
 * <ul>
 *   <li>Hurt camera: CameraMixin sets the camera render state's hurtTime to -1 (GameRenderer.bobHurt returns).</li>
 *   <li>Blindness/Darkness: MobEffectFogEnvironmentMixin, CameraMixin (sky), LightmapRenderStateExtractorMixin.</li>
 *   <li>Nausea, portal, fire, water, in-wall: LevelExtractorMixin (player render state), HudMixin, ScreenEffectRendererMixin.</li>
 *   <li>Boss bar, scoreboard: HudMixin. Upstream dropped the packets instead, which also broke the boss bar for other mods.</li>
 * </ul>
 * Nothing removes effects from the player any more (upstream AntiBlind called removePotionEffect client-side).
 */
public class NoRender extends Module {
    /** Upstream LowFire's fire height, used here as the overlay's alpha (26.3 draws the fire overlay at full height). */
    private static final float LOW_FIRE_ALPHA = 0.14F;

    public NoRender() {
        super(ModuleCategory.RENDER, "NoRender", "Hides overlays and effects that get in the way");
        this.registerSetting(new BooleanSetting("Hurt camera", "Removes the camera shake when you get hurt", true));
        this.registerSetting(new BooleanSetting("Blindness", "Removes the blindness fog", true));
        this.registerSetting(new BooleanSetting("Darkness", "Removes the darkness pulse and fog", true));
        this.registerSetting(new BooleanSetting("Nausea", "Removes the nausea wobble", true));
        this.registerSetting(new ModeSetting("Fire overlay", "How to draw the fire on screen while burning", "Low", "Vanilla", "Low", "None"));
        this.registerSetting(new BooleanSetting("Portal overlay", "Removes the nether portal overlay", false));
        this.registerSetting(new BooleanSetting("Pumpkin overlay", "Removes the carved pumpkin overlay", true));
        this.registerSetting(new BooleanSetting("Powder snow overlay", "Removes the frost overlay", false));
        this.registerSetting(new BooleanSetting("Water overlay", "Removes the underwater overlay", false));
        this.registerSetting(new BooleanSetting("In-wall overlay", "Removes the block texture when your head is in a block", true));
        this.registerSetting(new BooleanSetting("Totem animation", "Removes the totem of undying animation", false));
        this.registerSetting(new BooleanSetting("Boss bar", "Hides the boss bars at the top", false));
        this.registerSetting(new BooleanSetting("Scoreboard", "Hides the server scoreboard", false));

        for (Setting<?> setting : this.getSettingMap().values()) {
            setting.addObserver(changed -> {
                if (this.isEnabled()) {
                    this.apply();
                }
            });
        }
    }

    @Override
    public void onEnable() {
        syncHooks(null);
    }

    @Override
    public void onDisable() {
        syncHooks(this);
    }

    /** After a config load, which sets the enabled flag and values without onEnable/onDisable or observers. */
    @Override
    public void initialize() {
        super.initialize();
        syncHooks(null);
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        // A config load enables modules without onEnable and sets values without notifying observers.
        syncHooks(null);
    }

    private void apply() {
        syncHooks(null);
    }

    /**
     * Sets every hide flag from NoRender's options and from the 1.16 modules that drive the same hooks (NoHurtCam,
     * AntiBlind, LowFire, NoServerInfo): a flag is on while any module that is on asks for it. {@code disabling} is a
     * module being turned off whose enabled flag may still be set ({@code resetModuleState} calls onDisable first).
     */
    public static void syncHooks(@Nullable Module disabling) {
        Client client = Client.getInstance();
        NoRender noRender = on(client.getModule(NoRender.class), disabling);
        boolean noHurtCam = on(client.getModule(NoHurtCam.class), disabling) != null;
        boolean antiBlind = on(client.getModule(AntiBlind.class), disabling) != null;
        boolean lowFire = on(client.getModule(LowFire.class), disabling) != null;
        boolean noServerInfo = on(client.getModule(NoServerInfo.class), disabling) != null;

        VisualsHooks.noHurtCam = noHurtCam || option(noRender, "Hurt camera");
        VisualsHooks.noBlindness = antiBlind || option(noRender, "Blindness");
        VisualsHooks.noDarkness = antiBlind || option(noRender, "Darkness");
        VisualsHooks.noNausea = antiBlind || option(noRender, "Nausea");

        String fire = noRender != null ? noRender.getStringSettingValueByName("Fire overlay") : "Vanilla";
        VisualsHooks.noFireOverlay = fire.equals("None");
        VisualsHooks.fireOverlayAlpha = !VisualsHooks.noFireOverlay && (lowFire || fire.equals("Low")) ? LOW_FIRE_ALPHA : -1.0F;

        VisualsHooks.noPortalOverlay = option(noRender, "Portal overlay");
        VisualsHooks.noPumpkinOverlay = option(noRender, "Pumpkin overlay");
        VisualsHooks.noPowderSnowOverlay = option(noRender, "Powder snow overlay");
        VisualsHooks.noWaterOverlay = option(noRender, "Water overlay");
        VisualsHooks.noBlockOverlay = option(noRender, "In-wall overlay");
        VisualsHooks.noTotemAnimation = option(noRender, "Totem animation");
        VisualsHooks.noBossBar = noServerInfo || option(noRender, "Boss bar");
        VisualsHooks.noScoreboard = noServerInfo || option(noRender, "Scoreboard");

        // The legit Overlays module adds its own choices (it has no blindness, darkness or nausea option).
        OverlaysTweaks.merge(disabling);
    }

    private static <T extends Module> @Nullable T on(@Nullable T module, @Nullable Module disabling) {
        return module != null && module != disabling && module.isEnabled() ? module : null;
    }

    private static boolean option(@Nullable NoRender noRender, String name) {
        return noRender != null && noRender.getBooleanValueFromSettingName(name);
    }
}
