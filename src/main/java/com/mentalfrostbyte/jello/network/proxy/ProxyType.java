package com.mentalfrostbyte.jello.network.proxy;

/** The kinds of proxy Jello can talk to. Minecraft ships no Netty proxy codecs, so each has its own small handshake. */
public enum ProxyType {
    /** RFC 1928, with RFC 1929 username/password login. */
    SOCKS5("SOCKS5", 1080),
    /** SOCKS4, and SOCKS4a when the proxy looks up server names (Proxy DNS). A user ID, no password. */
    SOCKS4("SOCKS4", 1080),
    /** An HTTP proxy's {@code CONNECT} tunnel, with Basic login. The proxy always looks up the name. */
    HTTP("HTTP", 8080);

    private final String label;
    private final int defaultPort;

    ProxyType(String label, int defaultPort) {
        this.label = label;
        this.defaultPort = defaultPort;
    }

    /** "SOCKS5", "SOCKS4", "HTTP": the same in every language. */
    public String label() {
        return this.label;
    }

    public int defaultPort() {
        return this.defaultPort;
    }

    /** True when this kind can carry a password (SOCKS4 has only a user ID). */
    public boolean hasPassword() {
        return this != SOCKS4;
    }

    /** The type for {@code name} (any case), or SOCKS5 when it is unknown. */
    public static ProxyType parse(String name) {
        if (name != null) {
            for (ProxyType type : values()) {
                if (type.name().equalsIgnoreCase(name.trim())) {
                    return type;
                }
            }
        }
        return SOCKS5;
    }
}
