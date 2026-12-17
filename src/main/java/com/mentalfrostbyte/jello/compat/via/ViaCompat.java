package com.mentalfrostbyte.jello.compat.via;

import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;

/**
 * Sigma's view of ViaFabricPlus (lane VIA). Other lanes read the server's protocol version here instead of touching
 * ViaFabricPlus or ViaVersion classes: Sigma has no dependency on either, ViaFabricPlus is an optional mod
 * ({@code suggests} in fabric.mod.json) reached through reflection ({@link ReflectiveViaBackend} lists every assumed
 * name).
 * <ul>
 *   <li>Without ViaFabricPlus (or with an incompatible one) everything reports {@link TargetVersion#NATIVE},
 *   {@link #isPresent()} is false and the Jello Portal selector stays hidden.</li>
 *   <li>{@link #targetVersion()} is ViaFabricPlus' target: while connected, the server's effective version (the
 *   per-server pin from ViaFabricPlus' edit-server screen, auto-detect's result, or the global choice; native in
 *   singleplayer). On the server list it is the global choice, which may be {@link TargetVersion#isAutoDetect()}.</li>
 *   <li>{@link #setTargetVersion} changes the global choice, exactly like ViaFabricPlus' own version screen; per-server
 *   pins still win on connect. Sigma never changes the version on its own.</li>
 * </ul>
 * Cheap enough to call every tick: with ViaFabricPlus' change listener the version is cached.
 * Thread-safe; listeners run on the game thread.
 * <p>
 * ViaFabric (with ViaBackwards) works too, through {@link ViaFabricBackend}: same version, selector and pins (in the
 * server's address there). ViaFabric only translates packets, so {@link #emulatedVersion()} stays native with it. The
 * two mods refuse to load together.
 */
