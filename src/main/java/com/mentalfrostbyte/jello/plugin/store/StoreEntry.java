package com.mentalfrostbyte.jello.plugin.store;

import org.jspecify.annotations.Nullable;

/**
 * One row of the store: a plugin and how it is doing.
 *
 * @param listing   what the list says about it; null for a plugin the store put there that is no longer in the list
 * @param state     how it is doing
 * @param message   the reason or the next step in one plain line ("Restart Minecraft to start it."), or ""
 * @param progress  while downloading, how much has arrived from 0 to 1; else 0
 * @param installed the version in the mods folder, or null
 * @param waiting   what a restart will do, or null; set only with {@link State#WAITING_FOR_RESTART}
 * @param canInstall {@link PluginStore#install} can be asked for now (also to try again, or to keep one that is on its way out)
 * @param canUpdate {@link PluginStore#update} can be asked for now
 * @param canRemove {@link PluginStore#remove} can be asked for now
 */
public record StoreEntry(String id, String title, @Nullable StoreListing listing, State state, String message, float progress,
                         @Nullable String installed, @Nullable Waiting waiting, boolean canInstall, boolean canUpdate, boolean canRemove) {
    public enum State {
        /** Not installed, and it can be. */
        AVAILABLE,
        /** Its jar is on its way. */
        DOWNLOADING,
        INSTALLED,
        /** Installed, and the list has a newer version that runs here. */
        UPDATE_READY,
        /** Installed, updated or removed: it takes effect at the next start. */
        WAITING_FOR_RESTART,
        /** Not installed, and it can't run here; the message says why. */
        NOT_COMPATIBLE,
        /** The last try to install, update or remove it failed; the message says why. */
        FAILED
    }

    public enum Waiting {
        START,
        UPDATE,
        REMOVE
    }
}
