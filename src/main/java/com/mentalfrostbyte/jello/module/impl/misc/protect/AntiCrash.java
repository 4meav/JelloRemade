package com.mentalfrostbyte.jello.module.impl.misc.protect;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.mixin.protect.BlockEntityInfoProtectAccessor;
import com.mentalfrostbyte.mixin.protect.ClientboundLevelChunkPacketDataProtectAccessor;
import com.mojang.datafixers.util.Pair;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetCursorItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.network.protocol.game.ClientboundTagQueryPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * New (P1): guards against packets that crash or freeze the client. Each guard clamps what it can (particle counts,
 * velocities, item text) and drops what it cannot (NaN positions, broken map patches, oversized chat), silently or
 * with a rate-limited "Blocked X from server" notification.
 * <ul>
 * <li>Particles: count clamped to "Max particles"; NaN packets and floods (over 500 packets a second) dropped.</li>
 * <li>Explosions: NaN dropped; radius, block count and knockback clamped; floods dropped. Since 26.4 the player's
 * knockback comes in its own packet (ClientboundAddEntityMotionPacket); the flood limit counts explode packets only.</li>
 * <li>Entities: velocities clamped to "Max velocity"; NaN or out-of-world positions dropped (spawn, teleport,
 * position sync, player position). Explosion knockback the server sends for a vehicle the player controls counts as
 * entity velocity.</li>
 * <li>Items and books: inventory, container, cursor, equipment and entity-data items lose oversized names, lore and
 * book contents (books on lecterns and in book screens come through these); entity names are shortened.</li>
 * <li>Signs and NBT: block entity data that nests too deep or is too large is dropped, in chunk packets too.</li>
 * <li>Maps: color patches outside the 128x128 map (an array overrun in vanilla) and bad scales are dropped,
 * decorations capped.</li>
 * <li>Chat and titles: oversized or deeply nested messages dropped; chat over "Chat per second" and titles over 20 a
 * second dropped; oversized screen titles and tab-list text replaced.</li>
 * </ul>
 * Runs on the Netty thread (E02) before vanilla queues the packet; packets are replaced, never mutated, except chunk
 * block-entity tags, which are cleared in place.
 */
public class AntiCrash extends Module {
    /** World border limit, plus margin. */
    private static final double MAX_COORDINATE = 3.0E7;
    private static final float MAX_EXPLOSION_RADIUS = 128.0F;
    private static final int MAX_EXPLOSION_BLOCKS = 4096;
    private static final int MAX_MAP_DECORATIONS = 256;
    private static final int MAX_TITLES_PER_SECOND = 20;
    private static final int MAX_PARTICLE_PACKETS_PER_SECOND = 500;
    private static final int MAX_EXPLOSIONS_PER_SECOND = 100;
    private static final int SIGN_MAX_CHARS = 8192;

    private final BooleanSetting particles;
    private final NumberSetting<Integer> maxParticles;
    private final BooleanSetting explosions;
    private final BooleanSetting entities;
    private final NumberSetting<Integer> maxVelocity;
    private final BooleanSetting items;
    private final BooleanSetting nbt;
    private final BooleanSetting maps;
    private final BooleanSetting chat;
    private final NumberSetting<Integer> chatPerSecond;
    private final BooleanSetting notify;

    private final RateWindow particleRate = new RateWindow();
    private final RateWindow explosionRate = new RateWindow();
    private final RateWindow chatRate = new RateWindow();
    private final RateWindow titleRate = new RateWindow();
    /** Blocked or clamped packets per reason, for the dev check. */
    private final Map<String, AtomicInteger> counts = new ConcurrentHashMap<>();

