package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.PhysicalKeys;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HighestPriority;

/**
 * Jump reset: when the player is knocked back on the ground, it presses jump on that tick, the way players reduce
 * knockback by hand. Only inputs a player could make; nothing is cancelled or changed in packets.
 * <p>
 * Reimplemented: upstream's version never ran (its {@code working} flag was never set) and touched the player from
 * the Netty thread. P1: verify the reduction in game.
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class LegitAntiKB extends Module {
    /** Set on the Netty thread when knockback for the local player arrives. */
    private volatile boolean knockedBack;
    /** True while this mode holds the jump key down. */
    private boolean holdingJump;

    public LegitAntiKB() {
        super(ModuleCategory.COMBAT, "Legit", "Use jump-reset mechanism to reduce velocity.");
    }

    @Override
    public void onDisable() {
        this.releaseJump();
        this.knockedBack = false;
    }

    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundSetEntityMotionPacket packet && Knockback.isSelf(packet)
                && (packet.movement().x != 0.0 || packet.movement().z != 0.0)) {
            this.knockedBack = true;
        }
    }

    /** Start of the player tick: the jump key set here is read by this tick's movement input. */
    @EventTarget
    @HighestPriority
    public void onTick(EventUpdate event) {
        this.releaseJump();

        LocalPlayer player = mc.player;
        if (!this.knockedBack || player == null) {
            return;
        }
        this.knockedBack = false;

        if (player.hurtTime > 0 && player.onGround() && mc.gui.screen() == null && !mc.options.keyJump.isDown()) {
            mc.options.keyJump.setDown(true);
            this.holdingJump = true;
        }
    }

    private void releaseJump() {
        if (this.holdingJump) {
            this.holdingJump = false;
            mc.options.keyJump.setDown(PhysicalKeys.isDown(mc.options.keyJump));
        }
    }
}
