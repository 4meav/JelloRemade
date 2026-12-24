package com.mentalfrostbyte.jello.plugin.store;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.config.ConfigIO;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.plugin.api.JelloPluginApi;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import org.jspecify.annotations.Nullable;

/**
 * The store's side of the mods folder. What it put there is in {@link #RECORD}, next to the jars (as the launcher's own
 * {@code .jello-client.json} is), because profiles can share one mods folder. A jar counts as the store's only while it
 * is the exact file the record names; everything else is the player's or the launcher's and is never touched.
 *
 * <p>Every call reads the disk: not for the render thread.
 */
final class StoreFolder {
    static final String RECORD = ".jello-plugins.json";
    private static final String SCHEMA = "jello-plugin-files/1";
    /** The launcher's record of the jars it looks after. */
    private static final String LAUNCHER_RECORD = ".jello-client.json";
    private static final String DISABLED = ".disabled";
    private static final int MAX_METADATA = 1 << 20;
    private static final Set<String> HELPER_ENVIRONMENT = Set.of("SYSTEMROOT", "WINDIR", "TEMP", "TMP", "PATH", "HOME", "LANG");

    /** A jar the store put in the folder. */
    record Owned(String id, String title, String version, String file, String sha256) {
    }

    /** A change that waits until the game has closed; see {@link StoreSwap}. {@code next} is null for a removal. */
    record Pending(String id, String file, String sha256, @Nullable Owned next, String staged) {
        String[] change() {
            return this.next == null ? new String[] {StoreSwap.REMOVE, this.file, this.sha256, "", "", ""}
                    : new String[] {StoreSwap.UPDATE, this.file, this.sha256, this.staged, this.next.file, this.next.sha256};
        }
    }

    /** What a jar says about itself. */
    record Metadata(String id, String version, boolean plugin) {
    }

    /** A mod in the folder: whose it is, and whether it is turned off there ({@code x.jar.disabled}). */
    record Jar(String file, String id, String version, boolean disabled, boolean launcher, boolean ours) {
    }

    /** The folder as it is now. */
    record Look(List<Jar> jars, List<Owned> owned, List<Pending> pending) {
        @Nullable Owned owned(String id) {
            return this.owned.stream().filter(o -> o.id.equals(id)).findFirst().orElse(null);
        }

        @Nullable Pending pending(String id) {
            return this.pending.stream().filter(p -> p.id.equals(id)).findFirst().orElse(null);
        }

        /** A jar with this mod id that fits {@code test}, or null. */
        @Nullable Jar jar(String id, Predicate<Jar> test) {
            return this.jars.stream().filter(j -> j.id.equals(id) && test.test(j)).findFirst().orElse(null);
        }
    }

    private record Known(long size, long modified, @Nullable Metadata metadata) {
    }

    private final Path folder;
    private final Predicate<Path> loaded;
    /** What the jars say, so an unchanged one isn't opened again. */
    private final Map<Path, Known> known = new HashMap<>();

    /** {@code loaded}: the running game has this jar open. */
    StoreFolder(Path folder, Predicate<Path> loaded) {
        this.folder = folder;
        this.loaded = loaded;
    }

    // =====================================================================================================
    // Looking
    // =====================================================================================================

    /** Settles what changed since the last look (a change made after the game closed, a jar the player took out) and says what is there. */
    synchronized Look look() throws IOException {
        List<Owned> owned = new ArrayList<>();
        List<Pending> pending = new ArrayList<>();
        boolean changed = this.read(owned, pending);

        for (Pending waiting : List.copyOf(pending)) {
            Pending p = waiting;
            if (p.next == null && !Files.exists(this.folder.resolve(p.file)) && this.isOurs(p.file + DISABLED, p.sha256)) {
                // The launcher turned the jar off before it could go.
                p = new Pending(p.id, p.file + DISABLED, p.sha256, null, "");
            }
            boolean done = p.next == null ? !Files.exists(this.folder.resolve(p.file))
                    : !Files.exists(this.folder.resolve(p.staged)) && this.isOurs(p.next.file, p.next.sha256);
            // Nothing in this game holds the jar: the change can be made now (one the last session couldn't finish).
            boolean made = done || !this.inUse(p.file) && StoreSwap.apply(this.folder, p.change());
            boolean lost = !made && (!this.isOurs(p.file, p.sha256) || p.next != null && !Files.exists(this.folder.resolve(p.staged)));
            if (made && p.next != null) {
                owned.removeIf(o -> o.id.equals(waiting.id));
                owned.add(p.next);
            }
            if (made || lost) {
                pending.remove(waiting);
                changed = true;
            }
        }
        changed |= owned.removeIf(o -> !this.isOurs(o.file, o.sha256) && !this.isOurs(o.file + DISABLED, o.sha256));
        if (changed) {
            this.write(owned, pending);
        }
        this.tidy(pending);
        return new Look(this.scan(owned), List.copyOf(owned), List.copyOf(pending));
    }