    public AntiCrash() {
        super(ModuleCategory.MISC, "AntiCrash", "Blocks packets that crash or lag the client");
        this.registerSetting(this.particles = new BooleanSetting("Particles", "Clamp huge particle bursts", true));
        this.registerSetting(this.maxParticles = new NumberSetting<>("Max particles", "Most particles one packet may spawn", 1000.0F, 100.0F, 10000.0F, 100.0F));
        this.registerSetting(this.explosions = new BooleanSetting("Explosions", "Clamp huge or broken explosions", true));
        this.registerSetting(this.entities = new BooleanSetting("Entities", "Absurd entity velocities and positions", true));
        this.registerSetting(this.maxVelocity = new NumberSetting<>("Max velocity", "Fastest entity velocity, in blocks per tick", 100.0F, 10.0F, 1000.0F, 10.0F));
        this.registerSetting(this.items = new BooleanSetting("Items and books", "Oversized item names, lore and books", true));
        this.registerSetting(this.nbt = new BooleanSetting("Signs and NBT", "Oversized or deeply nested block entity data", true));
        this.registerSetting(this.maps = new BooleanSetting("Maps", "Invalid map data", true));
        this.registerSetting(this.chat = new BooleanSetting("Chat and titles", "Chat and title spam, oversized messages", true));
        this.registerSetting(this.chatPerSecond = new NumberSetting<>("Chat per second", "Most chat messages a second", 50.0F, 5.0F, 500.0F, 5.0F));
        this.registerSetting(this.notify = new BooleanSetting("Notify", "Show \"Blocked X from server\"", true));
    }

    @Override
    public void onEnable() {
        this.counts.clear();
    }

    /** How many packets were blocked or clamped for {@code reason}, since the module was enabled. */
    public int count(String reason) {
        AtomicInteger count = this.counts.get(reason);
        return count != null ? count.get() : 0;
    }

    @EventTarget
    public void onReceive(EventReceivePacket event) {
        Packet<?> packet = event.getPacket();
        if (packet == null) {
            return;
        }

        Packet<?> result;
        try {
            result = this.guard(packet);
        } catch (RuntimeException e) {
            // A packet broken enough to throw here would throw in vanilla too.
            result = null;
            this.blocked("malformed packet");
        }
        if (result == null) {
            event.cancelled = true;
        } else if (result != packet) {
            event.setPacket(result);
        }
    }

    /** {@code packet}, a safe replacement, or null to drop it. */
    private Packet<?> guard(Packet<?> packet) {
        if (this.particles.getCurrentValue() && packet instanceof ClientboundLevelParticlesPacket particle) {
            return this.guardParticles(particle);
        }
        if (this.explosions.getCurrentValue() && packet instanceof ClientboundExplodePacket explosion) {
            return this.guardExplosion(explosion);
        }
        if (packet instanceof ClientboundAddEntityMotionPacket knockback && isLocalPlayer(knockback.id())) {
            return this.explosions.getCurrentValue() ? this.guardExplosionKnockback(knockback) : packet;
        }
        if (this.entities.getCurrentValue()) {
            Packet<?> result = this.guardEntity(packet);
            if (result != packet) {
                return result;
            }
        }
        if (this.items.getCurrentValue()) {
            Packet<?> result = this.guardItems(packet);
            if (result != packet) {
                return result;
            }
        }
        if (this.nbt.getCurrentValue()) {
            Packet<?> result = this.guardNbt(packet);
            if (result != packet) {
                return result;
            }
        }
        if (this.maps.getCurrentValue() && packet instanceof ClientboundMapItemDataPacket map) {
            return this.guardMap(map);
        }
        if (this.chat.getCurrentValue()) {
            return this.guardChat(packet);
        }
        return packet;
    }

    // ---- particles and explosions ----------------------------------------------------------------------------------

    private Packet<?> guardParticles(ClientboundLevelParticlesPacket p) {
        if (!finite(p.x(), p.y(), p.z()) || !finite(p.xDist(), p.yDist(), p.zDist())
                || !finite(p.xMaxSpeed(), p.yMaxSpeed(), p.zMaxSpeed())) {
            return this.blocked("invalid particles");
        }
        if (!this.particleRate.tryAcquire(MAX_PARTICLE_PACKETS_PER_SECOND)) {
            return this.blocked("particle spam");
        }
        int max = Math.round(this.maxParticles.getCurrentValue());
        if (p.count() <= max) {
            return p;
        }
        this.clamped("huge particle burst", JelloText.t("modtext.anticrash.reason.particleBurst", "huge particle burst ({0})", p.count()));
        return new ClientboundLevelParticlesPacket(p.particle(), p.overrideLimiter(), p.alwaysShow(), p.x(), p.y(), p.z(),
                p.xDist(), p.yDist(), p.zDist(), p.xMaxSpeed(), p.yMaxSpeed(), p.zMaxSpeed(), max, p.randomizationType());
    }

