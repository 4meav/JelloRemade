package com.mentalfrostbyte.jello.gui.base.elements.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;

import java.util.ArrayList;
import java.util.List;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Editor for a {@code StringListSetting} (new in the port). Same frame as {@link RegistryPicker}: a text field on top
 * and a scroll view of module-list rows below. Enter adds the field's text (trimmed, once); clicking a row removes it,
 * which the mark at the row's right end shows.
 */
public class StringListEditor extends Element {
    private static final int TEXT_INDENT = 12;
    private static final String REMOVE_MARK = "×";

    private final List<String> values = new ArrayList<>();
    private final TextField input;
    private ScrollableContentPanel list;

    public StringListEditor(CustomGuiScreen parent, String name, int x, int y, int width, int height, List<String> values) {
        super(parent, name, x, y, width, height, false);
        this.values.addAll(values);
        this.addToList(this.input = new TextField(this, "textbox", 0, 0, width, 32, TextField.field20741, "", JelloText.t("screens.stringList.add", "Add..."), ResourceRegistry.JelloLightFont14));
        this.input.setFont(ResourceRegistry.JelloLightFont18);
        this.rebuild();
    }

    public List<String> getValues() {
        return this.values;
    }

    /** Replaces the list (a profile or config load); does nothing when it is unchanged. */
    public void setValues(List<String> values) {
        if (!this.values.equals(values)) {
            this.values.clear();
            this.values.addAll(values);
            this.rebuild();
        }
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && this.input.isFocused()) {
            String text = this.input.getText().trim();
            this.input.setText("");
            if (!text.isEmpty() && !this.values.contains(text)) {
                this.values.add(text);
                this.rebuild();
                this.callUIHandlers();
            }
        }
    }

    private void remove(String value) {
        if (this.values.remove(value)) {
            this.rebuild();
            this.callUIHandlers();
        }
    }

    private void rebuild() {
        // Deferred: a row click arrives while the scroll view walks its rows.
        this.runThisOnDimensionUpdate(() -> {
            if (this.list != null) {
                this.removeChildren(this.list);
            }

            this.addToList(this.list = new ScrollableContentPanel(this, "scrollview", 0, 40, this.widthA, this.heightA - 40));
            int y = 0;
            for (int i = 0; i < this.values.size(); i++) {
                this.list.addToList(new Row(this.list.getButton(), "row" + i, 0, y, this.widthA, RegistryPicker.ROW, this.values.get(i)));
                y += RegistryPicker.ROW;
            }
        });
    }

    private final class Row extends Button {
        private final String value;

        Row(CustomGuiScreen parent, String name, int x, int y, int width, int height, String value) {
            super(parent, name, x, y, width, height, RegistryPicker.rowColors(false), RegistryPicker.fit(value, width - TEXT_INDENT - 24), RegistryPicker.ROW_FONT);
            this.value = value;
            this.method13034(TEXT_INDENT);
            this.onClick((screen, mouseButton) -> {
                if (mouseButton == 0) {
                    StringListEditor.this.remove(this.value);
                }
            });
        }

        @Override
        public void draw(float partialTicks) {
            super.draw(partialTicks);
            // super.draw leaves the row's own translation applied, so this is in row coordinates.
            GuiUx.text(
                    RegistryPicker.ROW_FONT,
                    (float) (this.getWidthA() - 18),
                    (float) (this.getHeightA() / 2),
                    REMOVE_MARK,
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), (this.method13298() ? 0.8F : 0.35F) * partialTicks),
                    FontSizeAdjust.field14488,
                    FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
            );
        }
    }
}
