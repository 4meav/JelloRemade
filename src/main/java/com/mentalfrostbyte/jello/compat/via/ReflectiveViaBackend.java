package com.mentalfrostbyte.jello.compat.via;

import com.mojang.logging.LogUtils;
import net.minecraft.client.multiplayer.ServerData;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Talks to ViaFabricPlus through reflection, so Sigma has no compile or runtime dependency on it.
 * <p><b>Assumed names</b> (read from ViaFabricPlus {@code ver/26.3} @ 5.1.4, API version 8, and ViaVersion 5.x
 * {@code master} on 2026-12-11). Every one is looked up by name and argument count; a missing optional one only
 * disables its feature, a missing required one leaves Sigma on the native version:
 * <ul>
 *   <li>{@code com.viaversion.viafabricplus.ViaFabricPlus}: static {@code api()} (5.x) returns the
 *   {@code ViaFabricPlusAPI}; static {@code getImpl()} is the 4.x name, tried second. {@code api()} throws
 *   (Guava {@code Preconditions}, IllegalArgumentException) until ViaFabricPlus has initialised: that is retried,
 *   not treated as missing. Required.</li>
 *   <li>{@code ViaFabricPlusAPI.protocolTranslation()} returns {@code ProtocolTranslation} (5.x). Optional: without
 *   it the API object itself is used (4.x kept these methods on the impl).</li>
 *   <li>{@code ProtocolTranslation.targetVersion()} (5.x) or {@code getTargetVersion()} (4.x): the global target
 *   version. Required. While connected it is the server's effective version: ViaFabricPlus sets it temporarily
 *   (revert on disconnect) from the per-server pin or auto-detect when connecting, and to native for
 *   singleplayer.</li>
 *   <li>{@code ProtocolTranslation.setTargetVersion(ProtocolVersion)}: permanent global choice, the same call
 *   ViaFabricPlus' own version screen makes. Optional (read-only without it).</li>
 *   <li>{@code ProtocolTranslation.addChangeProtocolVersionListener(BiConsumer<ProtocolVersion, ProtocolVersion>)}
 *   (old, new). Called on whatever thread changed the version (the "Server Connector" thread on connect, a netty
 *   thread on the revert after disconnect). Optional: without it changes are noticed when the version is read.</li>
 *   <li>{@code ProtocolTranslation.serverVersion(ServerData)}: the per-server pin from ViaFabricPlus' add/edit-server
 *   screen, or null. Optional.</li>
 *   <li>{@code ProtocolTranslation.AUTO_DETECT_VERSION}: static field, the auto-detect pseudo version (protocol -2,
 *   {@code VersionType.SPECIAL}). Optional.</li>
 *   <li>{@code com.viaversion.viaversion.api.protocol.version.ProtocolVersion}: instance {@code getVersion()} (int)
 *   and {@code getName()} (required); {@code getVersionType()} (enum, names as {@link TargetVersion.Era}; optional,
 *   RELEASE assumed without it); static {@code getProtocols()}, every registered version sorted oldest first
 *   (optional: without it only the current and native versions are listed).</li>
 *   <li>{@code ViaFabricPlusAPI.version()}: display version for {@link #status()}. Optional.</li>
 * </ul>
 * Nothing here is copied from ViaFabricPlus (GPL); only the public method names above are used.
 */
final class ReflectiveViaBackend implements ViaBackend {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Minimum time between two attempts to reach a ViaFabricPlus that is still initialising. */
    private static final long RETRY_NANOS = 500_000_000L;

    /** Class names; tests point them at fakes. */
    record Names(String entryClass, String translationClass, String protocolVersionClass) {
        static final Names VIAFABRICPLUS = new Names(
                "com.viaversion.viafabricplus.ViaFabricPlus",
                "com.viaversion.viafabricplus.api.protocoltranslator.ProtocolTranslation",
                "com.viaversion.viaversion.api.protocol.version.ProtocolVersion");
    }

    private enum State { UNRESOLVED, READY, BROKEN }

    private final Names names;
    private final ClassLoader loader;
    private final BooleanSupplier modLoaded;
    private final LongSupplier clock;

    private volatile State state = State.UNRESOLVED;
    private volatile String status = "ViaFabricPlus has not been looked up yet";
    private long nextAttempt = Long.MIN_VALUE;
    private boolean loggedWaiting;
    private final Set<String> loggedFailures = Collections.synchronizedSet(new HashSet<>());

    // Resolved members (valid in READY).
    private Object translation;
    private Method targetGetter;
    private @Nullable Method targetSetter;
    private @Nullable Method listenerAdder;
    private @Nullable Method serverVersionGetter;
    private Method pvVersion;
    private Method pvName;
    private @Nullable Method pvType;
    private @Nullable Method pvList;
    private @Nullable Object autoDetect;
    private String displayVersion = "";

    // Conversion caches, guarded by `this`.
    private final Map<Object, TargetVersion> converted = new IdentityHashMap<>();
    private final Map<TargetVersion, Object> handles = new HashMap<>();
    private List<TargetVersion> listed = List.of();
    private int listedFrom = -1;

    ReflectiveViaBackend(Names names, ClassLoader loader, BooleanSupplier modLoaded, LongSupplier clock) {
        this.names = names;
        this.loader = loader;
        this.modLoaded = modLoaded;
        this.clock = clock;
    }

    // -------------------------------------------------------------------------------------------------------------
    // Resolution

    @Override
    public boolean available() {
        State current = this.state;
        if (current == State.READY) {
            return true;
        }
        if (current == State.BROKEN) {
            return false;
        }
        synchronized (this) {
            if (this.state != State.UNRESOLVED) {
                return this.state == State.READY;
            }
            long now = this.clock.getAsLong();
            if (now < this.nextAttempt) {
                return false;
            }
            this.nextAttempt = now + RETRY_NANOS;
            this.resolve();
            return this.state == State.READY;
        }
    }

    private void resolve() {
        if (!this.modLoaded.getAsBoolean()) {
            this.fail("ViaFabricPlus is not installed");
            return;
        }

        Class<?> entry = this.load(this.names.entryClass());
        Class<?> pvClass = this.load(this.names.protocolVersionClass());
        if (entry == null || pvClass == null) {
            this.fail("ViaFabricPlus is installed but " + (entry == null ? this.names.entryClass() : this.names.protocolVersionClass())
                    + " is missing (incompatible version?)");
            return;
        }

        Method apiGetter = staticMethod(entry, "api", 0);
        if (apiGetter == null) {
            apiGetter = staticMethod(entry, "getImpl", 0);
        }
        if (apiGetter == null) {
            this.fail("ViaFabricPlus has neither api() nor getImpl() (incompatible version?)");
            return;
        }

        Object api;
        try {
            api = apiGetter.invoke(null);
        } catch (InvocationTargetException e) {
            // Not initialised yet: Preconditions.checkArgument(api != null, ...). Try again later.
            this.status = "ViaFabricPlus is still loading (" + e.getCause() + ")";
            if (!this.loggedWaiting) {
                this.loggedWaiting = true;
                LOGGER.info("[Via] waiting for ViaFabricPlus to initialise: {}", String.valueOf(e.getCause()));
            }
            return;
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.fail("ViaFabricPlus " + apiGetter.getName() + "() failed: " + e);
            return;
        }
        if (api == null) {
            this.status = "ViaFabricPlus is still loading";
            return;
        }

        Object translation = api;
        Method translationGetter = instanceMethod(api.getClass(), "protocolTranslation", 0);
        if (translationGetter != null) {
            try {
                Object result = translationGetter.invoke(api);
                if (result != null) {
                    translation = result;
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                this.fail("ViaFabricPlus protocolTranslation() failed: " + e);
                return;
            }
        }

        Method getter = instanceMethod(translation.getClass(), "targetVersion", 0);
        if (getter == null) {
            getter = instanceMethod(translation.getClass(), "getTargetVersion", 0);
        }
        Method version = instanceMethod(pvClass, "getVersion", 0);
        Method name = instanceMethod(pvClass, "getName", 0);
        if (getter == null || version == null || name == null) {
            this.fail("ViaFabricPlus API is missing " + (getter == null ? "targetVersion()" : version == null ? "ProtocolVersion.getVersion()" : "ProtocolVersion.getName()"));
            return;
        }

        this.translation = translation;
        this.targetGetter = getter;
        this.targetSetter = instanceMethod(translation.getClass(), "setTargetVersion", 1, pvClass);
        this.listenerAdder = instanceMethod(translation.getClass(), "addChangeProtocolVersionListener", 1, BiConsumer.class);
        this.serverVersionGetter = instanceMethod(translation.getClass(), "serverVersion", 1, ServerData.class);
        this.pvVersion = version;
        this.pvName = name;
        this.pvType = instanceMethod(pvClass, "getVersionType", 0);
        this.pvList = staticMethod(pvClass, "getProtocols", 0);
        this.autoDetect = this.readAutoDetect();
        Method versionGetter = instanceMethod(api.getClass(), "version", 0);
        if (versionGetter != null) {
            try {
                this.displayVersion = String.valueOf(versionGetter.invoke(api));
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // display only
            }
        }

        this.state = State.READY;
        this.status = "";
        List<String> missing = new ArrayList<>();
        if (this.targetSetter == null) missing.add("setTargetVersion");
        if (this.listenerAdder == null) missing.add("addChangeProtocolVersionListener");
        if (this.serverVersionGetter == null) missing.add("serverVersion");
        if (this.pvType == null) missing.add("ProtocolVersion.getVersionType");
        if (this.pvList == null) missing.add("ProtocolVersion.getProtocols");
        if (this.autoDetect == null) missing.add("AUTO_DETECT_VERSION");
        LOGGER.info("[Via] ViaFabricPlus {} found{}", this.displayVersion.isEmpty() ? "" : this.displayVersion,
                missing.isEmpty() ? "" : "; not available: " + String.join(", ", missing));
    }

    private @Nullable Object readAutoDetect() {
        Class<?> translationClass = this.load(this.names.translationClass());
        if (translationClass == null) {
            return null;
        }
        try {
            Field field = translationClass.getField("AUTO_DETECT_VERSION");
            return Modifier.isStatic(field.getModifiers()) ? field.get(null) : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private void fail(String reason) {
        this.state = State.BROKEN;
        this.status = reason;
        LOGGER.info("[Via] {}; Sigma reports the native version", reason);
    }

    private @Nullable Class<?> load(String name) {
        try {
            return Class.forName(name, false, this.loader);
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    @Override
    public String status() {
        return this.state == State.READY ? "" : this.status;
    }

    /** ViaFabricPlus' version string, or empty. */
    String displayVersion() {
        return this.displayVersion;
    }

    // -------------------------------------------------------------------------------------------------------------
    // Calls

    @Override
    public TargetVersion targetVersion() {
        if (!this.available()) {
            return TargetVersion.NATIVE;
        }
        try {
            return this.convert(this.targetGetter.invoke(this.translation));
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("targetVersion", e);
            return TargetVersion.NATIVE;
        }
    }

    @Override
    public boolean setTargetVersion(TargetVersion version) {
        if (!this.available() || this.targetSetter == null) {
            return false;
        }
        Object handle = this.handle(version);
        if (handle == null) {
            return false;
        }
        try {
            this.targetSetter.invoke(this.translation, handle);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("setTargetVersion", e);
            return false;
        }
    }

    @Override
    public List<TargetVersion> availableVersions() {
        if (!this.available()) {
            return List.of(TargetVersion.NATIVE);
        }
        synchronized (this) {
            List<?> protocols = this.protocols();
            if (protocols == null) {
                TargetVersion current = this.targetVersion();
                return current.isNative() ? List.of(TargetVersion.NATIVE) : List.of(current, TargetVersion.NATIVE);
            }
            if (protocols.size() != this.listedFrom) {
                this.relist(protocols);
            }
            return this.listed;
        }
    }

    @Override
    public @Nullable TargetVersion serverVersion(ServerData server) {
        if (!this.available() || this.serverVersionGetter == null) {
            return null;
        }
        try {
            Object pinned = this.serverVersionGetter.invoke(this.translation, server);
            return pinned == null ? null : this.convert(pinned);
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("serverVersion", e);
            return null;
        }
    }

    @Override
    public boolean subscribe(ChangeSink sink) {
        if (!this.available() || this.listenerAdder == null) {
            return false;
        }
        BiConsumer<Object, Object> listener = (previous, current) -> {
            try {
                sink.changed(this.convert(previous), this.convert(current));
            } catch (RuntimeException e) {
                this.warnOnce("version listener", e);
            }
        };
        try {
            this.listenerAdder.invoke(this.translation, listener);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("addChangeProtocolVersionListener", e);
            return false;
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Conversion

    private @Nullable List<?> protocols() {
        if (this.pvList == null) {
            return null;
        }
        try {
            return this.pvList.invoke(null) instanceof List<?> list ? list : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("getProtocols", e);
            return null;
        }
    }

    /** Converts the sorted ViaVersion list in one pass, so special versions get their place from their neighbours. */
    private void relist(List<?> protocols) {
        List<TargetVersion> result = new ArrayList<>(protocols.size());
        TargetVersion lastOrdinary = null;
        int step = 0;
        for (Object pv : List.copyOf(protocols)) {
            if (pv == null) {
                continue;
            }
            TargetVersion version;
            if (pv == this.autoDetect) {
                version = TargetVersion.autoDetect(this.intOf(pv), this.nameOf(pv));
            } else {
                TargetVersion.Era era = this.eraOf(pv);
                if (era == TargetVersion.Era.SPECIAL) {
                    version = TargetVersion.special(this.intOf(pv), this.nameOf(pv), lastOrdinary, ++step);
                } else {
                    version = TargetVersion.of(era, this.intOf(pv), this.nameOf(pv));
                    lastOrdinary = version;
                    step = 0;
                }
            }
            this.converted.put(pv, version);
            this.handles.putIfAbsent(version, pv);
            result.add(version);
        }
        result.sort(null);
        this.listed = List.copyOf(result);
        this.listedFrom = protocols.size();
    }

    private TargetVersion convert(@Nullable Object pv) {
        if (pv == null) {
            return TargetVersion.NATIVE;
        }
        synchronized (this) {
            TargetVersion known = this.converted.get(pv);
            if (known != null) {
                return known;
            }
            TargetVersion version;
            if (pv == this.autoDetect) {
                version = TargetVersion.autoDetect(this.intOf(pv), this.nameOf(pv));
            } else {
                TargetVersion.Era era = this.eraOf(pv);
                if (era == TargetVersion.Era.SPECIAL) {
                    // Its place comes from the sorted list; registered after the last listing (or not registered).
                    List<?> protocols = this.protocols();
                    if (protocols != null) {
                        this.relist(protocols);
                        known = this.converted.get(pv);
                        if (known != null) {
                            return known;
                        }
                    }
                    version = TargetVersion.special(this.intOf(pv), this.nameOf(pv), null, 1);
                } else {
                    version = TargetVersion.of(era, this.intOf(pv), this.nameOf(pv));
                }
            }
            this.converted.put(pv, version);
            this.handles.putIfAbsent(version, pv);
            return version;
        }
    }

    private synchronized @Nullable Object handle(TargetVersion version) {
        Object handle = this.handles.get(version);
        if (handle == null) {
            List<?> protocols = this.protocols();
            if (protocols != null) {
                this.relist(protocols);
                handle = this.handles.get(version);
            }
        }
        return handle;
    }

    private int intOf(Object pv) {
        try {
            return (Integer) this.pvVersion.invoke(pv);
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("ProtocolVersion.getVersion", e);
            return -1;
        }
    }

    private String nameOf(Object pv) {
        try {
            return String.valueOf(this.pvName.invoke(pv));
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("ProtocolVersion.getName", e);
            return String.valueOf(pv);
        }
    }

    private TargetVersion.Era eraOf(Object pv) {
        if (this.pvType == null) {
            return TargetVersion.Era.RELEASE;
        }
        try {
            Object type = this.pvType.invoke(pv);
            return TargetVersion.Era.fromName(type instanceof Enum<?> e ? e.name() : String.valueOf(type));
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("ProtocolVersion.getVersionType", e);
            return TargetVersion.Era.RELEASE;
        }
    }

    private void warnOnce(String what, Throwable error) {
        if (this.loggedFailures.add(what)) {
            Throwable cause = error instanceof InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : error;
            LOGGER.warn("[Via] ViaFabricPlus call {} failed; using the native version for it", what, cause);
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Lookup helpers

    private static @Nullable Method staticMethod(Class<?> owner, String name, int arity) {
        for (Method method : owner.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == arity && Modifier.isStatic(method.getModifiers())) {
                return method;
            }
        }
        return null;
    }

    private static @Nullable Method instanceMethod(Class<?> owner, String name, int arity) {
        return instanceMethod(owner, name, arity, null);
    }

    /**
     * A public instance method callable on instances of {@code owner}, declared on a public type (the runtime class of
     * an implementation may be non-public). With {@code argument} set, the single parameter must accept it.
     */
    private static @Nullable Method instanceMethod(Class<?> owner, String name, int arity, @Nullable Class<?> argument) {
        Deque<Class<?>> queue = new ArrayDeque<>();
        Set<Class<?>> seen = new HashSet<>();
        queue.add(owner);
        while (!queue.isEmpty()) {
            Class<?> type = queue.poll();
            if (!seen.add(type)) {
                continue;
            }
            if (Modifier.isPublic(type.getModifiers())) {
                for (Method method : type.getMethods()) {
                    if (method.getName().equals(name) && method.getParameterCount() == arity && !Modifier.isStatic(method.getModifiers())
                            && Modifier.isPublic(method.getDeclaringClass().getModifiers())
                            && (argument == null || method.getParameterTypes()[0].isAssignableFrom(argument))) {
                        return method;
                    }
                }
            }
            if (type.getSuperclass() != null) {
                queue.add(type.getSuperclass());
            }
            Collections.addAll(queue, type.getInterfaces());
        }
        return null;
    }
}
