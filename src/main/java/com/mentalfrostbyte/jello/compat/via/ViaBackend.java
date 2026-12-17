package com.mentalfrostbyte.jello.compat.via;

import net.minecraft.client.multiplayer.ServerData;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What {@link ViaCompat} needs from a protocol translator. {@link ReflectiveViaBackend} talks to ViaFabricPlus,
 * {@link ViaFabricBackend} to ViaFabric;
 * {@link #NATIVE} is the absent case. Implementations never throw: a failing call reports the native version.
 */
interface ViaBackend {

    /** Usable right now (ViaFabricPlus loaded and initialised, every required method found). */
    boolean available();

    /** Why {@link #available()} is false, for the log and {@link ViaCompat#status()}. Empty when available. */
    String status();

    TargetVersion targetVersion();

    /** True when the translator accepted the version. */
    boolean setTargetVersion(TargetVersion version);

    /** Oldest first. */
    List<TargetVersion> availableVersions();

    /** The version pinned to this server entry in ViaFabricPlus' own add/edit-server screen, or null. */
    @Nullable TargetVersion serverVersion(ServerData server);

    /**
     * Asks the translator to report changes. Returns false when it cannot (the facade then notices changes when it
     * reads the version). {@code sink} may be called from any thread.
     */
    boolean subscribe(ChangeSink sink);

    @FunctionalInterface
    interface ChangeSink {
        void changed(TargetVersion previous, TargetVersion current);
    }

    ViaBackend NATIVE = new ViaBackend() {
        @Override
        public boolean available() {
            return false;
        }

        @Override
        public String status() {
            return "Neither ViaFabricPlus nor ViaFabric is installed";
        }

        @Override
        public TargetVersion targetVersion() {
            return TargetVersion.NATIVE;
        }

        @Override
        public boolean setTargetVersion(TargetVersion version) {
            return false;
        }

        @Override
        public List<TargetVersion> availableVersions() {
            return List.of(TargetVersion.NATIVE);
        }

        @Override
        public @Nullable TargetVersion serverVersion(ServerData server) {
            return null;
        }

        @Override
        public boolean subscribe(ChangeSink sink) {
            return false;
        }
    };
}
