package com.mentalfrostbyte.mixin.b5splash;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ConfirmScreen.class)
public interface ConfirmScreenAccessor {
    @Accessor("message")
    Component b5splash$message();

    @Accessor("yesButton")
    Button b5splash$yesButton();

    @Accessor("noButton")
    Button b5splash$noButton();

    @Accessor("noButtonComponent")
    Component b5splash$noButtonComponent();
}
