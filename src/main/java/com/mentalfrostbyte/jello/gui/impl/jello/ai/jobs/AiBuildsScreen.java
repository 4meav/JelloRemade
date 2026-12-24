package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.gui.impl.jello.schematic.MapArtScreen;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.FileIcons;
import com.mentalfrostbyte.jello.schematic.Materials;
import com.mentalfrostbyte.jello.schematic.Placement;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.render.SchematicPicture;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Jello Hub's Builds (board S4): a new design at the top, the newest schematics with their pictures below, and what
 * the one in the world still needs. A build opens in {@link AiSchematicsScreen}, a new one in {@link AiDesignScreen}.
 */
public final class AiBuildsScreen extends AiScreen {
    private static final float W = JelloHub.PANE_W;
    private static final int CARDS = 4;
    /** Bigger files keep their icon: a picture of them would take too long for a small card. */
    private static final long PICTURE_MOST = 200_000L;

    private final SchematicManager manager = SchematicManager.get();
    private final Object wordsId = AiKit.part(this, "words");
    private final Ui6TextModel words = new Ui6TextModel().maxLength(400);
    private final Map<String, PlacementView> views = new HashMap<>();
    private final Map<String, SchematicPicture> pictures = new HashMap<>();
    private List<Materials.Entry> needs = List.of();
    private long needsAt;

    public AiBuildsScreen(@Nullable Screen parent) {
        super("Builds", parent);
    }

    @Override
    public HubPage hubPage() {
        return HubPage.BUILDS;
    }

    @Override
    protected Board board() {
        return new Board(0.0F, 0.0F, JelloHub.PANE_W, JelloHub.PANE_H);
    }

    @Override
    protected boolean alwaysSix() {
        return true;
    }

    @Override
    public void added() {
        super.added();
        this.manager.refresh();
    }

    @Override
    public void removed() {
        super.removed();
        this.pictures.values().forEach(SchematicPicture::release);
        this.pictures.clear();
        this.views.clear();
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        float x = this.ox;
        float y = this.oy;
        this.banner(ui, x, y);
        float at = y + 200.0F;
        List<SchematicManager.SchematicFile> files = this.files();
        AiKit.sect(ui, AiWords.t("ai.builds.yours", "Your builds"), x, at);
        float right = x + W;
        if (files.size() > CARDS) {
            String all = AiWords.t("ai.builds.all", "All {0}", files.size());
            if (this.link(ui, "all", AiIcon.LIST, all, right, at)) {
                this.open(new AiSchematicsScreen(this));
                return;
            }

            right -= this.linkWidth(ui, all) + 26.0F;
        }

        String folder = AiWords.t("ai.schem.folder", "Open the folder");
        if (this.link(ui, "folder", AiIcon.BOX, folder, right, at)) {
            Blaze3D.openPath(this.manager.schematicsDir());
        }

        right -= this.linkWidth(ui, folder) + 26.0F;
        if (this.link(ui, "picture", AiIcon.PLUS, AiWords.t("ai.schem.from_picture", "From a picture"), right, at)) {
            MapArtScreen.open(this);
            return;
        }

        float w = (W - 16.0F * (CARDS - 1)) / CARDS;
        float top = y + 228.0F;
        if (files.isEmpty()) {
            AiKit.dashedBox(ui, x, top, W, 330.0F, AiLook.rTile(), 1.5F, 0x29000000);
            AiIcon.BOX.draw(ui.canvas(), x + W * 0.5F - 20.0F, top + 104.0F, 40.0F, AiLook.faint());
            ui.textMiddle(AiLook.medium(), AiWords.t("ai.schem.empty", "No schematics yet"), x + W * 0.5F, top + 172.0F, 20.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.builds.empty_sub", "Describe one above, or put schematic files in the folder."), x + W * 0.5F, top + 202.0F, 15.0F,
                    AiLook.muted(), Ui6Canvas.Align.CENTER);
        }

        for (int i = 0; i < Math.min(CARDS, files.size()); i++) {
            this.card(ui, files.get(i), x + i * (w + 16.0F), top, w);
        }

        this.needs(ui, x, y + 578.0F);
    }

    /** The one in the world first, then the newest. */
    private List<SchematicManager.SchematicFile> files() {
        Placement active = this.manager.active();
        List<SchematicManager.SchematicFile> files = new ArrayList<>(this.manager.files());
        files.sort(Comparator.comparing((SchematicManager.SchematicFile f) -> active == null || !active.file().equals(f.relative()))
                .thenComparing(Comparator.comparingLong(SchematicManager.SchematicFile::modified).reversed()));
        return files;
    }

