package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.Fly;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowerPriority;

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
 */
@InDevelopment
public class AutoMLG extends Module {
    /** Ticks since aiming started, -1 when idle. Static as upstream ({@code AutoMLG.method16421}). */
    private static int aimTicks = -1;
    /** The instance that started the current placement; the others stand by until it ends. */
    private static AutoMLG owner;

    private int bucketSlot;
    private int previousSlot;
    private BlockPos target;

    public AutoMLG() {
        this(ModuleCategory.ITEM, "AutoMLG", "Automatically places water when falling");
    }

    /** For the NoFall "Water Bucket" mode. */
    protected AutoMLG(ModuleCategory category, String name, String description) {
        super(category, name, description);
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
    }

    private boolean isOwner() {
        return owner == this;
    }

    /** Stops horizontal drift while aiming, so the block under the player stays the target. */
    @EventTarget
    public void onMove(EventMove event) {
        if (aimTicks > 0 && this.isOwner() && !mc.player.onGround()) {
            MoveEvents.setMotion(event, 0.0);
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

        int slot = this.findBucket();
        if (Client.getInstance().isModuleEnabled(Fly.class) || slot == -1 || mc.player.onGround() || mc.player.fallDistance <= 3.0F) {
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
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            if (mc.player.getInventory().getItem(i).is(Items.WATER_BUCKET)) {
                return i;
            }
        }

        return -1;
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
