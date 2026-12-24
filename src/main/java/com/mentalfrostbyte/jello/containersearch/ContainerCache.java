package com.mentalfrostbyte.jello.containersearch;

import com.mentalfrostbyte.jello.util.JelloFolder;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.module.impl.gui.ChestContents;
import com.mentalfrostbyte.jello.module.impl.gui.ContainerSearch;
import com.mentalfrostbyte.jello.preview.ContainerWatcher;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.InteractionResult;
import com.mentalfrostbyte.jello.preview.EnderChestCache;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * ContainerSearch's memory of the containers the user opened, client-side and per server or world:
 * {@code <gameDir>/jello/containers/<key>.json}, the key being InventoryPreview's ender chest key ({@code mp_<address>}
 * or {@code sp_<save folder>}). Each entry is one block container (a double chest is one entry with its other half),
 * with the non-empty stacks as last seen. An entry is written when its screen opens, updated while it is open and the
 * contents change, saved when the screen closes, and dropped once its chunk is loaded and the block is no longer a
 * container. Nothing here opens a container.
 */
public final class ContainerCache {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** A container screen must open this soon after the block was used to be tied to it. */
    private static final long LINK_MILLIS = 3000L;

    /** {@code size}: the container's slot count (27 for a chest, 54 for a double chest). */
    public record Entry(ResourceKey<Level> dimension, BlockPos pos, @Nullable BlockPos otherHalf, String title, List<ItemStack> items,
                        int size, long seenAt) {
        /** True if {@code pos} is this container or its other half. */
        public boolean covers(BlockPos block) {
            return this.pos.equals(block) || block.equals(this.otherHalf);
        }
    }

    private record Watched(AbstractContainerScreen<?> screen, ResourceKey<Level> dimension, BlockPos pos, @Nullable BlockPos otherHalf) {
    }

    private static final Map<String, Map<String, Entry>> LOADED = new LinkedHashMap<>();
    private static @Nullable BlockPos lastUsedPos;
    private static @Nullable ResourceKey<Level> lastUsedDimension;
    private static long lastUsedAt;
    private static @Nullable Watched watched;
    private static @Nullable List<ItemStack> lastSnapshot;
    private static boolean dirty;
    private static int ticks;

    private ContainerCache() {
    }

    private static boolean installed;
    private static boolean forJelloAi;

    /**
     * True while something uses this memory: ContainerSearch with "Remember containers", ChestContents, or Jello AI, which
     * fetches from and stores in chests the player opened. Switching "Remember containers" off ends Jello AI's part too.
     */
    public static boolean recording() {
        return ContainerSearch.remembering() || ChestContents.active() != null || forJelloAi && !ContainerSearch.optedOut();
    }

    /** Jello AI runs in this game: chests are remembered for it. */
    public static void installForJelloAi() {
        forJelloAi = true;
        install();
    }

