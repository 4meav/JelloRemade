package com.mentalfrostbyte.jello.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A player's pet: a client-side point that trails them (behind and to the left, catching up with a spring, jumping to
 * them when far), drawn in the world each frame. It is not an entity, so no server or other player knows it exists.
 * Hidden while the local player is in PvP combat ({@link CosmeticsClient#inCombat}), and for a dead or spectating owner.
 * One follows the local player; {@link RemoteCosmetics} keeps one for each Jello user in sight.
 */
final class PetFollower {
    private static final PetFollower LOCAL = new PetFollower();

    private @Nullable Vec3 pos;
    private Vec3 prevPos = Vec3.ZERO;
    private float yaw;
    private float prevYaw;
    /** 0..1: how fast it is walking, for the walk and hop animations. */
    private float moving;
    private double groundY;

    static void reset() {
        LOCAL.pos = null;
    }

    /** Client tick: the local player's pet. */
    static void tickLocal() {
        LocalPlayer player = Minecraft.getInstance().player;
        LOCAL.tick(player, CosmeticStore.equipped(CosmeticCategory.PETS));
    }

    /** Level render: the local player's pet. */
    static void renderLocal(LevelSubmitContext context) {
        LOCAL.render(context, Minecraft.getInstance().player, CosmeticStore.equipped(CosmeticCategory.PETS));
    }

    /** Steps the pet towards its spot beside {@code owner}. */
    void tick(@Nullable Player owner, @Nullable Cosmetic pet) {
        if (owner == null || pet == null || !CosmeticsClient.active()) {
            this.pos = null;
            return;
        }
        if (owner.onGround() || owner.isInWater() || this.pos == null) {
            this.groundY = owner.getY();
        }

        float bodyYaw = owner.yBodyRot;
        double rad = Math.toRadians(bodyYaw);
        // Facing yaw Y, forward is (-sin Y, cos Y) and left is (cos Y, sin Y): one block left, a block behind.
        double left = 1.0;
        double behind = 1.1;
        double ox = Math.cos(rad) * left + Math.sin(rad) * behind;
        double oz = Math.sin(rad) * left - Math.cos(rad) * behind;
        boolean flies = CosmeticModels.flies(pet);
        double y = flies ? owner.getY() + 1.1 : this.groundY;
        Vec3 target = new Vec3(owner.getX() + ox, y, owner.getZ() + oz);

        if (this.pos == null || this.pos.distanceToSqr(target) > 14.0 * 14.0 || this.pos.distanceToSqr(owner.position()) > 18.0 * 18.0) {
            this.pos = target;
            this.prevPos = target;
            this.yaw = this.prevYaw = bodyYaw;
            this.moving = 0.0F;
            return;
        }

        this.prevPos = this.pos;
        this.prevYaw = this.yaw;
        Vec3 delta = target.subtract(this.pos);
        double flat = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        Vec3 next = this.pos;
        if (flat > 0.12) {
            double speed = Math.min(flat, Math.max(0.08, flat * 0.22));
            next = next.add(delta.x / flat * speed, 0.0, delta.z / flat * speed);
            float heading = (float) (Mth.atan2(delta.z, delta.x) * Mth.RAD_TO_DEG) - 90.0F;
            this.yaw = Mth.approachDegrees(this.yaw, heading, 18.0F);
            this.moving = Mth.approach(this.moving, (float) Math.min(1.0, speed / 0.25), 0.25F);
        } else {
            this.yaw = Mth.approachDegrees(this.yaw, bodyYaw, 6.0F);
            this.moving = Mth.approach(this.moving, 0.0F, 0.2F);
        }
        next = new Vec3(next.x, Mth.lerp(0.35, next.y, target.y), next.z);
        this.pos = next;
    }

    /** Submits the pet at its interpolated spot. */
    void render(LevelSubmitContext context, @Nullable Player owner, @Nullable Cosmetic pet) {
        Minecraft mc = Minecraft.getInstance();
        if (this.pos == null || owner == null || pet == null || !CosmeticsClient.active() || owner.isSpectator() || !owner.isAlive()
                || CosmeticsClient.inCombat()) {
            return;
        }
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 at = this.prevPos.lerp(this.pos, partialTick);
        float time = (owner.tickCount + partialTick) / 20.0F;
        float bodyYaw = Mth.rotLerp(partialTick, this.prevYaw, this.yaw);
        Vec3 camera = context.levelState().cameraRenderState.pos;
        if (camera == null) {
            return;
        }

        float lift;
        if (CosmeticModels.flies(pet)) {
            lift = Mth.sin(time * 2.0F) * 0.12F;
        } else if ("slime".equals(pet.model())) {
            // Hops as it goes, and now and then while waiting.
            float rate = 2.6F + this.moving * 3.0F;
            float hop = Math.abs(Mth.sin(time * rate));
            lift = this.moving > 0.05F ? hop * 0.28F * Math.max(0.4F, this.moving) : (Mth.sin(time * 0.9F) > 0.85F ? hop * 0.18F : 0.0F);
        } else {
            lift = 0.0F;
        }

        int light = LightCoordsUtil.getLightCoords(owner.level(), BlockPos.containing(at.x, at.y + 0.25, at.z));
        PoseStack poseStack = context.poseStack();
        poseStack.pushPose();
        poseStack.translate(at.x - camera.x, at.y - camera.y + lift, at.z - camera.z);
        poseStack.rotateDegrees(Axis.YP, 180.0F - bodyYaw);
        // As living entities: flip into model space (y down, the face towards -z), one pixel a unit.
        poseStack.scale(-1.0F / 16.0F, -1.0F / 16.0F, 1.0F / 16.0F);
        float walk = this.moving;
        CosmeticsLayer.submit(poseStack, context.submitNodeCollector(), false, light, m -> CosmeticModels.pet(m, pet, time, walk));
        CosmeticsLayer.submit(poseStack, context.submitNodeCollector(), true, light, m -> CosmeticModels.petTranslucent(m, pet, time));
        poseStack.popPose();
    }
}
