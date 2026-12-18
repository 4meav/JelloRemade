package com.mentalfrostbyte.mixin.b5lang;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.features.GraphicsChoice;
import net.minecraft.client.Minecraft;
import net.minecraft.client.PreferredGraphicsApi;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lane b5-settings (board S05c): the launcher profile's {@code -Djello.graphics=vulkan|opengl} picks the graphics
 * backend when Minecraft's own {@code --graphicsBackend} argument is not given, ahead of the in-game choice.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftGraphicsApiMixin {
    @ModifyExpressionValue(method = "<init>", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/client/main/GameConfig$GameData;forcedGraphicsApi:Lnet/minecraft/client/PreferredGraphicsApi;"))
    private @Nullable PreferredGraphicsApi jello$launcherGraphics(@Nullable PreferredGraphicsApi argument) {
        return GraphicsChoice.atLaunch(argument);
    }
}
