package com.mentalfrostbyte.jello.hud;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** Every {@link SigmaHudElement}, in registration order (C8). Client thread only. */
public final class HudRegistry {
	private static final Map<String, SigmaHudElement> ELEMENTS = new LinkedHashMap<>();
	/** Ids registered while the current module list was built ({@link #buildModules}): the module elements. */
	private static final Set<String> MODULE_IDS = new LinkedHashSet<>();
	/** Ids registered by the module list being built now; null outside {@link #buildModules}. */
	private static Set<String> building;

	private HudRegistry() {
	}

	/**
	 * Adds an element. An element with the same id is replaced in place, keeping its slot in the order: modules
	 * re-register theirs when {@code ModuleRegistry} rebuilds them on a client-mode switch. CR-M6-1.
	 */
	public static void register(SigmaHudElement element) {
		SigmaHudElement previous = ELEMENTS.put(element.id(), element);
		if (previous != null && previous != element) {
			HudColumn.forget(previous);
		}
		if (building != null) {
			building.add(element.id());
		}
	}

	public static void unregister(String id) {
		SigmaHudElement removed = ELEMENTS.remove(id);
		if (removed != null) {
			HudColumn.forget(removed);
		}
		MODULE_IDS.remove(id);
		if (building != null) {
			building.remove(id);
		}
	}

	/**
	 * Builds a client mode's module list with {@code build} ({@code ModuleRegistry.create}). Module constructors register
	 * their elements meanwhile; those become the module elements. Module elements of the previous list that this list
	 * did not register again are removed, so a mode switch leaves no element of a module the new mode lacks (Jello's
	 * Kill Feed card after a switch to Jello Legit). Elements registered outside a build (the watermark, pathing, party,
	 * plugins) are left alone. When {@code build} throws, nothing is removed.
	 */
	public static <T> T buildModules(Supplier<T> build) {
		Set<String> outer = building;
		Set<String> built = new LinkedHashSet<>();
		building = built;
		boolean finished = false;
		try {
			T result = build.get();
			finished = true;
			return result;
		} finally {
			building = outer;
			if (finished) {
				for (String id : MODULE_IDS) {
					if (!built.contains(id)) {
						SigmaHudElement removed = ELEMENTS.remove(id);
						if (removed != null) {
							HudColumn.forget(removed);
						}
					}
				}
				MODULE_IDS.clear();
			}
			MODULE_IDS.addAll(built);
			if (outer != null) {
				outer.addAll(built);
			}
		}
	}

	public static SigmaHudElement get(String id) {
		return ELEMENTS.get(id);
	}

	/** Unmodifiable snapshot. */
	public static List<SigmaHudElement> all() {
		return Collections.unmodifiableList(new ArrayList<>(ELEMENTS.values()));
	}
}
