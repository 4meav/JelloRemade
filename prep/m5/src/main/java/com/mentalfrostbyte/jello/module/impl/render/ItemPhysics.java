package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;

/**
 * Port of upstream render.ItemPhysics: settings only. Upstream's behaviour lived in its patched
 * {@code ItemRenderer.render}: no hover bob ("Disable Floating"), spin while falling at 5°·"Gravity Value" per tick
 * about Z and -Y ("Enable Gravity"), lie flat (X+90°, y-0.1) on the ground or always ("Loaf Always"), and 3D models
 * scaled by 0.8.
 *
 * <p>TODO(M5): ItemEntityRendererMixin in mixin.visuals. 26.3 splits the renderer:
 * {@code extractRenderState(ItemEntity, ItemEntityRenderState, float)} copies age/bob/onGround, and
 * {@code submit(...)} applies the pose. Read flags from VisualsHooks in submit; stays @InDevelopment until verified.
 */
@InDevelopment
public class ItemPhysics extends Module {
    public ItemPhysics() {
        super(ModuleCategory.RENDER, "ItemPhysics", "Better physics for items");
        this.registerSetting(new BooleanSetting("Disable Floating", "Disable the item floating on drop.", false));
        this.registerSetting(new BooleanSetting("Enable Gravity", "The item rotates on the air.", false));
        this.registerSetting(new NumberSetting<Float>("Gravity Value", "How fast the items rotates on fall.", 1, 1, 3, 0.05f));
        this.registerSetting(new BooleanSetting("Loaf Always", "Always render the items sided.", false));
    }
}