    private Packet<?> guardExplosion(ClientboundExplodePacket p) {
        if (!finite(p.center()) || !Float.isFinite(p.radius())) {
            return this.blocked("invalid explosion");
        }
        if (!this.explosionRate.tryAcquire(MAX_EXPLOSIONS_PER_SECOND)) {
            return this.blocked("explosion spam");
        }
        float radius = Math.min(p.radius(), MAX_EXPLOSION_RADIUS);
        int blockCount = Math.clamp(p.blockCount(), 0, MAX_EXPLOSION_BLOCKS);
        if (radius == p.radius() && blockCount == p.blockCount()) {
            return p;
        }
        this.clamped("huge explosion", "huge explosion");
        return new ClientboundExplodePacket(p.center(), radius, blockCount, p.explosionParticle(), p.explosionSound(),
                p.blockParticles());
    }

    /** The local player's explosion knockback (in the explode packet until 26.3): NaN dropped, size clamped. */
    private Packet<?> guardExplosionKnockback(ClientboundAddEntityMotionPacket p) {
        if (!finite(p.impulse())) {
            return this.blocked("invalid explosion");
        }
        Vec3 clamped = this.clampVelocity(p.impulse());
        if (clamped == p.impulse()) {
            return p;
        }
        this.clamped("huge explosion", "huge explosion");
        return new ClientboundAddEntityMotionPacket(p.id(), clamped);
    }

    /** Netty thread: reads the id only, as the AntiKB modes do. */
    private static boolean isLocalPlayer(int id) {
        return mc.player != null && mc.player.getId() == id;
    }

    // ---- entities --------------------------------------------------------------------------------------------------

    private Packet<?> guardEntity(Packet<?> packet) {
        if (packet instanceof ClientboundSetEntityMotionPacket motion) {
            if (!finite(motion.movement())) {
                return this.blocked("invalid entity velocity");
            }
            Vec3 clamped = this.clampVelocity(motion.movement());
            if (clamped != motion.movement()) {
                this.clamped("absurd entity velocity", "absurd entity velocity");
                return new ClientboundSetEntityMotionPacket(motion.id(), clamped);
            }
        } else if (packet instanceof ClientboundAddEntityMotionPacket impulse && !isLocalPlayer(impulse.id())) {
            if (!finite(impulse.impulse())) {
                return this.blocked("invalid entity velocity");
            }
            Vec3 clamped = this.clampVelocity(impulse.impulse());
            if (clamped != impulse.impulse()) {
                this.clamped("absurd entity velocity", "absurd entity velocity");
                return new ClientboundAddEntityMotionPacket(impulse.id(), clamped);
            }
        } else if (packet instanceof ClientboundAddEntityPacket add) {
            if (!inWorld(add.getX(), add.getY(), add.getZ()) || !finite(add.getMovement())
                    || !Float.isFinite(add.getXRot()) || !Float.isFinite(add.getYRot()) || !Float.isFinite(add.getYHeadRot())) {
                return this.blocked("invalid entity position");
            }
            Vec3 clamped = this.clampVelocity(add.getMovement());
            if (clamped != add.getMovement()) {
                this.clamped("absurd entity velocity", "absurd entity velocity");
                return new ClientboundAddEntityPacket(add.getId(), add.getUUID(), add.getX(), add.getY(), add.getZ(),
                        add.getXRot(), add.getYRot(), add.getType(), add.getData(), clamped, add.getYHeadRot());
            }
        } else if (packet instanceof ClientboundTeleportEntityPacket teleport) {
            PositionMoveRotation change = teleport.change();
            if (!this.validChange(change)) {
                return this.blocked("invalid entity position");
            }
            Vec3 clamped = this.clampVelocity(change.deltaMovement());
            if (clamped != change.deltaMovement()) {
                this.clamped("absurd entity velocity", "absurd entity velocity");
                return new ClientboundTeleportEntityPacket(teleport.id(),
                        new PositionMoveRotation(change.position(), clamped, change.yRot(), change.xRot()), teleport.relatives(), teleport.onGround());
            }
        } else if (packet instanceof ClientboundEntityPositionSyncPacket sync) {
            if (!inWorld(sync.position().endPosition()) || !Float.isFinite(sync.yRot()) || !Float.isFinite(sync.xRot())) {
                return this.blocked("invalid entity position");
            }
        } else if (packet instanceof ClientboundPlayerPositionPacket position) {
            PositionMoveRotation change = position.change();
            if (!this.validChange(change)) {
                return this.blocked("invalid player position");
            }
            Vec3 clamped = this.clampVelocity(change.deltaMovement());
            if (clamped != change.deltaMovement()) {
                this.clamped("absurd player velocity", "absurd player velocity");
                return new ClientboundPlayerPositionPacket(position.id(),
                        new PositionMoveRotation(change.position(), clamped, change.yRot(), change.xRot()), position.relatives());
            }
        }
        return packet;
    }

