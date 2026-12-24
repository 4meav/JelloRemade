package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.schematic.MapArtScreen;
import com.mentalfrostbyte.jello.module.impl.world.Printer;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.FileIcons;
import com.mentalfrostbyte.jello.schematic.Placement;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicFormat;
import com.mentalfrostbyte.jello.schematic.SchematicHelper;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import com.mentalfrostbyte.jello.schematic.render.SchematicPicture;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Schematics (boards R4 to R6): the files on the left, and for the one that is placed four tabs: where it stands, which
 * blocks it is built of, how often it stands there, and where its materials come from. Everything it does goes through
 * {@link SchematicManager} and {@link SchematicHelper}, as {@code .schematic} does.
 */
public final class AiSchematicsScreen extends AiScreen {
    static final float W = 1600.0F;
    static final float H = 724.0F;
    /** The column of the tabs' own rows, on the card. */
    static final float LEFT = 310.0F;
    static final float RIGHT = 870.0F;
    static final float ROW = 64.0F;
    private static final float FILE = 58.0F;
    /** Where the design screen saves. */
    private static final String DESIGNS = "designs/";

    public enum Tab {
        PLACE, SWAP, REPEAT, MATERIALS
    }

    private final SchematicManager manager = SchematicManager.get();
    private final Ui6TextModel search = new Ui6TextModel().maxLength(60);
    private final AiSchematicPlace place = new AiSchematicPlace();
    private final AiSchematicSwap swap = new AiSchematicSwap();
    private final AiSchematicRepeat repeat = new AiSchematicRepeat();
    private final AiSchematicNeeds needs = new AiSchematicNeeds();
    private final SchematicPicture picture = new SchematicPicture();
    private Tab tab = Tab.PLACE;

    public AiSchematicsScreen(@Nullable Screen parent) {
        super(AiWords.t("ai.schem.title", "Schematics"), parent);
    }

    public AiSchematicsScreen tab(Tab tab) {
        this.tab = tab;
        return this;
    }

    @Override
    protected boolean alwaysSix() {
        return true;
    }

    @Override
    public void added() {
        super.added();
        this.manager.refresh(); // files saved while it was closed
    }

    @Override
    public HubPage hubPage() {
        return HubPage.BUILDS;
    }

    @Override
    public String hubTitle() {
        return AiWords.t("ai.schem.title", "Schematics");
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        float x = this.ox + 160.0F;
        float y = this.oy + 196.0F;
        AiKit.engineFrame(ui, AiWords.t("ai.schem.title", "Schematics"), x, y, W, H);
        this.files(ui, x, y);
        AiKit.divV(ui, x + 284.0F, y + 24.0F, H - 48.0F);

        Placement placement = this.manager.active();
        PlacementView view = this.manager.activeView();
        if (placement == null || view == null) {
            this.nothing(ui, placement, x + LEFT, y);
            return;
        }

        this.header(ui, view.schematic(), x, y);
        switch (this.tab) {
            case PLACE -> this.place.draw(ui, view, x, y);
            case SWAP -> this.swap.draw(ui, view, x, y);
            case REPEAT -> this.repeat.draw(ui, view, x, y);
            case MATERIALS -> this.needs.draw(ui, view, x, y);
        }

        if (this.tab != Tab.MATERIALS) {
            this.picture.draw(ui, "schem-picture", view, x + 916.0F, y + 82.0F, 654.0F, 540.0F, AiLook.rTile());
            if (this.picture.layersLeftOut() > 0) {
                AiKit.chip(ui, AiWords.t("ai.designscreen.left_out", "Too big to show whole: the top {0} layers are left out", this.picture.layersLeftOut()),
                        Chip.WA, false, x + 934.0F, y + 582.0F);
            }
        }

        this.bottom(ui, view, x, y);
        if (this.tab == Tab.SWAP) {
            this.swap.popup(ui, view); // over the picture and the buttons
        }
    }

    // ------------------------------------------------------------------------------------------------ the files

