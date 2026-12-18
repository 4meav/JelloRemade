package com.mentalfrostbyte.jello.module.impl.gui.jello.hud;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Danger Radar (new, {@code docs/HUD_ELEMENTS.md}): a small top-down disc for a screen corner
 * ({@link DangerRadarElement}) with the threats around you: hostile mobs, creepers (a fusing one is urgent), players
 * (not friends), projectiles on their way to you, lava and drops on your path, and low health as a red inner glow.
 * Scans once per player tick, on the client thread, from what the client already has; it sends nothing.
 * <p>
 * Other code reads the scan with {@link #currentThreats()}: lane W2 can turn a threat type into a chain trigger
 * (CR-M4-3).
 */
public class DangerRadar extends Module {
    /** What a threat is. {@link #LOW_HEALTH} is your own state, the disc's inner glow; the rest have a position. */
    public enum ThreatType {
        MOB("Mob"),
        CREEPER("Creeper"),
        PLAYER("Player"),
        PROJECTILE("Projectile"),
        LAVA("Lava"),
        DROP("Drop"),
        LOW_HEALTH("Low health");

        public final String label;

        ThreatType(String label) {
            this.label = label;
        }
    }

    /**
     * One threat.
     *
     * @param position where it is, or null for your own state (low health)
     * @param entity   the creature or projectile, or null
     * @param distance blocks from you (0 for your own state)
     * @param urgency  0..1; 0.85 and up is urgent (a fusing creeper, a projectile on its way, very low health)
     * @param pulse    0..1 swell of a fusing creeper (0 when not fusing)
     * @param name     what to call it ("Zombie", "Arrow", "Lava")
     */
    public record Threat(ThreatType type, @Nullable Vec3 position, @Nullable Entity entity, double distance, float urgency,
                         float pulse, String name) {
        public boolean directional() {
            return this.position != null;
        }

        /** Drawn red: a fusing creeper or a projectile on its way to you. */
        public boolean urgent() {
            return this.type == ThreatType.PROJECTILE || (this.type == ThreatType.CREEPER && this.pulse > 0.0F);
        }
    }

    /** Lava and drops are looked for this many blocks ahead on your path. */
    private static final int AHEAD = 5;
    /** A drop counts from this many blocks. */
    private static final int DROP_MIN = 5;
    /** Health at or under this is low (4 hearts). */
    private static final float LOW_HEALTH = 8.0F;

    private static volatile List<Threat> current = List.of();

    final NumberSetting<Float> range;
    private final BooleanSetting mobs;
    private final BooleanSetting creepers;
    private final BooleanSetting players;
    private final BooleanSetting projectiles;
    private final BooleanSetting lava;
    private final BooleanSetting drops;
    private final BooleanSetting lowHealth;
    final BooleanSetting legend;
    final BooleanSetting rotate;
    final BooleanSetting alwaysShow;

    private Map<Integer, Double> lastDistance = new HashMap<>();

    public DangerRadar() {
        super(ModuleCategory.GUI, "DangerRadar", "A small disc with the threats around you");
        this.setAvailableOnClassic(false);
        this.registerSetting(this.range = new NumberSetting<>("Range", "How far the disc reaches, in blocks", 32.0F, 8.0F, 96.0F, 4.0F));
        this.registerSetting(this.mobs = new BooleanSetting("Mobs", "Hostile mobs", true));
        this.registerSetting(this.creepers = new BooleanSetting("Creepers", "Creepers; a fusing one turns red", true));
        this.registerSetting(this.players = new BooleanSetting("Players", "Players, never your friends", true));
        this.registerSetting(this.projectiles = new BooleanSetting("Projectiles", "Arrows, tridents and fireballs on their way to you", true));
        this.registerSetting(this.lava = new BooleanSetting("Lava", "Lava next to you or on your path", true));
        this.registerSetting(this.drops = new BooleanSetting("Drops", "Drops of 5 blocks or more on your path", true));
        this.registerSetting(this.lowHealth = new BooleanSetting("Low Health", "A soft red glow when your health is low", true));
        this.registerSetting(this.legend = new BooleanSetting("Legend", "The nearest three threats beside the disc", true));
        this.registerSetting(this.rotate = new BooleanSetting("Rotate With View", "Where you look is up; off, north is up", true));
        this.registerSetting(this.alwaysShow = new BooleanSetting("Always Show", "Keep the disc on screen when nothing is near", false));
        HudRegistry.register(new DangerRadarElement(this));
    }

    /**
     * The threats of the last player tick, most urgent first; empty while Danger Radar is off or there is no world.
     * Client thread. CR-M4-3.
     */
    public static List<Threat> currentThreats() {
        DangerRadar radar = Client.getInstance() == null ? null : Client.getInstance().getModule(DangerRadar.class);
        return radar != null && radar.isEnabled() ? current : List.of();
    }

    /** The most urgent current threat of {@code type}, or null. CR-M4-3. */
    public static @Nullable Threat currentThreat(ThreatType type) {
        for (Threat threat : currentThreats()) {
            if (threat.type() == type) {
                return threat;
            }
        }
        return null;
    }

    @Override
    public void onDisable() {
        current = List.of();
        this.lastDistance.clear();
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null || mc.level == null) {
            current = List.of();
            return;
        }
        List<Threat> found = new ArrayList<>();
        this.scanEntities(found);
        this.scanTerrain(found);
        this.scanHealth(found);
        found.sort(Comparator.comparingDouble(Threat::urgency).reversed());
        current = List.copyOf(found);
    }

    // ---- creatures and projectiles ----

    private void scanEntities(List<Threat> found) {
        Player self = mc.player;
        float range = this.range.getCurrentValue();
        Map<Integer, Double> distances = new HashMap<>();
        if (!this.mobs.getCurrentValue() && !this.creepers.getCurrentValue() && !this.players.getCurrentValue()
                && !this.projectiles.getCurrentValue()) {
            this.lastDistance = distances;
            return;
        }

        Vec3 center = self.position().add(0.0, self.getBbHeight() / 2.0, 0.0);
        AABB box = self.getBoundingBox().inflate(range);
        for (Entity entity : mc.level.getEntities(self, box)) {
            if (!entity.isAlive() || entity.isSpectator()) {
                continue;
            }
            double distance = entity.distanceTo(self);
            if (distance > range) {
                continue;
            }
            Double previous = this.lastDistance.get(entity.getId());
            distances.put(entity.getId(), distance);
            // blocks per second toward you
            double closing = previous == null ? 0.0 : (previous - distance) * 20.0;
            float closeness = (float) MthCompat.clamp(1.0 - distance / range, 0.0, 1.0);

            if (entity instanceof Creeper creeper) {
                if (this.creepers.getCurrentValue()) {
                    float swell = creeper.getSwelling(1.0F);
                    boolean fusing = creeper.isIgnited() || (creeper.getSwellDir() > 0 && swell > 0.0F);
                    float urgency = fusing ? 1.0F : 0.5F + 0.3F * closeness;
                    found.add(new Threat(ThreatType.CREEPER, entity.position(), entity, distance, urgency,
                            fusing ? Math.max(0.15F, swell) : 0.0F, name(entity)));
                }
            } else if (entity instanceof Enemy && entity instanceof LivingEntity) {
                // a neutral mob (enderman, piglin) only once it is after you
                boolean neutral = entity instanceof NeutralMob;
                boolean angry = entity instanceof Mob mob && mob.isAggressive();
                if (this.mobs.getCurrentValue() && (!neutral || angry || closing > 1.5)) {
                    float urgency = 0.3F + 0.45F * closeness + (closing > 0.5 ? 0.1F : 0.0F);
                    found.add(new Threat(ThreatType.MOB, entity.position(), entity, distance, urgency, 0.0F, name(entity)));
                }
            } else if (entity instanceof Player player) {
                if (this.players.getCurrentValue() && !player.isInvisibleTo(self) && !Client.getInstance().friendManager.isFriend(player)) {
                    float urgency = 0.3F + 0.3F * closeness + (closing >= 3.5 ? 0.2F : 0.0F);
                    found.add(new Threat(ThreatType.PLAYER, entity.position(), entity, distance, urgency, 0.0F, name(entity)));
                }
            } else if (isDangerousProjectile(entity) && this.projectiles.getCurrentValue()) {
                if (entity instanceof Projectile projectile && projectile.getOwner() == self) {
                    continue;
                }
                Vec3 velocity = entity.getDeltaMovement();
                double speedSqr = velocity.lengthSqr();
                if (speedSqr < 0.01) {
                    continue; // stuck in a block
                }
                Vec3 toYou = center.subtract(entity.position());
                double ticks = toYou.dot(velocity) / speedSqr;
                if (ticks <= 0.0 || ticks > 40.0 || toYou.subtract(velocity.scale(ticks)).length() > 1.8) {
                    continue; // not coming at you
                }
                float urgency = 0.85F + 0.15F * (float) (1.0 - ticks / 40.0);
                found.add(new Threat(ThreatType.PROJECTILE, entity.position(), entity, distance, urgency, 0.0F, name(entity)));
            }
        }
        this.lastDistance = distances;
    }

    private static boolean isDangerousProjectile(Entity entity) {
        return entity instanceof AbstractArrow || entity instanceof AbstractHurtingProjectile || entity instanceof ShulkerBullet;
    }

    private static String name(Entity entity) {
        return entity.getDisplayName().getString();
    }

    // ---- terrain ----

    private void scanTerrain(List<Threat> found) {
        Player self = mc.player;
        boolean walking = !self.getAbilities().flying && !self.isFallFlying() && !self.isPassenger() && !self.isSpectator();
        if (!walking || (!this.lava.getCurrentValue() && !this.drops.getCurrentValue())) {
            return;
        }
        BlockPos feet = self.blockPosition();
        boolean lavaAhead = this.lava.getCurrentValue();
        if (lavaAhead) {
            BlockPos lavaNear = this.nearestLava(feet);
            if (lavaNear != null) {
                double distance = Math.sqrt(lavaNear.distToCenterSqr(self.position()));
                found.add(new Threat(ThreatType.LAVA, Vec3.atCenterOf(lavaNear), null, distance, 0.85F, 0.0F, JelloText.t("modtext.dangerradar.lava", "Lava")));
                lavaAhead = false;
            }
        }

        boolean dropAhead = this.drops.getCurrentValue();
        Vec3 motion = self.getDeltaMovement();
        Vec3 direction = motion.horizontalDistanceSqr() > 4.0E-4
                ? new Vec3(motion.x, 0.0, motion.z).normalize()
                : Vec3.directionFromRotation(0.0F, self.getYRot());
        for (int step = 1; step <= AHEAD && (lavaAhead || dropAhead); step++) {
            Vec3 at = self.position().add(direction.scale(step));
            BlockPos column = BlockPos.containing(at.x, self.getY(), at.z);
            if (!mc.level.hasChunkAt(column) || this.blocks(column) || this.blocks(column.above())) {
                break; // a wall: you cannot walk on this way
            }
            Vec3 point = new Vec3(column.getX() + 0.5, column.getY(), column.getZ() + 0.5);
            float near = 1.0F - (float) (step - 1) / AHEAD;
            if (lavaAhead && (mc.level.getFluidState(column).is(FluidTags.LAVA) || mc.level.getFluidState(column.below()).is(FluidTags.LAVA))) {
                found.add(new Threat(ThreatType.LAVA, point, null, step, 0.5F + 0.4F * near, 0.0F, JelloText.t("modtext.dangerradar.lava", "Lava")));
                lavaAhead = false;
            }
            if (dropAhead) {
                int fall = this.fallBelow(column);
                if (fall < 0 || fall >= DROP_MIN) {
                    float urgency = (fall < 0 ? 0.6F : 0.4F + Math.min(0.2F, fall / 60.0F)) + 0.3F * near;
                    found.add(new Threat(ThreatType.DROP, point, null, step, urgency, 0.0F, fall < 0 ? JelloText.t("modtext.dangerradar.void", "Void") : JelloText.t("modtext.dangerradar.drop", "Drop")));
                    dropAhead = false;
                }
            }
        }
    }

    /** Blocks between your feet level and the ground below {@code column}; -1 when there is none (the void). */
    private int fallBelow(BlockPos column) {
        int minY = mc.level.getMinY();
        BlockPos.MutableBlockPos pos = column.mutable();
        for (int y = column.getY() - 1; y >= minY; y--) {
            pos.setY(y);
            BlockState state = mc.level.getBlockState(pos);
            if (!state.getCollisionShape(mc.level, pos).isEmpty() || !state.getFluidState().isEmpty()) {
                return column.getY() - (y + 1);
            }
        }
        return -1;
    }

    private boolean blocks(BlockPos pos) {
        return !mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty();
    }

    /** The nearest lava within 2 blocks around and one above or below your feet. */
    private @Nullable BlockPos nearestLava(BlockPos feet) {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        Vec3 at = mc.player.position();
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 1, 2))) {
            if (mc.level.getFluidState(pos).is(FluidTags.LAVA)) {
                double distance = pos.distToCenterSqr(at);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = pos.immutable();
                }
            }
        }
        return best;
    }

    // ---- your health ----

    private void scanHealth(List<Threat> found) {
        Player self = mc.player;
        if (!this.lowHealth.getCurrentValue() || self.isCreative() || self.isSpectator()) {
            return;
        }
        float health = self.getHealth();
        if (health <= LOW_HEALTH) {
            float urgency = 0.6F + 0.4F * (1.0F - health / LOW_HEALTH);
            found.add(new Threat(ThreatType.LOW_HEALTH, null, null, 0.0, urgency, 0.0F, JelloText.t("modtext.dangerradar.lowHealth", "Low health")));
        }
    }
}