    /** Registers the Fabric hooks once (from either module); each does nothing while {@link #recording()} is false. */
    public static void install() {
        if (installed) {
            return;
        }
        installed = true;
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide() && recording()) {
                onUseBlock(level, hit.getBlockPos());
            }
            return InteractionResult.PASS;
        });
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            if (recording() || watched != null || dirty) {
                tick(minecraft);
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> reset());
    }

    /** The remembered container at {@code pos} (either half of a double chest) in the current dimension, or null. */
    public static @Nullable Entry at(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return null;
        }
        for (Entry entry : all()) {
            if (entry.dimension() == minecraft.level.dimension() && entry.covers(pos)) {
                return entry;
            }
        }
        return null;
    }

    public static Path directory() {
        return JelloFolder.dir().resolve("containers");
    }

    /** Fabric's use-block callback: the block a container screen may be about to open for. */
    public static void onUseBlock(Level level, BlockPos pos) {
        lastUsedPos = pos.immutable();
        lastUsedDimension = level.dimension();
        lastUsedAt = System.currentTimeMillis();
    }

    /** A container screen's init: ties it to the block used just before, when that block is a container. */
    public static void onScreenInit(AbstractContainerScreen<?> screen) {
        if (screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) {
            return;
        }
        if (watched != null && watched.screen() == screen) {
            return; // re-init after a resize
        }

        Minecraft minecraft = Minecraft.getInstance();
        BlockPos pos = lastUsedPos;
        if (pos == null || minecraft.level == null || minecraft.level.dimension() != lastUsedDimension
                || System.currentTimeMillis() - lastUsedAt > LINK_MILLIS) {
            return;
        }
        lastUsedPos = null;
        BlockEntity blockEntity = minecraft.level.getBlockEntity(pos);
        if (!(blockEntity instanceof Container)) {
            return; // ender chests (InventoryPreview keeps them), entity inventories, command-opened menus
        }

        BlockPos otherHalf = otherHalf(minecraft.level, pos);
        finishWatched();
        watched = new Watched(screen, minecraft.level.dimension(), pos, otherHalf);
        lastSnapshot = null;
    }

    private static @Nullable BlockPos otherHalf(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                ? ChestBlock.getConnectedBlockPos(pos, state) : null;
    }

    /** Jello AI has the container at {@code pos} open, maybe without its screen: what is in it now. */
    public static void saw(BlockPos pos, AbstractContainerMenu menu) {
        Level level = Minecraft.getInstance().level;
        if (level == null || !recording() || watched != null || !(level.getBlockEntity(pos) instanceof Container)) {
            return; // with its screen up, that is followed already
        }
        List<ItemStack> slots = ContainerWatcher.containerSlots(menu);
        if (slots.isEmpty()) {
            return;
        }
        Entry known = at(pos);
        String title = known != null ? known.title() : level.getBlockState(pos).getBlock().getName().getString();
        store(level.dimension(), pos.immutable(), otherHalf(level, pos), title, slots);
        if (dirty) {
            save();
        }
    }

    /** Client tick: follows the open container and, now and then, forgets containers whose block is gone. */
    public static void tick(Minecraft minecraft) {
        Watched current = watched;
        if (current != null) {
            if (minecraft.gui.screen() == current.screen()) {
                snapshot(current);
            } else {
                finishWatched();
            }
        }

        if (++ticks % 40 == 0 && minecraft.level != null) {
            pruneLoaded(minecraft.level);
        }
    }

    /** Leaving a server or world: saves and forgets what was read. */
    public static void reset() {
        finishWatched();
        LOADED.clear();
        lastUsedPos = null;
    }

    private static void finishWatched() {
        if (watched != null) {
            snapshot(watched);
            watched = null;
            lastSnapshot = null;
        }
        if (dirty) {
            save();
        }
    }

    private static void snapshot(Watched current) {
        List<ItemStack> slots = ContainerWatcher.containerSlots(current.screen().getMenu());
        if (slots.isEmpty() || lastSnapshot != null && sameStacks(lastSnapshot, slots)) {
            return;
        }
        lastSnapshot = slots;
        store(current.dimension(), current.pos(), current.otherHalf(), current.screen().getTitle().getString(), slots);
    }

    private static void store(ResourceKey<Level> dimension, BlockPos pos, @Nullable BlockPos otherHalf, String title, List<ItemStack> slots) {
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack stack : slots) {
            if (!stack.isEmpty()) {
                items.add(stack);
            }
        }
        Map<String, Entry> entries = current();
        if (entries == null) {
            return;
        }
        Entry entry = new Entry(dimension, pos, otherHalf, title, items, slots.size(), System.currentTimeMillis());
        if (otherHalf != null) {
            entries.remove(id(dimension, otherHalf)); // the other half was opened as the "main" one before
        }
        entries.put(id(dimension, pos), entry);
        dirty = true;
    }

    private static boolean sameStacks(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!ItemStack.matches(a.get(i), b.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static void pruneLoaded(Level level) {
        Map<String, Entry> entries = current();
        if (entries == null) {
            return;
        }
        Watched open = watched;
        for (Iterator<Entry> iterator = entries.values().iterator(); iterator.hasNext(); ) {
            Entry entry = iterator.next();
            if (entry.dimension() != level.dimension() || !level.isLoaded(entry.pos())) {
                continue;
            }
            if (open != null && open.pos().equals(entry.pos())) {
                continue;
            }
            if (!(level.getBlockEntity(entry.pos()) instanceof Container)) {
                iterator.remove();
                dirty = true;
            }
        }
        if (dirty && watched == null) {
            save();
        }
    }

    /** The remembered containers of the current server or world. */
    public static Collection<Entry> all() {
        Map<String, Entry> entries = current();
        return entries == null ? List.of() : List.copyOf(entries.values());
    }

    public static void forget(Entry entry) {
        Map<String, Entry> entries = current();
        if (entries != null && entries.remove(id(entry.dimension(), entry.pos())) != null) {
            dirty = true;
            if (watched == null) {
                save();
            }
        }
    }

    private static String id(ResourceKey<Level> dimension, BlockPos pos) {
        return dimension.identifier() + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static @Nullable Map<String, Entry> current() {
        String key = EnderChestCache.currentKey();
        if (key == null || Minecraft.getInstance().level == null) {
            return null;
        }
        return LOADED.computeIfAbsent(key, ContainerCache::read);
    }

    private static @Nullable RegistryOps<JsonElement> ops() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null ? minecraft.level.registryAccess().createSerializationContext(JsonOps.INSTANCE) : null;
    }

    private static Map<String, Entry> read(String key) {
        Map<String, Entry> entries = new LinkedHashMap<>();
        Path file = directory().resolve(key + ".json");
        RegistryOps<JsonElement> ops = ops();
        if (ops == null || !Files.isRegularFile(file)) {
            return entries;
        }

        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            for (JsonElement element : root.getAsJsonArray("containers")) {
                JsonObject object = element.getAsJsonObject();
                ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, Identifier.parse(object.get("dimension").getAsString()));
                BlockPos pos = readPos(object.getAsJsonArray("pos"));
                BlockPos otherHalf = object.has("otherHalf") ? readPos(object.getAsJsonArray("otherHalf")) : null;
                List<ItemStack> items = new ArrayList<>();
                for (JsonElement item : object.getAsJsonArray("items")) {
                    ItemStack.CODEC.parse(ops, item).result().filter(stack -> !stack.isEmpty()).ifPresent(items::add);
                }
                int size = object.has("size") ? object.get("size").getAsInt() : Math.max(27, items.size());
                Entry entry = new Entry(dimension, pos, otherHalf, object.has("title") ? object.get("title").getAsString() : "Container", items,
                        size, object.has("seenAt") ? object.get("seenAt").getAsLong() : 0L);
                entries.put(id(dimension, pos), entry);
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("[ContainerSearch] could not read {}", file, exception);
        }
        return entries;
    }

    private static BlockPos readPos(JsonArray array) {
        return new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
    }

    private static JsonArray writePos(BlockPos pos) {
        JsonArray array = new JsonArray();
        array.add(pos.getX());
        array.add(pos.getY());
        array.add(pos.getZ());
        return array;
    }

    private static void save() {
        dirty = false;
        String key = EnderChestCache.currentKey();
        RegistryOps<JsonElement> ops = ops();
        Map<String, Entry> entries = key != null ? LOADED.get(key) : null;
        if (ops == null || entries == null) {
            return;
        }

        JsonObject root = new JsonObject();
        root.addProperty("key", key);
        JsonArray containers = new JsonArray();
        for (Entry entry : entries.values()) {
            JsonObject object = new JsonObject();
            object.addProperty("dimension", entry.dimension().identifier().toString());
            object.add("pos", writePos(entry.pos()));
            if (entry.otherHalf() != null) {
                object.add("otherHalf", writePos(Objects.requireNonNull(entry.otherHalf())));
            }
            object.addProperty("title", entry.title());
            object.addProperty("size", entry.size());
            object.addProperty("seenAt", entry.seenAt());
            JsonArray items = new JsonArray();
            for (ItemStack stack : entry.items()) {
                ItemStack.CODEC.encodeStart(ops, stack).result().ifPresent(items::add);
            }
            object.add("items", items);
            containers.add(object);
        }
        root.add("containers", containers);

        Path file = directory().resolve(key + ".json");
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(root), StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            LOGGER.warn("[ContainerSearch] could not save {}", file, exception);
        }
    }
}
