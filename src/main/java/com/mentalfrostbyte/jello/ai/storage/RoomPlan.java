package com.mentalfrostbyte.jello.ai.storage;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A room's containers and contents in the planner's terms. */
public final class RoomPlan {
    private RoomPlan() {
    }

    /** The planner's boxes, in the order of {@code room}; {@code holds} by {@link StorageScan.Found#pos}, nothing for a missing one. */
    public static List<StoragePlanner.Box> boxes(List<StorageScan.Found> room, Map<BlockPos, Map<String, Integer>> holds, Map<BlockPos, Integer> sizes) {
        List<StoragePlanner.Box> out = new ArrayList<>();
        for (StorageScan.Found f : room) {
            out.add(new StoragePlanner.Box(sizes.getOrDefault(f.pos(), f.size()), f.shulker(), f.labels(), holds.getOrDefault(f.pos(), Map.of()),
                    f.pos().getX(), f.pos().getY(), f.pos().getZ()));
        }
        return out;
    }

    /** The player's rules by number of the box; one for a container that isn't there is no rule. */
    public static Map<String, Integer> rules(StorageRoom set, List<StorageScan.Found> room) {
        Map<String, Integer> out = new HashMap<>();
        set.rules().forEach((what, pos) -> {
            for (int i = 0; i < room.size(); i++) {
                if (room.get(i).covers(pos)) {
                    out.put(what, i);
                }
            }
        });
        return out;
    }
}
