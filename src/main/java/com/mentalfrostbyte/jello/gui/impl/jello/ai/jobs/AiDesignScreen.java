package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.design.DesignView;
import com.mentalfrostbyte.jello.ai.design.Designer;
import com.mentalfrostbyte.jello.ai.jobs.GoalAgent;
import com.mentalfrostbyte.jello.ai.jobs.NeedsPlan;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import com.mentalfrostbyte.jello.ai.tell.ui.TellSettingsPage;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.schematic.SchematicHelper;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.render.SchematicPicture;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Design a build (board R3): the talk with Jello on the left, the design with its real blocks on the right. Everything it
 * shows comes from {@link Designer}, so closing it loses nothing. Only Build and Get materials lead to a placed block.
 */
public final class AiDesignScreen extends AiScreen {
    private static final float X = 160.0F;
    private static final float Y = 196.0F;
    private static final float W = 1600.0F;
    private static final float H = 724.0F;
    private static final float CHAT_W = 540.0F;
    private static final float BUBBLE_W = 440.0F;
    private static final long WHY_MS = 9_000L;
    private static final long ARMED_MS = 4_000L;

    private final Object composerId = AiKit.part(this, "composer");
    private final Ui6TextModel composer = new Ui6TextModel();
    private final SchematicPicture picture = new SchematicPicture();
    private boolean focusNext = true;
    private int shownLines = -1;
    private @Nullable String why;
    private long whyAt;
    /** Discard was pressed once, at this time. */
    private long armedAt;

    public AiDesignScreen(@Nullable Screen parent) {
        super("Design a build", parent);
        this.composer.maxLength(Designer.MAX_WORDS);
    }

    @Override
    protected boolean alwaysSix() {
        return true;
    }

    /** Puts words in the box, as if typed. */
    public AiDesignScreen words(String text) {
        this.composer.setText(text);
        return this;
    }

    @Override
    public HubPage hubPage() {
        return HubPage.BUILDS;
    }

    @Override
    public String hubTitle() {
        return AiWords.t("ai.designscreen.title", "Design a build");
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        DesignView view = Designer.get().view();
        float x = this.ox + X;
        float y = this.oy + Y;
        AiKit.engineFrame(ui, AiWords.t("ai.designscreen.title", "Design a build"), x, y, W, H);
        AiKit.divV(ui, x + CHAT_W, y + 24.0F, H - 48.0F);
        this.chat(ui, view, x, y);
        this.design(ui, view, x + 566.0F, y);
    }

    // ------------------------------------------------------------------------------------------------ the talk

