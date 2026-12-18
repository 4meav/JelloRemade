package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels;

import com.mentalfrostbyte.jello.i18n.ModuleText;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.newdawn.slick.TrueTypeFont;

/**
 * The note beside a plugin's module in the ClickGUI, after the pointer rests on its row: "From the Trail Plus plugin" and
 * the module's description. The row reports the hover ({@link #hover}); the ClickGUI draws the note over everything at
 * the end of its frame ({@link #draw}).
 */
public final class PluginBadge {
    private static final long DELAY_MS = 350L;
    private static final long FADE_MS = 120L;

    private static Module module;
    private static LoadedPlugin plugin;
    private static int mouseX;
    private static int mouseY;
    private static long since;
    private static long seen;

    private PluginBadge() {
    }

    static void hover(Module hovered, LoadedPlugin owner, int x, int y) {
        long now = Util.getMillis();
        if (hovered != module || now - seen > 100L) {
            since = now;
        }
        module = hovered;
        plugin = owner;
        mouseX = x;
        mouseY = y;
        seen = now;
    }

    /** Draws the note while a plugin module's row is under the pointer; {@code alpha} is the ClickGUI's fade. */
    public static void draw(float alpha) {
        long now = Util.getMillis();
        if (module == null || now - seen > 100L || now - since < DELAY_MS) {
            return;
        }
        float a = alpha * Math.min(1.0F, (now - since - DELAY_MS) / (float) FADE_MS);
        TrueTypeFont font = ResourceRegistry.JelloLightFont18;
        String name = plugin.info().name();
        // "From the Trail Plus plugin", but not "From the Example Plugin plugin"
        String title = name.toLowerCase(Locale.ROOT).endsWith("plugin") ? JelloText.t("clickgui.plugin.from", "From {0}", name)
                : JelloText.t("clickgui.plugin.fromThe", "From the {0} plugin", name);
        String description = ModuleText.description(module);
        int icon = 16;
        int padX = 14;
        int padY = 10;
        int lineGap = 3;
        int titleW = icon + 8 + GuiUx.width(font, title);
        int w = Math.max(titleW, description.isEmpty() ? 0 : GuiUx.width(font, description)) + 2 * padX;
        int h = 2 * padY + font.getHeight() + (description.isEmpty() ? 0 : lineGap + font.getHeight());
        int screenW = Minecraft.getInstance().getWindow().getScreenWidth();
        int screenH = Minecraft.getInstance().getWindow().getScreenHeight();
        int x = Math.min(mouseX + 16, screenW - w - 8);
        int y = Math.min(mouseY + 14, screenH - h - 8);
        GuiUx.shadow(x, y, w, h, 10.0F, 0.25F * a);
        GuiUx.round(x, y, w, h, 10.0F, GuiUx.alpha(0xEB141820, a));
        int white = GuiUx.alpha(0xFFFFFFFF, a);
        UxIcons.PUZZLE.draw(x + padX + icon / 2.0F, y + padY + font.getHeight() / 2.0F, icon, white);
        GuiUx.text(font, x + padX + icon + 8, y + padY, title, white);
        if (!description.isEmpty()) {
            GuiUx.text(font, x + padX, y + padY + font.getHeight() + lineGap, description, GuiUx.alpha(0xFFFFFFFF, 0.8F * a));
        }
    }
}
