package com.mentalfrostbyte.mixin.pvpcombat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.combat.pvp.Hitbox;
import net.minecraft.client.renderer.debug.EntityHitboxDebugRenderer;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitbox module: styles the boxes {@code showHitboxes} draws for F3+B. Only reached when vanilla draws hitboxes. */
@Mixin(EntityHitboxDebugRenderer.class)
public abstract class EntityHitboxDebugRendererMixin {
    @Inject(method = "showHitboxes", at = @At("HEAD"), cancellable = true)
    private void sigma$filter(Entity entity, float partialTick, boolean serverEntity, CallbackInfo ci) {
        Hitbox hitbox = Hitbox.active();
        if (hitbox != null && !hitbox.shouldDraw(entity)) {
            ci.cancel();
        }
    }

    /** The first stroke is the bounding box itself (white, green for the server's copy). */
    @WrapOperation(method = "showHitboxes",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/gizmos/GizmoStyle;stroke(I)Lnet/minecraft/gizmos/GizmoStyle;", ordinal = 0))
    private GizmoStyle sigma$boxStyle(int color, Operation<GizmoStyle> original) {
        Hitbox hitbox = Hitbox.active();
        return hitbox != null ? GizmoStyle.stroke(hitbox.argb(), hitbox.lineWidth()) : original.call(color);
    }

    /** The first arrow is the look vector. */
    @WrapOperation(method = "showHitboxes",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/gizmos/Gizmos;arrow(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;I)Lnet/minecraft/gizmos/GizmoProperties;", ordinal = 0))
    private GizmoProperties sigma$lookVector(Vec3 from, Vec3 to, int color, Operation<GizmoProperties> original) {
        Hitbox hitbox = Hitbox.active();
        return hitbox != null && !hitbox.lookVector() ? null : original.call(from, to, color);
    }
}
