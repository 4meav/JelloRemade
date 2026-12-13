package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.jspecify.annotations.Nullable;

/**
 * Port of upstream render.ItemPhysics. Upstream's behaviour lived in its patched {@code ItemRenderer.render}; here it is
 * {@code mixin.visuals.ItemEntityRendererMixin}, reading {@link #active}. While on: no spin about Y, no hover bob with
 * "Disable Floating", a tumble about Z and -Y at 5 degrees times "Gravity Value" per tick while falling with "Enable
 * Gravity", lying flat (X+90, then y-0.1) on the ground or always with "Loaf Always", and 3D models at 0.8 scale.
 */
public class ItemPhysics extends Module {
    /** The module while it is on, for the item renderer. */
    public static volatile @Nullable ItemPhysics active;

    public ItemPhysics() {
        super(ModuleCategory.RENDER, "ItemPhysics", "Better physics for items");
        this.registerSetting(new BooleanSetting("Disable Floating", "Disable the item floating on drop.", false));
        this.registerSetting(new BooleanSetting("Enable Gravity", "The item rotates on the air.", false));
        this.registerSetting(new NumberSetting<Float>("Gravity Value", "How fast the items rotates on fall.", 1, 1, 3, 0.05f));
        this.registerSetting(new BooleanSetting("Loaf Always", "Always render the items sided.", false));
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
}
