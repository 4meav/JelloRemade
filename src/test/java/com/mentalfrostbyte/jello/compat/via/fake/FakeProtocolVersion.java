package com.mentalfrostbyte.jello.compat.via.fake;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Stands in for ViaVersion's {@code ProtocolVersion}: same method names, a registry kept sorted oldest first. */
public class FakeProtocolVersion {
    private static final List<FakeProtocolVersion> REGISTERED = new ArrayList<>();

    private final FakeVersionType type;
    private final int version;
    private final String name;
    /** Sort key of the fake registry (ViaVersion sorts with its comparator; the tests register in order). */
    private final double order;

    public FakeProtocolVersion(FakeVersionType type, int version, String name, double order) {
        this.type = type;
        this.version = version;
        this.name = name;
        this.order = order;
    }

    public static FakeProtocolVersion register(FakeVersionType type, int version, String name, double order) {
        FakeProtocolVersion protocolVersion = new FakeProtocolVersion(type, version, name, order);
        register(protocolVersion);
        return protocolVersion;
    }

    public static void register(FakeProtocolVersion protocolVersion) {
        REGISTERED.add(protocolVersion);
        REGISTERED.sort((a, b) -> Double.compare(a.order, b.order));
    }

    public static void clear() {
        REGISTERED.clear();
    }

    public static List<FakeProtocolVersion> getProtocols() {
        return Collections.unmodifiableList(REGISTERED);
    }

    public FakeVersionType getVersionType() {
        return this.type;
    }

    public int getVersion() {
        return this.version;
    }

    public String getName() {
        return this.name;
    }

    @Override
    public String toString() {
        return this.name;
    }
}
