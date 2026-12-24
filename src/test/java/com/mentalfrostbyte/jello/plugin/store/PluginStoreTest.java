package com.mentalfrostbyte.jello.plugin.store;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.data.JelloData;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Getting, updating and removing plugins, with a local http server, a mods folder of our own and a stand-in for the game. */
class PluginStoreTest {
    private static final String ID = "my-plugin";

    @TempDir
    Path dir;
    private Path mods;
    private HttpServer server;
    private final Map<String, byte[]> served = new HashMap<>();
    private int requests;
    private final Fake game = new Fake();
    private PluginStore store;

    /** The game: which jars it has open is up to the test. */
    private final class Fake implements StoreHost {
        String minecraft = "26.4.1";
        String jello = "6.0.0-beta.6";
        boolean legit;
        boolean offline;
        byte @Nullable [] catalogue;
        byte @Nullable [] online;
        final Set<Path> open = new HashSet<>();
        final Map<String, String> loaded = new HashMap<>();

        @Override
        public Path modsFolder() {
            return PluginStoreTest.this.mods;
        }

        @Override
        public String minecraft() {
            return this.minecraft;
        }

        @Override
        public String jello() {
            return this.jello;
        }

        @Override
        public boolean legit() {
            return this.legit;
        }

        @Override
        public @Nullable String loadedVersion(String id) {
            return this.loaded.get(id);
        }

        @Override
        public boolean isLoaded(Path jar) {
            return this.open.contains(jar);
        }

        @Override
        public byte @Nullable [] catalogue() {
            return this.catalogue;
        }

        @Override
        public void refresh(Runnable done) {
            this.offline = this.online == null;
            if (this.online != null) {
                this.catalogue = this.online;
            }
            done.run();
        }

