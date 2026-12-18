package com.mentalfrostbyte.mixin.b5splash;

import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The server's resource pack question (a private class): its pending packs and the screen it came over. */
@Mixin(targets = "net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl$PackConfirmScreen")
public interface PackConfirmScreenAccessor {
    @Accessor("requests")
    List<?> b5splash$requests();

    @Accessor("parentScreen")
    Screen b5splash$parentScreen();
}
