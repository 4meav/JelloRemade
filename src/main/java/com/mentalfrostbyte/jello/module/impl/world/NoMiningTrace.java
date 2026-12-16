package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Supplier;

/**
 * Mine through entities: when the crosshair lands on an entity standing in front of a block in reach, it targets the
 * block instead. New module (module wave, player lane).
 * <p>Hooked after vanilla's crosshair pick of the local player ({@code LocalPlayerPickWaveMixin}): an entity result is
 * replaced by the block pick along the same view, when that block is within block reach. With "Only with tools"
 * (default) only while holding a pickaxe, axe, shovel, hoe or shears, so a sword still hits mobs. Not applied while
 * KillAura's raytrace aims the pick along its own rotation.
 */
public class NoMiningTrace extends Module {
    private final BooleanSetting onlyWithTools;

    public NoMiningTrace() {
        super(ModuleCategory.WORLD, "NoMiningTrace", "Mine blocks through entities");
        this.registerSetting(this.onlyWithTools = new BooleanSetting("Only with tools", "Only while you hold a pickaxe, axe, shovel, hoe or shears", true));
    }

    /**
     * The crosshair result to use: {@code vanilla}, or the block behind the entity it hit. {@code blockPick} is
     * vanilla's block-only pick along the view, up to {@code blockRange}.
     */
    public static HitResult filter(Entity camera, HitResult vanilla, double blockRange, float partialTicks,
                                   Supplier<HitResult> blockPick) {
        if (!(vanilla instanceof EntityHitResult) || !applies(camera)) {
            return vanilla;
        }
        HitResult block = blockPick.get();
        Vec3 eye = camera.getEyePosition(partialTicks);
        return block.getType() == HitResult.Type.BLOCK && block.getLocation().closerThan(eye, blockRange) ? block : vanilla;
    }

    private static boolean applies(Entity camera) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (camera != player || RotationService.isPickOverride()
                || !(ItemModuleUtil.findModule("NoMiningTrace") instanceof NoMiningTrace module) || !module.isEnabled()) {
            return false;
        }
        return !module.onlyWithTools.getCurrentValue() || isMiningTool(player.getMainHandItem());
    }

    private static boolean isMiningTool(ItemStack stack) {
        return stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)
                || stack.is(Items.SHEARS);
    }
}