        @Override
        public boolean offline() {
            return this.offline;
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        this.mods = this.dir.resolve("shared mods \u00e9\u0416");
        Files.createDirectories(this.mods);
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.server.createContext("/", exchange -> {
            this.requests++;
            byte[] bytes = this.served.get(exchange.getRequestURI().getPath());
            exchange.sendResponseHeaders(bytes == null ? 404 : 200, bytes == null ? -1 : 0);
            if (bytes != null) {
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        this.server.start();
        this.newGame();
    }

    @AfterEach
    void tearDown() {
        this.server.stop(0);
        JelloData.useForTests(null, null, null, null);
    }

    /** A new start of the game: it opens the jars that are in the folder. */
    private void newGame() throws IOException {
        this.game.open.clear();
        this.game.loaded.clear();
        for (String name : this.names()) {
            if (name.endsWith(".jar") && !name.startsWith(".")) {
                this.game.open.add(this.mods.resolve(name));
                StoreFolder.Metadata says = StoreFolder.metadata(Files.readAllBytes(this.mods.resolve(name)));
                if (says != null) {
                    this.game.loaded.put(says.id(), says.version());
                }
            }
        }
        // The real addresses are https; the list keeps those, and the test's fetcher asks the local server instead.
        StoreFetcher http = new StoreFetcher.Http("http");
        String local = "http://127.0.0.1:" + this.server.getAddress().getPort();
        this.store = new PluginStore(this.game, (url, size, progress) -> http.get(local + url.substring(url.lastIndexOf('/')), size, progress));
    }

    static byte[] jar(String id, String version, boolean plugin) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("a.txt"));
            zip.write("before it".getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("fabric.mod.json"));
            zip.write(("{\"schemaVersion\":1,\"id\":\"" + id + "\",\"version\":\"" + version + "\"" + (plugin ? ",\"entrypoints\":{\"jello\":[\"a.B\"]}" : "") + "}")
                    .getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    /** Lists {@code version} of the plugin, with its real size and hash, and serves its jar. */
    private JsonObject list(String version, byte[] jar) {
        String file = ID + "-" + version + ".jar";
        JsonObject entry = StoreCatalogueTest.entry();
        entry.addProperty("version", version);
        entry.addProperty("file", file);
        entry.addProperty("url", "https://github.com/me/my-plugin/releases/download/v1/" + file);
        entry.addProperty("sha256", StoreSwap.sha256(jar));
        entry.addProperty("size", jar.length);
        this.served.put("/" + file, jar);
        return entry;
    }

    private void publish(JsonObject... entries) {
        JsonObject root = new JsonObject();
        root.addProperty("schema", "jello-plugins/1");
        com.google.gson.JsonArray plugins = new com.google.gson.JsonArray();
        for (JsonObject entry : entries) {
            plugins.add(entry);
        }
        root.add("plugins", plugins);
        this.game.catalogue = root.toString().getBytes(StandardCharsets.UTF_8);
    }

    private byte[] publish(String version) {
        byte[] jar = jar(ID, version, true);
        this.publish(this.list(version, jar));
        return jar;
    }

    private PluginStore.Result install() {
        return this.store.install(ID).join();
    }

    private StoreEntry row() {
        this.store.reload();
        this.store.install("nothing").join(); // the worker has caught up
        return this.store.view().plugin(ID);
    }

    private List<String> names() throws IOException {
        try (Stream<Path> files = Files.list(this.mods)) {
            return files.map(f -> f.getFileName().toString()).sorted().toList();
        }
    }

    private void assertNoJar() throws IOException {
        assertTrue(this.names().stream().allMatch(n -> n.equals(StoreFolder.RECORD)), () -> "left behind: " + this.store.view());
    }

    // ---- install

    @Test
    void installPutsTheCheckedJarInTheFolderAndWaitsForARestart() throws Exception {
        byte[] jar = this.publish("1.0.0");
        assertEquals(StoreEntry.State.AVAILABLE, this.row().state());
        assertEquals(0, this.requests, "nothing is fetched before the click");

        PluginStore.Result result = this.install();
        assertTrue(result.ok(), result.message());
        assertArrayEquals(jar, Files.readAllBytes(this.mods.resolve("my-plugin-1.0.0.jar")));
        assertEquals(List.of(StoreFolder.RECORD, "my-plugin-1.0.0.jar"), this.names());
        assertEquals(StoreEntry.State.WAITING_FOR_RESTART, this.row().state());
        assertEquals(StoreEntry.Waiting.START, this.row().waiting());
        assertTrue(this.store.view().restartNeeded());

        this.newGame();
        assertEquals(StoreEntry.State.INSTALLED, this.row().state());
        assertEquals("1.0.0", this.row().installed());
        assertFalse(this.install().ok(), "already there");
        assertEquals(StoreEntry.State.INSTALLED, this.row().state(), "asking twice is not a failure");
    }

    @Test
    void aWrongHashIsNotUsed() throws Exception {
        byte[] jar = this.publish("1.0.0");
        byte[] other = jar.clone();
        other[other.length - 1] ^= 1;
        this.served.put("/my-plugin-1.0.0.jar", other);
        assertFalse(this.install().ok());
        assertNoJar();
        assertEquals(StoreEntry.State.FAILED, this.row().state());
        assertTrue(this.row().canInstall(), "try again");

        this.served.put("/my-plugin-1.0.0.jar", jar);
        assertTrue(this.install().ok());
        assertEquals(StoreEntry.State.WAITING_FOR_RESTART, this.row().state());
    }

    @Test
    void aWrongSizeIsNotUsed() throws Exception {
        byte[] jar = this.publish("1.0.0");
        this.served.put("/my-plugin-1.0.0.jar", java.util.Arrays.copyOf(jar, jar.length - 1));
        assertFalse(this.install().ok());
        this.served.put("/my-plugin-1.0.0.jar", java.util.Arrays.copyOf(jar, jar.length + 5_000_000));
        assertFalse(this.install().ok());
        assertNoJar();
    }

    @Test
    void aMissingFileIsAFailure() throws Exception {
        this.publish("1.0.0");
        this.served.clear();
        assertFalse(this.install().ok());
        assertEquals(StoreEntry.State.FAILED, this.row().state());
        assertNoJar();
    }

    @Test
    void aJarThatIsNotThePluginIsNotUsed() throws Exception {
        for (byte[] jar : List.of(jar("someone-else", "1.0.0", true), jar(ID, "0.9.0", true), jar(ID, "1.0.0", false), "not a jar".getBytes(StandardCharsets.UTF_8))) {
            this.publish(this.list("1.0.0", jar));
            assertFalse(this.install().ok());
            assertNoJar();
        }
    }

    @Test
    void nothingOutsideTheListIsInstalled() throws Exception {
        this.publish("1.0.0");
        for (String id : List.of("other", "../my-plugin", "https://github.com/me/x/releases/download/v1/x.jar", "")) {
            assertFalse(this.store.install(id).join().ok(), id);
        }
        assertEquals(0, this.requests);
        assertNoJar();
    }

    @Test
    void theRealFetcherTakesOnlyHttps() {
        this.served.put("/x.jar", new byte[4]);
        String url = "http://127.0.0.1:" + this.server.getAddress().getPort() + "/x.jar";
        assertThrows(IOException.class, () -> StoreFetcher.HTTPS.get(url, 4, f -> {
        }));
        assertEquals(0, this.requests);
    }

    // ---- on its way

    /** A download that stops halfway until it is interrupted or let go. */
    private CountDownLatch slow(byte[] jar, CountDownLatch halfway) {
        CountDownLatch go = new CountDownLatch(1);
        this.store = new PluginStore(this.game, (url, size, progress) -> {
            progress.accept(0.5F);
            halfway.countDown();
            try {
                go.await();
            } catch (InterruptedException e) {
                throw new IOException("interrupted", e);
            }
            return jar;
        });
        return go;
    }

    @Test
    void aDownloadShowsHowFarItIsAndIsAskedForOnce() throws Exception {
        CountDownLatch halfway = new CountDownLatch(1);
        CountDownLatch go = this.slow(this.publish("1.0.0"), halfway);
        this.row();
        CompletableFuture<PluginStore.Result> first = this.store.install(ID);
        assertEquals(StoreEntry.State.DOWNLOADING, this.store.view().plugin(ID).state(), "at once, before the worker gets to it");
        assertTrue(this.store.busy(ID));
        assertTrue(halfway.await(10, TimeUnit.SECONDS));
        assertEquals(0.5F, this.store.view().plugin(ID).progress());
        assertFalse(this.install().ok(), "already on its way");
        assertEquals(StoreEntry.State.DOWNLOADING, this.store.view().plugin(ID).state());

        go.countDown();
        assertTrue(first.get(10, TimeUnit.SECONDS).ok());
        assertFalse(this.store.busy(ID));
        assertEquals(StoreEntry.State.WAITING_FOR_RESTART, this.store.view().plugin(ID).state());
        assertFalse(this.store.cancel(ID), "too late");
    }

    @Test
    void aCancelledDownloadLeavesNothingAndIsNotAFailure() throws Exception {
        CountDownLatch halfway = new CountDownLatch(1);
        CountDownLatch go = this.slow(this.publish("1.0.0"), halfway);
        this.row();
        assertFalse(this.store.cancel(ID), "nothing to stop");
        CompletableFuture<PluginStore.Result> answer = this.store.install(ID);
        assertTrue(halfway.await(10, TimeUnit.SECONDS));
        assertTrue(this.store.cancel(ID));
        assertFalse(answer.get(10, TimeUnit.SECONDS).ok());
        assertEquals(StoreEntry.State.AVAILABLE, this.row().state());
        assertEquals("", this.row().message());
        assertNoJar();

        go.countDown();
        assertTrue(this.install().ok(), "and again, whole");
    }

    @Test
    void aDownloadCanBeCancelledBeforeItsTurn() throws Exception {
        CountDownLatch halfway = new CountDownLatch(1);
        byte[] jar = jar(ID, "1.0.0", true);
        JsonObject other = this.list("1.0.0", jar);
        other.addProperty("id", "other");
        this.publish(other, this.list("1.0.0", jar));
        CountDownLatch go = this.slow(jar, halfway);
        this.row();
        CompletableFuture<PluginStore.Result> first = this.store.install("other");
        assertTrue(halfway.await(10, TimeUnit.SECONDS));
        CompletableFuture<PluginStore.Result> second = this.store.install(ID);
        assertTrue(this.store.cancel(ID));
        go.countDown();
        assertFalse(first.get(10, TimeUnit.SECONDS).ok(), "that jar is another plugin");
        assertFalse(second.get(10, TimeUnit.SECONDS).ok());
        assertEquals(StoreEntry.State.AVAILABLE, this.row().state());
        assertNoJar();
    }

    @Test
    void theSwitchSaysWhatItCanDo() {
        StorePower off = StorePower.of(LoadedPlugin.State.OFF, true, false, false, false, null);
        assertEquals(StorePower.State.OFF, off.state());
        assertTrue(off.canTurn() && !off.on());
        StorePower waits = StorePower.of(LoadedPlugin.State.RESTART_PENDING, true, true, false, false, null);
        assertEquals(StorePower.State.RESTART, waits.state());
        assertTrue(waits.on());
        StorePower legit = StorePower.of(LoadedPlugin.State.NOT_IN_MODE, true, true, false, true, null);
        assertTrue(legit.canTurn() && !legit.on(), "Jello Legit asks for its own yes");
        assertFalse(StorePower.of(LoadedPlugin.State.NOT_IN_MODE, false, true, true, true, null).canTurn());
        assertEquals("Too old.", StorePower.of(LoadedPlugin.State.INCOMPATIBLE, true, true, true, false, "Too old.").why());
    }

    // ---- other people's jars

    @Test
    void aJarThePlayerPutThereStays() throws Exception {
        this.publish("1.0.0");
        byte[] own = jar(ID, "0.5.0", true);
        Files.write(this.mods.resolve("mine.jar"), own);
        assertEquals(StoreEntry.State.INSTALLED, this.row().state());
        assertEquals("0.5.0", this.row().installed());
        assertFalse(this.row().canUpdate() || this.row().canRemove() || this.row().canInstall());
        assertFalse(this.install().ok());
        assertFalse(this.store.update(ID).join().ok());
        assertFalse(this.store.remove(ID).join().ok());
        assertArrayEquals(own, Files.readAllBytes(this.mods.resolve("mine.jar")));
    }

    @Test
    void aFileWithTheSameNameIsNotOverwritten() throws Exception {
        this.publish("1.0.0");
        for (String name : List.of("my-plugin-1.0.0.jar", "my-plugin-1.0.0.jar.disabled")) {
            Path taken = this.mods.resolve(name);
            Files.writeString(taken, "something else");
            assertFalse(this.install().ok());
            assertEquals("something else", Files.readString(taken));
            assertEquals(List.of(name), this.names());
            Files.delete(taken);
        }
    }

    @Test
    void aJarTheLauncherPutThereIsTheLaunchers() throws Exception {
        byte[] jar = this.publish("1.0.0");
        // Also when the store had put the same file there before the player turned it on in the launcher.
        assertTrue(this.install().ok());
        Files.writeString(this.mods.resolve(".jello-client.json"), "{\"files\":[\"jello.jar\",\"my-plugin-1.0.0.jar\"],\"version\":\"6.0.0\"}");
        this.newGame();
        assertEquals(StoreEntry.State.INSTALLED, this.row().state());
        assertFalse(this.row().canRemove());
        assertFalse(this.store.remove(ID).join().ok());
        assertArrayEquals(jar, Files.readAllBytes(this.mods.resolve("my-plugin-1.0.0.jar")));
    }

    @Test
    void aJarThePlayerChangedIsNoLongerTheStores() throws Exception {
        this.publish("1.0.0");
        assertTrue(this.install().ok());
        byte[] own = jar(ID, "1.0.0-mine", true);
        Files.write(this.mods.resolve("my-plugin-1.0.0.jar"), own);
        assertFalse(this.store.remove(ID).join().ok());
        assertArrayEquals(own, Files.readAllBytes(this.mods.resolve("my-plugin-1.0.0.jar")));
    }

    // ---- update and remove

    /** What the helper does once the game is gone. */
    private void gameCloses() throws Exception {
        this.game.open.clear();
        Process game = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-version").start();
        game.waitFor();
        Process helper = new StoreFolder(this.mods, p -> true).finishAfter(game.pid());
        if (helper != null) {
            assertTrue(helper.waitFor(60, TimeUnit.SECONDS));
            assertEquals(0, helper.exitValue());
        }
    }

    @Test
    void anUpdateIsMadeWhenTheGameHasClosed() throws Exception {
        this.publish("1.0.0");
        assertTrue(this.install().ok());
        this.newGame();
        assertFalse(this.row().canUpdate());
        assertFalse(this.store.update(ID).join().ok(), "it is the newest");

        byte[] next = this.publish("1.1.0");
        assertEquals(StoreEntry.State.UPDATE_READY, this.row().state());
        PluginStore.Result result = this.store.update(ID).join();
        assertTrue(result.ok(), result.message());
        assertEquals(StoreEntry.State.WAITING_FOR_RESTART, this.row().state());
        assertEquals(StoreEntry.Waiting.UPDATE, this.row().waiting());
        assertEquals("1.0.0", this.row().installed());
        assertTrue(Files.exists(this.mods.resolve("my-plugin-1.0.0.jar")), "the game has it open");
        assertFalse(Files.exists(this.mods.resolve("my-plugin-1.1.0.jar")), "Fabric must not find two");

        this.gameCloses();
        assertArrayEquals(next, Files.readAllBytes(this.mods.resolve("my-plugin-1.1.0.jar")));
        this.newGame();
        assertEquals(StoreEntry.State.INSTALLED, this.row().state());
        assertEquals("1.1.0", this.row().installed());
        assertEquals(List.of(StoreFolder.RECORD, "my-plugin-1.1.0.jar"), this.names());
    }

    @Test
    void anUpdateMayKeepTheFileName() throws Exception {
        JsonObject one = this.list("1.0.0", jar(ID, "1.0.0", true));
        one.addProperty("file", "my-plugin.jar");
        this.publish(one);
        assertTrue(this.install().ok());
        this.newGame();
        JsonObject two = this.list("1.1.0", jar(ID, "1.1.0", true));
        two.addProperty("file", "my-plugin.jar");
        this.publish(two);
        assertTrue(this.store.update(ID).join().ok());
        this.gameCloses();
        this.newGame();
        assertEquals("1.1.0", this.row().installed());
        assertEquals(StoreEntry.State.INSTALLED, this.row().state());
        assertEquals(List.of(StoreFolder.RECORD, "my-plugin.jar"), this.names());
        assertTrue(this.row().canRemove());
    }

    @Test
    void aRemovalIsMadeWhenTheGameHasClosedAndCanBeTakenBack() throws Exception {
        this.publish("1.0.0");
        assertTrue(this.install().ok());
        this.newGame();
        assertTrue(this.store.remove(ID).join().ok());
        assertEquals(StoreEntry.Waiting.REMOVE, this.row().waiting());
        assertTrue(Files.exists(this.mods.resolve("my-plugin-1.0.0.jar")));
        assertTrue(this.row().canInstall(), "keep it");
        assertTrue(this.install().ok());
        assertEquals(StoreEntry.State.INSTALLED, this.row().state());

        assertTrue(this.store.remove(ID).join().ok());
        this.gameCloses();
        this.newGame();
        assertEquals(StoreEntry.State.AVAILABLE, this.row().state());
        assertNoJar();
    }

    @Test
    void aPluginTheGameHasNotOpenedGoesAtOnce() throws Exception {
        this.publish("1.0.0");
        assertTrue(this.install().ok());
        assertTrue(this.store.remove(ID).join().ok());
        assertEquals(StoreEntry.State.AVAILABLE, this.row().state());
        assertNoJar();
        assertFalse(this.store.remove(ID).join().ok(), "gone already");
    }

    @Test
    void aChangeNobodyMadeWaitsOn() throws Exception {
        this.publish("1.0.0");
        assertTrue(this.install().ok());
        this.newGame();
        assertTrue(this.store.remove(ID).join().ok());
        // The computer was switched off: the next start has the jar open again.
        this.newGame();
        assertEquals(StoreEntry.Waiting.REMOVE, this.row().waiting());
        this.gameCloses();
        assertNoJar();
    }

    @Test
    void thePlayersFileOfTheNewNameStopsAnUpdate() throws Exception {
        this.publish("1.0.0");
        assertTrue(this.install().ok());
        this.newGame();
        this.publish("1.1.0");
        assertTrue(this.store.update(ID).join().ok());
        Files.writeString(this.mods.resolve("my-plugin-1.1.0.jar"), "mine");
        String[] change = new StoreFolder(this.mods, p -> true).look().pending(ID).change();
        assertFalse(StoreSwap.apply(this.mods, change));
        assertEquals("mine", Files.readString(this.mods.resolve("my-plugin-1.1.0.jar")));
        assertTrue(Files.exists(this.mods.resolve("my-plugin-1.0.0.jar")), "the old version is back in place");
    }

    /** The real thing: another process has the jar open as Fabric does, and the helper waits for it. */
    @Test
    void theHelperWaitsForAGameThatHoldsTheJar() throws Exception {
        this.publish("1.0.0");
        assertTrue(this.install().ok());
        this.newGame();
        byte[] next = this.publish("1.1.0");
        assertTrue(this.store.update(ID).join().ok());

        Path jar = this.mods.resolve("my-plugin-1.0.0.jar");
        Path classes = Path.of(JarHolder.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        // The folder's name has letters the system's code page may not have, so it goes in as the working folder.
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp", classes.toString(),
                JarHolder.class.getName(), jar.getFileName().toString()).directory(this.mods.toFile());
        Process holder = builder.redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try {
            assertEquals("open", holder.inputReader().readLine());
            if (System.getProperty("os.name").startsWith("Windows")) {
                assertThrows(IOException.class, () -> Files.delete(jar), "Windows keeps an open jar");
            }
            Process helper = new StoreFolder(this.mods, p -> true).finishAfter(holder.pid());
            assertNotNull(helper);
            assertFalse(helper.waitFor(2, TimeUnit.SECONDS), "it waits for the game");
            assertTrue(Files.exists(jar));
            holder.getOutputStream().close();
            assertTrue(helper.waitFor(60, TimeUnit.SECONDS));
            assertEquals(0, helper.exitValue());
        } finally {
            holder.destroy();
        }
        assertFalse(Files.exists(jar));
        assertArrayEquals(next, Files.readAllBytes(this.mods.resolve("my-plugin-1.1.0.jar")));
    }

    @Test
    void aChangeOutsideTheFolderIsRefused() throws Exception {
        Path outside = this.dir.resolve("outside.jar");
        Files.writeString(outside, "x");
        String hash = StoreSwap.sha256(outside);
        for (String name : List.of("../outside.jar", "..\\outside.jar", outside.toString(), ".", "..", "")) {
            StoreSwap.apply(this.mods, new String[] {StoreSwap.REMOVE, name, hash, "", "", ""});
        }
        Files.writeString(this.mods.resolve(".jello-store-x.new"), "x");
        assertFalse(StoreSwap.apply(this.mods, new String[] {StoreSwap.UPDATE, "old.jar", hash, ".jello-store-x.new", "../new.jar", hash}));
        assertTrue(Files.exists(outside));
        assertFalse(Files.exists(this.dir.resolve("new.jar")));

        // Nor does the record get to name one.
        Files.writeString(this.mods.resolve(StoreFolder.RECORD), "{\"files\":[{\"id\":\"x\",\"title\":\"X\",\"version\":\"1\",\"file\":\"../outside.jar\",\"sha256\":\"" + hash
                + "\"}],\"pending\":[{\"id\":\"x\",\"file\":\"../outside.jar\",\"sha256\":\"" + hash + "\"}]}");
        StoreFolder.Look look = new StoreFolder(this.mods, p -> false).look();
        assertTrue(look.owned().isEmpty() && look.pending().isEmpty());
        assertTrue(Files.exists(outside));
    }

    // ---- where it runs

    @Test
    void whatCannotRunHereSaysWhy() throws Exception {
        this.publish("1.0.0");
        this.game.minecraft = "26.5";
        assertEquals(StoreEntry.State.NOT_COMPATIBLE, this.row().state());
        assertTrue(this.row().message().contains("26.4.1") && this.row().message().contains("26.5"), this.row().message());
        assertFalse(this.install().ok());

        this.game.minecraft = "26.4.1";
        this.game.jello = "6.0.0-beta.4";
        assertTrue(this.row().message().contains("6.0.0-beta.5"), this.row().message());

        this.game.jello = "6.0.0-beta.6";
        JsonObject entry = this.list("1.0.0", jar(ID, "1.0.0", true));
        entry.addProperty("plugin_api", 99);
        this.publish(entry);
        assertTrue(this.row().message().contains("99"), this.row().message());

        entry.addProperty("plugin_api", 1);
        entry.addProperty("legit_safe", false);
        this.publish(entry);
        assertEquals(StoreEntry.State.AVAILABLE, this.row().state());
        this.game.legit = true;
        assertEquals(StoreEntry.State.NOT_COMPATIBLE, this.row().state());
        assertFalse(this.install().ok());
        assertEquals(0, this.requests);
        assertNoJar();
    }

    @Test
    void anUpdateThatCannotRunHereIsNotOffered() throws Exception {
        JsonObject one = this.list("1.0.0", jar(ID, "1.0.0", true));
        this.publish(one);
        assertTrue(this.install().ok());
        this.newGame();
        JsonObject two = this.list("2.0.0", jar(ID, "2.0.0", true));
        two.addProperty("jello_min", "7.0.0");
        this.publish(two);
        assertEquals(StoreEntry.State.INSTALLED, this.row().state());
        assertFalse(this.row().canUpdate());
        assertFalse(this.store.update(ID).join().ok());
    }

    @Test
    void anInstalledPluginThatLeftTheListCanBeRemoved() throws Exception {
        this.publish("1.0.0");
        assertTrue(this.install().ok());
        this.newGame();
        this.publish();
        assertEquals(StoreEntry.State.INSTALLED, this.row().state());
        assertNull(this.row().listing());
        assertEquals("My Plugin", this.row().title());
        assertTrue(this.store.remove(ID).join().ok());
    }

    // ---- the list

    @Test
    void theListComesFromTheCacheWhenOffline() throws Exception {
        assertEquals(StoreView.Source.LOADING, this.store.view().source());
        this.store.refresh();
        assertNull(this.row());
        assertEquals(StoreView.Source.NONE, this.store.view().source());
        assertFalse(this.install().ok());

        this.publish("1.0.0");
        this.store.refresh();
        assertNotNull(this.row());
        assertEquals(StoreView.Source.OFFLINE, this.store.view().source());

        this.publish("1.1.0");
        this.game.online = this.game.catalogue;
        this.store.refresh();
        assertEquals("1.1.0", this.row().listing().version());
        assertEquals(StoreView.Source.READY, this.store.view().source());

        this.game.catalogue = "broken".getBytes(StandardCharsets.UTF_8);
        assertEquals("1.1.0", this.row().listing().version(), "the last good list stays");
    }

    @Test
    void theCachedListIsCheckedAgainstTheDatasIndex() throws Exception {
        this.publish("1.0.0");
        byte[] good = this.game.catalogue;
        JelloData.Index index = JelloData.parseIndex("{\"schema\":\"jello-data/1\",\"revision\":4,\"parts\":[{\"kind\":\"plugins\",\"file\":\"plugins.r4.json\",\"sha256\":\""
                + StoreSwap.sha256(good) + "\",\"size\":" + good.length + "}]}");
        Path cache = this.dir.resolve("cache");
        Files.createDirectories(cache);
        JelloData.useForTests(cache, index, "6.0.0-beta.6", "26.4.1");
        assertNull(StoreHost.Game.cached());
        Files.write(cache.resolve("plugins.r4.json"), good);
        assertArrayEquals(good, StoreHost.Game.cached());
        byte[] changed = good.clone();
        changed[changed.length - 2] = ' ';
        Files.write(cache.resolve("plugins.r4.json"), changed);
        assertNull(StoreHost.Game.cached());
    }

    @Test
    void waitingCopiesNobodyWaitsForAreTidiedAway() throws Exception {
        Path old = Files.writeString(this.mods.resolve(".jello-store-a.jar.1.new"), "x");
        Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 7_200_000));
        Path fresh = Files.writeString(this.mods.resolve(".jello-store-b.jar.1.new"), "x");
        new StoreFolder(this.mods, p -> false).look();
        assertFalse(Files.exists(old));
        assertTrue(Files.exists(fresh));
    }

    @Test
    void withoutAWaitingChangeThereIsNoHelper() throws Exception {
        assertNull(new StoreFolder(this.mods, p -> true).finishAfter(1), "nothing waits: no helper");
        assertTrue(this.names().isEmpty());
    }
}
