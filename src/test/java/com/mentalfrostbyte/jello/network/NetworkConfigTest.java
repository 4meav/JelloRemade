package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.network.NetworkConfig.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NetworkConfigTest {
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-000000000012");
    private static final String HOME = "https://orbit.mybox.net";

    @TempDir
    Path dir;

    @BeforeEach
    void noOverride() {
        System.clearProperty("jello.network.url");
        assumeTrue(System.getenv("JELLO_NETWORK_URL") == null, "JELLO_NETWORK_URL overrides the file");
    }

    private NetworkConfig config(String json) throws IOException {
        Path file = this.dir.resolve("network.json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        NetworkConfig config = new NetworkConfig(file);
        config.refresh();
        return config;
    }

    private JsonObject saved() throws IOException {
        return JsonParser.parseString(Files.readString(this.dir.resolve("network.json"))).getAsJsonObject();
    }

    // ------------------------------------------------------------------------------------------------ the address rule

    @Test
    void secure() {
        assertEquals(Kind.SECURE, NetworkConfig.kind("https://orbit.mybox.net"));
        assertEquals(Kind.SECURE, NetworkConfig.kind("https://203.0.113.7:8443"));
        assertEquals(Kind.SECURE, NetworkConfig.kind("HTTPS://Orbit.Example.org/api"));
    }

    @Test
    void thisPc() {
        assertEquals(Kind.THIS_PC, NetworkConfig.kind("http://127.0.0.1:8787"));
        assertEquals(Kind.THIS_PC, NetworkConfig.kind("http://localhost:8787"));
        assertEquals(Kind.THIS_PC, NetworkConfig.kind("http://[::1]:8787"));
    }

    @Test
    void homeNetwork() {
        for (String ok : new String[]{"http://10.0.0.5:8787", "http://172.16.0.1", "http://172.31.255.254:80",
                "http://192.168.1.20:8787", "http://100.64.0.1", "http://100.127.3.4:8787"}) {
            assertEquals(Kind.UNENCRYPTED, NetworkConfig.kind(ok), ok);
        }
    }

    @Test
    void refused() {
        for (String bad : new String[]{
                "http://orbit.mybox.net",          // http to a host name
                "http://203.0.113.7:8787",         // http to a public IP
                "http://8.8.8.8",
                "http://172.32.0.1",               // just past 172.16/12
                "http://172.15.0.1",
                "http://100.128.0.1",              // just past 100.64/10
                "http://100.63.0.1",
                "https://me@orbit.mybox.net",      // user info
                "http://user:pass@127.0.0.1:8787",
                "http://010.0.0.1",                // not plain numbers
                "http://192.168.1",
                "http://127.0.0.2",
                "ftp://127.0.0.1",
                "orbit.mybox.net",
                "https://",
                "http://exa mple"}) {
            assertEquals(Kind.REFUSED, NetworkConfig.kind(bad), bad);
        }
    }

    @Test
    void cleaned() {
        assertEquals("https://orbit.mybox.net", NetworkConfig.clean("  https://orbit.mybox.net//  "));
        assertEquals("", NetworkConfig.clean(null));
        assertEquals(Kind.NONE, NetworkConfig.kind(""));
    }

    // ------------------------------------------------------------------------------------------------ the server in use

    @Test
    void noServerByDefault() throws IOException {
        NetworkConfig config = config("{\"version\":1}");
        assertEquals(Kind.NONE, config.current().kind());
        assertNull(config.server());
    }

    @Test
    void namedServer() throws IOException {
        NetworkConfig config = config("{\"version\":1,\"server\":\"https://orbit.mybox.net/\",\"servers\":["
                + "{\"name\":\"Home server\",\"url\":\"https://orbit.mybox.net\"}]}");
        NetworkConfig.Server server = config.current();
        assertEquals(HOME, server.origin());
        assertEquals(Kind.SECURE, server.kind());
        assertEquals("Home server", server.name());
        assertEquals("orbit.mybox.net", server.host());
        assertEquals(HOME, config.server());
    }

    @Test
    void unnamedServer() throws IOException {
        assertEquals("This PC", config("{\"server\":\"http://127.0.0.1:8787\"}").current().name());
        NetworkConfig.Server lan = config("{\"server\":\"http://192.168.1.20:8787\"}").current();
        assertEquals("192.168.1.20:8787", lan.name());
        assertEquals(Kind.UNENCRYPTED, lan.kind());
    }

    @Test
    void refusedServer() throws IOException {
        NetworkConfig config = config("{\"server\":\"http://orbit.mybox.net\"}");
        assertEquals(Kind.REFUSED, config.current().kind());
        assertFalse(config.current().usable());
        assertNull(config.server());
        assertFalse(config.join(ME, "Capture", NetworkConfig.Account.NOT_JOINED));
    }

    @Test
    void propertyWins() throws IOException {
        NetworkConfig config = config("{\"server\":\"https://orbit.mybox.net\"}");
        System.setProperty("jello.network.url", "http://localhost:9000/");
        try {
            assertEquals("http://localhost:9000", config.server());
        } finally {
            System.clearProperty("jello.network.url");
        }
    }

    // ------------------------------------------------------------------------------------------------ joined, per server

    @Test
    void legacyJoinCountsOnlyOnThisPc() throws IOException {
        String account = "\"accounts\":{\"" + ME + "\":{\"name\":\"Capture\",\"joined\":true,\"joinedAt\":5}}";
        assertTrue(config("{\"server\":\"http://127.0.0.1:8787\"," + account + "}").account(ME).joined());
        assertFalse(config("{\"server\":\"https://orbit.mybox.net\"," + account + "}").account(ME).joined());
        assertFalse(config("{" + account + "}").account(ME).joined());
    }

    @Test
    void joinedOnWins() throws IOException {
        String json = "{\"server\":\"http://127.0.0.1:8787\",\"accounts\":{\"" + ME + "\":{\"joined\":true,"
                + "\"joinedOn\":{\"https://orbit.mybox.net\":7}}}}";
        assertFalse(config(json).account(ME).joined());
        assertTrue(config(json.replace("http://127.0.0.1:8787", HOME)).account(ME).joined());
    }

    @Test
    void joinAndLeave() throws IOException {
        NetworkConfig config = config("{\"version\":1,\"server\":\"https://orbit.mybox.net\",\"extra\":\"kept\","
                + "\"accounts\":{\"" + ME + "\":{\"joined\":true,\"joinedAt\":5,\"privacy\":{\"appearOffline\":true}}}}");
        assertFalse(config.account(ME).joined());
        NetworkConfig.Account choices = new NetworkConfig.Account(true, true, true, false, true, false);
        assertTrue(config.join(ME, "Capture", choices));
        JsonObject account = saved().getAsJsonObject("accounts").getAsJsonObject(ME.toString());
        JsonObject on = account.getAsJsonObject("joinedOn");
        assertTrue(on.has(HOME));
        assertEquals(5L, on.get("http://127.0.0.1:8787").getAsLong()); // beta 1's join carried over
        assertTrue(account.get("joined").getAsBoolean()); // legacy keys are left as they were
        assertEquals("kept", saved().get("extra").getAsString());
        assertTrue(config.account(ME).joined());

        long at = on.get(HOME).getAsLong();
        assertTrue(config.join(ME, "Capture", choices));
        assertEquals(at, saved().getAsJsonObject("accounts").getAsJsonObject(ME.toString()).getAsJsonObject("joinedOn")
                .get(HOME).getAsLong());

        assertTrue(config.leave(ME));
        JsonObject left = saved().getAsJsonObject("accounts").getAsJsonObject(ME.toString());
        assertFalse(left.getAsJsonObject("joinedOn").has(HOME));
        assertTrue(left.getAsJsonObject("joinedOn").has("http://127.0.0.1:8787"));
        assertTrue(left.getAsJsonObject("privacy").get("appearOffline").getAsBoolean());
        assertFalse(config.account(ME).joined());
    }

    @Test
    void leaveStopsTheLegacyFlag() throws IOException {
        NetworkConfig config = config("{\"server\":\"http://127.0.0.1:8787\",\"accounts\":{\"" + ME
                + "\":{\"joined\":true}}}");
        assertTrue(config.account(ME).joined());
        assertTrue(config.leave(ME));
        assertEquals(0, saved().getAsJsonObject("accounts").getAsJsonObject(ME.toString()).getAsJsonObject("joinedOn")
                .size());
        assertFalse(config.account(ME).joined());
    }

    @Test
    void joinWritesNoLegacyKeys() throws IOException {
        NetworkConfig config = config("{\"server\":\"https://orbit.mybox.net\"}");
        assertTrue(config.join(ME, "Capture", NetworkConfig.Account.NOT_JOINED));
        JsonObject account = saved().getAsJsonObject("accounts").getAsJsonObject(ME.toString());
        assertFalse(account.has("joined"));
        assertFalse(account.has("joinedAt"));
        assertTrue(account.getAsJsonObject("joinedOn").has(HOME));
    }
}
