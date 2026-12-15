package com.mentalfrostbyte.jello.studio.ui;

import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * One frame's painter for a Studio screen, in the mockup's own pixels: every coordinate and size is scaled by
 * {@link #s} (design px to UI 6 units) before it reaches the canvas, so text is rasterised at its final size. Also
 * registers what can be clicked, dragged and scrolled, and holds the few widgets Studio needs that the engine does not
 * have yet. Corners, text sizes, shadows and colours follow the style through {@link StudioStyle}.
 */
public final class Ui {
	public enum Weight {
		LIGHT("body"), MEDIUM("bodyMedium"), BOLD("title");

		private final String key;

		Weight(String key) {
			this.key = key;
		}

		Ui6Font font() {
			return Ui6Font.get(this.key);
		}
	}

	public enum Button {
		/** Filled with the accent. */
		PRIMARY,
		/** White with a grey edge, on light screens. */
		OUTLINE,
		/** A soft fill, on dark screens. */
		DARK,
		/** Text only. */
		LINK
	}

	public final Ui6Canvas canvas;
	public final float s;
	private final @Nullable StudioScreen screen;
	private float clipX0 = -1.0E6F;
	private float clipY0 = -1.0E6F;
	private float clipX1 = 1.0E6F;
	private float clipY1 = 1.0E6F;

	Ui(Ui6Canvas canvas, float s, @Nullable StudioScreen screen) {
		this.canvas = canvas;
		this.s = s;
		this.screen = screen;
	}

	/** A painter for the HUD: drawing only, nothing can be registered for input. */
	public static Ui hud(Ui6Canvas canvas, float s) {
		return new Ui(canvas, s, null);
	}

	public static int accent() {
		return Ui6Theme.accent();
	}

	public static int alpha(int color, float a) {
		return Ui6Color.withAlpha(color, a);
	}

	public static int mix(int a, int b, float t) {
		return Ui6Color.lerp(a, b, t);
	}

	// ---- shapes ----

	public void rect(float x, float y, float w, float h, int color) {
		this.canvas.roundRect(x * this.s, y * this.s, w * this.s, h * this.s, 0.0F, color);
	}

	public void round(float x, float y, float w, float h, float r, int color) {
		this.pill(x, y, w, h, StudioStyle.radius(r, w, h), color);
	}

	/** {@link #round} with the radius exactly as given: switches, slider tracks and knobs keep their shape. */
	private void pill(float x, float y, float w, float h, float r, int color) {
		this.canvas.roundRect(x * this.s, y * this.s, w * this.s, h * this.s, r * this.s, color);
	}

	/** A rounded box with a fill (0 for none) and a border drawn inside its edge. */
	public void box(float x, float y, float w, float h, float r, int fill, float border, int borderColor) {
		this.canvas.roundRect(x * this.s, y * this.s, w * this.s, h * this.s, StudioStyle.radius(r, w, h) * this.s, fill,
				border * this.s, borderColor);
	}

	/** The token shadow {@code name} ("card", "popover", "glass" or "knob") under a box. */
	public void shadow(float x, float y, float w, float h, float r, String name) {
		ShadowStyle style = StudioStyle.shadow(name);
		this.canvas.shadow(x * this.s, y * this.s, w * this.s, h * this.s, StudioStyle.radius(r, w, h) * this.s,
				new ShadowStyle(style.dx() * this.s, style.dy() * this.s, style.blur() * this.s, style.spread() * this.s,
						style.color()));
	}

	public void circle(float cx, float cy, float r, int color) {
		this.canvas.circle(cx * this.s, cy * this.s, r * this.s, color);
	}

	public void ring(float cx, float cy, float r, float width, int color) {
		this.canvas.ring(cx * this.s, cy * this.s, r * this.s, width * this.s, color);
	}

	public void line(float x0, float y0, float x1, float y1, float width, int color) {
		this.canvas.line(x0 * this.s, y0 * this.s, x1 * this.s, y1 * this.s, width * this.s, color);
	}

	public void image(@Nullable Ui6Texture texture, float x, float y, float w, float h, float r) {
		this.image(texture, x, y, w, h, r, Ui6Canvas.Fit.COVER, 0xFFFFFFFF);
	}

	public void image(@Nullable Ui6Texture texture, float x, float y, float w, float h, float r, Ui6Canvas.Fit fit, int tint) {
		if (texture == null) {
			this.round(x, y, w, h, r, StudioStyle.darkField());
			return;
		}
		this.canvas.image(texture, x * this.s, y * this.s, w * this.s, h * this.s, StudioStyle.radius(r, w, h) * this.s,
				fit, tint);
	}

	public void icon(Icons icon, float x, float y, float size, int color) {
		int px = Math.round(size * this.s * this.canvas.unit());
		this.canvas.image(icon.texture(px), x * this.s, y * this.s, size * this.s, size * this.s, 0.0F,
				Ui6Canvas.Fit.STRETCH, color);
	}

	/**
	 * A render target (the world frame) in a rectangle, cropped from the middle to the rectangle's shape.
	 */
	public void frame(@Nullable GpuTextureView view, int textureWidth, int textureHeight, float x, float y, float w, float h) {
		if (view == null || this.screen == null) {
			this.rect(x, y, w, h, StudioStyle.darkBack());
			return;
		}
		this.canvas.end();
		float u = 1.0F;
		float v = 1.0F;
		float texture = textureWidth / (float) Math.max(1, textureHeight);
		float box = w / h;
		if (texture > box) {
			u = box / texture;
		} else {
			v = texture / box;
		}
		// Whole physical pixels, so the frame stays sharp.
		float toPixels = Ui6Scale.get() * this.s;
		float gui = 1.0F / (float) Minecraft.getInstance().getWindow().getGuiScale();
		GuiGraphicsExtractor graphics = this.screen.graphics;
		graphics.pose().pushMatrix();
		graphics.pose().scale(gui, gui);
		graphics.blit(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR),
				Math.round(x * toPixels), Math.round(y * toPixels), Math.round((x + w) * toPixels), Math.round((y + h) * toPixels),
				(1.0F - u) / 2.0F, (1.0F + u) / 2.0F, (1.0F + v) / 2.0F, (1.0F - v) / 2.0F);
		graphics.pose().popMatrix();
	}

	// ---- text ----

	private float px(float size) {
		return StudioStyle.textSize(size) * this.s;
	}

	/** Draws a line with its box's top-left at (x, y); returns the width. */
	public float text(String text, float x, float y, float size, int color, Weight weight) {
		return this.canvas.text(weight.font(), text, x * this.s, y * this.s, this.px(size), color) / this.s;
	}

	public float text(String text, float x, float y, float size, int color) {
		return this.text(text, x, y, size, color, Weight.LIGHT);
	}

	/** Text centred vertically on {@code cy}. */
	public float mid(String text, float x, float cy, float size, int color, Weight weight) {
		float h = weight.font().lineHeight(this.px(size)) / this.s;
		return this.text(text, x, cy - h / 2.0F, size, color, weight);
	}

	public float mid(String text, float x, float cy, float size, int color) {
		return this.mid(text, x, cy, size, color, Weight.LIGHT);
	}

	/** Text ending at {@code right}, centred on {@code cy}. */
	public float right(String text, float right, float cy, float size, int color, Weight weight) {
		float w = this.width(text, size, weight);
		this.mid(text, right - w, cy, size, color, weight);
		return w;
	}

	/** Text centred on (cx, cy). */
	public void center(String text, float cx, float cy, float size, int color, Weight weight) {
		this.mid(text, cx - this.width(text, size, weight) / 2.0F, cy, size, color, weight);
	}

	public float width(String text, float size, Weight weight) {
		return weight.font().width(text, this.px(size)) / this.s;
	}

	public float width(String text, float size) {
		return this.width(text, size, Weight.LIGHT);
	}

	public String fit(String text, float size, Weight weight, float max) {
		return weight.font().fit(text, this.px(size), max * this.s);
	}

	/** Words wrapped to {@code max}; returns the height used. */
	public float paragraph(String text, float x, float y, float max, float size, float lineHeight, int color) {
		StringBuilder line = new StringBuilder();
		float at = y;
		for (String word : text.split(" ")) {
			String next = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && this.width(next, size) > max) {
				this.text(line.toString(), x, at, size, color);
				at += lineHeight;
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(next);
			}
		}
		if (!line.isEmpty()) {
			this.text(line.toString(), x, at, size, color);
			at += lineHeight;
		}
		return at - y;
	}

	// ---- clip ----

	/** Draws {@code body} clipped to the rectangle; hit areas are clipped with it. */
	public void clip(float x, float y, float w, float h, Runnable body) {
		float ox0 = this.clipX0;
		float oy0 = this.clipY0;
		float ox1 = this.clipX1;
		float oy1 = this.clipY1;
		this.clipX0 = Math.max(ox0, x);
		this.clipY0 = Math.max(oy0, y);
		this.clipX1 = Math.min(ox1, x + w);
		this.clipY1 = Math.min(oy1, y + h);
		this.canvas.push();
		this.canvas.clip(x * this.s, y * this.s, w * this.s, h * this.s);
		try {
			body.run();
		} finally {
			this.canvas.pop();
			this.clipX0 = ox0;
			this.clipY0 = oy0;
			this.clipX1 = ox1;
			this.clipY1 = oy1;
		}
	}

	// ---- interaction ----

	private StudioScreen.@Nullable Region region(Object id, float x, float y, float w, float h) {
		float x0 = Math.max(x, this.clipX0);
		float y0 = Math.max(y, this.clipY0);
		float x1 = Math.min(x + w, this.clipX1);
		float y1 = Math.min(y + h, this.clipY1);
		if (this.screen == null || x1 <= x0 || y1 <= y0) {
			return null;
		}
		return this.screen.region(id, x0, y0, x1 - x0, y1 - y0);
	}

	public boolean hovered(Object id) {
		return this.screen != null && this.screen.hovered(id);
	}

	public float pointerX() {
		return this.screen == null ? -1.0F : this.screen.mx;
	}

	public float pointerY() {
		return this.screen == null ? -1.0F : this.screen.my;
	}

	public void click(Object id, float x, float y, float w, float h, Runnable action) {
		StudioScreen.Region r = this.region(id, x, y, w, h);
		if (r != null) {
			r.click = action;
		}
	}

	/** Press, move and release, in design px; the handler is the one registered at the press. */
	public void drag(Object id, float x, float y, float w, float h, StudioScreen.Drag handler) {
		StudioScreen.Region r = this.region(id, x, y, w, h);
		if (r != null) {
			r.drag = handler;
		}
	}

	public void scroll(Object id, float x, float y, float w, float h, StudioScreen.Scroll handler) {
		StudioScreen.Region r = this.region(id, x, y, w, h);
		if (r != null) {
			r.scroll = handler;
		}
	}

	/** Swallows clicks, drags and scrolling over an area (a menu or a dialog over other controls). */
	public void block(Object id, float x, float y, float w, float h) {
		StudioScreen.Region r = this.region(id, x, y, w, h);
		if (r != null) {
			r.click = () -> {
			};
			r.scroll = d -> {
			};
		}
	}

	// ---- widgets ----

	/** A pill button. Returns its width. */
	public float button(Object id, String label, float x, float y, float w, float h, Button kind, Runnable action) {
		boolean hover = this.hovered(id);
		float size = h >= 36.0F ? 14.0F : 13.0F;
		switch (kind) {
			case PRIMARY -> {
				this.round(x, y, w, h, h / 2.0F, hover ? Ui6Theme.accentHover() : accent());
				this.center(label, x + w / 2.0F, y + h / 2.0F, size, StudioStyle.onAccent(), Weight.MEDIUM);
			}
			case OUTLINE -> {
				this.box(x, y, w, h, h / 2.0F, hover ? StudioStyle.panel() : StudioStyle.surface(), 1.0F, StudioStyle.track());
				this.center(label, x + w / 2.0F, y + h / 2.0F, size, StudioStyle.ink(), Weight.MEDIUM);
			}
			case DARK -> {
				int onDark = StudioStyle.onDark();
				this.box(x, y, w, h, Math.min(10.0F, h / 2.0F), alpha(onDark, hover ? 0.16F : 0.08F), 1.0F, alpha(onDark, 0.14F));
				this.center(label, x + w / 2.0F, y + h / 2.0F, size, onDark, Weight.MEDIUM);
			}
			case LINK -> this.center(label, x + w / 2.0F, y + h / 2.0F, size, hover ? mix(StudioStyle.link(), StudioStyle.ink(), 0.3F) : StudioStyle.link(), Weight.MEDIUM);
		}
		this.click(id, x, y, w, h, action);
		return w;
	}

	/** The 38 by 22 switch. */
	public void toggle(Object id, float x, float y, boolean on, Runnable action) {
		float t = this.screen == null ? on ? 1.0F : 0.0F : this.screen.ease(id, on ? 1.0F : 0.0F);
		this.pill(x, y, 38.0F, 22.0F, 11.0F, mix(StudioStyle.track(), accent(), t));
		float knob = x + 2.0F + 16.0F * t;
		this.shadow(knob, y + 2.0F, 18.0F, 18.0F, 9.0F, "knob");
		this.circle(knob + 9.0F, y + 11.0F, 9.0F, StudioStyle.knob());
		this.click(id, x - 4.0F, y - 4.0F, 46.0F, 30.0F, action);
	}

	/** A horizontal slider from 0 to 1 with a 4 px track. */
	public void slider(Object id, float x, float cy, float w, float value, boolean dark, Consumer<Float> change) {
		float v = Math.max(0.0F, Math.min(1.0F, value));
		this.round(x, cy - 2.0F, w, 4.0F, 2.0F, dark ? alpha(StudioStyle.onDark(), 0.16F) : StudioStyle.track());
		this.round(x, cy - 2.0F, w * v, 4.0F, 2.0F, accent());
		float knob = x + w * v;
		this.shadow(knob - 9.0F, cy - 9.0F, 18.0F, 18.0F, 9.0F, "knob");
		this.circle(knob, cy, 9.0F, accent());
		this.circle(knob, cy, 7.0F, StudioStyle.knob());
		this.drag(id, x - 9.0F, cy - 11.0F, w + 18.0F, 22.0F, new StudioScreen.Drag() {
			@Override
			public void move(float px, float py) {
				change.accept(Math.max(0.0F, Math.min(1.0F, (px - x) / w)));
			}
		});
	}

	/** A segmented pill control; returns its width. {@code x} is the left edge. */
	public float segmented(Object id, float x, float y, String[] labels, int selected, boolean dark, IntConsumer select) {
		float total = 4.0F;
		float[] widths = new float[labels.length];
		for (int i = 0; i < labels.length; i++) {
			widths[i] = this.width(labels[i], 13.0F, Weight.MEDIUM) + 22.0F;
			total += widths[i];
		}
		float corner = Math.min(14.0F, Ui6Tokens.number("radius.segmented", 9999.0F));
		int faintFill = alpha(StudioStyle.onDark(), 0.08F);
		this.pill(x, y, total, 28.0F, corner, dark ? faintFill : StudioStyle.panel());
		float at = x + 2.0F;
		for (int i = 0; i < labels.length; i++) {
			Object key = id + "#" + i;
			boolean on = i == selected;
			if (on) {
				this.pill(at, y + 2.0F, widths[i], 24.0F, Math.min(12.0F, corner), accent());
			} else if (this.hovered(key)) {
				this.pill(at, y + 2.0F, widths[i], 24.0F, Math.min(12.0F, corner), dark ? faintFill : StudioStyle.track());
			}
			int ink = on ? StudioStyle.onAccent() : dark ? StudioStyle.onDark() : StudioStyle.ink();
			this.center(labels[i], at + widths[i] / 2.0F, y + 14.0F, 13.0F, ink, on ? Weight.MEDIUM : Weight.LIGHT);
			int index = i;
			this.click(key, at, y, widths[i], 28.0F, () -> select.accept(index));
			at += widths[i];
		}
		return total;
	}

	/** Width a {@link #segmented} control would have (for right alignment). */
	public float segmentedWidth(String[] labels) {
		float total = 4.0F;
		for (String label : labels) {
			total += this.width(label, 13.0F, Weight.MEDIUM) + 22.0F;
		}
		return total;
	}

	/** A filter chip; returns its width. */
	public float chip(Object id, float x, float y, String label, boolean selected, Runnable action) {
		float w = this.width(label, 13.0F, Weight.LIGHT) + 26.0F;
		boolean hover = this.hovered(id);
		if (selected) {
			this.pill(x, y, w, 30.0F, Math.min(15.0F, Ui6Tokens.number("radius.chip", 9999.0F)), accent());
		} else {
			this.box(x, y, w, 30.0F, 15.0F, hover ? StudioStyle.panel() : StudioStyle.surface(), 1.0F, StudioStyle.track());
		}
		this.center(label, x + w / 2.0F, y + 15.0F, 13.0F, selected ? StudioStyle.onAccent() : StudioStyle.ink(),
				selected ? Weight.MEDIUM : Weight.LIGHT);
		this.click(id, x, y, w, 30.0F, action);
		return w;
	}

	/** A keyboard key, as in the boards; returns its width. */
	public float keycap(float x, float y, String label) {
		float w = Math.max(24.0F, this.width(label, 14.0F, Weight.MEDIUM) + 20.0F);
		this.round(x, y, w, 28.0F, 6.0F, StudioStyle.track());
		this.round(x + 1.0F, y + 1.0F, w - 2.0F, 25.0F, 5.0F, StudioStyle.surface());
		this.center(label, x + w / 2.0F, y + 13.5F, 14.0F, StudioStyle.ink(), Weight.MEDIUM);
		return w;
	}

	/**
	 * A one-line text field. It keeps its own text while focused and hands it over on Enter or when it loses focus.
	 *
	 * @param live also hand over every change (search boxes)
	 */
	public void field(Object id, float x, float y, float w, float h, String value, String placeholder, boolean dark,
					  boolean live, Consumer<String> commit) {
		StudioScreen.Field focused = this.screen == null ? null : this.screen.field(id);
		int onDark = StudioStyle.onDark();
		this.box(x, y, w, h, 8.0F, dark ? alpha(onDark, 0.07F) : StudioStyle.surface(), 1.0F,
				focused != null ? accent() : dark ? alpha(onDark, 0.14F) : StudioStyle.track());
		this.bareField(id, x, y, w, h, value, placeholder, dark, live, commit);
	}

	/** {@link #field} without its box, for a field inside something drawn by the screen. */
	public void bareField(Object id, float x, float y, float w, float h, String value, String placeholder, boolean dark,
						  boolean live, Consumer<String> commit) {
		StudioScreen.Field focused = this.screen == null ? null : this.screen.field(id);
		int ink = dark ? StudioStyle.onDark() : StudioStyle.ink();
		String shown = focused != null ? focused.text.toString() : value;
		this.clip(x + 8.0F, y, w - 16.0F, h, () -> {
			if (shown.isEmpty() && focused == null) {
				this.mid(placeholder, x + 10.0F, y + h / 2.0F, 13.0F,
						dark ? alpha(StudioStyle.onDark(), 0.5F) : StudioStyle.faint());
				return;
			}
			float before = focused == null ? 0.0F : this.width(shown.substring(0, focused.cursor), 13.0F);
			float shift = Math.max(0.0F, before - (w - 22.0F));
			this.mid(shown, x + 10.0F - shift, y + h / 2.0F, 13.0F, ink);
			if (focused != null && System.currentTimeMillis() % 1000L < 550L) {
				this.rect(x + 10.0F - shift + before, y + 6.0F, 1.2F, h - 12.0F, ink);
			}
		});
		this.click(id, x, y, w, h, () -> {
			if (this.screen != null) {
				this.screen.focus(id, value, live, commit);
			}
		});
	}

	/** A grey tag over a picture or card. Returns its width. */
	public float badge(float x, float y, String label, int fill, int ink) {
		float w = this.width(label, 11.0F, Weight.MEDIUM) + 14.0F;
		this.round(x, y, w, 20.0F, 10.0F, fill);
		this.center(label, x + w / 2.0F, y + 10.0F, 11.0F, ink, Weight.MEDIUM);
		return w;
	}
}