public final class ViaCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final String MOD_ID = "viafabricplus";
    static final String VIAFABRIC_ID = "viafabric";

    private static final List<VersionListener> LISTENERS = new CopyOnWriteArrayList<>();

    private static volatile @Nullable ViaBackend backend;
    private static volatile Executor dispatcher = ViaCompat::runOnGameThread;
    private static final Object LOCK = new Object();
    private static volatile boolean subscribeTried;
    private static volatile boolean subscribed;
    /** Last version seen; with a subscription it is the cached answer of {@link #targetVersion()}. */
    private static volatile TargetVersion current = TargetVersion.NATIVE;

    private ViaCompat() {
    }

    /** Receives version changes: previous and new target, on the game thread. */
    @FunctionalInterface
    public interface VersionListener {
        void onVersionChanged(TargetVersion previous, TargetVersion current);
    }

    // -----------------------------------------------------------------------------------------------------------------
    // API

    /** ViaFabricPlus is installed, initialised and usable. False means: native version, no selector UI. */
    public static boolean isPresent() {
        return backend().available();
    }

    /**
     * ViaFabricPlus is installed (Fabric loaded it), whether or not Jello can talk to it: what a server that bans it by name
     * cares about. Jello Legit's join warning reads this ({@code network.ViaJoinWarning}).
     */
    public static boolean isLoaded() {
        FabricLoader loader = FabricLoader.getInstance();
        return loader.isModLoaded(MOD_ID) || loader.isModLoaded(VIAFABRIC_ID);
    }

    /** The multi-version mod that is installed, for messages: "ViaFabric" or "ViaFabricPlus" (also when neither is). */
    public static String modName() {
        return FabricLoader.getInstance().isModLoaded(VIAFABRIC_ID) ? "ViaFabric" : "ViaFabricPlus";
    }

    /**
     * The version whose client behaviour the translator emulates: {@link #targetVersion()} under ViaFabricPlus, native
     * under ViaFabric, which only translates packets. The mixins that work around ViaFabricPlus' emulation read this.
     */
    public static TargetVersion emulatedVersion() {
        return backend() instanceof ViaFabricBackend ? TargetVersion.NATIVE : targetVersion();
    }

    /** The version the client speaks to the server; {@link TargetVersion#NATIVE} without ViaFabricPlus. */
    public static TargetVersion targetVersion() {
        ViaBackend via = backend();
        if (!via.available()) {
            return TargetVersion.NATIVE;
        }
        ensureSubscribed(via);
        if (subscribed) {
            return current;
        }
        TargetVersion now = via.targetVersion();
        TargetVersion previous = current;
        if (!now.equals(previous)) {
            changed(previous, now);
        }
        return now;
    }

    /** The game's own version (26.3). */
    public static TargetVersion nativeVersion() {
        return TargetVersion.NATIVE;
    }

    /**
     * Sets ViaFabricPlus' global target version (permanent, saved by ViaFabricPlus like a choice in its own screen).
     * Use it from menus only: changing it while connected does nothing until the next connection. Returns false when
     * ViaFabricPlus is absent or refused the version.
     */
    public static boolean setTargetVersion(TargetVersion version) {
        ViaBackend via = backend();
        if (!via.available()) {
            return false;
        }
        ensureSubscribed(via);
        boolean accepted = via.setTargetVersion(version);
        if (accepted && !subscribed) {
            targetVersion(); // notices the change and notifies
        }
        return accepted;
    }

    /** Every version ViaFabricPlus can translate to, oldest first (with auto-detect last); just native when absent. */
    public static List<TargetVersion> availableVersions() {
        return backend().availableVersions();
    }

    /**
     * The version pinned to {@code server} in ViaFabricPlus' add/edit-server screen, or null when it follows the
     * global choice (or ViaFabricPlus is absent). ViaFabricPlus applies the pin itself when connecting.
     */
    public static @Nullable TargetVersion serverVersion(ServerData server) {
        ViaBackend via = backend();
        return via.available() ? via.serverVersion(server) : null;
    }

    /** Short diagnostic: "ViaFabricPlus 5.1.4" or why it is not used. */
    public static String status() {
        ViaBackend via = backend();
        if (via.available()) {
            String version = via instanceof ReflectiveViaBackend reflective ? reflective.displayVersion()
                    : FabricLoader.getInstance().getModContainer(VIAFABRIC_ID)
                            .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("");
            return version.isEmpty() ? modName() : modName() + " " + version;
        }
        return via.status();
    }

    public static void addListener(VersionListener listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(VersionListener listener) {
        LISTENERS.remove(listener);
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Internals

    private static ViaBackend backend() {
        ViaBackend via = backend;
        if (via == null) {
            synchronized (LOCK) {
                via = backend;
                if (via == null) {
                    via = createDefaultBackend();
                    backend = via;
                }
            }
        }
        return via;
    }

    private static ViaBackend createDefaultBackend() {
        FabricLoader loader = FabricLoader.getInstance();
        if (!loader.isModLoaded(MOD_ID)) {
            if (loader.isModLoaded(VIAFABRIC_ID)) {
                return new ViaFabricBackend(ViaCompat.class.getClassLoader());
            }
            LOGGER.info("[Via] neither ViaFabricPlus nor ViaFabric is installed; Jello reports the native version");
            return ViaBackend.NATIVE;
        }
        return new ReflectiveViaBackend(ReflectiveViaBackend.Names.VIAFABRICPLUS, ViaCompat.class.getClassLoader(),
                () -> true, System::nanoTime);
    }

    private static void ensureSubscribed(ViaBackend via) {
        if (subscribeTried) {
            return;
        }
        synchronized (LOCK) {
            if (subscribeTried) {
                return;
            }
            subscribeTried = true;
            subscribed = via.subscribe(ViaCompat::changed);
            TargetVersion now = via.targetVersion();
            TargetVersion previous = current;
            current = now;
            if (!now.equals(previous)) {
                notifyListeners(previous, now);
            }
        }
    }

    /** From the translator's listener (any thread) or a noticed change. */
    private static void changed(TargetVersion previous, TargetVersion now) {
        TargetVersion before;
        synchronized (LOCK) {
            before = current;
            current = now;
        }
        if (!now.equals(before)) {
            notifyListeners(before, now);
        }
    }

    private static void notifyListeners(TargetVersion previous, TargetVersion now) {
        if (LISTENERS.isEmpty()) {
            return;
        }
        dispatcher.execute(() -> {
            for (VersionListener listener : LISTENERS) {
                try {
                    listener.onVersionChanged(previous, now);
                } catch (RuntimeException e) {
                    LOGGER.error("[Via] version listener {} failed", listener, e);
                }
            }
        });
    }

    private static void runOnGameThread(Runnable task) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.isSameThread()) {
            task.run();
        } else {
            mc.execute(task);
        }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Tests and the development harness

    /** Replaces the backend (tests and the {@code SIGMA_VIA_TEST} harness only). Null restores the default lookup. */
    static void install(@Nullable ViaBackend replacement, @Nullable Executor listenerDispatcher) {
        synchronized (LOCK) {
            backend = replacement;
            dispatcher = listenerDispatcher != null ? listenerDispatcher : ViaCompat::runOnGameThread;
            subscribeTried = false;
            subscribed = false;
            current = TargetVersion.NATIVE;
        }
    }

    static void clearListeners() {
        LISTENERS.clear();
    }
}
