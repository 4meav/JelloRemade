package com.mentalfrostbyte.mixin.player;

import com.mentalfrostbyte.jello.module.impl.world.seed.StructureLocator;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * {@code .locate}'s "[+ Waypoint]" chat buttons carry a {@code sigma:waypoint} custom click event. Vanilla would send a
 * custom click to the server; this handles it on the client instead.
 */
@Mixin(ChatScreen.class)
public class ChatScreenSeedClickMixin {
	@Inject(method = "handleComponentClicked", at = @At("HEAD"), cancellable = true)
	private void sigma$handleSeedClick(Style clicked, boolean allowInsertions, CallbackInfoReturnable<Boolean> cir) {
		ClickEvent event = clicked.getClickEvent();
		if (!allowInsertions && event != null && StructureLocator.handleClick(event)) {
			cir.setReturnValue(true);
		}
	}
}
