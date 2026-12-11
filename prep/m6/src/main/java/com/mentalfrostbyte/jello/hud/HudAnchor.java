package com.mentalfrostbyte.jello.hud;

/**
 * Where a HUD element is pinned on the screen (C8). The element's offset is measured inward from this point, so an
 * element anchored {@code TOP_RIGHT} with offset (10, 10) has its top-right corner 10 units from the top-right of the
 * window, and keeps that distance when the window is resized.
 */
public enum HudAnchor {
	TOP_LEFT(0, 0),
	TOP_CENTER(1, 0),
	TOP_RIGHT(2, 0),
	CENTER_LEFT(0, 1),
	CENTER(1, 1),
	CENTER_RIGHT(2, 1),
	BOTTOM_LEFT(0, 2),
	BOTTOM_CENTER(1, 2),
	BOTTOM_RIGHT(2, 2);

	/** 0 = left, 1 = centre, 2 = right. */
	public final int column;
	/** 0 = top, 1 = middle, 2 = bottom. */
	public final int row;

	HudAnchor(int column, int row) {
		this.column = column;
		this.row = row;
	}

	/**
	 * Left edge of an element of width {@code elementWidth} anchored here with horizontal offset {@code offsetX}
	 * (inward; ignored for the centre column, where it shifts right), in a window {@code screenWidth} wide.
	 */
	public int resolveX(int screenWidth, int elementWidth, int offsetX) {
		return switch (this.column) {
			case 0 -> offsetX;
			case 1 -> (screenWidth - elementWidth) / 2 + offsetX;
			default -> screenWidth - elementWidth - offsetX;
		};
	}

	/** Top edge; same rules as {@link #resolveX} on the vertical axis. */
	public int resolveY(int screenHeight, int elementHeight, int offsetY) {
		return switch (this.row) {
			case 0 -> offsetY;
			case 1 -> (screenHeight - elementHeight) / 2 + offsetY;
			default -> screenHeight - elementHeight - offsetY;
		};
	}

	/** The anchor whose region (window split in thirds) contains the point; used when the editor drops an element. */
	public static HudAnchor nearest(int x, int y, int screenWidth, int screenHeight) {
		int column = Math.min(2, Math.max(0, x * 3 / Math.max(1, screenWidth)));
		int row = Math.min(2, Math.max(0, y * 3 / Math.max(1, screenHeight)));
		for (HudAnchor anchor : values()) {
			if (anchor.column == column && anchor.row == row) {
				return anchor;
			}
		}
		return TOP_LEFT;
	}
}
