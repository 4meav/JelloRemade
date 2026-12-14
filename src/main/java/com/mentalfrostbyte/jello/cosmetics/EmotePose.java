package com.mentalfrostbyte.jello.cosmetics;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * One frame of an emote: target rotations (radians, the model's own axes) for the parts an emote moves, written by
 * {@link Emote#pose} and then blended onto a player model ({@link #applyTo}) or read by the Wardrobe's stick figures.
 * Parts an emote leaves alone keep what vanilla gave them. Model axes: y points down, the face looks along -z; a
 * negative {@code xRot} raises an arm forward, a positive {@code zRot} raises the right arm out to the side (negative
 * the left).
 */
public final class EmotePose {
    public static final int HEAD = 0;
    public static final int BODY = 1;
    public static final int RIGHT_ARM = 2;
    public static final int LEFT_ARM = 3;
    public static final int RIGHT_LEG = 4;
    public static final int LEFT_LEG = 5;

    final float[][] rot = new float[6][3];
    final boolean[] set = new boolean[6];
    /** The head's values are added to where the player looks instead of replacing it. */
    boolean headAdds;
    /** The right arm points where the head looks (Point). */
    boolean armFollowsLook;
    /** Whole model down by this many model pixels (negative: up). */
    float lift;
    /** Whole model turned about the vertical axis. */
    float spin;
    /** Upper body bent forward at the hips (Bow), head and arms going with it. */
    float bend;

    void reset() {
        for (int i = 0; i < 6; i++) {
            this.set[i] = false;
            this.rot[i][0] = this.rot[i][1] = this.rot[i][2] = 0.0F;
        }
        this.headAdds = false;
        this.armFollowsLook = false;
        this.lift = 0.0F;
        this.spin = 0.0F;
        this.bend = 0.0F;
    }

    void part(int part, float x, float y, float z) {
        this.set[part] = true;
        this.rot[part][0] = x;
        this.rot[part][1] = y;
        this.rot[part][2] = z;
    }

    void head(float x, float y, float z) {
        this.part(HEAD, x, y, z);
        this.headAdds = false;
    }

    void headAdd(float x, float y, float z) {
        this.part(HEAD, x, y, z);
        this.headAdds = true;
    }

    void rightArm(float x, float y, float z) {
        this.part(RIGHT_ARM, x, y, z);
    }

    void leftArm(float x, float y, float z) {
        this.part(LEFT_ARM, x, y, z);
    }

    void arms(float x, float y, float z) {
        this.rightArm(x, -y, z);
        this.leftArm(x, y, -z);
    }

    void rightLeg(float x, float y, float z) {
        this.part(RIGHT_LEG, x, y, z);
    }

    void leftLeg(float x, float y, float z) {
        this.part(LEFT_LEG, x, y, z);
    }

    void body(float x, float y, float z) {
        this.part(BODY, x, y, z);
    }

    public boolean isSet(int part) {
        return this.set[part];
    }

    public float rot(int part, int axis) {
        return this.rot[part][axis];
    }

    public float lift() {
        return this.lift;
    }

    public float spin() {
        return this.spin;
    }

    public float bend() {
        return this.bend;
    }

    /** Blends this frame onto {@code model} after vanilla's {@code setupAnim}; {@code weight} 0 leaves it untouched. */
    public void applyTo(HumanoidModel<?> model, float weight) {
        if (!(weight > 0.0F)) {
            return;
        }
        float lookX = model.head.xRot;
        float lookY = model.head.yRot;
        if (this.set[HEAD]) {
            if (this.headAdds) {
                add(model.head, this.rot[HEAD], weight);
            } else {
                blend(model.head, this.rot[HEAD], weight);
            }
        }
        if (this.set[BODY]) {
            blend(model.body, this.rot[BODY], weight);
        }
        if (this.set[RIGHT_ARM]) {
            float[] arm = this.rot[RIGHT_ARM];
            if (this.armFollowsLook) {
                arm = new float[]{arm[0] + lookX, arm[1] + lookY, arm[2]};
            }
            blend(model.rightArm, arm, weight);
        }
        if (this.set[LEFT_ARM]) {
            blend(model.leftArm, this.rot[LEFT_ARM], weight);
        }
        if (this.set[RIGHT_LEG]) {
            blend(model.rightLeg, this.rot[RIGHT_LEG], weight);
        }
        if (this.set[LEFT_LEG]) {
            blend(model.leftLeg, this.rot[LEFT_LEG], weight);
        }

        float bend = this.bend * weight;
        if (bend != 0.0F) {
            // Turn the upper body about the hips (12 px below the neck) instead of the neck.
            float cos = Mth.cos(bend);
            float sin = Mth.sin(bend);
            model.body.y += 12.0F - 12.0F * cos;
            model.body.z += -12.0F * sin;
            model.body.xRot += bend;
            model.head.y += 12.0F - 12.0F * cos;
            model.head.z += -12.0F * sin;
            model.head.xRot += bend * 0.6F;
            for (ModelPart arm : new ModelPart[]{model.rightArm, model.leftArm}) {
                arm.y = 12.0F - 10.0F * cos + (arm.y - 2.0F);
                arm.z += -10.0F * sin;
                arm.xRot += bend;
            }
        }
        ModelPart root = model.root();
        root.y += this.lift * weight;
        root.yRot += this.spin * weight;
    }

    private static void blend(ModelPart part, float[] target, float weight) {
        part.xRot = Mth.lerp(weight, part.xRot, target[0]);
        part.yRot = Mth.lerp(weight, part.yRot, target[1]);
        part.zRot = Mth.lerp(weight, part.zRot, target[2]);
    }

    private static void add(ModelPart part, float[] offset, float weight) {
        part.xRot += offset[0] * weight;
        part.yRot += offset[1] * weight;
        part.zRot += offset[2] * weight;
    }
}
