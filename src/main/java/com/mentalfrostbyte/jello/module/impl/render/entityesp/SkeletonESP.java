package com.mentalfrostbyte.jello.module.impl.render.entityesp;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * Line skeletons for players (and mannequins), optionally humanoid mobs.
 * <p>
 * The bones come from the model the entity is actually drawn with: when its body model is submitted
 * ({@link EspeRender#onModel}), the model is posed from the render state ({@code setupAnim}, as the renderer itself
 * does for its layers) and each part's joints are transformed by the submit pose, which already holds the entity's
 * camera-relative position, body rotation, crouch, swim and sleep transforms. EventRender3D then draws this frame's
 * segments camera-relative in the compat world mode. Invisible entities (no body submit) get no skeleton.
 */
public class SkeletonESP extends Module {
    /** Head, spine, shoulders, two arms, hips, two legs. */
    private static final int SEGMENTS = 8;

    public SkeletonESP() {
        super(ModuleCategory.RENDER, "SkeletonESP", "Draws the skeletons of players");
        this.registerSetting(new ColorSetting("Color", "Bone colour", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
        this.registerSetting(new NumberSetting("Width", "Line width", 1.5F, 0.5F, 5.0F, 0.5F));
        this.registerSetting(new BooleanSetting("Through Walls", "Draws bones behind blocks", true));
        this.registerSetting(new BooleanSetting("Mobs", "Also humanoid mobs (zombies, skeletons, piglins...)", false));
    }

    /** Whether {@code entity} gets a skeleton (only humanoid models are drawn). */
    public boolean isTarget(Entity entity) {
        if (entity == mc.player || entity.isInvisible()) {
            return false;
        } else if (entity instanceof Avatar) {
            return !EspTargets.isBot(entity);
        }
        return entity instanceof Mob && this.getBooleanValueFromSettingName("Mobs");
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        List<float[]> skeletons = EspeRender.skeletons();
        if (mc.player == null || skeletons.isEmpty()) {
            return;
        }
        int color = this.parseSettingValueToIntBySettingName("Color");
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        if (this.getBooleanValueFromSettingName("Through Walls")) {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
        } else {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }
        GL11.glLineWidth(this.getNumberValueBySettingName("Width") * SigmaFrame.scaleFactor);
        GL11.glColor4f((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F,
                (color >>> 24) / 255.0F);
        GL11.glBegin(GL11.GL_LINES);
        for (float[] bones : skeletons) {
            for (int i = 0; i < bones.length; i += 3) {
                GL11.glVertex3d(bones[i], bones[i + 1], bones[i + 2]);
            }
        }
        GL11.glEnd();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
    }

    /**
     * Camera-relative bone segments (6 floats each) of {@code model} posed for {@code state}; {@code pose} is the
     * submit pose of the body model (model space to camera-relative world space).
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static float[] bones(HumanoidModel<?> model, HumanoidRenderState state, Matrix4f pose) {
        ((HumanoidModel) model).setupAnim(state);
        PoseStack stack = new PoseStack();
        stack.last().pose().set(pose);
        model.root().translateAndRotate(stack);
        float[] out = new float[SEGMENTS * 6];
        int i = 0;
        // Part-local pixel coordinates (1/16 block): pivots sit at the neck, shoulders and hips.
        i = put(out, i, joint(stack, model.head, 0.0F, 0.0F), joint(stack, model.head, 0.0F, -6.0F));
        i = put(out, i, joint(stack, model.body, 0.0F, 0.0F), joint(stack, model.body, 0.0F, 12.0F));
        Vector3f rightShoulder = joint(stack, model.rightArm, -1.0F, 0.0F);
        Vector3f leftShoulder = joint(stack, model.leftArm, 1.0F, 0.0F);
        i = put(out, i, rightShoulder, leftShoulder);
        i = put(out, i, rightShoulder, joint(stack, model.rightArm, -1.0F, 10.0F));
        i = put(out, i, leftShoulder, joint(stack, model.leftArm, 1.0F, 10.0F));
        Vector3f rightHip = joint(stack, model.rightLeg, 0.0F, 0.0F);
        Vector3f leftHip = joint(stack, model.leftLeg, 0.0F, 0.0F);
        i = put(out, i, rightHip, leftHip);
        i = put(out, i, rightHip, joint(stack, model.rightLeg, 0.0F, 12.0F));
        put(out, i, leftHip, joint(stack, model.leftLeg, 0.0F, 12.0F));
        return out;
    }

    private static Vector3f joint(PoseStack stack, ModelPart part, float x, float y) {
        stack.pushPose();
        part.translateAndRotate(stack);
        Vector3f point = stack.last().pose().transformPosition(x / 16.0F, y / 16.0F, 0.0F, new Vector3f());
        stack.popPose();
        return point;
    }

    private static int put(float[] out, int i, Vector3f from, Vector3f to) {
        out[i] = from.x;
        out[i + 1] = from.y;
        out[i + 2] = from.z;
        out[i + 3] = to.x;
        out[i + 4] = to.y;
        out[i + 5] = to.z;
        return i + 6;
    }
}
