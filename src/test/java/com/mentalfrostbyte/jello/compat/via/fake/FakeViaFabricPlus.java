package com.mentalfrostbyte.jello.compat.via.fake;

import net.minecraft.client.multiplayer.ServerData;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Shaped like ViaFabricPlus 5.x: static {@code api()} that throws until initialised, an API interface with
 * {@code protocolTranslation()} and {@code version()}, implementations that are not public.
 */
public final class FakeViaFabricPlus {
    private static Api api;

    private FakeViaFabricPlus() {
    }

    public static Api api() {
        if (api == null) {
            throw new IllegalArgumentException("ViaFabricPlus has not been initialized!");
        }
        return api;
    }

    /** Initialises with {@code target} as the global version; returns the translation for the test to drive. */
    public static Translation init(FakeProtocolVersion target) {
        Translation translation = new Translation(target);
        api = new ApiImpl(translation);
        return translation;
    }

    public static void reset() {
        api = null;
    }

    public interface Api {
        String version();

        FakeProtocolTranslation protocolTranslation();
    }

    static final class ApiImpl implements Api {
        private final Translation translation;

        ApiImpl(Translation translation) {
            this.translation = translation;
        }

        @Override
        public String version() {
            return "5.1.4-fake";
        }

        @Override
        public FakeProtocolTranslation protocolTranslation() {
            return this.translation;
        }
    }

    /** Public so the tests can drive it; {@link ApiImpl} covers the non-public implementation case. */
    public static final class Translation implements FakeProtocolTranslation {
        public FakeProtocolVersion target;
        public final List<BiConsumer<FakeProtocolVersion, FakeProtocolVersion>> listeners = new ArrayList<>();
        public final Map<ServerData, FakeProtocolVersion> pins = new IdentityHashMap<>();
        public int setCalls;

        Translation(FakeProtocolVersion target) {
            this.target = target;
        }

        @Override
        public FakeProtocolVersion targetVersion() {
            return this.target;
        }

        @Override
        public FakeProtocolVersion targetVersion(Object connection) {
            throw new AssertionError("the connection overload must not be used");
        }

        @Override
        public void setTargetVersion(FakeProtocolVersion version, boolean revertOnDisconnect) {
            this.setCalls++;
            FakeProtocolVersion previous = this.target;
            this.target = version;
            if (previous != version) {
                for (BiConsumer<FakeProtocolVersion, FakeProtocolVersion> listener : this.listeners) {
                    listener.accept(previous, version);
                }
            }
        }

        @Override
        public void addChangeProtocolVersionListener(BiConsumer<FakeProtocolVersion, FakeProtocolVersion> listener) {
            this.listeners.add(listener);
        }

        @Override
        public FakeProtocolVersion serverVersion(ServerData serverData) {
            return this.pins.get(serverData);
        }
    }
}
