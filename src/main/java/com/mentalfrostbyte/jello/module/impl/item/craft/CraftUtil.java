package com.mentalfrostbyte.jello.module.impl.item.craft;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Shared helpers of AutoCraft, AutoSmelt and AutoBrew: the open menu, slot moves built from real clicks
 * ({@link ItemModuleUtil#click}, i.e. {@code gameMode.handleContainerInput}, which predicts the click locally so
 * {@code menu.getCarried()} is current right after each click), and notifications.
 */
final class CraftUtil {
    private static final Minecraft mc = Minecraft.getInstance();

    private CraftUtil() {
    }

    /** The player's open menu when its screen is shown and is of {@code type}; otherwise null. */
    static <T extends AbstractContainerMenu> @Nullable T openMenu(Class<T> type) {
        if (mc.player == null || mc.gameMode == null || !(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return null;
        }
        AbstractContainerMenu menu = mc.player.containerMenu;
        return screen.getMenu() == menu && type.isInstance(menu) ? type.cast(menu) : null;
    }

    /** True when the player's own inventory slot (0-35) backs {@code slot}. */
    static boolean isPlayerSlot(Slot slot) {
        return slot.container instanceof Inventory && slot.getContainerSlot() < Inventory.INVENTORY_SIZE;
    }

    /** First menu slot backed by the player's main inventory or hotbar whose stack passes {@code filter}; -1 if none. */
    static int findPlayerSlot(AbstractContainerMenu menu, Predicate<ItemStack> filter) {
        for (Slot slot : menu.slots) {
            if (isPlayerSlot(slot) && slot.hasItem() && filter.test(slot.getItem())) {
                return slot.index;
            }
        }
        return -1;
    }

    /** Total count of {@code item} in the player's main inventory and hotbar. */
    static int countInInventory(Item item) {
        Inventory inventory = mc.player.getInventory();
        int total = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** True when nothing is held on the cursor (the user is not mid-drag, and our last move finished). */
    static boolean cursorEmpty(AbstractContainerMenu menu) {
        return menu.getCarried().isEmpty();
    }

    /**
     * Moves the stack in {@code from} onto {@code to} (empty, or the same item with room): pick up, place all, and
     * put any remainder back. Refuses when {@code to} holds a different item, so nothing is swapped by accident.
     */
    static boolean moveStack(AbstractContainerMenu menu, int from, int to) {
        if (!canPlaceOnto(menu, from, to)) {
            return false;
        }
        ItemModuleUtil.click(menu.containerId, from, 0, ContainerInput.PICKUP);
        ItemModuleUtil.click(menu.containerId, to, 0, ContainerInput.PICKUP);
        returnCarried(menu, from);
        return true;
    }

    /** Moves exactly one item from {@code from} onto {@code to}: pick up, right-click to place one, put the rest back. */
    static boolean moveOne(AbstractContainerMenu menu, int from, int to) {
        if (!canPlaceOnto(menu, from, to)) {
            return false;
        }
        ItemModuleUtil.click(menu.containerId, from, 0, ContainerInput.PICKUP);
        ItemModuleUtil.click(menu.containerId, to, 1, ContainerInput.PICKUP);
        returnCarried(menu, from);
        return true;
    }

    /** Shift-click: the menu's own {@code quickMoveStack} (crafts everything from a result slot). */
    static void quickMove(AbstractContainerMenu menu, int slot) {
        ItemModuleUtil.click(menu.containerId, slot, 0, ContainerInput.QUICK_MOVE);
    }

    private static boolean canPlaceOnto(AbstractContainerMenu menu, int from, int to) {
        if (!cursorEmpty(menu) || from < 0 || to < 0 || from >= menu.slots.size() || to >= menu.slots.size()) {
            return false;
        }
        ItemStack source = menu.slots.get(from).getItem();
        Slot target = menu.slots.get(to);
        if (source.isEmpty() || !target.mayPlace(source)) {
            return false;
        }
        ItemStack present = target.getItem();
        return present.isEmpty() || ItemStack.isSameItemSameComponents(present, source) && present.getCount() < target.getMaxStackSize(present);
    }

    /** Puts what is left on the cursor back into {@code home}, or anywhere free in the inventory if that is taken. */
    private static void returnCarried(AbstractContainerMenu menu, int home) {
        if (cursorEmpty(menu)) {
            return;
        }
        ItemModuleUtil.click(menu.containerId, home, 0, ContainerInput.PICKUP);
        if (!cursorEmpty(menu)) {
            int free = findPlayerSlotEmpty(menu);
            if (free != -1) {
                ItemModuleUtil.click(menu.containerId, free, 0, ContainerInput.PICKUP);
            }
        }
    }

    private static int findPlayerSlotEmpty(AbstractContainerMenu menu) {
        for (Slot slot : menu.slots) {
            if (isPlayerSlot(slot) && !slot.hasItem()) {
                return slot.index;
            }
        }
        return -1;
    }

    static String name(Item item) {
        return new ItemStack(item).getHoverName().getString();
    }

    static void notify(String title, String text) {
        Client client = Client.getInstance();
        if (client.notificationManager != null) {
            client.notificationManager.send(new Notification(title, text));
        }
    }
}
