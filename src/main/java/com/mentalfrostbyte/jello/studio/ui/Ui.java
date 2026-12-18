package com.mentalfrostbyte.jello.studio.ui;

import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Dialog;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6MenuItem;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Timeline;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.IntConsumer;

/**
 * One frame's painter for a Studio screen, in the mockup's own pixels. On a screen the canvas already draws in those
 * pixels ({@link #s} is 1); on the HUD every coordinate is scaled by {@code s}. Controls are the UI 6 widget kit's, so
 * they look and behave like the rest of the client; this class places them and makes them share the pointer with the
 * areas Studio handles itself. Corners, text sizes, shadows and colours of what Studio draws follow the style through
 * {@link StudioStyle}.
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
	/** Set while a dialog is on its way out: it is drawn, but nothing in it reacts. */
	private boolean inert;
	/** The value a slider last handed over while held, so one position is handed over once. */
	private static final Map<Object, Float> SENT = new HashMap<>();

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
		float toPixels = this.canvas.unit() * this.s;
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
		float h = this.canvas.lineHeight(weight.font(), this.px(size)) / this.s;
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
		return this.canvas.textWidth(weight.font(), text, this.px(size)) / this.s;
	}

	public float width(String text, float size) {
		return this.width(text, size, Weight.LIGHT);
	}

	public String fit(String text, float size, Weight weight, float max) {
		return this.canvas.fit(weight.font(), text, this.px(size), max * this.s);
	}

	/** Words wrapped to {@code max}; returns the height used. */
	public float paragraph(String text, float x, float y, float max, float size, float lineHeight, int color) {
		StringBuilder line = new StringBuilder();
		float at = y;
		for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
			String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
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
		if (this.screen != null) {
			this.screen.kit.input.pushClip(x, y, w, h);
		}
		try {
			body.run();
		} finally {
			if (this.screen != null) {
				this.screen.kit.input.popClip();
			}
			this.canvas.pop();
			this.clipX0 = ox0;
			this.clipY0 = oy0;
			this.clipX1 = ox1;
			this.clipY1 = oy1;
		}
	}

	// ---- interaction ----

	private StudioScreen.@Nullable Region region(Object id, float x, float y, float w, float h) {
		return this.area(id, x, y, w, h, true);
	}

	private StudioScreen.@Nullable Region area(Object id, float x, float y, float w, float h, boolean takesFromKit) {
		float x0 = Math.max(x, this.clipX0);
		float y0 = Math.max(y, this.clipY0);
		float x1 = Math.min(x + w, this.clipX1);
		float y1 = Math.min(y + h, this.clipY1);
		if (this.screen == null || this.inert || x1 <= x0 || y1 <= y0) {
			return null;
		}
		return takesFromKit ? this.screen.region(id, x0, y0, x1 - x0, y1 - y0)
				: this.screen.cover(id, x0, y0, x1 - x0, y1 - y0);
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

	// ---- the widget kit ----

	/** Keeps what is drawn under a kit control from reacting through it. */
	private void under(Object id, float x, float y, float w, float h) {
		this.area(id, x, y, w, h, false);
	}

	/** The kit's context with the palette for a light or a dark surface; {@link #done} puts the screen's back. */
	private Ui6Context kit(boolean dark) {
		StudioScreen on = this.screen;
		if (on == null) {
			throw new IllegalStateException("Controls need a screen");
		}
		on.kit.setPalette(on.kitPalette(dark));
		return on.kit;
	}

	private Ui6Context kit() {
		return this.kit(this.screen != null && this.screen.dark());
	}

	private void done() {
		this.kit();
	}

	private void later(Runnable action) {
		if (this.screen != null && !this.inert) {
			this.screen.later(action);
		}
	}

	/** A button; returns its width. {@link Button#LINK} is bare text, which the kit has no button for. */
	public float button(Object id, String label, float x, float y, float w, float h, Button kind, Runnable action) {
		if (kind == Button.LINK) {
			this.center(label, x + w / 2.0F, y + h / 2.0F, h >= 36.0F ? 14.0F : 13.0F,
					this.hovered(id) ? mix(StudioStyle.link(), StudioStyle.ink(), 0.3F) : StudioStyle.link(), Weight.MEDIUM);
			this.click(id, x, y, w, h, action);
			return w;
		}
		Ui6Widgets.ButtonKind as = switch (kind) {
			case PRIMARY -> Ui6Widgets.ButtonKind.PRIMARY;
			case DARK -> Ui6Widgets.ButtonKind.GLASS;
			default -> Ui6Widgets.ButtonKind.SECONDARY;
		};
		if (Ui6Widgets.button(this.kit(kind == Button.DARK || this.screen != null && this.screen.dark()), id, label, x, y, w, h, as)) {
			this.later(action);
		}
		this.done();
		this.under(id, x, y, w, h);
		return w;
	}

	/** The kit's switch, at the right of a 38 by 22 space. */
	public void toggle(Object id, float x, float y, boolean on, Runnable action) {
		float w = Ui6Controls.toggleWidth();
		float h = Ui6Controls.toggleHeight();
		float left = x + 38.0F - w;
		float top = y + (22.0F - h) / 2.0F;
		if (Ui6Controls.toggle(this.kit(), id, on, left, top) != on) {
			this.later(action);
		}
		this.under(id, left, top, w, h);
	}

	/** A slider from 0 to 1 whose knob travels from {@code x} to {@code x + w}. */
	public void slider(Object id, float x, float cy, float w, float value, boolean dark, Consumer<Float> change) {
		float v = Math.max(0.0F, Math.min(1.0F, value));
		float knob = Ui6Tokens.size("sliderKnob");
		float next = Ui6Controls.slider(this.kit(dark), id, v, 0.0F, 1.0F, x - knob / 2.0F, cy - 10.0F, w + knob);
		this.done();
		if (Math.abs(next - v) < 1.0E-4F) {
			SENT.remove(id);
		} else if (!Float.valueOf(next).equals(SENT.put(id, next))) {
			this.later(() -> change.accept(next));
		}
		this.under(id, x - knob / 2.0F, cy - 10.0F, w + knob, 20.0F);
	}

	/** The kit's segmented control, {@link #segmentedWidth} wide; returns that width. */
	public float segmented(Object id, float x, float y, String[] labels, int selected, boolean dark, IntConsumer select) {
		float w = this.segmentedWidth(labels);
		int chosen = Ui6Controls.segmented(this.kit(dark), id, labels, selected, x, y, w, 28.0F);
		this.done();
		if (chosen != selected) {
			this.later(() -> select.accept(chosen));
		}
		this.under(id, x, y, w, 28.0F);
		return w;
	}

	/** Width of a {@link #segmented} control: the kit's segments are equal, so the longest label sets them all. */
	public float segmentedWidth(String[] labels) {
		float size = Ui6Tokens.type("control").size() - 1.0F;
		float widest = 0.0F;
		for (String label : labels) {
			widest = Math.max(widest, this.kit().textWidth(Ui6Context.medium(), label, size));
		}
		return (float) Math.ceil(widest + 14.0F) * labels.length + 4.0F;
	}

	public float keycapWidth(String label) {
		return Math.max(Ui6Tokens.size("keycapHeight"),
				this.kit().textWidth(Ui6Context.medium(), label, Ui6Tokens.type("small").size()) + 12.0F);
	}

	/** A keyboard key, centred in a 28 px row at {@code y}; returns its width. */
	public float keycap(float x, float y, String label) {
		return Ui6Widgets.keycap(this.kit(), label, x, y + 14.0F);
	}

	/** The kit's tinted tag, at the same place {@link #badge} would be. */
	public void tag(float x, float y, String label, int color) {
		Ui6Widgets.badge(this.kit(), label, x, y + 10.0F, color);
	}

	public void progress(float x, float y, float w, float h, float fraction) {
		Ui6Controls.progress(this.kit(), x, y, w, h, fraction);
	}

	/** The kit's time ruler. */
	public void ruler(float x, float y, float w, double from, double to, DoubleFunction<String> label) {
		Ui6Timeline.ruler(this.kit(), x, y, w, from, to, label);
	}

	public void playhead(float x, float top, float bottom, int color) {
		Ui6Timeline.playhead(this.canvas, x * this.s, top * this.s, bottom * this.s, color);
	}

	/**
	 * A one-line text field. It keeps its own text while it has the keyboard and hands it over on Enter or when it loses
	 * it; Escape drops it.
	 *
	 * @param live also hand over every change (search boxes)
	 */
	public void field(Object id, float x, float y, float w, float h, String value, String placeholder, boolean dark,
					  boolean live, Consumer<String> commit) {
		this.field(id, x, y, w, h, value, placeholder, dark, live, null, commit);
	}

	/** A search box that hands over every change. */
	public void search(Object id, float x, float y, float w, float h, String value, String placeholder, boolean dark,
					   Consumer<String> commit) {
		this.field(id, x, y, w, h, value, placeholder, dark, true, Ui6Icon.SEARCH, commit);
	}

	private void field(Object id, float x, float y, float w, float h, String value, String placeholder, boolean dark,
					   boolean live, @Nullable Ui6Icon icon, Consumer<String> commit) {
		if (this.screen == null) {
			return;
		}
		Ui6Context kit = this.kit(dark);
		Ui6TextModel model = this.screen.model(id, value);
		boolean changed = Ui6TextField.draw(kit, id, model, x, y, w, h, placeholder, icon);
		if (id.equals(kit.input.focus()) && !this.inert) {
			this.screen.editing(id, model, live, commit);
			if (changed && live) {
				String text = model.text();
				this.later(() -> commit.accept(text));
			}
			if (model.submitted()) {
				this.later(this.screen::blur);
			}
		}
		this.done();
		this.under(id, x, y, w, h);
	}

	/** Text that turns into a field when clicked (a title in a header). */
	public void bareField(Object id, float x, float y, float w, float h, String value, String placeholder, boolean dark,
						  boolean live, Consumer<String> commit) {
		if (this.screen == null) {
			return;
		}
		if (id.equals(this.screen.kit.input.focus())) {
			this.field(id, x, y - 2.0F, w, h + 4.0F, value, placeholder, dark, live, commit);
			return;
		}
		if (this.hovered(id)) {
			this.round(x, y, w, h, 5.0F, dark ? StudioStyle.darkField() : StudioStyle.panel());
		}
		boolean empty = value.isEmpty();
		int ink = empty ? dark ? StudioStyle.darkFaint() : StudioStyle.faint() : dark ? StudioStyle.onDark() : StudioStyle.ink();
		this.mid(this.fit(empty ? placeholder : value, 13.0F, Weight.LIGHT, w - 16.0F), x + 8.0F, y + h / 2.0F, 13.0F, ink);
		this.click(id, x, y, w, h, () -> this.screen.focusField(id, value, live, commit));
	}

	// ---- dialogs and menus ----

	/**
	 * The kit's centred dialog; call it every frame so it can animate out. {@code body} draws the content, given the
	 * panel's left and top, and only reacts while the dialog is open.
	 */
	public void dialog(Object id, boolean open, float w, float h, Runnable dismiss, DialogBody body) {
		Ui6Context kit = this.kit();
		Ui6Dialog.show(kit, id, open, w, h, panel -> {
			boolean was = this.inert;
			this.inert = !open;
			// Over the whole window: what the screen drew under the dialog does not react.
			StudioScreen.Region shield = this.area(id, 0.0F, 0.0F, this.screen.dw, this.screen.dh, false);
			if (shield != null) {
				shield.scroll = d -> {
				};
			}
			body.draw(panel.x(), panel.y());
			this.inert = was;
		}, dismiss);
	}

	public interface DialogBody {
		void draw(float x, float y);
	}

	/** Runs {@code action} once the frame being drawn is out. */
	public static void afterFrame(StudioScreen on, Runnable action) {
		on.later(action);
	}

	/** The kit's popup menu at a point. */
	public static void menu(StudioScreen on, float x, float y, List<Ui6MenuItem> items) {
		on.kit.menu().open(x, y, 200.0F, items);
	}

	/** A grey tag over a picture or card. Returns its width. */
	public float badge(float x, float y, String label, int fill, int ink) {
		float w = this.width(label, 11.0F, Weight.MEDIUM) + 14.0F;
		this.round(x, y, w, 20.0F, 10.0F, fill);
		this.center(label, x + w / 2.0F, y + 10.0F, 11.0F, ink, Weight.MEDIUM);
		return w;
	}
}
