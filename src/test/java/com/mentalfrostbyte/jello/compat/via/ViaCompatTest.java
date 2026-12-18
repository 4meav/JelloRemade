package com.mentalfrostbyte.jello.compat.via;

import com.mentalfrostbyte.jello.compat.via.fake.FakeBrokenViaFabricPlus;
import com.mentalfrostbyte.jello.compat.via.fake.FakeProtocolTranslation;
import com.mentalfrostbyte.jello.compat.via.fake.FakeProtocolVersion;
import com.mentalfrostbyte.jello.compat.via.fake.FakeVersionType;
import com.mentalfrostbyte.jello.compat.via.fake.FakeViaFabricPlus;
import com.mentalfrostbyte.jello.compat.via.fake.FakeViaFabricPlus4;
import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The reflective ViaFabricPlus adapter against fake classes shaped like ViaFabricPlus 5.x / 4.x, and the facade. */
class ViaCompatTest {
    private static final String FAKE = "com.mentalfrostbyte.jello.compat.via.fake.";
    private static final ReflectiveViaBackend.Names V5 = new ReflectiveViaBackend.Names(
            FAKE + "FakeViaFabricPlus", FAKE + "FakeProtocolTranslation", FAKE + "FakeProtocolVersion");
    private static final ReflectiveViaBackend.Names V4 = new ReflectiveViaBackend.Names(
            FAKE + "FakeViaFabricPlus4", FAKE + "Missing", FAKE + "FakeProtocolVersion");

    private static FakeProtocolVersion b173;
    private static FakeProtocolVersion r164;
    private static FakeProtocolVersion v18;
    private static FakeProtocolVersion v1122;
    private static FakeProtocolVersion v1144;
    private static FakeProtocolVersion shareware;
    private static FakeProtocolVersion vNative;

    private final AtomicLong clock = new AtomicLong();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void registerVersions() {
        FakeProtocolVersion.clear();
        b173 = FakeProtocolVersion.register(FakeVersionType.BETA_LATER, 14, "b1.7-b1.7.3", 1);
        r164 = FakeProtocolVersion.register(FakeVersionType.RELEASE_INITIAL, 78, "1.6.4", 2);
        v18 = FakeProtocolVersion.register(FakeVersionType.RELEASE, 47, "1.8.x", 3);
        v1122 = FakeProtocolVersion.register(FakeVersionType.RELEASE, 340, "1.12.2", 4);
        v1144 = FakeProtocolVersion.register(FakeVersionType.RELEASE, 498, "1.14.4", 5);
        shareware = FakeProtocolVersion.register(FakeVersionType.SPECIAL, 1, "3D Shareware", 5.5);
        vNative = FakeProtocolVersion.register(FakeVersionType.RELEASE, 779, "26.4.1", 7);
        FakeProtocolVersion.register(FakeProtocolTranslation.AUTO_DETECT_VERSION);
        FakeViaFabricPlus.reset();
    }

    @AfterEach
    void restoreFacade() {
        ViaCompat.install(null, null);
        ViaCompat.clearListeners();
    }

