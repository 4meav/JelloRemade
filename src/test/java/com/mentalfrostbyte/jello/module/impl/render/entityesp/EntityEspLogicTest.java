package com.mentalfrostbyte.jello.module.impl.render.entityesp;

import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure logic of lane ESPE's modules: ItemESP merging and colours, EntityOwner name fallback. */
class EntityEspLogicTest {
    private record Drop(String item, double x) {
    }

    private static List<List<Drop>> cluster(List<Drop> drops, double radius) {
        return ItemClusters.cluster(drops, (a, b) -> a.item().equals(b.item()),
                (a, b) -> (a.x() - b.x()) * (a.x() - b.x()), radius);
    }

    @Test
    void mergesChainsOfTheSameItemWithinTheRadius() {
        Drop a = new Drop("diamond", 0.0);
        Drop b = new Drop("diamond", 0.9);
        Drop c = new Drop("diamond", 1.8);
        Drop far = new Drop("diamond", 5.0);
        Drop dirt = new Drop("dirt", 0.5);
        List<List<Drop>> clusters = cluster(List.of(a, dirt, b, far, c), 1.0);
        assertEquals(List.of(List.of(a, b, c), List.of(dirt), List.of(far)), clusters);
    }

    @Test
    void zeroRadiusKeepsEveryDropAlone() {
        Drop a = new Drop("diamond", 0.0);
        Drop b = new Drop("diamond", 0.0);
        assertEquals(List.of(List.of(a), List.of(b)), cluster(List.of(a, b), 0.0));
    }

    @Test
    void rarityColoursMatchTheTooltip() {
        assertEquals(0xFFFFFF55, ItemESP.rarityColor(Rarity.UNCOMMON));
        assertEquals(0xFF55FFFF, ItemESP.rarityColor(Rarity.RARE));
        assertEquals(0xFFFF55FF, ItemESP.rarityColor(Rarity.EPIC));
        assertEquals(0xFFFFFFFF, ItemESP.rarityColor(Rarity.COMMON));
    }

    @Test
    void ownerNameFallsBackInOrderThenUnknown() {
        UUID id = UUID.randomUUID();
        Function<UUID, String> none = uuid -> null;
        Function<UUID, String> blank = uuid -> " ";
        Function<UUID, String> tab = uuid -> "TabName";
        Function<UUID, String> cache = uuid -> "CachedName";
        assertEquals("TabName", EntityOwner.firstKnown(id, List.of(none, tab, cache)));
        assertEquals("CachedName", EntityOwner.firstKnown(id, List.of(none, blank, cache)));
        assertEquals(EntityOwner.UNKNOWN, EntityOwner.firstKnown(id, List.of(none, blank)));
    }
}
