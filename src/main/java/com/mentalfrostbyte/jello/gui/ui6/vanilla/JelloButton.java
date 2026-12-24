package com.mentalfrostbyte.jello.gui.ui6.vanilla;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * A button Jello adds to a vanilla screen. Behaviour, focus and narration are vanilla's; Jello 6 draws it on UI 6,
 * Jello 5 keeps vanilla's sprite and label.
 */
public final class JelloButton extends Button {
    /** The key shown after the label, for the one button filled with the accent; null for a plain one. */
    private final @Nullable Supplier<String> key;

    public JelloButton(int x, int y, int width, int height, Component message, OnPress onPress) {
        this(x, y, width, height, message, null, onPress);
    }

    public JelloButton(int x, int y, int width, int height, Component message, @Nullable Supplier<String> key, OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.key = key;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        if (VanillaUi.six()) {
            VanillaUi.draw(graphics, c -> {
                if (this.key != null) {
                    VanillaUi.accentButton(c, this, this.key.get());
                } else {
                    VanillaUi.button(c, this);
                }
            });
        } else {
            this.extractDefaultSprite(graphics);
            this.extractDefaultLabel(graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE));
        }
    }
}
