package com.mentalfrostbyte.mixin.pvpqol;

import com.mentalfrostbyte.jello.module.impl.player.qol.AntiBreakingTools;
import com.mentalfrostbyte.jello.module.impl.player.qol.LockSlots;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** LockSlots (container clicks, the drop key) and AntiBreakingTools (starting or continuing a block break). */
@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeMixin {
    @Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
    private void sigmaPvpQol$lockedClick(int containerId, int slotNum, int buttonNum, ContainerInput input, Player player, CallbackInfo ci) {
        LockSlots module = LockSlots.active();
        if (module != null && containerId == player.containerMenu.containerId && module.blocksClick(player.containerMenu, slotNum, input)) {
            ci.cancel();
        }
    }

    @Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
    private void sigmaPvpQol$lockedDrop(LocalPlayer player, boolean all, CallbackInfo ci) {
        LockSlots module = LockSlots.active();
        if (module != null && module.blocksHotbarDrop()) {
            ci.cancel();
        }
    }

    @Inject(method = "startDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void sigmaPvpQol$noStartBreak(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        AntiBreakingTools module = AntiBreakingTools.active();
        if (module != null && module.blocksBreaking()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void sigmaPvpQol$noContinueBreak(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        AntiBreakingTools module = AntiBreakingTools.active();
        if (module != null && module.blocksBreaking()) {
            cir.setReturnValue(false);
        }
    }
}