    private boolean validChange(PositionMoveRotation change) {
        return inWorld(change.position()) && finite(change.deltaMovement()) && Float.isFinite(change.yRot()) && Float.isFinite(change.xRot());
    }

    /** {@code velocity} itself when within "Max velocity", else scaled down to it. */
    private Vec3 clampVelocity(Vec3 velocity) {
        double max = this.maxVelocity.getCurrentValue();
        double length = velocity.length();
        return length > max ? velocity.scale(max / length) : velocity;
    }

    // ---- items -----------------------------------------------------------------------------------------------------

    private Packet<?> guardItems(Packet<?> packet) {
        List<String> removed = new ArrayList<>();
        Packet<?> result = packet;
        if (packet instanceof ClientboundContainerSetContentPacket content) {
            List<ItemStack> items = this.sanitizeAll(content.items(), removed);
            ItemStack carried = PayloadGuard.sanitize(content.carriedItem(), removed);
            if (items != content.items() || carried != content.carriedItem()) {
                result = new ClientboundContainerSetContentPacket(content.containerId(), content.stateId(), items, carried);
            }
        } else if (packet instanceof ClientboundContainerSetSlotPacket slot) {
            ItemStack item = PayloadGuard.sanitize(slot.getItem(), removed);
            if (item != slot.getItem()) {
                result = new ClientboundContainerSetSlotPacket(slot.getContainerId(), slot.getStateId(), slot.getSlot(), item);
            }
        } else if (packet instanceof ClientboundSetCursorItemPacket cursor) {
            ItemStack item = PayloadGuard.sanitize(cursor.contents(), removed);
            if (item != cursor.contents()) {
                result = new ClientboundSetCursorItemPacket(item);
            }
        } else if (packet instanceof ClientboundSetPlayerInventoryPacket inventory) {
            ItemStack item = PayloadGuard.sanitize(inventory.contents(), removed);
            if (item != inventory.contents()) {
                result = new ClientboundSetPlayerInventoryPacket(inventory.slot(), item);
            }
        } else if (packet instanceof ClientboundSetEquipmentPacket equipment) {
            List<Pair<EquipmentSlot, ItemStack>> slots = new ArrayList<>(equipment.getSlots().size());
            boolean changed = false;
            for (Pair<EquipmentSlot, ItemStack> pair : equipment.getSlots()) {
                ItemStack item = PayloadGuard.sanitize(pair.getSecond(), removed);
                changed |= item != pair.getSecond();
                slots.add(Pair.of(pair.getFirst(), item));
            }
            if (changed) {
                result = new ClientboundSetEquipmentPacket(equipment.getEntity(), slots);
            }
        } else if (packet instanceof ClientboundSetEntityDataPacket data) {
            List<SynchedEntityData.DataValue<?>> values = new ArrayList<>(data.packedItems().size());
            boolean changed = false;
            for (SynchedEntityData.DataValue<?> value : data.packedItems()) {
                SynchedEntityData.DataValue<?> cleaned = sanitizeDataValue(value, removed);
                changed |= cleaned != value;
                values.add(cleaned);
            }
            if (changed) {
                result = new ClientboundSetEntityDataPacket(data.id(), values);
            }
        } else if (packet instanceof ClientboundOpenScreenPacket screen && PayloadGuard.oversized(screen.getTitle())) {
            removed.add("oversized screen title");
            result = new ClientboundOpenScreenPacket(screen.getContainerId(), screen.getType(), PayloadGuard.flatten(screen.getTitle(), 64));
        }

        if (!removed.isEmpty()) {
            this.clamped(removed.getFirst(), removed.getFirst());
        }
        return result;
    }

