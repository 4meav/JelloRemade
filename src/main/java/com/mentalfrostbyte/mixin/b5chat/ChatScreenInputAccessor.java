package com.mentalfrostbyte.mixin.b5chat;

import com.mentalfrostbyte.jello.module.impl.misc.b5chat.ChatView;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Coord Guard reads what is about to be sent (lane b5-modules-a, board 05). */
@Mixin(ChatScreen.class)
public interface ChatScreenInputAccessor extends ChatView.Input {
    @Override
    @Accessor("input")
    EditBox sigma$input();
}
