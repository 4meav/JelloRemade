package com.mentalfrostbyte.jello.hud.editor;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.host.InputMappings;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.elements.TextElement;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.TextHud;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The HUD editor (new in the port, no 1.16 counterpart). It runs in {@link SigmaScreenHost}, so the live HUD is still
 * drawn underneath it: the editor only draws frames, guides and labels over the elements.
 *
 * <ul>
 *   <li>Left-drag moves an element. Its left, centre or right edge snaps to the window edges, the centre lines and
 *       other elements' edges within {@link #SNAP} units, and the drop picks the nearest anchor
 *       ({@link HudLayout#placedAt}).</li>
 *   <li>Right-click shows or hides the element. Middle-click, or R on the selected element, resets it to the 1.16
 *       place.</li>
 *   <li>The mouse wheel over an element resizes it, 50 % to 200 %, in 10 % steps (5 % with Shift); so does dragging
 *       the small handle on the selected element's free corner (the one away from its anchor). The size is saved
 *       with the placement and the element grows away from its anchor. Middle-click / R resets size too.</li>
 *   <li>"Reset to Jello defaults", after a confirm, puts every element back to its default place, size, layer and
 *       shown state.</li>
 *   <li>Arrow keys nudge the selected element by one unit; Page Up and Page Down change its layer.</li>
 *   <li>Every change is saved to {@code hud.json} at once, so the editor needs no close hook.</li>
 * </ul>
 *
 * Units are Sigma units (window pixels), the same as {@link HudState#width()}. The host passes GLFW key codes and
 * 0-based mouse buttons.
 */
public class HudEditorScreen extends Screen {
    /** The {@code KeyManager} screen target ("screen" keybinds) and the Keybind Manager's label. */
    public static final String SCREEN_NAME = "HUD Editor";

    /** Snap distance, Sigma units. */
    private static final int SNAP = 6;
    /** Size drawn for an element that has never reported one (a hidden module that has not drawn yet). */
    private static final int PLACEHOLDER_WIDTH = 60;
    private static final int PLACEHOLDER_HEIGHT = 20;

    private static final int KEY_R = 82;
    private static final int KEY_H = 72;
    private static final int KEY_DELETE = 261;
    private static final int KEY_RIGHT = 262;
    private static final int KEY_LEFT = 263;
    private static final int KEY_DOWN = 264;
    private static final int KEY_UP = 265;
    private static final int KEY_PAGE_UP = 266;
    private static final int KEY_PAGE_DOWN = 267;

    private static final int FRAME = 0x60FFFFFF;
    private static final int FRAME_HOVER = 0xB0FFFFFF;
    private static final int FRAME_SELECTED = 0xFF2B8FFF;
    private static final int FRAME_HIDDEN = 0x50FF5555;
    private static final int GUIDE = 0xA02B8FFF;
    private static final int SHADE = 0x40000000;
    /** Jello's accent, #2a9cf3. */
    private static final int ACCENT = 0xFF2A9CF3;
    private static final int HANDLE = 7;
    /** How long the size label stays after a wheel step. */
    private static final long SCALE_LABEL_MS = 1200L;
    private static String resetAllLabel() {
        return JelloText.t("hud.editor.resetAll", "Reset to Jello defaults");
    }

    private SigmaHudElement resizing;
    private float resizeStartScale;
    private int resizeStartSum;
    private int resizeGrabX;
    private int resizeGrabY;
    private int resizeDirX;
    private int resizeDirY;
    private SigmaHudElement scaleLabelFor;
    private long scaleLabelAt;
    private boolean confirming;
    private final Spring confirmShown = new Spring(0.0F, Spring.FAST_OMEGA);
    /** Last drawn rectangles of the reset button and the confirm's buttons: {x, y, w, h}. */
    private int[] resetButton = new int[4];
    private int[] confirmCancel = new int[4];
    private int[] confirmReset = new int[4];

    private int mouseX;
    private int mouseY;
    private SigmaHudElement selected;
    private SigmaHudElement dragging;
    private int grabX;
    private int grabY;
    private int guideX = -1;
    private int guideY = -1;
    private static final long DOUBLE_CLICK_MS = 400L;
    private SigmaHudElement lastClicked;
    private long lastClickTime;
    /** The Text element's format field, open after a double-click on it. */
    private TextField textField;

    public HudEditorScreen() {
        super("HudEditor");
    }

    /**
     * Opens the editor now. From a chat command, call it on the next tick ({@code CommandManager.runRunnable}), after
     * the chat screen has closed.
     */
    public static void open() {
        // Same host as the "HUD Editor" bind builds: the holder's title, and the game keeps running in singleplayer.
        Minecraft.getInstance().gui.setScreen(new SigmaScreenHost(new HudEditorScreen(), HudEditorScreen::new, new HudEditorHolder(Component.literal(SCREEN_NAME))));
    }

    /** Makes the editor a bindable screen ({@link #SCREEN_NAME}). Jello screen set only; Classic has no editor. */
    public static void registerScreen() {
        GuiManager.registerReplacement(HudEditorHolder.class, HudEditorScreen.class, SCREEN_NAME);
    }

    // ---- element rectangles ----

    private record Box(SigmaHudElement element, int x, int y, int width, int height, boolean shown, float scale) {
        boolean contains(int px, int py) {
            return px >= this.x && py >= this.y && px < this.x + this.width && py < this.y + this.height;
        }
    }

    /** Every element the editor can move this frame, in draw order (lowest layer first). */
    private List<Box> boxes() {
        int screenWidth = HudState.width();
        int screenHeight = HudState.height();
        List<Box> boxes = new ArrayList<>();
        for (SigmaHudElement element : HudRegistry.all()) {
            if (!element.isVisible()) {
                continue;
            }

            HudLayout layout = HudLayoutStore.get(element);
            SigmaHudElement.Size size = element.size();
            int rawWidth = size.width() > 0 ? size.width() : PLACEHOLDER_WIDTH;
            int rawHeight = size.height() > 0 ? size.height() : PLACEHOLDER_HEIGHT;
            float scale = element instanceof ModuleHudElement module ? module.scale() : layout.scale();
            // the frame and hit box are the element as drawn: scaled
            int width = Math.round(rawWidth * scale);
            int height = Math.round(rawHeight * scale);
            int x;
            int y;
            if (element instanceof ModuleHudElement module) {
                x = module.currentX();
                y = module.currentY();
            } else {
                x = layout.resolveX(screenWidth, rawWidth);
                y = layout.resolveY(screenHeight, rawHeight);
            }
            boxes.add(new Box(element, x, y, width, height, layout.shown(), scale));
        }
        boxes.sort((a, b) -> Integer.compare(HudLayoutStore.get(a.element).layer(), HudLayoutStore.get(b.element).layer()));
        return boxes;
    }

    private Box boxAt(List<Box> boxes, int x, int y) {
        for (int i = boxes.size() - 1; i >= 0; i--) {
            if (boxes.get(i).contains(x, y)) {
                return boxes.get(i);
            }
        }
        return null;
    }

    private Box boxOf(List<Box> boxes, SigmaHudElement element) {
        for (Box box : boxes) {
            if (box.element == element) {
                return box;
            }
        }
        return null;
    }

    // ---- input ----

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (this.dragging != null) {
            this.drag();
        } else if (this.resizing != null) {
            this.resize();
        }
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (this.textField != null) {
            if (this.textField.method13114(mouseX, mouseY)) {
                return true;
            }
            this.closeTextField();
        }

        if (this.confirming) {
            if (mouseButton == 0 && inside(this.confirmReset, mouseX, mouseY)) {
                this.resetAll();
            }
            // Cancel, or a click anywhere else, closes the confirm
            this.confirming = false;
            return true;
        }
        if (mouseButton == 0 && inside(this.resetButton, mouseX, mouseY)) {
            this.confirming = true;
            return true;
        }

        List<Box> boxes = this.boxes();
        if (mouseButton == 0 && this.selected != null) {
            Box selectedBox = this.boxOf(boxes, this.selected);
            int[] handle = selectedBox != null ? this.handle(selectedBox) : null;
            if (handle != null && mouseX >= handle[0] - 3 && mouseY >= handle[1] - 3 && mouseX < handle[0] + HANDLE + 3 && mouseY < handle[1] + HANDLE + 3) {
                this.startResize(selectedBox, mouseX, mouseY);
                return true;
            }
        }
        Box hit = this.boxAt(boxes, mouseX, mouseY);
        this.selected = hit != null ? hit.element : null;
        if (hit == null) {
            return false;
        }

        switch (mouseButton) {
            case 0 -> {
                long now = System.currentTimeMillis();
                boolean doubleClick = hit.element == this.lastClicked && now - this.lastClickTime < DOUBLE_CLICK_MS;
                this.lastClicked = hit.element;
                this.lastClickTime = now;
                if (doubleClick && hit.element instanceof TextElement text) {
                    if (Client.getInstance().moduleManager.getModuleByClass(TextHud.class) != null) {
                        TextHud.openEditor();
                    } else {
                        this.openTextField(hit, text);
                    }
                    return true;
                }
                this.dragging = hit.element;
                this.grabX = mouseX - hit.x;
                this.grabY = mouseY - hit.y;
            }
            case 1 -> this.toggleShown(hit);
            case 2 -> this.reset(hit.element);
            default -> {
            }
        }
        return true;
    }

    @Override
    public void onClick2(int mouseX, int mouseY, int mouseButton) {
        super.onClick2(mouseX, mouseY, mouseButton);
        if (mouseButton == 0 && this.dragging != null) {
            this.dragging = null;
            this.guideX = -1;
            this.guideY = -1;
            HudLayoutStore.save();
        }
        if (mouseButton == 0 && this.resizing != null) {
            this.scaleLabelFor = this.resizing;
            this.scaleLabelAt = System.currentTimeMillis();
            this.resizing = null;
            HudLayoutStore.save();
        }
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (this.textField != null) {
            // Escape only leaves the format field (the field unfocuses itself); its edits are already applied.
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.closeTextField();
            }
            return;
        }
        if (this.confirming) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                this.resetAll();
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.confirming = false;
            }
            return;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            // Like every Sigma screen (the host leaves Escape to them): save, then close.
            this.dragging = null;
            HudLayoutStore.save();
            Minecraft.getInstance().gui.setScreen(null);
            return;
        }
        if (this.selected == null || this.dragging != null || this.resizing != null) {
            return;
        }

        Box box = this.boxOf(this.boxes(), this.selected);
        if (box == null) {
            return;
        }

        switch (keyCode) {
            case KEY_LEFT -> this.place(box, box.x - 1, box.y);
            case KEY_RIGHT -> this.place(box, box.x + 1, box.y);
            case KEY_UP -> this.place(box, box.x, box.y - 1);
            case KEY_DOWN -> this.place(box, box.x, box.y + 1);
            case KEY_PAGE_UP -> this.relayer(box, 1);
            case KEY_PAGE_DOWN -> this.relayer(box, -1);
            case KEY_H, KEY_DELETE -> this.toggleShown(box);
            case KEY_R -> this.reset(box.element);
            default -> {
                return;
            }
        }
        HudLayoutStore.save();
    }

    // ---- editing ----

    /** The format field above the Text element (below it at the top of the screen), editing the element live. */
    private void openTextField(Box box, TextElement text) {
        int width = Math.max(320, box.width + 40);
        int height = 32;
        int x = Math.max(0, Math.min(box.x, HudState.width() - width));
        // Above the element's name label (items of the Armor element below it would draw over the field).
        int above = box.y - 17 - height - 4;
        int y = above >= 0 ? above : box.y + box.height + 6;
        TextField field = new TextField(this, "hudTextFormat", x, y, width, height, TextField.field20741, text.format(),
                TextElement.PLACEHOLDERS, ResourceRegistry.JelloLightFont14);
        field.setFont(ResourceRegistry.JelloLightFont18);
        field.addChangeListener(changed -> text.setFormat(changed.getText()));
        // Focused with the whole format selected, so typing replaces it and the arrow keys keep it.
        field.method13148();
        this.textField = field;
        // Added on the next layout pass: the host is still dispatching this click.
        this.runThisOnDimensionUpdate(() -> this.addToList(field));
    }

    private void closeTextField() {
        TextField field = this.textField;
        this.textField = null;
        field.setFocused(false);
        this.runThisOnDimensionUpdate(() -> this.removeChildren(field));
        HudLayoutStore.save();
    }

    /** The open format field, for the dev capture. */
    public TextField textField() {
        return this.textField;
    }

    @Override
    public void voidEvent3(float scroll) {
        super.voidEvent3(scroll);
        if (this.confirming || this.textField != null || this.dragging != null || this.resizing != null || scroll == 0.0F) {
            return;
        }
        List<Box> boxes = this.boxes();
        Box box = this.boxAt(boxes, this.mouseX, this.mouseY);
        if (box == null) {
            return;
        }
        boolean fine = InputMappings.isKeyDown(0L, GLFW.GLFW_KEY_LEFT_SHIFT) || InputMappings.isKeyDown(0L, GLFW.GLFW_KEY_RIGHT_SHIFT);
        this.wheel(box.element, scroll, fine);
    }

    /** One wheel turn over {@code element}: {@code notches} steps of 10 % (5 % when {@code fine}). Public for the dev capture. */
    public void wheel(SigmaHudElement element, float notches, boolean fine) {
        Box box = this.boxOf(this.boxes(), element);
        if (box == null || !scalable(element)) {
            return;
        }
        this.selected = element;
        float step = fine ? 0.05F : 0.10F;
        this.setScale(box, box.scale + Math.signum(notches) * step * Math.max(1, Math.round(Math.abs(notches))));
        HudLayoutStore.save();
    }

    private static boolean scalable(SigmaHudElement element) {
        return !(element instanceof ModuleHudElement module) || module.scalable();
    }

    /** The corner a resize grows from: the element's anchor (for a module, see {@link ModuleHudElement#growsFrom()}). */
    private static SigmaHudElement.Anchor anchorOf(Box box) {
        return box.element instanceof ModuleHudElement module ? module.growsFrom() : HudLayoutStore.get(box.element).anchor();
    }

    /** Resizes without moving: an element that was never moved keeps its default place (and its stack slot). */
    private void setScale(Box box, float scale) {
        HudLayoutStore.setScale(box.element.id(), scale);
        this.scaleLabelFor = box.element;
        this.scaleLabelAt = System.currentTimeMillis();
    }

    /**
     * The resize handle of a box: on the corner away from its anchor, the one that moves as the element grows
     * ({x, y}), or null when the element has a fixed size.
     */
    private int[] handle(Box box) {
        if (!scalable(box.element)) {
            return null;
        }
        SigmaHudElement.Anchor anchor = anchorOf(box);
        boolean left = HudLayout.column(anchor) == 2;
        boolean top = HudLayout.row(anchor) == 2;
        int x = left ? box.x - HANDLE / 2 : box.x + box.width - HANDLE / 2 - 1;
        int y = top ? box.y - HANDLE / 2 : box.y + box.height - HANDLE / 2 - 1;
        return new int[] {x, y};
    }

    /** The element's handle for the dev capture: {centre x, centre y, outward x sign, outward y sign}, or null. */
    public int[] handleOf(SigmaHudElement element) {
        Box box = this.boxOf(this.boxes(), element);
        int[] handle = box != null ? this.handle(box) : null;
        if (handle == null) {
            return null;
        }
        SigmaHudElement.Anchor anchor = anchorOf(box);
        return new int[] {handle[0] + HANDLE / 2, handle[1] + HANDLE / 2,
                HudLayout.column(anchor) == 2 ? -1 : 1, HudLayout.row(anchor) == 2 ? -1 : 1};
    }

    private void startResize(Box box, int mouseX, int mouseY) {
        SigmaHudElement.Anchor anchor = anchorOf(box);
        this.resizing = box.element;
        this.resizeStartScale = box.scale;
        this.resizeStartSum = Math.max(1, box.width + box.height);
        this.resizeGrabX = mouseX;
        this.resizeGrabY = mouseY;
        this.resizeDirX = HudLayout.column(anchor) == 2 ? -1 : 1;
        this.resizeDirY = HudLayout.row(anchor) == 2 ? -1 : 1;
    }

    /** Dragging the handle away from the anchor grows the element; the size follows the handle's diagonal travel. */
    private void resize() {
        Box box = this.boxOf(this.boxes(), this.resizing);
        if (box == null) {
            this.resizing = null;
            return;
        }
        int travel = this.resizeDirX * (this.mouseX - this.resizeGrabX) + this.resizeDirY * (this.mouseY - this.resizeGrabY);
        this.setScale(box, this.resizeStartScale * (this.resizeStartSum + travel) / (float) this.resizeStartSum);
    }

    private void resetAll() {
        HudLayoutStore.resetAll();
        HudLayoutStore.save();
        this.selected = null;
        this.scaleLabelFor = null;
    }

    /** Opens the "Reset to Jello defaults" confirm, for the dev capture. */
    public void openResetConfirm() {
        this.confirming = true;
    }

    private static boolean inside(int[] rect, int x, int y) {
        return rect[2] > 0 && x >= rect[0] && y >= rect[1] && x < rect[0] + rect[2] && y < rect[1] + rect[3];
    }

    private void drag() {
        List<Box> boxes = this.boxes();
        Box box = this.boxOf(boxes, this.dragging);
        if (box == null) {
            this.dragging = null;
            return;
        }

        int screenWidth = HudState.width();
        int screenHeight = HudState.height();
        int x = this.mouseX - this.grabX;
        int y = this.mouseY - this.grabY;

        List<Integer> xs = new ArrayList<>(List.of(0, screenWidth / 2, screenWidth));
        List<Integer> ys = new ArrayList<>(List.of(0, screenHeight / 2, screenHeight));
        for (Box other : boxes) {
            if (other.element != this.dragging) {
                xs.add(other.x);
                xs.add(other.x + other.width);
                ys.add(other.y);
                ys.add(other.y + other.height);
            }
        }

        int[] snapX = snap(x, box.width, xs);
        int[] snapY = snap(y, box.height, ys);
        this.guideX = snapX[1];
        this.guideY = snapY[1];
        x = Math.max(0, Math.min(screenWidth - box.width, snapX[0]));
        y = Math.max(0, Math.min(screenHeight - box.height, snapY[0]));
        this.place(box, x, y);
    }

    /**
     * Snaps the start, centre or end of a span of {@code length} at {@code start} to the nearest line.
     *
     * @return {new start, guide line or -1}
     */
    private static int[] snap(int start, int length, List<Integer> lines) {
        int best = SNAP + 1;
        int result = start;
        int guide = -1;
        int[] edges = {start, start + length / 2, start + length};
        for (int line : lines) {
            for (int i = 0; i < edges.length; i++) {
                int distance = Math.abs(edges[i] - line);
                if (distance < best) {
                    best = distance;
                    result = start + line - edges[i];
                    guide = line;
                }
            }
        }
        return new int[] {result, guide};
    }

    private void place(Box box, int x, int y) {
        HudLayout current = HudLayoutStore.get(box.element);
        HudLayoutStore.set(box.element.id(),
                HudLayout.placedAt(x, y, box.width, box.height, HudState.width(), HudState.height(), current.layer(), current.shown(), box.scale));
    }

    private void toggleShown(Box box) {
        HudLayout current = HudLayoutStore.get(box.element);
        HudLayout layout = box.element instanceof ModuleHudElement && HudLayoutStore.getOverride(box.element.id()) == null
                // Hiding an unmoved module must not move it: keep it at its 1.16 place.
                ? HudLayout.placedAt(box.x, box.y, box.width, box.height, HudState.width(), HudState.height(), current.layer(), !current.shown(), box.scale)
                : current.withShown(!current.shown());
        HudLayoutStore.set(box.element.id(), layout);
        HudLayoutStore.save();
    }

    private void relayer(Box box, int delta) {
        HudLayout current = HudLayoutStore.get(box.element);
        if (box.element instanceof ModuleHudElement) {
            // Module elements draw from their 1.16 events, in module order; a layer has no effect on them.
            return;
        }
        HudLayoutStore.set(box.element.id(), current.withLayer(current.layer() + delta));
    }

    /** Back to the default place and size. */
    private void reset(SigmaHudElement element) {
        HudLayoutStore.reset(element.id());
        HudLayoutStore.save();
    }

    // ---- drawing ----

    @Override
    public void draw(float partialTicks) {
        int screenWidth = HudState.width();
        int screenHeight = HudState.height();
        RenderUtil.drawRect(0.0F, 0.0F, (float) screenWidth, (float) screenHeight, SHADE);

        if (this.dragging != null) {
            if (this.guideX >= 0) {
                RenderUtil.drawRect((float) this.guideX, 0.0F, (float) this.guideX + 1.0F, (float) screenHeight, GUIDE);
            }
            if (this.guideY >= 0) {
                RenderUtil.drawRect(0.0F, (float) this.guideY, (float) screenWidth, (float) this.guideY + 1.0F, GUIDE);
            }
        }

        List<Box> boxes = this.boxes();
        Box hover = this.boxAt(boxes, this.mouseX, this.mouseY);
        for (Box box : boxes) {
            int color = !box.shown ? FRAME_HIDDEN
                    : box.element == this.selected ? FRAME_SELECTED
                    : box == hover ? FRAME_HOVER
                    : FRAME;
            if (!box.shown && !(box.element instanceof ModuleHudElement)) {
                GL11.glPushMatrix();
                GL11.glTranslatef((float) box.x, (float) box.y, 0.0F);
                if (box.scale != 1.0F) {
                    GL11.glScalef(box.scale, box.scale, 1.0F);
                }
                try {
                    box.element.renderPreview(partialTicks);
                } catch (RuntimeException e) {
                    Client.logger.error("HUD element {} failed to draw its preview", box.element.id(), e);
                } finally {
                    GL11.glPopMatrix();
                }
            }
            outline(box.x, box.y, box.width, box.height, color);
        }

        Box label = this.selected != null ? this.boxOf(boxes, this.selected) : hover;
        if (label != null) {
            String text = label.element.displayName() + (label.scale != 1.0F ? "  ·  " + percent(label.scale) : "") + (label.shown ? "" : JelloText.t("hud.editor.hidden", " (hidden)"));
            int textWidth = ResourceRegistry.JelloLightFont14.getWidth(text);
            int textY = label.y >= 18 ? label.y - 17 : label.y + label.height + 3;
            RenderUtil.drawRect((float) label.x, (float) textY, (float) (label.x + textWidth + 8), (float) (textY + 15), 0xA0000000);
            RenderUtil.drawString(ResourceRegistry.JelloLightFont14, (float) (label.x + 4), (float) textY, text, 0xFFFFFFFF);
        }

        // the resize handle on the selected element
        Box selectedBox = this.selected != null ? this.boxOf(boxes, this.selected) : null;
        if (selectedBox != null && this.dragging == null) {
            int[] handle = this.handle(selectedBox);
            if (handle != null) {
                UxRender.round(handle[0] - 1, handle[1] - 1, HANDLE + 2, HANDLE + 2, 2.5F, ACCENT);
                UxRender.round(handle[0] + 1, handle[1] + 1, HANDLE - 2, HANDLE - 2, 1.5F, 0xFFFFFFFF);
            }
        }
        // the size while scaling: a small white card beside the element
        SigmaHudElement scaling = this.resizing != null ? this.resizing
                : this.scaleLabelFor != null && System.currentTimeMillis() - this.scaleLabelAt < SCALE_LABEL_MS ? this.scaleLabelFor : null;
        Box scaled = scaling != null ? this.boxOf(boxes, scaling) : null;
        if (scaled != null) {
            this.drawScaleLabel(scaled, screenWidth, screenHeight);
        }

        String helpFirst = JelloText.t("hud.editor.helpMove", "Drag to move · Wheel or corner handle resize (Shift: 5 %)");
        String helpRest = JelloText.t("hud.editor.helpKeys", "Right-click hide · Middle-click / R reset · Arrows nudge · PgUp/PgDn layer · Double-click Text to edit · Esc to close");
        String help = this.textField != null
                ? JelloText.t("hud.editor.helpField", "Placeholders: {0} · Enter or Esc to finish", TextElement.PLACEHOLDERS)
                : helpFirst + " · " + helpRest;
        // two lines when one does not fit the window
        List<String> lines = new ArrayList<>();
        if (ResourceRegistry.JelloLightFont14.getWidth(help) > screenWidth - 40 && this.textField == null) {
            lines.add(helpFirst);
            lines.add(helpRest);
        } else {
            lines.add(help);
        }
        int lineY = screenHeight - 24 - (lines.size() - 1) * 16;
        int helpTop = lineY;
        for (String line : lines) {
            int lineWidth = ResourceRegistry.JelloLightFont14.getWidth(line);
            RenderUtil.drawString(ResourceRegistry.JelloLightFont14, (float) ((screenWidth - lineWidth) / 2), (float) lineY, line, 0xC0FFFFFF);
            lineY += 16;
        }

        if (this.textField == null) {
            this.drawResetButton(screenWidth, helpTop - 34);
        }
        float shown = this.confirmShown.target(this.confirming ? 1.0F : 0.0F).get();
        if (shown > 0.02F) {
            this.drawConfirm(screenWidth, screenHeight, Math.min(1.0F, shown));
        } else {
            this.confirmCancel = new int[4];
            this.confirmReset = new int[4];
        }

        super.draw(partialTicks);
    }

    private static String percent(float scale) {
        return Math.round(scale * 100.0F) + "%";
    }

    private void drawScaleLabel(Box box, int screenWidth, int screenHeight) {
        String text = percent(box.scale);
        float textW = UxRender.width(UxRender.LIGHT18, text);
        float w = textW + 20;
        float h = 24;
        float x = box.x + box.width + 8 + w <= screenWidth ? box.x + box.width + 8 : box.x - 8 - w;
        float y = Math.max(2, Math.min(screenHeight - h - 2, box.y + (box.height - h) / 2.0F));
        x = Math.max(2, Math.min(screenWidth - w - 2, x));
        UxRender.shadow(x, y, w, h, h / 2, 8, 2, 0.18F);
        UxRender.round(x, y, w, h, h / 2, 0xFFFFFFFF);
        UxRender.text(UxRender.LIGHT18, x + 10, y + (h - UxRender.height(UxRender.LIGHT18)) / 2.0F, text, ACCENT);
    }

    private void drawResetButton(int screenWidth, int y) {
        float textW = UxRender.width(UxRender.LIGHT14, resetAllLabel());
        int w = (int) textW + 32;
        int h = 26;
        int x = (screenWidth - w) / 2;
        boolean hovered = !this.confirming && this.mouseX >= x && this.mouseY >= y && this.mouseX < x + w && this.mouseY < y + h;
        UxRender.shadow(x, y, w, h, h / 2.0F, 8, 2, 0.15F);
        UxRender.round(x, y, w, h, h / 2.0F, hovered ? 0xFFFFFFFF : 0xF0FFFFFF);
        UxRender.textCentered(UxRender.LIGHT14, x + w / 2.0F, y + (h - UxRender.height(UxRender.LIGHT14)) / 2.0F, resetAllLabel(),
                hovered ? ACCENT : UxRender.alpha(UxRender.TEXT, 0.75F));
        this.resetButton = new int[] {x, y, w, h};
    }

    /** "Reset to Jello defaults?" on a small white card; Cancel / Reset (Enter / Esc work too). */
    private void drawConfirm(int screenWidth, int screenHeight, float a) {
        RenderUtil.drawRect(0.0F, 0.0F, (float) screenWidth, (float) screenHeight, UxRender.alpha(0xFF000000, 0.25F * a));
        int w = Math.min(380, screenWidth - 40);
        int h = 150;
        int x = (screenWidth - w) / 2;
        int y = (screenHeight - h) / 2;
        float lift = (1.0F - a) * 8.0F;
        UxRender.panel(x, y + lift, w, h, 14, a);
        UxRender.text(UxRender.LIGHT25, x + 24, y + lift + 20, JelloText.t("hud.editor.resetTitle", "Reset the HUD?"), UxRender.alpha(UxRender.TEXT, 0.9F * a));
        UxRender.textFit(UxRender.LIGHT14, x + 24, y + lift + 56, JelloText.t("hud.editor.resetBody1", "Every element goes back to its default place, size,"), w - 48, UxRender.alpha(UxRender.TEXT, 0.6F * a));
        UxRender.textFit(UxRender.LIGHT14, x + 24, y + lift + 74, JelloText.t("hud.editor.resetBody2", "layer and shown state. This can't be undone."), w - 48, UxRender.alpha(UxRender.TEXT, 0.6F * a));
        int bh = 30;
        int by = y + h - bh - 18;
        int resetW = UxRender.width(UxRender.LIGHT14, JelloText.t("hud.editor.reset", "Reset")) + 36;
        int cancelW = UxRender.width(UxRender.LIGHT14, JelloText.t("hud.editor.cancel", "Cancel")) + 36;
        int rx = x + w - 24 - resetW;
        int cx = rx - 10 - cancelW;
        boolean overReset = this.mouseX >= rx && this.mouseY >= by && this.mouseX < rx + resetW && this.mouseY < by + bh;
        boolean overCancel = this.mouseX >= cx && this.mouseY >= by && this.mouseX < cx + cancelW && this.mouseY < by + bh;
        UxRender.round(cx, by + lift, cancelW, bh, bh / 2.0F, UxRender.alpha(UxRender.TEXT, (overCancel ? 0.10F : 0.06F) * a));
        UxRender.textCentered(UxRender.LIGHT14, cx + cancelW / 2.0F, by + lift + (bh - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("hud.editor.cancel", "Cancel"), UxRender.alpha(UxRender.TEXT, 0.7F * a));
        UxRender.round(rx, by + lift, resetW, bh, bh / 2.0F, UxRender.alpha(ACCENT, (overReset ? 1.0F : 0.9F) * a));
        UxRender.textCentered(UxRender.LIGHT14, rx + resetW / 2.0F, by + lift + (bh - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("hud.editor.reset", "Reset"), UxRender.alpha(0xFFFFFFFF, a));
        this.confirmCancel = new int[] {cx, by, cancelW, bh};
        this.confirmReset = new int[] {rx, by, resetW, bh};
    }

    private static void outline(int x, int y, int width, int height, int color) {
        RenderUtil.drawRect((float) x, (float) y, (float) (x + width), (float) (y + 1), color);
        RenderUtil.drawRect((float) x, (float) (y + height - 1), (float) (x + width), (float) (y + height), color);
        RenderUtil.drawRect((float) x, (float) (y + 1), (float) (x + 1), (float) (y + height - 1), color);
        RenderUtil.drawRect((float) (x + width - 1), (float) (y + 1), (float) (x + width), (float) (y + height - 1), color);
    }
}
