package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.game.world.EventPushBlock;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Stops things pushing you: other entities and mobs ({@code NoPushEntityMixin}), flowing water and lava
 * ({@code NoPushFluidMixin}) and being pushed out of blocks you are stuck in ({@link EventPushBlock}). Knockback from
 * hits is AntiKnockback's job, not this one.
 */
public class NoPush extends Module {
    public NoPush() {
        super(ModuleCategory.MOVEMENT, "NoPush", "Stops entities, water and blocks pushing you");
        this.registerSetting(new BooleanSetting("Entities", "Other players and mobs", true));
        this.registerSetting(new BooleanSetting("Liquids", "Flowing water and lava", true));
        this.registerSetting(new BooleanSetting("Blocks", "Being pushed out of blocks", false));
    }

    @EventTarget
    public void onPushBlock(EventPushBlock event) {
        if (this.getBooleanValueFromSettingName("Blocks")) {
            event.cancelled = true;
        }
    }

    /** Read by {@code NoPushEntityMixin}. */
    public boolean entities() {
        return this.isEnabled() && this.getBooleanValueFromSettingName("Entities");
    }

    /** Read by {@code NoPushFluidMixin}. */
    public boolean liquids() {
        return this.isEnabled() && this.getBooleanValueFromSettingName("Liquids");
    }
}
