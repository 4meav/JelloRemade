package com.mentalfrostbyte.jello.event.impl.game.render;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.world.entity.LivingEntity;

/**
 * Living-entity rendering. The same object is dispatched with state PRE (after the rotation lerps; rotations are read
 * back; cancel skips the entity), MID (before the model animates) and POST (after model and layers).
 */
public class EventRenderEntity extends CancellableEvent {
    private float yawOffset;
    private float headYaw;
    private float yaw;
    private float pitch;
    private final float partialTicks;
    private final LivingEntity entity;
    private boolean renderLayers = true;
    private boolean unusedFlag = true;
    private RenderState state;

    public EventRenderEntity(float yawOffset, float headYaw, float yaw, float pitch, float partialTicks, LivingEntity entity) {
        this.yawOffset = yawOffset;
        this.headYaw = headYaw;
        this.yaw = yaw;
        this.pitch = pitch;
        this.partialTicks = partialTicks;
        this.entity = entity;
        this.state = RenderState.PRE;
    }

    public void setState(RenderState state) {
        this.state = state;
    }

    public RenderState getState() {
        return this.state;
    }

    public float getYawOffset() {
        return this.yawOffset;
    }

    public float getHeadYaw() {
        return this.headYaw;
    }

    public float getYaw() {
        return this.yaw;
    }

    public float getPitch() {
        return this.pitch;
    }

    public float getPartialTicks() {
        return this.partialTicks;
    }

    public void setYawOffset(float yawOffset) {
        this.yawOffset = yawOffset;
    }

    public void setHeadYaw(float headYaw) {
        this.headYaw = headYaw;
    }

    public void setYaw(float yaw) {
        this.yaw = yaw;
    }

    public void setPitch(float pitch) {
        this.pitch = pitch;
    }

    public LivingEntity getEntity() {
        return this.entity;
    }

    /**
     * Whether the model's render layers (armor, held items, cape...) are drawn. Default true.
     */
    public boolean shouldRenderLayers() {
        return this.renderLayers;
    }

    public void setRenderLayers(boolean renderLayers) {
        this.renderLayers = renderLayers;
    }

    /**
     * Never read by the old client; kept for source compatibility.
     */
    public boolean getUnusedFlag() {
        return this.unusedFlag;
    }

    public void setUnusedFlag(boolean unusedFlag) {
        this.unusedFlag = unusedFlag;
    }

    public enum RenderState {
        PRE,
        MID,
        POST
    }
}
