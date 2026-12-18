package com.mentalfrostbyte.jello.network.proxy;

import com.google.common.net.HostAndPort;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.AddressCheck;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.Connection;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * Which proxy a connection uses, decided once when it starts, and the hand-off to {@code Connection.connect}.
 *
 * <p>Precedence: the server entry's choice (a proxy, or "No proxy"), then the account's proxy, then none. A server
 * entry that says "Account's proxy" (the default) follows the account. LAN worlds never follow the account. A choice
 * that names a deleted proxy, or a login whose password isn't on this PC, gives a route that fails: the connection
 * never goes direct instead.
 *
 * <p>Only Jello and Jello Legit route anything; in No Addons mode every connection is direct.
 */
public final class ProxyRoutes {
    private static final Logger LOGGER = LoggerFactory.getLogger("Jello Proxy");

    /** The route for the {@code Connection.connect} call running on this thread. */
    private static final ThreadLocal<ProxyRoute> PENDING = new ThreadLocal<>();

    /** The last join's route: a server transfer keeps it. */
    private static volatile @Nullable ProxyRoute lastJoin;
    /** The join in progress or the current server's route, for "via …" lines. */
    private static volatile @Nullable ProxyRoute current;
    /** The route the last failed join went through; set and cleared with {@link #lastFailure}. */
    private static volatile @Nullable ProxyRoute lastFailedRoute;
    /** The last join that failed because of its proxy, for the failure screen. */
    private static volatile @Nullable ProxyException lastFailure;
    /** The route each game connection went through, for the Mojang session join during its login. */
    private static final Map<Connection, ProxyRoute> BY_CONNECTION = Collections.synchronizedMap(new WeakHashMap<>());

    private ProxyRoutes() {
    }

    // =====================================================================================================
    // Deciding
    // =====================================================================================================

    /** True in Jello and Jello Legit, the modes that route connections. */
    public static boolean active() {
        Client client = Client.getInstance();
        return client != null && client.clientMode != null && client.clientMode.isJello();
    }

    /** Which proxy a connection would use and who picked it, before its password is read. */
    public record Pick(String id, ProxyRoute.Source source) {
    }

    /**
     * The proxy for a connection to {@code address}, or null to connect directly. Pure: it reads only the store, not the
     * vault.
     *
     * @param address the server entry's address as typed ({@link ProxyStore#serverKey})
     * @param lan     true for a LAN world, which never follows the account's proxy
     * @param account the signed-in account, or null when unknown
     */
    public static @Nullable Pick pick(ProxyStore store, String address, boolean lan, @Nullable UUID account) {
        return switch (store.serverChoice(address)) {
            case ProxyStore.NoProxy n -> null;
            case ProxyStore.UseProxy u -> new Pick(u.id(), ProxyRoute.Source.SERVER);
            case ProxyStore.FollowAccount f -> {
                String id = lan ? null : store.accountProxy(account);
                yield id == null ? null : new Pick(id, ProxyRoute.Source.ACCOUNT);
            }
        };
    }

    /** The route for a connection to {@code address} ({@link #pick}), or null to connect directly. */
    public static @Nullable ProxyRoute decide(ProxyStore store, String address, boolean lan, @Nullable UUID account) {
        Pick pick = pick(store, address, lan, account);
        return pick == null ? null : route(store, pick.id(), pick.source());
    }

    /**
     * For No Addons mode, which never routes: the proxy this join would use in Jello or Jello Legit, or null. Reads no
     * password.
     */
    public static @Nullable Pick wouldPick(@Nullable ServerData server, ServerAddress address) {
        return pick(ProxyStore.get(), addressOf(server, address), server != null && server.isLan(), account());
    }

