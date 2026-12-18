package com.mentalfrostbyte.jello.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;

import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Draws the equipped hat, halo and wings on the players {@link CosmeticView} picks (the local player in third person, the
 * inventory and the Info HUD model, previews, and other Jello users), and the pet beside a preview's feet. Everything
 * is drawn on one texture ({@link CosmeticAtlas}): opaque parts as entity cut-out, see-through wings as entity
 * translucent, and the halo's glow like an enderman's eyes (lit by nothing, so it shows the same by day, at night and
 * in the Nether). Each part is one batch a player, from jobs the player's view keeps ({@link CosmeticJob}). Far away,
 * the models drop detail ({@link #FAR}) and the glow goes ({@link #NO_GLOW}). Nothing is drawn with nothing equipped.
 */
public final class CosmeticsLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    /** Squared distance (blocks) past which cosmetics draw with less detail. */
    static final double FAR = 24.0 * 24.0;
    /** Squared distance past which the halo's glow is left out. */
    static final double NO_GLOW = 48.0 * 48.0;

    public CosmeticsLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
        if (!CosmeticsClient.active() || state.isInvisible || state.isSpectator) {
            return;
        }
        CosmeticView view = CosmeticView.of(state);
        if (view == null) {
            return;
        }
        PlayerModel model = this.getParentModel();
        float time = view.preview ? view.time : state.ageInTicks / 20.0F;
        boolean far = !view.preview && state.distanceToCameraSq > FAR;
        RenderType cutout = RenderTypes.entityCutout(CosmeticTextures.atlas());

        Cosmetic hat = view.worn(CosmeticCategory.HATS);
        if (hat != null && state.headEquipment.isEmpty()) {
            poseStack.pushPose();
            model.root().translateAndRotate(poseStack);
            model.head.translateAndRotate(poseStack);
            poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            collector.submitCustomGeometry(poseStack, cutout, view.hatJob.set(CosmeticJob.Part.HAT, hat, CosmeticPass.CUTOUT, far, light));
            poseStack.popPose();
        }

        Cosmetic halo = view.worn(CosmeticCategory.HALOS);
        if (halo != null) {
            poseStack.pushPose();
            model.root().translateAndRotate(poseStack);
            // Above the head, following where it is but not its nod, bobbing and turning slowly.
            poseStack.translate(model.head.x / 16.0F, model.head.y / 16.0F, model.head.z / 16.0F);
            poseStack.rotate(Axis.YP, model.head.yRot);
            float bob = Mth.sin(time * 2.2F) * 0.55F;
            poseStack.translate(0.0F, (haloHeight(hat, !state.headEquipment.isEmpty()) + bob) / 16.0F, 0.0F);
            poseStack.rotate(Axis.YP, time * 0.6F);
            poseStack.rotate(Axis.XP, 0.12F);
            poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            collector.submitCustomGeometry(poseStack, cutout,
                    view.haloJob.set(CosmeticJob.Part.HALO, halo, CosmeticPass.CUTOUT, far, LightCoordsUtil.FULL_BRIGHT));
            if (view.preview || state.distanceToCameraSq <= NO_GLOW) {
                CosmeticJob glow = view.glowJob.set(CosmeticJob.Part.HALO, halo, CosmeticPass.GLOW, far, LightCoordsUtil.FULL_BRIGHT);
                glow.glow = 0.75F + 0.25F * Mth.sin(time * 3.1F);
                collector.submitCustomGeometry(poseStack, RenderTypes.eyes(CosmeticTextures.atlas()), glow);
            }
            poseStack.popPose();
        }

        Cosmetic wings = view.worn(CosmeticCategory.WINGS);
        if (wings != null && !state.chestEquipment.has(DataComponents.GLIDER)) {
            if (view.preview) {
                view.wings.preview(time, view.wingSpread);
            } else if (view == CosmeticView.PLAYER) {
                LocalPlayer player = Minecraft.getInstance().player;
                if (player != null) {
                    stepWings(view, player, player.getAbilities().flying);
                }
            }
            CosmeticPass pass = WingRig.pass(wings);
            CosmeticJob job = view.wingJob.set(CosmeticJob.Part.WINGS, wings, pass, far, WingRig.glows(wings) ? LightCoordsUtil.FULL_BRIGHT : light);
            WingPose pose = job.wings;
            pose.copy(view.wings.pose);
            pose.time = time;
            // Further out over a chestplate, and over a cape: folded wings lean out as far as the cape swings.
            boolean armour = state.chestEquipment.has(DataComponents.EQUIPPABLE);
            boolean cape = state.showCape && state.skin.cape() != null;
            pose.rootZ = 2.45F + (armour ? 1.0F : 0.0F) + (cape ? 1.1F : 0.0F);
            if (cape) {
                float capeAngle = (6.0F + state.capeLean / 2.0F + state.capeFlap) * Mth.DEG_TO_RAD;
                pose.lift = CosmeticAtlas.clamp(capeAngle - 0.1F, 0.0F, 0.6F) * (1.0F - pose.spread);
            }
            poseStack.pushPose();
            model.root().translateAndRotate(poseStack);
            model.body.translateAndRotate(poseStack);
            poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            RenderType type = pass == CosmeticPass.TRANSLUCENT ? RenderTypes.entityTranslucent(CosmeticTextures.atlas()) : cutout;
            collector.submitCustomGeometry(poseStack, type, job);
            poseStack.popPose();
        }

        Cosmetic pet = view.worn(CosmeticCategory.PETS);
        if (pet != null && view.preview) {
            // Beside the preview's feet (model y 24 is the ground), facing the same way as the player.
            poseStack.pushPose();
            float hop = "slime".equals(pet.model()) ? Math.abs(Mth.sin(time * 2.6F)) * 2.2F : 0.0F;
            float hover = CosmeticModels.flies(pet) ? 9.0F + Mth.sin(time * 2.0F) * 1.2F : 0.0F;
            poseStack.translate(-12.5F / 16.0F, (24.0F - hop - hover) / 16.0F, 4.0F / 16.0F);
            poseStack.rotate(Axis.YP, 0.45F);
            poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            submit(poseStack, collector, false, light, m -> CosmeticModels.pet(m, pet, time, 0.0F));
            submit(poseStack, collector, true, light, m -> CosmeticModels.petTranslucent(m, pet, time));
            poseStack.popPose();
        }
    }

    /** Where the halo floats, in head model pixels (y down): clear of the hat when one is worn, and of a helmet. */
    static float haloHeight(@Nullable Cosmetic hat, boolean helmet) {
        if (helmet) {
            return -13.8F;
        }
        return hat != null ? Math.min(-12.6F, CosmeticModels.hatTop(hat) - 2.6F) : -12.6F;
    }

    /** Steps a player's wings by what they are doing this frame. */
    static void stepWings(CosmeticView view, AbstractClientPlayer player, boolean flying) {
        float dt = view.wingStep();
        boolean water = player.isInWater();
        boolean air = flying || !player.onGround() && !water && !player.onClimbable();
        float vy = (float) (player.getY() - player.yo);
        double dx = player.getX() - player.xo, dz = player.getZ() - player.zo;
        float time = (player.tickCount + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true)) / 20.0F;
        view.wings.update(dt, time, air, flying, water, player.isSprinting(), player.isCrouching(), vy, dx * dx + dz * dz > 1.0E-4);
        view.wingSpread = view.wings.spread();
    }

    /** Submits one batch of geometry on the atlas (the pets; it allocates, and they only run where few are). */
    static void submit(PoseStack poseStack, SubmitNodeCollector collector, boolean translucent, int light, Consumer<Mesh> draw) {
        collector.submitCustomGeometry(poseStack,
                translucent ? RenderTypes.entityTranslucent(CosmeticTextures.atlas()) : RenderTypes.entityCutout(CosmeticTextures.atlas()),
                (pose, out) -> draw.accept(new Mesh((x, y, z, argb, u, v, nx, ny, nz) -> CosmeticJob.write(out, pose, light, x, y, z, argb, u, v, nx, ny, nz))));
    }
}
