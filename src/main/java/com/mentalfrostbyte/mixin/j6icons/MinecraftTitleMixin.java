package com.mentalfrostbyte.mixin.j6icons;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.icons.JelloWindow;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The window title says Jello: "Jello 6 - Singleplayer" instead of "Minecraft* 26.3 - Singleplayer". */
@Mixin(Minecraft.class)
abstract class MinecraftTitleMixin {
    @ModifyReturnValue(method = "createTitle", at = @At("RETURN"))
    private String jelloIcons$title(String title) {
        return JelloWindow.title(title);
    }
}
