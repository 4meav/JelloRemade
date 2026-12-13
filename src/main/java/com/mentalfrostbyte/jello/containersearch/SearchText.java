package com.mentalfrostbyte.jello.containersearch;

import com.mentalfrostbyte.jello.preview.Previews;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * What a search can match in an item: its tooltip (name, enchantments, potion effects, lore and whatever else the
 * tooltip shows) and its registry id, plus, for a shulker box, the same text of every item inside it (read with
 * InventoryPreview's {@link Previews#shulkerSlots}). Lower case; cached per stack instance.
 */
public final class SearchText {
    /** How a stack matches a query. */
    public enum Match {
        NONE,
        /** The item itself. */
        ITEM,
        /** Only something inside it (a shulker box). */
        INSIDE
    }

    private static final Map<ItemStack, SearchText> CACHE = new WeakHashMap<>();

    private final String own;
    private final String inside;

    private SearchText(String own, String inside) {
        this.own = own;
        this.inside = inside;
    }

    public static Match match(ItemStack stack, String query) {
        if (stack.isEmpty() || query.isEmpty()) {
            return Match.NONE;
        }
        SearchText text = of(stack);
        if (text.own.contains(query)) {
            return Match.ITEM;
        }
        return text.inside.contains(query) ? Match.INSIDE : Match.NONE;
    }

    /** The lower-case form of what the user typed; blank means no search. */
    public static String normalize(@Nullable String query) {
        return query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
    }

    private static SearchText of(ItemStack stack) {
        SearchText cached = CACHE.get(stack);
        if (cached != null) {
            return cached;
        }

        boolean shulker = Previews.isShulker(stack);
        // A shulker box's tooltip lists its contents; those belong to "inside", so the box itself is only its name.
        String own = shulker ? nameText(stack) : ownText(stack);
        StringBuilder inside = new StringBuilder();
        if (shulker) {
            for (ItemStack content : Previews.shulkerSlots(stack)) {
                if (!content.isEmpty()) {
                    inside.append(ownText(content)).append('\n');
                }
            }
        }
        SearchText text = new SearchText(own, inside.toString());
        CACHE.put(stack, text);
        return text;
    }

    private static String nameText(ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return (stack.getHoverName().getString() + "\n" + id + "\n" + id.replace('_', ' ')).toLowerCase(Locale.ROOT);
    }

    private static String ownText(ItemStack stack) {
        StringBuilder text = new StringBuilder();
        Minecraft minecraft = Minecraft.getInstance();
        try {
            Item.TooltipContext context = minecraft.level != null ? Item.TooltipContext.of(minecraft.level) : Item.TooltipContext.EMPTY;
            for (Component line : stack.getTooltipLines(context, minecraft.player, TooltipFlag.NORMAL)) {
                text.append(line.getString()).append('\n');
            }
        } catch (RuntimeException exception) {
            // A modded or broken component: fall back to the name.
            text.append(stack.getHoverName().getString()).append('\n');
        }
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        text.append(id).append('\n').append(id.replace('_', ' '));
        return text.toString().toLowerCase(Locale.ROOT);
    }
}
