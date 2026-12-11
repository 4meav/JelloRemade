package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.EnumMap;
import java.util.Map;

/**
 * While experience orbs are near, puts damaged Mending items where Mending repairs them (offhand, armor slots), one
 * click per tick; puts what was there back once no orbs are left. New module (no upstream).
 * <p>Vanilla mends a random worn or held damaged Mending item for each orb. Offhand: when the offhand item is not a
 * damaged Mending item, a damaged Mending item from the inventory is swapped in; when it is fully mended the next one
 * takes its place. Armor: a worn piece that is not a damaged Mending item is swapped for a damaged Mending piece of
 * the same slot. Afterwards the item that was in each place first goes back there.
 */
public class AutoMend extends Module {
    /** Where each original item went: inventory index of the offhand's original item, per slot ({@code null} = offhand). */
    private final Map<EquipmentSlot, Integer> originals = new EnumMap<>(EquipmentSlot.class);
    private int ticksWithoutOrbs;

    public AutoMend() {
        super(ModuleCategory.PLAYER, "AutoMend", "Swaps damaged Mending gear on while experience orbs are near");
        this.registerSetting(new NumberSetting<>("Range", "How near experience orbs must be (blocks)", 8.0F, 2.0F, 16.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Offhand", "Rotate damaged Mending items through the offhand", true));
        this.registerSetting(new BooleanSetting("Armor", "Wear damaged Mending armor in place of other pieces", true));
        this.registerSetting(new BooleanSetting("Restore", "Put the original items back when no orbs are left", true));
        this.registerSetting(new ModeSetting("Inv Mode", "The way it will move items in your inventory", 0, "Basic", "OpenInv", "FakeInv"));
    }

    @Override
    public void onEnable() {
        this.originals.clear();
        this.ticksWithoutOrbs = 0;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        String invMode = this.getStringSettingValueByName("Inv Mode");
        if (!this.isEnabled() || player == null || mc.level == null || !player.isAlive()) {
            return;
        }

        float range = this.getNumberValueBySettingName("Range");
        boolean orbsNear = !mc.level.getEntitiesOfClass(ExperienceOrb.class, player.getBoundingBox().inflate(range)).isEmpty();
        this.ticksWithoutOrbs = orbsNear ? 0 : this.ticksWithoutOrbs + 1;
        if (!ItemModuleUtil.canUseInventory(invMode) || ItemModuleUtil.ticksSinceClick() < 1 || !player.inventoryMenu.getCarried().isEmpty()) {
            return;
        }

        boolean clicked = orbsNear ? this.equipNext(player) : this.ticksWithoutOrbs >= 10 && this.restoreNext(player);
        if (clicked && ItemModuleUtil.MODE_FAKE_INV.equals(invMode)) {
            ItemModuleUtil.closeFakeInventory();
        }
    }

    /** One swap that puts a damaged Mending item where it gets mended; false if there is none to make. */
    private boolean equipNext(LocalPlayer player) {
        Inventory inventory = player.getInventory();
        if (this.getBooleanValueFromSettingName("Offhand") && !needsMending(player.getOffhandItem())) {
            int index = this.findDamaged(inventory, null);
            if (index >= 0) {
                this.originals.putIfAbsent(EquipmentSlot.OFFHAND, index);
                InvManagerUtil.clickSlot(ItemModuleUtil.inventoryIndexToMenuSlot(index), Inventory.SLOT_OFFHAND);
                return true;
            }
        }

        if (this.getBooleanValueFromSettingName("Armor")) {
            for (EquipmentSlot slot : ItemModuleUtil.ARMOR_SLOTS) {
                if (needsMending(player.getItemBySlot(slot)) || ItemModuleUtil.hasBindingCurse(player.getItemBySlot(slot))) {
                    continue;
                }
                int index = this.findDamaged(inventory, slot);
                if (index >= 0) {
                    this.originals.putIfAbsent(slot, index);
                    this.swapWithArmor(index, slot);
                    return true;
                }
            }
        }
        return false;
    }

    /** One swap that puts an original item back; false when all are back. */
    private boolean restoreNext(LocalPlayer player) {
        if (!this.getBooleanValueFromSettingName("Restore")) {
            this.originals.clear();
            return false;
        }
        for (Map.Entry<EquipmentSlot, Integer> entry : this.originals.entrySet()) {
            EquipmentSlot slot = entry.getKey();
            int index = entry.getValue();
            this.originals.remove(slot);
            if (slot == EquipmentSlot.OFFHAND) {
                InvManagerUtil.clickSlot(ItemModuleUtil.inventoryIndexToMenuSlot(index), Inventory.SLOT_OFFHAND);
            } else if (!ItemModuleUtil.hasBindingCurse(player.getItemBySlot(slot))) {
                this.swapWithArmor(index, slot);
            }
            return true;
        }
        return false;
    }

    /** Swaps inventory index {@code index} (hotbar or main) with the worn {@code slot}: SWAP from the hotbar, else three PICKUPs. */
    private void swapWithArmor(int index, EquipmentSlot slot) {
        int armorMenuSlot = ItemModuleUtil.armorMenuSlot(slot);
        if (index < Inventory.getSelectionSize()) {
            ItemModuleUtil.clickInventory(armorMenuSlot, index, ContainerInput.SWAP);
        } else {
            int menuSlot = ItemModuleUtil.inventoryIndexToMenuSlot(index);
            ItemModuleUtil.clickInventory(menuSlot, 0, ContainerInput.PICKUP);
            ItemModuleUtil.clickInventory(armorMenuSlot, 0, ContainerInput.PICKUP);
            ItemModuleUtil.clickInventory(menuSlot, 0, ContainerInput.PICKUP);
        }
    }

    /**
     * Inventory index (0-35) of a damaged Mending item: armor for {@code slot}, or anything else for the offhand
     * ({@code slot == null}); -1 if none. Main inventory first, so the hotbar stays as it is.
     */
    private int findDamaged(Inventory inventory, EquipmentSlot slot) {
        for (int pass = 0; pass < 2; pass++) {
            int from = pass == 0 ? Inventory.getSelectionSize() : 0;
            int to = pass == 0 ? Inventory.INVENTORY_SIZE : Inventory.getSelectionSize();
            for (int index = from; index < to; index++) {
                ItemStack stack = inventory.getItem(index);
                if (index == inventory.getSelectedSlot() || !needsMending(stack)) {
                    continue;
                }
                EquipmentSlot armorSlot = ItemModuleUtil.armorSlot(stack);
                if (slot == null ? armorSlot == null || !this.getBooleanValueFromSettingName("Armor") : armorSlot == slot) {
                    return index;
                }
            }
        }
        return -1;
    }

    private static boolean needsMending(ItemStack stack) {
        return stack.isDamaged() && EnchantmentHelper.has(stack, EnchantmentEffectComponents.REPAIR_WITH_XP);
    }
}
