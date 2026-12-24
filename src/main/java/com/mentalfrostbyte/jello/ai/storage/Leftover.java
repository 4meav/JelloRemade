package com.mentalfrostbyte.jello.ai.storage;

import com.mentalfrostbyte.jello.preview.EnderChestCache;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a sort that was stopped left in the bag, so the next one in the same room puts it away. Only what is there on top
 * of the player's own from back then counts. Until the game closes.
 */
public final class Leftover {
    private record Left(String where, KindBook book, Map<String, Integer> carry, Map<String, Integer> own) {
    }

    private static @Nullable Left left;

    private Leftover() {
    }

    private static String where(LocalPlayer player) {
        return EnderChestCache.currentKey() + " " + Storage.dimension(player.level());
    }

    private static Map<String, Integer> bag(LocalPlayer player, KindBook book) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            stacks.add(player.getInventory().getItem(i));
        }
        return book.counts(stacks);
    }

    /** A sort ended with {@code carry} of the room's things in the bag; with nothing, there is no more to remember. */
    public static void set(LocalPlayer player, KindBook book, Map<String, Integer> carry) {
        if (carry.isEmpty()) {
            left = null;
            return;
        }
        Map<String, Integer> own = bag(player, book);
        carry.forEach((k, n) -> own.merge(k, -n, Integer::sum));
        left = new Left(where(player), book, Map.copyOf(carry), own);
    }

    /** What of it is still in the bag, by {@code book}'s keys; empty in another world or dimension. */
    public static Map<String, Integer> now(LocalPlayer player, KindBook book) {
        Left l = left;
        Map<String, Integer> out = new TreeMap<>();
        if (l == null || !l.where.equals(where(player))) {
            return out;
        }
        Map<String, Integer> bag = bag(player, l.book);
        l.carry.forEach((k, n) -> {
            int still = still(n, l.own.getOrDefault(k, 0), bag.getOrDefault(k, 0));
            if (still > 0) {
                out.merge(book.key(l.book.stack(k)), still, Integer::sum);
            }
        });
        return out;
    }

    /** Of {@code left} that were on top of {@code own}, how many are there with {@code has} in the bag now. */
    static int still(int left, int own, int has) {
        return Math.clamp((long) has - own, 0, left);
    }
}
