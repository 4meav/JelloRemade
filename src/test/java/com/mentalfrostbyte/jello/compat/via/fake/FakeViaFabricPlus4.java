package com.mentalfrostbyte.jello.compat.via.fake;

/**
 * Shaped like ViaFabricPlus 4.x: static {@code getImpl()}, {@code getTargetVersion()} and
 * {@code setTargetVersion(ProtocolVersion)} on the impl itself, no change listener, no per-server pins.
 */
public final class FakeViaFabricPlus4 {
    private static final Impl IMPL = new Impl();

    private FakeViaFabricPlus4() {
    }

    public static Impl getImpl() {
        return IMPL;
    }

    public static final class Impl {
        public FakeProtocolVersion target;

        public FakeProtocolVersion getTargetVersion() {
            return this.target;
        }

        public void setTargetVersion(FakeProtocolVersion version) {
            this.target = version;
        }
    }
}
