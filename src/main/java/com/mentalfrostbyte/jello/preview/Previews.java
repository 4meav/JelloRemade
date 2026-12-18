package com.mentalfrostbyte.jello.preview;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.gui.InventoryPreview;
import net.minecraft.client.Minecraft;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jspecify.annotations.Nullable;

import java.util.List;
import com.mentalfrostbyte.compat.DyeCompat;

/** Builds the {@link PreviewContent} for an item stack. */
public final class Previews {
    /** Undyed shulker box purple (the block's average colour). */
    public static final int SHULKER_PURPLE = 0x946994;
    /** Ender chest green-teal. */
    public static final int ENDER_TEAL = 0x1F5C55;
    private static final int SHULKER_SLOTS = 27;

    private Previews() {
    }

    /** The hover preview of {@code stack} under the module's settings, or null for none. */
    public static @Nullable PreviewContent forTooltip(ItemStack stack, InventoryPreview module) {
        if (stack.isEmpty() || (module.on(InventoryPreview.SHIFT_ONLY) && !Minecraft.getInstance().hasShiftDown())) {
            return null;
        }
        return forStack(stack, module);
    }

    /** True if {@code stack} would get a preview with Shift held (for the "Hold Shift" hint). */
    public static boolean hasPreview(ItemStack stack, InventoryPreview module) {
        return !stack.isEmpty() && forStack(stack, module) != null;
    }

    private static @Nullable PreviewContent forStack(ItemStack stack, InventoryPreview module) {
        if (isShulker(stack)) {
            return module.on(InventoryPreview.SHULKERS) ? shulker(stack) : null;
        }

        if (stack.is(Items.ENDER_CHEST)) {
            return module.on(InventoryPreview.ENDER_CHEST) ? enderChest() : null;
        }

        if (stack.is(Items.FILLED_MAP) && module.on(InventoryPreview.MAPS)) {
            MapId id = stack.get(DataComponents.MAP_ID);
            Minecraft minecraft = Minecraft.getInstance();
            MapItemSavedData data = id != null && minecraft.level != null ? minecraft.level.getMapData(id) : null;
            if (data != null) {
                return PreviewContent.map(stack.getHoverName().getString(), id, data, 128.0F * module.getNumberValueBySettingName(InventoryPreview.MAP_SCALE));
            }
        }
        return null;
    }

    public static boolean isShulker(ItemStack stack) {
        return stack.is(ItemTags.SHULKER_BOXES);
    }

    /** A shulker box's grid, or null if it is empty. */
    public static @Nullable PreviewContent shulker(ItemStack stack) {
        List<ItemStack> slots = shulkerSlots(stack);
        if (slots.stream().allMatch(ItemStack::isEmpty)) {
            return null;
        }
        return PreviewContent.grid(stack.getHoverName().getString(), null, slots, 9, shulkerColor(stack));
    }

    /** The 27 slots of a shulker box item, from {@code DataComponents.CONTAINER}. */
    public static List<ItemStack> shulkerSlots(ItemStack stack) {
        ItemContainerContents contents = stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        NonNullList<ItemStack> slots = NonNullList.withSize(Math.max(SHULKER_SLOTS, contents.size()), ItemStack.EMPTY);
        contents.copyInto(slots);
        return slots.size() > SHULKER_SLOTS ? List.copyOf(slots.subList(0, SHULKER_SLOTS)) : slots;
    }

    /** The box's dye colour as RGB, or the undyed purple. */
    public static int shulkerColor(ItemStack stack) {
        if (Block.byItem(stack.getItem()) instanceof ShulkerBoxBlock box) {
            DyeColor color = box.getColor();
            if (color != null) {
                return DyeCompat.textureDiffuse(color) & 0xFFFFFF;
            }
        }
        return SHULKER_PURPLE;
    }

    /** The cached ender chest of this server or world; an empty grid saying so if it was never seen. */
    public static PreviewContent enderChest() {
        EnderChestCache.Entry entry = EnderChestCache.current();
        if (entry == null) {
            return PreviewContent.grid(JelloText.t("preview.enderChest", "Ender Chest"), JelloText.t("preview.notSeen", "not seen yet"), EnderChestCache.emptySlots(), 9, ENDER_TEAL);
        }
        return PreviewContent.grid(JelloText.t("preview.enderChest", "Ender Chest"), PreviewPanel.ago(entry.savedAt()), entry.slots(), 9, ENDER_TEAL);
    }
}
