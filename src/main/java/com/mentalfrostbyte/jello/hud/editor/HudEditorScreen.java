package com.mentalfrostbyte.jello.hud.editor;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.elements.TextElement;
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

    private record Box(SigmaHudElement element, int x, int y, int width, int height, boolean shown) {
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
            int width = size.width() > 0 ? size.width() : PLACEHOLDER_WIDTH;
            int height = size.height() > 0 ? size.height() : PLACEHOLDER_HEIGHT;
            int x;
            int y;
            if (element instanceof ModuleHudElement module) {
                x = module.currentX();
                y = module.currentY();
            } else {
                x = layout.resolveX(screenWidth, width);
                y = layout.resolveY(screenHeight, height);
            }
            boxes.add(new Box(element, x, y, width, height, layout.shown()));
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

        List<Box> boxes = this.boxes();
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
                    this.openTextField(hit, text);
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
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            // Like every Sigma screen (the host leaves Escape to them): save, then close.
            this.dragging = null;
            HudLayoutStore.save();
            Minecraft.getInstance().gui.setScreen(null);
            return;
        }
        if (this.selected == null || this.dragging != null) {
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
                HudLayout.placedAt(x, y, box.width, box.height, HudState.width(), HudState.height(), current.layer(), current.shown()));
    }

    private void toggleShown(Box box) {
        HudLayout current = HudLayoutStore.get(box.element);
        HudLayout layout = box.element instanceof ModuleHudElement && HudLayoutStore.getOverride(box.element.id()) == null
                // Hiding an unmoved module must not move it: keep it at its 1.16 place.
                ? HudLayout.placedAt(box.x, box.y, box.width, box.height, HudState.width(), HudState.height(), current.layer(), !current.shown())
                : new HudLayout(current.anchor(), current.offsetX(), current.offsetY(), current.layer(), !current.shown());
        HudLayoutStore.set(box.element.id(), layout);
        HudLayoutStore.save();
    }

    private void relayer(Box box, int delta) {
        HudLayout current = HudLayoutStore.get(box.element);
        if (box.element instanceof ModuleHudElement) {
            // Module elements draw from their 1.16 events, in module order; a layer has no effect on them.
            return;
        }
        HudLayoutStore.set(box.element.id(),
                new HudLayout(current.anchor(), current.offsetX(), current.offsetY(), current.layer() + delta, current.shown()));
    }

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
            String text = label.element.displayName() + (label.shown ? "" : " (hidden)");
            int textWidth = ResourceRegistry.JelloLightFont14.getWidth(text);
            int textY = label.y >= 18 ? label.y - 17 : label.y + label.height + 3;
            RenderUtil.drawRect((float) label.x, (float) textY, (float) (label.x + textWidth + 8), (float) (textY + 15), 0xA0000000);
            RenderUtil.drawString(ResourceRegistry.JelloLightFont14, (float) (label.x + 4), (float) textY, text, 0xFFFFFFFF);
        }

        String help = this.textField != null
                ? "Placeholders: " + TextElement.PLACEHOLDERS + " · Enter or Esc to finish"
                : "Drag to move · Right-click hide · Middle-click / R reset · Arrows nudge · PgUp/PgDn layer · Double-click Text to edit · Esc to close";
        int helpWidth = ResourceRegistry.JelloLightFont14.getWidth(help);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont14, (float) ((screenWidth - helpWidth) / 2), (float) (screenHeight - 24), help, 0xC0FFFFFF);

        super.draw(partialTicks);
    }

    private static void outline(int x, int y, int width, int height, int color) {
        RenderUtil.drawRect((float) x, (float) y, (float) (x + width), (float) (y + 1), color);
        RenderUtil.drawRect((float) x, (float) (y + height - 1), (float) (x + width), (float) (y + height), color);
        RenderUtil.drawRect((float) x, (float) (y + 1), (float) (x + 1), (float) (y + height - 1), color);
        RenderUtil.drawRect((float) (x + width - 1), (float) (y + 1), (float) (x + width), (float) (y + height - 1), color);
    }
}
