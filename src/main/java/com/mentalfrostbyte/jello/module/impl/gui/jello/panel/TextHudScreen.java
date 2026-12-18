package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.ActionButton;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.hud.elements.TextElement;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;

import java.util.ArrayList;
import java.util.List;

/** The Text HUD's editor: up to eight numbered lines and the names that can be put into them. */
public class TextHudScreen extends JelloCardScreen {
    private static final int FIRST = 52;
    private static final int ROW = 36;
    private static final int ADD_Y = FIRST + TextHud.MOST_LINES * ROW + 2;
    private static final int CHIPS_Y = ADD_Y + 34;

    private final TextHud module = Client.getInstance().moduleManager.getModuleByClass(TextHud.class);
    private final List<TextField> fields = new ArrayList<>();
    private final List<CustomGuiScreen> removes = new ArrayList<>();
    private final CustomGuiScreen addLine;
    private int count;
    /** The line a chip goes into: the one typed in last. */
    private int current;

    public TextHudScreen() {
        super("Text HUD", "Text HUD", 760, 560, 0);
        int width = this.card.getWidthA();
        List<String> lines = this.module.lines();
        this.count = Math.max(1, lines.size());
        add(this.card, new Notes(this.card));
        for (int i = 0; i < TextHud.MOST_LINES; i++) {
            int index = i;
            TextField field = new TextField(this.card, "line" + i, 62, FIRST + i * ROW, width - 130, 30, TextField.field20741,
                    i < lines.size() ? lines.get(i) : "", JelloText.t("modtext.texthud.lineHint", "A line of text"), ResourceRegistry.JelloLightFont18);
            field.setRoundedThingy(false);
            field.addChangeListener(changed -> this.save());
            add(this.card, field);
            this.fields.add(field);
            TextButton remove = new TextButton(this.card, "remove" + i, width - 52, FIRST + i * ROW + 4, 24, 22, ColorHelper.field27961,
                    "✕", ResourceRegistry.JelloLightFont18);
            add(this.card, remove).onClick((screen, button) -> this.removeLine(index));
            this.removes.add(remove);
        }
        TextButton adding = new TextButton(this.card, "add", 62, ADD_Y, GuiUx.width(ResourceRegistry.JelloLightFont18, JelloText.t("modtext.texthud.addLine", "+ Add line")), 22,
                ColorHelper.field27961, JelloText.t("modtext.texthud.addLine", "+ Add line"), ResourceRegistry.JelloLightFont18);
        add(this.card, adding).onClick((screen, button) -> {
            if (this.count < TextHud.MOST_LINES) {
                this.fields.get(this.count).setText("");
                this.current = this.count++;
                this.save();
            }
        });
        this.addLine = adding;

        this.chips(width);
        add(this.card, new ActionButton(this.card, "done", width - 150, this.card.getHeightA() - 56, 120, 36, ActionButton.BLUE, JelloText.t("modtext.texthud.done", "Done"),
                ResourceRegistry.JelloLightFont18)).onClick((screen, button) -> this.close());
    }

    /** A link for every name, wrapped to the card's width. */
    private void chips(int width) {
        String names = TextElement.PLACEHOLDERS + " " + TextElement.MORE_PLACEHOLDERS;
        int x = 92;
        int y = CHIPS_Y;
        for (String name : names.split(" ")) {
            int w = GuiUx.width(ResourceRegistry.JelloLightFont14, name);
            if (x + w > width - 30) {
                x = 92;
                y += 24;
            }
            add(this.card, new TextButton(this.card, "chip" + name, x, y, w, 20, ColorHelper.field27961, name, ResourceRegistry.JelloLightFont14))
                    .onClick((screen, button) -> this.insert(name));
            x += w + 16;
        }
    }

    private void insert(String name) {
        TextField field = this.fields.get(Math.min(this.current, this.count - 1));
        field.setText(field.getText() + name);
        this.save();
    }

    private void removeLine(int index) {
        if (this.count <= 1) {
            this.fields.get(0).setText("");
        } else {
            for (int i = index; i < this.count - 1; i++) {
                this.fields.get(i).setText(this.fields.get(i + 1).getText());
            }
            this.fields.get(--this.count).setText("");
        }
        this.current = Math.min(this.current, this.count - 1);
        this.save();
    }

    private void save() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < this.count; i++) {
            lines.add(this.fields.get(i).getText());
        }
        this.module.setLines(lines);
    }

    @Override
    protected void onClose() {
        this.save();
        Client.getInstance().saveClientData();
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        for (int i = 0; i < this.fields.size(); i++) {
            TextField field = this.fields.get(i);
            field.setSelfVisible(i < this.count);
            this.removes.get(i).setSelfVisible(i < this.count);
            if (field.isFocused() && i < this.count) {
                this.current = i;
            }
        }
        this.addLine.setSelfVisible(this.count < TextHud.MOST_LINES);
    }

    /** The words on the card that are not clicked. */
    private class Notes extends Element {
        Notes(CustomGuiScreen parent) {
            super(parent, "notes", 0, 0, parent.getWidthA(), parent.getHeightA(), false);
            this.setListening(false);
        }

        @Override
        public void draw(float partialTicks) {
            int x = this.xA;
            int y = this.yA;
            JelloDraw.note(x + 30, y + 20, JelloText.t("modtext.texthud.intro", "Type anything. Names in braces are filled in live."), partialTicks);
            for (int i = 0; i < TextHudScreen.this.count; i++) {
                GuiUx.round(x + 56, y + FIRST + i * ROW, this.widthA - 120, ROW - 6, 8,
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.06F * partialTicks));
                GuiUx.text(ResourceRegistry.JelloLightFont18, x + 34, y + FIRST + i * ROW + 4, Integer.toString(i + 1),
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.45F * partialTicks));
            }
            JelloDraw.note(x + 30, y + CHIPS_Y + 2, JelloText.t("modtext.texthud.insert", "Insert"), partialTicks);
            super.draw(partialTicks);
        }
    }
}
