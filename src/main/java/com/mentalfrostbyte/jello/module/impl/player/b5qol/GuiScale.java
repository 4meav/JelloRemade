package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.mixin.b5qol.AbstractContainerScreenSizeAccessor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.jspecify.annotations.Nullable;

/**
 * GUI Scale: inventory and container screens, and the hotbar with its bars, each at their own size next to the game's
 * GUI scale (which stays a whole number, so everything else keeps its size). Chat has its own size in the game's Chat
 * Settings. Drawn scaled, with the mouse mapped onto the scaled screen.
 */
public class GuiScale extends Module {
    private final NumberSetting<Float> inventory;
    private final NumberSetting<Float> hud;

    /** The size the screen being drawn now is drawn at; 1 outside a scaled screen. Render thread only. */
    private static float drawing = 1.0F;

    public GuiScale() {
        super(ModuleCategory.GUI, "GuiScale", "Inventory screens and the hotbar at their own size");
        this.registerSetting(this.inventory = new NumberSetting<>("Inventory scale", "Inventory and container screens, as a share of your GUI scale", 1.0F, 0.5F, 1.5F, 0.05F));
        this.registerSetting(this.hud = new NumberSetting<>("HUD scale", "The hotbar, hearts, food and experience bar, as a share of your GUI scale", 1.0F, 0.5F, 1.5F, 0.05F));
    }

    private static @Nullable GuiScale active() {
        Client client = Client.getInstance();
        if (client == null || client.moduleManager == null) {
            return null;
        }
        Module module = client.moduleManager.getModuleMap().get(GuiScale.class);
        return module instanceof GuiScale scale && scale.isEnabled() ? scale : null;
    }

    /** The size {@code screen} is drawn at: 1 unless it is a container screen and an inventory scale is set. */
    public static float inventory(@Nullable Screen screen) {
        GuiScale module = active();
        if (module == null || !(screen instanceof AbstractContainerScreen<?> container)) {
            return 1.0F;
        }
        float wanted = Math.round(module.inventory.getCurrentValue() * 100.0F) / 100.0F;
        AbstractContainerScreenSizeAccessor size = (AbstractContainerScreenSizeAccessor) container;
        return GuiScaleMath.fit(wanted, screen.width, screen.height, size.jello$imageWidth(), size.jello$imageHeight());
    }

    /** The size the hotbar and its bars are drawn at. */
    public static float hud() {
        GuiScale module = active();
        return module == null ? 1.0F : Math.round(module.hud.getCurrentValue() * 100.0F) / 100.0F;
    }

    /** Set by the screen mixin around a scaled screen, so pictures in it (the player, the enchanting book) follow. */
    public static void setDrawing(float scale) {
        drawing = scale;
    }

    public static float drawing() {
        return drawing;
    }
}
