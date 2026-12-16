package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code player/InvMove}. It keeps its 1.16 name and ClickGUI row (parity decision); "GUIMove", its
 * name in earlier builds of this client, is a config alias. 1.16's settings come first, in 1.16 order.
 * <ul>
 *   <li>Upstream re-pressed every keyboard binding from raw GLFW state. Here only the movement keys are re-pressed
 *       (jump, sprint, and sneak when "Sneak" is on), polled through SDL ({@link MovementKeys}).</li>
 *   <li>Upstream skipped chat, anvil, the creative search tab and Sigma screens with a focused text box one by one;
 *       26.x {@link Screen#isInputCaptured()} covers all of them.</li>
 *   <li>Upstream AACP toggle logic flipped every tick (its open check was always true). Here it sends STOP_SPRINTING
 *       once when a screen opens, cancels START_SPRINTING while open and resends it on close.</li>
 *   <li>New, off by default: "Jello GUIs" also allows moving in the ClickGUI and other Jello screens (upstream moved
 *       only in container screens).</li>
 * </ul>
 */
public class InvMove extends Module {
    private boolean sprintSuppressed;

    public InvMove() {
        super(ModuleCategory.PLAYER, "InvMove", "Move freely in the inventory");
        this.addLegacyName("GUIMove");
        this.registerSetting(new BooleanSetting("AACP", "Bypass for AACP", true));
        this.registerSetting(new BooleanSetting("Hypixel", "Bypass for Hypixel", false));
        this.registerSetting(new BooleanSetting("Jello GUIs", "Also move in the ClickGUI and other Jello screens", false));
        this.addLegacySettingName("Sigma GUIs", "Jello GUIs"); // its name until the Jello rename
        this.registerSetting(new BooleanSetting("Sneak", "Also sneak while a screen is open", false));
    }

    @Override
    public void onDisable() {
        this.restoreSprint();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        Screen screen = mc.gui.screen();
        boolean movable = this.isMovableScreen(screen);
        if (this.getBooleanValueFromSettingName("AACP")) {
            if (movable && !this.sprintSuppressed) {
                this.sprintSuppressed = true;
                if (mc.player.isSprinting()) {
                    mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
                }
            } else if (!movable) {
                this.restoreSprint();
            }
        }

        boolean justClosed = screen == null && Client.getInstance().playerTracker != null && Client.getInstance().playerTracker.getFocusTicks() <= 1;
        if (!movable && !justClosed) {
            return;
        }

        if (screen != null && (screen instanceof ChatScreen || screen.isInputCaptured())) {
            for (KeyMapping key : this.movementKeys()) {
                MovementKeys.setDown(key, false);
            }
            return;
        }

        for (KeyMapping key : this.movementKeys()) {
            MovementKeys.setDown(key, MovementKeys.isPhysicallyDown(key));
        }
    }

    @EventTarget
    public void onSendPacket(EventSendPacket event) {
        if (this.sprintSuppressed
                && this.getBooleanValueFromSettingName("AACP")
                && event.getPacket() instanceof ServerboundPlayerCommandPacket packet
                && packet.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
            event.cancelled = true;
        }
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (this.getBooleanValueFromSettingName("Hypixel") && mc.gui.screen() instanceof AbstractContainerScreen<?>) {
            event.setX(event.getX() * 0.7);
            event.setZ(event.getZ() * 0.7);
        }
    }

    private boolean isMovableScreen(Screen screen) {
        if (screen == null) {
            return false;
        }

        if (screen instanceof AbstractContainerScreen<?>) {
            return true;
        }

        return (screen instanceof SigmaScreenHost || screen instanceof com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen)
                && this.getBooleanValueFromSettingName("Jello GUIs");
    }

    private void restoreSprint() {
        if (this.sprintSuppressed) {
            this.sprintSuppressed = false;
            if (mc.player != null && mc.getConnection() != null && mc.player.isSprinting()) {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
            }
        }
    }

    private KeyMapping[] movementKeys() {
        if (this.getBooleanValueFromSettingName("Sneak")) {
            return new KeyMapping[]{mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight, mc.options.keyJump, mc.options.keySprint, mc.options.keyShift};
        }

        return new KeyMapping[]{mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight, mc.options.keyJump, mc.options.keySprint};
    }

}
