package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.system.math.counter.TimerUtil;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;

/**
 * Equips the best armor in the inventory.
 * <p>Port notes:
 * <ul>
 *   <li>{@code ArmorItem} is gone: armor is any stack whose EQUIPPABLE slot is a humanoid armor slot, scored by its
 *       ARMOR/ARMOR_TOUGHNESS attribute modifiers plus Protection ({@link ItemModuleUtil#armorScore}). Heads and
 *       pumpkins score 0 and are left alone. Binding-cursed pieces are never put on or taken off.</li>
 *   <li>Clicks: QUICK_MOVE the worn piece into the inventory (THROW it when the inventory is full, as upstream), then
 *       QUICK_MOVE the new piece, which the inventory menu equips. All through {@code handleContainerInput}.</li>
 *   <li>"Elytra" (broken upstream: the elytra was never equipped):
 *       Ignore = never equip one, and leave a worn one alone;
 *       Equip = keep a usable elytra on;
 *       On Use = equip one when jump is pressed in mid-air, put the best chestplate back on landing.</li>
 *   <li>FakeInv: the 1.11 "open inventory" packet is gone; after the last click a close packet is sent, as upstream.</li>
 *   <li>{@code field23798} → {@link #busy} (InventoryTweaks waits while it is true).</li>
 * </ul>
 */
@InDevelopment // clicks need lane D's InvManagerUtil.clickSlot body (still TODO(D))
public class AutoArmor extends Module {
    /** True on ticks AutoArmor clicked; InventoryTweaks skips those ticks. Upstream {@code field23798}. */
    public static boolean busy;

    private final TimerUtil timer = new TimerUtil();
    private boolean fakeInventoryUsed;
    private boolean wantElytra;
    private boolean wasJumpDown;

    public AutoArmor() {
        super(ModuleCategory.ITEM, "AutoArmor", "Automaticly equips your armor");
        this.registerSetting(new BooleanSetting("Fake Items", "Bypass for fake items (AAC).", false));
        this.registerSetting(new NumberSetting<Float>("Delay", "Inventory clicks delay", 0.3F, 0.0F, 1.0F, 0.01F));
        this.registerSetting(new ModeSetting("Mode", "The way it will move armor in your inventory", 0, "Basic", "OpenInv", "FakeInv"));
        this.registerSetting(new ModeSetting("Elytra", "Elytra Equip Mode", 0, "Ignore", "Equip", "On Use"));
    }

    @Override
    public void onEnable() {
        if (!this.timer.isEnabled()) {
            this.timer.start();
        }
        busy = false;
        this.fakeInventoryUsed = false;
        this.wantElytra = false;
        this.wasJumpDown = false;
    }

    @Override
    public void onDisable() {
        busy = false;
        if (this.fakeInventoryUsed) {
            ItemModuleUtil.closeFakeInventory();
            this.fakeInventoryUsed = false;
        }
    }

    @EventTarget
    @HigherPriority
    public void onTick(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null) {
            return;
        }

        if (!this.timer.isEnabled()) {
            this.timer.start();
        }

        busy = false;
        this.updateElytraWish();

        String mode = this.getStringSettingValueByName("Mode");
        if (!ItemModuleUtil.canUseInventory(mode)) {
            return;
        }

        long delayMs = (long) (this.getNumberValueBySettingName("Delay") * 1000.0F);
        boolean pending = this.hasPendingWork();
        if (pending && this.timer.getElapsedTime() > delayMs && ItemModuleUtil.ticksSinceClick() > delayMs / 50L) {
            if (this.equipNext(mode, delayMs > 0L)) {
                this.timer.reset();
                busy = true;
                return;
            }
        }

