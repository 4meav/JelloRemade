package com.mentalfrostbyte.mixin.menus;

import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a vanilla {@link Button.Builder} was given, so a screen can build a {@link com.mentalfrostbyte.jello.gui.ui6.vanilla.JelloButton} from it instead. */
@Mixin(Button.Builder.class)
public interface ButtonBuilderAccessor {
    @Accessor("message")
    Component sigma$message();

    @Accessor("onPress")
    Button.OnPress sigma$onPress();

    @Accessor("width")
    int sigma$width();

    @Accessor("height")
    int sigma$height();
}
