package com.mentalfrostbyte.mixin.pvpchat;

import com.mentalfrostbyte.jello.module.impl.misc.hypixel.NameLinesHolder;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;

/** Gives every entity render state a list of extra name tag lines (LevelHead, Team View). */
@Mixin(EntityRenderState.class)
public abstract class EntityRenderStateNameLinesMixin implements NameLinesHolder {
    @Unique
    private List<Component> sigma$nameLines = List.of();

    @Override
    public List<Component> sigma$getNameLines() {
        return this.sigma$nameLines;
    }

    @Override
    public void sigma$setNameLines(List<Component> lines) {
        this.sigma$nameLines = lines;
    }
}
