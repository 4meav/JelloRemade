package com.mentalfrostbyte.jello.network.proxy;

import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.vault.MemoryVault;
import com.mentalfrostbyte.jello.util.vault.TokenVault;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which proxy a connection uses: the server entry's choice, then the account's proxy, then none. */
class ProxyRoutesTest {
    private static final UUID ALICE = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID BOB = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final String SERVER = "mc.example.net";

    @TempDir
    Path dir;
    private ProxyStore store;
    private ProxyEntry home;
    private ProxyEntry work;

    @BeforeEach
    void setUp() {
        this.store = new ProxyStore(this.dir.resolve("proxies.json"), new MemoryVault());
        this.home = this.store.save(new ProxyEntry("", "Home SOCKS", ProxyType.SOCKS5, "127.0.0.1", 1080, "", true, null), null);
        this.work = this.store.save(new ProxyEntry("", "Work HTTP", ProxyType.HTTP, "127.0.0.1", 8080, "player", true, null), "s3cret");
    }

    private ProxyRoute decide(String address, boolean lan, UUID account) {
        return ProxyRoutes.decide(this.store, address, lan, account);
    }

    @Test
    void nothingSetIsDirect() {
        assertNull(this.decide(SERVER, false, ALICE));
    }

    @Test
    void theAccountsProxy() {
        this.store.setAccountProxy(ALICE, this.home.id());
        ProxyRoute route = this.decide(SERVER, false, ALICE);
        assertNotNull(route);
        assertEquals(this.home.id(), route.entry().id());
        assertEquals(ProxyRoute.Source.ACCOUNT, route.source());
        assertNull(this.decide(SERVER, false, BOB), "another account has none");
        assertNull(this.decide(SERVER, false, null), "an unknown account has none");
    }

    @Test
    void theServersProxyBeatsTheAccounts() {
        this.store.setAccountProxy(ALICE, this.home.id());
        this.store.setServerChoice(SERVER, new ProxyStore.UseProxy(this.work.id()));
        ProxyRoute route = this.decide(SERVER, false, ALICE);
        assertEquals(this.work.id(), route.entry().id());
        assertEquals(ProxyRoute.Source.SERVER, route.source());
        assertEquals("s3cret", route.password());
        assertEquals(this.work.id(), this.decide(SERVER, false, BOB).entry().id(), "for every account");
    }

    @Test
    void noProxyOnTheServerBeatsTheAccounts() {
        this.store.setAccountProxy(ALICE, this.home.id());
        this.store.setServerChoice(SERVER, ProxyStore.NO_PROXY);
        assertNull(this.decide(SERVER, false, ALICE));
        assertNotNull(this.decide("other.example.net", false, ALICE), "only on that server");
    }

    @Test
    void followAccountIsTheDefaultAndCanBeSetBack() {
        this.store.setAccountProxy(ALICE, this.home.id());
        this.store.setServerChoice(SERVER, ProxyStore.NO_PROXY);
        this.store.setServerChoice(SERVER, ProxyStore.FOLLOW_ACCOUNT);
        assertSame(ProxyStore.FOLLOW_ACCOUNT, this.store.serverChoice(SERVER));
        assertEquals(this.home.id(), this.decide(SERVER, false, ALICE).entry().id());
    }

    @Test
    void lanIgnoresTheAccountButNotTheServer() {
        this.store.setAccountProxy(ALICE, this.home.id());
        assertNull(this.decide("192.168.1.20:51234", true, ALICE));
        this.store.setServerChoice("192.168.1.20:51234", new ProxyStore.UseProxy(this.work.id()));
        assertEquals(this.work.id(), this.decide("192.168.1.20:51234", true, ALICE).entry().id());
    }

    @Test
    void serverAddressesMatchAsTheSameServer() {
        this.store.setServerChoice("MC.Example.NET", new ProxyStore.UseProxy(this.home.id()));
        assertEquals(this.home.id(), this.decide("mc.example.net:25565", false, ALICE).entry().id());
        assertNull(this.decide("mc.example.net:25566", false, ALICE), "another port is another server");
        assertEquals("[::1]:25565".replace("[", "").replace("]", ""), ProxyStore.serverKey("[::1]"));
    }

