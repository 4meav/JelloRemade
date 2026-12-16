package com.mentalfrostbyte.jello.hud;

/**
 * A movable HUD element (C8). Lanes register their elements with {@link HudRegistry}. Lane M6's HUD pass (the
 * {@code sigma:hud} Fabric HUD element) draws them after {@code EventRender2DOffset}, in layer order, translated to
 * the element's position, with Sigma's render utilities. The HUD editor moves, hides and re-layers them.
 *
 * <p>All sizes and offsets are Sigma units: window pixels ({@code SigmaFrame.getWindowWidth/Height}), whatever the
 * GUI scale.
 */
public interface SigmaHudElement {
	/** Where an element sits until the user moves it. */
	enum Anchor {
		TOP_LEFT,
		TOP_CENTER,
		TOP_RIGHT,
		MIDDLE_LEFT,
		CENTER,
		MIDDLE_RIGHT,
		BOTTOM_LEFT,
		BOTTOM_CENTER,
		BOTTOM_RIGHT
	}

	/** Width and height in Sigma units (window pixels). */
	record Size(int width, int height) {
	}

	/** Stable id, saved in the layout config, e.g. {@code "pathing.progress"}. */
	String id();

	Anchor defaultAnchor();

	/** The current size; may change from frame to frame. */
	Size size();

	/** Draws at the origin of the current transform, within {@link #size()}. */
	void render(float partialTicks);

	/** False hides the element, e.g. while its module is disabled. */
	default boolean isVisible() {
		return true;
	}

	/** Label in the HUD editor. CR-M6-1. */
	default String displayName() {
		return this.id();
	}

	/** Inward distance from the default anchor's edges until the user moves the element. CR-M6-1. */
	default int defaultOffsetX() {
		return 10;
	}

	default int defaultOffsetY() {
		return 10;
	}

	/** False starts the element hidden until the user shows it in the HUD editor. CR-M6-5. */
	default boolean defaultShown() {
		return true;
	}

	/** Draw order until the user changes it; higher draws later (on top). CR-M6-1. */
	default int defaultLayer() {
		return 0;
	}

	/** Drawn by the HUD editor while the element is hidden, at the same origin as {@link #render}. CR-M6-1. */
	default void renderPreview(float partialTicks) {
		this.render(partialTicks);
	}

	/** Opens the element's own options card (right-click in the HUD editor); false when it has none. */
	default boolean openOptions() {
		return false;
	}

	/** True hides the element while the F3 debug overlay is open. CR-M6-1. */
	default boolean hideInDebug() {
		return false;
	}
}
