package com.mentalfrostbyte.jello.hud;

/**
 * A movable HUD element (C8). Lanes register their elements with {@link HudRegistry}; lane M6's HUD editor lays them
 * out and draws them from {@code EventRender2D}, translated to the element's position, with Sigma's render
 * utilities.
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

	/** Width and height in GUI-scaled pixels. */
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
}
