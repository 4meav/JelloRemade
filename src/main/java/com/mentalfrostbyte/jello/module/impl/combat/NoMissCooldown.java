package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.world.phys.HitResult;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * A left click that hits nothing does nothing: vanilla would start the half-second miss delay and reset your attack
 * charge, so a missed swing slows the next real hit. Clicks on blocks and entities are left alone.
 */
public class NoMissCooldown extends Module {
    public NoMissCooldown() {
        super(ModuleCategory.COMBAT, "NoMissCooldown", "Missing a swing no longer slows your next hit");
    }

    @EventTarget
    public void onClick(EventClick event) {
        if (event.getButton() == EventClick.Button.LEFT && mc.player != null
                && (mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.MISS)) {
            event.setCancelled(true);
        }
    }
}
