package com.mentalfrostbyte.jello.module.impl.combat.wtap;

import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;

/** Tells the server the player starts sprinting just before each hit, as upstream. */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class NormalWTap extends Module {
    public NormalWTap() {
        super(ModuleCategory.COMBAT, "Normal", "Increase the knockback you give to players");
    }

    @EventTarget
    @HigherPriority
    public void onAttack(EventRayTraceResult event) {
        if (event.isHovering() && mc.player != null && mc.getConnection() != null) {
            mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
        }
    }
}