    private void banner(Ui6Context ui, float x, float y) {
        Ui6Canvas c = ui.canvas();
        c.gradientH(x, y, W, 176.0F, 20.0F, 0xFF20508F, 0xFF66B1E6);
        ui.textMiddle(AiLook.medium(), AiWords.t("ai.builds.what", "What do you want to build?"), x + 28.0F, y + 40.0F, 24.0F, 0xFFFFFFFF);
        float fx = x + 28.0F;
        float fy = y + 76.0F;
        float fw = W - 56.0F;
        c.roundRect(fx, fy, fw, 60.0F, 18.0F, 0xF7FFFFFF);
        if (this.wordsId.equals(ui.input.focus())) {
            c.roundRect(fx - 1.0F, fy - 1.0F, fw + 2.0F, 62.0F, 19.0F, 0, 2.0F, AiLook.accent(0.6F));
        }

        AiIcon.SPARK.draw(c, fx + 20.0F, fy + 19.0F, 22.0F, AiLook.accent());
        String label = AiWords.t("ai.builds.design", "Design it");
        float bw = AiKit.buttonWidth(ui, Btn.PRI, label, null, false);
        boolean go = AiKit.button(ui, "design", fx + fw - 10.0F - bw, fy + (60.0F - AiKit.buttonHeight(false)) * 0.5F, Btn.PRI, label, null, false, true);
        Ui6TextField.Bare look = new Ui6TextField.Bare(AiLook.ui(), 17.0F, AiLook.ink(), AiLook.muted(), AiLook.accent(), AiLook.accent(0.25F));
        float tw = fw - 54.0F - bw - 30.0F;
        Ui6TextField.bareInput(ui, this.wordsId, this.words, fx + 54.0F, fy, tw, 60.0F, look);
        Ui6TextField.bareDraw(ui, this.wordsId, this.words, fx + 54.0F, fy, tw, 60.0F, AiWords.t("ai.designscreen.idea.cabin", "A small oak cabin with a porch"), look);
        if (go || this.words.submitted()) {
            String said = this.words.text().strip();
            AiDesignScreen design = new AiDesignScreen(this);
            this.open(design);
            if (!said.isEmpty()) {
                this.words.setText("");
                design.ask(said);
            }
        }
    }

    private void card(Ui6Context ui, SchematicManager.SchematicFile file, float x, float y, float w) {
        Placement active = this.manager.active();
        boolean here = active != null && active.file().equals(file.relative());
        Ui6Input.State st = AiKit.tileButton(ui, AiKit.part("build", file.relative()), x, y, w, 330.0F, true);
        Ui6Canvas c = ui.canvas();
        c.push();
        c.clip(x, y, w, 206.0F);
        c.gradientV(x, y, w, 206.0F + AiLook.rTile(), AiLook.rTile(), 0xFFDCE8F6, 0xFFEAF1FA);
        c.pop();
        PlacementView view = here ? this.manager.activeView() : this.view(file);
        SchematicPicture picture = null;
        if (view != null && view.visibleBlockCount() <= PICTURE_MOST) {
            picture = this.pictures.computeIfAbsent(file.relative(), k -> SchematicPicture.own());
        }

        c.push();
        c.clip(x, y, w, 206.0F);
        boolean drawn = picture != null && picture.still(ui, view, x, y, w, 206.0F + AiLook.rTile(), AiLook.rTile());
        c.pop();
        if (!drawn) {
            String icon = FileIcons.of(file);
            AiKit.item(ui, icon != null ? icon : "minecraft:structure_block", x + w * 0.5F - 44.0F, y + 59.0F, 88.0F);
        }

        AiKit.textFit(ui, AiLook.ui(), AiSchematicsScreen.name(file.relative(), file.displayName()), x + 18.0F, y + 220.0F, 17.0F, AiLook.ink(), w - 36.0F);
        String sub = view == null ? AiSchematicsScreen.sub(file) : AiSchematicsScreen.blocks(view.schematic().blockCount()) + " · " + AiSchematicsScreen.sub(file);
        AiKit.textFit(ui, AiLook.ui(), sub, x + 18.0F, y + 243.0F, 14.0F, AiLook.muted(), w - 36.0F);
        BuildProgress progress = here ? this.manager.progress() : BuildProgress.EMPTY;
        AiSchematicsScreen.Tab open = null;
        if (here && progress.total() > 0L && progress.correct() > 0L) {
            boolean done = progress.done();
            AiKit.text(ui, AiLook.ui(), done ? AiWords.t("ai.builds.done", "Built") : AiWords.t("ai.builds.built", "{0}% built", (int) Math.floor(progress.fraction() * 100.0F)),
                    x + 18.0F, y + 276.0F, 14.0F, AiLook.ink());
            if (!done && this.words(ui, "carryOn", AiWords.t("ai.builds.carry_on", "Carry on"), x + w - 18.0F, y + 276.0F)) {
                open = AiSchematicsScreen.Tab.PLACE;
            }

            AiKit.bar(ui, x + 18.0F, y + 299.0F, w - 36.0F, progress.fraction());
        } else {
            AiKit.Flow flow = new AiKit.Flow(x + 18.0F, y + 276.0F, 10.0F);
            if (flow.button(ui, AiKit.part("make", file.relative()), Btn.PRI, AiWords.t("ai.schem.build", "Build"), null, true, true)) {
                open = AiSchematicsScreen.Tab.PLACE;
            }

            if (flow.button(ui, AiKit.part("change", file.relative()), Btn.SEC, AiWords.t("ai.builds.change", "Change"), null, true, true)) {
                open = AiSchematicsScreen.Tab.SWAP;
            }
        }

        if (st.clicked() && open == null) {
            open = AiSchematicsScreen.Tab.PLACE;
        }

        if (open != null) {
            if (!here) {
                this.manager.select(file.relative(), null);
            }

            this.open(new AiSchematicsScreen(this).tab(open));
        }
    }

