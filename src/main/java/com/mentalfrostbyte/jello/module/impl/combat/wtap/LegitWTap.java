package com.mentalfrostbyte.jello.module.impl.combat.wtap;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.PhysicalKeys;
import com.mentalfrostbyte.jello.module.impl.movement.BlockFly;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.EntityHitResult;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * W-tap with the real keys: while the crosshair is on an entity it holds sprint, and after a hit it lets go of
 * forward from the next tick until the swing ends, then hands forward back to the physical key.
 * <p>
 * Changes from upstream: the release follows hits (upstream followed any arm swing, mining included, through the
 * removed {@code swingProgressInt}); sprint and forward go back to the physical keys when the crosshair leaves the
 * entity or the mode is turned off (upstream left sprint held down).
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class LegitWTap extends Module {
    /** Ticks since the last hit, or -1. */
    private int ticksSinceHit = -1;
    private boolean overriding;

    public LegitWTap() {
        super(ModuleCategory.COMBAT, "Legit", "Increase the knockback you give to players");
    }

    @Override
    public void onDisable() {
        this.restoreKeys();
        this.ticksSinceHit = -1;
    }

    /** After the attack (the event's second call). */
    @EventTarget
    public void onAttack(EventRayTraceResult event) {
        if (!event.isHovering()) {
            this.ticksSinceHit = 0;
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        boolean hovering = player != null
                && mc.gui.screen() == null
                && mc.hitResult instanceof EntityHitResult
                && !Client.getInstance().isModuleEnabled(BlockFly.class);
        if (!hovering) {
            this.restoreKeys();
            this.ticksSinceHit = -1;
            return;
        }

        this.overriding = true;
        if (!mc.options.keySprint.isDown()) {
            mc.options.keySprint.setDown(true);
        }

        if (this.ticksSinceHit >= 0) {
            this.ticksSinceHit++;
        }
        // Upstream: forward released from the second tick of the swing until it ends.
        if (this.ticksSinceHit >= 2 && player.isSwinging()) {
            mc.options.keyUp.setDown(false);
        } else {
            if (this.ticksSinceHit >= 2) {
                this.ticksSinceHit = -1;
            }
            mc.options.keyUp.setDown(PhysicalKeys.isDown(mc.options.keyUp));
        }
    }

    private void restoreKeys() {
        if (this.overriding) {
            this.overriding = false;
            mc.options.keySprint.setDown(PhysicalKeys.isDown(mc.options.keySprint));
            mc.options.keyUp.setDown(PhysicalKeys.isDown(mc.options.keyUp));
        }
    }
}