    private List<ItemStack> sanitizeAll(List<ItemStack> items, List<String> removed) {
        List<ItemStack> result = null;
        for (int i = 0; i < items.size(); i++) {
            ItemStack item = items.get(i);
            ItemStack cleaned = PayloadGuard.sanitize(item, removed);
            if (cleaned != item && result == null) {
                result = new ArrayList<>(items);
            }
            if (result != null) {
                result.set(i, cleaned);
            }
        }
        return result != null ? result : items;
    }

    @SuppressWarnings("unchecked")
    private static SynchedEntityData.DataValue<?> sanitizeDataValue(SynchedEntityData.DataValue<?> value, List<String> removed) {
        Object raw = value.value();
        Object cleaned = raw;
        if (raw instanceof ItemStack stack) {
            cleaned = PayloadGuard.sanitize(stack, removed);
        } else if (raw instanceof Component component && PayloadGuard.oversized(component)) {
            cleaned = PayloadGuard.flatten(component, 64);
            removed.add("oversized entity name");
        } else if (raw instanceof Optional<?> optional && optional.isPresent() && optional.get() instanceof Component component
                && PayloadGuard.oversized(component)) {
            cleaned = Optional.of(PayloadGuard.flatten(component, 64));
            removed.add("oversized entity name");
        }
        if (cleaned == raw) {
            return value;
        }
        return new SynchedEntityData.DataValue<>(value.id(), (EntityDataSerializer<Object>) value.serializer(), cleaned);
    }

    // ---- block entities --------------------------------------------------------------------------------------------

    private Packet<?> guardNbt(Packet<?> packet) {
        if (packet instanceof ClientboundBlockEntityDataPacket data) {
            if (this.oversizedBlockEntity(data.getType(), data.getTag())) {
                return this.blocked(isSign(data.getType()) ? "oversized sign" : "oversized block entity data");
            }
        } else if (packet instanceof ClientboundTagQueryPacket query) {
            if (PayloadGuard.oversized(query.getTag(), PayloadGuard.NBT_MAX_CHARS)) {
                return this.blocked("oversized NBT");
            }
        } else if (packet instanceof ClientboundLevelChunkWithLightPacket chunk) {
            List<?> infos = ((ClientboundLevelChunkPacketDataProtectAccessor) chunk.chunkData()).sigmaProtect$blockEntities();
            for (Object info : infos) {
                BlockEntityInfoProtectAccessor accessor = (BlockEntityInfoProtectAccessor) info;
                Optional<CompoundTag> tag = accessor.sigmaProtect$tag();
                if (tag.isPresent() && this.oversizedBlockEntity(accessor.sigmaProtect$type(), tag.get())) {
                    accessor.sigmaProtect$setTag(Optional.empty());
                    this.clamped(isSign(accessor.sigmaProtect$type()) ? "oversized sign" : "oversized block entity data",
                            isSign(accessor.sigmaProtect$type()) ? "oversized sign" : "oversized block entity data");
                }
            }
        }
        return packet;
    }

    private boolean oversizedBlockEntity(BlockEntityType<?> type, CompoundTag tag) {
        return PayloadGuard.oversized(tag, isSign(type) ? SIGN_MAX_CHARS : PayloadGuard.NBT_MAX_CHARS);
    }

    private static boolean isSign(BlockEntityType<?> type) {
        return type == BlockEntityTypes.SIGN || type == BlockEntityTypes.HANGING_SIGN;
    }

    // ---- maps ------------------------------------------------------------------------------------------------------

    private Packet<?> guardMap(ClientboundMapItemDataPacket map) {
        if (map.scale() < 0 || map.scale() > 4) {
            return this.blocked("invalid map data");
        }
        Optional<MapItemSavedData.MapPatch> patch = map.colorPatch();
        if (patch.isPresent()) {
            MapItemSavedData.MapPatch colors = patch.get();
            if (colors.width() <= 0 || colors.height() <= 0 || colors.startX() < 0 || colors.startY() < 0
                    || colors.startX() + colors.width() > 128 || colors.startY() + colors.height() > 128
                    || colors.mapColors() == null || colors.mapColors().length < colors.width() * colors.height()) {
                return this.blocked("invalid map data");
            }
        }

        Optional<List<MapDecoration>> decorations = map.decorations();
        if (decorations.isEmpty()) {
            return map;
        }
        List<MapDecoration> list = decorations.get();
        boolean changed = list.size() > MAX_MAP_DECORATIONS;
        List<MapDecoration> cleaned = new ArrayList<>(Math.min(list.size(), MAX_MAP_DECORATIONS));
        for (int i = 0; i < Math.min(list.size(), MAX_MAP_DECORATIONS); i++) {
            MapDecoration decoration = list.get(i);
            if (decoration.name().map(PayloadGuard::oversized).orElse(false)) {
                decoration = new MapDecoration(decoration.type(), decoration.x(), decoration.y(), decoration.rot(), Optional.empty());
                changed = true;
            }
            cleaned.add(decoration);
        }
        if (!changed) {
            return map;
        }
        this.clamped("oversized map decorations", "oversized map decorations");
        return new ClientboundMapItemDataPacket(map.mapId(), map.scale(), map.locked(), Optional.of(cleaned), patch);
    }

