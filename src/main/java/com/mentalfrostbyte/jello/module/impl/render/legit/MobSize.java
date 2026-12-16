package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import org.jspecify.annotations.Nullable;

/**
 * Mob Size (Jello Legit): draws mobs bigger or smaller. Visual only: {@code mixin.legitmods.LegitLivingEntityRendererMixin}
 * scales the render state after vanilla fills it in. The mob's bounding box, where you can hit it, its collision and
 * the hitbox overlay (F3+B, Hitbox) stay exactly as the server has them. Players and armor stands are not mobs and
 * are never scaled.
 */
public class MobSize extends Module {
    /** The module while it is on, for the render mixin. */
    public static volatile @Nullable MobSize active;

    private final NumberSetting<Float> size;
    private final BooleanSetting hostile;
    private final BooleanSetting passive;

    public MobSize() {
        super(ModuleCategory.RENDER, "Mob Size", "Draws mobs bigger or smaller, hitboxes unchanged");
        this.registerSetting(this.size = new NumberSetting<Float>("Size", "How big mobs are drawn, in percent", 50.0F, 10.0F, 300.0F, 5.0F));
        this.registerSetting(this.hostile = new BooleanSetting("Hostile Mobs", "Scale monsters", true));
        this.registerSetting(this.passive = new BooleanSetting("Passive Mobs", "Scale animals, villagers and other mobs", true));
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

    /** For the render mixin: scales the drawn mob. */
    public void apply(LivingEntity entity, LivingEntityRenderState state) {
        if (!(entity instanceof Mob)) {
            return;
        }
        if (entity instanceof Enemy ? !this.hostile.getCurrentValue() : !this.passive.getCurrentValue()) {
            return;
        }

        float factor = Math.max(0.1F, Math.min(3.0F, this.size.getCurrentValue() / 100.0F));
        if (factor == 1.0F) {
            return;
        }
        state.scale *= factor;
        if (state.nameTagAttachment != null) {
            // Relative to the mob's feet, so the tag follows the drawn head.
            state.nameTagAttachment = state.nameTagAttachment.scale(factor);
        }
        if (factor < 1.0F) {
            // The shadow's blocks were picked for the full radius; a smaller radius still fits them.
            state.shadowRadius *= factor;
        }
    }
}
