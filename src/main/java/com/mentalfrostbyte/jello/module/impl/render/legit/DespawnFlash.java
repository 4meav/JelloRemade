package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.jspecify.annotations.Nullable;

/**
 * Despawn Flash (Jello Legit): dropped items blink during their last seconds before they despawn, faster as the end
 * nears. An item despawns 6000 ticks (5 minutes) after it was dropped; the client counts that age itself from when the
 * item came into view, so an item that was already lying there when you arrived blinks later than it despawns. Items
 * with an unlimited or extended lifetime (age below 0) never blink. The blink is the item skipping frames
 * ({@code mixin.legitmods.LegitEntityRenderDispatcherMixin}); it can still be picked up.
 */
public class DespawnFlash extends Module {
    /** The module while it is on, for the render mixin. */
    public static volatile @Nullable DespawnFlash active;

    /** {@code ItemEntity.LIFETIME}: ticks from drop to despawn. */
    private static final int LIFETIME = 6000;

    private final NumberSetting<Float> seconds;
    private final BooleanSetting speedUp;

    public DespawnFlash() {
        super(ModuleCategory.RENDER, "Despawn Flash", "Dropped items blink before they despawn");
        this.registerSetting(this.seconds = new NumberSetting<Float>("Seconds", "How long before despawning items start to blink", 10.0F, 3.0F, 30.0F, 1.0F));
        this.registerSetting(this.speedUp = new BooleanSetting("Speed Up", "Blink faster as the item is about to go", true));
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

    /** For the render mixin: true while this item is in the "off" half of a blink. */
    public boolean blinkedOut(Entity entity, float partialTicks) {
        if (!(entity instanceof ItemEntity item)) {
            return false;
        }
        int age = item.getAge();
        if (age < 0) {
            return false;
        }
        int window = Math.round(this.seconds.getCurrentValue() * 20.0F);
        int remaining = LIFETIME - age;
        if (remaining > window || remaining <= 0) {
            return false;
        }

        float period = 20.0F;
        if (this.speedUp.getCurrentValue()) {
            if (remaining <= window / 5) {
                period = 5.0F;
            } else if (remaining <= window / 2) {
                period = 10.0F;
            }
        }
        // Shown for the first 60% of each period, hidden for the rest.
        float phase = (age + partialTicks) % period;
        return phase >= period * 0.6F;
    }
}