    // ---- chat and titles -------------------------------------------------------------------------------------------

    private Packet<?> guardChat(Packet<?> packet) {
        if (packet instanceof ClientboundSystemChatPacket system) {
            if (PayloadGuard.oversized(system.content())) {
                return this.blocked("oversized chat message");
            }
            boolean allowed = system.overlay() ? this.titleRate.tryAcquire(MAX_TITLES_PER_SECOND) : this.chatRate.tryAcquire(this.chatLimit());
            return allowed ? packet : this.blocked(system.overlay() ? "title spam" : "chat spam");
        }
        if (packet instanceof ClientboundPlayerChatPacket player) {
            if (player.unsignedContent().map(PayloadGuard::oversized).orElse(false) || PayloadGuard.oversized(player.chatType().name())
                    || player.chatType().targetName().map(PayloadGuard::oversized).orElse(false)) {
                return this.blocked("oversized chat message");
            }
            return this.chatRate.tryAcquire(this.chatLimit()) ? packet : this.blocked("chat spam");
        }
        if (packet instanceof ClientboundDisguisedChatPacket disguised) {
            if (PayloadGuard.oversized(disguised.message()) || PayloadGuard.oversized(disguised.chatType().name())
                    || disguised.chatType().targetName().map(PayloadGuard::oversized).orElse(false)) {
                return this.blocked("oversized chat message");
            }
            return this.chatRate.tryAcquire(this.chatLimit()) ? packet : this.blocked("chat spam");
        }

        Component title = packet instanceof ClientboundSetTitleTextPacket p ? p.text()
                : packet instanceof ClientboundSetSubtitleTextPacket p ? p.text()
                : packet instanceof ClientboundSetActionBarTextPacket p ? p.text()
                : null;
        if (title != null) {
            if (PayloadGuard.oversized(title)) {
                return this.blocked("oversized title");
            }
            return this.titleRate.tryAcquire(MAX_TITLES_PER_SECOND) ? packet : this.blocked("title spam");
        }

        if (packet instanceof ClientboundTabListPacket tab && (PayloadGuard.oversized(tab.header()) || PayloadGuard.oversized(tab.footer()))) {
            this.clamped("oversized tab list", "oversized tab list");
            return new ClientboundTabListPacket(
                    PayloadGuard.oversized(tab.header()) ? Component.empty() : tab.header(),
                    PayloadGuard.oversized(tab.footer()) ? Component.empty() : tab.footer());
        }
        return packet;
    }

    private int chatLimit() {
        return Math.round(this.chatPerSecond.getCurrentValue());
    }

    // ---- shared ----------------------------------------------------------------------------------------------------

