package com.mentalfrostbyte.jello.module.impl.world.building;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * Writes saved text on every sign you place (Jello 6, lane j6-world). When the server asks for a sign's text, the four
 * saved lines are sent at once and the edit screen never opens. Empty lines stay empty.
 */
public class AutoSign extends Module {
	/** Longer lines are cut; vanilla's editor stops at the sign's width long before this. */
	private static final int MAX_LINE_LENGTH = 90;

	private final InputSetting[] lines = new InputSetting[4];

	public AutoSign() {
		super(ModuleCategory.WORLD, "AutoSign", "Writes saved text on every sign you place");
		String[] defaults = {"Jello", "", "", ""};
		for (int i = 0; i < this.lines.length; i++) {
			this.registerSetting(this.lines[i] = new InputSetting("Line " + (i + 1), "Text for line " + (i + 1), defaults[i]));
		}
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		// Netty thread: answering here is fine (sending is thread safe) and the editor never opens.
		if (!(event.getPacket() instanceof ClientboundOpenSignEditorPacket packet)) {
			return;
		}
		ClientPacketListener connection = mc.getConnection();
		if (connection == null) {
			return;
		}
		String[] text = new String[this.lines.length];
		for (int i = 0; i < this.lines.length; i++) {
			String line = this.lines[i].getCurrentValue();
			line = line == null ? "" : line;
			text[i] = line.length() > MAX_LINE_LENGTH ? line.substring(0, MAX_LINE_LENGTH) : line;
		}
		event.cancelled = true;
		connection.send(new ServerboundSignUpdatePacket(packet.pos(), List.of(text), packet.slot()));
	}
}
