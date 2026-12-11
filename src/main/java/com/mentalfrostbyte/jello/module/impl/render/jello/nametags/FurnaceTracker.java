package com.mentalfrostbyte.jello.module.impl.render.jello.nametags;

import net.minecraft.world.item.ItemStack;

/**
 * What NameTags knows about one furnace the player opened: slots and the four furnace data values the server syncs
 * while the menu is open, then a client-side estimate once it is closed.
 * <p>
 * 26.x clients have no recipes (1.21.2+), so the 1.16 smelt-result prediction ({@code RecipeReloadListener}, a
 * client-side recipe reload) is gone. The estimate only advances the bars and, when an item finishes, moves one input
 * into an output stack the server already showed us. An empty output stays "Empty" until the next sync.
 */
public class FurnaceTracker {
    public int windowId;
    /** Data 3: total cook time of the current item (1.16 field name kept). */
    public float smeltProgress;
    /** Data 2: cook progress. */
    public float smeltTime;
    /** Data 1: burn duration of the current fuel. */
    public int cooldown;
    /** Data 0: remaining burn time. */
    public int smeltDelay;
    public ItemStack inputStack = ItemStack.EMPTY;
    public ItemStack fuelStack = ItemStack.EMPTY;
    public ItemStack outputStack = ItemStack.EMPTY;

    public FurnaceTracker(int windowId) {
        this.windowId = windowId;
    }

    /** Old updateSmelting, one client tick, without recipe lookups. */
    public void updateSmelting() {
        boolean hasInput = !this.inputStack.isEmpty();
        if (this.smeltDelay > 0) {
            this.smeltDelay--;
            if (hasInput && this.smeltTime < this.smeltProgress) {
                this.smeltTime++;
            }
        } else if (!this.fuelStack.isEmpty() && hasInput) {
            this.fuelStack.shrink(1);
            this.smeltDelay = this.cooldown;
        } else {
            this.smeltTime = 0.0F;
        }

        if (this.smeltProgress != 0.0F && this.smeltTime >= this.smeltProgress) {
            this.smeltTime = 0.0F;
            if (hasInput) {
                this.inputStack.shrink(1);
                if (!this.outputStack.isEmpty() && this.outputStack.getCount() < this.outputStack.getMaxStackSize()) {
                    this.outputStack.grow(1);
                }
            }
        }
    }

    /** The output to show, or null when there is none (old refreshOutput minus the recipe prediction). */
    public ItemStack refreshOutput() {
        return this.outputStack.isEmpty() ? null : this.outputStack;
    }

    public void setSlot(int slot, ItemStack stack) {
        switch (slot) {
            case 0 -> this.inputStack = stack.copy();
            case 1 -> this.fuelStack = stack.copy();
            case 2 -> this.outputStack = stack.copy();
            default -> {
            }
        }
    }

    public void setData(int id, int value) {
        switch (id) {
            case 0 -> this.smeltDelay = value;
            case 1 -> this.cooldown = value;
            case 2 -> this.smeltTime = (float) value;
            case 3 -> this.smeltProgress = (float) value;
            default -> {
            }
        }
    }
}
