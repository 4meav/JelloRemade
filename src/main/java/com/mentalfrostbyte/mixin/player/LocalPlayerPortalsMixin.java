package com.mentalfrostbyte.mixin.player;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.misc.PortalGui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Portals: the screen in front counts as allowed in a portal, so standing in one does not close it. */
@Mixin(LocalPlayer.class)
public class LocalPlayerPortalsMixin {
    @WrapOperation(method = "handlePortalTransitionEffect",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;isAllowedInPortal()Z"))
    private boolean sigmaPlayer$keepScreenInPortal(Screen screen, Operation<Boolean> original) {
        return original.call(screen) || PortalGui.allowsScreens();
    }
}
