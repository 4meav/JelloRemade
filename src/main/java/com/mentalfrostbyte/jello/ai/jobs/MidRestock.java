package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.mine.Drops;
import com.mentalfrostbyte.jello.ai.storage.Storage;
import com.mentalfrostbyte.jello.ai.storage.StorageRoom;
import com.mentalfrostbyte.jello.ai.storage.StorageStore;
import com.mentalfrostbyte.jello.ai.storage.StorageSwitch;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Restock during long jobs: what {@link RestockWatch} decides, with the game's bag, list and storage room. */
final class MidRestock {
    static final int EVERY = 20;

    private final RestockWatch watch = new RestockWatch();
    /** What the trip under way is for; counted as failed until it is back. */
    private Set<String> under = Set.of();

    void clear() {
        this.watch.clear();
        this.under = Set.of();
    }

    /** Jobs that are long work: not a walk, a flight, a trade or a chest trip. */
    static boolean longJob(JobSpec spec) {
        return spec instanceof JobSpec.Mine || spec instanceof JobSpec.Area || spec instanceof JobSpec.Farm || spec instanceof JobSpec.Fill
                || spec instanceof JobSpec.Build || spec instanceof JobSpec.Goal;
    }

    /** Items the job brings in or puts away itself: when those are gone it is no shortage. */
    static Set<String> own(JobSpec spec) {
        return switch (spec) {
            case JobSpec.Mine m -> Drops.counted(m.blocks(), m.rules().silkTouch());
            case JobSpec.Goal g -> Set.of(g.item());
            case JobSpec.Farm f -> {
                Set<String> out = new HashSet<>();
                for (JobSpec.Crop c : JobSpec.Crop.values()) {
                    if (f.farms(c)) {
                        out.addAll(crop(c));
                    }
                }
                yield out;
            }
            default -> Set.of();
        };
    }

    private static List<String> crop(JobSpec.Crop crop) {
        return switch (crop) {
            case WHEAT -> List.of("minecraft:wheat", "minecraft:wheat_seeds");
            case CARROTS -> List.of("minecraft:carrot");
            case POTATOES -> List.of("minecraft:potato", "minecraft:poisonous_potato");
            case BEETROOT -> List.of("minecraft:beetroot", "minecraft:beetroot_seeds");
            case NETHER_WART -> List.of("minecraft:nether_wart");
            case SUGAR_CANE -> List.of("minecraft:sugar_cane");
            case MELON -> List.of("minecraft:melon_slice", "minecraft:melon");
            case PUMPKIN -> List.of("minecraft:pumpkin");
            case COCOA -> List.of("minecraft:cocoa_beans");
            case SWEET_BERRIES -> List.of("minecraft:sweet_berries");
        };
    }

    /** The trip to make now, or null. The job isn't paused yet. */
    @Nullable RestockErrand look(JelloAiEngine ai, JobSpec spec, LocalPlayer player, long tick) {
        StorageStore store = StorageStore.current();
        if (store == null || !store.is(StorageSwitch.RESTOCK_DURING) || !longJob(spec)) {
            return null;
        }
        Set<String> keep = new java.util.LinkedHashSet<>(store.keep().keySet());
        keep.removeAll(own(spec));
        StorageRoom room = Storage.room();
        Set<String> due = this.watch.due(keep, id -> Storage.onPlayer(player, id), id -> room == null ? 0 : Storage.stored(player, id, room),
                room == null ? -1 : room.distance(player.getX(), player.getY(), player.getZ()), tick);
        if (due.isEmpty() || room == null || player.containerMenu != player.inventoryMenu || player.isSleeping()) {
            return null;
        }
        this.under = due;
        // Everything else that is short comes along, where the room has it.
        Map<String, Integer> want = new LinkedHashMap<>();
        for (String id : keep) {
            if (due.contains(id) || Storage.onPlayer(player, id) < store.keep().get(id) && Storage.stored(player, id, room) > 0) {
                want.put(id, store.keep().get(id));
            }
        }
        return new RestockErrand(ai, want, room, GoalPlan.itemName(due.iterator().next()));
    }

    /** The trip ended, or was given up. */
    void done(@Nullable LocalPlayer player, long tick) {
        StorageRoom room = Storage.room();
        this.watch.done(this.under, id -> player == null ? 0 : Storage.onPlayer(player, id),
                id -> player == null || room == null ? 0 : Storage.stored(player, id, room), tick);
        this.under = Set.of();
    }
}
