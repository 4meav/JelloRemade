package com.mentalfrostbyte.jello.schematic;

import com.mentalfrostbyte.jello.util.JelloFolder;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import com.mentalfrostbyte.jello.schematic.render.PlacementPreview;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.sdhq.eventBus.EventBus;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * Lane SCHEM's entry point: the schematic files in {@code <gameDir>/schematics/} (the folder Litematica and Baritone
 * use), loading them off-thread, the per-world placements ({@link PlacementStore}) with one active placement, the
 * build progress scan, the Baritone builder and the ghost preview. The Schematics screen, the Printer, the
 * {@code .schematic} command and the dev harness all go through {@link #get()}.
 * <p>Created on first use; it then hooks the client tick (Fabric) and Sigma's event bus (preview). Client thread only,
 * except the loader thread.
 */
public final class SchematicManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Schematics");
    private static final int SCAN_BUDGET = 40_000;
    private static final int SAVE_DELAY_TICKS = 20;
    private static final int MAX_DEPTH = 4;
    private static @Nullable SchematicManager instance;

    /** One file in the schematics folder. {@code relative} uses '/' and is the key placements store. */
    public record SchematicFile(Path path, String relative, SchematicFormat format, long size, long modified) {
        public String displayName() {
            return SchematicFormat.stripExtension(this.path.getFileName().toString());
        }

        public String folder() {
            int slash = this.relative.lastIndexOf('/');
            return slash < 0 ? "" : this.relative.substring(0, slash);
        }
    }

    private record Loaded(long modified, @Nullable Schematic schematic, @Nullable String error) {
    }

    private final Path schematicsDir;
    private final PlacementStore store;
    private final ProgressTracker progress = new ProgressTracker();
    private final PlacementPreview preview = new PlacementPreview(this);
    private final ExecutorService loader = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Sigma schematic loader");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, Loaded> loaded = new HashMap<>();
    private final Map<String, CompletableFuture<Void>> loading = new HashMap<>();
    private List<SchematicFile> files = List.of();
    private @Nullable PlacementView view;
    private int saveIn = -1;
    private List<Materials.Entry> materials = List.of();
    private @Nullable PlacementView materialsView;
    private int materialsAge;
    private boolean storeLoaded;

    private SchematicManager(Path gameDir) {
        this.schematicsDir = gameDir.resolve("schematics");
        this.store = new PlacementStore(JelloFolder.dir().resolve("schematics").resolve("placements.json"));
    }

    public static SchematicManager get() {
        if (instance == null) {
            instance = new SchematicManager(FabricLoader.getInstance().getGameDir());
            instance.install();
        }
        return instance;
    }

    private void install() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        EventBus.register(this.preview);
        this.refresh();
    }

    // ---- files ----

    public Path schematicsDir() {
        return this.schematicsDir;
    }

    /** The files found by the last {@link #refresh()}, newest first. */
    public List<SchematicFile> files() {
        return this.files;
    }

    /** Re-lists {@code schematics/} (subfolders too, up to 4 deep). Creates the folder if missing. */
    public void refresh() {
        List<SchematicFile> found = new ArrayList<>();
        try {
            Files.createDirectories(this.schematicsDir);
            try (Stream<Path> paths = Files.walk(this.schematicsDir, MAX_DEPTH)) {
                paths.filter(Files::isRegularFile).forEach(path -> {
                    SchematicFormat format = SchematicFormat.fromFileName(path.getFileName().toString());
                    if (format == null) {
                        return;
                    }
                    try {
                        found.add(new SchematicFile(path, relative(path), format, Files.size(path), Files.getLastModifiedTime(path).toMillis()));
                    } catch (IOException e) {
                        LOGGER.debug("Skipping {}", path, e);
                    }
                });
            }
        } catch (IOException e) {
            LOGGER.warn("Could not list {}", this.schematicsDir, e);
        }
        found.sort(Comparator.comparingLong(SchematicFile::modified).reversed());
        this.files = List.copyOf(found);
    }

    private String relative(Path path) {
        return this.schematicsDir.relativize(path).toString().replace('\\', '/');
    }

    public @Nullable SchematicFile file(String relative) {
        for (SchematicFile file : this.files) {
            if (file.relative().equals(relative)) {
                return file;
            }
        }
        Path path = this.schematicsDir.resolve(relative).normalize();
        if (path.startsWith(this.schematicsDir) && Files.isRegularFile(path)) {
            SchematicFormat format = SchematicFormat.fromFileName(path.getFileName().toString());
            try {
                return new SchematicFile(path, relative, format == null ? SchematicFormat.STRUCTURE : format, Files.size(path),
                        Files.getLastModifiedTime(path).toMillis());
            } catch (IOException e) {
                return null;
            }
        }
        return null;
    }

    // ---- loading ----

    /** The loaded schematic, or null while loading, on error or before {@link #request}. */
    public @Nullable Schematic schematic(String relative) {
        Loaded entry = this.loaded.get(relative);
        return entry == null ? null : entry.schematic();
    }

    /** The load error for a file, or null. */
    public @Nullable String loadError(String relative) {
        Loaded entry = this.loaded.get(relative);
        return entry == null ? null : entry.error();
    }

    public boolean isLoading(String relative) {
        return this.loading.containsKey(relative);
    }

    /** Starts loading a file in the background unless it is loaded and unchanged on disk. */
    public CompletableFuture<Void> request(String relative) {
        SchematicFile file = this.file(relative);
        if (file == null) {
            this.loaded.put(relative, new Loaded(0L, null, JelloText.t("schematic.manager.notFound", "File not found")));
            return CompletableFuture.completedFuture(null);
        }
        Loaded entry = this.loaded.get(relative);
        if (entry != null && entry.modified() == file.modified()) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<Void> running = this.loading.get(relative);
        if (running != null) {
            return running;
        }
        Minecraft mc = Minecraft.getInstance();
        CompletableFuture<Void> future = CompletableFuture.supplyAsync(() -> {
            try {
                return new Loaded(file.modified(), SchematicLoader.load(file.path()), null);
            } catch (IOException e) {
                return new Loaded(file.modified(), null, JelloText.t("schematic.manager.cantRead", "Could not read the file: {0}", e.getMessage()));
            } catch (SchematicException e) {
                return new Loaded(file.modified(), null, e.getMessage());
            } catch (RuntimeException | OutOfMemoryError e) {
                LOGGER.warn("Loading {} failed", file.path(), e);
                return new Loaded(file.modified(), null, JelloText.t("schematic.manager.cantLoad", "Could not load: {0}", e));
            }
        }, this.loader).thenAcceptAsync(result -> {
            this.loading.remove(relative);
            this.loaded.put(relative, result);
            if (result.schematic() != null) {
                LOGGER.info("Loaded schematic {}: {}", relative, result.schematic());
                if (!result.schematic().unknownBlocks().isEmpty()) {
                    LOGGER.warn("{} uses blocks 26.3 does not know (placed as air): {}", relative, result.schematic().unknownBlocks());
                }
            } else {
                LOGGER.warn("Could not load schematic {}: {}", relative, result.error());
            }
            this.view = null;
        }, mc);
        this.loading.put(relative, future);
        return future;
    }

    /** Loads synchronously (dev harness, command); throws with a user-facing message. */
    public Schematic loadNow(String relative) throws IOException {
        SchematicFile file = this.file(relative);
        if (file == null) {
            throw new IOException("No schematic " + relative + " in " + this.schematicsDir);
        }
        Schematic schematic = SchematicLoader.load(file.path());
        this.loaded.put(relative, new Loaded(file.modified(), schematic, null));
        this.view = null;
        return schematic;
    }

    // ---- placements ----

    /** The world placements belong to: server address or singleplayer save, plus the dimension. */
    public static String worldKey() {
        Minecraft mc = Minecraft.getInstance();
        String base;
        ServerData server = mc.getCurrentServer();
        MinecraftServer local = mc.getSingleplayerServer();
        if (local != null) {
            base = "local:" + local.getWorldData().getLevelName();
        } else if (server != null) {
            base = "server:" + server.ip.toLowerCase(Locale.ROOT);
        } else {
            base = "unknown";
        }
        String dimension = mc.level != null ? mc.level.dimension().identifier().toString() : "?";
        return base + "|" + dimension;
    }

    private PlacementStore store() {
        if (!this.storeLoaded) {
            this.storeLoaded = true;
            this.store.load();
        }
        return this.store;
    }

    /** The active placement in the current world, or null. */
    public @Nullable Placement active() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? null : this.store().active(worldKey());
    }

    /** The active placement's view once its schematic is loaded; rebuilt when the placement changes. */
    public @Nullable PlacementView activeView() {
        Placement placement = this.active();
        if (placement == null) {
            this.view = null;
            return null;
        }
        if (this.view != null && this.view.placement() == placement && this.view.isCurrent()) {
            return this.view;
        }
        Schematic schematic = this.schematic(placement.file());
        if (schematic == null) {
            this.request(placement.file());
            return null;
        }
        this.view = new PlacementView(schematic, placement);
        return this.view;
    }

    /**
     * Makes {@code relative} the active schematic in this world: its existing placement, or a new one at
     * {@code origin} (the player's feet when null). Starts loading it.
     */
    public Placement select(String relative, @Nullable BlockPos origin) {
        Minecraft mc = Minecraft.getInstance();
        String world = worldKey();
        Placement placement = this.store().find(relative, world);
        if (placement == null) {
            BlockPos at = origin != null ? origin : mc.player != null ? mc.player.blockPosition() : BlockPos.ZERO;
            placement = new Placement(UUID.randomUUID(), relative, world, at);
            this.store().add(placement);
        } else if (origin != null) {
            placement.setOrigin(origin);
        }
        this.store().setActive(world, placement);
        this.request(relative);
        this.changed();
        SchematicBuilder.get().clearFinished();
        return placement;
    }

    /** No active placement in this world (the placement itself is kept). */
    public void deselect() {
        if (Minecraft.getInstance().level != null) {
            this.store().setActive(worldKey(), null);
            this.changed();
        }
    }

    /** Forgets the placement of the active schematic in this world. */
    public void removeActive() {
        Placement placement = this.active();
        if (placement != null) {
            this.store().remove(placement);
            this.changed();
        }
    }

    /** The placement of {@code relative} in this world, active or not, or null. */
    public @Nullable Placement placement(String relative) {
        return Minecraft.getInstance().level == null ? null : this.store().find(relative, worldKey());
    }

    /** Forgets one placement, active or not. */
    public void remove(Placement placement) {
        this.store().remove(placement);
        this.changed();
    }

    /** Call after changing a placement: saves shortly after (debounced). */
    public void changed() {
        this.saveIn = SAVE_DELAY_TICKS;
    }

    public boolean previewEnabled() {
        return this.store().preview();
    }

    public void setPreviewEnabled(boolean preview) {
        this.store().setPreview(preview);
        this.changed();
    }

    /** Ghost blocks (missing/wrong/extra) near the player, on top of the box. */
    public boolean ghostsEnabled() {
        return this.store().ghosts();
    }

    public void setGhostsEnabled(boolean ghosts) {
        this.store().setGhosts(ghosts);
        this.changed();
    }

    // ---- progress ----

    /** Progress of the active placement (from the last full scan, or the running first one). */
    public BuildProgress progress() {
        PlacementView current = this.activeView();
        return current != null && this.progress.view() == current ? this.progress.progress() : BuildProgress.EMPTY;
    }

    /**
     * Material list of the active placement; "need" counts only what is not built yet once a scan finished.
     * Recomputed at most every 10 ticks.
     */
    public List<Materials.Entry> materials() {
        PlacementView current = this.activeView();
        if (current == null) {
            return List.of();
        }
        if (current != this.materialsView || this.materialsAge >= 10) {
            long[] remaining = this.progress.view() == current ? this.progress.remaining() : null;
            this.materials = Materials.compute(current, remaining, Minecraft.getInstance().player);
            this.materialsView = current;
            this.materialsAge = 0;
        }
        return this.materials;
    }

    private void tick(Minecraft mc) {
        this.materialsAge++;
        if (this.saveIn > 0 && --this.saveIn == 0) {
            this.store.save();
        }
        if (mc.level == null || mc.player == null) {
            return;
        }
        PlacementView current = this.activeView();
        if (current == null) {
            this.progress.reset(null);
            this.preview.clear();
        } else {
            this.progress.tick(mc.level, current, SCAN_BUDGET);
            if (this.previewEnabled()) {
                this.preview.tick(mc, current);
            } else {
                this.preview.clear();
            }
        }
        SchematicHelper.get().tick();
        SchematicBuilder.get().tick(current != null && this.progress.view() == current ? this.progress.progress() : BuildProgress.EMPTY);
    }
}
