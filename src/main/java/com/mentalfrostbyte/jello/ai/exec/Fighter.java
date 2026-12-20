package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.safety.MobWatch;
import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Random;

/**
 * Hits a mob that blocks the way or attacks the player (CR-B5-AI-MOBS): turns to it and attacks with the weapon of the
 * hotbar that kills it soonest, whenever the swing is charged and the crosshair is on that mob. Between swings it steps
 * back, so the mob, whose reach is shorter, hardly gets to hit. The job waits meanwhile. Client thread only.
 */
public final class Fighter {
    /** Vanilla's reach for hitting a mob in survival. */
    public static final double REACH = 3.0;
    /** The mob is out of reach this long (knocked back, then gone elsewhere): carry on with the job. */
    static final int AWAY_TICKS = 60;
    /** Farther than this it isn't just knocked back: {@link #AWAY_TICKS} run four times as fast. */
    static final double FAR = 6;
    /** Closer than this it steps back: a zombie hits from about 1.1 blocks. */
    static final double CLOSE = 2.4;
    /** A mob that shoots is followed until it is this close. */
    static final double AT_IT = 1.8;
    /** Headings tried for a step, off the straight one. */
    private static final float[] HEADINGS = {0, 45, -45, 90, -90};
    /** Longest one fight may take: 20 s. */
    static final int MAX_TICKS = 400;
    /** Share of a full swing an attack waits for. */
    static final float CHARGED = 0.95f;

    private final Turner turner = new Turner(Turner.Mode.HUMAN, new Random());
    private final Intent intent = new Intent();
    private @Nullable Mob target;
    private @Nullable MobWatch watch;
    private int toolFloor;
    /** A mob one fight couldn't finish (nothing hurts it, or it heals): never again this job. */
    private final IntOpenHashSet spared = new IntOpenHashSet();
    private int previous = -1;
    private int ticks;
    private int away;
    /** It shoots: step up to it, not back. */
    private boolean follow;

    public boolean busy() {
        return this.target != null;
    }

    public @Nullable Mob target() {
        return this.target;
    }

    /** A fight with {@code mob} already ran its whole time without killing it. */
    public boolean gaveUpOn(Mob mob) {
        return this.spared.contains(mob.getId());
    }

    /** {@code mob} can't be fought (no way to it): never again this job. */
    public void spare(Mob mob) {
        this.spared.add(mob.getId());
    }

    /** A new job: every mob counts again. */
    public void forget() {
        this.spared.clear();
    }

    /**
     * @param follow    the mob shoots: keep up with it instead of stepping back
     * @param toolFloor uses left at which a weapon counts as worn and stays in its slot
     */
    public void start(LocalPlayer player, Mob target, boolean follow, MobWatch watch, int toolFloor) {
        this.follow = follow;
        this.target = target;
        this.watch = watch;
        this.toolFloor = toolFloor;
        this.ticks = 0;
        this.away = 0;
        this.previous = player.getInventory().getSelectedSlot();
        this.takeWeapon(player, target);
    }

    private void takeWeapon(LocalPlayer player, Mob mob) {
        player.getInventory().setSelectedSlot(weapon(player, mob.getHealth(), this.toolFloor, !this.bystanders(player, mob)));
    }

    /**
     * One tick; false once it is over (no mob left that is dead, gone or out of reach for a while).
     *
     * @param feet  the block the player stands in
     * @param world what is around, for a safe step back
     */
    public boolean tick(LocalPlayer player, InputDriver input, Turner.Mode turning, long feet, Probe world) {
        Minecraft mc = Minecraft.getInstance();
        Mob mob = this.target;
        if (mob == null || this.watch == null) {
            return false;
        }
        double distance = MobWatch.distance(player, mob);
        if (distance > REACH || !mob.isAlive() || mob.isRemoved()) {
            Mob next = this.watch.pressing(player, REACH, this::gaveUpOn);
            if (next != null && next != mob) {
                // Another one is on the player: it is the same fight.
                if (!mob.isAlive() || mob.isRemoved()) {
                    this.ticks = 0;
                }
                this.target = mob = next;
                this.follow = false;
                this.away = 0;
                distance = MobWatch.distance(player, mob);
                this.takeWeapon(player, mob);
            }
        }
        this.away = distance > REACH ? this.away + (distance > FAR ? 4 : 1) : 0;
        if (mc.gameMode == null || mob.isRemoved() || !mob.isAlive() || over(++this.ticks, this.away)) {
            if (this.ticks > MAX_TICKS) {
                this.spared.add(mob.getId());
            }
            this.stop(player, input);
            return false;
        }
        Vec3 eye = player.getEyePosition();
        AABB box = mob.getBoundingBox();
        // The eye's own height when the mob is that tall, else its upper part.
        double y = Math.clamp(eye.y, box.minY + box.getYsize() * 0.3, box.minY + box.getYsize() * 0.8);
        double dx = box.getCenter().x - eye.x;
        double dz = box.getCenter().z - eye.z;
        this.turner.setMode(turning);
        this.turner.turn(player.getYRot(), player.getXRot(), Aim.yaw(dx, dz), Aim.pitch(dx, y - eye.y, dz));
        this.intent.clear();
        if (this.follow) {
            if (distance > AT_IT) {
                this.intent.moveYaw = step(feet, Aim.yaw(dx, dz), player.getX(), player.getZ(), world);
            }
        } else if (distance < CLOSE) {
            this.intent.moveYaw = step(feet, Aim.yaw(-dx, -dz), player.getX(), player.getZ(), world);
        }
        input.drive(player, this.intent, this.turner.yaw(), this.turner.pitch());
        boolean onTarget = mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == mob;
        if (strikes(onTarget, distance, player.getAttackStrengthScale(0.5f))) {
            if (player.getMainHandItem().is(ItemTags.SWORDS) && this.bystanders(player, mob)) {
                // Somebody stepped in: the next swing must not sweep.
                this.takeWeapon(player, mob);
                return true;
            }
            mc.gameMode.attack(player, mob);
            player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
        }
        return true;
    }

