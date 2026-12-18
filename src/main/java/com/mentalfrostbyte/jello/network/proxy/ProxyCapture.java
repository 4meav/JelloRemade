package com.mentalfrostbyte.jello.network.proxy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * Capture-run commands for proxies (dev only, through {@code PortCommands}), so a scenario can set a proxy up and join
 * through it before the proxy screens exist:
 * <pre>
 * proxy add &lt;id&gt; &lt;SOCKS5|SOCKS4|HTTP&gt; &lt;host&gt; &lt;port&gt; [user [password]]
 * proxy server &lt;address&gt; &lt;id|none|account&gt;
 * proxy account &lt;id|none&gt;          (the signed-in account)
 * proxy join &lt;address&gt;
 * proxy test &lt;id&gt;
 * proxy list &lt;name&gt; &lt;address&gt;     (the server list becomes this one entry)
 * proxy state                     (logs the current route and the last failure)
 * </pre>
 */
public final class ProxyCapture {
    private static final Logger LOGGER = LoggerFactory.getLogger("Jello Proxy");

    private ProxyCapture() {
    }

    public static void run(String arg) {
        String[] a = arg.trim().split("\\s+");
        ProxyStore store = ProxyStore.get();
        Minecraft mc = Minecraft.getInstance();
        switch (a[0]) {
            case "add" -> {
                ProxyType type = ProxyType.parse(a[2]);
                String user = a.length > 5 ? a[5] : "";
                String password = a.length > 6 ? a[6] : null;
                store.save(new ProxyEntry(a[1], a[1], type, a[3], Integer.parseInt(a[4]), user, true, null), password);
                LOGGER.info("[proxy-capture] added {} {} {}:{}{}", a[1], type, a[3], a[4], user.isEmpty() ? "" : " with a login");
            }
            case "server" -> store.setServerChoice(a[1], switch (a[2]) {
                case "none" -> ProxyStore.NO_PROXY;
                case "account" -> ProxyStore.FOLLOW_ACCOUNT;
                default -> new ProxyStore.UseProxy(a[2]);
            });
            case "account" -> {
                UUID uuid = mc.getUser().getProfileId();
                store.setAccountProxy(uuid, a[1].equals("none") ? null : a[1]);
            }
            case "list" -> {
                ServerList list = new ServerList(mc);
                list.load();
                while (list.size() > 0) {
                    list.remove(list.get(0));
                }
                list.add(new ServerData(a[1], a[2], ServerData.Type.OTHER), false);
                list.save();
            }
            case "join" -> {
                ServerData data = new ServerData("Proxy capture", a[1], ServerData.Type.OTHER);
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(a[1]), data, false, null);
            }
            case "test" -> {
                ProxyEntry entry = store.find(a[1]);
                ProxyEntry.TestResult result = ProxyTester.test(entry, store.password(a[1]));
                store.setLastTest(a[1], result);
                LOGGER.info("[proxy-capture] test {}: {}", a[1], result.ok() ? "ok in " + result.latencyMs() + " ms"
                        : result.failure() + " · " + result.detail());
            }
            case "state" -> {
                ProxyException failure = ProxyRoutes.lastFailure();
                LOGGER.info("[proxy-capture] route={} lastFailure={}", ProxyRoutes.current(),
                        failure == null ? "none" : failure.failure() + " · " + failure.summary());
            }
            default -> throw new IllegalArgumentException("proxy " + a[0]);
        }
    }
}