    @Test
    void editingAnAddressMovesItsChoice() {
        this.store.setServerChoice("old.example.net", ProxyStore.NO_PROXY);
        this.store.moveServer("old.example.net", "new.example.net:25570");
        assertSame(ProxyStore.FOLLOW_ACCOUNT, this.store.serverChoice("old.example.net"));
        assertSame(ProxyStore.NO_PROXY, this.store.serverChoice("new.example.net:25570"));
    }

    // ---- broken choices fail closed --------------------------------------------------------------------------

    @Test
    void aDeletedProxyFailsInsteadOfGoingDirect() {
        this.store.setServerChoice(SERVER, new ProxyStore.UseProxy("deadbeef"));
        ProxyRoute route = this.decide(SERVER, false, ALICE);
        assertNotNull(route, "not direct");
        assertNotNull(route.failure());
        assertEquals(ProxyFailure.MISSING, route.failure().failure());
    }

    @Test
    void aMissingPasswordFailsInsteadOfGoingDirect() {
        this.store.secrets().delete(ProxyStore.vaultTarget(this.work.id()));
        this.store.setAccountProxy(ALICE, this.work.id());
        ProxyRoute route = this.decide(SERVER, false, ALICE);
        assertNotNull(route);
        assertEquals(ProxyFailure.NO_PASSWORD, route.failure().failure());
        assertTrue(route.failure().getMessage().contains("The password isn't on this PC"), route.failure().getMessage());
    }

    @Test
    void socks4NeedsNoPassword() {
        ProxyEntry s4 = this.store.save(new ProxyEntry("", "Old SOCKS4", ProxyType.SOCKS4, "127.0.0.1", 1080, "player", true, null), "ignored");
        assertNull(this.store.password(s4.id()), "SOCKS4 keeps no password");
        this.store.setAccountProxy(ALICE, s4.id());
        ProxyRoute route = this.decide(SERVER, false, ALICE);
        assertNull(route.failure());
        assertEquals("", route.password());
    }

    @Test
    void deletingAProxyClearsItsChoices() {
        this.store.setAccountProxy(ALICE, this.work.id());
        this.store.setServerChoice(SERVER, new ProxyStore.UseProxy(this.work.id()));
        this.store.remove(this.work.id());
        assertSame(ProxyStore.FOLLOW_ACCOUNT, this.store.serverChoice(SERVER));
        assertNull(this.store.accountProxy(ALICE));
        assertNull(this.decide(SERVER, false, ALICE));
        assertNull(this.store.secrets().read(ProxyStore.vaultTarget(this.work.id())), "and its password");
    }

    @Test
    void theRouteNeverPrintsThePassword() {
        this.store.setAccountProxy(ALICE, this.work.id());
        assertTrue(!this.decide(SERVER, false, ALICE).toString().contains("s3cret"));
    }

    @Test
    void pickNamesTheProxyWithoutItsPassword() {
        this.store.setAccountProxy(ALICE, this.work.id());
        assertEquals(new ProxyRoutes.Pick(this.work.id(), ProxyRoute.Source.ACCOUNT), ProxyRoutes.pick(this.store, SERVER, false, ALICE));
        this.store.setServerChoice(SERVER, new ProxyStore.UseProxy(this.home.id()));
        assertEquals(new ProxyRoutes.Pick(this.home.id(), ProxyRoute.Source.SERVER), ProxyRoutes.pick(this.store, SERVER, false, ALICE));
        this.store.setServerChoice(SERVER, ProxyStore.NO_PROXY);
        assertNull(ProxyRoutes.pick(this.store, SERVER, false, ALICE));
    }

    @Test
    void noAddonsAsksOnlyWhenJelloWouldUseAProxy() {
        ProxyRoutes.Pick pick = new ProxyRoutes.Pick(this.home.id(), ProxyRoute.Source.ACCOUNT);
        assertTrue(ProxyNoAddonsWarning.warns(ClientMode.NOADDONS, pick, false));
        assertFalse(ProxyNoAddonsWarning.warns(ClientMode.NOADDONS, pick, true), "after Join directly");
        assertFalse(ProxyNoAddonsWarning.warns(ClientMode.NOADDONS, null, false), "no proxy in Jello either");
        assertFalse(ProxyNoAddonsWarning.warns(ClientMode.JELLO, pick, false), "Jello uses the proxy");
        assertFalse(ProxyNoAddonsWarning.warns(ClientMode.LEGIT, pick, false));
        assertFalse(ProxyNoAddonsWarning.warns(null, pick, false));
    }
}
