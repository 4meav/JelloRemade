package com.mentalfrostbyte.jello.network.proxy;

import com.mentalfrostbyte.jello.util.vault.MemoryVault;
import com.mentalfrostbyte.jello.util.vault.TokenVault;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code jello/proxies.json} and the vault: what is saved where, and that it comes back. */
class ProxyStoreTest {
    @TempDir
    Path dir;

    @Test
    void roundTripKeepsPasswordsOutOfTheJson() throws Exception {
        Path file = this.dir.resolve("jello").resolve("proxies.json");
        TokenVault vault = new MemoryVault();
        UUID account = UUID.fromString("00000000-0000-4000-8000-000000000003");

        ProxyStore store = new ProxyStore(file, vault);
        ProxyEntry saved = store.save(new ProxyEntry("", "Home SOCKS", ProxyType.SOCKS5, "proxy.example.net", 1080, "player", true, null), "s3cret-pass");
        store.setServerChoice("mc.example.net", new ProxyStore.UseProxy(saved.id()));
        store.setServerChoice("lan.example.net:25570", ProxyStore.NO_PROXY);
        store.setAccountProxy(account, saved.id());
        store.setLastTest(saved.id(), new ProxyEntry.TestResult(1_700_000_000_000L, 42L, null, null, null));

        String json = Files.readString(file, StandardCharsets.UTF_8);
        assertFalse(json.contains("s3cret-pass"), "the password is never in the JSON");
        assertTrue(json.contains("\"proxyDns\": true"), json);
        assertEquals("s3cret-pass", vault.read("Jello/proxy/" + saved.id()), "it is in the vault, under Jello/proxy/<id>");

        ProxyStore again = new ProxyStore(file, vault);
        ProxyEntry loaded = again.find(saved.id());
        assertEquals("Home SOCKS", loaded.name());
        assertEquals(ProxyType.SOCKS5, loaded.type());
        assertEquals("proxy.example.net", loaded.host());
        assertEquals(1080, loaded.port());
        assertEquals("player", loaded.username());
        assertTrue(loaded.remoteDns());
        assertEquals(42L, loaded.lastTest().latencyMs());
        assertTrue(loaded.lastTest().ok());
        assertEquals("s3cret-pass", again.password(saved.id()));
        assertEquals(new ProxyStore.UseProxy(saved.id()), again.serverChoice("mc.example.net:25565"));
        assertSame(ProxyStore.NO_PROXY, again.serverChoice("lan.example.net:25570"));
        assertEquals(saved.id(), again.accountProxy(account));
        assertEquals(1, again.usage(saved.id())[0]);
        assertEquals(1, again.usage(saved.id())[1]);
    }

    @Test
    void savingWithoutAPasswordKeepsTheOneInTheVault() {
        TokenVault vault = new MemoryVault();
        ProxyStore store = new ProxyStore(this.dir.resolve("proxies.json"), vault);
        ProxyEntry e = store.save(new ProxyEntry("", "P", ProxyType.HTTP, "127.0.0.1", 8080, "player", true, null), "first");
        store.save(new ProxyEntry(e.id(), "P renamed", ProxyType.HTTP, "127.0.0.1", 8081, "player", true, null), null);
        assertEquals("first", store.password(e.id()));
        assertEquals("P renamed", store.find(e.id()).name());
        assertEquals(1, store.proxies().size());
    }

    @Test
    void droppingTheLoginDeletesThePassword() {
        TokenVault vault = new MemoryVault();
        ProxyStore store = new ProxyStore(this.dir.resolve("proxies.json"), vault);
        ProxyEntry e = store.save(new ProxyEntry("", "P", ProxyType.SOCKS5, "127.0.0.1", 1080, "player", true, null), "pw");
        store.save(new ProxyEntry(e.id(), "P", ProxyType.SOCKS5, "127.0.0.1", 1080, "", true, null), null);
        assertNull(vault.read(ProxyStore.vaultTarget(e.id())));
    }

    @Test
    void aFailedTestIsKept() {
        ProxyStore store = new ProxyStore(this.dir.resolve("proxies.json"), new MemoryVault());
        ProxyEntry e = store.save(new ProxyEntry("", "P", ProxyType.SOCKS5, "127.0.0.1", 1080, "", true, null), null);
        store.setLastTest(e.id(), new ProxyEntry.TestResult(1L, -1L, null, ProxyFailure.AUTH_FAILED, "the proxy said no to the login"));
        ProxyEntry.TestResult t = new ProxyStore(this.dir.resolve("proxies.json"), new MemoryVault()).find(e.id()).lastTest();
        assertEquals(ProxyFailure.AUTH_FAILED, t.failure());
        assertEquals("the proxy said no to the login", t.detail());
        assertFalse(t.ok());
    }

    @Test
    void aBrokenFileStartsEmpty() throws Exception {
        Path file = this.dir.resolve("proxies.json");
        Files.writeString(file, "{ not json", StandardCharsets.UTF_8);
        ProxyStore store = new ProxyStore(file, new MemoryVault());
        assertTrue(store.proxies().isEmpty());
        assertSame(ProxyStore.FOLLOW_ACCOUNT, store.serverChoice("mc.example.net"));
    }

    @Test
    void newIdsAreShortAndDistinct() {
        ProxyStore store = new ProxyStore(this.dir.resolve("proxies.json"), new MemoryVault());
        ProxyEntry a = store.save(new ProxyEntry(null, "A", ProxyType.SOCKS5, "127.0.0.1", 1080, "", true, null), null);
        ProxyEntry b = store.save(new ProxyEntry("", "B", ProxyType.SOCKS5, "127.0.0.1", 1081, "", true, null), null);
        assertEquals(8, a.id().length());
        assertFalse(a.id().equals(b.id()));
    }
}
