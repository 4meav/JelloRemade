package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * A search box in inventory and container screens (not the creative inventory, which has its own); slots whose item
 * does not match are dimmed. Matches the item's name and its registry id. UI in mixin.pvpqol.AbstractContainerScreenMixin.
 */
public class InventorySearch extends Module {
    public InventorySearch() {
        super(ModuleCategory.GUI, "InventorySearch", "Search box that dims non-matching slots");
    }

    public static @Nullable InventorySearch active() {
        InventorySearch module = Client.getInstance().getModule(InventorySearch.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** True if {@code stack} matches the lower-case {@code query}; an empty query matches everything. */
    public static boolean matches(ItemStack stack, String query) {
        if (query.isEmpty() || stack.isEmpty()) {
            return true;
        }
        if (stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(query)) {
            return true;
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().contains(query.replace(' ', '_'));
    }
}
