package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.screenshots.Screenshots;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.io.File;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * F2 (and only F2: the panorama and other grabs are left alone) tells Jello's screenshots which file it saved, for
 * the toast and the manager's world line. Vanilla's chat line still shows.
 */
@Mixin(Screenshot.class)
public abstract class ScreenshotMixin {
    @ModifyArg(method = "grab(Lnet/minecraft/client/Minecraft;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Screenshot;grab(Ljava/io/File;Lcom/mojang/blaze3d/pipeline/RenderTarget;Ljava/util/function/Consumer;)V"),
            index = 2)
    private static Consumer<Component> sigmaVisuals$screenshotSaved(Consumer<Component> callback) {
        String world = Screenshots.currentWorld();
        return message -> {
            callback.accept(message);
            if (message.getContents() instanceof TranslatableContents contents && "screenshot.success".equals(contents.getKey())
                    && contents.getArgs().length > 0 && contents.getArgs()[0] instanceof Component name
                    && name.getStyle().getClickEvent() instanceof ClickEvent.OpenFile open) {
                Path file = new File(open.path()).toPath();
                Screenshots.onSaved(file, world);
            }
        };
    }
}
