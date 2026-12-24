package com.mentalfrostbyte.jello.module.impl.gui.b5screens;

import com.mentalfrostbyte.jello.util.JelloFolder;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.preview.EnderChestCache;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What Trade Finder remembers: the trades of every villager whose screen was opened while it was on, per server or
 * world (as Chest Contents keys its chests), in {@code jello/trades/<server or world>.json}.
 * <p>A villager is written when its trade screen sends its offers (the game's own packet), and again after each trade. Every
 * five seconds, and only while Trade Finder is on, the villagers the player is near are looked up once: one that moved
 * has its place updated, and one missing three times in a row where it should be loaded is forgotten. Client thread only.
 */
public final class TradeMemory {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** How long after right-clicking a villager its trade screen still counts as that villager's. */
    private static final long USE_MILLIS = 5000L;
    private static final int CHECK_TICKS = 100;
    /** Within this many blocks a remembered villager should be in the world the client has. */
    private static final double NEAR = 24.0;
    private static final int MISSES = 3;
    /** Farther than this the game closes a trade screen. */
    private static final double REACH = 8.0;

    /**
     * One trade as it was last seen. {@code costB} is empty when the trade asks for one thing. {@code left}: how often it
     * could still be made before the villager restocks, or -1 when that isn't known (remembered by an older Jello).
     */
    public record Offer(ItemStack costA, ItemStack costB, ItemStack result, boolean outOfStock, int left) {
        public Offer(ItemStack costA, ItemStack costB, ItemStack result, boolean outOfStock) {
            this(costA, costB, result, outOfStock, -1);
        }
    }

    /** One villager: its profession (registry id), where it was, when, and what it sold. */
    public record Seen(UUID id, String profession, int level, BlockPos pos, ResourceKey<Level> dimension, long seenAt,
                       List<Offer> offers) {
        /** The profession as the game names it in the player's language ("Librarian"). */
        public String professionName() {
            Identifier id = Identifier.tryParse(this.profession);
            String path = id != null ? id.getPath() : this.profession;
            return Component.translatable("entity.minecraft.villager." + path).getString();
        }

        Seen at(BlockPos where) {
            return new Seen(this.id, this.profession, this.level, where, this.dimension, this.seenAt, this.offers);
        }
    }

    private static final Map<String, Map<UUID, Seen>> LOADED = new LinkedHashMap<>();
    private static final Map<UUID, Integer> MISSED = new HashMap<>();
    private static boolean installed;
    private static int version;
    private static int ticks;
    private static @Nullable UUID lastUsed;
    private static long lastUsedAt;
    /** The villager whose trade screen is open, once its offers have come. */
    private static @Nullable UUID open;

    private TradeMemory() {
    }

    public static void install() {
        if (installed) {
            return;
        }
        installed = true;
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && entity instanceof Villager) {
                lastUsed = entity.getUUID();
                lastUsedAt = System.currentTimeMillis();
            }
            return InteractionResult.PASS;
        });
        ClientTickEvents.END_CLIENT_TICK.register(TradeMemory::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> reset());
    }

    /** Changes each time what is remembered changes, so a screen rebuilds its rows only then. */
    public static int version() {
        return version;
    }

    public static @Nullable UUID open() {
        return open;
    }

    public static void closed() {
        open = null;
    }

    /** Everything remembered on this server or world. */
    public static Collection<Seen> all() {
        Map<UUID, Seen> current = current();
        return current == null ? List.of() : List.copyOf(current.values());
    }

    public static @Nullable Seen get(UUID id) {
        Map<UUID, Seen> current = current();
        return current == null ? null : current.get(id);
    }

    public static void forget(UUID id) {
        Map<UUID, Seen> current = current();
        if (current != null && current.remove(id) != null) {
            changed();
        }
    }

    /** Called by Trade Finder, on the client thread, once the game has the offers of the screen that just opened. */
    static void record(ClientboundMerchantOffersPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Map<UUID, Seen> current = current();
        if (level == null || current == null) {
            return;
        }
        Villager villager = null;
        if (lastUsed != null && System.currentTimeMillis() - lastUsedAt < USE_MILLIS
                && level.getEntity(lastUsed) instanceof Villager used) {
            villager = used;
        } else if (mc.player != null) {
            villager = looked(mc, level);
        }
        if (villager == null) {
            return; // a wandering trader, or a trade screen from a server's own menu
        }
        open = villager.getUUID();
        note(villager, packet.getVillagerLevel(), packet.getOffers());
    }

    /**
     * Remembers what {@code villager} offers now. For whoever opened its trades and knows it for sure (Jello AI's trade
     * job), Trade Finder on or off. Null when there is no world to keep it for.
     */
    public static @Nullable Seen note(Villager villager, int traderLevel, List<MerchantOffer> offers) {
        Map<UUID, Seen> current = current();
        if (current == null) {
            return null;
        }
        Seen seen = new Seen(villager.getUUID(), profession(villager), traderLevel, villager.blockPosition(), villager.level().dimension(),
                System.currentTimeMillis(), offers(offers));
        current.put(villager.getUUID(), seen);
        MISSED.remove(villager.getUUID());
        changed();
        return seen;
    }

    /** The villager's profession as a registry id. */
    public static String profession(Villager villager) {
        return villager.getVillagerData().profession().unwrapKey().map(key -> key.identifier().toString()).orElse("minecraft:none");
    }

    /** The game's offers as they are kept here, in the same order. */
    public static List<Offer> offers(List<MerchantOffer> from) {
        List<Offer> offers = new ArrayList<>();
        for (MerchantOffer offer : from) {
            offers.add(new Offer(offer.getCostA().copy(), offer.getCostB().copy(), offer.getResult().copy(), offer.isOutOfStock(),
                    Math.max(0, offer.getMaxUses() - offer.getUses())));
        }
        return List.copyOf(offers);
    }

    /** The villager within reach the player faces most directly: whose screen this is when the click went unseen. */
    private static @Nullable Villager looked(Minecraft mc, ClientLevel level) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getViewVector(1.0F);
        Villager best = null;
        double bestDot = 0.8;
        for (Villager candidate : level.getEntitiesOfClass(Villager.class, mc.player.getBoundingBox().inflate(REACH))) {
            Vec3 to = candidate.getBoundingBox().getCenter().subtract(eye);
            double dot = to.lengthSqr() < 1.0E-4 ? 1.0 : to.normalize().dot(look);
            if (dot > bestDot) {
                best = candidate;
                bestDot = dot;
            }
        }
        return best;
    }

    private static void tick(Minecraft mc) {
        if (++ticks < CHECK_TICKS) {
            return;
        }
        ticks = 0;
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || !TradeFinder.active()) {
            return;
        }
        Map<UUID, Seen> current = current();
        if (current == null || current.isEmpty()) {
            return;
        }
        Map<UUID, Entity> villagers = new HashMap<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof Villager) {
                villagers.put(entity.getUUID(), entity);
            }
        }
        boolean dirty = false;
        for (Seen seen : List.copyOf(current.values())) {
            if (!seen.dimension().equals(level.dimension())) {
                continue;
            }
            Entity entity = villagers.get(seen.id());
            if (entity != null) {
                MISSED.remove(seen.id());
                if (entity.blockPosition().distManhattan(seen.pos()) > 2) {
                    current.put(seen.id(), seen.at(entity.blockPosition()));
                    dirty = true;
                }
            } else if (mc.player.position().closerThan(Vec3.atCenterOf(seen.pos()), NEAR) && level.hasChunkAt(seen.pos())) {
                int misses = MISSED.merge(seen.id(), 1, Integer::sum);
                if (misses >= MISSES) {
                    current.remove(seen.id());
                    MISSED.remove(seen.id());
                    dirty = true;
                }
            }
        }
        if (dirty) {
            changed();
        }
    }

    private static void changed() {
        version++;
        save();
    }

    private static void reset() {
        LOADED.clear();
        MISSED.clear();
        lastUsed = null;
        open = null;
        version++;
    }

    public static Path directory() {
        return JelloFolder.dir().resolve("trades");
    }

    private static @Nullable Map<UUID, Seen> current() {
        String key = EnderChestCache.currentKey();
        if (key == null || Minecraft.getInstance().level == null) {
            return null;
        }
        return LOADED.computeIfAbsent(key, TradeMemory::read);
    }

    private static @Nullable RegistryOps<JsonElement> ops() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null ? minecraft.level.registryAccess().createSerializationContext(JsonOps.INSTANCE) : null;
    }

    private static Map<UUID, Seen> read(String key) {
        Map<UUID, Seen> seen = new LinkedHashMap<>();
        Path file = directory().resolve(key + ".json");
        RegistryOps<JsonElement> ops = ops();
        if (ops == null || !Files.isRegularFile(file)) {
            return seen;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            for (JsonElement element : root.getAsJsonArray("villagers")) {
                JsonObject object = element.getAsJsonObject();
                UUID id = UUID.fromString(object.get("id").getAsString());
                JsonArray pos = object.getAsJsonArray("pos");
                List<Offer> offers = new ArrayList<>();
                for (JsonElement offerElement : object.getAsJsonArray("offers")) {
                    JsonObject offer = offerElement.getAsJsonObject();
                    ItemStack a = stack(ops, offer.get("a"));
                    ItemStack result = stack(ops, offer.get("result"));
                    if (!a.isEmpty() && !result.isEmpty()) {
                        offers.add(new Offer(a, stack(ops, offer.get("b")), result, offer.has("out") && offer.get("out").getAsBoolean(),
                                offer.has("left") ? offer.get("left").getAsInt() : -1));
                    }
                }
                seen.put(id, new Seen(id, object.get("profession").getAsString(), object.get("level").getAsInt(),
                        new BlockPos(pos.get(0).getAsInt(), pos.get(1).getAsInt(), pos.get(2).getAsInt()),
                        ResourceKey.create(Registries.DIMENSION, Identifier.parse(object.get("dimension").getAsString())),
                        object.get("seenAt").getAsLong(), List.copyOf(offers)));
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("[TradeFinder] could not read {}", file, exception);
        }
        return seen;
    }

    private static ItemStack stack(RegistryOps<JsonElement> ops, @Nullable JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return ItemStack.EMPTY;
        }
        return ItemStack.CODEC.parse(ops, element).result().orElse(ItemStack.EMPTY);
    }

    private static void save() {
        String key = EnderChestCache.currentKey();
        RegistryOps<JsonElement> ops = ops();
        Map<UUID, Seen> seen = key != null ? LOADED.get(key) : null;
        if (ops == null || seen == null) {
            return;
        }
        JsonObject root = new JsonObject();
        root.addProperty("key", key);
        JsonArray villagers = new JsonArray();
        for (Seen villager : seen.values()) {
            JsonObject object = new JsonObject();
            object.addProperty("id", villager.id().toString());
            object.addProperty("profession", villager.profession());
            object.addProperty("level", villager.level());
            object.addProperty("dimension", villager.dimension().identifier().toString());
            JsonArray pos = new JsonArray();
            pos.add(villager.pos().getX());
            pos.add(villager.pos().getY());
            pos.add(villager.pos().getZ());
            object.add("pos", pos);
            object.addProperty("seenAt", villager.seenAt());
            JsonArray offers = new JsonArray();
            for (Offer offer : villager.offers()) {
                JsonObject o = new JsonObject();
                ItemStack.CODEC.encodeStart(ops, offer.costA()).result().ifPresent(json -> o.add("a", json));
                if (!offer.costB().isEmpty()) {
                    ItemStack.CODEC.encodeStart(ops, offer.costB()).result().ifPresent(json -> o.add("b", json));
                }
                ItemStack.CODEC.encodeStart(ops, offer.result()).result().ifPresent(json -> o.add("result", json));
                if (offer.outOfStock()) {
                    o.addProperty("out", true);
                }
                if (offer.left() >= 0) {
                    o.addProperty("left", offer.left());
                }
                offers.add(o);
            }
            object.add("offers", offers);
            villagers.add(object);
        }
        root.add("villagers", villagers);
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
            LOGGER.warn("[TradeFinder] could not save {}", file, exception);
        }
    }
}
