package com.mentalfrostbyte.jello.studio.ui;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubContent;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.studio.play.StudioRender;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.InputConstants;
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
 * a wider window gives more width, a taller one more height). Controls come from the UI 6 widget kit; the pictures,
 * lists and timelines Studio draws itself register their own areas here. Both get every event, and each covers the other
 * in paint order, so only what is on top reacts.
 */
public abstract class StudioScreen extends Screen implements HubContent {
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

	/** The text field that has the keyboard: what to do with its text. */
	private static final class Editing {
		final Object id;
		final Ui6TextModel model;
		final boolean live;
		final Consumer<String> commit;
		boolean discard;

		Editing(Object id, Ui6TextModel model, boolean live, Consumer<String> commit) {
			this.id = id;
			this.model = model;
			this.live = live;
			this.commit = commit;
		}
	}

	/** Marks a Studio area in the kit's hit list, so no control under it reacts. */
	private record Under(Object id) {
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
	final Ui6Context kit = new Ui6Context();
	private final Map<Object, Ui6TextModel> models = new HashMap<>();
	private @Nullable Editing editing;
	private boolean editingDrawn;
	private boolean textInput;
	/** What controls asked for while the frame was being drawn; run once it is out. */
	private final List<Runnable> actions = new ArrayList<>();
	private long lastFrame = System.nanoTime();
	private float frameSeconds;

	protected StudioScreen(String title, float baseWidth, float baseHeight, @Nullable Screen parent) {
		super(Component.literal(title));
		this.baseWidth = baseWidth;
		this.baseHeight = baseHeight;
		this.parent = parent;
	}

	protected abstract void draw(Ui ui);

	/** Null: a screen of its own (the editor and the export stay full screen); the library is a page of the Jello Hub. */
	@Override
	public @Nullable HubPage hubPage() {
		return null;
	}

	protected final boolean inHub() {
		return JelloHub.shown(this);
	}

	@Override
	public boolean hubTyping() {
		return this.typing();
	}

	/** Switches to another board's size (a screen with more than one layout). */
	protected void design(float width, float height) {
		this.baseWidth = width;
		this.baseHeight = height;
	}

	/** The palette the kit's controls take on this screen. */
	protected boolean dark() {
		return false;
	}

