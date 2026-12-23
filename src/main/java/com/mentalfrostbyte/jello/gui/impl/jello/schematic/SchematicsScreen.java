package com.mentalfrostbyte.jello.gui.impl.jello.schematic;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Checkbox;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.ActionButton;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.FilterChips;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.PickList;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.Segments;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.module.impl.world.Printer;
import com.mentalfrostbyte.jello.pathing.BuildEngine;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.Materials;
import com.mentalfrostbyte.jello.schematic.Placement;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicFormat;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Schematics: the files in {@code schematics/} on the left (search, newest first), the selected one's placement on the
 * right: size and block count, origin (typed, "Here", "Looked at"), rotation, mirror, visible layers, preview
 * switches, the material list (green = enough, orange = some, red = none), progress, and Build / Print
 * / Pause / Stop. Picking a file makes it the active placement of this world; everything applies at once.
 */
public class SchematicsScreen extends JelloCardScreen {
    public static final int WIDTH = 940;
    public static final int HEIGHT = 580;
    public static final int SIDEBAR = 280;
    private static final List<Rotation> ROTATIONS = List.of(Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90);
    private static final List<Mirror> MIRRORS = List.of(Mirror.NONE, Mirror.LEFT_RIGHT, Mirror.FRONT_BACK);
    private static final int ROW = 22;
    /** The engine choice's top edge above the buttons (board P6). */
    private static final int ENGINE_UP = 98;
    /** A shorter card leaves the engine choice out: the placement controls need the room. */
    private static final int ENGINE_FROM = 480;

    private final SchematicManager manager = SchematicManager.get();
    private final TextField search;
    private final PickList files;
    private final Element controls;
    private final TextField originX;
    private final TextField originY;
    private final TextField originZ;
    private final TextField layerFrom;
    private final TextField layerTo;
    private final FilterChips rotation;
    private final FilterChips mirror;
    private final Checkbox showBox;
    private final Checkbox showGhosts;
    private final ActionButton build;
    private final ActionButton print;
    private final ActionButton pause;
    private final ActionButton stop;
    private final Segments engine;
    private Map<Item, KnownStock.Held> stock = Map.of();
    private int stockAge;
    private final int columnX;
    private final int columnW;
    private final int buttonsY;
    private @Nullable String error;

