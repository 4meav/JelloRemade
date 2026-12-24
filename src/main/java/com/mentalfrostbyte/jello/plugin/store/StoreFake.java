package com.mentalfrostbyte.jello.plugin.store;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.data.JelloData;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.jspecify.annotations.Nullable;

/**
 * Dev captures only ({@code ai store <state>}): the real store with a made-up list, a folder of its own in the temporary
 * files and downloads that come from memory. The plugins and their states are the ones of board r01.
 */
public final class StoreFake implements StoreHost, StoreFetcher {
    private static final String[][] CARDS = {
            // id, title, summary, kind, icon
            {"jello-seedcracker", "Seed Cracker", "Works out a world's seed as you explore", "world", "map"},
            {"example-chat", "Example: Chat tools", "Shows how a card looks", "hud", "chat"},
            {"example-bosses", "Example: Boss timers", "A card with an update", "combat", "clock"},
            {"example-camera", "Example: Camera paths", "Waiting for a restart", "world", "eye"},
            {"example-old", "Example: Old plugin", "Needs an older Jello", "combat", "shield"},
            {"example-radio", "Example: Radio", "A card that is turned off", "music", "play"}};
    private static final String TITLES = "Notes,Compass skins,Trail,A name that is too long for a card,Pets,Beacon colours,Fishing log,Map pins,Light meter,Clock";

    private static @Nullable StoreFake shown;

    private final Path mods;
    private final Set<Path> open = new HashSet<>();
    private final Map<String, String> loaded = new HashMap<>();
    private final Map<String, Boolean> power = new HashMap<>();
    private final Map<String, byte[]> served = new HashMap<>();
    private byte @Nullable [] list;
    private boolean offline;
    private boolean waiting;
    private long checkedAt = System.currentTimeMillis() - 125_000L;
    /** How far a download comes before it waits for {@link #hold} to change; 1 for all the way. */
    private volatile float hold = 1.0F;

    private StoreFake() throws IOException {
        this.mods = Path.of(System.getProperty("java.io.tmpdir"), "jello-store-fake");
        if (Files.isDirectory(this.mods)) {
            try (Stream<Path> files = Files.list(this.mods)) {
                for (Path file : files.toList()) {
                    Files.delete(file);
                }
            }
        }
        Files.createDirectories(this.mods);
    }

    /**
     * {@code board} (the board's six), {@code many} (a list that scrolls), {@code offline} (the board's, from the cache),
     * {@code empty}, {@code unreachable}, {@code loading}, {@code hold <0..1>} (downloads stop there), {@code break} (the
     * next downloads are not the checked file) or {@code real}.
     */
    public static void run(String state) throws IOException {
        String[] a = state.trim().split("\\s+");
        switch (a[0]) {
            case "real" -> {
                shown = null;
                PluginStore.use(null);
                return;
            }
            case "hold" -> {
                shown.hold = Float.parseFloat(a[1]);
                return;
            }
            case "break" -> {
                shown.served.replaceAll((url, jar) -> new byte[jar.length]);
                return;
            }
            default -> {
            }
        }

        StoreFake fake = new StoreFake();
        shown = fake;
        PluginStore store = new PluginStore(fake, fake);
        switch (a[0]) {
            case "board", "offline", "many" -> {
                int more = a[0].equals("many") ? TITLES.split(",").length : 0;
                fake.publish(false, more);
                for (String id : List.of("example-chat", "example-bosses", "example-radio", "example-camera")) {
                    if (more == 0 && id.equals("example-radio")) {
                        continue;
                    }
                    store.install(id).join();
                    if (!id.equals("example-camera")) {
                        fake.start(id);
                    }
                }
                fake.power.replace("example-radio", false);
                fake.publish(true, more);
                fake.offline = a[0].equals("offline");
            }
            case "empty" -> fake.list = "{\"schema\":\"jello-plugins/1\",\"plugins\":[]}".getBytes(StandardCharsets.UTF_8);
            case "unreachable" -> {
                fake.offline = true;
                fake.checkedAt = 0L;
            }
            case "loading" -> {
                fake.waiting = true;
                fake.checkedAt = 0L;
            }
            default -> throw new UnsupportedOperationException("ai store " + state);
        }
        store.refresh();
        store.remove("nothing").join(); // the list has been read
        PluginStore.use(store);
    }

    /** The game started with this plugin. */
    private void start(String id) throws IOException {
        try (Stream<Path> files = Files.list(this.mods)) {
            for (Path file : files.filter(f -> f.getFileName().toString().startsWith(id)).toList()) {
                this.open.add(file);
                this.loaded.put(id, StoreFolder.metadata(Files.readAllBytes(file)).version());
                this.power.put(id, true);
            }
        }
    }

