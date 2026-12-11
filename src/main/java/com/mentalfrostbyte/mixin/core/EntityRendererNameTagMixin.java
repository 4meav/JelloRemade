package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderNameTag;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import team.sdhq.eventBus.EventBus;

/**
 * E29 {@link EventRenderNameTag} for every entity whose name tag vanilla would show (the old hook covered living
 * entities only). Cancel hides the vanilla tag. Fires while the frame's render state is extracted, on the render
 * thread.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererNameTagMixin {

    @ModifyExpressionValue(method = "extractNameTags(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FDD)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;shouldShowName(Lnet/minecraft/world/entity/Entity;D)Z"))
    private boolean sigma$renderNameTag(boolean show, Entity entity) {
        if (!show) {
            return false;
        }

        EventRenderNameTag event = new EventRenderNameTag(entity);
        EventBus.call(event);
        return !event.isCancelled();
    }
}
