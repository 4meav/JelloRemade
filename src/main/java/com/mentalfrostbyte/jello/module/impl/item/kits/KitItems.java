package com.mentalfrostbyte.jello.module.impl.item.kits;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemContainerContents;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Item keys for kits: the item id, and for potions which potion ("minecraft:splash_potion#minecraft:strength"). */
public final class KitItems {
    private KitItems() {
    }

    public static @Nullable String key(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null && potion.potion().isPresent()) {
            Optional<String> name = potion.potion().get().unwrapKey().map(key -> key.identifier().toString());
            if (name.isPresent()) {
                return id + "#" + name.get();
            }
        }
        return id;
    }

    public static KitPlanner.@Nullable Stack stackOf(ItemStack stack) {
        String key = key(stack);
        return key == null ? null : new KitPlanner.Stack(key, stack.getCount());
    }

    /** The inventory as kit stacks, by inventory index (0-40). */
    public static KitPlanner.Stack[] snapshot(Inventory inventory) {
        KitPlanner.Stack[] stacks = new KitPlanner.Stack[KitPlanner.SLOTS];
        for (int i = 0; i < KitPlanner.SLOTS; i++) {
            stacks[i] = stackOf(inventory.getItem(i));
        }
        return stacks;
    }

    /** What a shulker box item holds, or null when {@code stack} is no shulker box. */
    public static @Nullable List<KitPlanner.Stack> shulkerContents(ItemStack stack) {
        if (!stack.is(net.minecraft.tags.ItemTags.SHULKER_BOXES)) {
            return null;
        }
        ItemContainerContents contents = stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        List<KitPlanner.Stack> stacks = new ArrayList<>();
        contents.nonEmptyItemCopyStream().forEach(item -> {
            KitPlanner.Stack kitStack = stackOf(item);
            if (kitStack != null) {
                stacks.add(kitStack);
            }
        });
        return stacks;
    }

    /** An item stack to draw for {@code key}. */
    public static ItemStack display(String key, int count) {
        int hash = key.indexOf('#');
        Identifier id = Identifier.tryParse(hash < 0 ? key : key.substring(0, hash));
        Item item = id == null ? Items.BARRIER : BuiltInRegistries.ITEM.getValue(id);
        if (hash >= 0) {
            Identifier potionId = Identifier.tryParse(key.substring(hash + 1));
            Optional<Holder.Reference<Potion>> potion = potionId == null ? Optional.empty() : BuiltInRegistries.POTION.get(potionId);
            if (potion.isPresent()) {
                ItemStack stack = PotionContents.createItemStack(item, potion.get());
                stack.setCount(Math.max(1, count));
                return stack;
            }
        }
        return new ItemStack(item, Math.max(1, count));
    }

    /** "Totem of Undying". */
    public static String name(String key) {
        return display(key, 1).getHoverName().getString();
    }
}
