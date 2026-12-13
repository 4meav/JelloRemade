package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.misc.GamePlay;
import net.minecraft.network.chat.Component;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Locale;

/** GamePlay on Funcraft: AutoL on the French kill lines ("a été tué par &lt;you&gt;"). */
public class FuncraftGameplay extends Module {
	public FuncraftGameplay() {
		super(ModuleCategory.MISC, "Funcraft", "Gameplay for Funcraft");
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		Component message = GamePlayChat.systemChat(event.packet);
		if (message != null && mc.player != null) {
			mc.execute(() -> this.onChat(message.getString()));
		}
	}

	private void onChat(String text) {
		if (mc.player == null || !this.isEnabled()) {
			return;
		}
		GamePlay parent = (GamePlay) this.access();
		String lower = text.toLowerCase(Locale.ROOT);
		String playerName = mc.player.getName().getString().toLowerCase(Locale.ROOT);
		if (parent.getBooleanValueFromSettingName("AutoL")
			&& (lower.contains("a été tué par " + playerName) || lower.contains("a été tué par le vide et " + playerName))) {
			parent.processAutoLMessage(text);
		}
	}
}
