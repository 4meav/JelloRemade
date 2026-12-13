package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Shiny Pots (PvP visuals, cosmetic only): potions, splash potions and lingering potions get the enchantment glint
 * ({@code mixin.pvpvisuals.PvpItemStackMixin} on {@code ItemStack.hasFoil}).
 */
public class ShinyPots extends Module {
    /** The module while it is on, for the item stack mixin. */
    public static volatile @Nullable ShinyPots active;

    public ShinyPots() {
        super(ModuleCategory.RENDER, "Shiny Pots", "Potions get the enchantment glint");
    }

    @Override
    public void onEnable() {
        active = this;
    }

    @Override
    public void onDisable() {
        active = null;
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    /** Whether the stack is a potion that should glint. */
    public static boolean shines(ItemStack stack) {
        ShinyPots module = active;
        return module != null && module.isEnabled()
                && (stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION));
    }
}