    /** The running game has this jar open. */
    boolean inUse(String file) {
        return this.loaded.test(this.folder.resolve(file));
    }

    /** The file is there and is byte for byte what the store put there. */
    private boolean isOurs(String file, String sha256) {
        try {
            Path path = StoreSwap.inside(this.folder, file);
            return Files.isRegularFile(path) && StoreSwap.sha256(path).equals(sha256);
        } catch (IOException e) {
            return false;
        }
    }

    private List<Jar> scan(List<Owned> owned) throws IOException {
        List<Jar> jars = new ArrayList<>();
        if (!Files.isDirectory(this.folder)) {
            return jars;
        }
        Set<String> launcher = this.launcherFiles();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(this.folder)) {
            for (Path path : files) {
                String name = path.getFileName().toString();
                String lower = name.toLowerCase(Locale.ROOT);
                boolean disabled = lower.endsWith(".jar" + DISABLED);
                if (name.startsWith(".") || !disabled && !lower.endsWith(".jar") || !Files.isRegularFile(path)) {
                    continue;
                }
                Metadata metadata = this.metadata(path);
                if (metadata == null) {
                    continue;
                }
                String base = disabled ? name.substring(0, name.length() - DISABLED.length()) : name;
                boolean ours = owned.stream().anyMatch(o -> o.file.equals(base));
                jars.add(new Jar(name, metadata.id, metadata.version, disabled, launcher.contains(base.toLowerCase(Locale.ROOT)), ours));
            }
        }
        return jars;
    }

    private @Nullable Metadata metadata(Path jar) {
        try {
            long size = Files.size(jar);
            long modified = Files.getLastModifiedTime(jar).toMillis();
            Known before = this.known.get(jar);
            if (before != null && before.size == size && before.modified == modified) {
                return before.metadata;
            }
            Metadata metadata = null;
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                ZipEntry entry = zip.getEntry("fabric.mod.json");
                if (entry != null) {
                    try (InputStream in = zip.getInputStream(entry)) {
                        metadata = readMetadata(in);
                    }
                }
            }
            this.known.put(jar, new Known(size, modified, metadata));
            return metadata;
        } catch (IOException e) {
            return null;
        }
    }

    /** What the jar in {@code bytes} says about itself; null when it is not a mod's jar. */
    static @Nullable Metadata metadata(byte[] bytes) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().equals("fabric.mod.json")) {
                    return readMetadata(zip);
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
        return null;
    }

    private static @Nullable Metadata readMetadata(InputStream in) throws IOException {
        byte[] text = in.readNBytes(MAX_METADATA);
        try {
            JsonElement json = JsonParser.parseString(new String(text, StandardCharsets.UTF_8));
            if (!json.isJsonObject()) {
                return null;
            }
            JsonObject o = json.getAsJsonObject();
            boolean plugin = o.get("entrypoints") instanceof JsonObject points && points.has(JelloPluginApi.ENTRYPOINT);
            return new Metadata(StoreCatalogue.str(o, "id"), StoreCatalogue.str(o, "version"), plugin);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The jars the launcher put there, in lower case. */
    private Set<String> launcherFiles() {
        Set<String> names = new HashSet<>();
        try {
            Path record = this.folder.resolve(LAUNCHER_RECORD);
            if (Files.isRegularFile(record)
                    && JsonParser.parseString(Files.readString(record)) instanceof JsonObject o && o.get("files") instanceof JsonArray files) {
                files.forEach(f -> names.add(f.getAsString().toLowerCase(Locale.ROOT)));
            }
        } catch (IOException | RuntimeException e) {
            PluginManager.LOGGER.warn("Plugin store: couldn't read the launcher's {} ({})", LAUNCHER_RECORD, e.toString());
        }
        return names;
    }

    // =====================================================================================================
    // Changing
    // =====================================================================================================

    /** Puts a checked jar in the folder. Fails when the name is taken, also by a jar that is turned off. */
    synchronized void add(StoreListing listing, byte[] jar) throws IOException {
        List<Owned> owned = new ArrayList<>();
        List<Pending> pending = new ArrayList<>();
        this.read(owned, pending);
        Path target = StoreSwap.inside(this.folder, listing.file());
        if (Files.exists(target) || Files.exists(StoreSwap.inside(this.folder, listing.file() + DISABLED))) {
            throw new FileAlreadyExistsException(listing.file());
        }
        Path staged = this.stage(listing, jar);
        try {
            // A rename in the same folder, so Fabric never sees half a jar; a file that turned up since stays.
            Files.move(staged, target);
        } finally {
            Files.deleteIfExists(staged);
        }
        owned.removeIf(o -> o.id.equals(listing.id()));
        owned.add(of(listing));
        this.write(owned, pending);
    }

    /** Swaps the store's jar for a newer one: now when the game doesn't have it open (true), else after the game has closed (false). */
    synchronized boolean replace(StoreListing listing, byte[] jar) throws IOException {
        List<Owned> owned = new ArrayList<>();
        List<Pending> pending = new ArrayList<>();
        this.read(owned, pending);
        Owned old = ours(owned, listing.id());
        Path target = StoreSwap.inside(this.folder, listing.file());
        if (!listing.file().equals(old.file) && (Files.exists(target) || Files.exists(StoreSwap.inside(this.folder, listing.file() + DISABLED)))) {
            throw new FileAlreadyExistsException(listing.file());
        }
        this.drop(pending, listing.id());
        Path staged = this.stage(listing, jar);
        return this.change(owned, pending, new Pending(old.id, old.file, old.sha256, of(listing), staged.getFileName().toString()));
    }

    /** Takes the store's jar away: now when the game doesn't have it open (true), else after the game has closed (false). */
    synchronized boolean remove(String id) throws IOException {
        List<Owned> owned = new ArrayList<>();
        List<Pending> pending = new ArrayList<>();
        this.read(owned, pending);
        Owned old = ours(owned, id);
        this.drop(pending, id);
        String name = this.isOurs(old.file, old.sha256) ? old.file : old.file + DISABLED;
        return this.change(owned, pending, new Pending(id, name, old.sha256, null, ""));
    }

    /** Forgets a change that waits: the jar in the folder stays as it is. */
    synchronized void cancel(String id) throws IOException {
        List<Owned> owned = new ArrayList<>();
        List<Pending> pending = new ArrayList<>();
        this.read(owned, pending);
        this.drop(pending, id);
        this.write(owned, pending);
    }

    private boolean change(List<Owned> owned, List<Pending> pending, Pending change) throws IOException {
        boolean made = !this.inUse(change.file) && StoreSwap.apply(this.folder, change.change());
        if (made) {
            owned.removeIf(o -> o.id.equals(change.id));
            if (change.next != null) {
                owned.add(change.next);
            }
        } else {
            pending.add(change);
        }
        this.write(owned, pending);
        return made;
    }

    private void drop(List<Pending> pending, String id) throws IOException {
        for (Pending p : List.copyOf(pending)) {
            if (p.id.equals(id)) {
                pending.remove(p);
                if (p.next != null) {
                    Files.deleteIfExists(StoreSwap.inside(this.folder, p.staged));
                }
            }
        }
    }

    private Path stage(StoreListing listing, byte[] jar) throws IOException {
        Files.createDirectories(this.folder);
        Path staged = StoreSwap.inside(this.folder, StoreSwap.PREFIX + listing.file() + "." + Long.toHexString(System.nanoTime()) + ".new");
        try {
            Files.write(staged, jar);
            if (!StoreSwap.sha256(staged).equals(listing.sha256())) {
                throw new IOException("the file changed on its way to the disk");
            }
        } catch (IOException e) {
            Files.deleteIfExists(staged);
            throw e;
        }
        return staged;
    }

    private static Owned ours(List<Owned> owned, String id) throws IOException {
        return owned.stream().filter(o -> o.id.equals(id)).findFirst().orElseThrow(() -> new IOException("the store has no jar of " + id));
    }

    private static Owned of(StoreListing listing) {
        return new Owned(listing.id(), listing.title(), listing.version(), listing.file(), listing.sha256());
    }

    /** Deletes waiting copies nothing waits for any more (a crash half way). New ones are left: another game may be writing them. */
    private void tidy(List<Pending> pending) {
        if (!Files.isDirectory(this.folder)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(this.folder, StoreSwap.PREFIX + "*")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (pending.stream().noneMatch(p -> p.staged.equals(name))
                        && Files.getLastModifiedTime(file).toInstant().isBefore(Instant.now().minus(Duration.ofHours(1)))) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException e) {
            PluginManager.LOGGER.debug("Plugin store: couldn't tidy up ({})", e.toString());
        }
    }

    // =====================================================================================================
    // The record
    // =====================================================================================================

    /** Fills the lists from the record. True when it held something that can't be used, so it needs writing again. */
    private boolean read(List<Owned> owned, List<Pending> pending) throws IOException {
        JsonObject root = ConfigIO.read(this.folder.resolve(RECORD));
        if (root == null) {
            return false;
        }
        boolean odd = false;
        if (root.get("files") instanceof JsonArray files) {
            for (JsonElement element : files) {
                Owned o = element instanceof JsonObject json ? owned(json) : null;
                odd |= o == null || !owned.add(o);
            }
        }
        if (root.get("pending") instanceof JsonArray changes) {
            for (JsonElement element : changes) {
                Pending p = element instanceof JsonObject json ? pending(json) : null;
                odd |= p == null || !pending.add(p);
            }
        }
        return odd;
    }

    /** Null when a field is odd: a name in the record is trusted no more than one in the list. */
    private static @Nullable Owned owned(JsonObject o) {
        Owned owned = new Owned(StoreCatalogue.str(o, "id"), StoreCatalogue.str(o, "title"), StoreCatalogue.str(o, "version"),
                StoreCatalogue.str(o, "file"), StoreCatalogue.str(o, "sha256"));
        return owned.id.isEmpty() || !StoreListing.safeJar(owned.file) ? null : owned;
    }

    private static @Nullable Pending pending(JsonObject o) {
        String file = StoreCatalogue.str(o, "file");
        String base = file.endsWith(DISABLED) ? file.substring(0, file.length() - DISABLED.length()) : file;
        Owned next = o.get("next") instanceof JsonObject json ? owned(json) : null;
        String staged = StoreCatalogue.str(o, "staged");
        if (!StoreListing.safeJar(base) || o.has("next") && (next == null || !staged.startsWith(StoreSwap.PREFIX))) {
            return null;
        }
        return new Pending(StoreCatalogue.str(o, "id"), file, StoreCatalogue.str(o, "sha256"), next, staged);
    }

    private void write(List<Owned> owned, List<Pending> pending) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("schema", SCHEMA);
        JsonArray files = new JsonArray();
        owned.forEach(o -> files.add(json(o)));
        root.add("files", files);
        JsonArray changes = new JsonArray();
        for (Pending p : pending) {
            JsonObject o = new JsonObject();
            o.addProperty("id", p.id);
            o.addProperty("file", p.file);
            o.addProperty("sha256", p.sha256);
            if (p.next != null) {
                o.add("next", json(p.next));
                o.addProperty("staged", p.staged);
            }
            changes.add(o);
        }
        root.add("pending", changes);
        ConfigIO.write(this.folder.resolve(RECORD), root);
    }

    private static JsonObject json(Owned owned) {
        JsonObject o = new JsonObject();
        o.addProperty("id", owned.id);
        o.addProperty("title", owned.title);
        o.addProperty("version", owned.version);
        o.addProperty("file", owned.file);
        o.addProperty("sha256", owned.sha256);
        return o;
    }

    // =====================================================================================================
    // After the game
    // =====================================================================================================

    /**
     * As process {@code pid} (the game) ends: starts the helper that makes the waiting changes once it is gone. Returns
     * the helper, or null when nothing waits.
     */
    @Nullable Process finishAfter(long pid) throws IOException {
        List<Pending> pending = new ArrayList<>();
        this.read(new ArrayList<>(), pending);
        if (pending.isEmpty()) {
            return null;
        }
        // The helper gets a copy of its one class in a folder of its own, so it holds no jar open itself.
        Path work = Files.createTempDirectory("jello-store");
        String path = StoreSwap.class.getName().replace('.', '/') + ".class";
        try (InputStream in = StoreSwap.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("no " + path);
            }
            Path file = work.resolve(path);
            Files.createDirectories(file.getParent());
            Files.copy(in, file);
        }
        List<String> lines = new ArrayList<>(List.of(Long.toString(pid), this.folder.toAbsolutePath().toString()));
        pending.forEach(p -> lines.add(String.join("\t", p.change())));
        Files.write(work.resolve(StoreSwap.TASKS), lines, StandardCharsets.UTF_8);

        Path java = Path.of(System.getProperty("java.home"), "bin", System.getProperty("os.name", "").startsWith("Windows") ? "java.exe" : "java");
        ProcessBuilder builder = new ProcessBuilder(java.toString(), "-Xmx64m", "-XX:+UseSerialGC", "-cp", ".", StoreSwap.class.getName())
                .directory(work.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        // The game's own Java options and whatever else its environment holds are not the helper's business.
        builder.environment().keySet().removeIf(name -> !HELPER_ENVIRONMENT.contains(name.toUpperCase(Locale.ROOT)));
        return builder.start();
    }
}
