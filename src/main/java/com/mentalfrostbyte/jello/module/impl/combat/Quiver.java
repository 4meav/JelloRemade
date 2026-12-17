package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Shoots yourself with buff arrows: finds a tipped arrow whose effects are all good and not already on you, makes it
 * the one the bow fires (by swapping it into your offhand for the shot), looks straight up, draws for "Charge" ticks
 * and lets go, so the arrow falls back on you. Then puts everything back.
 */
public class Quiver extends Module {
    private static final int OFFHAND = 40;
    private static final int OFFHAND_INDEX = 40;

    private int stage;
    private int bowSlot = CombatHelper.NONE;
    private int previousSlot = CombatHelper.NONE;
    private int swappedIndex = -1;
    private int ticks;
    private int rest;

    public Quiver() {
        super(ModuleCategory.COMBAT, "Quiver", "Shoots yourself with buff arrows");
        this.registerSetting(new NumberSetting<Float>("Charge", "Ticks of draw (low: the arrow comes back fast)", 5.0F, 3.0F, 20.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Only on ground", "Shoots only while standing", true));
        this.registerSetting(new NumberSetting<Float>("Delay", "Ticks between arrows", 20.0F, 5.0F, 100.0F, 5.0F));
    }

    @Override
    public void onDisable() {
        this.finish(mc.player);
        super.onDisable();
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) {
            return;
        }
        if (event.isPre()) {
            if (this.stage == 0) {
                if (this.rest > 0) {
                    this.rest--;
                    return;
                }
                this.start(player);
            }
            if (this.stage != 0) {
                CombatHelper.rotate(event, new float[]{player.getYRot(), -90.0F});
            }
            return;
        }
        switch (this.stage) {
            case 1 -> {
                player.getInventory().setSelectedSlot(this.bowSlot);
                mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                this.ticks = 0;
                this.stage = player.isUsingItem() ? 2 : 3;
            }
            case 2 -> {
                if (!player.isUsingItem()) {
                    this.stage = 3;
                } else if (++this.ticks >= this.getNumberValueBySettingName("Charge")) {
                    mc.gameMode.releaseUsingItem(player);
                    this.stage = 3;
                }
            }
            case 3 -> this.finish(player);
            default -> {
            }
        }
    }

    /** Picks a bow and a wanted arrow and gets the arrow ready; stage 1 when there is something to shoot. */
    private void start(LocalPlayer player) {
        if (mc.gui.screen() != null || player.isUsingItem() || (this.getBooleanValueFromSettingName("Only on ground") && !player.onGround())) {
            return;
        }
        Inventory inventory = player.getInventory();
        this.bowSlot = CombatHelper.findHotbar(stack -> stack.getItem() instanceof BowItem);
        if (this.bowSlot == CombatHelper.NONE) {
            return;
        }
        int arrow = -1;
        for (int index = 0; index < inventory.getContainerSize(); index++) {
            if (this.isWanted(player, inventory.getItem(index))) {
                arrow = index;
                break;
            }
        }
        if (arrow == -1) {
            return;
        }
        // The bow fires the offhand's arrows first: put the wanted one there for this shot.
        if (arrow != OFFHAND_INDEX) {
            if (!ItemModuleUtil.canUseInventory(ItemModuleUtil.MODE_BASIC)) {
                return;
            }
            ItemModuleUtil.swap(player.inventoryMenu, ItemModuleUtil.inventoryIndexToMenuSlot(arrow), OFFHAND);
            this.swappedIndex = arrow;
        }
        this.previousSlot = inventory.getSelectedSlot();
        this.stage = 1;
    }

    private boolean isWanted(LocalPlayer player, ItemStack stack) {
        if (!stack.is(Items.TIPPED_ARROW)) {
            return false;
        }
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) {
            return false;
        }
        boolean any = false;
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (!effect.getEffect().value().isBeneficial() || player.hasEffect(effect.getEffect())) {
                return false;
            }
            any = true;
        }
        return any;
    }

    private void finish(LocalPlayer player) {
        if (player != null) {
            if (player.isUsingItem() && this.stage == 2) {
                mc.gameMode.releaseUsingItem(player);
            }
            if (this.swappedIndex != -1) {
                ItemModuleUtil.swap(player.inventoryMenu, ItemModuleUtil.inventoryIndexToMenuSlot(this.swappedIndex), OFFHAND);
            }
            if (this.previousSlot != CombatHelper.NONE) {
                player.getInventory().setSelectedSlot(this.previousSlot);
            }
        }
        this.swappedIndex = -1;
        this.previousSlot = CombatHelper.NONE;
        this.stage = 0;
        this.rest = (int) this.getNumberValueBySettingName("Delay");
    }
}
