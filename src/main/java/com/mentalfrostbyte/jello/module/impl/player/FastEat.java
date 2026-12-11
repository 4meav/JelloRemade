package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.mixin.player.MinecraftRightClickDelayAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.phys.HitResult;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * FastEat: faster eating and, with "Fast Place", faster block placing (upstream FastPlace's "Reduce Delay", folded in
 * by CR-M3-3). It keeps its 1.16 name and ClickGUI row (parity decision); "FastUse", its name in earlier builds of this
 * client, is a config alias. 1.16's settings come first, then the new ones.
 * <p>Fast Place: while holding a block and aiming at a block, the right-click delay counts down twice as fast with
 * "Reduce Delay" on (a block every 2 ticks instead of 4), or is cleared with it off (a block every tick).
 * <p>Eating, once the item has less than "Speed" × 32 ticks left (as upstream):
 * <ul>
 *   <li>Basic: sends one ground-status packet per remaining tick, plus two.</li>
 *   <li>Hypixel: flicks the held slot to the next one and back (packets only).</li>
 *   <li>Timer: runs the client timer at the Timer module's "Timer" value until the item is eaten (not while the
 *       Timer module is on; it owns the timer). Upstream toggled the Timer module every tick instead.</li>
 * </ul>
 * These only speed up eating on servers that advance item use per movement packet (1.8-era server logic). A 26.3
 * server ticks item use once per server tick, so on vanilla they change nothing, and Hypixel mode cancels the use
 * (a vanilla server stops using an item when the held slot changes).
 */
public class FastEat extends Module {
    private static final int FULL_USE_TICKS = 32;
    private static final float FALLBACK_TIMER = 2.0F;

    private boolean timerSet;

    public FastEat() {
        super(ModuleCategory.PLAYER, "FastEat", "Allows you to eat faster");
        this.addLegacyName("FastUse");
        this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Hypixel", "Timer"));
        this.registerSetting(new NumberSetting<Float>("Speed", "Eating speed.", 0.55F, 0.0F, 1.0F, 0.01F));
        this.registerSetting(new BooleanSetting("Fast Place", "Places blocks faster (was FastPlace)", false));
        this.registerSetting(new BooleanSetting("Reduce Delay", "Makes block placement faster, but not too much!", true));
    }

    @Override
    public void onDisable() {
        this.resetTimer();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || mc.getConnection() == null) {
            return;
        }

        if (this.getBooleanValueFromSettingName("Fast Place")) {
            this.fastPlace(player);
        }
        this.fastEat(player);
    }

    private void fastPlace(LocalPlayer player) {
        if (!(player.getMainHandItem().getItem() instanceof BlockItem) || mc.hitResult == null
                || mc.hitResult.getType() != HitResult.Type.BLOCK) {
            return;
        }
        MinecraftRightClickDelayAccessor delay = (MinecraftRightClickDelayAccessor) mc;
        delay.sigmaPlayer$setRightClickDelay(this.getBooleanValueFromSettingName("Reduce Delay")
                ? Math.max(0, delay.sigmaPlayer$getRightClickDelay() - 1) : 0);
    }

    private void fastEat(LocalPlayer player) {
        ItemStack using = player.getUseItem();
        boolean eating = player.isUsingItem() && (using.getUseAnimation() == ItemUseAnimation.EAT
                || using.getUseAnimation() == ItemUseAnimation.DRINK);
        if (!eating || player.getUseItemRemainingTicks() >= this.getNumberValueBySettingName("Speed") * FULL_USE_TICKS) {
            this.resetTimer();
            return;
        }

        switch (this.getStringSettingValueByName("Mode")) {
            case "Timer" -> {
                Module timer = ItemModuleUtil.findModule("Timer");
                if (timer == null || !timer.isEnabled()) {
                    GameTimer.setSpeed(timer != null ? timer.getNumberValueBySettingName("Timer") : FALLBACK_TIMER);
                    this.timerSet = true;
                }
            }
            case "Hypixel" -> {
                int selected = player.getInventory().getSelectedSlot();
                int other = selected + 1 >= Inventory.getSelectionSize() ? 0 : selected + 1;
                mc.getConnection().send(new ServerboundSetCarriedItemPacket(other));
                mc.getConnection().send(new ServerboundSetCarriedItemPacket(selected));
            }
            default -> {
                int packets = player.getUseItemRemainingTicks() + 2;
                for (int i = 0; i < packets; i++) {
                    mc.getConnection().send(new ServerboundMovePlayerPacket.StatusOnly(player.onGround(), player.horizontalCollision));
                }
            }
        }
    }

    private void resetTimer() {
        if (this.timerSet) {
            GameTimer.reset();
            this.timerSet = false;
        }
    }
}
