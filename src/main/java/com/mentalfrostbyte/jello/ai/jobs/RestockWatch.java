package com.mentalfrostbyte.jello.ai.jobs;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * Decides when a long job stops to restock: something on the keep list that was on the player is all gone, and the storage
 * room near by has more of it. Every item gets one try. After one that brought nothing, or brought something that was gone
 * again at once, it is left alone until the room holds another number of it or the next job starts. No game in here.
 */
final class RestockWatch {
    /** The room is at most this many blocks away: about 45 seconds each way on open ground. */
    static final int FAR = 200;
    /** Gone again within a minute of coming back with it: fetching doesn't help. */
    static final int SOON = 1200;

    /** On the player at some point of this job. */
    private final Set<String> had = new HashSet<>();
    /** No use fetching, with how many the room held then. */
    private final Map<String, Integer> given = new HashMap<>();
    private final Map<String, Long> back = new HashMap<>();

    /** A new job: every item gets its try again. */
    void clear() {
        this.had.clear();
        this.given.clear();
        this.back.clear();
    }

    /**
     * What to fetch now; empty for nothing.
     *
     * @param keep   the items on the list that this job isn't after itself
     * @param onYou  how many the player has of one
     * @param inRoom how many the room is known to hold of one
     * @param far    blocks to the room, negative when there is none in this dimension
     */
    Set<String> due(Set<String> keep, ToIntFunction<String> onYou, ToIntFunction<String> inRoom, double far, long tick) {
        Set<String> out = new LinkedHashSet<>();
        for (String item : keep) {
            if (onYou.applyAsInt(item) > 0) {
                this.had.add(item);
                continue;
            }
            if (!this.had.contains(item) || far < 0 || far > FAR) {
                continue;
            }
            int there = inRoom.applyAsInt(item);
            Long since = this.back.remove(item);
            if (since != null && tick - since < SOON) {
                this.given.put(item, there);
            }
            if (there > 0 && this.given.getOrDefault(item, -1) != there) {
                out.add(item);
            }
        }
        return out;
    }

    /** The trip for {@code items} is over, whatever came of it. */
    void done(Set<String> items, ToIntFunction<String> onYou, ToIntFunction<String> inRoom, long tick) {
        for (String item : items) {
            if (onYou.applyAsInt(item) > 0) {
                this.given.remove(item);
                this.back.put(item, tick);
            } else {
                this.given.put(item, inRoom.applyAsInt(item));
            }
        }
    }
}
