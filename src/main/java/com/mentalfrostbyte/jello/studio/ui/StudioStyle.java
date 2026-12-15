package com.mentalfrostbyte.jello.studio.ui;

import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;

/**
 * Every colour, radius, text size, shadow and glass Studio draws with, read from the UI 6 tokens while drawing, so the
 * style switch restyles Studio live. The second argument of a lookup is the mockups' value, used only where the token
 * set has none; this file is the one place those live. Rendered video and the titles a player designs are content, not
 * style, and keep their own colours.
 */
public final class StudioStyle {
	private StudioStyle() {
	}

	private static int color(String path, int fallback) {
		return Ui6Tokens.color(path, fallback);
	}

	// ---- light screens: library, settings, export ----

	public static int surface() {
		return color("palette.light.surface", 0xFFFFFFFF);
	}

	public static int panel() {
		return color("palette.light.panel", 0xFFF4F5F7);
	}

	public static int field() {
		return color("palette.light.field", 0xFFECEDF0);
	}

	public static int track() {
		return color("palette.light.track", 0xFFD9DDE4);
	}

	public static int ink() {
		return color("palette.light.ink", 0xFF1D1D1F);
	}

	public static int muted() {
		return color("palette.light.muted", 0xFF6B6B72);
	}

	public static int faint() {
		return color("palette.light.faint", 0xFF8A8A92);
	}

	public static int danger() {
		return color("palette.light.danger", 0xFFC0362C);
	}

	public static int link() {
		return Ui6Theme.accentPressed();
	}

	// ---- dark screens: editor, camera path, planes, instant replay ----

	public static int darkBack() {
		return color("palette.dark.panel", 0xFF111720);
	}

	public static int darkPanel() {
		return color("palette.dark.surface", 0xFF171F2A);
	}

	public static int darkField() {
		return color("palette.dark.field", 0xFF1F2936);
	}

	public static int darkRaised() {
		return color("palette.dark.raised", 0xFF2F3D50);
	}

	public static int darkTrack() {
		return color("palette.dark.track", 0xFF273142);
	}

	public static int darkSelected() {
		return color("palette.dark.selected", 0xFF27374D);
	}

	public static int darkEdge() {
		return color("palette.dark.divider", 0x14FFFFFF);
	}

	public static int darkInk() {
		return color("palette.dark.ink", 0xFFE8EEF5);
	}

	public static int darkMuted() {
		return color("palette.dark.muted", 0xFF9AA7B8);
	}

	public static int darkFaint() {
		return color("palette.dark.faint", 0xFF8593A5);
	}

	// ---- over pictures, the blurred world and accent fills ----

	public static int onDark() {
		return color("color.onDark", 0xFFFFFFFF);
	}

	public static int onAccent() {
		return Ui6Theme.onAccent();
	}

	/** The dark ink the boards put on accent buttons of the dark screens. */
	public static int darkInkOnAccent() {
		return color("color.studio.inkOnAccent", 0xFF04111F);
	}

	public static int knob() {
		return color("color.knob", 0xFFFFFFFF);
	}

	/** The dark tag over a picture (a duration, a format), at the given opacity. */
	public static int tag(float alpha) {
		return Ui6Color.withAlpha(color("color.tooltip", 0xFF0B0F14), alpha);
	}

	public static int tagInk() {
		return color("color.tooltipInk", 0xFFFFFFFF);
	}

	/** A darkening wash over the world, the video or a screen behind a dialog. */
	public static int shade(float alpha) {
		return Ui6Color.withAlpha(color("color.scrim", 0xFF000000), alpha);
	}

	public static int success() {
		return color("color.success", 0xFF2EC48D);
	}

	/** Warning text on a light card: the amber is pulled toward the ink so it stays readable. */
	public static int warning() {
		return Ui6Color.lerp(color("color.warning", 0xFFF5A524), ink(), 0.3F);
	}

	// ---- what a track or a keyframe is ----

	public static int camera() {
		return color("color.studio.camera", 0xFFF5B14A);
	}

	public static int focus() {
		return color("color.studio.focus", 0xFFFF9DBB);
	}

	public static int titles() {
		return color("color.studio.title", 0xFFA69BFF);
	}

	public static int planes() {
		return color("color.studio.plane", 0xFF4FD1C5);
	}

	public static int path() {
		return color("color.studio.path", 0xFF6EE7A8);
	}

	public static int music() {
		return color("color.studio.music", 0xFFE7D3AE);
	}

	// ---- shape and type ----

	/**
	 * The corner radius for a box of {@code w} by {@code h} that the boards draw with {@code design} corners: its role
	 * by size, scaled by how the style's radius for that role differs from the boards'. Tracks, bars and circles stay.
	 */
	static float radius(float design, float w, float h) {
		float half = Math.min(w, h) / 2.0F;
		if (design <= 0.0F || Math.min(w, h) <= 8.0F || w == h && design >= half) {
			return design;
		}
		if (design >= half) {
			return Math.min(half, Ui6Tokens.number(h < 28.0F ? "radius.badge" : "radius.button", 9999.0F));
		}
		if (design <= 6.0F) {
			return corner("keycap", design, 5.0F);
		}
		if (design <= 11.0F) {
			return corner("control", design, 10.0F);
		}
		return design <= 18.0F ? corner("card", design, 14.0F) : corner("surface", design, 16.0F);
	}

	private static float corner(String role, float design, float boards) {
		return design * Ui6Tokens.number("radius." + role, boards) / boards;
	}

	/** A text size of the boards, scaled by how the style's type role nearest to it differs from the boards'. */
	static float textSize(float design) {
		if (design <= 10.0F) {
			return type("micro", design, 10.0F);
		}
		if (design < 12.0F) {
			return type("small", design, 11.0F);
		}
		if (design < 14.0F) {
			return type("control", design, 12.5F);
		}
		if (design <= 16.0F) {
			return type("body", design, 14.0F);
		}
		if (design < 21.0F) {
			return type("bodyLarge", design, 18.0F);
		}
		if (design < 27.0F) {
			return type("title", design, 22.0F);
		}
		return design < 36.0F ? type("headline", design, 28.0F) : type("display", design, 40.0F);
	}

	private static float type(String role, float design, float boards) {
		return design * Ui6Tokens.number("type." + role + ".size", boards) / boards;
	}

	/** A token shadow: "card", "popover", "glass" or "knob". */
	static ShadowStyle shadow(String name) {
		if (!"knob".equals(name)) {
			return Ui6Tokens.shadow(name);
		}
		String p = "shadow.knob.";
		return new ShadowStyle(Ui6Tokens.number(p + "dx", 0.0F), Ui6Tokens.number(p + "dy", 1.0F),
				Ui6Tokens.number(p + "blur", 3.0F), Ui6Tokens.number(p + "spread", 0.0F), color(p + "color", 0x4D000000));
	}

	/** The blur behind the light screens when a world is showing. */
	public static GlassStyle scrim() {
		String p = "glass.scrim.";
		return new GlassStyle(color(p + "tint", 0xFF000000), Ui6Tokens.number(p + "tintStrength", 0.45F),
				Ui6Tokens.number(p + "saturation", 1.1F), 0.0F, 0.0F, null);
	}
}
