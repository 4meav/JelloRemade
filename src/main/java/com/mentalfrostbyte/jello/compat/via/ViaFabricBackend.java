package com.mentalfrostbyte.jello.compat.via;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Talks to ViaFabric (ViaVersion joins older servers, ViaBackwards newer ones) through reflection, so Jello has no dependency on it.
 * ViaFabric only translates packets: unlike ViaFabricPlus it does not emulate an old version's movement, so
 * {@link ViaCompat#emulatedVersion()} stays native with it.
 * <p><b>Assumed names</b> (ViaFabric 0.4.22+203-26.x, ViaVersion 5.13, read 2026-12-17); a missing optional one only
 * disables its feature, a missing required one leaves Jello on the native version:
 * <ul>
 *   <li>{@code com.viaversion.fabric.ViaFabric.config}: static field, the {@code ViaFabricConfig}, null until ViaFabric
 *   has initialised (retried). Required.</li>
 *   <li>{@code ViaFabricConfig}: {@code isClientSideEnabled()}, {@code getClientSideVersion()} (protocol id; -2 is
 *   auto-detect, anything ViaVersion does not know means native) required; {@code setClientSideEnabled(boolean)},
 *   {@code setClientSideVersion(int)} and {@code save()} (ViaVersion {@code Config}) optional (read-only without).</li>
 *   <li>{@code com.viaversion.viaversion.api.protocol.version.ProtocolVersion}: {@code getVersion()}, {@code getName()}
 *   and static {@code getProtocol(int)} required; {@code getVersionType()} and static {@code getProtocols()}
 *   optional.</li>
 *   <li>{@code com.viaversion.fabric.common.util.ProtocolUtils.isSupportedClientSide(ProtocolVersion)}: which versions
 *   the installed translators reach (newer ones need ViaBackwards). Optional: without it every version is listed.</li>
 *   <li>{@code com.viaversion.fabric.common.AddressParser.parse(String).protocol()}: a version pinned in a server's
 *   address ({@code example.com._v1_8.viafabric}). Optional.</li>
 *   <li>{@code com.viaversion.viaversion.api.Via.getManager().getConnectionManager().getConnections()}, each
 *   {@code UserConnection} with {@code isClientSide()}, {@code getChannel()} and
 *   {@code getProtocolInfo().serverProtocolVersion()}: the version of the server the game is connected to. Optional:
 *   without it a connection reports the global choice.</li>
 * </ul>
 * Nothing here is copied from ViaFabric (GPL); only the public names above are used.
 */
final class ViaFabricBackend implements ViaBackend {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long RETRY_NANOS = 500_000_000L;
    /** ViaFabric's client-side version for auto-detect. */
    private static final int AUTO = -2;
    private static final TargetVersion AUTO_DETECT = TargetVersion.autoDetect(AUTO, "Auto Detect");

    private enum State { UNRESOLVED, READY, BROKEN }

    private final ClassLoader loader;
    private volatile State state = State.UNRESOLVED;
    private volatile String status = "ViaFabric has not been looked up yet";
    private long nextAttempt = Long.MIN_VALUE;
    private final Set<String> loggedFailures = Collections.synchronizedSet(new HashSet<>());

    private Field configField;
    private Method enabledGetter;
    private Method versionGetter;
    private @Nullable Method enabledSetter;
    private @Nullable Method versionSetter;
    private @Nullable Method save;
    private Method pvVersion;
    private Method pvName;
    private Method pvByProtocol;
    private @Nullable Method pvType;
    private @Nullable Method pvList;
    private @Nullable Method supportedClientSide;
    private @Nullable Method parseAddress;
    private @Nullable Method addressProtocol;
    private @Nullable Method viaManager;

    private final Map<Object, TargetVersion> converted = new IdentityHashMap<>();
    private final Map<TargetVersion, Object> handles = new HashMap<>();
    /** The connection whose server version is cached, and that version. */
    private @Nullable Connection cachedFor;
    private TargetVersion cachedVersion = TargetVersion.NATIVE;
    /** No Via connection was found for it: looked for again after a while, in case it was not registered yet. */
    private boolean cachedMissing;
    private long cachedAt;

    ViaFabricBackend(ClassLoader loader) {
        this.loader = loader;
    }

    @Override
    public boolean available() {
        State current = this.state;
        if (current != State.UNRESOLVED) {
            return current == State.READY;
        }
        synchronized (this) {
            if (this.state == State.UNRESOLVED && System.nanoTime() >= this.nextAttempt) {
                this.nextAttempt = System.nanoTime() + RETRY_NANOS;
                this.resolve();
            }
            return this.state == State.READY;
        }
    }

    private void resolve() {
        Class<?> entry = this.load("com.viaversion.fabric.ViaFabric");
        Class<?> configClass = this.load("com.viaversion.fabric.common.config.ViaFabricConfig");
        Class<?> pv = this.load("com.viaversion.viaversion.api.protocol.version.ProtocolVersion");
        if (entry == null || configClass == null || pv == null) {
            this.fail("ViaFabric is installed but its classes are missing (incompatible version?)");
            return;
        }
        try {
            this.configField = entry.getField("config");
        } catch (NoSuchFieldException e) {
            this.fail("ViaFabric has no config field (incompatible version?)");
            return;
        }
        if (this.config() == null) {
            this.status = "ViaFabric is still loading";
            return;
        }
        this.enabledGetter = method(configClass, "isClientSideEnabled", false);
        this.versionGetter = method(configClass, "getClientSideVersion", false);
        this.pvVersion = method(pv, "getVersion", false);
        this.pvName = method(pv, "getName", false);
        this.pvByProtocol = method(pv, "getProtocol", true, int.class);
        if (this.enabledGetter == null || this.versionGetter == null || this.pvVersion == null || this.pvName == null
                || this.pvByProtocol == null) {
            this.fail("ViaFabric's config or ViaVersion's ProtocolVersion is missing a method (incompatible version?)");
            return;
        }
        this.enabledSetter = method(configClass, "setClientSideEnabled", false, boolean.class);
        this.versionSetter = method(configClass, "setClientSideVersion", false, int.class);
        this.save = method(configClass, "save", false);
        this.pvType = method(pv, "getVersionType", false);
        this.pvList = method(pv, "getProtocols", true);
        Class<?> utils = this.load("com.viaversion.fabric.common.util.ProtocolUtils");
        this.supportedClientSide = utils == null ? null : method(utils, "isSupportedClientSide", true, pv);
        Class<?> parser = this.load("com.viaversion.fabric.common.AddressParser");
        this.parseAddress = parser == null ? null : method(parser, "parse", true, String.class);
        this.addressProtocol = parser == null ? null : method(parser, "protocol", false);
        Class<?> via = this.load("com.viaversion.viaversion.api.Via");
        this.viaManager = via == null ? null : method(via, "getManager", true);
        this.state = State.READY;
        this.status = "";
        LOGGER.info("[Via] ViaFabric found{}", this.versionSetter == null ? " (read-only)" : "");
    }

    private void fail(String reason) {
        this.state = State.BROKEN;
        this.status = reason;
        LOGGER.info("[Via] {}; Jello reports the native version", reason);
    }

    private @Nullable Class<?> load(String name) {
        try {
            return Class.forName(name, false, this.loader);
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    private @Nullable Object config() {
        try {
            return this.configField.get(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    @Override
    public String status() {
        return this.state == State.READY ? "" : this.status;
    }

    // -------------------------------------------------------------------------------------------------------------
    // Calls

    /** In a multiplayer game: the server's version as ViaFabric translates to it. On the menus: the global choice. */
    @Override
    public TargetVersion targetVersion() {
        if (!this.available()) {
            return TargetVersion.NATIVE;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener listener = mc == null ? null : mc.getConnection();
        if (listener == null) {
            return this.globalChoice();
        }
        if (mc.isLocalServer()) {
            return TargetVersion.NATIVE;
        }
        Connection connection = listener.getConnection();
        synchronized (this) {
            long now = System.nanoTime();
            if (connection != this.cachedFor || this.cachedMissing && now - this.cachedAt > 2_000_000_000L) {
                TargetVersion found = this.connectedVersion(connection.getRemoteAddress());
                this.cachedMissing = found == null;
                this.cachedVersion = found == null ? TargetVersion.NATIVE : found;
                this.cachedFor = connection;
                this.cachedAt = now;
            }
            return this.cachedVersion;
        }
    }

    private TargetVersion globalChoice() {
        Object config = this.config();
        if (config == null) {
            return TargetVersion.NATIVE;
        }
        try {
            if (!(Boolean) this.enabledGetter.invoke(config)) {
                return TargetVersion.NATIVE;
            }
            int protocol = (Integer) this.versionGetter.invoke(config);
            return protocol == AUTO ? AUTO_DETECT : this.known(this.pvByProtocol.invoke(null, protocol));
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("client-side version", e);
            return TargetVersion.NATIVE;
        }
    }

    /** The translated version of the Via connection to {@code address}; null when there is none (not translated). */
    private @Nullable TargetVersion connectedVersion(@Nullable SocketAddress address) {
        if (this.viaManager == null || address == null) {
            return this.globalChoice();
        }
        try {
            Object manager = this.viaManager.invoke(null);
            Object connections = call(call(manager, "getConnectionManager"), "getConnections");
            if (connections instanceof Collection<?> all) {
                for (Object user : List.copyOf(all)) {
                    if (Boolean.TRUE.equals(call(user, "isClientSide"))
                            && address.equals(call(call(user, "getChannel"), "remoteAddress"))) {
                        return this.known(call(call(user, "getProtocolInfo"), "serverProtocolVersion"));
                    }
                }
            }
            return null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("connection version", e);
            return this.globalChoice();
        }
    }

    @Override
    public boolean setTargetVersion(TargetVersion version) {
        if (!this.available() || this.versionSetter == null || this.enabledSetter == null) {
            return false;
        }
        Object config = this.config();
        int protocol;
        if (version.isAutoDetect()) {
            protocol = AUTO;
        } else if (version.isNative()) {
            protocol = version.protocol();
        } else if (version.era() == TargetVersion.Era.RELEASE && this.handle(version) != null) {
            protocol = version.protocol();
        } else {
            return false;
        }
        try {
            this.versionSetter.invoke(config, protocol);
            // native: the choice is stored, and a version pinned in a server's address still works
            this.enabledSetter.invoke(config, true);
            if (this.save != null) {
                this.save.invoke(config);
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("setClientSideVersion", e);
            return false;
        }
    }

    @Override
    public synchronized List<TargetVersion> availableVersions() {
        if (!this.available()) {
            return List.of(TargetVersion.NATIVE);
        }
        List<TargetVersion> result = new ArrayList<>();
        if (this.pvList != null) {
            try {
                if (this.pvList.invoke(null) instanceof List<?> protocols) {
                    TargetVersion lastOrdinary = null;
                    int step = 0;
                    for (Object pv : List.copyOf(protocols)) {
                        if (pv == null || !this.reachable(pv)) {
                            continue;
                        }
                        TargetVersion.Era era = this.eraOf(pv);
                        TargetVersion version = era == TargetVersion.Era.SPECIAL
                                ? TargetVersion.special(this.intOf(pv), this.nameOf(pv), lastOrdinary, ++step)
                                : TargetVersion.of(era, this.intOf(pv), this.nameOf(pv));
                        if (era != TargetVersion.Era.SPECIAL) {
                            lastOrdinary = version;
                            step = 0;
                        }
                        this.converted.put(pv, version);
                        this.handles.putIfAbsent(version, pv);
                        result.add(version);
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                this.warnOnce("getProtocols", e);
            }
        }
        if (!result.contains(TargetVersion.NATIVE)) {
            result.add(TargetVersion.NATIVE);
        }
        result.add(AUTO_DETECT);
        result.sort(null);
        return List.copyOf(result);
    }

    @Override
    public @Nullable TargetVersion serverVersion(ServerData server) {
        if (!this.available() || this.parseAddress == null || this.addressProtocol == null || server.ip == null) {
            return null;
        }
        try {
            Object parsed = this.parseAddress.invoke(null, server.ip);
            Object protocol = parsed == null ? null : this.addressProtocol.invoke(parsed);
            if (!(protocol instanceof Integer id)) {
                return null;
            }
            return id == AUTO ? AUTO_DETECT : this.known(this.pvByProtocol.invoke(null, id));
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("AddressParser", e);
            return null;
        }
    }

    /** ViaFabric has no change listener: {@link ViaCompat} notices changes when it reads the version. */
    @Override
    public boolean subscribe(ChangeSink sink) {
        return false;
    }

    // -------------------------------------------------------------------------------------------------------------
    // Conversion

    private boolean reachable(Object pv) {
        if (this.supportedClientSide == null) {
            return true;
        }
        try {
            return Boolean.TRUE.equals(this.supportedClientSide.invoke(null, pv));
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.warnOnce("isSupportedClientSide", e);
            return true;
        }
    }

    /** A ViaVersion version as Jello's; one ViaVersion does not know (or the game's own) is native. */
    private synchronized TargetVersion known(@Nullable Object pv) {
        if (pv == null) {
            return TargetVersion.NATIVE;
        }
        TargetVersion cached = this.converted.get(pv);
        if (cached != null) {
            return cached;
        }
        TargetVersion.Era era = this.eraOf(pv);
        TargetVersion version = era == TargetVersion.Era.SPECIAL ? TargetVersion.NATIVE : TargetVersion.of(era, this.intOf(pv), this.nameOf(pv));
        this.converted.put(pv, version);
        this.handles.putIfAbsent(version, pv);
        return version;
    }

    private synchronized @Nullable Object handle(TargetVersion version) {
        Object handle = this.handles.get(version);
        if (handle == null) {
            this.availableVersions();
            handle = this.handles.get(version);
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
            LOGGER.warn("[Via] ViaFabric call {} failed; using the native version for it", what, cause);
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Lookup helpers

    /** A public method of {@code owner} by name and exact parameter types, static or not as asked. */
    private static @Nullable Method method(Class<?> owner, String name, boolean isStatic, Class<?>... parameters) {
        for (Method method : owner.getMethods()) {
            if (method.getName().equals(name) && Modifier.isStatic(method.getModifiers()) == isStatic
                    && java.util.Arrays.equals(method.getParameterTypes(), parameters)) {
                return method;
            }
        }
        return null;
    }

    /**
     * Calls a public no-argument method on {@code target}, looked up on a public type it implements: the runtime classes
     * of Via's connection objects are not always public.
     */
    private static @Nullable Object call(@Nullable Object target, String name) throws ReflectiveOperationException {
        if (target == null) {
            return null;
        }
        Method found = publicMethod(target.getClass(), name);
        if (found == null) {
            throw new NoSuchMethodException(target.getClass().getName() + "." + name + "()");
        }
        return found.invoke(target);
    }

    private static @Nullable Method publicMethod(Class<?> type, String name) {
        if (Modifier.isPublic(type.getModifiers())) {
            try {
                Method method = type.getMethod(name);
                if (Modifier.isPublic(method.getDeclaringClass().getModifiers())) {
                    return method;
                }
            } catch (NoSuchMethodException ignored) {
                // look at its supertypes
            }
        }
        for (Class<?> parent : type.getInterfaces()) {
            Method method = publicMethod(parent, name);
            if (method != null) {
                return method;
            }
        }
        return type.getSuperclass() == null ? null : publicMethod(type.getSuperclass(), name);
    }
}