    public SchematicsScreen() {
        super("Schematics", JelloText.t("screens.schematics.title", "Schematics"), WIDTH, HEIGHT, SIDEBAR);
        this.manager.refresh();
        this.card.sidebarLabel = JelloText.t("screens.schematics.files", "Files");
        this.card.subtitle = engineName();
        int w = this.card.getWidthA();
        int h = this.card.getHeightA();
        this.columnX = SIDEBAR + 30;
        this.columnW = w - this.columnX - 30;
        this.buttonsY = h - 70;

        // Files.
        this.card.addToList(this.search = field(this.card, "search", 20, 62, SIDEBAR - 40, JelloText.t("screens.maps.search", "Search")));
        this.card.addToList(this.files = new PickList(this.card, "files", 14, 104, SIDEBAR - 20, h - 104 - 76));
        this.files.emptyText = JelloText.t("screens.schematics.empty", "No schematics yet");
        this.files.onPick = entry -> {
            this.error = null;
            this.manager.select(entry.key(), null);
        };
        String picture = JelloText.t("screens.schematics.fromPicture", "+ From picture");
        add(this.card, new TextButton(this.card, "picture", 30, h - 66, GuiUx.width(ResourceRegistry.JelloLightFont14, picture), 20,
                ColorHelper.field27961, picture, ResourceRegistry.JelloLightFont14))
                .onClick((screen, button) -> this.navigate(new MapArtScreen()));
        String folder = JelloText.t("screens.schematics.openFolder", "Open folder");
        add(this.card, new TextButton(this.card, "folder", 30, h - 40, GuiUx.width(ResourceRegistry.JelloLightFont14, folder), 20,
                ColorHelper.field27961, folder, ResourceRegistry.JelloLightFont14))
                .onClick((screen, button) -> Blaze3D.openPath(this.manager.schematicsDir()));
        String refresh = JelloText.t("screens.schematics.refresh", "Refresh");
        add(this.card, new TextButton(this.card, "refresh", 30 + GuiUx.width(ResourceRegistry.JelloLightFont14, folder) + 20, h - 40,
                GuiUx.width(ResourceRegistry.JelloLightFont14, refresh), 20, ColorHelper.field27961, refresh, ResourceRegistry.JelloLightFont14))
                .onClick((screen, button) -> this.manager.refresh());

        // Placement controls (hidden until a file is picked). Coordinates below are relative to the column.
        this.card.addToList(this.controls = new Element(this.card, "controls", this.columnX, 0, this.columnW, h, false));
        this.controls.addToList(new Labels(this.controls));
        int fieldW = 84;
        this.controls.addToList(this.originX = field(this.controls, "originX", 0, 104, fieldW, "x"));
        this.controls.addToList(this.originY = field(this.controls, "originY", fieldW + 8, 104, fieldW, "y"));
        this.controls.addToList(this.originZ = field(this.controls, "originZ", 2 * (fieldW + 8), 104, fieldW, "z"));
        this.originX.addChangeListener(field -> this.applyOrigin());
        this.originY.addChangeListener(field -> this.applyOrigin());
        this.originZ.addChangeListener(field -> this.applyOrigin());
        int linkX = 3 * (fieldW + 8) + 8;
        linkX = this.link("here", JelloText.t("screens.schematics.here", "Here"), linkX, 110, () -> this.moveTo(this.playerPos()));
        linkX = this.link("lookedAt", JelloText.t("screens.schematics.lookedAt", "Looked at"), linkX, 110, () -> {
            BlockPos looked = lookedAt();
            if (looked == null) {
                this.error = JelloText.t("screens.schematics.lookFirst", "Look at a block first");
            } else {
                this.moveTo(looked);
            }
        });
        this.link("unload", JelloText.t("screens.schematics.hide", "Hide"), this.columnW - GuiUx.width(ResourceRegistry.JelloLightFont14, JelloText.t("screens.schematics.hide", "Hide")), 30, () -> {
            this.manager.deselect();
            this.files.select(null);
        });

        List<String> rotationLabels = new ArrayList<>();
        for (Rotation r : ROTATIONS) {
            rotationLabels.add(Placement.rotationLabel(r));
        }
        this.controls.addToList(this.rotation = FilterChips.small(this.controls, "rotation", 0, 168, rotationLabels, 0, index -> {
            Placement placement = this.manager.active();
            if (placement != null) {
                placement.setRotation(ROTATIONS.get(index));
                this.manager.changed();
            }
        }));
        List<String> mirrorLabels = new ArrayList<>();
        for (Mirror m : MIRRORS) {
            mirrorLabels.add(Placement.mirrorLabel(m));
        }
        int half = Math.max(200, this.columnW / 2);
        this.controls.addToList(this.mirror = FilterChips.small(this.controls, "mirror", half, 168, mirrorLabels, 0, index -> {
            Placement placement = this.manager.active();
            if (placement != null) {
                placement.setMirror(MIRRORS.get(index));
                this.manager.changed();
            }
        }));

        this.controls.addToList(this.layerFrom = field(this.controls, "layerFrom", 0, 222, 64, "1"));
        this.controls.addToList(this.layerTo = field(this.controls, "layerTo", 96, 222, 64, JelloText.t("screens.schematics.top", "top")));
        this.layerFrom.addChangeListener(field -> this.applyLayers());
        this.layerTo.addChangeListener(field -> this.applyLayers());
        this.link("allLayers", JelloText.t("screens.schematics.all", "All"), 172, 228, () -> {
            Placement placement = this.manager.active();
            if (placement != null) {
                placement.setLayers(0, Placement.ALL);
                this.manager.changed();
            }
        });
        this.controls.addToList(this.showBox = new Checkbox(this.controls, "showBox", half, 226, 24, 24));
        this.showBox.method13705(this.manager.previewEnabled(), false);
        this.showBox.onPress(element -> this.manager.setPreviewEnabled(this.showBox.method13703()));
        this.controls.addToList(this.showGhosts = new Checkbox(this.controls, "showGhosts", half + 100, 226, 24, 24));
        this.showGhosts.method13705(this.manager.ghostsEnabled(), false);
        this.showGhosts.onPress(element -> this.manager.setGhostsEnabled(this.showGhosts.method13703()));

        this.controls.addToList(this.engine = new Segments(this.controls, "engine", 0, this.buttonsY - ENGINE_UP, 36,
                List.of(JelloText.t("screens.schematics.engine.auto", "Auto"), "Jello AI", "Baritone"), PathingService.get().buildEngine().ordinal(),
                index -> PathingService.get().canBuildWith(BuildEngine.values()[index]),
                index -> PathingService.get().setBuildEngine(BuildEngine.values()[index])));

        // Actions, right-aligned on the bottom row.
        int gap = 12;
        int stopW = 90;
        int pauseW = 100;
        int printW = 110;
        int buildW = Math.max(110, Math.min(170, this.columnW - stopW - pauseW - printW - 3 * gap));
        int x = this.columnW - stopW;
        this.controls.addToList(this.stop = new ActionButton(this.controls, "stop", x, this.buttonsY, stopW, 44, ActionButton.RED, JelloText.t("screens.common.stop", "Stop")));
        x -= gap + pauseW;
        this.controls.addToList(this.pause = new ActionButton(this.controls, "pause", x, this.buttonsY, pauseW, 44, ActionButton.GREY, JelloText.t("screens.schematics.pause", "Pause")));
        x -= gap + printW;
        this.controls.addToList(this.print = new ActionButton(this.controls, "print", x, this.buttonsY, printW, 44, ActionButton.BLUE, JelloText.t("screens.schematics.print", "Print")));
        x -= gap + buildW;
        this.controls.addToList(this.build = new ActionButton(this.controls, "build", x, this.buttonsY, buildW, 44, ActionButton.BLUE,
                JelloText.t("screens.schematics.build", "Build")));
        this.build.onClick((screen, button) -> this.startBuild());
        this.print.onClick((screen, button) -> this.togglePrinter());
        this.pause.onClick((screen, button) -> {
            SchematicBuilder builder = SchematicBuilder.get();
            if (builder.state() == SchematicBuilder.State.PAUSED) {
                builder.resume();
            } else {
                builder.pause();
            }
        });
        this.stop.onClick((screen, button) -> {
            SchematicBuilder.get().stop();
            Printer printer = printer();
            if (printer != null && printer.isEnabled()) {
                printer.setEnabled(false);
            }
        });

        Placement active = this.manager.active();
        if (active != null) {
            this.files.select(active.file());
        }
    }

