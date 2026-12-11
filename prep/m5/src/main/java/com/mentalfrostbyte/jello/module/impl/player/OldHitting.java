package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.HandAnimations;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;

import java.util.Set;

/**
 * Port of upstream player.OldHitting. The animation itself is {@link HandAnimations} (all ten upstream modes, same
 * maths), applied by FirstPersonHandsAndItemsRendererMixin straight in the hand renderer: no EventHandAnimation
 * round trip is needed.
 *
 * <p>Dropped with the 1.8/Via code (plan §2): the block packet sent when blocking starts ({@code CombatUtil.block()}),
 * the ViaManager entity list, and stripping the shield from the player's own equipment packets.
 */
public class OldHitting extends Module {
    /** Upstream's list of blocks that use the item key themselves, so pressing it on them must not block. */
    private static final Set<Block> INTERACTABLE = Set.of(
            Blocks.CHEST, Blocks.ENDER_CHEST, Blocks.TRAPPED_CHEST, Blocks.CRAFTING_TABLE, Blocks.BEACON,
            Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.ENCHANTING_TABLE, Blocks.ANVIL, Blocks.CHIPPED_ANVIL,
            Blocks.DAMAGED_ANVIL, Blocks.DISPENSER, Blocks.NOTE_BLOCK, Blocks.LEVER, Blocks.HOPPER, Blocks.DROPPER,
            Blocks.REPEATER, Blocks.COMPARATOR);

    private final HandAnimations.Settings animation = new HandAnimations.Settings();

    public OldHitting() {
        super(ModuleCategory.PLAYER, "OldHitting", "Reverts to 1.7/1.8 hitting");
        this.registerSetting(new ModeSetting("Animation", "Animation mode", 0, HandAnimations.MODES));
        this.registerSetting(new NumberSetting<>("XPos", "Default X position of the main hand", 0, -1, 1, 0.01F));
        this.registerSetting(new NumberSetting<>("YPos", "Default Y position of the main hand", 0, -1, 1, 0.01F));
        this.registerSetting(new NumberSetting<>("ZPos", "Default Z position of the main hand", 0, -1, 1, 0.01F));
        this.setAvailableOnClassic(true);
    }

    @Override
    public void onEnable() {
        this.readSettings();
        VisualsHooks.handAnimation = this.animation;
    }

    @Override
    public void onDisable() {
        if (VisualsHooks.handAnimation == this.animation) {
            VisualsHooks.handAnimation = null;
        }
        this.animation.blocking = false;
    }

    @EventTarget
    @HigherPriority
    public void onMotion(EventMotion event) {
        if (!event.isPre() || mc.player == null || mc.level == null) {
            return;
        }

        // A config load enables modules without calling onEnable.
        VisualsHooks.handAnimation = this.animation;
        this.readSettings();

        boolean sword = mc.player.getMainHandItem().is(ItemTags.SWORDS);
        Module killAura = Client.getInstance().moduleManager.getModuleByName("KillAura");
        boolean auraBlocking = killAura != null && killAura.isEnabled2();
        boolean canBlock = true;
        if (!mc.player.isShiftKeyDown() && !auraBlocking
                && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK) {
            Block block = mc.level.getBlockState(((BlockHitResult) mc.hitResult).getBlockPos()).getBlock();
            if (INTERACTABLE.contains(block)
                    || block instanceof ButtonBlock
                    || block instanceof FenceGateBlock
                    || block instanceof DoorBlock && block != Blocks.IRON_DOOR) {
                canBlock = false;
            }
        }

        this.animation.blocking = mc.options.keyUse.isDown() && sword && canBlock || auraBlocking;
    }

    private void readSettings() {
        this.animation.mode = this.getStringSettingValueByName("Animation");
        this.animation.x = this.getNumberValueBySettingName("XPos");
        this.animation.y = this.getNumberValueBySettingName("YPos");
        this.animation.z = this.getNumberValueBySettingName("ZPos");
    }
}
