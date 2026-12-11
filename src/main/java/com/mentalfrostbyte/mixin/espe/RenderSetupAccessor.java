package com.mentalfrostbyte.mixin.espe;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** Chams: sampler bindings (values are the package-private {@code RenderSetup.TextureBinding}) and texture transform. */
@Mixin(RenderSetup.class)
public interface RenderSetupAccessor {
    @Accessor("textures")
    Map<String, Object> sigma$textures();

    @Accessor("textureTransform")
    TextureTransform sigma$textureTransform();
}