    private static String engineName() {
        return SchematicBuilder.get().isAvailable() ? SchematicBuilder.get().backendName() : JelloText.t("screens.schematics.noEngine", "Building is off here");
    }

    /** What the picked engine does about missing blocks. */
    private static String engineHelp() {
        BuildEngine picked = PathingService.get().buildEngine();
        boolean baritone = PathingService.get().buildEngineName().startsWith("Baritone");
        if (picked == BuildEngine.AUTO) {
            return baritone ? JelloText.t("screens.schematics.engine.autoBaritone", "Auto uses Baritone, the engine picked in Jello AI’s settings.")
                    : JelloText.t("screens.schematics.engine.autoJello", "Auto uses Jello AI: it fetches from chests it knows and stops when something runs out.");
        }
        return baritone ? JelloText.t("screens.schematics.engine.baritone", "Baritone builds with what is in your bag.")
                : JelloText.t("screens.schematics.engine.jello", "Jello AI fetches from chests it knows and stops when something runs out.");
    }

    private boolean showsEngine() {
        return this.card.getHeightA() >= ENGINE_FROM;
    }

    private static TextField field(CustomGuiScreen parent, String name, int x, int y, int width, String placeholder) {
        TextField field = new TextField(parent, name, x, y, width, 32, TextField.field20741, "", placeholder, ResourceRegistry.JelloLightFont18);
        field.setRoundedThingy(false);
        return field;
    }

    /** A Light 14 text link in the column; returns the x after it. */
    private int link(String name, String text, int x, int y, Runnable action) {
        int width = GuiUx.width(ResourceRegistry.JelloLightFont14, text);
        add(this.controls, new TextButton(this.controls, name, x, y, width, 20, ColorHelper.field27961, text, ResourceRegistry.JelloLightFont14))
                .onClick((screen, button) -> {
                    this.error = null;
                    action.run();
                });
        return x + width + 18;
    }

