package com.mentalfrostbyte.mixin.player.dev;

import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Development check only: clicks a chat component the way a mouse click on the chat does. */
@Mixin(ChatScreen.class)
public interface ChatScreenClickInvoker {
	@Invoker("handleComponentClicked")
	boolean sigma$click(Style clicked, boolean allowInsertions);
}
