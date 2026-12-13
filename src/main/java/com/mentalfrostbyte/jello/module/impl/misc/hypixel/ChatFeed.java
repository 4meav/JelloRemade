package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * One set of Fabric chat hooks for the Hypixel modules. Modules add a filter (return false to hide the line) or a
 * listener (sees every shown line); both run on the main thread, and each checks its own module's state. Action bar
 * messages are never passed on.
 */
public final class ChatFeed {
	private static final List<Predicate<Component>> FILTERS = new CopyOnWriteArrayList<>();
	private static final List<Consumer<Component>> LISTENERS = new CopyOnWriteArrayList<>();
	private static boolean installed;

	private ChatFeed() {
	}

	public static synchronized void filter(Predicate<Component> allow) {
		install();
		FILTERS.add(allow);
	}

	public static synchronized void listen(Consumer<Component> listener) {
		install();
		LISTENERS.add(listener);
	}

	private static void install() {
		if (installed) {
			return;
		}
		installed = true;
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, timestamp) -> allow(message));
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || allow(message));
		ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, timestamp) -> shown(message));
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) {
				shown(message);
			}
		});
	}

	private static boolean allow(Component message) {
		for (Predicate<Component> filter : FILTERS) {
			if (!filter.test(message)) {
				return false;
			}
		}
		return true;
	}

	private static void shown(Component message) {
		for (Consumer<Component> listener : LISTENERS) {
			listener.accept(message);
		}
	}
}
