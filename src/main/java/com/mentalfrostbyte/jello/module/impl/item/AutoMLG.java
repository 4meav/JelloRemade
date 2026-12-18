package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.impl.movement.Fly;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowerPriority;

import java.util.function.Predicate;

/**
 * Port of upstream {@code item/AutoMLG}: while falling more than 3 blocks with a water bucket in the hotbar, it aims
 * at the block it will land on (server rotation only), waits 3 ticks (5 with "Cubecraft") and empties the bucket.
 * <ul>
 *   <li>The bucket is used through {@code gameMode.useItem} with the aim rotation set for that call: on 26.x the use
 *       packet carries the rotation and a prediction sequence. Upstream sent the swing and use packets by hand;
 *       26.3 has no swing packet.</li>
 *   <li>Hotbar only. Upstream could also pull a bucket out of the inventory behind a {@code TODO} condition and a
 *       1.11 ViaVersion branch; that is not ported.</li>
 *   <li>Ownership note "becomes a NoFall mode": NoFall's "Water Bucket" mode ({@code WaterBucketNoFall}) is this
 *       class under another name. The standalone module stays registered until lane D decides how old "AutoMLG"
 *       configs map onto NoFall. The aim state is shared, and only the instance that started a placement drives it,
 *       so running both never places twice.</li>
 * </ul>
 * <p>Beta 5: the module is "Clutch" ("AutoMLG" is a legacy name). With no water bucket in the hotbar (or in the Nether,
 * where water evaporates), it uses the first of these it has: a powder snow bucket, slime or a hay bale (placed on the
 * landing block before the player gets there), a cobweb (placed in the space above it), a wind charge (thrown straight
 * down), a ladder (on a wall beside the player), and, falling into the void, a block under the player. Each has a
 * setting. NoFall's "Water Bucket" mode uses water only, as before. A boat is not one of them: at fall speed it comes
 * into reach about a tick before landing, and a placed boat shows up a tick later, so there is no time to board it.
 */
public class AutoMLG extends Module {
    /** Ticks since aiming started, -1 when idle. Static as upstream ({@code AutoMLG.method16421}). */
    private static int aimTicks = -1;
    /** The instance that started the current placement; the others stand by until it ends. */
    private static AutoMLG owner;

    private int bucketSlot;
    private int previousSlot;
    private BlockPos target;
    /** True for Clutch, false for NoFall's "Water Bucket" mode (water only). */
    private final boolean clutch;
    /** Ticks before another non-water clutch is tried. */
    private int wait;

    public AutoMLG() {
        this(ModuleCategory.ITEM, "Clutch", JelloText.t("module.clutch.description",
                "Saves you from a fall with water, powder snow, slime, hay, a cobweb, a wind charge, a ladder or a block"), true);
        this.addLegacyName("AutoMLG");
        this.registerSetting(new BooleanSetting("Water", JelloText.t("module.clutch.water", "Empty a water bucket on the landing block"), true));
        this.registerSetting(new BooleanSetting("Powder snow", JelloText.t("module.clutch.powdersnow", "Empty a powder snow bucket on the landing block"), true));
        this.registerSetting(new BooleanSetting("Slime and hay", JelloText.t("module.clutch.slimehay", "Put slime (no damage) or a hay bale (a fifth of it) on the landing block"), true));
        this.registerSetting(new BooleanSetting("Cobweb", JelloText.t("module.clutch.cobweb", "Put a cobweb above the landing block"), true));
        this.registerSetting(new BooleanSetting("Wind charge", JelloText.t("module.clutch.windcharge", "Throw a wind charge at the ground"), true));
        this.registerSetting(new BooleanSetting("Ladder", JelloText.t("module.clutch.ladder", "Put a ladder on a wall beside you"), true));
        this.registerSetting(new BooleanSetting("Void block", JelloText.t("module.clutch.voidblock", "Falling into the void, put a block under you"), true));
    }

    /** For the NoFall "Water Bucket" mode. */
    protected AutoMLG(ModuleCategory category, String name, String description) {
        this(category, name, description, false);
    }

    private AutoMLG(ModuleCategory category, String name, String description, boolean clutch) {
        super(category, name, description);
        this.clutch = clutch;
        this.registerSetting(new BooleanSetting("Cubecraft", "Cubecraft bypass", true));
    }

    /**
     * True while AutoMLG or the NoFall "Water Bucket" mode aims and places water; Jesus then lets the player fall into
     * the liquid.
     */
    public static boolean isPlacing() {
        return aimTicks >= 0;
    }

    @Override
    public void onEnable() {
        this.release();
    }

    @Override
    public void onDisable() {
        this.release();
    }

    private void release() {
        if (owner == null || owner == this) {
            aimTicks = -1;
            owner = null;
        }

        this.target = null;
        this.wait = 0;
    }

    private boolean isOwner() {
        return owner == this;
    }

