package com.mentalfrostbyte.mixin.movement;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.hooks.ViaGates;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementVersions;
import com.mentalfrostbyte.jello.module.impl.player.AutoSprint;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sprint "Omni" on 1.21.4 and older through ViaFabricPlus. {@link ClientInputMixin} makes {@code hasForwardImpulse}
 * true for any movement, but there ViaFabricPlus' sprint start wants a forward input of at least 0.8 and never asks
 * {@code hasForwardImpulse} alone ({@link MovementVersions#omniStartsSprint}). So this starts the sprint itself, after
 * all of {@code aiStep}'s sprint checks and before the movement ({@code super.aiStep()}), under vanilla's other start
 * conditions. Native, newer versions and Jello Legit ({@link ViaGates#legit}): never applies.
 * <p>Priority 900: applied before lane A's {@code LocalPlayerMixin}, whose stop for a cancelled {@code EventSprint}
 * (VIA A1) at the same call then runs after this and still wins.
 */
@Mixin(value = LocalPlayer.class, priority = 900)
public abstract class LocalPlayerOmniSprintMixin {
    @Shadow
    public ClientInput input;

    @Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/AbstractClientPlayer;aiStep()V"))
    private void sigma$omniSprintUnderVia(CallbackInfo ci) {
        AutoSprint sprint = Client.getInstance().getModule(AutoSprint.class);
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (sprint == null || !sprint.omni() || self.isSprinting() || ViaGates.legit()) {
            return;
        }

        LocalPlayerAccessor access = (LocalPlayerAccessor) self;
        boolean canSprint = access.sigma$isSprintingPossible(self.getAbilities().flying) && !access.sigma$isSlowDueToUsingItem()
                && (!self.isFallFlying() || self.isUnderWater()) && (!self.isMovingSlowly() || self.isUnderWater());
        Vec2 move = this.input.getMoveVector();
        if (MovementVersions.omniStartsSprint(ViaCompat.emulatedVersion(), true, false, this.input.keyPresses.sprint(), move.x,
                move.y, canSprint)) {
            self.setSprinting(true);
        }
    }
}
