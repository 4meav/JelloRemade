package com.mentalfrostbyte.jello.plugin.store;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What the store shows. Never changes: {@link PluginStore#view()} gives a new one when something did.
 *
 * @param source  where the list came from
 * @param plugins the list's plugins in its order, then the store's own that are no longer in it
 */
public record StoreView(Source source, List<StoreEntry> plugins) {
    public enum Source {
        /** Not read yet, or looking for the first time. */
        LOADING,
        /** The newest list. */
        READY,
        /** No answer from the internet: the last good list, from the cache. */
        OFFLINE,
        /** There is no list: no answer and nothing in the cache, or it isn't published yet. */
        NONE
    }

    /** The plugin {@code id}, or null. */
    public @Nullable StoreEntry plugin(String id) {
        return this.plugins.stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
    }

    /** Something waits for a restart. */
    public boolean restartNeeded() {
        return this.plugins.stream().anyMatch(p -> p.state() == StoreEntry.State.WAITING_FOR_RESTART);
    }
}
