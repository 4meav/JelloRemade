package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.safety.MobWatch;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Random;

/**
 * Hits one mob that blocks the way or attacks the player (CR-B5-AI-MOBS): stands its ground, turns to it, and attacks
 * with the best weapon in the hotbar whenever the swing is charged and the crosshair is on that mob. It never goes
 * after a mob. The job waits meanwhile. Client thread only.
 */
public final class Fighter {
    /** Vanilla's reach for hitting a mob in survival. */
    public static final double REACH = 3.0;
    /** The mob is out of reach this long (knocked back for good, or it shoots from afar): carry on with the job. */
    static final int AWAY_TICKS = 25;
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
    private int spared = -1;
    private int previous = -1;
    private int ticks;
    private int away;

    public boolean busy() {
        return this.target != null;
    }

    public @Nullable Mob target() {
        return this.target;
    }

    /** A fight with {@code mob} already ran its whole time without killing it. */
    public boolean gaveUpOn(Mob mob) {
        return mob.getId() == this.spared;
    }

    /** A new job: every mob counts again. */
    public void forget() {
        this.spared = -1;
    }

    /** @param toolFloor uses left at which a weapon counts as worn and stays in its slot */
    public void start(LocalPlayer player, Mob target, MobWatch watch, int toolFloor) {
        this.target = target;
        this.watch = watch;
        this.toolFloor = toolFloor;
        this.ticks = 0;
        this.away = 0;
        Inventory inventory = player.getInventory();
        this.previous = inventory.getSelectedSlot();
        inventory.setSelectedSlot(weapon(inventory, toolFloor, !this.bystanders(player, target)));
    }

    /** One tick; false once it is over (the mob is dead, gone or out of reach for a while). */
    public boolean tick(LocalPlayer player, InputDriver input, Turner.Mode turning) {
        Minecraft mc = Minecraft.getInstance();
        Mob mob = this.target;
        if (mob == null || this.watch == null) {
            return false;
        }
        double distance = MobWatch.distance(player, mob);
        this.away = distance > REACH ? this.away + 1 : 0;
        if (mc.gameMode == null || mob.isRemoved() || !mob.isAlive() || over(++this.ticks, this.away)) {
            if (this.ticks > MAX_TICKS) {
                this.spared = mob.getId();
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
        input.drive(player, this.intent, this.turner.yaw(), this.turner.pitch());
        boolean onTarget = mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == mob;
        if (strikes(onTarget, distance, player.getAttackStrengthScale(0.5f))) {
            if (player.getMainHandItem().is(ItemTags.SWORDS) && this.bystanders(player, mob)) {
                // Somebody stepped in: the next swing must not sweep.
                player.getInventory().setSelectedSlot(weapon(player.getInventory(), this.toolFloor, false));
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

    /** The hotbar slot that hits hardest; without swords when a sweep would hit somebody; the held slot wins ties. */
    private static int weapon(Inventory inventory, int toolFloor, boolean swords) {
        int selected = inventory.getSelectedSlot();
        int best = -1;
        float most = -1;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            int slot = (selected + i) % Inventory.getSelectionSize();
            ItemStack stack = inventory.getItem(slot);
            if (!swords && stack.is(ItemTags.SWORDS) || !ToolPicker.usable(stack, toolFloor)) {
                continue;
            }
            float score = ItemModuleUtil.weaponScore(stack);
            if (score > most) {
                best = slot;
                most = score;
            }
        }
        return best < 0 ? selected : best;
    }
}
