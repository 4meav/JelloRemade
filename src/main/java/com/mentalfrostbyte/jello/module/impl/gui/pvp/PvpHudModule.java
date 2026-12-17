package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Base of the Jello Legit PvP HUD modules: a module that owns one movable {@link SigmaHudElement} (a translucent
 * box in the KeyStrokes style) listing {@link Row}s. The module's own on/off switch shows or hides the box; the HUD
 * editor moves it. Subclasses only supply the rows. They read information the player can already see (own stats,
 * own inventory, own effects), nothing more.
 */
public abstract class PvpHudModule extends Module {
    public static final String BACKGROUND = "Background";
    /** Pass as the anchor to stack the box in the left module column ({@link com.mentalfrostbyte.jello.hud.HudColumn}). */
    public static final SigmaHudElement.Anchor LEFT_COLUMN = null;

    private final PvpHudElement element;

    protected PvpHudModule(String name, String description, String hudId, SigmaHudElement.Anchor anchor, int offsetX, int offsetY) {
        super(ModuleCategory.GUI, name, description);
        this.registerSetting(new BooleanSetting(BACKGROUND, "Draw the translucent box behind the text", true));
        this.element = new PvpHudElement(this, hudId, anchor, offsetX, offsetY);
        HudRegistry.register(this.element);
    }

    /**
     * One line (or, when {@link #horizontal()}, one cell) of the box.
     *
     * @param icon   an item drawn before the text, or null
     * @param swatch ARGB colour dot drawn before the text, or 0 for none (used when there is no item)
     * @param detail text in a dimmer white after {@code text}, or null
     * @param bar    0..1 fill of a bar under the row, or a negative value for none
     */
    public record Row(ItemStack icon, int swatch, String text, String detail, float bar) {
        public static Row text(String text) {
            return new Row(null, 0, text, null, -1.0F);
        }

        public static Row text(String text, String detail) {
            return new Row(null, 0, text, detail, -1.0F);
        }

        public static Row item(ItemStack icon, String text, String detail, float bar) {
            return new Row(icon, 0, text, detail, bar);
        }

        public static Row swatch(int argb, String text, String detail) {
            return new Row(null, argb, text, detail, -1.0F);
        }
    }

    /** The live rows; empty draws nothing. Called every frame (twice: size, then drawing). */
    protected abstract List<Row> rows();

    /** Sample rows for the HUD editor, also the size while there are no live rows (so the box can be grabbed). */
    protected abstract List<Row> sampleRows();

    /** The default x offset from the anchor; override for a place that follows the window or GUI scale. */
    protected int defaultOffsetX(int declared) {
        return declared;
    }

    protected int defaultOffsetY(int declared) {
        return declared;
    }

    /** True lays the rows out left to right instead of top to bottom. */
    protected boolean horizontal() {
        return false;
    }

    protected boolean hasBackground() {
        return this.getBooleanValueFromSettingName(BACKGROUND);
    }

    /** The HUD element id, saved in hud.json. */
    public String hudId() {
        return this.element.id();
    }
}
