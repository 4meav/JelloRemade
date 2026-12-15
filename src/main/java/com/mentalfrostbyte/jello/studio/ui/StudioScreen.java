package com.mentalfrostbyte.jello.studio.ui;

import com.mentalfrostbyte.jello.studio.play.StudioRender;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Base of every Studio screen: draws in the mockup's own pixels ({@code baseWidth} by {@code baseHeight} is the board;
 * a wider window gives more width, a taller one more height) and dispatches pointer and keyboard input to the areas the
 * last frame registered.
 */
public abstract class StudioScreen extends Screen {
	/** A press that can be dragged; positions are design px. */
	public interface Drag {
		default void press(float x, float y) {
			this.move(x, y);
		}

		void move(float x, float y);

		default void release(float x, float y) {
		}
	}

	public interface Scroll {
		/** Positive is the wheel turned away from the user (content should move down). */
		void scroll(float delta);
	}

	static final class Region {
		final Object id;
		final float x;
		final float y;
		final float w;
		final float h;
		@Nullable Runnable click;
		@Nullable Drag drag;
		@Nullable Scroll scroll;

		Region(Object id, float x, float y, float w, float h) {
			this.id = id;
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
		}

		boolean contains(float px, float py) {
			return px >= this.x && py >= this.y && px < this.x + this.w && py < this.y + this.h;
		}
	}

	static final class Field {
		final Object id;
		final StringBuilder text;
		final boolean live;
		final Consumer<String> commit;
		int cursor;

		Field(Object id, String value, boolean live, Consumer<String> commit) {
			this.id = id;
			this.text = new StringBuilder(value);
			this.cursor = this.text.length();
			this.live = live;
			this.commit = commit;
		}
	}

	private float baseWidth;
	private float baseHeight;
	GuiGraphicsExtractor graphics;
	protected final @Nullable Screen parent;
	/** Design px to UI 6 units. */
	protected float s = 1.0F;
	/** The window in design px. */
	protected float dw;
	protected float dh;
	/** The pointer in design px. */
	float mx = -1.0F;
	float my = -1.0F;

	private List<Region> building = new ArrayList<>();
	private List<Region> live = new ArrayList<>();
	private @Nullable Object hot;
	private @Nullable Region pressed;
	private @Nullable Field field;
	private final Map<Object, Float> eased = new HashMap<>();
	private long lastFrame = System.nanoTime();
	private float frameSeconds;

	protected StudioScreen(String title, float baseWidth, float baseHeight, @Nullable Screen parent) {
		super(Component.literal(title));
		this.baseWidth = baseWidth;
		this.baseHeight = baseHeight;
		this.parent = parent;
	}

	protected abstract void draw(Ui ui);

	/** Switches to another board's size (a screen with more than one layout). */
	protected void design(float width, float height) {
		this.baseWidth = width;
		this.baseHeight = height;
	}

	/** Keys no field and no control wanted. */
	protected boolean onKey(KeyEvent event) {
		return false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (StudioRender.offscreen()) {
			return;
		}
		this.graphics = graphics;
		long now = System.nanoTime();
		this.frameSeconds = Math.min(0.1F, (now - this.lastFrame) / 1.0E9F);
		this.lastFrame = now;
		try (Ui6Canvas c = new Ui6Canvas(graphics)) {
			if (!c.isEnabled()) {
				return;
			}
			float rootW = c.rootWidth();
			float rootH = c.rootHeight();
			this.s = Math.min(rootW / this.baseWidth, rootH / this.baseHeight);
			this.dw = rootW / this.s;
			this.dh = rootH / this.s;
			this.mx = Ui6Scale.mouseX() / this.s;
			this.my = Ui6Scale.mouseY() / this.s;
			this.hot = null;
			if (this.pressed != null) {
				this.hot = this.pressed.id;
			} else {
				for (Region r : this.building) {
					if (r.contains(this.mx, this.my)) {
						this.hot = r.id;
					}
				}
			}
			List<Region> swap = this.live;
			this.live = this.building;
			this.building = swap;
			this.building.clear();
			this.draw(new Ui(c, this.s, this));
		}
	}

	Region region(Object id, float x, float y, float w, float h) {
		Region r = new Region(id, x, y, w, h);
		this.building.add(r);
		return r;
	}

	boolean hovered(Object id) {
		return id.equals(this.hot);
	}

	/** A value that moves smoothly toward its target (switch knobs, fades). */
	float ease(Object id, float target) {
		float at = this.eased.getOrDefault(id, target);
		at += (target - at) * Math.min(1.0F, this.frameSeconds * 18.0F);
		this.eased.put(id, at);
		return at;
	}

	protected float frameSeconds() {
		return this.frameSeconds;
	}

	// ---- text fields ----

	@Nullable Field field(Object id) {
		return this.field != null && this.field.id.equals(id) ? this.field : null;
	}