    /** The route through proxy {@code id}, or a failing route when it's gone or its password is. */
    static ProxyRoute route(ProxyStore store, String id, ProxyRoute.Source source) {
        ProxyEntry entry = store.find(id);
        if (entry == null) {
            ProxyEntry gone = new ProxyEntry(id, JelloText.t("proxy.deleted", "Deleted proxy"), ProxyType.SOCKS5, "", 0, "", true, null);
            return new ProxyRoute(gone, "", source, new ProxyException(ProxyFailure.MISSING, gone.label(), null,
                    JelloText.t("proxy.detail.missing", "pick another proxy for this server or account"), null));
        }
        if (!entry.hasLogin() || !entry.type().hasPassword()) {
            return new ProxyRoute(entry, "", source, null);
        }
        String password = store.password(id);
        if (password == null) {
            return new ProxyRoute(entry, "", source, new ProxyException(ProxyFailure.NO_PASSWORD, entry,
                    JelloText.t("proxy.detail.noPassword", "type it again in Jello Settings → Proxies")));
        }
        return new ProxyRoute(entry, password, source, null);
    }

    /**
     * The route for a join from the connect screen; also remembers it for "via …" and for transfers.
     *
     * @param transfer true when the server sent the player to another server: the last join's route is kept
     */
    public static @Nullable ProxyRoute forJoin(@Nullable ServerData server, ServerAddress address, boolean transfer) {
        ProxyRoute route = null;
        if (active()) {
            if (transfer) {
                ProxyRoute last = lastJoin;
                route = last == null ? null : last.as(ProxyRoute.Source.TRANSFER);
            } else {
                route = decide(ProxyStore.get(), addressOf(server, address), server != null && server.isLan(), account());
            }
        }
        current = route;
        lastJoin = route;
        if (route != null) {
            LOGGER.info("Joining {} through {}", address, route);
        }
        return route;
    }

    /** The route for a server list ping of {@code server}, or null to ping directly. */
    public static @Nullable ProxyRoute forPing(ServerData server) {
        if (!active()) {
            return null;
        }
        return decide(ProxyStore.get(), server.ip, server.isLan(), account());
    }

    private static String addressOf(@Nullable ServerData server, ServerAddress address) {
        if (server != null && server.ip != null && !server.ip.isBlank()) {
            return server.ip;
        }
        return HostAndPort.fromParts(address.getHost(), address.getPort()).toString();
    }

    private static @Nullable UUID account() {
        Minecraft mc = Minecraft.getInstance();
        User user = mc == null ? null : mc.getUser();
        return user == null ? null : user.getProfileId();
    }

    // =====================================================================================================
    // Handing the route to Connection.connect
    // =====================================================================================================

    /** Runs {@code body} (a {@code Connection.connect} call) with {@code route} pending on this thread. */
    public static <T> T with(@Nullable ProxyRoute route, Supplier<T> body) {
        if (route == null) {
            return body.get();
        }
        ProxyRoute before = PENDING.get();
        PENDING.set(route);
        try {
            return body.get();
        } finally {
            if (before == null) {
                PENDING.remove();
            } else {
                PENDING.set(before);
            }
        }
    }

    /** The route {@link #with} set for this thread, or null for a direct connection. */
    public static @Nullable ProxyRoute pending() {
        return PENDING.get();
    }

    // =====================================================================================================
    // Proxy DNS
    // =====================================================================================================

    /**
     * Minecraft's server name lookup for a connection that may use {@code route}:
     * <ul>
     *   <li>direct, or a proxy with Proxy DNS off: Minecraft's own lookup ({@code original});</li>
     *   <li>Proxy DNS on: {@link #resolveRemotely};</li>
     *   <li>a route that will fail (a deleted proxy, a missing password): no lookup at all; the connection then fails
     *   with the route's reason.</li>
     * </ul>
     */
    public static Optional<ResolvedServerAddress> resolve(@Nullable ProxyRoute route, ServerAddress address, AddressCheck check,
                                                          Supplier<Optional<ResolvedServerAddress>> original) {
        if (route == null) {
            return original.get();
        }
        if (route.failure() != null) {
            return Optional.of(unresolved(address.getHost(), address.getPort()));
        }
        return route.remoteDns() ? resolveRemotely(address, check) : original.get();
    }

