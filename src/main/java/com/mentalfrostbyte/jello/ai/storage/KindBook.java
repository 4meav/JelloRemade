package com.mentalfrostbyte.jello.ai.storage;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Names for what stacks together: "minecraft:torch", and "minecraft:torch#2" for one with another name or enchantment. */
public final class KindBook {
    private final Map<String, List<ItemStack>> known = new HashMap<>();
    private final Map<String, StoragePlanner.Kind> kinds = new HashMap<>();

    public static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    public String key(ItemStack stack) {
        String id = id(stack);
        List<ItemStack> same = this.known.computeIfAbsent(id, i -> new ArrayList<>());
        for (int i = 0; i < same.size(); i++) {
            if (ItemStack.isSameItemSameComponents(same.get(i), stack)) {
                return key(id, i);
            }
        }
        same.add(stack.copyWithCount(1));
        String key = key(id, same.size() - 1);
        this.kinds.put(key, new StoragePlanner.Kind(key, id, StorageGroups.of(id), stack.getMaxStackSize(),
                !stack.getItem().canFitInsideContainerItems()));
        return key;
    }

    private static String key(String id, int i) {
        return i == 0 ? id : id + "#" + (i + 1);
    }

    /** One of the kind {@code key} names. */
    ItemStack stack(String key) {
        int at = key.indexOf('#');
        return this.known.get(idOf(key)).get(at < 0 ? 0 : Integer.parseInt(key.substring(at + 1)) - 1);
    }

    /** The item id in a key. */
    public static String idOf(String key) {
        int at = key.indexOf('#');
        return at < 0 ? key : key.substring(0, at);
    }

    /** How many of each kind; empty slots don't matter. */
    public Map<String, Integer> counts(Iterable<ItemStack> stacks) {
        Map<String, Integer> out = new TreeMap<>();
        for (ItemStack s : stacks) {
            if (!s.isEmpty()) {
                out.merge(this.key(s), s.getCount(), Integer::sum);
            }
        }
        return out;
    }

    /** Every kind named so far. */
    public Collection<StoragePlanner.Kind> kinds() {
        return List.copyOf(this.kinds.values());
    }
}
