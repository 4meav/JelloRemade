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
 * proxy alt &lt;offline name&gt; &lt;id|none&gt; (an offline alt, by the UUID its login makes)
 * proxy join &lt;address&gt;
 * proxy test &lt;id&gt;
 * proxy list &lt;name&gt; &lt;address&gt; …   (the server list becomes these; _ in a name is a space)
 * proxy state                     (logs the current route and the last failure)
 * proxy rename &lt;id&gt; &lt;name…&gt;
 * proxy fake &lt;id&gt; ok &lt;ms&gt; [exit IP] | fail &lt;FAILURE&gt; [detail…]   (a last Test result, for shots)
 * proxy exitip off                (Test reads no exit IP: scenarios never reach api.ipify.org)
 * proxy settings                  (Jello Settings at Proxies)
 * proxy edit &lt;id|new&gt;            (the edit sheet over the screen showing now)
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
            case "alt" -> store.setAccountProxy(net.minecraft.core.UUIDUtil.createOfflinePlayerUUID(a[1]), a[2].equals("none") ? null : a[2]);
            case "list" -> {
                ServerList list = new ServerList(mc);
                list.load();
                while (list.size() > 0) {
                    list.remove(list.get(0));
                }
                for (int i = 1; i + 1 < a.length; i += 2) {
                    list.add(new ServerData(a[i].replace('_', ' '), a[i + 1], ServerData.Type.OTHER), false);
                }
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
            case "rename" -> {
                ProxyEntry entry = store.find(a[1]);
                String name = arg.trim().substring(arg.trim().indexOf(a[1]) + a[1].length()).trim();
                store.save(new ProxyEntry(entry.id(), name, entry.type(), entry.host(), entry.port(), entry.username(), entry.remoteDns(),
                        entry.lastTest()), store.password(entry.id()));
            }
            case "fake" -> {
                ProxyEntry.TestResult result = a[2].equals("ok")
                        ? new ProxyEntry.TestResult(System.currentTimeMillis(), Long.parseLong(a[3]), a.length > 4 ? a[4] : null, null,
                        a.length > 4 ? null : "lookup off")
                        : new ProxyEntry.TestResult(System.currentTimeMillis(), -1, null, ProxyFailure.valueOf(a[3]),
                        String.join(" ", java.util.Arrays.copyOfRange(a, 4, a.length)));
                store.setLastTest(a[1], result);
            }
            case "exitip" -> ProxyTester.exitIpService = a[1].equals("off") ? null : ProxyTester.ExitIpService.IPIFY;
            case "settings" -> com.mentalfrostbyte.jello.gui.impl.jello.settings.ProxiesPage.openSettings();
            // edit failed: the sheet over the screen showing now for the last failed join's proxy, as L6's Edit proxy
            case "edit" -> {
                if (a[1].equals("failed")) {
                    com.mentalfrostbyte.jello.gui.impl.jello.settings.ProxyEditScreen.openOver(
                            net.minecraft.client.Minecraft.getInstance().gui.screen(), java.util.Objects.requireNonNull(ProxyRoutes.lastFailedEntry()));
                } else {
                    com.mentalfrostbyte.jello.gui.impl.jello.settings.ProxyEditScreen.open(a[1].equals("new") ? null : store.find(a[1]));
                }
            }
            default -> throw new IllegalArgumentException("proxy " + a[0]);
        }
    }
}
