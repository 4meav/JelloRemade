package com.mentalfrostbyte.jello.ai.exec;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Containers a job opens while the player has a screen of their own up (the map, chat, the game menu): the chest is
 * opened, used and closed without its screen, so the player's screen stays (CR-B5-AI-SCREENS). With no screen up the
 * chest shows as it always did. The server sees the same packets either way. Client thread only.
 */
public final class AiMenu {
    /** A job clicked a container and waits for the server to open it. */
    private static boolean expecting;
    /** The container a job has open. */
    private static @Nullable AbstractContainerMenu open;

    private AiMenu() {
    }

    /** The next container the server opens is a job's (or no longer). */
    public static void expect(boolean on) {
        expecting = on;
    }

    /** The server opens a container: true when it is a job's and the player has a screen up, so none is shown. */
    public static boolean openQuietly(MenuType<?> type, int id) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!expecting || player == null || mc.gui.screen() == null) {
            return false;
        }
        player.containerMenu = type.create(id, player.getInventory());
        return true;
    }

    /** The container the job opened, once the server has; null while it hasn't. */
    public static @Nullable AbstractContainerMenu opened(LocalPlayer player) {
        if (player.containerMenu == player.inventoryMenu) {
            return null;
        }
        if (expecting) {
            expecting = false;
            open = player.containerMenu;
        }
        return open == player.containerMenu ? open : null;
    }

    /** {@code player} is closing a job's container that no screen shows: whatever screen is up stays. */
    public static boolean closesQuietly(LocalPlayer player) {
        if (open == null || open != player.containerMenu) {
            return false;
        }
        boolean shown = Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen && screen.getMenu() == open;
        open = null;
        return !shown;
    }

    /** The player has a container of the server's open (a chest, a villager, a server's menu), not a job's. */
    public static boolean playersOwn(LocalPlayer player) {
        return player.containerMenu != player.inventoryMenu && player.containerMenu != open;
    }

    /**
     * Where the inventory menu's slot {@code menuSlot} is in {@code current}, the menu that is open now (a click must
     * name the open one); -1 when that menu doesn't show it.
     */
    static int slotIn(AbstractContainerMenu current, Player player, int menuSlot) {
        if (current == player.inventoryMenu) {
            return menuSlot;
        }
        Slot from = player.inventoryMenu.slots.get(menuSlot);
        List<Slot> slots = current.slots;
        for (Slot slot : slots) {
            if (slot.container == from.container && slot.getContainerSlot() == from.getContainerSlot()) {
                return slot.index;
            }
        }
        return -1;
    }
}
