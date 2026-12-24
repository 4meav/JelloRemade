package com.mentalfrostbyte.jello.gui.impl.jello.schematic;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.FileDrop;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiSchematicsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.ActionButton;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.FilterChips;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinFilePicker;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.mapart.MapArtConverter;
import com.mentalfrostbyte.jello.schematic.mapart.MapArtPalette;
import com.mentalfrostbyte.jello.schematic.mapart.MapArtWriter;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Map art from a picture: choose or drop one, pick the blocks, and get a flat schematic that paints it on a map. The
 * three columns are the picture, the blocks it becomes, and placing them.
 */
public class MapArtScreen extends JelloCardScreen implements FileDrop {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int LEFT = 30;
    private static final int LEFT_W = 300;
    private static final int TOP = 56;
    private static final int[][] MAPS = {{1, 1}, {2, 1}, {1, 2}, {2, 2}, {3, 2}, {3, 3}};
    /** Blocks shown across the zoomed corner, and the size of each there. */
    private static final int ZOOM = 6;
    private static final int ZOOM_CELL = 24;

    // kept between openings, so that going to the Schematics screen and back does not lose the work
    private static @Nullable BufferedImage source;
    private static String sourceName = "map";
    private static int crop;
    private static int maps;
    private static int paletteIndex = MapArtPalette.WOOL_AND_TERRACOTTA.ordinal();
    private static boolean dither = true;

    private final int previewX = LEFT + LEFT_W + 30;
    private net.minecraft.client.gui.screens.@Nullable Screen back;
    private final int previewSize;
    private final int placeX;
    private final int placeW;
    private final ActionButton cropButton;
    private final ActionButton paletteButton;
    private final ActionButton mapsButton;
    private final ActionButton ditherButton;
    private final ActionButton place;
    private final ActionButton save;
    private final FilterChips view;

    private List<MapArtPalette.Entry> palette = List.of();
    private int[] cells = new int[0];
    private List<int[]> materials = List.of();
    private @Nullable Ui6Texture pictureTexture;
    private @Nullable Ui6Texture blocksTexture;
    private @Nullable Ui6Texture mapTexture;
    private @Nullable String status;
    private boolean failed;
    private int mouseX;
    private int mouseY;

    /** Opens it over {@code back}, which is there again when it closes. */
    public static void open(net.minecraft.client.gui.screens.Screen back) {
        Supplier<MapArtScreen> screen = () -> {
            MapArtScreen made = new MapArtScreen();
            made.back = back;
            return made;
        };
        mc.gui.setScreen(new SigmaScreenHost(screen.get(), screen, null));
    }

    @Override
    public void close() {
        super.close();
        if (this.back != null) {
            mc.gui.setScreen(this.back);
        }
    }

    public MapArtScreen() {
        super("Map art", JelloText.t("screens.mapart.title", "Map art"), 1320, 800, 0);
        this.card.subtitle = JelloText.t("screens.mapart.subtitle", "From a picture");
        int w = this.card.getWidthA();
        int h = this.card.getHeightA();
        this.previewSize = Math.max(192, Math.min(512, Math.min(h - 140, w - LEFT_W - 480)));
        this.placeX = this.previewX + this.previewSize + 30;
        this.placeW = w - this.placeX - 30;

        add(this.card, new Painting(this.card));
        add(this.card, button("choose", LEFT, TOP + LEFT_W + 16, LEFT_W, 40, ActionButton.BLUE, JelloText.t("screens.mapart.choose", "Choose picture…")))
                .onClick((screen, b) -> this.choose());
        add(this.card, this.cropButton = button("crop", LEFT, TOP + LEFT_W + 96, LEFT_W, 30, ActionButton.GREY, ""))
                .onClick((screen, b) -> {
                    crop = (crop + 1) % MapArtConverter.Crop.values().length;
                    this.recompute();
                });
        add(this.card, this.view = FilterChips.small(this.card, "view", this.previewX, TOP + this.previewSize + 16,
                List.of(JelloText.t("screens.mapart.view.blocks", "Blocks"), JelloText.t("screens.mapart.view.map", "On a map")), 0, index -> {
                }));

        int valueX = this.placeX + 110;
        int valueW = this.placeW - 110;
        add(this.card, this.paletteButton = button("palette", valueX, TOP, valueW, 30, ActionButton.GREY, ""))
                .onClick((screen, b) -> {
                    paletteIndex = (paletteIndex + 1) % MapArtPalette.values().length;
                    this.recompute();
                });
        add(this.card, this.mapsButton = button("maps", valueX, TOP + 38, valueW, 30, ActionButton.GREY, ""))
                .onClick((screen, b) -> {
                    maps = (maps + 1) % MAPS.length;
                    this.recompute();
                });
        add(this.card, this.ditherButton = button("dither", valueX, TOP + 76, valueW, 30, ActionButton.GREY, ""))
                .onClick((screen, b) -> {
                    dither = !dither;
                    this.recompute();
                });
        add(this.card, this.place = button("place", this.placeX, h - 112, this.placeW, 44, ActionButton.BLUE, JelloText.t("screens.mapart.placeAs", "Place as schematic")))
                .onClick((screen, b) -> this.save(true));
        add(this.card, this.save = button("save", this.placeX, h - 60, this.placeW, 36, ActionButton.GREY, JelloText.t("screens.mapart.saveOnly", "Save file only")))
                .onClick((screen, b) -> this.save(false));
        this.recompute();
    }