    private ReflectiveViaBackend backend(ReflectiveViaBackend.Names names, boolean modLoaded) {
        return new ReflectiveViaBackend(names, ViaCompatTest.class.getClassLoader(), () -> modLoaded, this.clock::get);
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Absent / incompatible

    @Test
    void modNotLoadedReportsNative() {
        FakeViaFabricPlus.init(v18); // even with the classes around, an unloaded mod is not used
        ReflectiveViaBackend backend = this.backend(V5, false);
        assertFalse(backend.available());
        assertEquals(TargetVersion.NATIVE, backend.targetVersion());
        assertEquals(List.of(TargetVersion.NATIVE), backend.availableVersions());
        assertFalse(backend.setTargetVersion(TargetVersion.V1_8));
        assertNull(backend.serverVersion(new ServerData("a", "b", ServerData.Type.OTHER)));
        assertTrue(backend.status().contains("not installed"), backend.status());
    }

    @Test
    void missingClassesDegradeToNative() {
        ReflectiveViaBackend backend = this.backend(new ReflectiveViaBackend.Names(FAKE + "Nope", FAKE + "Nope", FAKE + "FakeProtocolVersion"), true);
        assertFalse(backend.available());
        assertEquals(TargetVersion.NATIVE, backend.targetVersion());
        assertTrue(backend.status().contains("missing"), backend.status());
    }

    @Test
    void renamedEntryPointIsBrokenAndNotRetried() {
        ReflectiveViaBackend backend = this.backend(new ReflectiveViaBackend.Names(FAKE + "FakeBrokenViaFabricPlus", FAKE + "FakeProtocolTranslation",
                FAKE + "FakeProtocolVersion"), true);
        assertFalse(backend.available());
        this.clock.addAndGet(10_000_000_000L);
        assertFalse(backend.available());
        assertEquals(0, FakeBrokenViaFabricPlus.lookups);
        assertTrue(backend.status().contains("api()"), backend.status());
    }

    @Test
    void waitsForInitialisationThenResolves() {
        ReflectiveViaBackend backend = this.backend(V5, true);
        assertFalse(backend.available(), "api() throws before ViaFabricPlus initialised");
        assertTrue(backend.status().contains("still loading"), backend.status());
        FakeViaFabricPlus.init(v18);
        assertFalse(backend.available(), "retries are throttled");
        this.clock.addAndGet(1_000_000_000L);
        assertTrue(backend.available());
        assertEquals("", backend.status());
        assertEquals("5.1.4-fake", backend.displayVersion());
    }

    // -----------------------------------------------------------------------------------------------------------------
    // 5.x shape

    @Test
    void readsAndConvertsTheTargetVersion() {
        FakeViaFabricPlus.init(v18);
        ReflectiveViaBackend backend = this.backend(V5, true);
        TargetVersion target = backend.targetVersion();
        assertEquals(TargetVersion.V1_8, target);
        assertEquals("1.8.x", target.name());
        assertEquals(47, target.protocol());
        assertTrue(target.olderThanOrEqualTo(TargetVersion.V1_8));
        assertTrue(target.olderThan(TargetVersion.V1_12_2));
        assertFalse(target.isNative());
    }

    @Test
    void listsEveryVersionInViaOrder() {
        FakeViaFabricPlus.init(vNative);
        List<TargetVersion> versions = this.backend(V5, true).availableVersions();
        List<String> names = versions.stream().map(TargetVersion::name).toList();
        assertEquals(List.of("b1.7-b1.7.3", "1.6.4", "1.8.x", "1.12.2", "1.14.4", "3D Shareware", "26.4.1", "Auto Detect"), names);

        TargetVersion beta = versions.get(0);
        TargetVersion preNetty = versions.get(1);
        TargetVersion special = versions.get(5);
        TargetVersion auto = versions.get(7);
        assertEquals(TargetVersion.Era.BETA_LATER, beta.era());
        assertTrue(beta.olderThan(preNetty) && preNetty.olderThan(TargetVersion.V1_7_2), "eras before protocol ids");
        assertTrue(special.newerThan(TargetVersion.V1_14_4) && special.olderThan(TargetVersion.V1_16), "special sits after its neighbour");
        assertTrue(auto.isAutoDetect());
        assertTrue(auto.equalTo(TargetVersion.NATIVE) && !auto.newerThan(TargetVersion.NATIVE), "auto-detect compares like native");
        assertTrue(versions.get(6).isNative());
    }

    @Test
    void setsTheVersionFromAConstant() {
        FakeViaFabricPlus.Translation translation = FakeViaFabricPlus.init(vNative);
        ReflectiveViaBackend backend = this.backend(V5, true);
        assertTrue(backend.setTargetVersion(TargetVersion.V1_12_2));
        assertSame(v1122, translation.target, "the registered ViaVersion object, not a copy");
        assertTrue(backend.setTargetVersion(TargetVersion.V1_8));
        assertSame(v18, translation.target);
        assertFalse(backend.setTargetVersion(TargetVersion.V1_16_4), "not registered in the fake");
        assertSame(v18, translation.target);
    }

    @Test
    void autoDetectRoundTrips() {
        FakeViaFabricPlus.Translation translation = FakeViaFabricPlus.init(FakeProtocolTranslation.AUTO_DETECT_VERSION);
        ReflectiveViaBackend backend = this.backend(V5, true);
        TargetVersion auto = backend.targetVersion();
        assertTrue(auto.isAutoDetect());
        assertFalse(auto.olderThanOrEqualTo(TargetVersion.V1_8));
        backend.setTargetVersion(TargetVersion.V1_8);
        assertTrue(backend.setTargetVersion(auto));
        assertSame(FakeProtocolTranslation.AUTO_DETECT_VERSION, translation.target);
    }

    @Test
    void readsPerServerPins() {
        FakeViaFabricPlus.Translation translation = FakeViaFabricPlus.init(vNative);
        ServerData pinned = new ServerData("Old", "old.example", ServerData.Type.OTHER);
        ServerData free = new ServerData("New", "new.example", ServerData.Type.OTHER);
        translation.pins.put(pinned, b173);
        ReflectiveViaBackend backend = this.backend(V5, true);
        TargetVersion pin = backend.serverVersion(pinned);
        assertEquals("b1.7-b1.7.3", pin.name());
        assertEquals(TargetVersion.Era.BETA_LATER, pin.era());
        assertNull(backend.serverVersion(free));
    }

    @Test
    void facadeCachesAndNotifiesThroughTheListener() {
        FakeViaFabricPlus.Translation translation = FakeViaFabricPlus.init(vNative);
        ViaCompat.install(this.backend(V5, true), Runnable::run);
        List<String> heard = new ArrayList<>();
        ViaCompat.addListener((previous, current) -> heard.add(previous + "->" + current));

        assertTrue(ViaCompat.isPresent());
        assertTrue(ViaCompat.targetVersion().isNative());
        assertEquals(1, translation.listeners.size(), "subscribed once");

        // ViaFabricPlus changes it on another thread (connect / disconnect revert).
        Thread thread = new Thread(() -> translation.setTargetVersion(v18, true));
        thread.start();
        join(thread);
        assertEquals(List.of("26.4.1->1.8.x"), heard);
        assertEquals(TargetVersion.V1_8, ViaCompat.targetVersion());

        assertTrue(ViaCompat.setTargetVersion(TargetVersion.V1_12_2));
        assertEquals(List.of("26.4.1->1.8.x", "1.8.x->1.12.2"), heard);
        assertEquals(TargetVersion.V1_12_2, ViaCompat.targetVersion());
        assertEquals(1, translation.listeners.size());
    }

    @Test
    void facadeWithoutBackendIsNative() {
        ViaCompat.install(ViaBackend.NATIVE, Runnable::run);
        assertFalse(ViaCompat.isPresent());
        assertTrue(ViaCompat.targetVersion().isNative());
        assertEquals(List.of(TargetVersion.NATIVE), ViaCompat.availableVersions());
        assertFalse(ViaCompat.setTargetVersion(TargetVersion.V1_8));
        assertNull(ViaCompat.serverVersion(new ServerData("a", "b", ServerData.Type.OTHER)));
        assertEquals("Neither ViaFabricPlus nor ViaFabric is installed", ViaCompat.status());
    }

    // -----------------------------------------------------------------------------------------------------------------
    // 4.x shape: no listener, the facade polls

    @Test
    void olderApiShapeIsPolled() {
        FakeViaFabricPlus4.getImpl().target = vNative;
        ViaCompat.install(this.backend(V4, true), Runnable::run);
        List<String> heard = new ArrayList<>();
        ViaCompat.addListener((previous, current) -> heard.add(previous + "->" + current));

        assertTrue(ViaCompat.isPresent());
        assertTrue(ViaCompat.targetVersion().isNative());
        FakeViaFabricPlus4.getImpl().target = v18;
        assertEquals(TargetVersion.V1_8, ViaCompat.targetVersion());
        assertEquals(List.of("26.4.1->1.8.x"), heard);

        assertTrue(ViaCompat.setTargetVersion(TargetVersion.V1_12_2));
        assertSame(v1122, FakeViaFabricPlus4.getImpl().target);
        assertEquals(List.of("26.4.1->1.8.x", "1.8.x->1.12.2"), heard);
        assertNull(ViaCompat.serverVersion(new ServerData("a", "b", ServerData.Type.OTHER)), "4.x has no per-server API");
        assertTrue(ViaCompat.availableVersions().contains(TargetVersion.V1_8));
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Value type

    @Test
    void constantsMatchTheGame() {
        assertEquals(SharedConstants.getProtocolVersion(), TargetVersion.NATIVE.protocol());
        assertSame(TargetVersion.NATIVE, TargetVersion.V26_4_1);
        assertEquals(779, TargetVersion.NATIVE.protocol());
        assertTrue(TargetVersion.V26_2.olderThan(TargetVersion.V26_3));
        assertTrue(TargetVersion.V26_3.olderThan(TargetVersion.V26_4));
        assertTrue(TargetVersion.V26_4.olderThan(TargetVersion.NATIVE));
        assertFalse(TargetVersion.V26_3.isNative());
        assertTrue(TargetVersion.NATIVE.isNative());
        assertTrue(TargetVersion.V1_8.olderThan(TargetVersion.V1_9));
        assertTrue(TargetVersion.V1_12_2.betweenInclusive(TargetVersion.V1_9, TargetVersion.V1_12_2));
        assertTrue(TargetVersion.V26_2.olderThan(TargetVersion.NATIVE));
        assertTrue(TargetVersion.NATIVE.newerThanOrEqualTo(TargetVersion.V1_8));
        assertEquals(TargetVersion.release(47, "anything"), TargetVersion.V1_8, "equality ignores the display name");
    }

    private static void join(Thread thread) {
        try {
            thread.join(5_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }
}
