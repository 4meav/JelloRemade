package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;

/**
 * The crosshair stops on water and lava, so a held block is placed on the liquid's surface like on any block. New
 * module (module wave, player lane).
 * <p>The crosshair pick of the local player includes fluids ({@code LocalPlayerPickWaveMixin}). The block then goes
 * into the liquid's own space: liquids are replaceable, so vanilla's placement (client and server) puts it there.
 * With "Only with blocks" (default) this happens only while a hand holds a block, so a pickaxe does not start
 * "mining" water and buckets keep their own aiming.
 */
public class LiquidInteract extends Module {
    private final BooleanSetting onlyWithBlocks;

    public LiquidInteract() {
        super(ModuleCategory.WORLD, "LiquidInteract", "Place blocks on water and lava");
        this.registerSetting(this.onlyWithBlocks = new BooleanSetting("Only with blocks", "Only target liquids while you hold a block", true));
    }

    /** True when the crosshair pick of {@code camera} should stop on fluids. */
    public static boolean targetsFluids(Entity camera) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (camera != player || !(ItemModuleUtil.findModule("LiquidInteract") instanceof LiquidInteract module) || !module.isEnabled()) {
            return false;
        }
        return !module.onlyWithBlocks.getCurrentValue()
                || player.getMainHandItem().getItem() instanceof BlockItem
                || player.getOffhandItem().getItem() instanceof BlockItem;
    }
}
