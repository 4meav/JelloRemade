package com.mentalfrostbyte.mixin.j6icons;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.icons.JelloWindow;
import com.mojang.blaze3d.platform.IconSet;
import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import java.io.InputStream;
import java.util.List;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The window icon is Jello's instead of the grass block, on every platform vanilla sets one. */
@Mixin(Window.class)
abstract class WindowIconMixin {
    @Shadow
    @Final
    private long handle;

    @WrapOperation(
            method = "setIcon(Lnet/minecraft/server/packs/PackMetadataResources;Lcom/mojang/blaze3d/platform/IconSet;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/IconSet;getStandardIcons(Lnet/minecraft/server/packs/PackMetadataResources;)Ljava/util/List;"))
    private List<IoSupplier<InputStream>> jelloIcons$standardIcons(IconSet set, PackMetadataResources resources,
            Operation<List<IoSupplier<InputStream>>> original) {
        List<IoSupplier<InputStream>> jello = JelloWindow.icons();
        return jello != null ? jello : original.call(set, resources);
    }

    /** Windows: the small and big icons at their own sizes (see {@link JelloWindow#applyWindowsIcons}). */
    @Inject(method = "setIcon(Lnet/minecraft/server/packs/PackMetadataResources;Lcom/mojang/blaze3d/platform/IconSet;)V",
            at = @At("TAIL"))
    private void jelloIcons$windowsSizes(PackMetadataResources resources, IconSet set, CallbackInfo ci) {
        if (Util.getPlatform() != Util.OS.WINDOWS || JelloWindow.icons() == null) {
            return;
        }
        try {
            JelloWindow.applyWindowsIcons(this.handle);
        } catch (Throwable t) {
            // the SDL icon set above stays
            LogUtils.getLogger().warn("Jello window icon: could not set the Windows icon sizes", t);
        }
    }
}