    private void publish(boolean newer, int more) {
        JsonArray plugins = new JsonArray();
        for (String[] card : CARDS) {
            if (more == 0 && card[0].equals("example-radio")) {
                continue; // the board has five
            }
            boolean old = card[0].equals("example-old");
            JsonObject o = this.listing(card[0], card[1], card[2], card[3], card[4], newer && card[0].equals("example-bosses") ? "1.1.0" : "1.0.0",
                    old ? "26.3" : this.minecraft());
            if (card[0].equals("jello-seedcracker")) {
                o.addProperty("featured", true);
                o.addProperty("about", "Looks at the structures and dungeons you come across, and the biomes of the land you explored, and narrows "
                        + "the seed down. Once it's found, the Atlas can show the land you haven't been to yet.");
                o.addProperty("changes", "The first version for Jello.");
                JsonArray uses = new JsonArray();
                List.of("atlas", "screens", "world", "offline").forEach(uses::add);
                o.add("uses", uses);
            }
            plugins.add(o);
        }
        String[] titles = TITLES.split(",");
        for (int i = 0; i < more; i++) {
            plugins.add(this.listing("example-more-" + i, "Example: " + titles[i], "One more, so that the list scrolls, with a line that is too long",
                    i % 2 == 0 ? "hud" : "", "", "1.0.0", this.minecraft()));
        }
        JsonObject root = new JsonObject();
        root.addProperty("schema", StoreCatalogue.SCHEMA);
        root.add("plugins", plugins);
        this.list = root.toString().getBytes(StandardCharsets.UTF_8);
    }

    private JsonObject listing(String id, String title, String summary, String kind, String icon, String version, String minecraft) {
        String file = id + "-" + version + ".jar";
        String url = "https://github.com/4meav/example/releases/download/v1/" + file;
        byte[] jar = this.served.computeIfAbsent(url, u -> jar(id, version));
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("title", title);
        o.addProperty("summary", summary);
        o.addProperty("author", "Somebody");
        o.addProperty("version", version);
        o.addProperty("minecraft", minecraft);
        o.addProperty("plugin_api", com.mentalfrostbyte.jello.plugin.api.JelloPluginApi.VERSION);
        o.addProperty("file", file);
        o.addProperty("url", url);
        o.addProperty("sha256", StoreSwap.sha256(jar));
        o.addProperty("size", jar.length);
        o.addProperty("license", "MIT");
        o.addProperty("page", "https://github.com/4meav/SeedcrackerX");
        o.addProperty("legit_safe", id.equals("example-chat"));
        o.addProperty("kind", kind);
        o.addProperty("icon", icon);
        return o;
    }

    /** A jar that names itself as Fabric reads it, and about 1.1 MB of nothing. */
    private static byte[] jar(String id, String version) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("fabric.mod.json"));
            zip.write(("{\"schemaVersion\":1,\"id\":\"" + id + "\",\"version\":\"" + version + "\",\"entrypoints\":{\"jello\":[\"a.B\"]}}")
                    .getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("filler"));
            byte[] filler = new byte[1_128_000];
            new Random(id.hashCode()).nextBytes(filler);
            zip.write(filler);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    // ---- the network

    @Override
    public byte[] get(String url, long size, Consumer<Float> progress) throws IOException {
        for (float at = 0.0F; at < 1.0F; ) {
            float next = Math.min(1.0F, at + 0.08F);
            at = next > this.hold ? Math.min(this.hold, 1.0F) : next;
            progress.accept(at);
            try {
                Thread.sleep(this.hold < 1.0F ? 40L : 2L);
            } catch (InterruptedException e) {
                throw new IOException("interrupted", e);
            }
        }
        return this.served.get(url);
    }

    // ---- the game

    @Override
    public Path modsFolder() {
        return this.mods;
    }

    @Override
    public String minecraft() {
        String version = JelloData.minecraft();
        return version == null ? "26.4.1" : version;
    }

    @Override
    public String jello() {
        return JelloData.clientVersion();
    }

    @Override
    public boolean legit() {
        return new Game().legit();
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
        return this.list;
    }

    @Override
    public void refresh(Runnable done) {
        if (!this.waiting) {
            done.run();
        }
    }

    @Override
    public boolean offline() {
        return this.offline;
    }

    @Override
    public long checkedAt() {
        return this.checkedAt;
    }

    @Override
    public @Nullable StorePower power(String id) {
        Boolean on = this.power.get(id);
        return on == null ? null : new StorePower(on ? StorePower.State.ON : StorePower.State.OFF, on, true, "");
    }

    @Override
    public void turn(String id, boolean on) {
        this.power.put(id, on);
    }
}
