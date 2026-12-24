package com.mentalfrostbyte.jello.gui.impl.jello.hub;

import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.plugin.store.PluginStore;
import com.mentalfrostbyte.jello.plugin.store.StoreEntry;

/** The numbers beside the menu's rows. */
final class HubNews {
    private HubNews() {
    }

    /** Friends online now. */
    static int friends() {
        NetworkClient orbit = NetworkClient.get();
        if (!orbit.joined()) {
            return 0;
        }

        int online = 0;
        for (NetModels.Friend friend : orbit.friends()) {
            if (friend.presence().state() != NetModels.State.OFFLINE) {
                online++;
            }
        }

        return online;
    }

    /** Installed plugins with a newer version in the store. */
    static int pluginUpdates() {
        int updates = 0;
        for (StoreEntry plugin : PluginStore.get().view().plugins()) {
            if (plugin.canUpdate()) {
                updates++;
            }
        }

        return updates;
    }
}