    /** {@code file} by itself, for its picture; null until it is read. */
    private @Nullable PlacementView view(SchematicManager.SchematicFile file) {
        Schematic schematic = this.manager.schematic(file.relative());
        if (schematic == null) {
            if (this.manager.loadError(file.relative()) == null && !this.manager.isLoading(file.relative())) {
                this.manager.request(file.relative());
            }

            return null;
        }

        PlacementView view = this.views.get(file.relative());
        if (view == null || view.schematic() != schematic) {
            view = new PlacementView(schematic, new Placement(UUID.randomUUID(), file.relative(), "", BlockPos.ZERO));
            this.views.put(file.relative(), view);
        }

        return view;
    }

    private void needs(Ui6Context ui, float x, float y) {
        PlacementView view = this.manager.activeView();
        if (view == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - this.needsAt > 1000L) {
            this.needsAt = now;
            this.needs = this.manager.materials().stream().sorted(Comparator.comparingLong(Materials.Entry::need).reversed()).toList();
        }

        AiKit.tile(ui, x, y, W, 134.0F);
        boolean none = this.needs.isEmpty() || this.needs.stream().allMatch(e -> e.need() <= 0L);
        AiKit.sect(ui, AiWords.t("ai.builds.needed", "Still needed for {0}", view.schematic().name()), x + 22.0F, y + 20.0F);
        String get = AiWords.t("ai.builds.get", "Get materials");
        float bw = AiKit.buttonWidth(ui, Btn.SEC, get, null, false);
        if (none) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.schem.needs_none", "Nothing: every block is there already"), x + 22.0F, y + 66.0F, 16.0F, AiLook.muted());
            return;
        }

        int shown = Math.min(4, this.needs.size());
        float step = (W - 44.0F - bw - 40.0F) / 4.0F;
        for (int i = 0; i < shown; i++) {
            Materials.Entry e = this.needs.get(i);
            String id = BuiltInRegistries.ITEM.getKey(e.item()).toString();
            float ix = x + 22.0F + i * step;
            AiKit.item(ui, id, ix, y + 58.0F, 38.0F);
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.builds.have", "{0} of {1}", AiWords.num(Math.min(e.have(), e.need())), AiWords.num(e.need())), ix + 52.0F, y + 58.0F, 17.0F,
                    e.have() >= e.need() ? AiLook.successInk() : AiLook.ink(), step - 64.0F);
            AiKit.textFit(ui, AiLook.ui(), AiKit.itemName(id), ix + 52.0F, y + 80.0F, 14.0F, AiLook.muted(), step - 64.0F);
        }

        if (AiKit.button(ui, "materials", x + W - 22.0F - bw, y + 56.0F, Btn.SEC, get, null, false, !JelloAi.get().legit())
                && AiActions.run(JobSpec.Build.materials(view.schematic().name()), shift())) {
            this.minecraft.gui.setScreen(null);
        }
    }

    private float linkWidth(Ui6Context ui, String text) {
        return 22.0F + ui.textWidth(AiLook.ui(), text, 15.0F);
    }

    /** An accent link with an icon before it, ending at {@code right}. */
    private boolean link(Ui6Context ui, Object id, AiIcon icon, String text, float right, float y) {
        float w = this.linkWidth(ui, text);
        Ui6Input.State st = ui.input.widget(id, right - w - 6.0F, y - 9.0F, w + 12.0F, 28.0F, true);
        int ink = st.hovered() ? Ui6Color.darken(AiLook.accent(), 0.12F) : AiLook.accent();
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        if (st.focusVisible()) {
            ui.canvas().roundRect(right - w - 6.0F, y - 9.0F, w + 12.0F, 28.0F, 8.0F, 0, 2.0F, AiLook.accent(0.5F));
        }

        icon.draw(ui.canvas(), right - w, y - 2.5F, 15.0F, ink);
        ui.textMiddle(AiLook.ui(), text, right - w + 22.0F, y + 5.0F, 15.0F, ink);
        return st.clicked();
    }

    private boolean words(Ui6Context ui, Object id, String text, float right, float y) {
        float w = ui.textWidth(AiLook.ui(), text, 14.0F);
        Ui6Input.State st = ui.input.widget(id, right - w - 6.0F, y - 6.0F, w + 12.0F, 28.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        AiKit.text(ui, AiLook.ui(), text, right - w, y, 14.0F, st.hovered() ? Ui6Color.darken(AiLook.accent(), 0.12F) : AiLook.accent());
        return st.clicked();
    }
}
