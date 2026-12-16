package com.mentalfrostbyte.mixin.core;

import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.action.EventMouseHover;
import com.mentalfrostbyte.jello.gui.impl.jello.AltTap;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.sdhq.eventBus.EventBus;

/**
 * Keyboard events and key binds (old {@code KeyboardListener#onKeyEvent}). Key codes in {@link EventKeyPress} and
 * {@link EventMouseHover} stay the old GLFW codes, converted from the SDL key's name, so module code keeps comparing
 * against GLFW constants.
 * <ul>
 *   <li>No screen open: a press toggles binds ({@link KeyManager#dispatchPress}; not on key repeat, unlike before),
 *   then press or repeat fires {@link EventKeyPress}; cancel swallows the key. A release fires
 *   {@link EventMouseHover} (misnamed: the old key-release event).</li>
 *   <li>Chat open: TAB fires {@link EventKeyPress} first; cancel swallows it.</li>
 *   <li>Sigma screens are vanilla screens now, so they get their keys through vanilla.</li>
 * </ul>
 */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardInputMixin {

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void sigma$keyPress(long handle, int action, KeyEvent event, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        if (handle == 0L || handle != minecraft.getWindow().handle()) {
            return;
        }

        String keyName = InputConstants.getKey(event).getName();
        AltTap.onKey(keyName, action, event);
        Screen screen = minecraft.gui.screen();
        if (screen != null) {
            if (screen instanceof ChatScreen && "key.keyboard.tab".equals(keyName) && action != 0
                    && sigma$fireKeyPress(keyName, action)) {
                ci.cancel();
            }
            return;
        }

        if (action == 1 || action == 2) {
            if (action == 1) {
                KeyManager.dispatchPress(keyName, event.hasControlDown());
                if (minecraft.gui.screen() != null) {
                    // A screen bind opened a screen: vanilla would hand this same press to it (and the ClickGUI closes).
                    ci.cancel();
                    return;
                }
            }
            if (sigma$fireKeyPress(keyName, action)) {
                ci.cancel();
            }
        } else if (action == 0) {
            EventBus.call(new EventMouseHover(KeyManager.toGlfwKey(keyName)));
        }
    }

    /** Fires {@link EventKeyPress}; true when it was cancelled. */
    private static boolean sigma$fireKeyPress(String keyName, int action) {
        EventKeyPress event = new EventKeyPress(KeyManager.toGlfwKey(keyName), action == 2, null);
        EventBus.call(event);
        return event.isCancelled();
    }
}