    private void files(Ui6Context ui, float x, float y) {
        AiKit.field(ui, "schem-search", this.search, x + 22.0F, y + 26.0F, 240.0F, 40.0F, AiWords.t("ai.schem.search", "Search"), AiIcon.SEARCH);
        String typed = this.search.text().trim().toLowerCase(Locale.ROOT);
        List<SchematicManager.SchematicFile> files = this.manager.files().stream()
                .filter(f -> typed.isEmpty() || f.relative().toLowerCase(Locale.ROOT).contains(typed)).toList();
        Placement active = this.manager.active();
        float top = y + 82.0F;
        float h = H - 82.0F - 146.0F;
        if (files.isEmpty()) {
            AiKit.para(ui, typed.isEmpty() ? AiWords.t("ai.schem.no_files", "No schematics yet. Put files in the schematics folder, or make one:")
                    : AiWords.t("ai.schem.no_match", "No file with that name"), x + 28.0F, top + 8.0F, 228.0F, 14.0F, 20.0F,
                    AiLook.muted(), Ui6Canvas.Align.LEFT, 4);
        }

        Ui6Scroll scroll = Ui6Scroll.of(ui, "schem-files");
        float at = top - scroll.begin(ui, "schem-files", x + 12.0F, top, 264.0F, h, files.size() * FILE);
        for (SchematicManager.SchematicFile file : files) {
            if (at + 54.0F > top && at < top + h) {
                this.file(ui, file, x + 16.0F, at, active != null && active.file().equals(file.relative()));
            }

            at += FILE;
        }

        scroll.end(ui);
        if (this.link(ui, "schem-folder", AiIcon.MAP, AiWords.t("ai.schem.folder", "Open the folder"), x + 28.0F, y + H - 132.0F)) {
            Blaze3D.openPath(this.manager.schematicsDir());
        }

        Ui6Input.State again = ui.input.widget("schem-refresh", x + 236.0F, y + H - 136.0F, 26.0F, 26.0F, true);
        AiIcon.RETRY.draw(ui.canvas(), x + 240.5F, y + H - 131.5F, 17.0F, again.hovered() || again.focusVisible() ? AiLook.accent() : AiLook.muted());
        ui.tooltip("schem-refresh-tip", again.hovered(), AiWords.t("ai.schem.refresh", "Look for new files"));
        if (again.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        if (again.clicked()) {
            this.manager.refresh();
        }

        if (this.link(ui, "schem-design", AiIcon.SPARK, AiWords.t("ai.schem.design", "Design a new one"), x + 28.0F, y + H - 96.0F)) {
            AiScreens.design(this);
        }

        if (this.link(ui, "schem-from-picture", AiIcon.PLUS, AiWords.t("ai.schem.from_picture", "From a picture"), x + 28.0F, y + H - 60.0F)) {
            MapArtScreen.open(this);
        }
    }

    private void file(Ui6Context ui, SchematicManager.SchematicFile file, float x, float y, boolean selected) {
        Ui6Input.State st = AiKit.row(ui, AiKit.part("schem-file", file.relative()), x, y, 252.0F, 54.0F, selected, true);
        String icon = FileIcons.of(file);
        AiKit.item(ui, icon != null ? icon : switch (file.format()) {
            case LITEMATIC -> "minecraft:filled_map";
            case SPONGE -> "minecraft:paper";
            case STRUCTURE -> "minecraft:structure_block";
            case MCEDIT -> "minecraft:book";
        }, x + 12.0F, y + 14.0F, 26.0F);
        AiKit.textFit(ui, AiLook.ui(), name(file.relative(), file.displayName()), x + 50.0F, y + 9.0F, 16.0F, AiLook.ink(), 194.0F);
        AiKit.textFit(ui, AiLook.ui(), sub(file), x + 50.0F, y + 29.0F, 12.0F, AiLook.muted(), 194.0F);
        ui.tooltip(AiKit.part("schem-file-tip", file.relative()), st.hovered(), file.relative() + " · " + size(file.size()));
        if (st.clicked() && this.minecraft.level != null) {
            this.manager.select(file.relative(), null);
        }
    }

    /** A design's file as its name again: "oak-cabin-2" is "Oak cabin 2". */
    static String name(String relative, String file) {
        return !relative.startsWith(DESIGNS) || file.isEmpty() ? file : file.substring(0, 1).toUpperCase(Locale.ROOT) + file.substring(1).replace('-', ' ');
    }

    /** "Designed with Jello · today", "Structure", "Litematica · castles". */
    static String sub(SchematicManager.SchematicFile file) {
        if (file.relative().startsWith(DESIGNS)) {
            return AiWords.t("ai.schem.designed", "Designed with Jello · {0}", day(file.modified(), LocalDate.now(), ZoneId.systemDefault()));
        }

        return file.folder().isEmpty() ? file.format().displayName() : file.format().displayName() + " · " + file.folder();
    }

    /** "today", "yesterday", "Mon", "12 Dec". */
    static String day(long atMs, LocalDate today, ZoneId zone) {
        LocalDate at = LocalDate.ofInstant(Instant.ofEpochMilli(atMs), zone);
        return !at.isBefore(today) ? AiWords.t("ai.schem.today", "today") : at.equals(today.minusDays(1)) ? AiWords.t("ai.time.day", "yesterday")
                : AiWords.when(atMs);
    }

    static String size(long bytes) {
        return bytes < 1024L ? bytes + " B" : bytes < 1024L * 1024L ? bytes / 1024L + " KB" : String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }

    private boolean link(Ui6Context ui, Object id, AiIcon icon, String text, float x, float y) {
        float w = 25.0F + ui.textWidth(AiLook.ui(), text, 15.0F);
        Ui6Input.State st = ui.input.widget(id, x - 6.0F, y - 6.0F, w + 12.0F, 30.0F, true);
        int ink = st.pressed() || st.hovered() ? Ui6Color.darken(AiLook.accent(), 0.12F) : AiLook.accent();
        icon.draw(ui.canvas(), x, y + 0.5F, 17.0F, ink);
        ui.textMiddle(AiLook.ui(), text, x + 25.0F, y + 9.0F, 15.0F, ink);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        if (st.focusVisible()) {
            ui.canvas().roundRect(x - 6.0F, y - 6.0F, w + 12.0F, 30.0F, 8.0F, 0, 2.0F, AiLook.accent(0.5F));
        }

        return st.clicked();
    }

    // ------------------------------------------------------------------------------------------------ the head

    private void header(Ui6Context ui, Schematic schematic, float x, float y) {
        String[] tabs = {AiWords.t("ai.schem.tab.place", "Place"), AiWords.t("ai.schem.tab.swap", "Swap blocks"),
                AiWords.t("ai.schem.tab.repeat", "Repeat"), AiWords.t("ai.schem.tab.materials", "Materials")};
        String facts = size(schematic.sizeX(), schematic.sizeY(), schematic.sizeZ()) + " · " + blocks(schematic.blockCount());
        float cy = y + 44.0F;
        float segW = AiKit.segWidth(ui, tabs, 14.0F);
        float chipW = AiKit.chipWidth(ui, facts, false, 13.0F);
        String name = ui.canvas().fit(AiLook.medium(), schematic.name(), AiLook.h2(), W - LEFT - 30.0F - segW - chipW - 44.0F);
        float at = x + LEFT + ui.textMiddle(AiLook.medium(), name, x + LEFT, cy, AiLook.h2(), AiLook.ink()) + 14.0F;
        AiKit.chip(ui, facts, Chip.NEU, false, at, cy - 13.0F);
        this.tab = Tab.values()[AiKit.seg(ui, "schem-tab", at + chipW + 30.0F, y + 26.0F, tabs, this.tab.ordinal())];
    }

    static String size(int x, int y, int z) {
        return AiWords.t("ai.card.area_size", "{0} × {1} × {2}", x, y, z);
    }

    static String blocks(long n) {
        return n == 1 ? AiWords.t("ai.schem.block_one", "1 block") : AiWords.t("ai.schem.blocks", "{0} blocks", AiWords.num(n));
    }

    /** No file picked, or it isn't loaded. */
    private void nothing(Ui6Context ui, @Nullable Placement placement, float x, float y) {
        String error = placement == null ? null : this.manager.loadError(placement.file());
        String title;
        String body;
        if (this.minecraft.level == null) {
            title = AiWords.t("ai.schem.no_world", "Join a world first");
            body = AiWords.t("ai.schem.no_world_body", "A schematic stands somewhere in a world.");
        } else if (placement == null) {
            title = this.manager.files().isEmpty() ? AiWords.t("ai.schem.empty", "No schematics yet") : AiWords.t("ai.schem.pick", "Pick a schematic");
            body = AiWords.t("ai.schem.pick_body", "It then stands where you are, and you can move, change and build it.");
        } else {
            title = SchematicFormat.stripExtension(placement.file());
            body = error != null ? error : AiWords.t("ai.schem.loading", "Loading …");
        }

        float mid = x + (W - LEFT) / 2.0F - 15.0F;
        Ui6Canvas c = ui.canvas();
        AiIcon.BOX.draw(c, mid - 20.0F, y + 250.0F, 40.0F, AiLook.faint());
        ui.textMiddle(AiLook.medium(), c.fit(AiLook.medium(), title, 20.0F, 1100.0F), mid, y + 318.0F, 20.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        ui.textMiddle(AiLook.ui(), c.fit(AiLook.ui(), body, 15.0F, 1100.0F), mid, y + 348.0F, 15.0F, error != null ? AiLook.danger() : AiLook.muted(),
                Ui6Canvas.Align.CENTER);
        if (placement != null) {
            String hide = AiWords.t("ai.schem.hide", "Put it away");
            if (AiKit.button(ui, "schem-hide", mid - AiKit.buttonWidth(ui, Btn.SEC, hide, null, false) / 2.0F, y + 384.0F, Btn.SEC, hide, null, false, true)) {
                this.manager.deselect();
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ the buttons

    static @Nullable Printer printer() {
        Client client = Client.getInstance();
        return client.moduleManager == null ? null : client.moduleManager.getModuleByClass(Printer.class);
    }

    private void bottom(Ui6Context ui, PlacementView view, float x, float y) {
        SchematicBuilder builder = SchematicBuilder.get();
        List<AiKit.Button> row = new ArrayList<>();
        boolean queue = shift();
        boolean legit = JelloAi.get().legit();
        String later = AiWords.t("ai.goto.add_queue", "Add to queue");
        if (this.tab == Tab.PLACE) {
            row.add(new AiKit.Button("hide", Btn.SEC, AiWords.t("ai.schem.hide", "Put it away"), null));
        }

        if (this.tab == Tab.MATERIALS && !builder.isRunning()) {
            row.add(new AiKit.Button("only", Btn.SEC, AiWords.t("ai.schem.only_get", "Only get them"), AiIcon.BOX, false, !legit && this.needs.some()));
            row.add(new AiKit.Button("get", Btn.PRI, queue ? later : AiWords.t("ai.schem.get_build", "Get them, then build"), AiIcon.PLAY, false, !legit));
        } else if (this.tab != Tab.MATERIALS) {
            row.add(new AiKit.Button("show", Btn.SEC, AiWords.t("ai.schem.show", "Show in the world"), AiIcon.EYE));
        }

        if (builder.isRunning()) { // one build at a time: what it does instead of starting another
            boolean paused = builder.state() == SchematicBuilder.State.PAUSED;
            row.add(new AiKit.Button("pause", Btn.SEC, paused ? AiWords.t("ai.schem.resume", "Resume") : AiWords.t("ai.schem.pause", "Pause"),
                    paused ? AiIcon.PLAY : AiIcon.PAUSE));
            row.add(new AiKit.Button("stop", Btn.DAN, AiWords.t("ai.schem.stop", "Stop"), AiIcon.STOP));
        } else if (this.tab != Tab.MATERIALS) {
            int copies = view.repeat().copies();
            row.add(new AiKit.Button("build", Btn.PRI, queue && jelloBuilds() ? later : copies > 1 ? AiWords.t("ai.schem.build_all", "Build all {0}", copies)
                    : AiWords.t("ai.schem.build", "Build"), AiIcon.PLAY, false, builder.isAvailable()));
        }

        float w = -10.0F;
        for (AiKit.Button b : row) {
            w += AiKit.buttonWidth(ui, b.kind(), b.label(), b.icon(), b.sm()) + 10.0F;
        }

        w = Math.min(w, W - LEFT - 30.0F);
        Object hit = AiKit.buttons(ui, x + W - 30.0F - w, y + H - 72.0F, w, 10.0F, row);
        if (hit == null) {
            return;
        }

        switch ((String) hit) {
            case "hide" -> this.manager.deselect();
            case "show" -> this.showInWorld(view);
            case "build" -> this.build(view, queue && jelloBuilds());
            case "only" -> this.close(AiActions.run(JobSpec.Build.materials(view.schematic().name()), queue), queue);
            case "get" -> this.gather(view, queue);
            case "pause" -> {
                if (builder.state() == SchematicBuilder.State.PAUSED) {
                    builder.resume();
                } else {
                    builder.pause();
                }
            }
            default -> builder.stop();
        }
    }

    /** Started: to the game, as every setup screen does. Queued: back to where it was opened from. */
    private void close(boolean accepted, boolean queued) {
        if (accepted && queued) {
            this.onClose();
        } else if (accepted) {
            this.minecraft.gui.setScreen(null);
        }
    }

    static boolean jelloBuilds() {
        return !PathingService.get().buildEngineName().startsWith("Baritone");
    }

    private void build(PlacementView view, boolean queue) {
        SchematicBuilder builder = SchematicBuilder.get();
        JobSpec.Build job = new JobSpec.Build(false, view.schematic().name());
        if (queue) {
            this.close(AiActions.run(job, true), true);
        } else if (!builder.isAvailable()) {
            AiActions.toast(AiWords.t("ai.schem.cant_build", "Can't build here"), builder.unavailableReason());
        } else {
            this.begin(view, jelloBuilds() ? job : null, () -> builder.start(view, false));
        }
    }

    private void gather(PlacementView view, boolean queue) {
        JobSpec.Build job = new JobSpec.Build(false, view.schematic().name(), true, null);
        if (queue) {
            this.close(AiActions.run(job, true), true);
        } else {
            this.begin(view, job, () -> SchematicHelper.get().gather().ok());
        }
    }

    /**
     * Starts a build through {@link SchematicBuilder}, which follows it. The server's rules are asked about first ({@code
     * job}, when Jello AI builds), because the builder only says whether it began.
     */
    private void begin(PlacementView view, JobSpec.@Nullable Build job, Supplier<Boolean> start) {
        if (job != null) {
            StartResult would = JelloAi.get().check(job).verdict();
            if (would.outcome() == StartResult.Outcome.NEEDS_ANSWER) {
                AiScreens.askRules(this, would, () -> this.begin(view, job, start));
                return;
            }

            if (!would.accepted()) {
                AiActions.toast(AiWords.t("ai.toast.refused", "Jello AI can't do that"), would.reason());
                return;
            }
        }

        if (!start.get()) {
            AiActions.toast(AiWords.t("ai.schem.not_started", "The build didn't start"), SchematicBuilder.get().unavailableReason());
            return;
        }

        Printer printer = printer();
        if (printer != null && printer.isEnabled()) {
            printer.setEnabled(false); // two of them would fight over the hand
        }

        this.close(true, false);
    }

    /** Out of the screen, with its box and blocks drawn where it stands. */
    private void showInWorld(PlacementView view) {
        this.manager.setPreviewEnabled(true);
        this.manager.setGhostsEnabled(true);
        Minecraft mc = this.minecraft;
        mc.gui.setScreen(null);
        double far = mc.player == null ? 0.0 : Math.sqrt(mc.player.blockPosition().distSqr(view.min().offset(view.size().getX() / 2, 0, view.size().getZ() / 2)));
        AiActions.toast(AiWords.t("ai.schem.shown", "{0} stands in the world now", view.schematic().name()),
                AiWords.t("ai.schem.shown_body", "Only a picture, {0} away. Open Schematics again to build it.", AiWords.distance(far)));
    }

    // ------------------------------------------------------------------------------------------------ shared by the tabs

    /** "Blocks" over "1,107". */
    static void fact(Ui6Context ui, String title, String value, float x, float y, float w) {
        AiKit.text(ui, AiLook.ui(), title, x, y, 13.0F, AiLook.muted());
        AiKit.textFit(ui, AiLook.medium(), value, x, y + 17.0F, 19.0F, AiLook.ink(), w);
    }

    /** Blocks still to place, all of them while the world is being looked over. */
    static long left(PlacementView view) {
        BuildProgress p = SchematicManager.get().progress();
        return p.complete() ? Math.max(0, p.total() - p.correct()) : view.visibleBlockCount();
    }

    /** What the builder or the printer is doing, or "". */
    static String state() {
        SchematicBuilder builder = SchematicBuilder.get();
        Printer printer = printer();
        if (builder.state() == SchematicBuilder.State.BUILDING) {
            return AiWords.t("screens.schematics.state.running", "Building");
        } else if (builder.state() == SchematicBuilder.State.PAUSED) {
            return AiWords.t("screens.schematics.state.held", "Paused");
        } else if (printer != null && printer.isEnabled()) {
            return printer.missingItem() != null ? AiWords.t("screens.schematics.outOf", "Printing, out of {0}",
                    new ItemStack(printer.missingItem()).getHoverName().getString()) : AiWords.t("screens.schematics.printing", "Printing");
        }

        return builder.state() == SchematicBuilder.State.DONE ? AiWords.t("screens.schematics.state.done", "Finished") : "";
    }
}