	Ui6Palette kitPalette(boolean dark) {
		return dark ? Ui6Palette.dark() : Ui6Palette.light();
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
	public void extractBackground(GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
		if (StudioRender.offscreen()) {
			return;
		}
		this.graphics = graphics;
		long now = System.nanoTime();
		this.frameSeconds = Math.min(0.1F, (now - this.lastFrame) / 1.0E9F);
		this.lastFrame = now;
		float rootW = Ui6Scale.framebufferWidth() / Ui6Scale.get();
		float rootH = Ui6Scale.framebufferHeight() / Ui6Scale.get();
		boolean hub = this.inHub();
		this.s = hub ? JelloHub.density() : Math.min(rootW / this.baseWidth, rootH / this.baseHeight);
		this.dw = rootW / this.s;
		this.dh = rootH / this.s;
		this.mx = Ui6Scale.mouseX() / this.s;
		this.my = Ui6Scale.mouseY() / this.s;
		this.hot = null;
		if (this.pressed != null) {
			this.hot = this.pressed.id;
		} else if (!this.kit.menu().isOpen()) {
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
		this.editingDrawn = false;
		if (hub) {
			JelloHub.draw(graphics, this);
			JelloUi.jello6(() -> this.paint(graphics));
		} else {
			this.paint(graphics);
		}
		this.afterFrame();
	}

	private void paint(GuiGraphicsExtractor graphics) {
		// The kit draws in the board's pixels too: the board's scale is its density.
		if (this.kit.begin(graphics, this.s, this.mx, this.my)) {
			this.kit.setPalette(this.kitPalette(this.dark()));
			this.draw(new Ui(this.kit.canvas(), 1.0F, this));
		}
		this.kit.end();
	}

	private void afterFrame() {
		Editing e = this.editing;
		if (e != null && (!this.editingDrawn || !e.id.equals(this.kit.input.focus()))) {
			this.finishEditing();
			if (!this.editingDrawn) {
				this.kit.input.clearFocus();
			}
		}
		if (!this.actions.isEmpty()) {
			List<Runnable> run = new ArrayList<>(this.actions);
			this.actions.clear();
			run.forEach(Runnable::run);
		}
		// Typed characters only arrive while text input is on.
		boolean wanted = this.kit.input.isCapturingText();
		if (wanted != this.textInput) {
			this.textInput = wanted;
			if (wanted) {
				this.minecraft.textInputManager().startTextInput(this);
			} else {
				this.minecraft.textInputManager().stopTextInput(this);
			}
		}
	}

	@Override
	public void removed() {
		if (this.textInput) {
			this.minecraft.textInputManager().stopTextInput(this);
			this.textInput = false;
		}
		super.removed();
	}

	/** Runs after the frame: a control that changes what is being drawn must not do so halfway through it. */
	void later(Runnable action) {
		this.actions.add(action);
	}

	/** An area Studio handles itself: it takes the pointer from any control drawn before it. */
	Region region(Object id, float x, float y, float w, float h) {
		this.kit.input.widget(new Under(id), x, y, w, h, false);
		return this.cover(id, x, y, w, h);
	}

	/** An area only Studio knows about: under a kit control, so that nothing drawn before the control reacts. */
	Region cover(Object id, float x, float y, float w, float h) {
		Region r = new Region(id, x, y, w, h);
		this.building.add(r);
		return r;
	}

	boolean hovered(Object id) {
		return id.equals(this.hot);
	}

	protected float frameSeconds() {
		return this.frameSeconds;
	}

	// ---- text fields ----

	/** The model of the field {@code id}; while it is not being typed in it follows {@code value}. */
	Ui6TextModel model(Object id, String value) {
		Ui6TextModel model = this.models.computeIfAbsent(id, key -> new Ui6TextModel().maxLength(160));
		if ((this.editing == null || !this.editing.id.equals(id)) && !model.text().equals(value)) {
			model.setText(value);
		}
		return model;
	}

	/** Called by a field on every frame it has the keyboard. */
	void editing(Object id, Ui6TextModel model, boolean live, Consumer<String> commit) {
		if (this.editing == null || !this.editing.id.equals(id)) {
			this.finishEditing();
			this.editing = new Editing(id, model, live, commit);
		}
		this.editingDrawn = true;
	}

	private void finishEditing() {
		Editing e = this.editing;
		this.editing = null;
		if (e != null && !e.live && !e.discard) {
			e.commit.accept(e.model.text());
		}
	}

	/** Ends text entry, handing over what was typed. */
	protected void blur() {
		this.finishEditing();
		this.kit.input.clearFocus();
	}

	/** Starts text entry without a click on a field (a dialog that just opened, a title that turns into one). */
	protected void focusField(Object id, String value, boolean live, Consumer<String> commit) {
		this.blur();
		Ui6TextModel model = this.model(id, value);
		model.setText(value);
		this.kit.input.focus(id);
		this.editing = new Editing(id, model, live, commit);
		this.editingDrawn = true;
	}

	protected boolean typing() {
		return this.editing != null;
	}

	// ---- pointer ----

	// Positions come from the pointer itself, as the kit reads it, so the two can never disagree about what is under it.
	private float pointerNowX() {
		return Ui6Scale.mouseX() / this.s;
	}

	private float pointerNowY() {
		return Ui6Scale.mouseY() / this.s;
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
		float x = this.pointerNowX();
		float y = this.pointerNowY();
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return this.otherButton(event, x, y);
		}
		// The kit's menu takes the whole screen while it is open.
		boolean menu = this.kit.menu().isOpen();
		this.kit.input.mouseDown(doubleClick);
		// A field that is clicked away from hands its text over before the click does anything else.
		if (this.editing != null && !this.editing.id.equals(this.kit.input.focus())) {
			this.finishEditing();
		}
		if (menu) {
			return true;
		}
		Region r = this.topmost(x, y);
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
			this.pressed.drag.move(this.pointerNowX(), this.pointerNowY());
		}
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return true;
		}
		this.kit.input.mouseUp();
		Region r = this.pressed;
		this.pressed = null;
		if (r != null) {
			float x = this.pointerNowX();
			float y = this.pointerNowY();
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
		float px = this.pointerNowX();
		float py = this.pointerNowY();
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
		boolean capturing = this.kit.input.isCapturingText();
		if (event.isEscape() && capturing && this.editing != null) {
			this.editing.discard = true;
		}
		// A field, a menu or a dialog comes before the screen's own keys; a focused control comes after them.
		boolean first = capturing || event.isEscape() || this.kit.menu().isOpen();
		if (first && this.kit.input.keyPressed(event)) {
			return true;
		}
		if (this.onKey(event)) {
			return true;
		}
		if (!first && this.kit.input.keyPressed(event)) {
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return this.kit.input.charTyped(event);
	}

	@Override
	public void onClose() {
		this.blur();
		Minecraft mc = Minecraft.getInstance();
		if (this.inHub()) {
			JelloHub.leave(this, this.parent);
			return;
		}
		// A pause menu of a world that has since been left is not somewhere to go back to.
		mc.gui.setScreen(this.parent instanceof PauseScreen && mc.level == null ? null : this.parent);
	}
}
