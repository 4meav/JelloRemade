package com.mentalfrostbyte.jello.module.impl.world.b5;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BaseTorchBlock;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Jello only (beta 5, B5-WORLD): places a torch from your hotbar when the light where you stand drops low enough for
 * monsters to spawn: block light at or under "Block light" (0 since 1.18) and, with "Count daylight", little sky
 * light at this time of day (off: it also lights spots under the open sky by day, so they stay safe at night). A wall beside you is used first, else the floor. One torch per "Click delay".
 */
public class AutoLight extends Module {
    /** Monsters spawn where the sky light (darkened for the time of day) is at most this. */
    static final int SKY_SPAWN_MAX = 7;

    private BlockPlacer.@Nullable Target planned;
    private int slot = CombatHelper.NONE;
    private int cooldown;

    public AutoLight() {
        super(ModuleCategory.WORLD, "AutoLight", "Places a torch where mobs could spawn by you");
        this.registerSetting(new NumberSetting<Float>("Block light", "Place at or under this block light", 0.0F, 0.0F, 7.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Count daylight", "Off: also places under the open sky by day, so it stays safe at night", true));
        this.registerSetting(new NumberSetting<Float>("Click delay", "Ticks between two torches", 10.0F, 0.0F, 40.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at the spot before placing", true));
    }

    @Override
    public void onDisable() {
        this.planned = null;
        this.cooldown = 0;
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        if (!event.isPre()) {
            BlockPlacer.Target target = this.planned;
            this.planned = null;
            if (target != null && player != null) {
                CombatHelper.withSlot(this.slot, true, () -> BlockPlacer.place(mc, player, target));
                this.cooldown = (int) this.getNumberValueBySettingName("Click delay");
            }
            return;
        }
        this.planned = null;
        if (this.cooldown > 0) {
            this.cooldown--;
            return;
        }
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        BlockPos feet = player.blockPosition();
        if (!level.getBlockState(feet).canBeReplaced() || !level.getFluidState(feet).isEmpty()) {
            return;
        }
        int block = level.getBrightness(LightLayer.BLOCK, feet);
        int sky = level.getBrightness(LightLayer.SKY, feet) - level.getSkyDarken();
        if (!spawnable(block, sky, (int) this.getNumberValueBySettingName("Block light"), this.getBooleanValueFromSettingName("Count daylight"))) {
            return;
        }
        this.slot = CombatHelper.findHotbar(AutoLight::isTorch);
        if (this.slot == CombatHelper.NONE) {
            return;
        }
        BlockPlacer.Target target = BlockPlacer.findTorch(level, player.getEyePosition(), feet, player.blockInteractionRange(), pos -> false);
        if (target == null) {
            return;
        }
        this.planned = target;
        if (this.getBooleanValueFromSettingName("Rotate")) {
            CombatHelper.rotate(event, CombatHelper.aim(target.hit()));
        }
    }

    /** Whether monsters could spawn at this light: block light at or under the threshold and, if counted, a dark sky. */
    static boolean spawnable(int blockLight, int skyLight, int threshold, boolean countDaylight) {
        return blockLight <= threshold && (!countDaylight || skyLight <= SKY_SPAWN_MAX);
    }

    static boolean isTorch(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof BaseTorchBlock;
    }
}
