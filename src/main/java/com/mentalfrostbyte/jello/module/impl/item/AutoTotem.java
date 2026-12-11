package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Keeps a totem of undying in the offhand.
 * <p>Port notes: upstream did three PICKUP clicks into slot 45 on menu 0, twice a tick (Update and Motion post),
 * so it failed with a chest open. Now one SWAP with button 40 (the offhand) in whatever menu is open, through
 * {@code handleContainerInput}; whatever was in the offhand lands where the totem was. Local prediction makes the
 * offhand read as a totem right after the click, so there is no double click. No delay, as upstream: this saves lives.
 */
@InDevelopment // clicks need lane D's InvManagerUtil.clickSlot body (still TODO(D))
public class AutoTotem extends Module {

    public AutoTotem() {
        super(ModuleCategory.ITEM, "AutoTotem", "Automatically equips a totem in your second hand");
        // New (Meteor parity). Strict is upstream's behaviour and the default, so old configs act the same.
        this.registerSetting(new ModeSetting("Mode", "Strict always holds a totem; Smart only when in danger", 0, "Strict", "Smart"));
        this.registerSetting(new NumberSetting<Float>("Health", "Smart: equips at or below this many hearts", 5.0F, 0.5F, 10.0F, 0.5F)
                .setHidden(() -> !"Smart".equals(this.getStringSettingValueByName("Mode"))));
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        this.equipTotem();
    }

    @Override
    public String getFormattedName() {
        return this.getName();
    }

    public void equipTotem() {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || mc.gameMode == null || player.isCreative() || player.isSpectator() || !player.isAlive()) {
            return;
        }

        if (player.getOffhandItem().is(Items.TOTEM_OF_UNDYING) || !this.inDanger(player)) {
            return;
        }

        int index = findTotem(player.getInventory());
        if (index == -1) {
            return;
        }

        AbstractContainerMenu menu = player.containerMenu;
        int slot = ItemModuleUtil.findMenuSlot(menu, index);
        if (slot != -1) {
            ItemModuleUtil.swap(menu, slot, Inventory.SLOT_OFFHAND);
        }
    }

    /**
     * Strict: always. Smart: health (with absorption) at or below "Health", gliding, or a fall that would kill
     * (fall distance minus the 3-block grace at least the remaining health). Smart never swaps the totem back out.
     */
    private boolean inDanger(LocalPlayer player) {
        if (!"Smart".equals(this.getStringSettingValueByName("Mode"))) {
            return true;
        }

        float health = player.getHealth() + player.getAbsorptionAmount();
        return health <= this.getNumberValueBySettingName("Health") * 2.0F
                || player.isFallFlying()
                || player.fallDistance - 3.0 >= health;
    }

    /** Inventory index of a totem, main inventory first so the hotbar layout survives; -1 if none. */
    private static int findTotem(Inventory inventory) {
        for (int index = Inventory.getSelectionSize(); index < Inventory.INVENTORY_SIZE; index++) {
            if (inventory.getItem(index).is(Items.TOTEM_OF_UNDYING)) {
                return index;
            }
        }

        for (int index = 0; index < Inventory.getSelectionSize(); index++) {
            if (inventory.getItem(index).is(Items.TOTEM_OF_UNDYING)) {
                return index;
            }
        }

        return -1;
    }
}
