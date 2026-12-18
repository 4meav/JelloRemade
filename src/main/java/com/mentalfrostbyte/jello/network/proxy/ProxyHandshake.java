package com.mentalfrostbyte.jello.network.proxy;

import com.google.common.net.InetAddresses;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * The opening talk with a proxy, as plain bytes so the Netty handler ({@link ProxyTunnelHandler}), the blocking Test
 * ({@link ProxyTester}) and the tests all use the same code. Written from the RFCs (1928, 1929, the SOCKS4/4a notes,
 * RFC 9110 CONNECT); nothing is copied from another client.
 *
 * <p>Use: send {@link #start()}, then hand every byte the proxy sends to {@link #read}; it answers what to do next. When
 * it says {@link Done}, the bytes after {@code consumed} already belong to the game server.
 */
public abstract sealed class ProxyHandshake permits ProxyHandshake.Socks5, ProxyHandshake.Socks4, ProxyHandshake.HttpConnect {
    /** What {@link #read} wants next. */
    public sealed interface Step permits NeedMore, Reply, Done {
    }

    /** Not enough bytes yet; call again with more (the same bytes plus the new ones). */
    public record NeedMore() implements Step {
    }

    /** Send {@code bytes} to the proxy; the first {@code consumed} bytes read were used. */
    public record Reply(byte[] bytes, int consumed) implements Step {
    }

    /** The tunnel is open; the first {@code consumed} bytes read were the proxy's. */
    public record Done(int consumed) implements Step {
    }

    private static final NeedMore MORE = new NeedMore();

    protected final ProxyEntry entry;
    protected final String password;
    protected final Target target;

    private ProxyHandshake(ProxyEntry entry, @Nullable String password, Target target) {
        this.entry = entry;
        this.password = password == null ? "" : password;
        this.target = target;
    }

    /** The first bytes to send once TCP is up. */
    public abstract byte[] start() throws ProxyException;

    /** Reads the proxy's bytes {@code data[off, off + len)} (everything not yet consumed). */
    public abstract Step read(byte[] data, int off, int len) throws ProxyException;

    /**
     * The handshake for {@code entry} to {@code target}.
     *
     * @param probeOnly SOCKS5 only: stop after the login, without asking for a connection (Test without an exit-IP lookup)
     */
    public static ProxyHandshake of(ProxyEntry entry, @Nullable String password, Target target, boolean probeOnly) {
        return switch (entry.type()) {
            case SOCKS5 -> new Socks5(entry, password, target, probeOnly);
            case SOCKS4 -> new Socks4(entry, target);
            case HTTP -> new HttpConnect(entry, password, target);
        };
    }

    protected ProxyException fail(ProxyFailure failure, String detail) {
        return new ProxyException(failure, this.entry, detail);
    }

    // =====================================================================================================
    // Target
    // =====================================================================================================

    /**
     * Where the proxy should connect: a name for the proxy to look up, or an address.
     *
     * @param host    the server's name or address text, as typed (after Minecraft's SRV lookup)
     * @param address the address to send instead of the name, or null to send the name
     */
    public record Target(String host, int port, @Nullable InetAddress address) {
        /**
         * The target for Minecraft's address: a resolved address is sent as an address; an unresolved one (Proxy DNS)
         * goes as its name, unless the name is already an IP address (parsed without any DNS lookup).
         */
        public static Target of(InetSocketAddress socket) {
            String host = socket.getHostString();
            if (!socket.isUnresolved()) {
                return new Target(host, socket.getPort(), socket.getAddress());
            }
            return new Target(host, socket.getPort(), literal(host));
        }

        /** {@code host} as an IP address if it is one, without DNS; else null. */
        public static @Nullable InetAddress literal(String host) {
            String h = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
            return InetAddresses.isInetAddress(h) ? InetAddresses.forString(h) : null;
        }

        /** "host:port" with brackets around IPv6, as HTTP CONNECT writes it. */
        String authority() {
            String h = this.address != null ? InetAddresses.toAddrString(this.address) : this.host;
            return (h.indexOf(':') >= 0 ? "[" + h + "]" : h) + ":" + this.port;
        }
    }

    // =====================================================================================================
    // SOCKS5 (RFC 1928) with username/password (RFC 1929)
    // =====================================================================================================

    public static final class Socks5 extends ProxyHandshake {
        private enum State { METHOD, AUTH, CONNECT }

        private final boolean probeOnly;
        private State state = State.METHOD;

        Socks5(ProxyEntry entry, @Nullable String password, Target target, boolean probeOnly) {
            super(entry, password, target);
            this.probeOnly = probeOnly;
        }

        @Override
        public byte[] start() {
            // With a login, offer both "no login" and username/password: the proxy picks.
            return this.entry.hasLogin() ? new byte[]{5, 2, 0x00, 0x02} : new byte[]{5, 1, 0x00};
        }

        @Override
        public Step read(byte[] d, int off, int len) {
            return switch (this.state) {
                case METHOD -> this.method(d, off, len);
                case AUTH -> this.auth(d, off, len);
                case CONNECT -> this.connected(d, off, len);
            };
        }

        private Step method(byte[] d, int off, int len) {
            if (len < 2) {
                return MORE;
            }
            if (d[off] != 5) {
                throw this.fail(ProxyFailure.PROTOCOL, JelloText.t("proxy.detail.otherReply", "it answered something else"));
            }
            int method = d[off + 1] & 0xFF;
            if (method == 0x00) {
                return this.afterLogin(2);
            }
            if (method == 0x02 && this.entry.hasLogin()) {
                this.state = State.AUTH;
                return new Reply(this.loginRequest(), 2);
            }
            if (method == 0xFF && !this.entry.hasLogin()) {
                throw this.fail(ProxyFailure.AUTH_REQUIRED, JelloText.t("proxy.detail.noLoginSet", "none is set for this proxy"));
            }
            if (method == 0xFF) {
                throw this.fail(ProxyFailure.AUTH_REQUIRED,
                        JelloText.t("proxy.detail.noMethod", "it accepts neither \"no login\" nor a username and password"));
            }
            throw this.fail(ProxyFailure.AUTH_REQUIRED,
                    JelloText.t("proxy.detail.otherMethod", "it wants a login method Jello doesn't have ({0})", method));
        }

        private byte[] loginRequest() {
            byte[] user = this.entry.username().getBytes(StandardCharsets.UTF_8);
            byte[] pass = this.password.getBytes(StandardCharsets.UTF_8);
            if (user.length > 255 || pass.length > 255) {
                throw this.fail(ProxyFailure.AUTH_FAILED, JelloText.t("proxy.detail.loginTooLong", "the username or password is longer than 255 bytes"));
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(1);
            out.write(user.length);
            out.writeBytes(user);
            out.write(pass.length);
            out.writeBytes(pass);
            return out.toByteArray();
        }

        private Step auth(byte[] d, int off, int len) {
            if (len < 2) {
                return MORE;
            }
            if ((d[off + 1] & 0xFF) != 0) {
                throw this.fail(ProxyFailure.AUTH_FAILED, JelloText.t("proxy.detail.loginRefused", "the proxy said no to the login"));
            }
            return this.afterLogin(2);
        }

        private Step afterLogin(int consumed) {
            if (this.probeOnly) {
                return new Done(consumed);
            }
            this.state = State.CONNECT;
            return new Reply(this.connectRequest(), consumed);
        }

        private byte[] connectRequest() {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.writeBytes(new byte[]{5, 1, 0});
            InetAddress address = this.target.address();
            if (address instanceof Inet4Address) {
                out.write(1);
                out.writeBytes(address.getAddress());
            } else if (address instanceof Inet6Address) {
                out.write(4);
                out.writeBytes(address.getAddress());
            } else {
                byte[] name = this.target.host().getBytes(StandardCharsets.US_ASCII);
                if (name.length == 0 || name.length > 255) {
                    throw this.fail(ProxyFailure.ADDRESS_UNSUPPORTED, JelloText.t("proxy.detail.badName", "the server's name is empty or too long"));
                }
                out.write(3);
                out.write(name.length);
                out.writeBytes(name);
            }
            out.write((this.target.port() >> 8) & 0xFF);
            out.write(this.target.port() & 0xFF);
            return out.toByteArray();
        }

        private Step connected(byte[] d, int off, int len) {
            if (len < 2) {
                return MORE;
            }
            if (d[off] != 5) {
                throw this.fail(ProxyFailure.PROTOCOL, JelloText.t("proxy.detail.otherReply", "it answered something else"));
            }
            int rep = d[off + 1] & 0xFF;
            if (rep != 0) {
                throw this.socksReply(rep);
            }
            if (len < 5) {
                return MORE;
            }
            int addressLength = switch (d[off + 3]) {
                case 1 -> 4;
                case 4 -> 16;
                case 3 -> 1 + (d[off + 4] & 0xFF);
                default -> throw this.fail(ProxyFailure.PROTOCOL, JelloText.t("proxy.detail.otherReply", "it answered something else"));
            };
            int total = 4 + addressLength + 2;
            return len < total ? MORE : new Done(total);
        }

        private ProxyException socksReply(int rep) {
            return switch (rep) {
                case 2 -> this.fail(ProxyFailure.NOT_ALLOWED, JelloText.t("proxy.detail.blocked", "blocked by its rules"));
                case 3 -> this.fail(ProxyFailure.TARGET_UNREACHABLE, JelloText.t("proxy.detail.networkUnreachable", "network unreachable"));
                case 4 -> this.fail(ProxyFailure.TARGET_UNREACHABLE, JelloText.t("proxy.detail.hostUnreachable", "host unreachable"));
                case 5 -> this.fail(ProxyFailure.TARGET_REFUSED, JelloText.t("proxy.detail.refusedAtServer", "connection refused at the server"));
                case 6 -> this.fail(ProxyFailure.TARGET_UNREACHABLE, JelloText.t("proxy.detail.targetTimeout", "the server didn't answer in time"));
                case 8 -> this.fail(ProxyFailure.ADDRESS_UNSUPPORTED,
                        JelloText.t("proxy.detail.addressType", "it can't use this kind of address; try Proxy DNS the other way"));
                default -> this.fail(ProxyFailure.GENERAL, JelloText.t("proxy.detail.socksCode", "SOCKS error {0}", rep));
            };
        }
    }

    // =====================================================================================================
    // SOCKS4 and SOCKS4a
    // =====================================================================================================

    public static final class Socks4 extends ProxyHandshake {
        Socks4(ProxyEntry entry, Target target) {
            super(entry, null, target);
        }

        @Override
        public byte[] start() {
            InetAddress address = this.target.address();
            if (address instanceof Inet6Address) {
                throw this.fail(ProxyFailure.ADDRESS_UNSUPPORTED, JelloText.t("proxy.detail.socks4Ipv6", "SOCKS4 can't connect to an IPv6 address"));
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.writeBytes(new byte[]{4, 1, (byte) ((this.target.port() >> 8) & 0xFF), (byte) (this.target.port() & 0xFF)});
            // SOCKS4a: 0.0.0.1 says "the name follows"
            out.writeBytes(address != null ? address.getAddress() : new byte[]{0, 0, 0, 1});
            out.writeBytes(this.entry.username().getBytes(StandardCharsets.UTF_8));
            out.write(0);
            if (address == null) {
                out.writeBytes(this.target.host().getBytes(StandardCharsets.US_ASCII));
                out.write(0);
            }
            return out.toByteArray();
        }

        @Override
        public Step read(byte[] d, int off, int len) {
            if (len < 8) {
                return MORE;
            }
            if (d[off] != 0 && d[off] != 4) {
                throw this.fail(ProxyFailure.PROTOCOL, JelloText.t("proxy.detail.otherReply", "it answered something else"));
            }
            return switch (d[off + 1] & 0xFF) {
                case 90 -> new Done(8);
                case 91 -> throw this.fail(ProxyFailure.GENERAL, JelloText.t("proxy.detail.socks4Rejected", "it turned the connection down"));
                case 92 -> throw this.fail(ProxyFailure.AUTH_FAILED, JelloText.t("proxy.detail.identd", "it wants an identd check this PC can't answer"));
                case 93 -> throw this.fail(ProxyFailure.AUTH_FAILED, JelloText.t("proxy.detail.userId", "it didn't accept the user ID"));
                default -> throw this.fail(ProxyFailure.PROTOCOL, JelloText.t("proxy.detail.otherReply", "it answered something else"));
            };
        }
    }

    // =====================================================================================================
    // HTTP CONNECT
    // =====================================================================================================

    public static final class HttpConnect extends ProxyHandshake {
        /** A proxy's reply head longer than this is not an HTTP proxy talking. */
        static final int MAX_HEAD = 16 * 1024;

        HttpConnect(ProxyEntry entry, @Nullable String password, Target target) {
            super(entry, password, target);
        }

        @Override
        public byte[] start() {
            String authority = this.target.authority();
            StringBuilder request = new StringBuilder(160)
                    .append("CONNECT ").append(authority).append(" HTTP/1.1\r\n")
                    .append("Host: ").append(authority).append("\r\n");
            if (this.entry.hasLogin()) {
                String login = this.entry.username() + ":" + this.password;
                request.append("Proxy-Authorization: Basic ")
                        .append(Base64.getEncoder().encodeToString(login.getBytes(StandardCharsets.UTF_8))).append("\r\n");
            }
            request.append("\r\n");
            return request.toString().getBytes(StandardCharsets.ISO_8859_1);
        }

        @Override
        public Step read(byte[] d, int off, int len) {
            if (len >= 5 && !new String(d, off, 5, StandardCharsets.ISO_8859_1).equals("HTTP/")) {
                throw this.fail(ProxyFailure.PROTOCOL, JelloText.t("proxy.detail.otherReply", "it answered something else"));
            }
            int end = -1;
            for (int i = off; i + 3 < off + len; i++) {
                if (d[i] == '\r' && d[i + 1] == '\n' && d[i + 2] == '\r' && d[i + 3] == '\n') {
                    end = i + 4 - off;
                    break;
                }
            }
            if (end < 0) {
                if (len > MAX_HEAD) {
                    throw this.fail(ProxyFailure.PROTOCOL, JelloText.t("proxy.detail.otherReply", "it answered something else"));
                }
                return MORE;
            }
            String head = new String(d, off, end, StandardCharsets.ISO_8859_1);
            String status = head.substring(0, head.indexOf('\r'));
            String[] parts = status.split(" ", 3);
            int code;
            try {
                code = parts.length >= 2 ? Integer.parseInt(parts[1]) : -1;
            } catch (NumberFormatException e) {
                code = -1;
            }
            if (code >= 200 && code < 300) {
                return new Done(end);
            }
            String phrase = parts.length >= 3 ? parts[2].trim() : "";
            String http = ("HTTP " + code + " " + phrase).trim();
            throw switch (code) {
                case 407 -> this.entry.hasLogin()
                        ? this.fail(ProxyFailure.AUTH_FAILED, JelloText.t("proxy.detail.loginRefused", "the proxy said no to the login"))
                        : this.fail(ProxyFailure.AUTH_REQUIRED, JelloText.t("proxy.detail.noLoginSet", "none is set for this proxy"));
                case 403 -> this.fail(ProxyFailure.NOT_ALLOWED, http);
                case 502, 503, 504 -> this.fail(ProxyFailure.TARGET_UNREACHABLE, http);
                case -1 -> this.fail(ProxyFailure.PROTOCOL, JelloText.t("proxy.detail.otherReply", "it answered something else"));
                default -> this.fail(ProxyFailure.GENERAL, http);
            };
        }
    }
}
