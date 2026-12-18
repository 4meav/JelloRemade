package com.mentalfrostbyte.jello.network.proxy;

import org.jetbrains.annotations.Nullable;

/**
 * One proxy in Jello Settings → Proxies. The password is never here: it lives in the vault under
 * {@link ProxyStore#vaultTarget(String)}.
 *
 * @param id        a short random id that names the proxy in {@code proxies.json} and in the vault
 * @param name      what the player calls it ("Home SOCKS")
 * @param username  the login's user name (SOCKS4: the user ID), or empty for no login
 * @param remoteDns Proxy DNS: the proxy looks up server names, so this PC sends no DNS request for them
 * @param lastTest  the last Test result, or null if never tested
 */
public record ProxyEntry(String id, String name, ProxyType type, String host, int port, String username, boolean remoteDns,
                         @Nullable TestResult lastTest) {

    public ProxyEntry {
        name = name == null ? "" : name.trim();
        host = host == null ? "" : host.trim();
        username = username == null ? "" : username;
        type = type == null ? ProxyType.SOCKS5 : type;
    }

    /** True when the proxy has a login (a user name; SOCKS5 and HTTP also send the password from the vault). */
    public boolean hasLogin() {
        return !this.username.isEmpty();
    }

    /** "127.0.0.1:1080", with brackets around an IPv6 host. */
    public String address() {
        return (this.host.indexOf(':') >= 0 ? "[" + this.host + "]" : this.host) + ":" + this.port;
    }

    /** The name, or the address when the name is blank. */
    public String label() {
        return this.name.isEmpty() ? this.address() : this.name;
    }

    public ProxyEntry withLastTest(@Nullable TestResult test) {
        return new ProxyEntry(this.id, this.name, this.type, this.host, this.port, this.username, this.remoteDns, test);
    }

    /**
     * A Test result.
     *
     * @param at        when, in epoch milliseconds
     * @param latencyMs time to the end of the proxy's handshake, or -1 on failure
     * @param exitIp    the exit IP if it was looked up, or null
     * @param failure   why it failed, or null when it worked
     * @param detail    the failure's detail line, or null
     */
    public record TestResult(long at, long latencyMs, @Nullable String exitIp, @Nullable ProxyFailure failure, @Nullable String detail) {
        public boolean ok() {
            return this.failure == null;
        }
    }
}
