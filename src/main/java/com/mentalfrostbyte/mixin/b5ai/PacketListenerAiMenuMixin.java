package com.mentalfrostbyte.mixin.b5ai;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mentalfrostbyte.jello.ai.exec.AiMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lane b5-ai-engine: a chest a job opens behind the player's screen doesn't replace that screen ({@link AiMenu}). */
@Mixin(ClientPacketListener.class)
public abstract class PacketListenerAiMenuMixin {
    @WrapWithCondition(method = "handleOpenScreen", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/MenuScreens;create(Lnet/minecraft/world/inventory/MenuType;Lnet/minecraft/client/Minecraft;ILnet/minecraft/network/chat/Component;)V"))
    private boolean b5ai$openBehind(MenuType<?> type, Minecraft minecraft, int id, Component title) {
        return !AiMenu.openQuietly(type, id);
    }
}
