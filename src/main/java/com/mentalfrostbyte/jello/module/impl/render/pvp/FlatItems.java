package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.jspecify.annotations.Nullable;

/**
 * 2D Items (PvP visuals, cosmetic only): dropped items render as flat sprites that face the camera, like their
 * inventory icons. The model is resolved for the GUI display context instead of the ground one
 * ({@code mixin.pvpvisuals.PvpItemClusterRenderStateMixin}) and posed as a billboard squashed along the view axis
 * ({@code PvpItemEntityRendererMixin}). Item frames and held items are not touched.
 */
public class FlatItems extends Module {
    /** The module while it is on, for the item mixins. */
    public static volatile @Nullable FlatItems active;

    private final NumberSetting<Float> size;

    public FlatItems() {
        super(ModuleCategory.RENDER, "2D Items", "Dropped items render flat, like their icons");
        this.registerSetting(this.size = new NumberSetting<Float>("Size", "Size of the flat item", 0.5F, 0.2F, 1.5F, 0.05F));
    }

    public float size() {
        return this.size.getCurrentValue();
    }

    /** The module while it is on, or null. */
    public static @Nullable FlatItems enabledModule() {
        FlatItems module = active;
        return module != null && module.isEnabled() ? module : null;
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