    /** Stops horizontal drift while aiming, so the block under the player stays the target. */
    @EventTarget
    public void onMove(EventMove event) {
        if (aimTicks > 0 && this.isOwner() && !mc.player.onGround()) {
            MovementUtil.setMotion(event, 0.0);
        }
    }

    @EventTarget
    @LowerPriority
    public void onMotion(EventMotion event) {
        if (!mc.gameMode.canHurtPlayer() || aimTicks >= 0 && !this.isOwner()) {
            return;
        }

        if (event.isPre() && aimTicks >= 0) {
            aimTicks++;
            this.aim(event, this.target);
        }

        if (aimTicks == (this.getBooleanValueFromSettingName("Cubecraft") ? 5 : 3)) {
            this.useBucket(event.getYaw(), event.getPitch());
            aimTicks = -1;
            owner = null;
            this.target = null;
            mc.player.getInventory().setSelectedSlot(this.previousSlot);
        }

        if (Client.getInstance().isModuleEnabled(Fly.class) || mc.player.onGround()) {
            return;
        }
        int slot = this.findBucket();
        if (slot == -1 && this.clutch && aimTicks == -1 && !event.isPre()) {
            this.clutchWithoutWater();
            return;
        }
        if (slot == -1 || mc.player.fallDistance <= 3.0F) {
            return;
        }

        BlockPos landing = this.findLanding();
        if (landing == null) {
            return;
        }

        if (event.isPre() && aimTicks == -1) {
            this.aim(event, landing);
            this.previousSlot = mc.player.getInventory().getSelectedSlot();
            mc.player.getInventory().setSelectedSlot(slot);
            this.bucketSlot = slot;
            this.target = landing;
            aimTicks = 0;
            owner = this;
        } else if (this.target != null) {
            this.useBucket(event.getYaw(), event.getPitch());
        }
    }

    private void aim(EventMotion event, BlockPos pos) {
        float[] rotation = RotationService.rotationToPos(pos.getX() + 0.5, pos.getZ() + 0.5, pos.getY() + 0.5);
        event.setYaw(rotation[0]);
        event.setPitch(rotation[1]);
    }

    /** Uses the bucket in the bucket slot with the given rotation; the camera rotation is restored afterwards. */
    private void useBucket(float yaw, float pitch) {
        Inventory inventory = mc.player.getInventory();
        if (inventory.getSelectedSlot() != this.bucketSlot) {
            inventory.setSelectedSlot(this.bucketSlot);
        }

        float realYaw = mc.player.getYRot();
        float realPitch = mc.player.getXRot();
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        try {
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        } finally {
            mc.player.setYRot(realYaw);
            mc.player.setXRot(realPitch);
        }
    }

