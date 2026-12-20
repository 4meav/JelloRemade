package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import com.mentalfrostbyte.jello.atlas.render.MapTextures;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.atlas.ui.AtlasScreen;
import com.mentalfrostbyte.jello.plugin.api.PluginMap;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** {@link PluginMap} over the Atlas's store. Its pictures are kept while the plugin's screen is open. */
final class PluginMapImpl implements PluginMap {
    private final LoadedPlugin plugin;
    private @Nullable TerrainStore store;
    private @Nullable MapTextures textures;

    PluginMapImpl(LoadedPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public @Nullable Ui6Rect explored(ResourceKey<Level> level) {
        TerrainStore now = Atlas.get().store();
        int[] chunks = now == null ? null : now.bounds(RouteSession.dimensionId(level));
        return chunks == null ? null : new Ui6Rect(chunks[0] * 16, chunks[1] * 16, (chunks[2] - chunks[0] + 1) * 16, (chunks[3] - chunks[1] + 1) * 16);
    }

    @Override
    public void draw(Ui6Context ui, Ui6Rect area, float radius, ResourceKey<Level> level, double x, double z, double unitsPerBlock) {
        TerrainStore now = Atlas.get().store();
        if (now != this.store) {
            this.close();
            this.store = now;
            this.textures = now == null ? null : new MapTextures(now);
        }
        if (this.textures == null || !(unitsPerBlock > 0)) {
            return;
        }
        this.textures.beginFrame();
        // Round corners: the top and bottom are drawn in strips, each as wide as the curve leaves it.
        Ui6Canvas c = ui.canvas();
        int strips = (int) Math.ceil(Math.max(0, Math.min(radius, Math.min(area.w(), area.h()) / 2)));
        float left = (float) (area.centerX() - x * unitsPerBlock);
        float top = (float) (area.centerY() - z * unitsPerBlock);
        for (int i = 0; i < strips; i++) {
            double up = radius - i - 0.5;
            float inset = radius - (float) Math.sqrt(Math.max(0, radius * radius - up * up));
            this.tiles(c, new Ui6Rect(area.x() + inset, area.y() + i, area.w() - inset * 2, 1), level, left, top, unitsPerBlock);
            this.tiles(c, new Ui6Rect(area.x() + inset, area.bottom() - i - 1, area.w() - inset * 2, 1), level, left, top, unitsPerBlock);
        }
        this.tiles(c, new Ui6Rect(area.x(), area.y() + strips, area.w(), area.h() - strips * 2), level, left, top, unitsPerBlock);
    }

    /** The tiles that show in {@code area}; block 0, 0 is drawn at {@code left, top}. */
    private void tiles(Ui6Canvas c, Ui6Rect area, ResourceKey<Level> level, float left, float top, double zoom) {
        double pixels = zoom * c.unit();
        int detail = MapTextures.levelFor(pixels);
        int scale = MapTextures.scaleFor(pixels);
        int span = MapTextures.span(detail);
        double size = span * zoom;
        AtlasRaster.Request request = AtlasRaster.Request.surface(RouteSession.dimensionId(level));
        c.push();
        c.clip(area.x(), area.y(), area.w(), area.h());
        for (int tx = (int) Math.floor((area.x() - left) / size); tx * size < area.right() - left; tx++) {
            for (int tz = (int) Math.floor((area.y() - top) / size); tz * size < area.bottom() - top; tz++) {
                Ui6Texture texture = this.textures.get(request, detail, scale, tx, tz);
                if (texture != null) {
                    // Edges on whole pixels, or a thin line shows between two tiles.
                    float x = whole(c, left + tx * size);
                    float y = whole(c, top + tz * size);
                    c.image(texture, x, y, whole(c, left + (tx + 1) * size) - x, whole(c, top + (tz + 1) * size) - y, 0, Ui6Canvas.Fit.STRETCH, -1);
                }
            }
        }
        c.pop();
    }

    private static float whole(Ui6Canvas c, double at) {
        return (float) (Math.round(at * c.unit()) / (double) c.unit());
    }

    @Override
    public void open(ResourceKey<Level> level, double x, double z) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!this.plugin.running || minecraft.level == null) {
            return;
        }
        AtlasScreen screen = new AtlasScreen(minecraft.gui.screen());
        minecraft.gui.setScreen(screen);
        screen.showAt(level, x, z);
    }

    /** Lets the pictures go: the plugin's screen closed or the plugin stopped. */
    void close() {
        if (this.textures != null) {
            this.textures.close();
            this.textures = null;
        }
        this.store = null;
    }
}