    /**
     * Minecraft's {@code ServerNameResolver.resolveAddress} for a route with Proxy DNS: the server's name is not looked
     * up on this PC at all, and the result is an unresolved address the proxy resolves.
     * <ul>
     *   <li>Mojang's blocked-server check still runs on the name (and on the address when the name is an IP).</li>
     *   <li>No SRV lookup ({@code _minecraft._tcp}) either: a proxy can't follow one, so a server that hides its port
     *   behind an SRV record needs its port typed.</li>
     * </ul>
     */
    public static Optional<ResolvedServerAddress> resolveRemotely(ServerAddress address, AddressCheck check) {
        if (!check.isAllowed(address)) {
            return Optional.empty();
        }
        ResolvedServerAddress resolved = unresolved(address.getHost(), address.getPort());
        InetAddress literal = ProxyHandshake.Target.literal(address.getHost());
        if (literal != null) {
            // Named after the text typed, so nothing asks for its host name later: an address without one makes
            // getHostName() do a reverse DNS lookup on this PC (Minecraft's connection details call it).
            try {
                literal = InetAddress.getByAddress(address.getHost(), literal.getAddress());
            } catch (java.net.UnknownHostException impossible) {
                // only for a wrong address length, which a parsed literal never has
            }
            resolved = ResolvedServerAddress.from(new InetSocketAddress(literal, address.getPort()));
            if (!check.isAllowed(resolved)) {
                return Optional.empty();
            }
        }
        return Optional.of(resolved);
    }

    /** A {@link ResolvedServerAddress} that stays a name; {@code getHostIp} gives the name too. */
    static ResolvedServerAddress unresolved(String host, int port) {
        InetSocketAddress socket = InetSocketAddress.createUnresolved(host, port);
        return new ResolvedServerAddress() {
            @Override
            public String getHostName() {
                return host;
            }

            @Override
            public String getHostIp() {
                return host;
            }

            @Override
            public int getPort() {
                return port;
            }

            @Override
            public InetSocketAddress asInetSocketAddress() {
                return socket;
            }
        };
    }

    // =====================================================================================================
    // What happened (read-only, for the connect screen, splash and failure screen)
    // =====================================================================================================

    /**
     * A join is starting: until its route is decided there is no "via …" to show and no failure of its own (a transfer
     * keeps its last route).
     */
    public static void joinStarting() {
        current = null;
        lastFailure = null;
        lastFailedRoute = null;
    }

    /** The proxy's name for the join in progress or the current server, or null when direct. */
    public static @Nullable String viaLabel() {
        ProxyRoute route = current;
        return route == null ? null : route.label();
    }

    /** The current join's route, or null when direct. */
    public static @Nullable ProxyRoute current() {
        return current;
    }

    /** The last join that failed because of its proxy, or null. Cleared when the next join starts. */
    public static @Nullable ProxyException lastFailure() {
        return lastFailure;
    }

    /**
     * The route the last failed join went through: its proxy as it was then ({@link ProxyRoute#entry()}: kind, address)
     * and who chose it ({@link ProxyRoute#source()}). Null when {@link #lastFailure()} is.
     */
    public static @Nullable ProxyRoute lastFailedRoute() {
        return lastFailedRoute;
    }

    /**
     * The proxy the last failed join went through, as it is saved now, for an Edit proxy button; null when no join
     * failed at its proxy or that proxy was deleted since.
     */
    public static @Nullable ProxyEntry lastFailedEntry() {
        ProxyRoute route = lastFailedRoute;
        return route == null ? null : ProxyStore.get().find(route.entry().id());
    }

    /** {@code connection} goes through {@code route}; its login's session join goes the same way. */
    public static void bind(Connection connection, ProxyRoute route) {
        BY_CONNECTION.put(connection, route);
    }

    /** The route {@code connection} went through, or null when it is direct. */
    public static @Nullable ProxyRoute of(Connection connection) {
        return BY_CONNECTION.get(connection);
    }

    /** A join failed (or a new one started, with null). */
    public static void noteJoinFailure(@Nullable ProxyException failure) {
        lastFailedRoute = failure == null ? null : current;
        lastFailure = failure;
        if (failure != null) {
            LOGGER.warn("Couldn't join through proxy {}: {}", failure.proxyName(), failure.summary(), failure.origin());
        }
    }
}
