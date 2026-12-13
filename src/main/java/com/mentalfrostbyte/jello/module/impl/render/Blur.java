package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.gui.host.MenuBlur;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New P1 parity module (no upstream code): the Jello blur pass ({@code RenderUtil2.blurActive}/{@code blurRadius}, the
 * same blur as the ClickGUI and "Menu Blur") behind the in-world screens that 26.3 leaves sharp: chat, and the death
 * screen if asked. Pause and container screens are Menu Blur's, and Sigma screens run their own blur; this module
 * leaves both alone. The blur fades in and out on the snappy spring Menu Blur uses. Runs at the world pass, as Menu
 * Blur does. "Menus" (off by default) also blurs behind the pause menu, inventory and containers when Menu Blur does
 * not already (it is off, or the client mode is not Jello); where Menu Blur covers a screen, this module still leaves it
 * alone.
 */
public class Blur extends Module {
    private final Spring level = new Spring(Spring.SNAPPY, 0.0F);
    /** The blur flag is on because of this module. */
    private boolean owns;

    public Blur() {
        super(ModuleCategory.RENDER, "Blur", "Blurs the background behind screens");
        this.registerSetting(new BooleanSetting("Chat", "Blur the world behind the chat", true));
        this.registerSetting(new BooleanSetting("Death screen", "Blur the world behind the death screen", false));
        this.registerSetting(new BooleanSetting("Menus", "Blur the world behind the pause menu, inventory and containers, also where Menu Blur is off", false));
        this.registerSetting(new NumberSetting<Integer>("Radius", "How strong the blur is", 20.0F, 2.0F, 40.0F, 1.0F));
    }

    @Override
    public void onDisable() {
        this.drop(true);
    }

    @EventTarget
    public void onWorldPass(EventRender3D event) {
        Screen screen = mc.gui.screen();
        if (SigmaScreenHost.current() != null || MenuBlur.holds() || MenuBlur.covers(screen)) {
            // Someone else's blur: hand it over as it is.
            this.drop(false);
            return;
        }

        if (this.owns && !RenderUtil2.blurActive) {
            // Reset by someone else (the guard on a screen change): pick up again from nothing.
            this.drop(false);
        }

        boolean on = this.covers(screen);
        if (!this.owns) {
            if (!on || RenderUtil2.blurActive) {
                return;
            }
            this.owns = true;
        }

        this.level.setTarget(on ? 1.0F : 0.0F, Spring.SNAPPY);
        int radius = Math.round(this.level.get01() * this.getNumberValueBySettingName("Radius"));
        if (!on && radius <= 0) {
            this.drop(true);
            return;
        }

        RenderUtil2.blurActive = true;
        RenderUtil2.blurRadius = radius;
    }

    private boolean covers(@Nullable Screen screen) {
        if (mc.level == null || !(mc.getCameraEntity() instanceof Player) || !RenderUtil2.guiBlurSetting.getAsBoolean()) {
            return false;
        }

        return screen instanceof ChatScreen && this.getBooleanValueFromSettingName("Chat")
                || screen instanceof DeathScreen && this.getBooleanValueFromSettingName("Death screen")
                || (screen instanceof PauseScreen pause && pause.showsPauseMenu() || screen instanceof AbstractContainerScreen<?>)
                && this.getBooleanValueFromSettingName("Menus");
    }

    private void drop(boolean clearBlur) {
        if (this.owns && clearBlur) {
            RenderUtil2.resetShaders();
        }
        this.owns = false;
        this.level.snapTo(0.0F);
    }
}
