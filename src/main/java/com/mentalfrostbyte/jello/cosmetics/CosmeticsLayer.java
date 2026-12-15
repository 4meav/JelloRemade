package com.mentalfrostbyte.jello.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;

/**
 * Draws the equipped hat, halo and wings on the players {@link CosmeticView} picks (the local player in third person, the
 * inventory and the Info HUD model, previews, and other Jello users), and the pet beside a preview's feet. Everything is vertex-coloured geometry on the
 * white texture ({@link CosmeticModels}), opaque parts with entity cutout and see-through parts with entity
 * translucent (neither culls, so both sides of flat shapes show). Nothing is drawn with nothing equipped.
 */
public final class CosmeticsLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    /** Wing spread of the local player, eased towards open in the air and folded on the ground. */
    private static float wingSpread;
    private static long lastWingNanos;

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

        Cosmetic hat = view.worn(CosmeticCategory.HATS);
        if (hat != null && state.headEquipment.isEmpty()) {
            poseStack.pushPose();
            model.root().translateAndRotate(poseStack);
            model.head.translateAndRotate(poseStack);
            poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            submit(poseStack, collector, false, light, m -> CosmeticModels.hat(m, hat));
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
            // Clear of the hat when one is worn, and of a helmet (the hat is hidden under one).
            float above = state.headEquipment.isEmpty() ? (hat != null ? Math.min(-12.6F, CosmeticModels.hatTop(hat) - 2.6F) : -12.6F) : -13.8F;
            poseStack.translate(0.0F, (above + bob) / 16.0F, 0.0F);
            poseStack.rotate(Axis.YP, time * 0.6F);
            poseStack.rotate(Axis.XP, 0.12F);
            poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            submit(poseStack, collector, false, LightCoordsUtil.FULL_BRIGHT, m -> CosmeticModels.halo(m, halo));
            float glow = 0.75F + 0.25F * Mth.sin(time * 3.1F);
            submit(poseStack, collector, true, LightCoordsUtil.FULL_BRIGHT, m -> CosmeticModels.haloGlow(m, halo, glow));
            poseStack.popPose();
        }

        Cosmetic wings = view.worn(CosmeticCategory.WINGS);
        if (wings != null && !state.chestEquipment.has(DataComponents.GLIDER)) {
            float spread;
            float flap;
            if (view.preview) {
                spread = view.wingSpread;
                flap = spread * 0.18F * Mth.sin(time * 2.4F);
            } else {
                spread = view == CosmeticView.PLAYER ? playerWingSpread() : view.wingSpread;
                // Open: steady flaps; folded: a slow breath.
                flap = spread * 0.32F * Mth.sin(time * 7.5F) + (1.0F - spread) * 0.03F * Mth.sin(time * 1.6F);
            }
            poseStack.pushPose();
            model.root().translateAndRotate(poseStack);
            model.body.translateAndRotate(poseStack);
            poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            float s = spread;
            float f = flap;
            submit(poseStack, collector, CosmeticModels.wingsTranslucent(wings), light, m -> CosmeticModels.wings(m, wings, s, f));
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

    /** Submits one batch of geometry on the white texture. */
    static void submit(PoseStack poseStack, SubmitNodeCollector collector, boolean translucent, int light, java.util.function.Consumer<Mesh> draw) {
        collector.submitCustomGeometry(poseStack,
                translucent ? RenderTypes.entityTranslucent(CosmeticTextures.white()) : RenderTypes.entityCutout(CosmeticTextures.white()),
                (pose, out) -> draw.accept(new Mesh(pose, out, light, OverlayTexture.NO_OVERLAY)));
    }

    private static float playerWingSpread() {
        LocalPlayer player = Minecraft.getInstance().player;
        boolean open = player != null && (!player.onGround() && !player.isInWater() && !player.onClimbable() || player.getAbilities().flying);
        long now = System.nanoTime();
        float dt = lastWingNanos == 0L ? 0.0F : Math.min(0.1F, (now - lastWingNanos) / 1.0E9F);
        lastWingNanos = now;
        // About a quarter second either way.
        wingSpread = Mth.approach(wingSpread, open ? 1.0F : 0.0F, dt * 4.0F);
        return Emote.smooth(wingSpread);
    }
}
