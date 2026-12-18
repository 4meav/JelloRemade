package com.mentalfrostbyte.jello.module.impl.gui.b5screens;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.impl.jello.b5screens.DeathRecapScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Death Recap (beta 5, board 04): on the death screen, who or what killed you, your last hits with the health each took,
 * how long you lived, totems popped, armour left, and where you died.
 * <p>Everything comes from packets the game already gets: the damage events of your own player (who, with what), your
 * health updates (how much), the critical-hit animation, the totem event, and the kill packet that opens the death screen.
 * Nothing is scanned per tick; the tick only counts the time alive, keeps the peak of a fall, and settles a hit whose
 * health update never came. The screen side is {@link DeathRecapScreen}.
 */
public class DeathRecap extends Module {
    /** Hits kept per life; the card shows the newest four. */
    private static final int KEPT = 8;
    static final int SHOWN = 4;
    /** A hit with no health update after this long took nothing (or only absorption). */
    private static final int SETTLE_TICKS = 10;

    private final Deque<Hit> hits = new ArrayDeque<>();
    private int aliveTicks;
    private int totems;
    private float fallPeak;
    /**
     * Health as the server last said, and absorption as last seen: the game applies a health update before the tasks
     * queued here run, so the player's own health may already be past the hit being read.
     */
    private float knownHealth = Float.NaN;
    private float knownAbsorption;
    private int fallPeakAt;
    /** The highest Y since the player last stood on something. */
    private double airTop = -Double.MAX_VALUE;
    /** The player who died, until the game makes the next one (respawn). */
    private @Nullable LocalPlayer deadPlayer;
    private @Nullable Recap recap;

    public DeathRecap() {
        super(ModuleCategory.GUI, "DeathRecap", "Who killed you, your last hits and where, on the death screen");
        DeathRecapScreen.install();
    }

    /** One hit taken. {@link #damage} is NaN until the health update says how much it took. */
    public static final class Hit {
        final int tick;
        final @Nullable String who;
        /** The weapon of a hit in hand (shown on the hit's line). */
        final @Nullable String weapon;
        final @Nullable String projectile;
        final @Nullable String cause;
        /** What the attacker held, its best enchantment, and how far it was: the killer's line. */
        final @Nullable String held;
        final @Nullable String enchantment;
        final float distance;
        final @Nullable UUID playerId;
        final @Nullable EntityType<?> attackerType;
        final float healthBefore;
        final float absorptionBefore;
        boolean critical;
        float damage = Float.NaN;

        Hit(int tick, @Nullable String who, @Nullable String weapon, @Nullable String projectile, @Nullable String cause,
            @Nullable String held, @Nullable String enchantment, float distance, @Nullable UUID playerId,
            @Nullable EntityType<?> attackerType, float healthBefore, float absorptionBefore) {
            this.tick = tick;
            this.who = who;
            this.weapon = weapon;
            this.projectile = projectile;
            this.cause = cause;
            this.held = held;
            this.enchantment = enchantment;
            this.distance = distance;
            this.playerId = playerId;
            this.attackerType = attackerType;
            this.healthBefore = healthBefore;
            this.absorptionBefore = absorptionBefore;
        }

        public String text() {
            return RecapText.hit(this.who, this.weapon, this.projectile, this.cause, this.critical);
        }

        /** NaN while the server has not said yet. */
        public float damage() {
            return this.damage;
        }

        public int tick() {
            return this.tick;
        }
    }

    /**
     * What the death screen shows, taken when the server says you died. The hits are the live objects, so the killing
     * blow's health, which comes after the kill packet, still lands on the card.
     */
    public record Recap(String header, @Nullable String detail, @Nullable UUID face, @Nullable EntityType<?> faceType,
                        List<Hit> hits, int deathTick, int aliveTicks, int totems, @Nullable Integer armour, BlockPos pos,
                        ResourceKey<Level> dimension) {
    }

