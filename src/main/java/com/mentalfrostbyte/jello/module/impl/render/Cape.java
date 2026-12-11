package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderCapeLayer;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.resources.Identifier;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Locale;

/**
 * Port of upstream render.Cape. Upstream called {@code player.setLocationOfCape(...)} every tick. 26.3 takes the cape
 * from {@code PlayerSkin}, so AbstractClientPlayerMixin swaps it on the local player's skin from
 * {@link VisualsHooks#capeTexture}. The textures are {@code assets/sigma/textures/entity/capes/<mode>.png}
 * (upstream: {@code textures/entity/capes/<Mode>.png}).
 *
 * <p>"Movement Factor" works once lane A fires EventRenderCapeLayer from the cape layer (upstream factors 100, 20).
 */
public class Cape extends Module {
    public Cape() {
        super(ModuleCategory.RENDER, "Cape", "Enable and customize a custom cape.");
        this.registerSetting(new ModeSetting("Cape", "Select a cape design.", 0, "Minecraft", "Monkey", "Spade"));
        this.registerSetting(new NumberSetting<>("Movement Factor", "Adjusts cape motion sensitivity.", 1, 1, 3.0F, 0.1f));
        this.getSettingMap().get("Cape").addObserver(setting -> {
            if (this.isEnabled()) {
                this.onEnable();
            }
        });
    }

    @Override
    public void onEnable() {
        String mode = this.getStringSettingValueByName("Cape").toLowerCase(Locale.ROOT);
        VisualsHooks.capeTexture = Identifier.fromNamespaceAndPath("sigma", "textures/entity/capes/" + mode + ".png");
    }

    @Override
    public void onDisable() {
        VisualsHooks.capeTexture = null;
    }

    /** After a config load, which sets the enabled flag and values without onEnable/onDisable or observers. */
    @Override
    public void initialize() {
        super.initialize();
        if (this.isEnabled()) {
            this.onEnable();
        } else {
            this.onDisable();
        }
    }

    @EventTarget
    public void onRenderCapeLayer(EventRenderCapeLayer event) {
        event.factor1 = this.getNumberValueBySettingName("Movement Factor") * 100.0F;
        event.factor2 = 20.0F * this.getNumberValueBySettingName("Movement Factor");
    }
}
