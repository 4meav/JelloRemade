package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * WAILA-style info about what the crosshair is on: name, icon, and for blocks the tool, tool tier and whether the
 * held item harvests it. Reads vanilla's own crosshair target ({@code Minecraft.hitResult}); it never extends the
 * range. Drawn by {@link BlockInfoElement}, a movable HUD element.
 */
public class BlockInfo extends Module {
    public static final String TOOL = "Tool info";
    public static final String ID = "Registry id";
    public static final String ENTITIES = "Entities";

    /** One line of the panel. */
    public record Line(String text, int color) {
    }

    /** What the panel shows. */
    public record Info(String title, ItemStack icon, List<Line> lines) {
    }

    static final int GRAY = 0xB0FFFFFF;
    static final int GREEN = 0xFF7EE081;
    static final int RED = 0xFFE57373;

    public BlockInfo() {
        super(ModuleCategory.GUI, "BlockInfo", "Shows the block or entity in your crosshair");
        this.registerSetting(new BooleanSetting(TOOL, "Show the tool and whether your held item harvests the block", true));
        this.registerSetting(new BooleanSetting(ID, "Show the registry id", true));
        this.registerSetting(new BooleanSetting(ENTITIES, "Also show entities", true));
        HudRegistry.register(new BlockInfoElement(this));
    }

    public static @Nullable BlockInfo active() {
        BlockInfo module = Client.getInstance().getModule(BlockInfo.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** The info for the current crosshair target, or null if there is none to show. */
    public @Nullable Info describe() {
        if (mc.player == null || mc.level == null) {
            return null;
        }
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            BlockState state = mc.level.getBlockState(blockHit.getBlockPos());
            if (state.isAir()) {
                return null;
            }
            return this.block(state, blockHit);
        }
        if (hit instanceof EntityHitResult entityHit && this.getBooleanValueFromSettingName(ENTITIES)) {
            return this.entity(entityHit.getEntity());
        }
        return null;
    }

    private Info block(BlockState state, BlockHitResult hit) {
        List<Line> lines = new ArrayList<>();
        var block = state.getBlock();
        if (this.getBooleanValueFromSettingName(ID)) {
            lines.add(new Line(BuiltInRegistries.BLOCK.getKey(block).toString(), GRAY));
        }
        if (this.getBooleanValueFromSettingName(TOOL)) {
            float hardness = state.getDestroySpeed(mc.level, hit.getBlockPos());
            if (hardness < 0.0F) {
                lines.add(new Line(JelloText.t("modtext.blockinfo.unbreakable", "Unbreakable"), RED));
            } else {
                String tool = toolOf(state);
                String tier = tierOf(state);
                String text = tool == null ? JelloText.t("modtext.blockinfo.anyTool", "Any tool") : tool;
                if (tier != null) {
                    text += JelloText.t("modtext.blockinfo.orBetter", " ({0} or better)", tier);
                }
                lines.add(new Line(JelloText.t("modtext.blockinfo.hardness", "{0}  |  Hardness {1}", text, trim(hardness)), GRAY));
                ItemStack held = mc.player.getMainHandItem();
                boolean harvests = !state.requiresCorrectToolForDrops() || held.isCorrectToolForDrops(state);
                lines.add(harvests ? new Line(JelloText.t("modtext.blockinfo.harvests", "Your held item harvests this"), GREEN) : new Line(JelloText.t("modtext.blockinfo.wrongTool", "Wrong tool: no drops"), RED));
            }
        }
        return new Info(block.getName().getString(), new ItemStack(block.asItem()), lines);
    }

    private Info entity(Entity entity) {
        List<Line> lines = new ArrayList<>();
        if (this.getBooleanValueFromSettingName(ID)) {
            lines.add(new Line(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(), GRAY));
        }
        ItemStack icon = entity instanceof ItemEntity item ? item.getItem() : ItemStack.EMPTY;
        return new Info(entity.getDisplayName().getString(), icon, lines);
    }

    private static @Nullable String toolOf(BlockState state) {
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
            return JelloText.t("modtext.blockinfo.pickaxe", "Pickaxe");
        } else if (state.is(BlockTags.MINEABLE_WITH_AXE)) {
            return JelloText.t("modtext.blockinfo.axe", "Axe");
        } else if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
            return JelloText.t("modtext.blockinfo.shovel", "Shovel");
        } else if (state.is(BlockTags.MINEABLE_WITH_HOE)) {
            return JelloText.t("modtext.blockinfo.hoe", "Hoe");
        }
        return null;
    }

    private static @Nullable String tierOf(BlockState state) {
        if (state.is(BlockTags.NEEDS_DIAMOND_TOOL)) {
            return JelloText.t("modtext.blockinfo.diamond", "Diamond");
        } else if (state.is(BlockTags.NEEDS_IRON_TOOL)) {
            return JelloText.t("modtext.blockinfo.iron", "Iron");
        } else if (state.is(BlockTags.NEEDS_STONE_TOOL)) {
            return JelloText.t("modtext.blockinfo.stone", "Stone");
        }
        return null;
    }

    private static String trim(float value) {
        return value == (int) value ? String.valueOf((int) value) : String.format(java.util.Locale.ROOT, "%.1f", value);
    }
}
