package com.mentalfrostbyte.mixin.b5ai;

import com.mentalfrostbyte.jello.ai.exec.AiMenu;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lane b5-ai-engine: closing a chest a job has open behind the player's screen leaves that screen up ({@link AiMenu}). */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerAiMenuMixin {
    @Inject(method = "clientSideCloseContainer", at = @At("HEAD"), cancellable = true)
    private void b5ai$closeBehind(CallbackInfo ci) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        if (AiMenu.closesQuietly(player)) {
            player.containerMenu.removed(player);
            player.containerMenu = player.inventoryMenu;
            ci.cancel();
        }
    }
}
