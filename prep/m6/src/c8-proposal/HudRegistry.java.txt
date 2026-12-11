package com.mentalfrostbyte.jello.hud;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The HUD elements known to Sigma (C8). Register from client init or module construction; registration is
 * thread-safe and may happen at any time (elements added later show up on the next frame).
 * <p>
 * Lane M6 owns the layout (saved positions, layers, visibility), the drawing pass and the editor; other lanes only
 * {@link #register} and {@link #unregister}.
 */
public final class HudRegistry {
	private static final List<SigmaHudElement> ELEMENTS = new CopyOnWriteArrayList<>();

	private HudRegistry() {
	}

	/**
	 * Adds an element. Registering a second element with an id already in use replaces the first (same layout).
	 *
	 * @throws IllegalArgumentException if the id is null or blank
	 */
	public static void register(SigmaHudElement element) {
		String id = element.id();
		if (id == null || id.isBlank()) {
			throw new IllegalArgumentException("HUD element id must not be blank: " + element);
		}
		ELEMENTS.removeIf(existing -> existing.id().equals(id));
		ELEMENTS.add(element);
	}

	/** Removes the element with this id, if any. Its saved layout is kept. */
	public static void unregister(String id) {
		ELEMENTS.removeIf(existing -> existing.id().equals(id));
	}

	/** All elements, in registration order. Read-only snapshot view. */
	public static List<SigmaHudElement> getElements() {
		return Collections.unmodifiableList(ELEMENTS);
	}

	public static Optional<SigmaHudElement> get(String id) {
		for (SigmaHudElement element : ELEMENTS) {
			if (element.id().equals(id)) {
				return Optional.of(element);
			}
		}
		return Optional.empty();
	}
}