    private int findBucket() {
        if (this.clutch && (!this.on("Water") || mc.level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, mc.player.blockPosition()))) {
            return -1;
        }
        return hotbarSlot(stack -> stack.is(Items.WATER_BUCKET));
    }

    private static int hotbarSlot(Predicate<ItemStack> filter) {
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            if (filter.test(mc.player.getInventory().getItem(i))) {
                return i;
            }
        }

        return -1;
    }

    private boolean on(String setting) {
        return this.getBooleanValueFromSettingName(setting);
    }

    /**
     * Clutch without water, after the movement packet. Falling more than 3 blocks: blocks are placed while the player
     * is still above the space they take (two ticks of fall ahead, within reach); a wind charge is thrown when the
     * ground is that close; a ladder goes in the player's block on the last tick before landing. Falling into the
     * void: a block under the player, against the edge they came off.
     */
    private void clutchWithoutWater() {
        if (this.wait > 0) {
            this.wait--;
        }
        Vec3 motion = mc.player.getDeltaMovement();
        if (motion.y >= 0.0 || this.wait > 0) {
            return;
        }
        double feet = mc.player.getY();
        BlockPos next = this.closestLanding(motion, motion.y, null);
        BlockPos soon = this.closestLanding(motion, motion.y * 2.0 - 1.0, null);
        if (soon == null) {
            if (this.on("Void block") && this.overVoid()) {
                this.placeAt(mc.player.blockPosition().below(), ItemModuleUtil::isPlaceableBlock);
            }
            return;
        }
        if (mc.player.fallDistance <= 3.0F) {
            return;
        }
        BlockPos space = soon.above();
        boolean above = feet >= soon.getY() + 2.0; // the player is not in the space yet
        if (above && this.on("Powder snow") && this.placeOn(soon, stack -> stack.is(Items.POWDER_SNOW_BUCKET))
                || above && this.on("Slime and hay") && (this.placeOn(soon, stack -> stack.is(Items.SLIME_BLOCK))
                        || this.placeOn(soon, stack -> stack.is(Items.HAY_BLOCK)))
                || this.on("Cobweb") && this.placeOn(soon, stack -> stack.is(Items.COBWEB))) {
            this.wait = 10;
        } else if (next == null && this.on("Wind charge") && this.use(stack -> stack.is(Items.WIND_CHARGE), 90.0F)) {
            // Two ticks out: the charge is faster than the player, so it bursts on the ground while they are still in
            // the air, and the server then counts their fall damage from where the burst hit them.
            this.wait = 10;
        } else if (next != null && this.on("Ladder") && this.ladder(BlockPos.containing(mc.player.position()))) {
            this.wait = 10;
        }
    }

    /** Places a block from the hotbar on top of {@code landing}, clicking its top face; the slot is put back. */
    private boolean placeOn(BlockPos landing, Predicate<ItemStack> filter) {
        BlockPos space = landing.above();
        if (!mc.level.getBlockState(space).canBeReplaced()) {
            return false;
        }
        Vec3 hit = BlockPlacer.faceCentre(landing, Direction.UP);
        if (hit.distanceTo(mc.player.getEyePosition()) > mc.player.blockInteractionRange()) {
            return false;
        }
        return this.withSlot(filter, () -> BlockPlacer.place(mc, mc.player, new BlockPlacer.Target(space, landing, Direction.UP, hit)));
    }

    /** Places a block at {@code pos} against any face next to it; the slot is put back. */
    private boolean placeAt(BlockPos pos, Predicate<ItemStack> filter) {
        if (!WorldActions.canPlaceAt(mc.level, pos)) {
            return false;
        }
        BlockPlacer.Target target = BlockPlacer.find(mc.level, mc.player.getEyePosition(), pos, mc.player.blockInteractionRange(), false);
        return target != null && this.withSlot(filter, () -> BlockPlacer.place(mc, mc.player, target));
    }

    /** A ladder in {@code pos}, on a wall beside it that can hold one. */
    private boolean ladder(BlockPos pos) {
        if (!mc.level.getBlockState(pos).canBeReplaced()) {
            return false;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos wall = pos.relative(side);
            if (mc.level.getBlockState(wall).isFaceSturdy(mc.level, wall, side.getOpposite())) {
                Vec3 hit = BlockPlacer.faceCentre(wall, side.getOpposite());
                if (hit.distanceTo(mc.player.getEyePosition()) <= mc.player.blockInteractionRange()) {
                    return this.withSlot(stack -> stack.is(Items.LADDER),
                            () -> BlockPlacer.place(mc, mc.player, new BlockPlacer.Target(pos, wall, side.getOpposite(), hit)));
                }
            }
        }
        return false;
    }

    /** Uses a hotbar item facing straight down ({@code pitch} 90) or as given; the slot is put back. */
    private boolean use(Predicate<ItemStack> filter, float pitch) {
        return this.withSlot(filter, () -> WorldActions.useItemFacing(mc.player, mc.player.getYRot(), pitch));
    }

    /** True when there is nothing but air from the player's feet down to the bottom of the world. */
    private boolean overVoid() {
        BlockPos.MutableBlockPos pos = mc.player.blockPosition().mutable();
        for (int y = pos.getY(); y >= mc.level.getMinY(); y--) {
            pos.setY(y);
            if (!mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty() || !mc.level.getFluidState(pos).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** Selects the first hotbar stack matching {@code filter}, runs {@code use}, and selects the old slot again. */
    private boolean withSlot(Predicate<ItemStack> filter, java.util.function.BooleanSupplier use) {
        int slot = hotbarSlot(filter);
        if (slot == -1) {
            return false;
        }
        Inventory inventory = mc.player.getInventory();
        int previous = inventory.getSelectedSlot();
        inventory.setSelectedSlot(slot);
        try {
            return use.getAsBoolean();
        } finally {
            inventory.setSelectedSlot(previous);
        }
    }

    /** The block the player lands on next tick, else the tick after; the closest one to the landing point wins. */
    private BlockPos findLanding() {
        Vec3 motion = mc.player.getDeltaMovement();
        BlockPos best = this.closestLanding(motion, motion.y, null);
        return best != null ? best : this.closestLanding(motion, motion.y - 1.0, null);
    }

    private BlockPos closestLanding(Vec3 motion, double dy, BlockPos best) {
        AABB box = mc.player.getBoundingBox().expandTowards(motion.x, 0.0, motion.z).move(0.0, dy, 0.0);
        for (VoxelShape shape : mc.level.getBlockCollisions(mc.player, box)) {
            BlockPos pos = BlockPos.containing(shape.bounds().getCenter());
            if (BlockUtil.isValidBlockPosition(pos) && pos.getY() + 1 < mc.player.getY()
                    && (best == null || this.landingDistance(best, motion) > this.landingDistance(pos, motion))) {
                best = pos;
            }
        }

        return best;
    }

    private double landingDistance(BlockPos pos, Vec3 motion) {
        return mc.player.distanceToSqr(pos.getX() + 0.5 - motion.x, pos.getY() + 1, pos.getZ() + 0.5 - motion.z);
    }
}