        if (!pending && this.fakeInventoryUsed) {
            ItemModuleUtil.closeFakeInventory();
            this.fakeInventoryUsed = false;
        }
    }

    private void updateElytraWish() {
        boolean jumpDown = mc.options.keyJump.isDown();
        switch (this.getStringSettingValueByName("Elytra")) {
            case "Equip" -> this.wantElytra = true;
            case "On Use" -> {
                if (mc.player.onGround() || mc.player.isInWater() || mc.player.isPassenger()) {
                    this.wantElytra = false;
                } else if (jumpDown && !this.wasJumpDown) {
                    this.wantElytra = true;
                }
            }
            default -> this.wantElytra = false;
        }
        this.wasJumpDown = jumpDown;
    }

    private boolean hasPendingWork() {
        boolean fakeItems = this.getBooleanValueFromSettingName("Fake Items");
        for (EquipmentSlot slot : ItemModuleUtil.ARMOR_SLOTS) {
            if (this.findCandidate(slot, fakeItems) != -1) {
                return true;
            }
        }
        return false;
    }

    /** Equips the next better piece (all of them when {@code oneAtATime} is false). True if anything was clicked. */
    private boolean equipNext(String mode, boolean oneAtATime) {
        InventoryMenu menu = mc.player.inventoryMenu;
        boolean fakeItems = this.getBooleanValueFromSettingName("Fake Items");
        boolean clicked = false;

        for (EquipmentSlot slot : ItemModuleUtil.ARMOR_SLOTS) {
            int candidate = this.findCandidate(slot, fakeItems);
            if (candidate == -1) {
                continue;
            }

            int armorSlot = ItemModuleUtil.armorMenuSlot(slot);
            ItemStack worn = menu.getSlot(armorSlot).getItem();
            if (!worn.isEmpty()) {
                if (ItemModuleUtil.canFit(worn)) {
                    ItemModuleUtil.clickInventory(armorSlot, 0, ContainerInput.QUICK_MOVE);
                } else {
                    ItemModuleUtil.clickInventory(armorSlot, 1, ContainerInput.THROW);
                }
            }

            // The local prediction already emptied the armor slot, so QUICK_MOVE equips the candidate.
            ItemModuleUtil.clickInventory(candidate, 0, ContainerInput.QUICK_MOVE);
            this.fakeInventoryUsed |= ItemModuleUtil.MODE_FAKE_INV.equals(mode);
            clicked = true;
            if (oneAtATime) {
                return true;
            }
        }

        return clicked;
    }

    /** Menu slot (9-44) of a piece that should replace what is worn in {@code slot}; -1 if none. */
    private int findCandidate(EquipmentSlot slot, boolean fakeItems) {
        InventoryMenu menu = mc.player.inventoryMenu;
        ItemStack worn = menu.getSlot(ItemModuleUtil.armorMenuSlot(slot)).getItem();
        if (!worn.isEmpty() && ItemModuleUtil.hasBindingCurse(worn)) {
            return -1;
        }

        if (slot == EquipmentSlot.CHEST) {
            if (this.wantElytra) {
                if (ItemModuleUtil.isUsableElytra(worn)) {
                    return -1;
                }
                int elytra = this.findUsableElytra(menu, fakeItems);
                if (elytra != -1) {
                    return elytra;
                }
            } else if (ItemModuleUtil.isElytra(worn) && "Ignore".equals(this.getStringSettingValueByName("Elytra"))) {
                return -1;
            }
        }

        int best = -1;
        float bestScore = ItemModuleUtil.armorScore(worn);
        for (int menuSlot = InventoryMenu.INV_SLOT_START; menuSlot < InventoryMenu.USE_ROW_SLOT_END; menuSlot++) {
            ItemStack stack = menu.getSlot(menuSlot).getItem();
            if (ItemModuleUtil.armorSlot(stack) != slot || ItemModuleUtil.hasBindingCurse(stack)) {
                continue;
            }

            float score = ItemModuleUtil.armorScore(stack);
            if (score > 0.0F && score > bestScore && this.isTrusted(menuSlot, fakeItems)) {
                best = menuSlot;
                bestScore = score;
            }
        }

        return best;
    }

    /** The elytra with the most uses left; -1 if none can glide. */
    private int findUsableElytra(InventoryMenu menu, boolean fakeItems) {
        int best = -1;
        int bestUses = 0;
        for (int menuSlot = InventoryMenu.INV_SLOT_START; menuSlot < InventoryMenu.USE_ROW_SLOT_END; menuSlot++) {
            ItemStack stack = menu.getSlot(menuSlot).getItem();
            if (ItemModuleUtil.isUsableElytra(stack) && this.isTrusted(menuSlot, fakeItems)) {
                int uses = ItemModuleUtil.remainingDurability(stack);
                if (uses > bestUses) {
                    best = menuSlot;
                    bestUses = uses;
                }
            }
        }
        return best;
    }

    /** "Fake Items" (AAC): ignore stacks the server set in the last 1.5 s; they may be fake. */
    private boolean isTrusted(int menuSlot, boolean fakeItems) {
        return !fakeItems || ItemModuleUtil.millisSinceServerSetSlot(menuSlot) >= 1500L;
    }
}