    private ActionButton button(String name, int x, int y, int width, int height, com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper color,
                                String text) {
        return new ActionButton(this.card, name, x, y, width, height, color, text, ResourceRegistry.JelloLightFont18);
    }

    private void choose() {
        SkinFilePicker.pick(JelloText.t("screens.mapart.picture", "Picture"), "png;jpg;jpeg;gif;bmp", file -> {
            if (file != null) {
                this.load(file);
            }
        });
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        if (!files.isEmpty()) {
            this.load(files.getFirst());
        }
    }

    private void load(Path file) {
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            if (image == null) {
                this.message(JelloText.t("screens.mapart.err.notPicture", "That file is not a picture Jello can read"), true);
                return;
            }
            source = image;
            String name = String.valueOf(file.getFileName());
            int dot = name.lastIndexOf('.');
            sourceName = (dot > 0 ? name.substring(0, dot) : name).replaceAll("[^A-Za-z0-9 _-]", "_");
            this.status = null;
            this.recompute();
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read {}", file, e);
            this.message(JelloText.t("screens.mapart.err.unreadable", "That picture could not be read"), true);
        }
    }

    private void message(String text, boolean error) {
        this.status = text;
        this.failed = error;
    }

    private static int mapsWide() {
        return MAPS[maps][0];
    }

    private static int mapsHigh() {
        return MAPS[maps][1];
    }

    private static MapArtPalette chosenPalette() {
        return MapArtPalette.values()[paletteIndex];
    }

    /** Converts the picture again after anything about it changed. */
    private void recompute() {
        int width = mapsWide() * 128;
        int height = mapsHigh() * 128;
        this.cropButton.restyle(switch (MapArtConverter.Crop.values()[crop]) {
            case MIDDLE -> width == height ? JelloText.t("screens.mapart.crop.square", "Crop: Square ›") : JelloText.t("screens.mapart.crop.middle", "Crop: Middle ›");
            case WHOLE -> JelloText.t("screens.mapart.crop.whole", "Crop: Whole picture ›");
            case STRETCHED -> JelloText.t("screens.mapart.crop.stretched", "Crop: Stretched ›");
        }, ActionButton.GREY);
        this.paletteButton.restyle(chosenPalette().labelText() + " ›", ActionButton.GREY);
        this.mapsButton.restyle(mapsWide() + " × " + mapsHigh() + " ›", ActionButton.GREY);
        this.ditherButton.restyle(dither ? JelloText.t("screens.mapart.dither.on", "On ›") : JelloText.t("screens.mapart.dither.off", "Off ›"), ActionButton.GREY);
        this.release();
        if (source == null) {
            this.cells = new int[0];
            this.materials = List.of();
            return;
        }
        this.palette = chosenPalette().entries();
        int[] colours = this.palette.stream().mapToInt(MapArtPalette.Entry::colour).toArray();
        this.cells = MapArtConverter.convert(MapArtConverter.fit(source, width, height, MapArtConverter.Crop.values()[crop]), colours, dither);

        int[] counts = new int[colours.length];
        BufferedImage map = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        // each block a few pixels with a darker edge, fewer the more maps there are
        int k = Math.max(1, 4 / Math.max(mapsWide(), mapsHigh()));
        BufferedImage blocks = new BufferedImage(width * k, height * k, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < this.cells.length; i++) {
            int cell = this.cells[i];
            if (cell < 0) {
                continue;
            }
            counts[cell]++;
            int x = i % width;
            int y = i / width;
            int colour = 0xFF000000 | colours[cell];
            int edge = 0xFF000000 | (colours[cell] >> 1 & 0x7F7F7F) + (colours[cell] >> 2 & 0x3F3F3F);
            map.setRGB(x, y, colour);
            for (int dy = 0; dy < k; dy++) {
                for (int dx = 0; dx < k; dx++) {
                    blocks.setRGB(x * k + dx, y * k + dy, k > 1 && (dx == k - 1 || dy == k - 1) ? edge : colour);
                }
            }
        }
        List<int[]> used = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0) {
                used.add(new int[]{i, counts[i]});
            }
        }
        used.sort(Comparator.comparingInt((int[] m) -> m[1]).reversed());
        this.materials = used;
        double shrink = Math.min(1.0, 600.0 / Math.max(source.getWidth(), source.getHeight()));
        this.pictureTexture = Ui6Texture.of("map art picture", MapArtConverter.fit(source, Math.max(1, (int) (source.getWidth() * shrink)),
                Math.max(1, (int) (source.getHeight() * shrink)), MapArtConverter.Crop.STRETCHED));
        this.blocksTexture = Ui6Texture.of("map art blocks", blocks);
        this.mapTexture = Ui6Texture.of("map art map", map);
    }

    private void release() {
        if (this.pictureTexture != null) {
            this.pictureTexture.release();
            this.blocksTexture.release();
            this.mapTexture.release();
            this.pictureTexture = null;
            this.blocksTexture = null;
            this.mapTexture = null;
        }
    }

    @Override
    protected void onClose() {
        this.release();
    }

    /** Writes the schematic; with {@code placing}, also selects it on the map grid around you and shows it. */
    private void save(boolean placing) {
        if (this.cells.length == 0 || mc.player == null) {
            return;
        }
        SchematicManager manager = SchematicManager.get();
        Path folder = manager.schematicsDir().resolve("mapart");
        Path file = folder.resolve(sourceName + ".schem");
        for (int n = 2; Files.exists(file); n++) {
            file = folder.resolve(sourceName + " " + n + ".schem");
        }
        try {
            MapArtWriter.write(file, sourceName, this.cells, mapsWide() * 128, mapsHigh() * 128, this.palette);
        } catch (IOException e) {
            LOGGER.warn("Could not write {}", file, e);
            this.message(JelloText.t("screens.mapart.err.save", "The schematic could not be saved"), true);
            return;
        }
        manager.refresh();
        String relative = "mapart/" + file.getFileName();
        if (!placing) {
            this.message(JelloText.t("screens.mapart.saved", "Saved as schematics/{0}", relative), false);
            return;
        }
        // a level-0 map covers 128 blocks starting 64 before a multiple of 128
        int x = Math.floorDiv(mc.player.getBlockX() + 64, 128) * 128 - 64;
        int z = Math.floorDiv(mc.player.getBlockZ() + 64, 128) * 128 - 64;
        manager.select(relative, new BlockPos(x, mc.player.getBlockY(), z));
        this.onClose();
        if (this.back instanceof AiSchematicsScreen) {
            mc.gui.setScreen(this.back);
        } else {
            AiScreens.schematics(null);
        }
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        // the host passes the mouse position here
        this.mouseX = newHeight - this.card.getXA();
        this.mouseY = newWidth - this.card.getYA();
        boolean ready = this.cells.length > 0;
        this.place.setEnabled(ready);
        this.save.setEnabled(ready);
    }

    /** Everything on the card that is drawn and not clicked. */
    private class Painting extends Element {
        Painting(CustomGuiScreen parent) {
            super(parent, "painting", 0, 0, parent.getWidthA(), parent.getHeightA(), false);
            this.setListening(false);
        }

        @Override
        public void draw(float partialTicks) {
            MapArtScreen screen = MapArtScreen.this;
            int x = this.xA;
            int y = this.yA;
            this.picture(screen, x + LEFT, y + TOP, partialTicks);
            this.blocks(screen, x + screen.previewX, y + TOP, partialTicks);
            this.placing(screen, x + screen.placeX, y + TOP, partialTicks);
            super.draw(partialTicks);
        }

        private void picture(MapArtScreen screen, int x, int y, float alpha) {
            heading(x, y - 34, JelloText.t("screens.mapart.picture", "Picture"), alpha);
            GuiUx.round(x, y, LEFT_W, LEFT_W, 10.0F, RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.06F * alpha));
            if (screen.pictureTexture == null) {
                centred(x + LEFT_W / 2, y + LEFT_W / 2 - 8, JelloText.t("screens.mapart.noPicture", "No picture yet"), 0.45F * alpha);
            } else {
                fitted(screen.pictureTexture, x + 6, y + 6, LEFT_W - 12, alpha);
            }
            centred(x + LEFT_W / 2, y + LEFT_W + 66, JelloText.t("screens.mapart.drop", "or drop an image file on this window"), 0.45F * alpha);
        }

        private void blocks(MapArtScreen screen, int x, int y, float alpha) {
            int p = screen.previewSize;
            heading(x, y - 34, JelloText.t("screens.mapart.view.blocks", "Blocks"), alpha);
            JelloDraw.note(x + 74, y - 30, JelloText.t("screens.mapart.pixel", "each pixel is one block, {0} × {1}", mapsWide() * 128, mapsHigh() * 128), alpha);
            boolean onMap = screen.view.selected() == 1;
            GuiUx.round(x, y, p, p, 8.0F, onMap ? fade(0xFFD6BE96, alpha) : RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.06F * alpha));
            if (screen.mapTexture == null) {
                centred(x + p / 2, y + p / 2 - 8, JelloText.t("screens.mapart.blocksHere", "The blocks appear here"), 0.45F * alpha);
                return;
            }
            int inset = onMap ? Math.round(p * 0.045F) : 0;
            float[] box = fitted(onMap ? screen.mapTexture : screen.blocksTexture, x + inset, y + inset, p - inset * 2, alpha);
            this.zoom(screen, x, y, box, alpha);
        }

        /** The blocks under the mouse (the middle ones when it is elsewhere), enlarged in a corner. */
        private void zoom(MapArtScreen screen, int x, int y, float[] box, float alpha) {
            int width = mapsWide() * 128;
            int height = mapsHigh() * 128;
            float mx = screen.mouseX - (box[0] - x + screen.previewX);
            float my = screen.mouseY - (box[1] - y + TOP);
            boolean over = mx >= 0.0F && my >= 0.0F && mx < box[2] && my < box[3];
            int cx = over ? (int) (mx / box[2] * width) : width / 2;
            int cz = over ? (int) (my / box[3] * height) : height / 2;
            cx = Math.max(0, Math.min(width - ZOOM, cx - ZOOM / 2));
            cz = Math.max(0, Math.min(height - ZOOM, cz - ZOOM / 2));
            int side = ZOOM * ZOOM_CELL + 12;
            int p = screen.previewSize;
            // out of the mouse's way
            boolean left = over && mx > box[2] / 2.0F && my > box[3] / 2.0F;
            int bx = left ? x + 8 : x + p - side - 8;
            int by = y + p - side - 8;
            GuiUx.shadow(bx, by, side, side, 8.0F, "popover", alpha);
            GuiUx.round(bx, by, side, side, 8.0F, fade(0xF2181C22, alpha));
            for (int dz = 0; dz < ZOOM; dz++) {
                for (int dx = 0; dx < ZOOM; dx++) {
                    int cell = screen.cells[(cz + dz) * width + cx + dx];
                    if (cell >= 0) {
                        JelloDraw.item(new ItemStack(screen.palette.get(cell).block()), bx + 6 + dx * ZOOM_CELL,
                                by + 6 + dz * ZOOM_CELL, ZOOM_CELL);
                    }
                }
            }
        }

        private void placing(MapArtScreen screen, int x, int y, float alpha) {
            heading(x, y - 34, JelloText.t("screens.mapart.place", "Place"), alpha);
            JelloDraw.note(x, y + 8, JelloText.t("screens.mapart.palette", "Palette"), alpha);
            JelloDraw.note(x, y + 46, JelloText.t("screens.mapart.maps", "Maps"), alpha);
            JelloDraw.note(x, y + 84, JelloText.t("screens.mapart.dithering", "Dithering"), alpha);
            JelloDraw.note(x, y + 122, JelloText.t("screens.mapart.buildAs", "Build as"), alpha);
            GuiUx.text(ResourceRegistry.JelloLightFont18, x + 110, y + 120, JelloText.t("screens.mapart.flat", "Flat floor"), RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * alpha));
            JelloDraw.rule(x, y + 152, screen.placeW, alpha);
            int bottom = this.yA + this.heightA - 170;
            if (screen.cells.length > 0) {
                long total = screen.materials.stream().mapToLong(m -> m[1]).sum();
                GuiUx.text(ResourceRegistry.JelloLightFont18, x, y + 162,
                        JelloText.t("screens.mapart.materials", "Materials: {0} blocks, {1} kinds", String.format(Locale.ROOT, "%,d", total), screen.materials.size()),
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * alpha));
                int rows = Math.max(1, (bottom - (y + 192)) / 28);
                int shown = screen.materials.size() > rows ? rows - 1 : screen.materials.size();
                for (int i = 0; i < shown; i++) {
                    int[] material = screen.materials.get(i);
                    ItemStack stack = new ItemStack(screen.palette.get(material[0]).block());
                    int rowY = y + 192 + i * 28;
                    JelloDraw.item(stack, x, rowY, 24);
                    String count = String.format(Locale.ROOT, "%,d", material[1]);
                    int countW = GuiUx.width(ResourceRegistry.JelloLightFont14, count);
                    GuiUx.text(ResourceRegistry.JelloLightFont14, x + 32, rowY + 4,
                            JelloDraw.fit(ResourceRegistry.JelloLightFont14, stack.getHoverName().getString(), screen.placeW - 48 - countW),
                            RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.7F * alpha));
                    GuiUx.text(ResourceRegistry.JelloLightFont14, x + screen.placeW - countW, rowY + 4, count,
                            RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.9F * alpha));
                }
                if (shown < screen.materials.size()) {
                    JelloDraw.note(x + 32, y + 196 + shown * 28, JelloText.t("screens.mapart.andMore", "and {0} more", screen.materials.size() - shown), alpha);
                }
                JelloDraw.note(x, this.yA + this.heightA - 160,
                        JelloText.t("screens.mapart.needs", "Needs {0} × {1} blocks of flat space.", mapsWide() * 128, mapsHigh() * 128), alpha);
            }
            if (screen.status != null) {
                GuiUx.text(ResourceRegistry.JelloLightFont14, x, this.yA + this.heightA - 138,
                        JelloDraw.fit(ResourceRegistry.JelloLightFont14, screen.status, screen.placeW),
                        RenderUtil2.applyAlpha(screen.failed ? JelloDraw.RED : JelloDraw.TEXT, 0.8F * alpha));
            }
        }
    }

    private static int fade(int argb, float alpha) {
        return ((int) ((argb >>> 24) * Math.max(0.0F, Math.min(1.0F, alpha))) << 24) | (argb & 0xFFFFFF);
    }

    private static void heading(int x, int y, String text, float alpha) {
        GuiUx.text(ResourceRegistry.JelloLightFont25, x, y, text, RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * alpha));
    }

    private static void centred(int centre, int y, String text, float alpha) {
        GuiUx.text(ResourceRegistry.JelloLightFont14, centre - GuiUx.width(ResourceRegistry.JelloLightFont14, text) / 2, y, text,
                RenderUtil2.applyAlpha(JelloDraw.TEXT, alpha));
    }

    /** Draws a picture as large as it fits in a square, in its own shape; returns where: x, y, width, height. */
    private static float[] fitted(Ui6Texture texture, int x, int y, int side, float alpha) {
        float scale = Math.min((float) side / texture.width(), (float) side / texture.height());
        float w = texture.width() * scale;
        float h = texture.height() * scale;
        float left = x + (side - w) / 2.0F;
        float top = y + (side - h) / 2.0F;
        int tint = fade(0xFFFFFFFF, alpha);
        GuiUx.draw(c -> c.image(texture, left, top, w, h, 0.0F, Ui6Canvas.Fit.STRETCH, tint));
        return new float[]{left, top, w, h};
    }
}
