package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.InteractionHand;

/**
 * Moves, scales and rotates the item in each hand in first person. Applied by
 * {@code mixin.pvptweaks.FirstPersonItemTweaksMixin} when the hand renderer starts a held item, in camera space, so
 * the offsets are screen directions: X right, Y up, Z away from you. Rotation and scale pivot on the hand's resting
 * place. Off, or all zero and 1.0: vanilla.
 */
public class ItemCustomizer extends TweakModule {
    /** Where {@code applyItemArmTransform} puts a right-hand item, mirrored for the left arm. */
    private static final float HAND_X = 0.56F;
    private static final float HAND_Y = -0.52F;
    private static final float HAND_Z = -0.72F;

    public ItemCustomizer() {
        super(ModuleCategory.RENDER, "ItemCustomizer", "Moves, scales and rotates held items");
        for (String hand : new String[]{"Main", "Off"}) {
            this.registerSetting(new NumberSetting<Float>(hand + " X", "Moves the " + hand.toLowerCase() + " hand item right or left", 0.0F, -1.0F, 1.0F, 0.01F));
            this.registerSetting(new NumberSetting<Float>(hand + " Y", "Moves the " + hand.toLowerCase() + " hand item up or down", 0.0F, -1.0F, 1.0F, 0.01F));
            this.registerSetting(new NumberSetting<Float>(hand + " Z", "Moves the " + hand.toLowerCase() + " hand item away or towards you", 0.0F, -1.0F, 1.0F, 0.01F));
            this.registerSetting(new NumberSetting<Float>(hand + " scale", "Size of the " + hand.toLowerCase() + " hand item", 1.0F, 0.1F, 2.0F, 0.01F));
            this.registerSetting(new NumberSetting<Integer>(hand + " rotation X", "Pitch of the " + hand.toLowerCase() + " hand item, in degrees", 0.0F, -180.0F, 180.0F, 1.0F));
            this.registerSetting(new NumberSetting<Integer>(hand + " rotation Y", "Yaw of the " + hand.toLowerCase() + " hand item, in degrees", 0.0F, -180.0F, 180.0F, 1.0F));
            this.registerSetting(new NumberSetting<Integer>(hand + " rotation Z", "Roll of the " + hand.toLowerCase() + " hand item, in degrees", 0.0F, -180.0F, 180.0F, 1.0F));
        }
    }

    @Override
    protected void publish(boolean on) {
        if (on) {
            TweakHooks.itemCustomizer = this;
        } else if (TweakHooks.itemCustomizer == this) {
            TweakHooks.itemCustomizer = null;
        }
    }

    /** Applies the hand's settings to the pose, at the start of drawing its held item. */
    public void apply(PoseStack poseStack, InteractionHand hand, HumanoidArm arm) {
        String prefix = hand == InteractionHand.MAIN_HAND ? "Main" : "Off";
        float x = this.getNumberValueBySettingName(prefix + " X");
        float y = this.getNumberValueBySettingName(prefix + " Y");
        float z = this.getNumberValueBySettingName(prefix + " Z");
        float scale = this.getNumberValueBySettingName(prefix + " scale");
        float rotX = this.getNumberValueBySettingName(prefix + " rotation X");
        float rotY = this.getNumberValueBySettingName(prefix + " rotation Y");
        float rotZ = this.getNumberValueBySettingName(prefix + " rotation Z");
        if (x == 0.0F && y == 0.0F && z == 0.0F && scale == 1.0F && rotX == 0.0F && rotY == 0.0F && rotZ == 0.0F) {
            return;
        }

        float handX = arm == HumanoidArm.RIGHT ? HAND_X : -HAND_X;
        poseStack.translate(x, y, z);
        poseStack.translate(handX, HAND_Y, HAND_Z);
        if (rotX != 0.0F) {
            poseStack.rotateDegrees(Axis.XP, rotX);
        }
        if (rotY != 0.0F) {
            poseStack.rotateDegrees(Axis.YP, rotY);
        }
        if (rotZ != 0.0F) {
            poseStack.rotateDegrees(Axis.ZP, rotZ);
        }
        if (scale != 1.0F) {
            poseStack.scale(scale, scale, scale);
        }
        poseStack.translate(-handX, -HAND_Y, -HAND_Z);
    }
}
