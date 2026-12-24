package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When a long job stops to restock, and that it can't go round in circles. */
class RestockWatchTest {
    private static final String TORCH = "minecraft:torch";
    private static final String BREAD = "minecraft:bread";
    private final RestockWatch watch = new RestockWatch();
    private final Map<String, Integer> you = new HashMap<>();
    private final Map<String, Integer> room = new HashMap<>();
    private long tick;

    private Set<String> due(double far) {
        this.tick += 20;
        return this.watch.due(Set.of(TORCH, BREAD), id -> this.you.getOrDefault(id, 0), id -> this.room.getOrDefault(id, 0), far, this.tick);
    }

    private void back(Set<String> items) {
        this.watch.done(items, id -> this.you.getOrDefault(id, 0), id -> this.room.getOrDefault(id, 0), this.tick);
    }

    @Test
    void onlyWhatRanOut() {
        this.room.put(TORCH, 200);
        this.room.put(BREAD, 64);
        this.you.put(TORCH, 1);
        assertEquals(Set.of(), this.due(20), "bread was never there, one torch still is");
        this.you.put(TORCH, 0);
        assertEquals(Set.of(TORCH), this.due(20));
        this.you.put(TORCH, 64);
        this.room.put(TORCH, 136);
        this.back(Set.of(TORCH));
        assertEquals(Set.of(), this.due(20));
        this.tick += RestockWatch.SOON;
        this.you.put(TORCH, 0);
        assertEquals(Set.of(TORCH), this.due(20), "used up again, a good while later");
    }

    @Test
    void notWithoutARoomNearBy() {
        this.you.put(TORCH, 1);
        this.due(0);
        this.you.put(TORCH, 0);
        assertEquals(Set.of(), this.due(10), "the room has none");
        this.room.put(TORCH, 64);
        assertEquals(Set.of(), this.due(-1), "no room in this dimension");
        assertEquals(Set.of(), this.due(RestockWatch.FAR + 1));
        assertEquals(Set.of(TORCH), this.due(RestockWatch.FAR));
    }

    @Test
    void oneTryUntilTheRoomChanges() {
        this.room.put(TORCH, 64);
        this.you.put(TORCH, 1);
        this.due(0);
        this.you.put(TORCH, 0);
        assertEquals(Set.of(TORCH), this.due(10));
        this.back(Set.of(TORCH)); // couldn't get there
        for (int i = 0; i < 500; i++) {
            assertEquals(Set.of(), this.due(10));
        }
        this.room.put(TORCH, 128);
        assertEquals(Set.of(TORCH), this.due(10));
        this.back(Set.of(TORCH));
        assertEquals(Set.of(), this.due(10));
        this.watch.clear();
        assertEquals(Set.of(), this.due(10), "the next job didn't have any either");
        this.you.put(TORCH, 5);
        this.due(10);
        this.you.put(TORCH, 0);
        assertEquals(Set.of(TORCH), this.due(10));
    }

    @Test
    void goneAgainAtOnceIsNotWorthATrip() {
        this.room.put(TORCH, 640);
        this.you.put(TORCH, 1);
        this.due(0);
        int trips = 0;
        for (int i = 0; i < 200; i++) { // something throws them out every time
            this.you.put(TORCH, 0);
            Set<String> now = this.due(10);
            if (!now.isEmpty()) {
                trips++;
                this.you.put(TORCH, 64);
                this.room.merge(TORCH, -64, Integer::sum);
                this.back(now);
            }
        }
        assertEquals(1, trips);
    }

    @Test
    void whatAJobBringsInIsNoShortage() {
        JobSpec.Farm farm = JobSpec.Farm.around(net.minecraft.core.BlockPos.ZERO, 8, List.of(JobSpec.Crop.WHEAT), true, null, false, true, "");
        assertTrue(MidRestock.own(farm).contains("minecraft:wheat"));
        assertFalse(MidRestock.own(farm).contains("minecraft:carrot"));
        assertTrue(MidRestock.longJob(farm));
        assertFalse(MidRestock.longJob(new JobSpec.Sort("Storage")));
        assertFalse(MidRestock.longJob(new JobSpec.Restock(List.of(), false)));
    }
}
