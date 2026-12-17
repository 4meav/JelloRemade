package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.elements.TextElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;

import java.util.ArrayList;
import java.util.List;

/**
 * Your own lines of text with live values. It draws through the HUD editor's Text element ({@link TextElement}), which
 * this module switches on and gives more lines; double-clicking the element there opens the same editor.
 */
public class TextHud extends Module {
    public static final int MOST_LINES = 8;
    private static final String EDIT = "Edit text";

    private final StringListSetting lines = new StringListSetting("Lines", "The text, one entry a line; names in braces are filled in",
            "{fps} FPS · {ping} ms", "{biome} · {facing}", "X {x} Y {y} Z {z} · {time}");

    public TextHud() {
        super(ModuleCategory.GUI, "Text HUD", "Your own lines, with live values");
        this.setAvailableOnClassic(false);
        this.registerSetting(this.lines);
        this.registerSetting(new ModeSetting("Align", "Which side the lines line up on", 0, "Right", "Left", "Centre"));
        this.registerSetting(new NumberSetting<Float>("Size", "Text size", 18.0F, 12.0F, 36.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Background", "Draws a card behind the lines", true));
        BooleanSetting edit = new BooleanSetting(EDIT, "Opens the editor", false);
        // A checkbox used as a button: it opens the editor and clears itself.
        edit.addObserver(setting -> {
            if (Boolean.TRUE.equals(setting.getCurrentValue())) {
                edit.setCurrentValue(false);
                mc.execute(TextHud::openEditor);
            }
        });
        this.registerSetting(edit);
        ServerClock.start();
        KillTracker.start();
    }

    public static void openEditor() {
        Client.getInstance().guiManager.handleScreen(new TextHudScreen());
    }

    /** A line set in the HUD editor before this module existed becomes the first line. */
    @Override
    public void onEnable() {
        String old = HudLayoutStore.getText(TextElement.ID);
        if (old != null && !old.isBlank() && this.lines.getCurrentValue().equals(this.lines.getDefaultValue())) {
            this.setLines(List.of(old));
        }
    }

    public List<String> lines() {
        List<String> all = this.lines.getCurrentValue();
        return all.size() > MOST_LINES ? all.subList(0, MOST_LINES) : all;
    }

    public void setLines(List<String> lines) {
        this.lines.setCurrentValue(new ArrayList<>(lines));
    }

    /** The lines with their values filled in, blank ones left out. */
    public List<String> filled() {
        List<String> filled = new ArrayList<>();
        for (String line : this.lines()) {
            String text = TextElement.apply(line);
            if (!text.isBlank()) {
                filled.add(text);
            }
        }
        return filled;
    }
}
