package com.mentalfrostbyte.jello.hud;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Every {@link SigmaHudElement}, in registration order (C8). Client thread only. */
public final class HudRegistry {
	private static final Map<String, SigmaHudElement> ELEMENTS = new LinkedHashMap<>();

	private HudRegistry() {
	}

	/**
	 * Adds an element. An element with the same id is replaced in place, keeping its slot in the order: modules
	 * re-register theirs when {@code ModuleRegistry} rebuilds them on a client-mode switch. CR-M6-1.
	 */
	public static void register(SigmaHudElement element) {
		ELEMENTS.put(element.id(), element);
	}

	public static void unregister(String id) {
		ELEMENTS.remove(id);
	}

	public static SigmaHudElement get(String id) {
		return ELEMENTS.get(id);
	}

	/** Unmodifiable snapshot. */
	public static List<SigmaHudElement> all() {
		return Collections.unmodifiableList(new ArrayList<>(ELEMENTS.values()));
	}
}