	void focus(Object id, String value, boolean live, Consumer<String> commit) {
		if (this.field(id) == null) {
			this.blur();
			this.field = new Field(id, value, live, commit);
		}
	}

	/** Ends text entry, handing over what was typed. */
	protected void blur() {
		Field f = this.field;
		this.field = null;
		if (f != null && !f.live) {
			f.commit.accept(f.text.toString());
		}
	}

	/** Starts text entry without a click (a dialog that just opened). */
	protected void focusField(Object id, String value, boolean live, Consumer<String> commit) {
		this.blur();
		this.field = new Field(id, value, live, commit);
	}

	protected boolean typing() {
		return this.field != null;
	}

	// ---- pointer ----

	private float designX(double guiX) {
		Window window = Minecraft.getInstance().getWindow();
		return (float) (guiX * window.getWidth() / Math.max(1, window.getGuiScaledWidth()) / Ui6Scale.get() / this.s);
	}

	private float designY(double guiY) {
		Window window = Minecraft.getInstance().getWindow();
		return (float) (guiY * window.getHeight() / Math.max(1, window.getGuiScaledHeight()) / Ui6Scale.get() / this.s);
	}

	private @Nullable Region topmost(float x, float y) {
		for (int i = this.building.size() - 1; i >= 0; i--) {
			Region r = this.building.get(i);
			if (r.contains(x, y)) {
				return r;
			}
		}
		return null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		float x = this.designX(event.x());
		float y = this.designY(event.y());
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return this.otherButton(event, x, y);
		}
		Region r = this.topmost(x, y);
		if (this.field != null && (r == null || !r.id.equals(this.field.id))) {
			this.blur();
		}
		this.pressed = r;
		if (r != null && r.drag != null) {
			r.drag.press(x, y);
		}
		return true;
	}

	/** Right and middle clicks. */
	protected boolean otherButton(MouseButtonEvent event, float x, float y) {
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (this.pressed != null && this.pressed.drag != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			this.pressed.drag.move(this.designX(event.x()), this.designY(event.y()));
		}
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return true;
		}
		Region r = this.pressed;
		this.pressed = null;
		if (r != null) {
			float x = this.designX(event.x());
			float y = this.designY(event.y());
			if (r.drag != null) {
				r.drag.release(x, y);
			}
			if (r.click != null && r.contains(x, y)) {
				r.click.run();
			}
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		float px = this.designX(x);
		float py = this.designY(y);
		float delta = (float) (scrollY != 0.0 ? scrollY : scrollX);
		for (int i = this.building.size() - 1; i >= 0; i--) {
			Region r = this.building.get(i);
			if (r.scroll != null && r.contains(px, py)) {
				r.scroll.scroll(delta);
				return true;
			}
		}
		return true;
	}

	// ---- keyboard ----

	@Override
	public boolean keyPressed(KeyEvent event) {
		Field f = this.field;
		if (f != null) {
			this.editKey(f, event);
			return true;
		}
		if (this.onKey(event)) {
			return true;
		}
		return super.keyPressed(event);
	}

	private void editKey(Field f, KeyEvent event) {
		int key = event.key();
		if (event.isEscape()) {
			this.field = null;
			return;
		}
		if (event.isConfirmation()) {
			this.blur();
			return;
		}
		boolean changed = false;
		if (event.isPaste()) {
			String clip = Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("[\\r\\n\\t]", " ");
			f.text.insert(f.cursor, clip);
			f.cursor += clip.length();
			changed = true;
		} else if (key == InputConstants.KEY_BACKSPACE && f.cursor > 0) {
			f.text.deleteCharAt(--f.cursor);
			changed = true;
		} else if (key == InputConstants.KEY_DELETE && f.cursor < f.text.length()) {
			f.text.deleteCharAt(f.cursor);
			changed = true;
		} else if (key == InputConstants.KEY_LEFT) {
			f.cursor = Math.max(0, f.cursor - 1);
		} else if (key == InputConstants.KEY_RIGHT) {
			f.cursor = Math.min(f.text.length(), f.cursor + 1);
		} else if (key == InputConstants.KEY_HOME) {
			f.cursor = 0;
		} else if (key == InputConstants.KEY_END) {
			f.cursor = f.text.length();
		}
		if (changed && f.live) {
			f.commit.accept(f.text.toString());
		}
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		Field f = this.field;
		if (f != null && event.isAllowedChatCharacter()) {
			if (f.text.length() < 160) {
				String typed = event.codepointAsString();
				f.text.insert(f.cursor, typed);
				f.cursor += typed.length();
				if (f.live) {
					f.commit.accept(f.text.toString());
				}
			}
			return true;
		}
		return false;
	}

	@Override
	public void onClose() {
		this.blur();
		Minecraft mc = Minecraft.getInstance();
		// A pause menu of a world that has since been left is not somewhere to go back to.
		mc.gui.setScreen(this.parent instanceof PauseScreen && mc.level == null ? null : this.parent);
	}
}
