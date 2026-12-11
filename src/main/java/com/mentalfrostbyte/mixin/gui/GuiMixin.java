package com.mentalfrostbyte.mixin.gui;

import com.mentalfrostbyte.jello.managers.GuiManager;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Screen and overlay replacement (old client: the {@code displayGuiScreen} hook into
 * {@code GuiManager} and the loading-screen swap).
 */
@Mixin(Gui.class)
public abstract class GuiMixin {

    /** A screen passed to {@code setScreen}: the vanilla title screen or a Sigma holder screen. */
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen sigma$replaceScreen(Screen screen) {
        return GuiManager.replaceVanillaScreen(screen);
    }

    /**
     * {@code setScreen(null)} picks its own fallback (a new {@code TitleScreen} with no level, the
     * death screen, or the restored chat screen) and stores it into the parameter; that one is
     * replaced the same way.
     */
    @ModifyVariable(method = "setScreen", at = @At("STORE"), argsOnly = true)
    private Screen sigma$replaceFallbackScreen(Screen screen) {
        return GuiManager.replaceVanillaScreen(screen);
    }

    @ModifyVariable(method = "setOverlay", at = @At("HEAD"), argsOnly = true)
    private Overlay sigma$replaceOverlay(Overlay overlay) {
        return GuiManager.replaceVanillaOverlay(overlay);
    }
}
