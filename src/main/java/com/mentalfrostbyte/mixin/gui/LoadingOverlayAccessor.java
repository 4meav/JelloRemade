package com.mentalfrostbyte.mixin.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.server.packs.resources.ReloadInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Optional;
import java.util.function.Consumer;

/** Reads a vanilla {@link LoadingOverlay}'s arguments so {@code GuiManager} can rebuild it as Sigma's {@code LoadingScreen}. */
@Mixin(LoadingOverlay.class)
public interface LoadingOverlayAccessor {
    @Accessor("minecraft")
    Minecraft sigma$getMinecraft();

    @Accessor("reload")
    ReloadInstance sigma$getReload();

    @Accessor("onFinish")
    Consumer<Optional<Throwable>> sigma$getOnFinish();

    @Accessor("fadeIn")
    boolean sigma$getFadeIn();
}
