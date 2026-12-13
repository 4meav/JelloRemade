package com.mentalfrostbyte.mixin.misc;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The drawn texture, for a picture-in-picture renderer that blits it with its own colour ({@code GuiEntityAlphaPip}). */
@Mixin(PictureInPictureRenderer.class)
public interface PictureInPictureRendererAccessor {
	@Accessor("textureView")
	@Nullable GpuTextureView sigma$getTextureView();
}
