package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

/**
 * Restyles the vanilla name tags: text and background opacity, text shadow, scale, and your own tag in third person.
 * Only tags vanilla already shows are restyled (hidden tags, sneaking limits and teams are untouched); your own tag is
 * the one addition, and only for your own player. Drawing is in {@code mixin.pvptweaks.SubmitNodeCollectionMixin}.
 * Off: vanilla. The full client's NameTags module is a different module and is unaffected.
 */
public class NameTagTweaks extends TweakModule {
    public NameTagTweaks() {
        super(ModuleCategory.RENDER, "NameTag Tweaks", "Restyles the vanilla name tags");
        this.registerSetting(new NumberSetting<Integer>("Text opacity", "Opacity of the text, in percent of vanilla's", 100.0F, 10.0F, 100.0F, 1.0F));
        this.registerSetting(new NumberSetting<Integer>("Background opacity", "Opacity of the background, in percent of vanilla's", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Text shadow", "Draws the name with a shadow", false));
        this.registerSetting(new NumberSetting<Float>("Scale", "Size of the name tags", 1.0F, 0.5F, 2.0F, 0.05F));
        this.registerSetting(new BooleanSetting("Own nametag", "Shows your own name tag in third person", false));
    }

    @Override
    protected void publish(boolean on) {
        if (on) {
            TweakHooks.nameTag = this;
        } else if (TweakHooks.nameTag == this) {
            TweakHooks.nameTag = null;
        }
    }

    public float scale() {
        return this.getNumberValueBySettingName("Scale");
    }

    public float textOpacity() {
        return this.getNumberValueBySettingName("Text opacity") / 100.0F;
    }

    public float backgroundOpacity() {
        return this.getNumberValueBySettingName("Background opacity") / 100.0F;
    }

    public boolean textShadow(boolean vanilla) {
        return vanilla || this.getBooleanValueFromSettingName("Text shadow");
    }

    /**
     * Whether your own tag shows although vanilla hides it: you, in third person, visible, not riding or being ridden.
     * Vanilla's other rules (the HUD hidden, a sneak distance...) still decide through {@code shown}.
     */
    public boolean showOwn(boolean shown, LivingEntity entity) {
        if (shown || !this.getBooleanValueFromSettingName("Own nametag")) {
            return shown;
        }

        Minecraft mc = Minecraft.getInstance();
        return entity == mc.player
                && entity == mc.getCameraEntity()
                && mc.options.getCameraType() != CameraType.FIRST_PERSON
                && !mc.gui.hud.isHidden()
                && !entity.isInvisible()
                && !entity.isVehicle();
    }
}
