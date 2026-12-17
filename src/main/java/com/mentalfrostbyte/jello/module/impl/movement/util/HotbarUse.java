package com.mentalfrostbyte.jello.module.impl.movement.util;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Uses an item from the offhand or hotbar without visibly switching slots (ElytraFly's rocket trick, shared by
 * ElytraAssist and AutoWindCharge): select the slot, {@code gameMode.useItem}, select back. The game mode re-sends the
 * real slot on its next tick. The use packet carries the player's rotation, so a caller that needs another aim passes
 * a pitch and the real one is put back right after.
 */
public final class HotbarUse {
    private HotbarUse() {
    }

    /** True when the offhand or a hotbar slot holds {@code item} that is not cooling down. */
    public static boolean has(Item item) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && (usable(mc, mc.player.getOffhandItem(), item) || findHotbar(item) >= 0);
    }

    /** The hotbar slot holding the most of {@code item}, or -1. */
    public static int findHotbar(Item item) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return -1;
        }

        int best = -1;
        int bestCount = 0;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (usable(mc, stack, item) && stack.getCount() > bestCount) {
                best = i;
                bestCount = stack.getCount();
            }
        }

        return best;
    }

    /**
     * Uses {@code item} from the offhand, else from the best hotbar slot. {@code pitch} is the aim for the use packet
     * (NaN keeps the player's own). Returns false when there is none or the game mode is not ready.
     */
    public static boolean use(Item item, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) {
            return false;
        }

        float realPitch = mc.player.getXRot();
        if (!Float.isNaN(pitch)) {
            mc.player.setXRot(pitch);
        }

        try {
            if (usable(mc, mc.player.getOffhandItem(), item)) {
                mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND);
                return true;
            }

            int slot = findHotbar(item);
            if (slot < 0) {
                return false;
            }

            Inventory inventory = mc.player.getInventory();
            int previous = inventory.getSelectedSlot();
            inventory.setSelectedSlot(slot);
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            inventory.setSelectedSlot(previous);
            return true;
        } finally {
            mc.player.setXRot(realPitch);
        }
    }

    private static boolean usable(Minecraft mc, ItemStack stack, Item item) {
        return stack.is(item) && !mc.player.getCooldowns().isOnCooldown(stack);
    }
}