    /** The recap to draw on the death screen, or null (module off or locked, or no death seen). */
    public static @Nullable Recap shown() {
        // The module of the mode in use (Jello and Jello Legit each build their own).
        Client client = Client.getInstance();
        DeathRecap module = client != null ? client.getModule(DeathRecap.class) : null;
        if (module == null || !module.isEnabled() || module.deadPlayer == null || module.deadPlayer != mc.player) {
            return null;
        }
        return module.recap;
    }

    @Override
    public void onDisable() {
        this.reset();
    }

    private void reset() {
        this.hits.clear();
        this.aliveTicks = 0;
        this.totems = 0;
        this.fallPeak = 0.0F;
        this.airTop = -Double.MAX_VALUE;
        this.knownHealth = Float.NaN;
        this.knownAbsorption = 0.0F;
        this.deadPlayer = null;
        this.recap = null;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        if (this.deadPlayer != null) {
            if (player != this.deadPlayer && player.isAlive()) {
                // Respawned: the game made a new player, and a new life starts.
                this.reset();
            }
            return;
        }
        if (!player.isAlive()) {
            return;
        }
        this.aliveTicks++;
        if (Float.isNaN(this.knownHealth)) {
            this.knownHealth = player.getHealth();
        }
        this.knownAbsorption = player.getAbsorptionAmount();
        // How far the last fall went: from the highest point in the air to where it landed (fallDistance alone is a
        // tick short when the landing is read).
        boolean grounded = player.onGround() || player.isInWater() || player.onClimbable();
        if (!grounded) {
            this.airTop = Math.max(this.airTop, player.getY());
        } else if (this.airTop - player.getY() >= 1.0) {
            this.fallPeak = (float) (this.airTop - player.getY());
            this.fallPeakAt = this.aliveTicks;
        }
        if (grounded) {
            this.airTop = player.getY();
        }
        if (player.fallDistance > 0.0) {
            this.fallPeak = Math.max(this.fallPeak, (float) player.fallDistance);
            this.fallPeakAt = this.aliveTicks;
        } else if (this.aliveTicks - this.fallPeakAt > 20) {
            this.fallPeak = 0.0F;
        }
        // A hit the health never answered: absorption took it, or nothing did.
        Iterator<Hit> it = this.hits.iterator();
        while (it.hasNext()) {
            Hit hit = it.next();
            if (Float.isNaN(hit.damage) && this.aliveTicks - hit.tick > SETTLE_TICKS) {
                float absorbed = hit.absorptionBefore - player.getAbsorptionAmount();
                if (absorbed > 0.01F) {
                    hit.damage = absorbed;
                } else {
                    it.remove();
                }
            }
        }
    }

    @EventTarget
    public void onPacket(EventReceivePacket event) {
        if (event.cancelled) {
            return;
        }
        // Netty thread: everything is read on the game thread, after the game has applied the packet itself.
        Packet<?> packet = event.getPacket();
        if (packet instanceof ClientboundDamageEventPacket damage) {
            mc.execute(() -> this.damaged(damage));
        } else if (packet instanceof ClientboundSetHealthPacket health) {
            float value = health.getHealth();
            mc.execute(() -> this.health(value));
        } else if (packet instanceof ClientboundAnimatePacket animate && animate.getAction() == ClientboundAnimatePacket.CRITICAL_HIT) {
            int id = animate.getId();
            mc.execute(() -> this.critical(id));
        } else if (packet instanceof ClientboundEntityEventPacket entityEvent && entityEvent.getEventId() == EntityEvent.PROTECTED_FROM_DEATH) {
            mc.execute(() -> this.totem(entityEvent));
        } else if (packet instanceof ClientboundPlayerCombatKillPacket kill) {
            mc.execute(() -> this.died(kill));
        } else if (packet instanceof ClientboundLoginPacket) {
            mc.execute(this::reset);
        }
    }

