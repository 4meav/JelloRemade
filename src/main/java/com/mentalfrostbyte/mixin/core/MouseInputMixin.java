package com.mentalfrostbyte.mixin.core;

import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.action.EventMouse;
import com.mentalfrostbyte.jello.event.impl.game.action.EventMouseHover;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.AltTap;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.sdhq.eventBus.EventBus;

/**
 * Mouse events and mouse binds (old {@code MouseHelper#mouseButtonCallback} and {@code #scrollCallback}). Buttons in
 * the events are the old GLFW indices (0 left, 1 right, 2 middle, 3+ side buttons), converted from the SDL button.
 * <ul>
 *   <li>No screen open: a release fires {@link EventMouseHover}, a press toggles the binds of non-left/right buttons
 *   and fires {@link EventKeyPress}; cancel swallows the click.</li>
 *   <li>Scroll fires {@link EventMouse} unless a Sigma screen is open; cancel swallows the scroll.</li>
 * </ul>
 */
@Mixin(MouseHandler.class)
public abstract class MouseInputMixin {

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void sigma$mouseButton(long handle, MouseButtonInfo buttonInfo, int action, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        if (action != 0) {
            AltTap.cancel();
        }

        if (handle == 0L || handle != minecraft.getWindow().handle() || minecraft.gui.screen() != null) {
            return;
        }

        String keyName = InputConstants.Type.MOUSE.getOrCreate(buttonInfo.button()).getName();
        int button = KeyManager.toGlfwKey(keyName);
        if (action == 0) {
            EventMouseHover event = new EventMouseHover(button);
            EventBus.call(event);
            if (event.isCancelled()) {
                ci.cancel();
            }
        } else {
            if (button > 1) {
                KeyManager.dispatchPress(keyName);
                if (minecraft.gui.screen() != null) {
                    // A screen bind opened a screen: don't click into it with the same press.
                    ci.cancel();
                    return;
                }
            }

            EventKeyPress event = new EventKeyPress(button, action == 2, null);
            EventBus.call(event);
            if (event.isCancelled()) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void sigma$scroll(long handle, double xoffset, double yoffset, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        AltTap.cancel();
        if (handle == 0L || handle != minecraft.getWindow().handle() || minecraft.gui.screen() instanceof SigmaScreenHost) {
            return;
        }

        EventMouse event = new EventMouse(yoffset);
        EventBus.call(event);
        if (event.isCancelled()) {
            ci.cancel();
        }
    }
}
