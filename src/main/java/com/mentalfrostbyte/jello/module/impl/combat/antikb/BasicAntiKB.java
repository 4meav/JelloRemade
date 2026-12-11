package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Scales (or drops, at 0/0) the velocity the server gives the player, and optionally explosion knockback.
 * Same settings and behavior as upstream; the packets are rebuilt instead of mutated. The description is upstream's
 * (copy-pasted there, kept so the UI reads the same).
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class BasicAntiKB extends Module {
    public BasicAntiKB() {
        super(ModuleCategory.COMBAT, "Basic", "Places block underneath");
        this.registerSetting(new BooleanSetting("Explosions", "Cancels Explosions knockback", true));
        this.registerSetting(new NumberSetting<Float>("H-Multiplier", "Horizontal velocity multiplier", 0.0F, 0.0F, 1.0F, 0.01F));
        this.registerSetting(new NumberSetting<Float>("V-Multiplier", "Vertical velocity multiplier", 0.0F, 0.0F, 1.0F, 0.01F));
    }

    /** Netty thread: touches only the packet and the player's id. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        float horizontal = this.getNumberValueBySettingName("H-Multiplier");
        float vertical = this.getNumberValueBySettingName("V-Multiplier");

        if (event.getPacket() instanceof ClientboundSetEntityMotionPacket packet && Knockback.isSelf(packet)) {
            if (horizontal == 0.0F && vertical == 0.0F) {
                event.cancelled = true;
            } else {
                event.setPacket(Knockback.scale(packet, horizontal, vertical));
            }
        } else if (event.getPacket() instanceof ClientboundExplodePacket packet && this.getBooleanValueFromSettingName("Explosions")) {
            event.setPacket(Knockback.scale(packet, horizontal, vertical));
        }
    }
}
