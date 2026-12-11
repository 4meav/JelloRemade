package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Stub (module): name, category, description and settings from upstream; behaviour is lane M7's.
 * Upstream: module.impl.misc.PacketDumper.
 */
@InDevelopment
public class PacketDumper extends Module {
	public PacketDumper() {
		super(ModuleCategory.MISC, "Packet dumper", "Dumps packets sent to and fro from the client and server");
	}
}