    private void chat(Ui6Context ui, DesignView view, float x, float y) {
        List<Designer.Said> said = Designer.get().said();
        String[] ideas = ideas(view);
        float ideasTop = y + H - 84.0F - this.ideas(ui, ideas, x + 30.0F, 0.0F, false);
        float bottom = ideasTop - 12.0F;
        String told = this.why != null && System.currentTimeMillis() - this.whyAt < WHY_MS ? this.why : null;
        if (told != null) {
            float h = AiKit.paraHeight(ui, told, 480.0F, 14.0F, 19.0F, 3, AiLook.ui());
            bottom -= h + 8.0F;
            AiKit.para(ui, told, x + 30.0F, bottom + 6.0F, 480.0F, 14.0F, 19.0F, AiLook.danger(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());
        }

        float top = y + 14.0F;
        if (said.isEmpty()) {
            this.welcome(ui, x + 30.0F, y + 40.0F);
        } else {
            float content = 28.0F;
            for (Designer.Said line : said) {
                content += this.line(ui, line, false, x, 0.0F, false) + 14.0F;
            }
            if (view.busy()) {
                content += 74.0F;
            }
            Ui6Scroll scroll = Ui6Scroll.of(ui, "talk");
            boolean follow = this.shownLines != said.size() + (view.busy() ? 1000 : 0);
            float at = top + 16.0F - scroll.begin(ui, "talk", x, top, CHAT_W, bottom - top, content);
            int undo = -1; // the line of the change that Undo takes back
            for (int i = 0; i < said.size() && Designer.get().canUndo(); i++) {
                undo = said.get(i).change() == Designer.get().changes() ? i : undo;
            }
            // Drawn from a copy: Undo adds a line.
            Designer.Said[] lines = said.toArray(new Designer.Said[0]);
            for (int i = 0; i < lines.length; i++) {
                at += this.line(ui, lines[i], i == undo, x, at, true) + 14.0F;
            }
            if (view.busy()) {
                this.thinking(ui, view, x + 30.0F, at);
            }
            scroll.end(ui);
            if (follow) {
                scroll.scrollTo(content);
                this.shownLines = said.size() + (view.busy() ? 1000 : 0);
            }
        }

        this.ideas(ui, ideas, x + 30.0F, ideasTop, true);
        this.composer(ui, view, x + 30.0F, y + H - 76.0F);
    }

    private void welcome(Ui6Context ui, float x, float y) {
        Ui6Canvas c = ui.canvas();
        c.circle(x + 28.0F, y + 28.0F, 28.0F, AiLook.accentSoft());
        AiIcon.SPARK.drawCentered(c, x + 28.0F, y + 28.0F, 28.0F, AiLook.accent());
        AiKit.h2(ui, AiWords.t("ai.designscreen.hello", "What should it build?"), x, y + 74.0F, Ui6Canvas.Align.LEFT);
        float h = AiKit.para(ui, AiWords.t("ai.designscreen.hello_body",
                "Describe it in your own words. You see it with its real blocks, change it by asking, and nothing is placed until you press Build."),
                x, y + 112.0F, 470.0F, 15.0F, 22.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 6);
        if (!model()) {
            float ty = y + 112.0F + h + 20.0F;
            String text = AiWords.t("ai.designscreen.no_model",
                    "**No AI model is on.** Jello then makes cabins, towers, walls, bridges, pens and platforms. A model can design anything.");
            float th = AiKit.paraHeight(ui, text, 440.0F, 14.0F, 20.0F, 5, AiLook.light());
            AiKit.tile(ui, x, ty, 480.0F, th + 78.0F);
            AiKit.para(ui, text, x + 20.0F, ty + 16.0F, 440.0F, 14.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 5);
            if (AiKit.button(ui, "model", x + 20.0F, ty + th + 30.0F, Btn.SEC, AiWords.t("ai.designscreen.pick_model", "Pick a model"), null, true, true)) {
                TellSettingsPage.open();
            }
        }
    }

    /** One bubble of the talk; returns its height. */
    private float line(Ui6Context ui, Designer.Said line, boolean undo, float x, float y, boolean draw) {
        Ui6Canvas c = ui.canvas();
        if (line.mine()) {
            float inner = Math.min(368.0F, ui.textWidth(AiLook.ui(), line.text(), 16.0F) + 2.0F);
            float h = AiKit.paraHeight(ui, line.text(), inner, 16.0F, 22.0F, 12, AiLook.ui()) + 22.0F;
            if (draw) {
                float w = inner + 32.0F;
                float bx = x + CHAT_W - 30.0F - w;
                c.roundRect(bx, y, w, h, 18.0F, AiLook.accent());
                c.roundRect(bx + w - 18.0F, y + h - 18.0F, 18.0F, 18.0F, 5.0F, AiLook.accent());
                AiKit.para(ui, line.text(), bx + 16.0F, y + 11.0F, inner, 16.0F, 22.0F, 0xFFFFFFFF, Ui6Canvas.Align.LEFT, 12, AiLook.ui());
            }
            return h;
        }

        String sub = sub(line);
        float th = AiKit.paraHeight(ui, line.text(), BUBBLE_W - 32.0F, 15.0F, 21.0F, 14, AiLook.ui());
        boolean foot = !sub.isEmpty() || undo;
        float h = th + 24.0F + (foot ? 21.0F : 0.0F);
        if (draw) {
            this.answer(c, x + 30.0F, y, BUBBLE_W, h);
            AiKit.para(ui, line.text(), x + 46.0F, y + 12.0F, BUBBLE_W - 32.0F, 15.0F, 21.0F, line.failed() ? AiLook.danger() : AiLook.ink(),
                    Ui6Canvas.Align.LEFT, 14, AiLook.ui());
            if (foot) {
                float ty = y + 12.0F + th + 4.0F;
                float tx = x + 46.0F;
                if (!sub.isEmpty()) {
                    tx += AiKit.text(ui, AiLook.ui(), sub, tx, ty, 12.5F, AiLook.muted());
                }
                if (undo) {
                    tx += sub.isEmpty() ? 0.0F : AiKit.text(ui, AiLook.ui(), " · ", tx, ty, 12.5F, AiLook.muted());
                    if (this.link(ui, "undo", AiWords.t("ai.designscreen.undo", "Undo"), tx, ty)) {
                        this.tell(Designer.get().undo());
                    }
                }
            }
        }
        return h;
    }

    private void answer(Ui6Canvas c, float x, float y, float w, float h) {
        c.roundRect(x, y, w, h, 18.0F, AiLook.tile());
        c.roundRect(x, y + h - 18.0F, 18.0F, 18.0F, 5.0F, AiLook.tile());
    }

    private boolean link(Ui6Context ui, String id, String label, float x, float y) {
        float w = ui.textWidth(AiLook.ui(), label, 12.5F);
        Ui6Input.State st = ui.input.widget(id, x - 3.0F, y - 4.0F, w + 6.0F, 24.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }
        AiKit.text(ui, AiLook.ui(), label, x, y, 12.5F, st.hovered() ? Ui6Color.darken(AiLook.accent(), 0.15F) : AiLook.accent());
        return st.clicked();
    }

    /** "Change 2 · Haiku 5.5 · 6 s · about 0.1 ¢". */
    private static String sub(Designer.Said line) {
        StringBuilder out = new StringBuilder();
        if (line.change() > 0) {
            out.append(AiWords.t("ai.designscreen.change_n", "Change {0}", line.change()));
        }
        if (!line.model().isEmpty()) {
            out.append(out.isEmpty() ? "" : " · ").append(GoalAgent.modelName(line.model()));
            if (line.seconds() >= 0) {
                out.append(" · ").append(AiWords.t("ai.designscreen.seconds", "{0} s", line.seconds()));
            }
            out.append(" · ").append(!line.costKnown() ? AiWords.t("ai.tell.cost.unknown", "cost unknown")
                    : line.dollars() <= 0.0 ? AiWords.t("ai.tell.cost.free", "free")
                    : AiWords.t("ai.tell.cost.about", "about {0}", TellLines.money(line.dollars())));
        }
        return out.toString();
    }

    private void thinking(Ui6Context ui, DesignView view, float x, float y) {
        Ui6Canvas c = ui.canvas();
        this.answer(c, x, y, BUBBLE_W, 60.0F);
        long now = System.currentTimeMillis();
        for (int i = 0; i < 3; i++) {
            float wave = 0.5F + 0.5F * (float) Math.sin(now / 180.0 - i * 0.9);
            c.circle(x + 24.0F + i * 12.0F, y + 30.0F, 3.5F, AiLook.accent(0.3F + 0.7F * wave));
        }
        ui.textMiddle(AiLook.ui(), view.state() == DesignView.State.FIXING ? AiWords.t("ai.designscreen.fixing", "Fixing what didn't fit…")
                : view.change() ? AiWords.t("ai.designscreen.changing", "Changing it…") : AiWords.t("ai.designscreen.thinking", "Designing it…"),
                x + 66.0F, y + 30.0F, 15.0F, AiLook.ink());
        String stop = AiWords.t("ai.btn.stop", "Stop");
        if (this.link(ui, "stop", stop, x + BUBBLE_W - 20.0F - ui.textWidth(AiLook.ui(), stop, 12.5F), y + 22.0F)) {
            Designer.get().cancel();
        }
    }

    /** What the small buttons over the box say, and ask when pressed. */
    private static String[] ideas(DesignView view) {
        if (view.busy()) {
            return new String[0];
        }
        if (view.file() == null) {
            return new String[]{AiWords.t("ai.designscreen.idea.cabin", "A small oak cabin with a porch"), AiWords.t("ai.designscreen.idea.tower", "A stone tower 12 high"),
                    AiWords.t("ai.designscreen.idea.bridge", "A bridge 14 long"), AiWords.t("ai.designscreen.idea.pen", "A pen for sheep")};
        }
        String taller = AiWords.t("ai.designscreen.idea.taller", "Taller");
        String bigger = AiWords.t("ai.designscreen.idea.bigger", "Bigger");
        String spruce = AiWords.t("ai.designscreen.idea.spruce", "Use spruce");
        return model() ? new String[]{taller, bigger, spruce, AiWords.t("ai.designscreen.idea.chimney", "Add a chimney"), AiWords.t("ai.designscreen.idea.floor", "Add a floor")}
                : new String[]{taller, bigger, AiWords.t("ai.designscreen.idea.wider", "Wider"), spruce, AiWords.t("ai.designscreen.idea.stone", "Use stone bricks")};
    }

    /** The English words behind each idea, which the reader without a model understands. */
    private static String said(DesignView view, int idea) {
        return (view.file() == null ? new String[]{"A small oak cabin with a porch", "A stone tower 12 high", "A bridge 14 long", "A pen for sheep"}
                : model() ? new String[]{"Taller", "Bigger", "Use spruce", "Add a chimney", "Add a floor"}
                : new String[]{"Taller", "Bigger", "Wider", "Use spruce", "Use stone bricks"})[idea];
    }

    /** The wrapped row of idea buttons; returns its height. */
    private float ideas(Ui6Context ui, String[] ideas, float x, float y, boolean draw) {
        float at = 0.0F;
        float row = 0.0F;
        for (int i = 0; i < ideas.length; i++) {
            float w = AiKit.buttonWidth(ui, Btn.SEC, ideas[i], null, true);
            if (at > 0.0F && at + w > 480.0F) {
                at = 0.0F;
                row += 40.0F;
            }
            if (draw && AiKit.button(ui, AiKit.part("idea", i), x + at, y + row, Btn.SEC, ideas[i], null, true, true)) {
                this.ask(said(Designer.get().view(), i));
            }
            at += w + 8.0F;
        }
        return ideas.length == 0 ? 0.0F : row + 40.0F;
    }

    private void composer(Ui6Context ui, DesignView view, float x, float y) {
        Ui6Canvas c = ui.canvas();
        float w = 480.0F;
        float h = 50.0F;
        if (this.focusNext) {
            ui.input.focus(this.composerId);
            this.focusNext = false;
        }
        c.roundRect(x, y, w, h, 25.0F, AiLook.field());
        if (this.composerId.equals(ui.input.focus())) {
            c.roundRect(x - 1.0F, y - 1.0F, w + 2.0F, h + 2.0F, 26.0F, 0, 2.0F, AiLook.accent(0.5F));
        }
        Ui6TextField.Bare look = new Ui6TextField.Bare(AiLook.ui(), 16.0F, AiLook.ink(), AiLook.faint(), AiLook.accent(), AiLook.accent(0.25F));
        float tw = w - 18.0F - 60.0F;
        Ui6TextField.bareInput(ui, this.composerId, this.composer, x + 18.0F, y, tw, h, look);
        Ui6TextField.bareDraw(ui, this.composerId, this.composer, x + 18.0F, y, tw, h, view.file() != null
                ? AiWords.t("ai.designscreen.say_change", "Say what to change") : AiWords.t("ai.designscreen.say_new", "Say what to build"), look);

        boolean can = !view.busy() && !this.composer.text().isBlank();
        float sx = x + w - 44.0F;
        float sy = y + 6.0F;
        Ui6Input.State st = can ? ui.input.widget("send", sx, sy, 38.0F, 38.0F, true) : null;
        if (st != null && st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }
        c.circle(sx + 19.0F, sy + 19.0F, 19.0F, !can ? AiLook.faint() : st.hovered() ? Ui6Color.darken(AiLook.accent(), 0.08F) : AiLook.accent());
        AiIcon.NAV.drawCentered(c, sx + 19.0F, sy + 18.5F, 18.0F, 0xFFFFFFFF);
        if (can && (this.composer.submitted() || st.clicked()) && this.ask(this.composer.text())) {
            this.composer.setText("");
            this.focusNext = true;
        }
    }

    boolean ask(String words) {
        Designer designer = Designer.get();
        boolean change = designer.currentName() != null;
        int before = designer.said().size();
        String refused = change ? designer.change(words, null) : designer.design(words, null);
        // A request that got as far as the talk says there why nothing came of it.
        boolean inTalk = !designer.said().isEmpty() && designer.said().getLast().failed() && (designer.said().size() != before || !change);
        this.tell(inTalk ? null : refused);
        return refused == null || inTalk;
    }

    private void tell(@Nullable String reason) {
        this.why = reason;
        this.whyAt = System.currentTimeMillis();
    }

    private static boolean model() {
        TellJello tell = TellJello.get();
        return tell.settings().enabled() && tell.provider() != TellProvider.BUILT_IN;
    }

    // ------------------------------------------------------------------------------------------------ the design

    private void design(Ui6Context ui, DesignView view, float x, float y) {
        Ui6Canvas c = ui.canvas();
        float w = 1004.0F;
        SchematicManager schematics = SchematicManager.get();
        boolean up = view.file() != null && schematics.active() != null && schematics.active().file().equals(view.file()) && schematics.activeView() != null;
        if (!up) {
            c.roundRect(x, y + 26.0F, w, 540.0F, AiLook.rTile(), AiLook.tile());
            AiIcon.BOX.drawCentered(c, x + w * 0.5F, y + 262.0F, 54.0F, AiLook.faint());
            AiKit.text(ui, AiLook.ui(), view.file() != null
                    ? AiWords.t("ai.designscreen.elsewhere", "Another schematic is picked now. Your design is still in Schematics.")
                    : view.busy() ? AiWords.t("ai.designscreen.soon", "It shows up here in a moment")
                    : AiWords.t("ai.designscreen.empty", "Your build shows up here"), x + w * 0.5F, y + 306.0F, 16.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
            if (view.file() != null && AiKit.button(ui, "again", x + w - 170.0F, y + H - 72.0F, Btn.SEC, AiWords.t("ai.designscreen.show_again", "Show it again"), null, false, true)) {
                schematics.select(view.file(), null);
            }
            return;
        }

        boolean building = building();
        this.picture.draw(ui, "picture", schematics.activeView(), x, y + 26.0F, w, 540.0F, AiLook.rTile());
        if (this.picture.layersLeftOut() > 0) {
            AiKit.chip(ui, AiWords.t("ai.designscreen.left_out", "Too big to show whole: the top {0} layers are left out", this.picture.layersLeftOut()),
                    Chip.WA, false, x + 18.0F, y + 526.0F);
        }
        AiKit.chip(ui, building ? AiWords.t("ai.designscreen.building", "Jello AI is building it") : AiWords.t("ai.designscreen.preview", "Preview · nothing placed yet"),
                Chip.SOLID, false, x + 18.0F, y + 42.0F);

        NeedsPlan needs = SchematicHelper.get().needs();
        long bag = 0;
        long chests = 0;
        long need = 0;
        if (needs != null) {
            for (NeedsPlan.Row row : needs.rows()) {
                need += row.need();
                for (NeedsPlan.Part part : row.parts()) {
                    bag += part.how() == NeedsPlan.How.BAG ? part.count() : 0;
                    chests += part.how() == NeedsPlan.How.CHEST ? part.count() : 0;
                }
            }
        }
        boolean known = needs != null && !needs.looking();
        long left = need - bag - chests;
        this.fact(ui, x, y, AiWords.t("ai.designscreen.size", "Size"), view.sizeX() + " × " + view.sizeY() + " × " + view.sizeZ(), AiLook.ink());
        this.fact(ui, x + 150.0F, y, AiWords.t("ai.designscreen.blocks", "Blocks"), String.format("%,d", view.blocks()), AiLook.ink());
        this.fact(ui, x + 300.0F, y, AiWords.t("ai.designscreen.bag", "In your bag"), needs == null ? "…" : String.format("%,d", bag), AiLook.ink());
        this.fact(ui, x + 450.0F, y, AiWords.t("ai.designscreen.chests", "In chests"), needs == null ? "…" : String.format("%,d", chests), AiLook.ink());
        this.fact(ui, x + 600.0F, y, AiWords.t("ai.designscreen.to_get", "Still to get"), !known ? "…" : String.format("%,d", left),
                known && left > 0 ? AiLook.warnInk() : AiLook.ink());
        this.buttons(ui, view, building, x + w, y + H - 72.0F);
    }

    private void fact(Ui6Context ui, float x, float y, String name, String value, int color) {
        AiKit.text(ui, AiLook.ui(), name, x, y + 584.0F, 13.0F, AiLook.muted());
        AiKit.text(ui, AiLook.medium(), value, x, y + 602.0F, 19.0F, color);
    }

    private void buttons(Ui6Context ui, DesignView view, boolean building, float right, float y) {
        boolean armed = System.currentTimeMillis() - this.armedAt < ARMED_MS;
        boolean queue = shift();
        String discard = armed ? AiWords.t("ai.designscreen.discard_sure", "Yes, discard it") : AiWords.t("ai.designscreen.discard", "Discard");
        List<AiKit.Button> row = List.of(
                new AiKit.Button("discard", Btn.DAN, discard, null, false, !view.busy() && !building),
                new AiKit.Button("move", Btn.SEC, AiWords.t("ai.designscreen.move", "Move it"), AiIcon.CROSSHAIR, false, !view.busy()),
                new AiKit.Button("materials", Btn.SEC, AiWords.t("ai.designscreen.materials", "Get materials"), AiIcon.BOX, false, !view.busy() && !building),
                new AiKit.Button("build", Btn.PRI, queue ? AiWords.t("ai.btn.add_to_queue", "Add to queue") : AiWords.t("ai.designscreen.build", "Build"),
                        queue ? AiIcon.PLUS : AiIcon.PLAY, false, !view.busy() && !building));
        float width = -10.0F;
        for (AiKit.Button b : row) {
            width += 10.0F + AiKit.buttonWidth(ui, b.kind(), b.label(), b.icon(), false);
        }
        float x = right - width;
        for (AiKit.Button b : row) {
            boolean clicked = AiKit.button(ui, b.id(), x, y, b.kind(), b.label(), b.icon(), false, b.enabled());
            x += AiKit.buttonWidth(ui, b.kind(), b.label(), b.icon(), false) + 10.0F;
            if (clicked) {
                this.pressed((String) b.id(), armed, queue);
            }
        }
    }

    private void pressed(String button, boolean armed, boolean queue) {
        switch (button) {
            case "discard" -> {
                if (armed) {
                    this.armedAt = 0L;
                    this.tell(Designer.get().discard());
                } else {
                    this.armedAt = System.currentTimeMillis();
                }
            }
            case "move" -> AiScreens.build();
            case "materials" -> {
                PlacementView view = SchematicManager.get().activeView(); // only gets them: nothing is placed until Build
                if (view != null && AiActions.run(JobSpec.Build.materials(view.schematic().name()), queue) && !queue) {
                    this.minecraft.gui.setScreen(null);
                }
            }
            default -> this.build(queue);
        }
    }

    private void build(boolean queue) {
        StartResult result = Designer.get().build(queue);
        if (result.accepted()) {
            this.minecraft.gui.setScreen(null);
        } else if (result.outcome() == StartResult.Outcome.NEEDS_ANSWER) {
            AiScreens.askRules(this, result, () -> this.build(queue));
        } else {
            this.tell(result.reason());
        }
    }

    /** Jello AI is on a build job right now. */
    private static boolean building() {
        JelloAi ai = JelloAi.get();
        AiStatus status = ai.status();
        return ai.available() && status.job() instanceof JobSpec.Build && status.phase() != AiStatus.Phase.IDLE && status.phase() != AiStatus.Phase.DONE;
    }
}
