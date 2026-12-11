package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;

/**
 * FakeForge, under its 1.16 name (parity; configs saved as "ServerSpoof" load through that legacy name, CR-1):
 * spoofs the client brand the server sees.
 * <p>Hook: {@code mixin.misc.ClientHandshakePacketListenerImplMixin} rewrites the {@code BrandPayload} sent at the
 * start of the configuration phase. A server only sees a brand when it (re)connects, so a change applies on the next
 * join.
 * <p>P2 extensions (Meteor parity): refuse server resource packs, hide Fabric channel registration.
 */
public class FakeForge extends Module {
	public FakeForge() {
		super(ModuleCategory.MISC, "FakeForge", "Fakes client mod type on connection");
		this.addLegacyName("ServerSpoof");
		this.registerSetting(new InputSetting("Client Brand", "Client brand to set", "fml,forge"));
	}

	/** The brand to send: the setting while enabled (blank falls back to vanilla's), else {@code original}. */
	public static String getBrand(String original) {
		FakeForge module = Client.getInstance().getModule(FakeForge.class);
		if (module == null || !module.isEnabled()) {
			return original;
		}
		String brand = module.getStringSettingValueByName("Client Brand");
		return brand == null || brand.isBlank() ? original : brand.trim();
	}
}
