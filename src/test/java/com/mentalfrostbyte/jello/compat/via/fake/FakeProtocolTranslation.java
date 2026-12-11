package com.mentalfrostbyte.jello.compat.via.fake;

import net.minecraft.client.multiplayer.ServerData;

import java.util.function.BiConsumer;

/** Shaped like ViaFabricPlus 5.x {@code ProtocolTranslation} (public interface, non-public implementation). */
public interface FakeProtocolTranslation {
    FakeProtocolVersion AUTO_DETECT_VERSION = new FakeProtocolVersion(FakeVersionType.SPECIAL, -2, "Auto Detect", Double.MAX_VALUE);

    FakeProtocolVersion targetVersion();

    /** Overload by connection, as in ViaFabricPlus; must not be picked for {@code targetVersion()}. */
    FakeProtocolVersion targetVersion(Object connection);

    default void setTargetVersion(FakeProtocolVersion version) {
        this.setTargetVersion(version, false);
    }

    void setTargetVersion(FakeProtocolVersion version, boolean revertOnDisconnect);

    void addChangeProtocolVersionListener(BiConsumer<FakeProtocolVersion, FakeProtocolVersion> listener);

    FakeProtocolVersion serverVersion(ServerData serverData);
}
