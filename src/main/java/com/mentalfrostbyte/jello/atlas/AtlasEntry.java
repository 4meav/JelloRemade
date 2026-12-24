package com.mentalfrostbyte.jello.atlas;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.atlas.ui.AtlasScreen;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** The way into Jello Atlas, the map of the client: the map key and the menu button both come here. */
public final class AtlasEntry {
    private AtlasEntry() {
    }

    /** True when the map key's holder screen becomes the Atlas: there is a world to show. */
    public static boolean replacesMaps() {
        return Minecraft.getInstance().level != null;
    }

    public static Screen screen() {
        return new AtlasScreen(null);
    }

    /** Opens the Atlas on a place. */
    public static void show(Waypoint waypoint) {
        AtlasScreen screen = open(Minecraft.getInstance());
        if (screen != null) {
            screen.showPlace(waypoint);
        }
    }

    /** Opens the Atlas on a column of a dimension. */
    public static void show(ResourceKey<Level> dimension, double x, double z) {
        AtlasScreen screen = open(Minecraft.getInstance());
        if (screen != null) {
            screen.showAt(dimension, x, z);
        }
    }

    /** Opens the Atlas on the way a job went, for its report. */
    public static void way(ResourceKey<Level> dimension, List<BlockPos> path) {
        AtlasScreen screen = path.isEmpty() ? null : open(Minecraft.getInstance());
        if (screen != null) {
            screen.showWay(dimension, path);
        }
    }

    /** Opens the Atlas to pick a farm's area on the map (Jello AI's Farm setup, board f06); Esc there runs {@code back}. */
    public static void farm(JobSpec.Farm farm, Consumer<JobSpec.Farm> back) {
        AtlasScreen screen = open(Minecraft.getInstance());
        if (screen != null) {
            screen.showFarm(farm, back);
        }
    }

    /** Opens the Atlas to pick a box on the map (Jello AI's Area screen); {@code back} hears its corners, unchanged after Esc. */
    public static void area(@Nullable BlockPos corner1, @Nullable BlockPos corner2, BiConsumer<@Nullable BlockPos, @Nullable BlockPos> back) {
        AtlasScreen screen = open(Minecraft.getInstance());
        if (screen != null) {
            screen.showArea(corner1, corner2, back);
        }
    }

    private static @Nullable AtlasScreen open(Minecraft mc) {
        if (mc.level == null) {
            return null;
        }
        AtlasScreen screen = new AtlasScreen(mc.gui.screen());
        mc.gui.setScreen(screen);
        return screen;
    }

    /** Opens the Atlas over the game (it needs a world). */
    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            mc.gui.setScreen(new AtlasScreen(mc.gui.screen()));
        }
    }
}