    /** The text of a reason for the notification; the reason itself stays the English id of {@link #counts}. */
    private static String reasonText(String reason) {
        return switch (reason) {
            case "malformed packet" -> JelloText.t("modtext.anticrash.reason.malformedPacket", "malformed packet");
            case "invalid particles" -> JelloText.t("modtext.anticrash.reason.invalidParticles", "invalid particles");
            case "particle spam" -> JelloText.t("modtext.anticrash.reason.particleSpam", "particle spam");
            case "invalid explosion" -> JelloText.t("modtext.anticrash.reason.invalidExplosion", "invalid explosion");
            case "explosion spam" -> JelloText.t("modtext.anticrash.reason.explosionSpam", "explosion spam");
            case "huge explosion" -> JelloText.t("modtext.anticrash.reason.hugeExplosion", "huge explosion");
            case "invalid entity velocity" -> JelloText.t("modtext.anticrash.reason.invalidEntityVelocity", "invalid entity velocity");
            case "absurd entity velocity" -> JelloText.t("modtext.anticrash.reason.absurdEntityVelocity", "absurd entity velocity");
            case "invalid entity position" -> JelloText.t("modtext.anticrash.reason.invalidEntityPosition", "invalid entity position");
            case "invalid player position" -> JelloText.t("modtext.anticrash.reason.invalidPlayerPosition", "invalid player position");
            case "absurd player velocity" -> JelloText.t("modtext.anticrash.reason.absurdPlayerVelocity", "absurd player velocity");
            case "oversized screen title" -> JelloText.t("modtext.anticrash.reason.oversizedScreenTitle", "oversized screen title");
            case "oversized entity name" -> JelloText.t("modtext.anticrash.reason.oversizedEntityName", "oversized entity name");
            case "oversized sign" -> JelloText.t("modtext.anticrash.reason.oversizedSign", "oversized sign");
            case "oversized block entity data" -> JelloText.t("modtext.anticrash.reason.oversizedBlockEntityData", "oversized block entity data");
            case "oversized NBT" -> JelloText.t("modtext.anticrash.reason.oversizedNBT", "oversized NBT");
            case "invalid map data" -> JelloText.t("modtext.anticrash.reason.invalidMapData", "invalid map data");
            case "oversized map decorations" -> JelloText.t("modtext.anticrash.reason.oversizedMapDecorations", "oversized map decorations");
            case "oversized chat message" -> JelloText.t("modtext.anticrash.reason.oversizedChatMessage", "oversized chat message");
            case "title spam" -> JelloText.t("modtext.anticrash.reason.titleSpam", "title spam");
            case "chat spam" -> JelloText.t("modtext.anticrash.reason.chatSpam", "chat spam");
            case "oversized title" -> JelloText.t("modtext.anticrash.reason.oversizedTitle", "oversized title");
            case "oversized tab list" -> JelloText.t("modtext.anticrash.reason.oversizedTabList", "oversized tab list");
            case "oversized item name" -> JelloText.t("modtext.anticrash.reason.oversizedItemName", "oversized item name");
            case "oversized lore" -> JelloText.t("modtext.anticrash.reason.oversizedLore", "oversized lore");
            case "oversized book" -> JelloText.t("modtext.anticrash.reason.oversizedBook", "oversized book");
            case "deeply nested items" -> JelloText.t("modtext.anticrash.reason.deeplyNestedItems", "deeply nested items");
            default -> reason;
        };
    }

    private Packet<?> blocked(String reason) {
        this.count(reason, JelloText.t("modtext.anticrash.blocked", "Blocked {0} from server", reasonText(reason)));
        return null;
    }

    private void clamped(String reason, String what) {
        this.count(reason, JelloText.t("modtext.anticrash.blocked", "Blocked {0} from server", reasonText(what)));
    }

    private void count(String reason, String message) {
        this.counts.computeIfAbsent(reason, key -> new AtomicInteger()).incrementAndGet();
        if (this.notify.getCurrentValue()) {
            ProtectNotify.send("anticrash:" + reason, "AntiCrash", message);
        }
    }

    private static boolean finite(double... values) {
        for (double value : values) {
            if (!Double.isFinite(value)) {
                return false;
            }
        }
        return true;
    }

    private static boolean finite(Vec3 vec) {
        return vec != null && finite(vec.x, vec.y, vec.z);
    }

    private static boolean inWorld(double x, double y, double z) {
        return finite(x, y, z) && Math.abs(x) <= MAX_COORDINATE && Math.abs(y) <= MAX_COORDINATE && Math.abs(z) <= MAX_COORDINATE;
    }

    private static boolean inWorld(Vec3 vec) {
        return vec != null && inWorld(vec.x, vec.y, vec.z);
    }

    /** A one-second fixed window; touched from the Netty thread only. */
    private static final class RateWindow {
        private long windowStart;
        private int count;

        synchronized boolean tryAcquire(int limit) {
            long now = System.currentTimeMillis();
            if (now - this.windowStart >= 1000L) {
                this.windowStart = now;
                this.count = 0;
            }
            return ++this.count <= limit;
        }
    }
}
