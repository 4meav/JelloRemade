package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.PacketDumper.
 * <p>Renamed from "Packet dumper" (research 07 §B); the legacy name keeps old configs and keybinds loading.
 */
@InDevelopment
public class PacketDumper extends Module {
	public PacketDumper() {
		super(ModuleCategory.MISC, "PacketLogger", "Dumps packets sent to and fro from the client and server");
		this.addLegacyName("Packet dumper");
	}
}
