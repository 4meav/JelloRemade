package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which Click GUI categories have the "+" (board mb03). */
class BuildPlusTest {
    @Test
    void everyCategoryButGuiHasIt() {
        for (ModuleCategory category : List.of(ModuleCategory.COMBAT, ModuleCategory.PLAYER, ModuleCategory.MOVEMENT,
                ModuleCategory.RENDER, ModuleCategory.WORLD, ModuleCategory.ITEM, ModuleCategory.MISC)) {
            assertTrue(BuildPlus.offered(category), category.name());
        }
        assertFalse(BuildPlus.offered(ModuleCategory.GUI));
    }
}
