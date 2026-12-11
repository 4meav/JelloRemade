package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderCapeLayer;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream render.Cape (P1). Upstream called {@code player.setLocationOfCape(...)} every tick. 26.3 takes
 * the cape from {@code PlayerSkin}, so the texture swap moves to a {@code mixin.visuals} hook on the local player's
 * skin lookup (AbstractClientPlayer#getSkin → PlayerSkin with the cape replaced), reading
 * {@code VisualsHooks.capeTexture}. The three textures ship as {@code assets/sigma/textures/capes/<mode>.png}
 * (upstream: {@code textures/entity/capes/<mode>.png}, see docs/asset-map.md).
 *
 * <p>EventRenderCapeLayer: lane A fires it from the cape layer with upstream's two motion factors (100, 20).
 */
// @InDevelopment until lane A fires EventRenderCapeLayer, plus the PlayerSkin cape mixin (M5 P1).
@InDevelopment
public class Cape extends Module {
    public Cape() {
        super(ModuleCategory.RENDER, "Cape", "Enable and customize a custom cape.");
        this.registerSetting(new ModeSetting("Cape", "Select a cape design.", 0, "Minecraft", "Monkey", "Spade"));
        this.registerSetting(new NumberSetting<>("Movement Factor", "Adjusts cape motion sensitivity.", 1, 1, 3.0F, 0.1f));
    }

    // TODO(M5 P1): onEnable/onUpdate set VisualsHooks.capeTexture = Identifier.fromNamespaceAndPath("sigma",
    //  "textures/capes/" + mode.toLowerCase() + ".png"); onDisable clears it. Add the PlayerSkin mixin.

    @EventTarget
    public void onRenderCapeLayer(EventRenderCapeLayer event) {
        event.factor1 = this.getNumberValueBySettingName("Movement Factor") * 100.0F;
        event.factor2 = 20.0F * this.getNumberValueBySettingName("Movement Factor");
    }
}
