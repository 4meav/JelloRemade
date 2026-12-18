package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.BufferedWriter;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;

/**
 * PacketDumper (beta 5: CamelCase like the other modules). Configs saved under its 1.16 name "Packet dumper" or as
 * "PacketLogger" load through those legacy names (CR-1). Dev tool: writes every packet
 * with its fields to {@code sigma5/latest_packets.txt}.
 * <p>Fixes vs upstream: the file was truncated and kept open from the constructor on every launch, even when the
 * module was never used, and never closed; now it is opened on enable (truncated, as before) and closed on disable.
 * Records (most 26.x packets) are dumped by component; bundles are expanded.
 * <p>Thread safety: receive fires on the Netty thread, send on the main thread, so writes are synchronized.
 */
public class PacketDumper extends Module {
	private static final int MAX_VALUE_LENGTH = 512;
	private BufferedWriter writer;

	public PacketDumper() {
		super(ModuleCategory.MISC, "PacketDumper", "Dumps packets sent to and fro from the client and server");
		this.addLegacyName("PacketLogger");
		this.addLegacyName("Packet dumper");
		this.registerSetting(new BooleanSetting("Outgoing", "Log packets sent to the server", true));
		this.registerSetting(new BooleanSetting("Incoming", "Log packets received from the server", true));
		this.registerSetting(new StringListSetting("Filter", "Only log packets whose class name contains one of these (empty: all)"));
	}

	@Override
	public void onEnable() {
		Path file = Client.getInstance().file.toPath().resolve("latest_packets.txt");
		try {
			Files.createDirectories(file.getParent());
			synchronized (this) {
				this.writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
			}
		} catch (IOException exception) {
			Client.logger.warn("PacketLogger: cannot open {}", file, exception);
			this.setEnabled(false);
		}
	}

	@Override
	public void onDisable() {
		synchronized (this) {
			if (this.writer != null) {
				try {
					this.writer.close();
				} catch (IOException exception) {
					Client.logger.warn("PacketLogger: cannot close the log", exception);
				}
				this.writer = null;
			}
		}
	}

	@EventTarget
	public void onPacketSend(EventSendPacket event) {
		if (this.getBooleanValueFromSettingName("Outgoing")) {
			this.log(event.getPacket(), true);
		}
	}

	@EventTarget
	public void onPacketReceive(EventReceivePacket event) {
		if (this.getBooleanValueFromSettingName("Incoming")) {
			this.log(event.getPacket(), false);
		}
	}

	private void log(Packet<?> packet, boolean sent) {
		if (packet instanceof BundlePacket<?> bundle) {
			for (Packet<?> inner : bundle.subPackets()) {
				this.log(inner, sent);
			}
			return;
		}
		if (!this.matchesFilter(packet)) {
			return;
		}

		StringBuilder line = new StringBuilder(256)
			.append(LocalTime.now()).append('\t')
			.append(sent ? "-->" : "<--").append('\t')
			.append(packet.getClass().getSimpleName()).append('\n');
		appendFields(line, packet);

		synchronized (this) {
			if (this.writer == null) {
				return;
			}
			try {
				this.writer.write(line.toString());
				// A debugging tool: the file should be readable while the game runs.
				this.writer.flush();
			} catch (IOException exception) {
				Client.logger.warn("PacketLogger: write failed, disabling", exception);
				mc.execute(() -> this.setEnabled(false));
			}
		}
	}

	private boolean matchesFilter(Packet<?> packet) {
		Object value = this.getSettingValueBySettingName("Filter");
		if (!(value instanceof List<?> filter) || filter.isEmpty()) {
			return true;
		}
		String name = packet.getClass().getSimpleName();
		for (Object entry : filter) {
			if (entry != null && !entry.toString().isBlank() && name.contains(entry.toString().trim())) {
				return true;
			}
		}
		return false;
	}

	private static void appendFields(StringBuilder out, Object packet) {
		Class<?> type = packet.getClass();
		if (type.isRecord()) {
			for (RecordComponent component : type.getRecordComponents()) {
				try {
					component.getAccessor().setAccessible(true);
					appendValue(out, component.getName(), component.getAccessor().invoke(packet));
				} catch (ReflectiveOperationException | RuntimeException exception) {
					appendValue(out, component.getName(), "<" + exception.getClass().getSimpleName() + ">");
				}
			}
			return;
		}
		for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
			for (Field field : c.getDeclaredFields()) {
				if (Modifier.isStatic(field.getModifiers())) {
					continue;
				}
				try {
					field.setAccessible(true);
					appendValue(out, field.getName(), field.get(packet));
				} catch (ReflectiveOperationException | RuntimeException exception) {
					appendValue(out, field.getName(), "<" + exception.getClass().getSimpleName() + ">");
				}
			}
		}
	}

	private static void appendValue(StringBuilder out, String name, Object value) {
		String text = String.valueOf(value);
		if (text.length() > MAX_VALUE_LENGTH) {
			text = text.substring(0, MAX_VALUE_LENGTH) + "…(" + text.length() + " chars)";
		}
		out.append("\t\t").append(name).append('=').append(text.replace('\n', ' ')).append('\n');
	}
}