    private void damaged(ClientboundDamageEventPacket packet) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || packet.entityId() != player.getId() || this.deadPlayer != null) {
            return;
        }
        DamageSource source = packet.getSource(level);
        Entity attacker = source.getEntity();
        Entity direct = source.getDirectEntity();
        String who = attacker != null ? attacker.getName().getString() : null;
        String weapon = null;
        String projectile = null;
        String cause = null;
        String held = null;
        String enchantment = null;
        if (attacker instanceof LivingEntity living) {
            ItemStack hand = living.getMainHandItem();
            if (!hand.isEmpty()) {
                held = hand.getHoverName().getString();
                enchantment = bestEnchantment(hand);
            }
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            projectile = JelloText.t("b5screens.recap.explosion", "Explosion");
        } else if (source.is(DamageTypes.FALL)) {
            cause = this.fallPeak >= 1.0F
                    ? JelloText.t("b5screens.recap.fell", "Fell {0} blocks", Math.round(this.fallPeak))
                    : JelloText.t("b5screens.recap.fall", "Fall");
        } else if (direct != null && direct != attacker) {
            projectile = direct.getName().getString();
        } else if (attacker != null) {
            weapon = held;
        } else {
            cause = causeOf(source.typeHolder());
        }
        float distance = attacker != null && attacker != player ? player.distanceTo(attacker) : -1.0F;
        UUID playerId = attacker instanceof Player other ? other.getUUID() : null;
        EntityType<?> type = attacker != null && attacker != player ? attacker.getType() : null;
        this.hits.addLast(new Hit(this.aliveTicks, who, weapon, projectile, cause, held, enchantment, distance, playerId, type,
                Float.isNaN(this.knownHealth) ? player.getHealth() : this.knownHealth, this.knownAbsorption));
        while (this.hits.size() > KEPT) {
            this.hits.removeFirst();
        }
    }

    private void health(float health) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        float before = Float.isNaN(this.knownHealth) ? health : this.knownHealth;
        this.knownHealth = health;
        Hit pending = this.latestPending();
        if (pending == null) {
            return;
        }
        float lost = before - health + Math.max(0.0F, pending.absorptionBefore - player.getAbsorptionAmount());
        if (lost > 0.01F) {
            pending.damage = lost;
        }
    }

    private @Nullable Hit latestPending() {
        Iterator<Hit> it = this.hits.descendingIterator();
        while (it.hasNext()) {
            Hit hit = it.next();
            if (Float.isNaN(hit.damage)) {
                return hit;
            }
        }
        return null;
    }

    private void critical(int entityId) {
        LocalPlayer player = mc.player;
        Hit last = this.hits.peekLast();
        if (player != null && entityId == player.getId() && last != null && this.aliveTicks - last.tick <= 2) {
            last.critical = true;
        }
    }

    private void totem(ClientboundEntityEventPacket packet) {
        LocalPlayer player = mc.player;
        if (player != null && mc.level != null && packet.getEntity(mc.level) == player && this.deadPlayer == null) {
            this.totems++;
        }
    }

    private void died(ClientboundPlayerCombatKillPacket packet) {
        LocalPlayer player = mc.player;
        if (player == null || packet.playerId() != player.getId() || this.deadPlayer == player) {
            return;
        }
        this.deadPlayer = player;
        Hit last = this.hits.peekLast();
        if (last != null && Float.isNaN(last.damage)) {
            // The killing blow took everything left; its health update comes after this packet, and says the same.
            float left = Float.isNaN(this.knownHealth) ? last.healthBefore : this.knownHealth;
            last.damage = (left > 0.01F ? left : last.healthBefore) + last.absorptionBefore;
        }
        List<Hit> shown = new ArrayList<>();
        Iterator<Hit> it = this.hits.descendingIterator();
        while (it.hasNext() && shown.size() < SHOWN) {
            Hit hit = it.next();
            if (!Float.isNaN(hit.damage) || hit == last) {
                shown.add(hit);
            }
        }
        String header;
        String detail = null;
        if (last != null && last.who != null) {
            header = JelloText.t("b5screens.recap.killedBy", "Killed by {0}", last.who);
            String with = RecapText.killedWith(last.held, last.enchantment, last.distance);
            detail = with.isEmpty() ? null : with;
        } else {
            String message = packet.message().getString();
            header = message.isBlank() ? JelloText.t("b5screens.recap.died", "You died") : message;
        }
        this.recap = new Recap(header, detail, last == null ? null : last.playerId, last == null ? null : last.attackerType,
                List.copyOf(shown), this.aliveTicks, this.aliveTicks, this.totems, armourLeft(player), player.blockPosition(),
                player.level().dimension());
        // The game handles its packets before the tasks queued here, so the death screen is already open: build it
        // again, now with the recap (a held death screen, DeathCam's, is built when it is shown).
        if (mc.gui.screen() instanceof DeathScreen screen) {
            screen.resize(screen.width, screen.height);
        }
    }

    private static @Nullable Integer armourLeft(LivingEntity player) {
        List<Float> pieces = new ArrayList<>();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isDamageableItem() && !stack.has(DataComponents.GLIDER)) {
                pieces.add(1.0F - (float) stack.getDamageValue() / stack.getMaxDamage());
            }
        }
        float[] values = new float[pieces.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = pieces.get(i);
        }
        return RecapText.armourLeft(values);
    }

    /** The highest enchantment on the item ("Sharpness V"), or null. */
    private static @Nullable String bestEnchantment(ItemStack stack) {
        ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        Holder<Enchantment> best = null;
        int bestLevel = 0;
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
            if (entry.getIntValue() > bestLevel) {
                best = entry.getKey();
                bestLevel = entry.getIntValue();
            }
        }
        return best == null ? null : Enchantment.getFullname(best, bestLevel).getString();
    }

    /** A hit with nobody behind it, in a few words. */
    private static String causeOf(Holder<DamageType> type) {
        if (type.is(DamageTypes.LAVA)) {
            return JelloText.t("b5screens.recap.cause.lava", "Lava");
        } else if (type.is(DamageTypes.IN_FIRE) || type.is(DamageTypes.ON_FIRE) || type.is(DamageTypes.CAMPFIRE)) {
            return JelloText.t("b5screens.recap.cause.fire", "Burning");
        } else if (type.is(DamageTypes.HOT_FLOOR)) {
            return JelloText.t("b5screens.recap.cause.hotFloor", "Magma block");
        } else if (type.is(DamageTypes.DROWN)) {
            return JelloText.t("b5screens.recap.cause.drown", "Drowning");
        } else if (type.is(DamageTypes.IN_WALL) || type.is(DamageTypes.CRAMMING)) {
            return JelloText.t("b5screens.recap.cause.wall", "Suffocating");
        } else if (type.is(DamageTypes.STARVE)) {
            return JelloText.t("b5screens.recap.cause.starve", "Starving");
        } else if (type.is(DamageTypes.CACTUS) || type.is(DamageTypes.SWEET_BERRY_BUSH)) {
            return JelloText.t("b5screens.recap.cause.prick", "Pricked");
        } else if (type.is(DamageTypes.FELL_OUT_OF_WORLD) || type.is(DamageTypes.OUTSIDE_BORDER)) {
            return JelloText.t("b5screens.recap.cause.void", "The void");
        } else if (type.is(DamageTypes.MAGIC) || type.is(DamageTypes.INDIRECT_MAGIC)) {
            return JelloText.t("b5screens.recap.cause.magic", "Magic");
        } else if (type.is(DamageTypes.WITHER)) {
            return JelloText.t("b5screens.recap.cause.wither", "Withering");
        } else if (type.is(DamageTypes.FREEZE)) {
            return JelloText.t("b5screens.recap.cause.freeze", "Freezing");
        } else if (type.is(DamageTypes.LIGHTNING_BOLT)) {
            return JelloText.t("b5screens.recap.cause.lightning", "Lightning");
        } else if (type.is(DamageTypes.FLY_INTO_WALL)) {
            return JelloText.t("b5screens.recap.cause.flyIntoWall", "Flew into a wall");
        } else if (type.is(DamageTypes.FALLING_BLOCK) || type.is(DamageTypes.FALLING_ANVIL) || type.is(DamageTypes.FALLING_STALACTITE)
                || type.is(DamageTypes.STALAGMITE)) {
            return JelloText.t("b5screens.recap.cause.block", "Falling block");
        } else if (type.is(DamageTypes.GENERIC_KILL)) {
            return JelloText.t("b5screens.recap.cause.kill", "Killed");
        }
        return JelloText.t("b5screens.recap.cause.other", "Damage");
    }
}
