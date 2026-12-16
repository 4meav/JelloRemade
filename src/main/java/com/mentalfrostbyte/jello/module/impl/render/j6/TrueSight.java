package com.mentalfrostbyte.jello.module.impl.render.j6;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * TrueSight (render wave, no upstream code): invisible entities are drawn see-through, the way vanilla draws an
 * invisible teammate. ESP's "Show Invisibles" only outlines them; this draws the model itself.
 * <p>Hooks ({@code mixin.j6render}): {@code Entity.isInvisibleTo} answers false for the local viewer, so the renderer
 * picks its translucent path, and {@code LivingEntityRenderer.submit}'s fixed 15% alpha becomes {@link #opacity}.
 */
public class TrueSight extends Module {
    /** The module while it is on, for the mixins. */
    public static volatile @Nullable TrueSight active;

    private final BooleanSetting players;
    private final BooleanSetting others;
    private final NumberSetting<Float> opacity;

    public TrueSight() {
        super(ModuleCategory.RENDER, "TrueSight", "Shows invisible entities");
        this.registerSetting(this.players = new BooleanSetting("Players", "Shows invisible players", true));
        this.registerSetting(this.others = new BooleanSetting("Mobs", "Shows invisible mobs, armor stands and other entities", true));
        this.registerSetting(this.opacity = new NumberSetting<>("Opacity", "How solid invisible entities look", 0.3F, 0.05F, 1.0F, 0.05F));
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

    /** True when {@code entity} should be drawn see-through instead of hidden. */
    public static boolean reveals(Entity entity) {
        TrueSight module = active;
        if (module == null || !module.isEnabled()) {
            return false;
        }

        return entity instanceof Player ? module.players.getCurrentValue() : module.others.getCurrentValue();
    }

    /** The ARGB the renderer tints see-through models with: white at the chosen opacity, or {@code original} when off. */
    public static int tint(int original) {
        TrueSight module = active;
        if (module == null || !module.isEnabled()) {
            return original;
        }

        int alpha = Math.round(Math.clamp(module.opacity.getCurrentValue(), 0.0F, 1.0F) * 255.0F);
        return alpha << 24 | 0xFFFFFF;
    }
}
