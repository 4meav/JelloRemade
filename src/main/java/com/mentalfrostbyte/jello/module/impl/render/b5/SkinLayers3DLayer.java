package com.mentalfrostbyte.jello.module.impl.render.b5;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.jspecify.annotations.Nullable;

/** Draws the 3D outer layers Skin Layers 3D took over, on the posed body parts, through the game's own model submit. */
public final class SkinLayers3DLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    public SkinLayers3DLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
        int parts = ((SkinLayersState) state).jello$skinLayers();
        if (parts == 0) {
            return;
        }
        SkinLayerMesh.Mesh mesh = SkinLayerMesh.get(state.skin);
        if (mesh == null) {
            return;
        }
        PlayerModel model = this.getParentModel();
        RenderType type = RenderTypes.entityTranslucent(state.skin.body().texturePath());
        int overlay = LivingEntityRenderer.getOverlayCoords(state, 0.0F);
        this.draw(poseStack, collector, model, model.head, (parts & SkinLayers3D.HAT) != 0 ? mesh.hat() : null, type, light, overlay);
        this.draw(poseStack, collector, model, model.body, (parts & SkinLayers3D.JACKET) != 0 ? mesh.jacket() : null, type, light, overlay);
        this.draw(poseStack, collector, model, model.rightArm, (parts & SkinLayers3D.RIGHT_SLEEVE) != 0 ? mesh.rightSleeve() : null, type, light, overlay);
        this.draw(poseStack, collector, model, model.leftArm, (parts & SkinLayers3D.LEFT_SLEEVE) != 0 ? mesh.leftSleeve() : null, type, light, overlay);
        this.draw(poseStack, collector, model, model.rightLeg, (parts & SkinLayers3D.RIGHT_PANTS) != 0 ? mesh.rightPants() : null, type, light, overlay);
        this.draw(poseStack, collector, model, model.leftLeg, (parts & SkinLayers3D.LEFT_PANTS) != 0 ? mesh.leftPants() : null, type, light, overlay);
    }

    private void draw(PoseStack poseStack, SubmitNodeCollector collector, PlayerModel model, ModelPart bodyPart, @Nullable ModelPart layer,
                      RenderType type, int light, int overlay) {
        if (layer == null || !bodyPart.visible) {
            return;
        }
        poseStack.pushPose();
        model.root().translateAndRotate(poseStack);
        bodyPart.translateAndRotate(poseStack);
        collector.submitModelPart(layer, poseStack, type, light, overlay, null);
        poseStack.popPose();
    }
}
