package com.mentalfrostbyte.jello.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The equipped pet: a client-side point that trails the local player (behind and to the left, catching up with a
 * spring, jumping to them when far), drawn in the world each frame. It is not an entity, so no server or other player
 * knows it exists. Hidden while the player is in PvP combat ({@link CosmeticsClient#inCombat}), dead or a spectator.
 */
final class PetFollower {
    private static @Nullable Vec3 pos;
    private static Vec3 prevPos = Vec3.ZERO;
    private static float yaw;
    private static float prevYaw;
    /** 0..1: how fast it is walking, for the walk and hop animations. */
    private static float moving;
    private static double groundY;

    private PetFollower() {
    }

    static void reset() {
        pos = null;
    }

    /** Client tick: steps the pet towards its spot beside the player. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Cosmetic pet = CosmeticStore.equipped(CosmeticCategory.PETS);
        if (player == null || pet == null || !CosmeticsClient.active()) {
            pos = null;
            return;
        }
        if (player.onGround() || player.isInWater() || pos == null) {
            groundY = player.getY();
        }

        float bodyYaw = player.yBodyRot;
        double rad = Math.toRadians(bodyYaw);
        // Facing yaw Y, forward is (-sin Y, cos Y) and left is (cos Y, sin Y): one block left, a block behind.
        double left = 1.0;
        double behind = 1.1;
        double ox = Math.cos(rad) * left + Math.sin(rad) * behind;
        double oz = Math.sin(rad) * left - Math.cos(rad) * behind;
        boolean flies = CosmeticModels.flies(pet);
        double y = flies ? player.getY() + 1.1 : groundY;
        Vec3 target = new Vec3(player.getX() + ox, y, player.getZ() + oz);

        if (pos == null || pos.distanceToSqr(target) > 14.0 * 14.0 || pos.distanceToSqr(player.position()) > 18.0 * 18.0) {
            pos = target;
            prevPos = target;
            yaw = prevYaw = bodyYaw;
            moving = 0.0F;
            return;
        }

        prevPos = pos;
        prevYaw = yaw;
        Vec3 delta = target.subtract(pos);
        double flat = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        Vec3 next = pos;
        if (flat > 0.12) {
            double speed = Math.min(flat, Math.max(0.08, flat * 0.22));
            next = next.add(delta.x / flat * speed, 0.0, delta.z / flat * speed);
            float heading = (float) (Mth.atan2(delta.z, delta.x) * Mth.RAD_TO_DEG) - 90.0F;
            yaw = Mth.approachDegrees(yaw, heading, 18.0F);
            moving = Mth.approach(moving, (float) Math.min(1.0, speed / 0.25), 0.25F);
        } else {
            yaw = Mth.approachDegrees(yaw, bodyYaw, 6.0F);
            moving = Mth.approach(moving, 0.0F, 0.2F);
        }
        next = new Vec3(next.x, Mth.lerp(0.35, next.y, target.y), next.z);
        pos = next;
    }

    /** Level render: submits the pet at its interpolated spot. */
    static void render(LevelRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Cosmetic pet = CosmeticStore.equipped(CosmeticCategory.PETS);
        if (pos == null || player == null || pet == null || !CosmeticsClient.active() || player.isSpectator() || !player.isAlive()
                || CosmeticsClient.inCombat()) {
            return;
        }
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 at = prevPos.lerp(pos, partialTick);
        float time = (player.tickCount + partialTick) / 20.0F;
        float bodyYaw = Mth.rotLerp(partialTick, prevYaw, yaw);
        Vec3 camera = context.levelState().cameraRenderState.pos;
        if (camera == null) {
            return;
        }

        float lift;
        if (CosmeticModels.flies(pet)) {
            lift = Mth.sin(time * 2.0F) * 0.12F;
        } else if ("slime".equals(pet.model())) {
            // Hops as it goes, and now and then while waiting.
            float rate = 2.6F + moving * 3.0F;
            float hop = Math.abs(Mth.sin(time * rate));
            lift = moving > 0.05F ? hop * 0.28F * Math.max(0.4F, moving) : (Mth.sin(time * 0.9F) > 0.85F ? hop * 0.18F : 0.0F);
        } else {
            lift = 0.0F;
        }

        int light = LightCoordsUtil.getLightCoords(player.level(), BlockPos.containing(at.x, at.y + 0.25, at.z));
        PoseStack poseStack = context.poseStack();
        poseStack.pushPose();
        poseStack.translate(at.x - camera.x, at.y - camera.y + lift, at.z - camera.z);
        poseStack.rotateDegrees(Axis.YP, 180.0F - bodyYaw);
        // As living entities: flip into model space (y down, the face towards -z), one pixel a unit.
        poseStack.scale(-1.0F / 16.0F, -1.0F / 16.0F, 1.0F / 16.0F);
        float walk = moving;
        CosmeticsLayer.submit(poseStack, context.submitNodeCollector(), false, light, m -> CosmeticModels.pet(m, pet, time, walk));
        CosmeticsLayer.submit(poseStack, context.submitNodeCollector(), true, light, m -> CosmeticModels.petTranslucent(m, pet, time));
        poseStack.popPose();
    }
}
