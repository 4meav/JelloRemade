package com.mentalfrostbyte.jello.plugin.api;

import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** The land the player has explored in the world being played, as Jello Atlas keeps it. Client thread only. */
public interface PluginMap {
    /**
     * The explored land of {@code level} as a rectangle around it, in blocks: {@code x} and {@code y} are its lowest X and Z,
     * {@code w} and {@code h} its size. Null when nothing is explored, or it is still being read.
     */
    @Nullable Ui6Rect explored(ResourceKey<Level> level);

    /**
     * Draws the explored land into {@code area}, from one of your screens. Where nothing is explored it draws nothing, so
     * paint a background first. Tiles arrive over the first few frames.
     *
     * @param radius     rounds the corners of {@code area}
     * @param x          the block column in the middle of {@code area}, with {@code z}
     * @param unitsPerBlock how many of the screen's drawing units a block is wide
     */
    void draw(Ui6Context ui, Ui6Rect area, float radius, ResourceKey<Level> level, double x, double z, double unitsPerBlock);

    /** Opens Jello Atlas with the column {@code x, z} of {@code level} in the middle. */
    void open(ResourceKey<Level> level, double x, double z);
}
