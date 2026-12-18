package com.mentalfrostbyte.jello.module.impl.render.projectiles;

import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Throwable items Projectiles can predict, and the simulation itself (old {@code ProjectileItems.getTraceThings}).
 * <p>
 * Fixed while porting (research 03 §9 "one gravity value for every projectile type"): each entry carries vanilla
 * 26.3's launch power, gravity and drag (bow/crossbow/trident 0.05, throwables 0.03, splash/lingering potions 0.05,
 * experience bottles 0.07, wind charges none). Added: crossbow, lingering potion, wind charge. The old 1.875 power for
 * snowballs/eggs/pearls is vanilla's 1.5 now.
 */
public enum ProjectileItems {
    BOW(Items.BOW, 3.0F, 0.05F, 0.99F, 0.3F),
    CROSSBOW(Items.CROSSBOW, 3.15F, 0.05F, 0.99F, 0.3F),
    SNOWBALL(Items.SNOWBALL, 1.5F, 0.03F, 0.99F, 0.25F),
    ENDER_PEARL(Items.ENDER_PEARL, 1.5F, 0.03F, 0.99F, 0.25F),
    EGG(Items.EGG, 1.5F, 0.03F, 0.99F, 0.25F),
    SPLASH_POTION(Items.SPLASH_POTION, 0.5F, 0.05F, 0.99F, 0.25F),
    LINGERING_POTION(Items.LINGERING_POTION, 0.5F, 0.05F, 0.99F, 0.25F),
    EXPERIENCE_BOTTLE(Items.EXPERIENCE_BOTTLE, 0.7F, 0.07F, 0.99F, 0.25F),
    TRIDENT(Items.TRIDENT, 2.5F, 0.05F, 0.99F, 0.25F),
    WIND_CHARGE(Items.WIND_CHARGE, 1.5F, 0.0F, 1.0F, 0.25F);

    private static final int MAX_STEPS = 300;

    private final Item item;
    private final float power;
    private final float gravity;
    private final float drag;
    private final float size;

    /** Results of the last {@link #getTraceThings()}: where it stopped, and what it hit (old public fields). */
    public double traceX;
    public double traceY;
    public double traceZ;
    public BlockHitResult rayTraceResult;
    public Entity hit;

    ProjectileItems(Item item, float power, float gravity, float drag, float size) {
        this.item = item;
        this.power = power;
        this.gravity = gravity;
        this.drag = drag;
        this.size = size;
    }

    public Item getItem() {
        return this.item;
    }

    public static ProjectileItems getProjectileThingyForItem(Item item) {
        for (ProjectileItems entry : values()) {
            if (entry.item == item) {
                return entry;
            }
        }
        return null;
    }

    /** Launch power for the current use: the bow scales with draw time (full draw when not drawing, as 1.16 did). */
    private float launchPower(LocalPlayer player, ItemStack stack) {
        if (this == BOW) {
            int used = player.getTicksUsingItem();
            float charge = used > 0 ? BowItem.getPowerForTime(used) : 1.0F;
            return this.power * charge;
        }
        if (this == CROSSBOW && !CrossbowItem.isCharged(stack)) {
            return 0.0F;
        }
        return this.power;
    }

    /** Simulates the shot from the interpolated eye position. Returns the points of the path, first point included. */
    public List<Vec3> getTraceThings(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        List<Vec3> points = new ArrayList<>();
        this.rayTraceResult = null;
        this.hit = null;
        float power = this.launchPower(player, stack);
        if (power <= 0.0F) {
            return points;
        }

        float yaw = (float) Math.toRadians(player.getYRot());
        float pitch = (float) Math.toRadians(player.getXRot());
        this.traceX = WorldRender.lerpX(player);
        this.traceY = WorldRender.lerpY(player) + (double) player.getEyeHeight() - 0.1F;
        this.traceZ = WorldRender.lerpZ(player);
        double motionX = -Mth.sin(yaw) * Mth.cos(pitch) * power;
        double motionY = -Mth.sin(pitch) * power;
        double motionZ = Mth.cos(yaw) * Mth.cos(pitch) * power;
        return this.simulate(player, null, motionX, motionY, motionZ, points);
    }

    /**
     * The rest of the flight of a projectile already in the air (Projectiles' "Others"), from its interpolated position
     * and its velocity, with this type's gravity, drag and size. Its owner and itself are not hit.
     */
    public List<Vec3> trace(Projectile projectile) {
        this.rayTraceResult = null;
        this.hit = null;
        this.traceX = WorldRender.lerpX(projectile);
        this.traceY = WorldRender.lerpY(projectile);
        this.traceZ = WorldRender.lerpZ(projectile);
        Vec3 motion = projectile.getDeltaMovement();
        return this.simulate(projectile, projectile.getOwner(), motion.x, motion.y, motion.z, new ArrayList<>());
    }

    /** Steps the flight from {@code traceX/Y/Z}; {@code ignore} and {@code owner} (may be null) are never hit. */
    private List<Vec3> simulate(Entity ignore, @Nullable Entity owner, double motionX, double motionY, double motionZ, List<Vec3> points) {
        Minecraft mc = Minecraft.getInstance();
        points.add(new Vec3(this.traceX, this.traceY, this.traceZ));

        int minY = mc.level.getMinY();
        for (int step = 0; step < MAX_STEPS && this.traceY > minY; step++) {
            Vec3 start = new Vec3(this.traceX, this.traceY, this.traceZ);
            Vec3 end = new Vec3(this.traceX + motionX, this.traceY + motionY, this.traceZ + motionZ);

            AABB box = new AABB(this.traceX - this.size, this.traceY - this.size, this.traceZ - this.size,
                    this.traceX + this.size, this.traceY + this.size, this.traceZ + this.size)
                    .move(motionX, motionY, motionZ).inflate(1.0);
            List<Entity> entities = mc.level.getEntities(ignore, box, EntitySelector.NO_SPECTATORS.and(entity ->
                    entity.isPickable() && entity != owner && !EspTargets.isBot(entity)
                            && entity.getBoundingBox().inflate(this.size).clip(start, end).isPresent()));
            if (!entities.isEmpty()) {
                this.hit = entities.getLast();
                break;
            }

            BlockHitResult trace = mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ignore));
            if (trace.getType() != HitResult.Type.MISS) {
                this.rayTraceResult = trace;
                this.traceX = trace.getLocation().x;
                this.traceY = trace.getLocation().y;
                this.traceZ = trace.getLocation().z;
                points.add(trace.getLocation());
                break;
            }

            this.traceX += motionX;
            this.traceY += motionY;
            this.traceZ += motionZ;
            points.add(new Vec3(this.traceX, this.traceY, this.traceZ));
            motionX *= this.drag;
            motionY *= this.drag;
            motionZ *= this.drag;
            motionY -= this.gravity;
        }

        return points;
    }
}
