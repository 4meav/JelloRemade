package com.mentalfrostbyte.jello.testutil;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.util.client.ClientMode;

import java.lang.reflect.Field;
import java.util.List;

/**
 * A client with these modules and no game, to join and leave servers by their rules ({@link ServerLocks}). The rules count
 * as fresh however old they are, so a ban stays a ban. Close it to put everything back.
 */
public final class TestServer implements AutoCloseable {
	private final ClientMode mode = Client.getInstance().clientMode;
	private final ModuleManager manager = Client.getInstance().moduleManager;
	private final int staleDays;

	public TestServer(ClientMode mode, Module... modules) throws ReflectiveOperationException {
		MinecraftBootstrap.init();
		ModuleManager with = new ModuleManager();
		Field list = ModuleManager.class.getDeclaredField("modules");
		list.setAccessible(true);
		@SuppressWarnings("unchecked")
		List<Module> own = (List<Module>) list.get(with);
		own.addAll(List.of(modules));
		Client.getInstance().clientMode = mode;
		Client.getInstance().moduleManager = with;
		this.staleDays = staleDays().getInt(ServerRules.book());
		staleDays().setInt(ServerRules.book(), 100_000);
	}

	private static Field staleDays() throws ReflectiveOperationException {
		Field days = ServerRules.Book.class.getDeclaredField("staleDays");
		days.setAccessible(true);
		return days;
	}

	public void join(String address) {
		ServerLocks.devJoin(address);
	}

	public void leave() {
		ServerLocks.devJoin(null);
	}

	@Override
	public void close() throws ReflectiveOperationException {
		this.leave();
		staleDays().setInt(ServerRules.book(), this.staleDays);
		Client.getInstance().clientMode = this.mode;
		Client.getInstance().moduleManager = this.manager;
	}
}
