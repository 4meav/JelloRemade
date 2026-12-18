package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.WaypointColors;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * The pick-block key (middle click) does something extra. New module (no upstream).
 * <ul>
 *   <li>Pearl / XP: aimed at nothing (air), throws an ender pearl or an experience bottle from the hotbar (or swapped
 *       in from the main inventory) and selects the previous slot again, all in one tick.</li>
 *   <li>Waypoint: adds a waypoint on top of the block you aim at, or where you stand when aimed at air.</li>
 * </ul>
 * Aimed at an entity it does nothing: {@code FriendManager} already toggles the friend on every pick-block over an
 * entity, and doing it here too would undo that. When it acts, the click is cancelled so vanilla pick-block does not
 * also run.
 */
public class MiddleClickExtra extends Module {
    private static final int NONE = -1;

    public MiddleClickExtra() {
        super(ModuleCategory.PLAYER, "MiddleClickExtra", "Middle click to throw a pearl, add a friend or add a waypoint");
        this.registerSetting(new ModeSetting("Action", "What middle click does (friends: always, over a player)", 0, "Pearl", "XP", "Waypoint"));
    }

    @EventTarget
    public void onKeyPress(EventKeyPress event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || mc.gameMode == null || mc.level == null || event.isPressed()
                || mc.crosshairPickEntity != null || !mc.options.keyPickItem.matches(toInputKey(event.getKey()))) {
            return;
        }

        boolean done = switch (this.getStringSettingValueByName("Action")) {
            case "Waypoint" -> this.addWaypoint(player);
            case "XP" -> this.aimedAtAir() && this.throwItem(player, Items.EXPERIENCE_BOTTLE);
            default -> this.aimedAtAir() && this.throwItem(player, Items.ENDER_PEARL);
        };
        if (done) {
            event.setCancelled(true);
        }
    }

    private boolean aimedAtAir() {
        return mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.MISS;
    }

    /** Throws one {@code item}; false if there is none, it is on cooldown, or it cannot be brought to the hotbar. */
    private boolean throwItem(LocalPlayer player, Item item) {
        Inventory inventory = player.getInventory();
        int slot = this.findHotbar(inventory, item);
        if (slot == NONE) {
            slot = this.swapIntoHotbar(inventory, item);
            if (slot == NONE) {
                return false;
            }
        }
        if (player.getCooldowns().isOnCooldown(inventory.getItem(slot))) {
            return false;
        }

        int previous = inventory.getSelectedSlot();
        inventory.setSelectedSlot(slot);
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        inventory.setSelectedSlot(previous);
        return true;
    }

    private int findHotbar(Inventory inventory, Item item) {
        if (inventory.getItem(inventory.getSelectedSlot()).is(item)) {
            return inventory.getSelectedSlot();
        }
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (inventory.getItem(slot).is(item)) {
                return slot;
            }
        }
        return NONE;
    }

    /** Swaps the item from the main inventory into the least valuable hotbar slot; that slot, or {@link #NONE}. */
    private int swapIntoHotbar(Inventory inventory, Item item) {
        if (!ItemModuleUtil.canUseInventory(ItemModuleUtil.MODE_BASIC) || !mc.player.inventoryMenu.getCarried().isEmpty()) {
            return NONE;
        }
        for (int index = Inventory.getSelectionSize(); index < Inventory.INVENTORY_SIZE; index++) {
            if (inventory.getItem(index).is(item)) {
                int hotbar = ItemModuleUtil.leastValuableHotbarSlot();
                InvManagerUtil.clickSlot(ItemModuleUtil.inventoryIndexToMenuSlot(index), hotbar);
                return inventory.getItem(hotbar).is(item) ? hotbar : NONE;
            }
        }
        return NONE;
    }

    private boolean addWaypoint(LocalPlayer player) {
        BlockPos pos = mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? hit.getBlockPos().above() : player.blockPosition();
        String name = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        WaypointStore.current().add(Waypoint.create(name, pos, mc.level.dimension(), WaypointColors.GRAY.color,
                WaypointIcons.PIN, Waypoint.Type.MANUAL));
        MinecraftUtil.addChatMessage(JelloText.t("modtext.middleclickextra.added", "Added waypoint \"{0}\"", name));
        return true;
    }

    /** EventKeyPress codes: mouse buttons are 0-7, keyboard keys are GLFW key codes (32 and up). */
    private static InputConstants.Key toInputKey(int code) {
        return code < 8 ? InputConstants.Type.MOUSE.getOrCreate(code) : InputConstants.Type.KEYBOARD.getOrCreate(code);
    }
}
