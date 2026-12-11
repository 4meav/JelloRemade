package com.mentalfrostbyte.jello.hud;

/**
 * One movable thing on the in-game HUD (C8). Lanes register their own elements with {@link HudRegistry#register};
 * lane M6 draws them in the Sigma HUD pass and lets the user move them in the HUD editor.
 * <p>
 * <b>Units.</b> Everything is in Sigma units (1.16 window pixels, independent of the vanilla GUI scale), the same
 * units {@code RenderUtil} and {@code EventRender2DOffset} use.
 * <p>
 * <b>Drawing.</b> {@link #render} runs on the render thread inside an active HUD {@code SigmaFrame}, after
 * {@code EventRender2DOffset} and before notifications, with the matrix translated so (0, 0) is the element's top-left
 * corner. Draw only through the compat layer ({@code RenderUtil}, {@code GL11} from {@code compat.gl}, Slick fonts). It
 * is not called while the vanilla HUD is hidden (F1), nor, if {@link #hideInDebug()} is true, while the debug screen
 * is open.
 * <p>
 * <b>Layout.</b> The registry owns the position: {@link #defaultAnchor()} and the default offsets are used until the
 * user moves the element; the user's anchor, offset, layer and visibility are saved in {@code sigma5/hud.json}.
 */
public interface SigmaHudElement {
	/**
	 * Stable, unique key used in the saved layout, for example {@code "pathing.status"}. Never change it once
	 * shipped, or users lose their layout for this element.
	 */
	String id();

	/** Name shown in the HUD editor. */
	default String displayName() {
		return this.id();
	}

	/** Anchor used until the user moves the element. */
	HudAnchor defaultAnchor();

	/** Horizontal distance from the default anchor, inward, in Sigma units. */
	default int defaultOffsetX() {
		return 10;
	}

	/** Vertical distance from the default anchor, inward, in Sigma units. */
	default int defaultOffsetY() {
		return 10;
	}

	/**
	 * Current width in Sigma units. Called every frame before {@link #render}, so it may change (a list that grows);
	 * the editor uses it for hit-testing, snapping and keeping the element on screen.
	 */
	int width();

	/** Current height in Sigma units; see {@link #width()}. */
	int height();

	/**
	 * Whether the element has something to show right now: its module is enabled, a path is running, and so on.
	 * Inactive elements are not drawn in game; the editor shows them with {@link #renderPreview}.
	 */
	default boolean isActive() {
		return true;
	}

	/** Draws the element with its top-left corner at (0, 0). See the class comment for the context. */
	void render(float partialTicks);

	/**
	 * Drawn by the HUD editor instead of {@link #render} when the element is inactive, so the user can still place
	 * it. The default draws the real element.
	 */
	default void renderPreview(float partialTicks) {
		this.render(partialTicks);
	}

	/** Layer until the user reorders: higher draws later (on top). Ties keep registration order. */
	default int defaultLayer() {
		return 0;
	}

	/** Most 1.16 HUD modules hid themselves while F3 was open. */
	default boolean hideInDebug() {
		return true;
	}
}