    private static @Nullable Printer printer() {
        Client client = Client.getInstance();
        return client.moduleManager == null ? null : client.moduleManager.getModuleByClass(Printer.class);
    }

    private BlockPos playerPos() {
        return mc.player != null ? mc.player.blockPosition() : BlockPos.ZERO;
    }

    /** The empty block in front of the face the player looks at (where a block would go). */
    private static @Nullable BlockPos lookedAt() {
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            return hit.getBlockPos().relative(hit.getDirection());
        }
        return null;
    }

    private void moveTo(BlockPos origin) {
        Placement placement = this.manager.active();
        if (placement != null) {
            placement.setOrigin(origin);
            this.manager.changed();
        }
    }

    private void applyOrigin() {
        Placement placement = this.manager.active();
        Integer x = parse(this.originX.getText());
        Integer y = parse(this.originY.getText());
        Integer z = parse(this.originZ.getText());
        if (placement != null && x != null && y != null && z != null) {
            this.moveTo(new BlockPos(x, y, z));
        }
    }

    private void applyLayers() {
        Placement placement = this.manager.active();
        Integer from = parse(this.layerFrom.getText());
        String toText = this.layerTo.getText().trim();
        Integer to = toText.isEmpty() || toText.equalsIgnoreCase("top") || toText.equalsIgnoreCase(JelloText.t("screens.schematics.top", "top")) ? Integer.valueOf(Placement.ALL) : parse(toText);
        if (placement != null && from != null && to != null && from >= 1) {
            placement.setLayers(from - 1, to == Placement.ALL ? Placement.ALL : to - 1);
            this.manager.changed();
        }
    }

    private static @Nullable Integer parse(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void startBuild() {
        PlacementView view = this.manager.activeView();
        SchematicBuilder builder = SchematicBuilder.get();
        if (view == null) {
            this.error = JelloText.t("screens.schematics.err.loading", "The schematic is still loading");
        } else if (!builder.isAvailable()) {
            this.error = JelloText.t("screens.schematics.err.unavailable", "Can’t build here: {0}", builder.unavailableReason());
        } else if (!builder.start(view, false)) {
            this.error = JelloText.t("screens.schematics.err.notStarted", "The build didn’t start");
        } else {
            Printer printer = printer();
            if (printer != null && printer.isEnabled()) {
                printer.setEnabled(false);
            }
        }
    }

    private void togglePrinter() {
        Printer printer = printer();
        if (printer == null) {
            this.error = JelloText.t("screens.schematics.err.noPrinter", "The Printer module is not installed");
            return;
        }
        if (printer.isEnabled()) {
            printer.setEnabled(false);
            return;
        }
        if (printer.isInDevelopment()) {
            this.error = JelloText.t("screens.schematics.err.printerDev", "The Printer is still in development");
            return;
        }
        SchematicBuilder.get().stop();
        printer.setEnabled(true);
    }

    /** Shows the placement's values in fields the user is not typing in. */
    private static void show(TextField field, String value) {
        if (!field.isFocused() && !field.getText().equals(value)) {
            field.setText(value);
        }
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        String query = this.search.getText().trim().toLowerCase(Locale.ROOT);
        List<PickList.Entry> entries = new ArrayList<>();
        for (SchematicManager.SchematicFile file : this.manager.files()) {
            if (!query.isEmpty() && !file.relative().toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            String detail = JelloDraw.join(file.format().displayName(), size(file.size()), file.folder());
            entries.add(new PickList.Entry(file.relative(), icon(file.format()), file.displayName(), detail, true));
        }
        this.files.setEntries(entries);

        Placement placement = this.manager.active();
        this.controls.setSelfVisible(placement != null);
        if (placement != null) {
            show(this.originX, String.valueOf(placement.origin().getX()));
            show(this.originY, String.valueOf(placement.origin().getY()));
            show(this.originZ, String.valueOf(placement.origin().getZ()));
            show(this.layerFrom, String.valueOf(placement.layerMin() + 1));
            show(this.layerTo, placement.layerMax() == Placement.ALL ? JelloText.t("screens.schematics.top", "top") : String.valueOf(placement.layerMax() + 1));
            this.rotation.select(ROTATIONS.indexOf(placement.rotation()));
            this.mirror.select(MIRRORS.indexOf(placement.mirror()));
        }

        this.card.subtitle = engineName();
        this.engine.setSelfVisible(this.showsEngine());
        if (--this.stockAge <= 0) {
            this.stockAge = 60;
            this.stock = mc.player == null ? Map.of() : KnownStock.near(mc.player);
        }

        SchematicBuilder builder = SchematicBuilder.get();
        boolean loaded = this.manager.activeView() != null;
        this.build.setEnabled(loaded && builder.isAvailable() && !builder.isRunning());
        Printer printer = printer();
        boolean printing = printer != null && printer.isEnabled();
        if (printing) {
            this.print.restyle(JelloText.t("screens.schematics.printing", "Printing"), ActionButton.ORANGE);
        } else {
            this.print.restyle(JelloText.t("screens.schematics.print", "Print"), ActionButton.BLUE);
        }
        this.print.setEnabled(loaded && printer != null);
        this.pause.restyle(builder.state() == SchematicBuilder.State.PAUSED ? JelloText.t("screens.schematics.resume", "Resume") : JelloText.t("screens.schematics.pause", "Pause"), ActionButton.GREY);
        this.pause.setEnabled(builder.isRunning());
        this.stop.setEnabled(builder.isRunning() || printing);
    }

    private static ItemStack icon(SchematicFormat format) {
        return new ItemStack(switch (format) {
            case LITEMATIC -> Items.FILLED_MAP;
            case SPONGE -> Items.PAPER;
            case STRUCTURE -> Items.STRUCTURE_BLOCK;
            case MCEDIT -> Items.BOOK;
        });
    }

    private static String size(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return bytes / 1024L + " KB";
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    /** Everything drawn (not clicked) in the column: name, info, field captions, materials, progress. */
    private class Labels extends Element {
        Labels(CustomGuiScreen parent) {
            super(parent, "labels", 0, 0, parent.getWidthA(), parent.getHeightA(), false);
            this.setListening(false);
        }

        @Override
        public void draw(float partialTicks) {
            SchematicsScreen screen = SchematicsScreen.this;
            Placement placement = screen.manager.active();
            if (placement == null) {
                return;
            }
            int x = this.xA;
            int y = this.yA;
            int width = this.widthA;
            Schematic schematic = screen.manager.schematic(placement.file());
            String loadError = screen.manager.loadError(placement.file());
            String name = schematic != null ? schematic.name() : SchematicFormat.stripExtension(placement.file());
            GuiUx.text(ResourceRegistry.JelloLightFont25, x, y + 25, JelloDraw.fit(ResourceRegistry.JelloLightFont25, name, width - 60),
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * partialTicks));
            String info;
            int infoColor = JelloDraw.TEXT;
            if (schematic != null) {
                info = JelloDraw.join(schematic.format().displayName(),
                        schematic.sizeX() + " x " + schematic.sizeY() + " x " + schematic.sizeZ(),
                        JelloText.t("screens.schematics.blocks", "{0} blocks", number(schematic.blockCount())),
                        schematic.regionCount() > 1 ? JelloText.t("screens.schematics.regions", "{0} regions", schematic.regionCount()) : "",
                        schematic.author() != null && !schematic.author().isBlank() ? JelloText.t("screens.schematics.by", "by {0}", schematic.author()) : "",
                        schematic.unknownBlocks().isEmpty() ? "" : JelloText.t("screens.schematics.unknown", "{0} unknown block types", schematic.unknownBlocks().size()));
            } else if (loadError != null) {
                info = loadError;
                infoColor = JelloDraw.RED;
            } else {
                info = JelloText.t("screens.schematics.loadingDots", "Loading...");
            }
            GuiUx.text(ResourceRegistry.JelloLightFont14, x, y + 56, JelloDraw.fit(ResourceRegistry.JelloLightFont14, info, width),
                    RenderUtil2.applyAlpha(infoColor, 0.6F * partialTicks));

            JelloDraw.note(x, y + 86, JelloText.t("screens.schematics.origin", "Origin"), partialTicks);
            JelloDraw.note(x, y + 150, JelloText.t("screens.schematics.rotation", "Rotation (clockwise)"), partialTicks);
            int half = Math.max(200, width / 2);
            JelloDraw.note(x + half, y + 150, JelloText.t("screens.schematics.mirror", "Mirror"), partialTicks);
            String layers = schematic != null ? JelloText.t("screens.schematics.layersOf", "Layers (1 = bottom, of {0})", schematic.sizeY()) : JelloText.t("screens.schematics.layers", "Layers (1 = bottom)");
            JelloDraw.note(x, y + 204, layers, partialTicks);
            GuiUx.text(ResourceRegistry.JelloLightFont14, x + 72, y + 230, JelloText.t("screens.schematics.to", "to"), RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.5F * partialTicks));
            JelloDraw.note(x + half, y + 204, JelloText.t("screens.schematics.preview", "Preview"), partialTicks);
            GuiUx.text(ResourceRegistry.JelloLightFont14, x + half + 30, y + 238, JelloText.t("screens.schematics.box", "Box"), RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.7F * partialTicks),
                    FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
            GuiUx.text(ResourceRegistry.JelloLightFont14, x + half + 130, y + 238, JelloText.t("screens.schematics.ghosts", "Ghost blocks"), RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.7F * partialTicks),
                    FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);

            // Progress and state above the buttons.
            BuildProgress progress = screen.manager.progress();
            int barY = y + screen.buttonsY - 18;
            int statusY = barY - 22;
            float fraction = progress.fraction();
            JelloDraw.bar(x, barY, width, schematic == null ? 0.0F : fraction, progress.done() ? JelloDraw.GREEN : JelloDraw.BLUE, partialTicks);
            String status = schematic == null ? "" : JelloDraw.join(
                    progress.total() == 0L && !progress.complete() ? JelloText.t("screens.schematics.checking", "Checking the world...") : JelloText.t("screens.schematics.built", "{0}% built", Math.round(fraction * 100.0F)),
                    JelloText.t("screens.schematics.of", "{0} of {1}", number(progress.correct()), number(progress.total())),
                    progress.wrong() > 0L ? JelloText.t("screens.schematics.wrong", "{0} wrong", number(progress.wrong())) : "",
                    progress.unloaded() > 0L ? JelloText.t("screens.schematics.notLoaded", "{0} not loaded", number(progress.unloaded())) : "",
                    stateText());
            String error = screen.error;
            GuiUx.text(ResourceRegistry.JelloLightFont14, x, statusY,
                    JelloDraw.fit(ResourceRegistry.JelloLightFont14, error != null ? error : status, width),
                    RenderUtil2.applyAlpha(error != null ? JelloDraw.RED : JelloDraw.TEXT, (error != null ? 0.9F : 0.6F) * partialTicks));

            // Materials between the controls and the status line.
            int top = y + 270;
            int bottom = statusY - 10;
            if (screen.showsEngine()) {
                int engineY = y + screen.buttonsY - ENGINE_UP;
                JelloDraw.note(x, engineY - 22, JelloText.t("screens.schematics.engine.label", "Build with"), partialTicks);
                int helpX = Math.max(260, screen.engine.getWidthA() + 20);
                String help = engineHelp();
                GuiUx.draw(c -> {
                    float lineY = engineY;
                    for (String line : c.wrap(Ui6Context.light(), help, 13.5F, width - helpX, 2)) {
                        c.text(Ui6Context.light(), line, x + helpX, lineY, 13.5F, RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.6F * partialTicks));
                        lineY += 18.0F;
                    }
                });
                bottom = engineY - 32;
            }
            this.drawMaterials(x, top, width, bottom, partialTicks);
            super.draw(partialTicks);
        }

        private String stateText() {
            SchematicBuilder builder = SchematicBuilder.get();
            Printer printer = printer();
            if (builder.state() == SchematicBuilder.State.BUILDING) {
                return JelloText.t("screens.schematics.state.running", "Building");
            } else if (builder.state() == SchematicBuilder.State.PAUSED) {
                return JelloText.t("screens.schematics.state.held", "Paused");
            } else if (printer != null && printer.isEnabled()) {
                return printer.missingItem() != null ? JelloText.t("screens.schematics.outOf", "Printing, out of {0}", new ItemStack(printer.missingItem()).getHoverName().getString()) : JelloText.t("screens.schematics.printing", "Printing");
            } else if (builder.state() == SchematicBuilder.State.DONE) {
                return JelloText.t("screens.schematics.state.done", "Finished");
            }
            return "";
        }

        private void drawMaterials(int x, int top, int width, int bottom, float alpha) {
            List<Materials.Entry> materials = SchematicsScreen.this.manager.materials();
            boolean infinite = mc.player != null && mc.player.hasInfiniteMaterials();
            if (bottom - top < ROW + 20) {
                // Short window: one summary line instead of the list.
                if (bottom - top >= 14 && !materials.isEmpty()) {
                    long lacking = materials.stream().filter(e -> e.need() > 0L && e.status(infinite) != Materials.Status.ENOUGH).count();
                    JelloDraw.note(x, bottom - 14, JelloText.t("screens.schematics.materials.summary", "Materials: {0} kinds{1}", materials.size(), (lacking > 0L ? JelloText.t("screens.schematics.materials.lacking", ", {0} not enough", lacking) : JelloText.t("screens.schematics.materials.all", ", all in your inventory"))), alpha);
                }
                return;
            }
            JelloDraw.rule(x, top - 8, width, alpha);
            JelloDraw.note(x, top, materials.isEmpty() ? JelloText.t("screens.schematics.materials", "Materials") : JelloText.t("screens.schematics.materials.have", "Materials (have / still needed)"), alpha);
            int rows = (bottom - top - 20) / ROW;
            // One column while they fit, with what the known chests hold beside each; else two.
            int columns = width >= 420 && materials.size() > rows ? 2 : 1;
            int columnWidth = columns == 1 && width >= 420 ? 300 : width / columns;
            int capacity = rows * columns;
            int shown = materials.size() > capacity ? capacity - 1 : materials.size();
            for (int i = 0; i < shown; i++) {
                Materials.Entry entry = materials.get(i);
                int cx = x + (i / rows) * columnWidth;
                int cy = top + 20 + (i % rows) * ROW;
                int color = switch (entry.status(infinite)) {
                    case ENOUGH -> JelloDraw.GREEN;
                    case SOME -> JelloDraw.ORANGE;
                    case NONE -> JelloDraw.RED;
                };
                if (entry.need() == 0L) {
                    color = JelloDraw.GREY;
                }
                JelloDraw.item(new ItemStack(entry.item()), cx, cy + 1, 18);
                String count = entry.need() == 0L ? JelloText.t("screens.schematics.done", "done") : (infinite ? JelloText.t("screens.schematics.creative", "creative") : number(entry.have())) + " / " + number(entry.need());
                int countWidth = GuiUx.width(ResourceRegistry.JelloLightFont14, count);
                String label = new ItemStack(entry.item()).getHoverName().getString();
                GuiUx.text(ResourceRegistry.JelloLightFont14, cx + 24, cy + 3,
                        JelloDraw.fit(ResourceRegistry.JelloLightFont14, label, columnWidth - 24 - countWidth - 24),
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.7F * alpha));
                GuiUx.text(ResourceRegistry.JelloLightFont14, cx + columnWidth - 16 - countWidth, cy + 3, count,
                        RenderUtil2.applyAlpha(color, 0.95F * alpha));
                KnownStock.Held held = entry.need() == 0L || infinite ? null : SchematicsScreen.this.stock.get(entry.item());
                if (held != null && columns == 1 && width >= 420) {
                    int muted = RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.6F * alpha);
                    String where = held.chests() == 1
                            ? JelloText.t("screens.schematics.held.one", "{0} in {1}, {2}", number(held.count()), held.name(), AiWords.distance(held.distance()))
                            : JelloText.t("screens.schematics.held.more", "{0} in {1} chests, the nearest {2}, {3}", number(held.count()), held.chests(), held.name(), AiWords.distance(held.distance()));
                    GuiUx.draw(c -> AiIcon.BOX.draw(c, cx + 300, cy + 2, 16.0F, muted));
                    GuiUx.text(ResourceRegistry.JelloLightFont14, cx + 324, cy + 3,
                            JelloDraw.fit(ResourceRegistry.JelloLightFont14, where, width - 324), muted);
                }
            }
            if (shown < materials.size()) {
                int i = shown;
                int cx = x + (i / rows) * columnWidth;
                int cy = top + 20 + (i % rows) * ROW;
                JelloDraw.note(cx + 24, cy + 3, JelloText.t("screens.schematics.andMore", "and {0} more", materials.size() - shown), alpha);
            }
        }
    }
}
