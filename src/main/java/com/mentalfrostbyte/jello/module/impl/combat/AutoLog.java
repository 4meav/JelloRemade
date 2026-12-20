package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.player.EventRunLoop;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Leaves the server when health drops below "Min Health" (in tenths of max health, as upstream) or, with
 * "No Totems", when no totem is left. Multiplayer only.
 * <p>
 * Changes from upstream:
 * <ul>
 *     <li>"Smart Enable" works: upstream checked it in its own tick handler, which is off the bus while the module is
 *     disabled, so it never ran. A small always-registered listener now re-enables AutoLog once the logout
 *     conditions are clear, and only after AutoLog turned itself off ("One Time Use"), not after the user did.</li>
 *     <li>Its condition used OR, so with "No Totems" a totem in the inventory skipped the low-health logout.
 *     It now re-enables only when neither logout condition holds.</li>
 *     <li>The disconnect runs at the next frame, outside the entity tick (upstream unloaded the world from inside
 *     the player's tick). It uses {@code Minecraft.disconnectFromWorld}, as the pause screen's Disconnect button
 *     does, then shows upstream's disconnected screen.</li>
 * </ul>
 * Not run against a real server yet: the integrated server cannot exercise it (it acts in multiplayer only, as
 * upstream).
 */
public class AutoLog extends Module {
    private boolean logoutPending;
    /** True after "One Time Use" turned the module off; "Smart Enable" only turns it back on then. */
    private boolean disabledBySelf;

    static {
        // One listener for every instance (a mode switch or a new module builds new ones); it finds the live one.
        EventBus.register(new SmartEnable());
    }

    public AutoLog() {
        super(ModuleCategory.COMBAT, "AutoLog", "Automatically logs out");
        this.registerSetting(new NumberSetting<>("Min Health", "Minimum health before it logs you out", 2.5F, 0.0F, 10.0F, 0.01F));
        this.registerSetting(new BooleanSetting("No Totems", "Logs out when you have no totems in inventory", false));
        this.registerSetting(new BooleanSetting("One Time Use", "Disables the mod every time it saves you.", true));
        this.registerSetting(new BooleanSetting("Smart Enable", "Re enables the mod when you get enough health.", false));
    }

    @Override
    public void onEnable() {
        this.logoutPending = false;
        this.disabledBySelf = false;
    }

    @Override
    public void onDisable() {
        this.logoutPending = false;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (!this.logoutPending && inMultiplayer() && this.shouldLogOut(mc.player)) {
            this.logoutPending = true;
        }
    }

    @EventTarget
    public void onFrame(EventRunLoop event) {
        if (!this.logoutPending) {
            return;
        }
        this.logoutPending = false;
        if (inMultiplayer()) {
            this.logOut();
        }
    }

    private void logOut() {
        boolean oneTimeUse = this.getBooleanValueFromSettingName("One Time Use");
        mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
        mc.gui.setScreen(new DisconnectedScreen(
                new JoinMultiplayerScreen(new TitleScreen()),
                Component.translatable("disconnect.lost"),
                Component.literal(JelloText.t("modtext.autolog.disconnected", "AutoLog disconnected you. ")
                        + (!oneTimeUse ? JelloText.t("modtext.autolog.disableToReconnect", "Disable it in a singleplayer world to reconnect.") : JelloText.t("modtext.autolog.disabledToReconnect", "The mod is now disabled for you to reconnect.")))));

        if (oneTimeUse) {
            this.setEnabled(false);
            this.disabledBySelf = true;
        }
    }

    private boolean shouldLogOut(LocalPlayer player) {
        boolean lowHealth = player.getHealth() / player.getMaxHealth() * 10.0F < this.getNumberValueBySettingName("Min Health");
        boolean noTotem = this.getBooleanValueFromSettingName("No Totems")
                && !player.getInventory().contains(stack -> stack.is(Items.TOTEM_OF_UNDYING));
        return lowHealth || noTotem;
    }

    private static boolean inMultiplayer() {
        return mc.player != null && mc.level != null && mc.getSingleplayerServer() == null && mc.getCurrentServer() != null;
    }

    /** Registered for the client's lifetime: the module's own handlers are off the bus while it is disabled. */
    private static final class SmartEnable {
        @EventTarget
        public void onTick(EventUpdate event) {
            AutoLog autoLog = Client.getInstance().getModule(AutoLog.class);
            if (autoLog == null || autoLog.isEnabled() || !autoLog.disabledBySelf || !autoLog.getBooleanValueFromSettingName("Smart Enable")) {
                return;
            }
            if (inMultiplayer() && !autoLog.shouldLogOut(mc.player)) {
                autoLog.disabledBySelf = false;
                autoLog.setEnabled(true);
            }
        }
    }
}