    static boolean over(int ticks, int away) {
        return ticks > MAX_TICKS || away > AWAY_TICKS;
    }

    /** The way to step, as near as can be to {@code yaw}, onto safe ground; NaN to stand where there is none. */
    static float step(long feet, float yaw, double x, double z, Probe world) {
        int y = Pos.y(feet);
        for (float off : HEADINGS) {
            double rad = Math.toRadians(yaw + off);
            double dx = -Math.sin(rad);
            double dz = Math.cos(rad);
            if (safe(world, (int) Math.floor(x + dx * 0.8), y, (int) Math.floor(z + dz * 0.8))
                    && safe(world, (int) Math.floor(x + dx * 1.6), y, (int) Math.floor(z + dz * 1.6))) {
                return Aim.wrap(yaw + off);
            }
        }
        return Float.NaN;
    }

    private static boolean safe(Probe world, int x, int y, int z) {
        return clear(world.entry(x, y, z)) && clear(world.entry(x, y + 1, z)) && Nav.floor(world.entry(x, y - 1, z))
                && !Nav.has(world.entry(x, y - 1, z), Nav.F_AVOID);
    }

    private static boolean clear(int e) {
        return Nav.passable(e, false) && !Nav.has(e, Nav.F_AVOID) && !Nav.has(e, Nav.F_LAVA) && !Nav.has(e, Nav.F_WATER);
    }

    static boolean strikes(boolean onTarget, double distance, float charge) {
        return onTarget && distance <= REACH && charge >= CHARGED;
    }

    /** Lets go of the keys and takes the item held before. */
    public void stop(LocalPlayer player, InputDriver input) {
        if (this.target == null) {
            return;
        }
        this.target = null;
        this.watch = null;
        input.release();
        if (this.previous >= 0) {
            player.getInventory().setSelectedSlot(this.previous);
        }
        this.previous = -1;
    }

    /** Somebody harmless stands close to the mob: a sword's sweep would hit them too (a pet, a villager, a player, a cow). */
    private boolean bystanders(LocalPlayer player, Mob target) {
        MobWatch watch = this.watch;
        return watch != null && !player.level().getEntities(target, target.getBoundingBox().inflate(2, 1, 2),
                e -> e != player && e instanceof LivingEntity && e.isAlive() && !watch.dangerous(e)).isEmpty();
    }

    /** Ticks to kill {@code health} with charged hits of {@code damage}, {@code speed} a second. */
    static double killTicks(double damage, double speed, float health) {
        if (damage <= 0 || speed <= 0) {
            return Double.MAX_VALUE;
        }
        // A bit of a swing more, so the harder hitter wins when both need as many.
        return (Math.ceil(health / damage) - 1 + health / damage * 0.01) * 20 / speed;
    }

    /** The hotbar slot that kills soonest; without swords when a sweep would hit somebody; the held slot wins ties. */
    private static int weapon(LocalPlayer player, float health, int toolFloor, boolean swords) {
        Inventory inventory = player.getInventory();
        int selected = inventory.getSelectedSlot();
        int best = -1;
        double soonest = Double.MAX_VALUE;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            int slot = (selected + i) % Inventory.getSelectionSize();
            ItemStack stack = inventory.getItem(slot);
            if (!swords && stack.is(ItemTags.SWORDS) || !ToolPicker.usable(stack, toolFloor)) {
                continue;
            }
            ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
            int sharp = ItemModuleUtil.enchantLevel(stack, Enchantments.SHARPNESS);
            double ticks = killTicks(modifiers.compute(Attributes.ATTACK_DAMAGE, player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE),
                            EquipmentSlot.MAINHAND) + (sharp > 0 ? sharp * 0.5 + 0.5 : 0),
                    modifiers.compute(Attributes.ATTACK_SPEED, player.getAttributeBaseValue(Attributes.ATTACK_SPEED), EquipmentSlot.MAINHAND),
                    health);
            if (ticks < soonest) {
                best = slot;
                soonest = ticks;
            }
        }
        return best < 0 ? selected : best;
    }
}
