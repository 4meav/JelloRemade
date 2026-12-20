package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Mine setup (boards 08 and 09): what to mine, how, and the rules for the trip. In Jello Legit the grid shows how many
 * of each block the player has seen and "Ores I have seen" replaces "Nearest known".
 */
public final class AiMineScreen extends AiScreen {
    private static final float X = 110.0F;
    private static final float Y = 196.0F;
    private static final float W = 1700.0F;
    private static final float H = 760.0F;
    private static final float C1 = 560.0F;
    private static final float C2 = 1150.0F;

    /** The grid with no search: the ores, then logs and obsidian. */
    static final List<String> ORES = List.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore", "minecraft:iron_ore",
            "minecraft:deepslate_iron_ore", "minecraft:gold_ore", "minecraft:deepslate_gold_ore", "minecraft:redstone_ore",
            "minecraft:deepslate_redstone_ore", "minecraft:lapis_ore", "minecraft:deepslate_lapis_ore", "minecraft:coal_ore",
            "minecraft:copper_ore", "minecraft:emerald_ore", "minecraft:ancient_debris", "minecraft:nether_quartz_ore",
            "minecraft:nether_gold_ore", "minecraft:oak_log", "minecraft:obsidian");

    /** A quick pick: its chip, its blocks, what it drops, and where it is found. */
    public record Ore(String key, String chip, List<String> blocks, String drop, int minY, int maxY, int bestY) {
    }

    public static final List<Ore> PICKS = List.of(
            new Ore("diamonds", "Diamonds", List.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore"), "minecraft:diamond", -64, 16, -58),
            new Ore("iron", "Iron", List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore"), "minecraft:raw_iron", -64, 72, 16),
            new Ore("gold", "Gold", List.of("minecraft:gold_ore", "minecraft:deepslate_gold_ore"), "minecraft:raw_gold", -64, 32, -16),
            new Ore("debris", "Debris", List.of("minecraft:ancient_debris"), "minecraft:ancient_debris", 8, 119, 15),
            new Ore("redstone", "Redstone", List.of("minecraft:redstone_ore", "minecraft:deepslate_redstone_ore"), "minecraft:redstone", -64, 16, -58),
            new Ore("lapis", "Lapis", List.of("minecraft:lapis_ore", "minecraft:deepslate_lapis_ore"), "minecraft:lapis_lazuli", -64, 64, 0),
            new Ore("coal", "Coal", List.of("minecraft:coal_ore", "minecraft:deepslate_coal_ore"), "minecraft:coal", 0, 192, 96));

    private final boolean queue;
    private final Ui6TextModel search = new Ui6TextModel().maxLength(32);
    private final Set<String> blocks = new LinkedHashSet<>(PICKS.getFirst().blocks());
    private int quantity = 32;
    private boolean keepOther = true;
    private JobSpec.Pattern pattern = JobSpec.Pattern.BRANCH;
    private int y = -58;
    private int every = 3;
    private int length = 32;
    private int width = 3;
    private int height = 3;
    private MineRules rules;
    private @Nullable String menu;

    public AiMineScreen(@Nullable Screen parent, boolean queue) {
        super("Mine", parent);
        this.queue = queue;
        JelloAi ai = JelloAi.get();
        MineRules base = ai.settings().mineRules();
        if (base.stash() == null) {
            List<AiPlaces.Place> stashes = AiPlaces.stashes();
            if (!stashes.isEmpty()) {
                base = base.withStash(stashes.getFirst().spec());
            }
        }

        if (ai.legit() && !base.hotbarOnly()) {
            base = copy(base, null, null, null, true, null, null);
        }

        this.rules = base;
    }

    /**
     * Mining set up for one block, as the Mine key does for the block the player looks at: its quick pick (both ore
     * variants, the best Y) when it has one, else that block alone at the player's height.
     */
    public AiMineScreen pick(String blockId) {
        this.blocks.clear();
        for (Ore ore : PICKS) {
            if (ore.blocks().contains(blockId)) {
                this.blocks.addAll(ore.blocks());
                this.y = ore.bestY();
                return this;
            }
        }

        this.blocks.add(blockId);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            this.y = mc.player.getBlockY();
        }

        return this;
    }

    /** Everything set from {@code spec} (Tell Jello's Edit): blocks, how many, pattern and its numbers, rules. */
    public AiMineScreen fill(JobSpec.Mine spec) {
        this.blocks.clear();
        this.blocks.addAll(spec.blocks());
        this.quantity = spec.quantity();
        this.keepOther = spec.keepOtherOres();
        this.pattern = spec.pattern();
        this.y = spec.y();
        this.every = spec.branchEvery();
        this.length = spec.branchLength();
        this.width = spec.width();
        this.height = spec.height();
        this.rules = spec.rules();
        return this;
    }

    // ------------------------------------------------------------------------------------------------ the job

    private @Nullable Ore ore() {
        for (Ore o : PICKS) {
            if (o.blocks().containsAll(this.blocks) && !this.blocks.isEmpty()) {
                return o;
            }
        }

        return null;
    }

    private String dropName() {
        Ore o = this.ore();
        if (o != null) {
            return AiWords.plural(AiKit.itemName(o.drop()));
        }

        return this.blocks.isEmpty() ? AiWords.t("ai.mine.blocks", "Blocks") : AiWords.plural(AiKit.itemName(this.blocks.iterator().next()));
    }

    /** The drop inside a line: "diamonds". */
    private String what() {
        return this.blocks.isEmpty() ? AiWords.lower(this.dropName()) : AiWords.lowerName(this.dropName());
    }

    private JobSpec.Mine spec() {
        String label = this.quantity > 0 ? this.quantity + " " + this.what() : this.what();
        int w = this.pattern == JobSpec.Pattern.TUNNEL ? this.width : 1;
        int h = this.pattern == JobSpec.Pattern.TUNNEL ? this.height : 2;
        return new JobSpec.Mine(List.copyOf(this.blocks), this.quantity, this.pattern, this.y, this.every, this.length, w, h, null,
                this.keepOther, this.rules, label);
    }

    private void start(boolean queueIt) {
        if (this.blocks.isEmpty()) {
            return;
        }

        if (AiActions.run(this.spec(), queueIt)) {
            if (queueIt) {
                this.onClose();
            } else {
                this.minecraft.gui.setScreen(null);
            }
        }
    }

    private void pick(Ore o) {
        this.blocks.clear();
        this.blocks.addAll(o.blocks());
        this.y = o.bestY();
    }

    /** The grid: the default ores, or the blocks whose name has the search in it. */
    private List<String> grid() {
        String q = this.search.text().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return ORES;
        }

        List<String> out = new ArrayList<>();
        for (String id : ORES) {
            if (id.contains(q.replace(' ', '_')) || AiKit.itemName(id).toLowerCase(Locale.ROOT).contains(q)) {
                out.add(id);
            }
        }

        for (Identifier key : BuiltInRegistries.BLOCK.keySet()) {
            if (out.size() >= 18) {
                break;
            }

            String id = key.toString();
            if (out.contains(id) || BuiltInRegistries.BLOCK.getValue(key).asItem() == Items.AIR) {
                continue;
            }

            if (key.getPath().contains(q.replace(' ', '_')) || AiKit.itemName(id).toLowerCase(Locale.ROOT).contains(q)) {
                out.add(id);
            }
        }

        return out;
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    protected void drawBoard(Ui6Context ui) {
        JelloAi ai = JelloAi.get();
        boolean legit = ai.legit();
        float x = this.ox + X;
        float y = this.oy + Y;
        if (legit && this.pattern == JobSpec.Pattern.NEAREST_KNOWN) {
            this.pattern = JobSpec.Pattern.SEEN;
        } else if (!legit && this.pattern == JobSpec.Pattern.SEEN) {
            this.pattern = JobSpec.Pattern.NEAREST_KNOWN;
        }

        AiKit.engineFrame(ui, AiWords.t("ai.mine.title", "Mine"), legit ? "Jello Legit" : "Jello", x, y, W, H);
        float top = 26.0F;
        if (legit) {
            this.legitBanner(ui, ai, x + 20.0F, y + 18.0F);
            top = 90.0F;
        }

        this.what(ui, ai, legit, x + 30.0F, y + top);
        AiKit.divV(ui, x + C1, y + 24.0F, H - 140.0F);
        this.how(ui, ai, legit, x + C1, y + top);
        AiKit.divV(ui, x + C2, y + 24.0F, H - 140.0F);
        this.rules(ui, legit, x + C2 + 26.0F, y + top, W - C2 - 52.0F);
        this.footer(ui, legit, x, y);
        this.menus(ui, x, y, top);
    }

    private void legitBanner(Ui6Context ui, JelloAi ai, float x, float y) {
        Ui6Canvas c = ui.canvas();
        float w = W - 40.0F;
        c.roundRect(x, y, w, 52.0F, AiLook.rTile(), AiLook.accentSoft());
        AiIcon.EYE.draw(c, x + 16.0F, y + 15.0F, 22.0F, AiLook.accent());
        Permission p = ai.permission(Permission.Activity.MINE);
        String where = p.server() == null || p.server().isEmpty() ? AiWords.t("ai.mine.singleplayer", "Singleplayer") : p.server();
        boolean allowed = p.value() == Permission.Value.ALLOWED;
        String chip = where + " · " + (allowed ? AiWords.t("ai.mine.allowed", "allowed") : AiWords.t("ai.mine.ask", "check the rules"));
        float cw = AiKit.chipWidth(ui, chip, true, 13.0F);
        AiKit.chip(ui, chip, allowed ? Chip.OK : Chip.WA, true, x + w - 16.0F - cw, y + 13.0F);
        AiKit.para(ui, AiWords.t("ai.mine.legit_banner", "**Jello Legit mines only blocks you have seen.** An ore counts once it has been in view; nothing is found through walls. Hidden ores turn up as the tunnel opens them."),
                x + 50.0F, y + 16.0F, w - 50.0F - cw - 32.0F, 15.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 1, AiLook.ui());
    }

    private void what(Ui6Context ui, JelloAi ai, boolean legit, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.mine.what", "What"), x, y);
        AiKit.field(ui, "search", this.search, x, y + 24.0F, 500.0F, 40.0F, AiWords.t("ai.mine.search", "Search blocks"), AiIcon.SEARCH);
        float cx = x;
        Ore current = this.ore();
        for (int i = 0; i < PICKS.size(); i++) {
            Ore o = PICKS.get(i);
            String text = AiWords.t("ai.mine.pick." + o.key(), o.chip());
            boolean on = o.equals(current);
            float w = AiKit.chipWidth(ui, text, false, 13.0F);
            Ui6Input.State st = ui.input.widget(AiKit.part("pick", i), cx, y + 76.0F, w, 26.0F, true);
            if (st.hovered() && !on) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            AiKit.chip(ui, text, on ? Chip.SOLID : Chip.NEU, false, cx, y + 76.0F);
            if (st.clicked()) {
                this.pick(o);
            }

            cx += w + 6.0F;
        }

        List<String> grid = this.grid();
        Ui6Canvas c = ui.canvas();
        for (int i = 0; i < Math.min(18, grid.size()); i++) {
            String id = grid.get(i);
            float tx = x + (i % 6) * 84.0F;
            float ty = y + 116.0F + (i / 6) * 92.0F;
            boolean on = this.blocks.contains(id);
            Ui6Input.State st = AiKit.tileButton(ui, AiKit.part("ore", id), tx, ty, 76.0F, 84.0F, true);
            if (on) {
                c.roundRect(tx, ty, 76.0F, 84.0F, AiLook.rTile(), AiLook.accentSoft());
                c.roundRect(tx + 1.0F, ty + 1.0F, 74.0F, 82.0F, Math.max(0.0F, AiLook.rTile() - 1.0F), 0, 2.0F, AiLook.accent());
            }

            AiKit.item(ui, id, tx + 14.0F, ty + (legit ? 10.0F : 16.0F), 48.0F);
            if (on) {
                c.circle(tx + 62.0F, ty + 14.0F, 10.0F, AiLook.accent());
                AiIcon.CHECK.drawCentered(c, tx + 62.0F, ty + 14.0F, 13.0F, 0xFFFFFFFF);
            }

            if (legit) {
                Known k = ai.known(id);
                String seen = k.count() > 0 ? AiWords.t("ai.mine.n_seen", "{0} seen", k.count()) : AiWords.t("ai.mine.none_seen", "none seen");
                ui.textMiddle(AiLook.ui(), seen, tx + 38.0F, ty + 72.0F, 11.0F, k.count() > 0 ? AiLook.accent() : AiLook.faint(),
                        Ui6Canvas.Align.CENTER);
            }

            if (st.clicked()) {
                if (on) {
                    this.blocks.remove(id);
                } else {
                    this.blocks.add(id);
                }
            }
        }

        float yb = y + 116.0F + 3 * 92.0F + 8.0F;
        this.option(ui, x, yb, 500.0F, AiWords.t("ai.mine.how_many", "How many"),
                AiWords.t("ai.mine.how_many_sub", "{0} to bring back · 0 means until you stop", this.dropName()));
        this.quantity = AiKit.stepper(ui, "quantity", x + 500.0F - AiKit.STEPPER_W, yb + 6.0F, this.quantity, 0, 9999,
                AiWords.num(this.quantity));
        this.option(ui, x, yb + 60.0F, 500.0F, AiWords.t("ai.mine.keep_other", "Keep other ores on the way"),
                AiWords.t("ai.mine.keep_other_sub", "Iron, gold, redstone, lapis… mined when the tunnel opens them"));
        this.keepOther = AiKit.toggle(ui, "keep_other", x + 500.0F - 46.0F, yb + 60.0F + 8.5F, this.keepOther, true);
        Ore o = this.ore();
        if (!legit && o != null) {
            float iy = yb + 136.0F;
            c.roundRect(x, iy, 500.0F, 84.0F, AiLook.rTile(), AiLook.tile());
            AiKit.item(ui, o.drop(), x + 16.0F, iy + 27.0F, 30.0F);
            String text = o.key().equals("debris")
                    ? AiWords.t("ai.mine.where_debris", "Ancient debris sits in the Nether between Y 8 and 119, most near 15. Jello digs a safe staircase to that height first.")
                    : AiWords.t("ai.mine.where", "{0} sit between Y {1} and {2}, most near {3}. If you are higher, Jello digs a safe staircase down first and starts the branches there.",
                    this.dropName(), AiWords.coord(o.minY()), AiWords.coord(o.maxY()), AiWords.coord(o.bestY()));
            float th = AiKit.paraHeight(ui, text, 428.0F, 13.0F, 19.0F, 3, AiLook.ui());
            AiKit.para(ui, text, x + 60.0F, iy + (84.0F - th) * 0.5F, 428.0F, 13.0F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());
        }
    }

    private void how(Ui6Context ui, JelloAi ai, boolean legit, float c1, float y) {
        AiKit.sect(ui, AiWords.t("ai.mine.how", "How"), c1 + 26.0F, y);
        float pw = C2 - C1 - 40.0F;
        float py = y + 24.0F;
        String block = this.blocks.isEmpty() ? AiWords.t("ai.mine.the_block", "the block")
                : AiWords.lowerName(AiKit.itemName(this.blocks.iterator().next()));
        if (legit) {
            int count = 0;
            double nearest = -1.0;
            for (Known k : ai.known(List.copyOf(this.blocks)).values()) {
                count += k.count();
                if (k.count() > 0 && k.distance() >= 0.0 && (nearest < 0.0 || k.distance() < nearest)) {
                    nearest = k.distance();
                }
            }

            String sub = count > 0
                    ? AiWords.t("ai.mine.seen_sub", "{0} {1} seen · nearest {2}", count, block, AiWords.distance(Math.max(0.0, nearest)))
                    : AiWords.t("ai.mine.seen_none", "None seen yet: they show up as you look around");
            this.patternCard(ui, c1 + 18.0F, py, pw, JobSpec.Pattern.SEEN, AiWords.t("ai.mine.seen", "Ores I have seen"), sub, null, false);
            py += 70.0F;
            this.patternCard(ui, c1 + 18.0F, py, pw, JobSpec.Pattern.NEAREST_KNOWN, AiWords.t("ai.mine.nearest", "Nearest known"),
                    AiWords.t("ai.mine.nearest_legit_sub", "Ores in loaded chunks, seen or not"), Chip.NEU, true);
        } else {
            this.patternCard(ui, c1 + 18.0F, py, pw, JobSpec.Pattern.NEAREST_KNOWN, AiWords.t("ai.mine.nearest", "Nearest known"),
                    AiWords.t("ai.mine.nearest_sub", "Goes to {0} Jello knows in loaded chunks, nearest first", block), Chip.AC, false);
        }

        py += 70.0F;
        this.patternCard(ui, c1 + 18.0F, py, pw, JobSpec.Pattern.BRANCH, AiWords.t("ai.mine.branch", "Branch mine"),
                AiWords.t("ai.mine.branch_sub", "A main tunnel with side branches every {0} blocks", this.every), null, false);
        py += 70.0F;
        this.patternCard(ui, c1 + 18.0F, py, pw, JobSpec.Pattern.STRIP, AiWords.t("ai.mine.strip", "Strip mine"),
                AiWords.t("ai.mine.strip_sub", "One long 1 × 2 tunnel, straight ahead"), null, false);
        py += 70.0F;
        this.patternCard(ui, c1 + 18.0F, py, pw, JobSpec.Pattern.TUNNEL, AiWords.t("ai.mine.tunnel", "Tunnel"),
                AiWords.t("ai.mine.tunnel_sub", "Any width and height, floor filled, torches on the wall"), null, false);
        py += 84.0F;

        float ox = c1 + 26.0F;
        float sx = ox + 360.0F - AiKit.STEPPER_W;
        boolean dig = this.pattern == JobSpec.Pattern.BRANCH || this.pattern == JobSpec.Pattern.STRIP || this.pattern == JobSpec.Pattern.TUNNEL;
        if (dig) {
            Ore o = this.ore();
            this.option(ui, ox, py, 360.0F, AiWords.t("ai.mine.y", "Y level"), o != null
                    ? AiWords.t("ai.mine.y_best", "{0} is best for {1}", AiWords.coord(o.bestY()), this.what())
                    : AiWords.t("ai.mine.y_sub", "Where the tunnel runs"));
            this.y = AiKit.stepper(ui, "y", sx, py + 6.0F, this.y, -64, 320, AiWords.coord(this.y));
        }

        switch (this.pattern) {
            case BRANCH -> {
                this.option(ui, ox, py + 58.0F, 360.0F, AiWords.t("ai.mine.every", "Branch every"),
                        AiWords.t("ai.mine.every_sub", "Blocks between side branches"));
                this.every = AiKit.stepper(ui, "every", sx, py + 64.0F, this.every, 2, 16, AiWords.num(this.every));
                this.option(ui, ox, py + 116.0F, 360.0F, AiWords.t("ai.mine.length", "Branch length"), AiWords.t("ai.mine.each_side", "Each side"));
                this.length = AiKit.stepper(ui, "length", sx, py + 122.0F, this.length, 4, 256, AiWords.num(this.length));
            }
            case STRIP -> {
                this.option(ui, ox, py + 58.0F, 360.0F, AiWords.t("ai.mine.strip_length", "Length"),
                        AiWords.t("ai.mine.strip_length_sub", "Blocks straight ahead · 0 means until done"));
                this.length = AiKit.stepper(ui, "length", sx, py + 64.0F, this.length, 0, 4096, 16, AiWords.num(this.length));
            }
            case TUNNEL -> {
                this.option(ui, ox, py + 58.0F, 360.0F, AiWords.t("ai.mine.width", "Width"), AiWords.t("ai.mine.width_sub", "Blocks across"));
                this.width = AiKit.stepper(ui, "width", sx, py + 64.0F, this.width, 1, 9, AiWords.num(this.width));
                this.option(ui, ox, py + 116.0F, 360.0F, AiWords.t("ai.mine.height", "Height"), AiWords.t("ai.mine.height_sub", "Blocks high"));
                this.height = AiKit.stepper(ui, "height", sx, py + 122.0F, this.height, 2, 9, AiWords.num(this.height));
            }
            default -> {
            }
        }

        if (dig) {
            this.diagram(ui, c1 + (C2 - C1) - 186.0F, py - 4.0F);
        }
    }

    private void patternCard(Ui6Context ui, float x, float y, float w, JobSpec.Pattern p, String title, String sub,
                             @Nullable Chip tag, boolean locked) {
        boolean on = this.pattern == p;
        Ui6Input.State st = AiKit.row(ui, AiKit.part("pattern", p), x, y, w, 64.0F, on, !locked);
        Ui6Canvas c = ui.canvas();
        c.push();
        if (locked) {
            c.opacity(0.5F);
        }

        AiKit.check(ui, x + 14.0F, y + 21.0F, on);
        float tw = AiKit.text(ui, AiLook.ui(), title, x + 50.0F, y + 11.0F, 17.0F, AiLook.ink());
        if (tag != null) {
            AiKit.chipSmall(ui, AiWords.t("ai.mine.jello_mode", "Jello mode"), tag, false, x + 50.0F + tw + 8.0F, y + 10.0F);
        }

        AiKit.textFit(ui, AiLook.ui(), sub, x + 50.0F, y + 35.0F, 13.0F, AiLook.muted(), w - 80.0F);
        if (locked) {
            AiIcon.LOCK.draw(c, x + w - 30.0F, y + 24.0F, 16.0F, AiLook.faint());
        }

        c.pop();
        if (!locked && st.clicked()) {
            this.pattern = p;
        }
    }

    /** The boards' little top-down plan: the trunk, the branches, the ores it found and the player at the start. */
    private void diagram(Ui6Context ui, float x, float y) {
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, 160.0F, 176.0F, AiLook.rTile(), AiLook.tile());
        float ox = x + 10.0F;
        float oy = y + 8.0F;
        int accent = AiLook.accent();
        switch (this.pattern) {
            case BRANCH -> {
                c.roundRect(ox + 62.0F, oy + 6.0F, 16.0F, 148.0F, 2.0F, Ui6Color.withAlpha(accent, 0.85F));
                for (int i = 0; i < 6; i++) {
                    c.roundRect(ox + 8.0F, oy + 14.0F + i * 24.0F, 124.0F, 8.0F, 2.0F, Ui6Color.withAlpha(accent, i < 4 ? 0.55F : 0.2F));
                }

                this.oreDot(c, ox + 22.0F, oy + 42.0F);
                this.oreDot(c, ox + 112.0F, oy + 90.0F);
            }
            case STRIP -> {
                c.roundRect(ox + 64.0F, oy + 6.0F, 12.0F, 148.0F, 2.0F, Ui6Color.withAlpha(accent, 0.85F));
                this.oreDot(c, ox + 82.0F, oy + 60.0F);
            }
            default -> {
                float tw = 16.0F + this.width * 8.0F;
                c.roundRect(ox + 70.0F - tw * 0.5F, oy + 6.0F, tw, 148.0F, 2.0F, Ui6Color.withAlpha(accent, 0.7F));
                for (int i = 0; i < 5; i++) {
                    c.circle(ox + 70.0F - tw * 0.5F - 5.0F, oy + 24.0F + i * 28.0F, 3.0F, 0xFFF5A524);
                }
            }
        }

        c.circle(ox + 70.0F, oy + 150.0F, 7.0F, 0xFFFFFFFF);
        c.ring(ox + 70.0F, oy + 150.0F, 7.0F, 3.0F, accent);
    }

    private void oreDot(Ui6Canvas c, float x, float y) {
        c.circle(x, y, 6.5F, 0xFFFFFFFF);
        c.circle(x, y, 5.0F, 0xFF5BE3E0);
    }

    private void rules(Ui6Context ui, boolean legit, float x, float y, float w) {
        AiKit.sect(ui, AiWords.t("ai.mine.rules", "Rules"), x, y);
        float ry = y + 24.0F;
        MineRules r = this.rules;
        this.option(ui, x, ry, w, AiWords.t("ai.mine.when_full", "When the inventory is full"),
                AiWords.t("ai.mine.full_sub", "With {0} slots left", r.slotsLeft()));
        String[] full = {AiWords.t("ai.mine.stash", "Stash"), AiWords.t("ai.mine.drop_junk", "Drop junk"), AiWords.t("ai.mine.stop", "Stop")};
        int on = r.whenFull().ordinal();
        int picked = AiKit.seg(ui, "full", x, ry + 46.0F, full, on);
        if (picked != on) {
            this.rules = r.withWhenFull(MineRules.FullRule.values()[picked]);
        }

        Ui6Canvas c = ui.canvas();
        float sy = ry + 92.0F;
        if (this.rules.whenFull() == MineRules.FullRule.STASH) {
            Ui6Input.State st = ui.input.widget("stash_row", x, sy, w, 44.0F, true);
            if (st.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            c.roundRect(x, sy, w, 44.0F, AiLook.rRow(), st.hovered() ? Ui6Color.darken(AiLook.panel(), 0.03F) : AiLook.panel());
            JobSpec.Place stash = this.rules.stash();
            if (stash != null) {
                AiPlaces.Place place = AiPlaces.all().stream().filter(p -> p.pos().equals(stash.pos())).findFirst().orElse(null);
                AiIcon.PIN.draw(c, x + 10.0F, sy + 12.0F, 20.0F, place != null ? place.color() : AiLook.accent());
                float nw = ui.textMiddle(AiLook.ui(), stash.name(), x + 40.0F, sy + 22.0F, 15.0F, AiLook.ink());
                ui.textMiddle(AiLook.ui(), this.stashWords(stash), x + 40.0F + nw + 10.0F, sy + 22.0F, 13.0F, AiLook.muted());
            } else {
                ui.textMiddle(AiLook.ui(), AiWords.t("ai.mine.pick_stash", "Pick where to stash"), x + 14.0F, sy + 22.0F, 15.0F, AiLook.muted());
            }

            AiIcon.CHEVRON.draw(c, x + w - 28.0F, sy + 14.0F, 16.0F, AiLook.faint());
            if (st.clicked()) {
                this.menu = "stash";
            }
        }

        ry += 150.0F;
        if (legit) {
            this.option(ui, x, ry, w, AiWords.t("ai.mine.hotbar", "Tools from the hotbar"),
                    AiWords.t("ai.mine.hotbar_sub", "Jello Legit swaps only what is on your hotbar"));
            boolean v = AiKit.toggle(ui, "hotbar", x + w - 46.0F, ry + 8.5F, r.hotbarOnly(), true);
            if (v != r.hotbarOnly()) {
                this.rules = copy(this.rules, null, null, null, v, null, null);
            }
        } else {
            this.option(ui, x, ry, w, AiWords.t("ai.mine.fortune", "Use Fortune on ores"),
                    AiWords.t("ai.mine.fortune_sub", "Silk Touch only for blocks you mark"));
            boolean v = AiKit.toggle(ui, "fortune", x + w - 46.0F, ry + 8.5F, this.rules.fortune(), true);
            if (v != this.rules.fortune()) {
                this.rules = copy(this.rules, v, null, null, null, null, null);
            }
        }

        this.option(ui, x, ry + 56.0F, w, AiWords.t("ai.mine.never_break", "Never break a tool"),
                AiWords.t("ai.mine.never_break_sub", "Swap at {0} uses left · out of pickaxes: go home", this.rules.toolFloor()));
        boolean nb = AiKit.toggle(ui, "never_break", x + w - 46.0F, ry + 56.0F + 8.5F, this.rules.neverBreakTool(), true);
        if (nb != this.rules.neverBreakTool()) {
            this.rules = copy(this.rules, null, nb, null, null, null, null);
        }

        int torches = this.count("minecraft:torch");
        this.option(ui, x, ry + 112.0F, w, AiWords.t("ai.mine.torches", "Torches"), torches > 0
                ? AiWords.t("ai.mine.torches_sub", "One when the light reaches 0 · you have {0}", torches)
                : AiWords.t("ai.mine.torches_none", "One when the light reaches 0 · you have none"));
        boolean tv = AiKit.toggle(ui, "torches", x + w - 46.0F, ry + 112.0F + 8.5F, this.rules.torches(), true);
        if (tv != this.rules.torches()) {
            this.rules = copy(this.rules, null, null, tv, null, null, null);
        }

        this.option(ui, x, ry + 168.0F, w, AiWords.t("ai.mine.eat", "Eat"), this.foodWords());
        boolean ev = AiKit.toggle(ui, "eat", x + w - 46.0F, ry + 168.0F + 8.5F, this.rules.eat(), true);
        if (ev != this.rules.eat()) {
            this.rules = copy(this.rules, null, null, null, null, ev, null);
        }

        Ui6Input.State done = AiKit.row(ui, "when_done", x - 8.0F, ry + 222.0F, w + 8.0F, 48.0F, false, true);
        this.option(ui, x, ry + 224.0F, w, AiWords.t("ai.mine.when_done", "When done"), this.whenDoneWords(this.rules.whenDone()));
        AiIcon.CHEVRON.draw(c, x + w - 20.0F, ry + 238.0F, 16.0F, AiLook.faint());
        if (done.clicked()) {
            this.menu = "done";
        }
    }

    private String stashWords(JobSpec.Place stash) {
        String dist = AiWords.distance(W2Services.distanceTo(stash.pos(), stash.dimension(), true));
        if (this.minecraft.level != null && this.minecraft.level.isLoaded(stash.pos())
                && this.minecraft.level.getBlockEntity(stash.pos()) instanceof net.minecraft.world.Container) {
            String name = this.minecraft.level.getBlockState(stash.pos()).getBlock().getName().getString();
            return AiWords.lowerName(name) + " · " + dist;
        }

        return dist;
    }

    private String foodWords() {
        int below = this.rules.eatBelow();
        if (this.minecraft.player == null) {
            return AiWords.t("ai.mine.eat_sub_plain", "Below {0} hunger", below);
        }

        var inv = this.minecraft.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            var stack = inv.getItem(i);
            if (stack.has(net.minecraft.core.component.DataComponents.FOOD)) {
                String name = AiWords.lowerName(AiKit.itemName(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
                return AiWords.t("ai.mine.eat_sub", "Below {0} hunger · {1} {2}", below, this.count(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()), name);
            }
        }

        return AiWords.t("ai.mine.eat_none", "Below {0} hunger · no food with you", below);
    }

    private int count(String id) {
        if (this.minecraft.player == null) {
            return 0;
        }

        var item = BuiltInRegistries.ITEM.getValue(Identifier.tryParse(id));
        var inv = this.minecraft.player.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(item)) {
                n += inv.getItem(i).getCount();
            }
        }

        return n;
    }

    private String whenDoneWords(MineRules.WhenDone done) {
        return switch (done) {
            case STAY -> AiWords.t("ai.mine.done_stay", "Stay there");
            case GO_HOME -> {
                AiPlaces.Place home = AiPlaces.home();
                yield home != null ? AiWords.t("ai.mine.done_home", "Go to {0}", home.name()) : AiWords.t("ai.mine.done_home_plain", "Go home");
            }
            case NEXT_IN_QUEUE -> AiWords.t("ai.mine.done_next", "Start the next job in the queue");
        };
    }

    private void option(Ui6Context ui, float x, float y, float w, String title, String sub) {
        AiKit.text(ui, AiLook.ui(), title, x, y + 3.0F, 16.0F, AiLook.ink());
        AiKit.textFit(ui, AiLook.ui(), sub, x, y + 23.0F, 12.5F, AiLook.muted(), w - (AiKit.STEPPER_W + 12.0F) > 200.0F ? w - 60.0F : w);
    }

    private void footer(Ui6Context ui, boolean legit, float x, float y) {
        AiKit.divH(ui, x + 24.0F, y + H - 92.0F, W - 48.0F);
        AiIcon.SHIELD.draw(ui.canvas(), x + 30.0F, y + H - 60.0F, 20.0F, AiLook.muted());
        String note = legit ? AiWords.t("ai.mine.note_legit", "Jello Legit: Jello turns and mines like you would: smooth turns, blocks in reach and in view only.")
                : AiWords.t("ai.mine.note", "Jello AI asks before mining through anything it can’t put back: chests, beds, spawners, signs.");
        ui.textMiddle(AiLook.ui(), note, x + 60.0F, y + H - 50.0F, 14.0F, AiLook.muted());
        boolean ready = !this.blocks.isEmpty();
        String main = this.queue ? AiWords.t("ai.goto.add_queue", "Add to queue") : AiWords.t("ai.mine.start", "Start mining");
        AiIcon mainIcon = this.queue ? AiIcon.PLUS : AiIcon.PLAY;
        String second = this.queue ? AiWords.t("ai.mine.start_now", "Start now") : AiWords.t("ai.goto.add_queue", "Add to queue");
        AiIcon secondIcon = this.queue ? AiIcon.PLAY : AiIcon.PLUS;
        float mw = AiKit.buttonWidth(ui, Btn.PRI, main, mainIcon, false);
        float sw = AiKit.buttonWidth(ui, Btn.SEC, second, secondIcon, false);
        float bx = x + W - 30.0F - mw;
        float by = y + H - 72.0F;
        if (AiKit.button(ui, "main", bx, by, Btn.PRI, main, mainIcon, false, ready)) {
            this.start(this.queue);
        }

        if (AiKit.button(ui, "second", bx - 10.0F - sw, by, Btn.SEC, second, secondIcon, false, ready)) {
            this.start(!this.queue);
        }
    }

    private void menus(Ui6Context ui, float x, float y, float top) {
        if (this.menu == null) {
            return;
        }

        float rx = x + C2 + 26.0F;
        float rw = W - C2 - 52.0F;
        if (this.menu.equals("stash")) {
            List<AiPlaces.Place> places = AiPlaces.stashes();
            int n = Math.min(8, places.size());
            String[] items = new String[n];
            String[] subs = new String[n];
            int selected = -1;
            for (int i = 0; i < n; i++) {
                AiPlaces.Place p = places.get(i);
                items[i] = p.name();
                subs[i] = AiWords.coords(p.pos(), p.yKnown()) + " · " + AiWords.distance(W2Services.distanceTo(p.pos(), p.dim(), p.yKnown()));
                if (this.rules.stash() != null && this.rules.stash().pos().equals(p.pos())) {
                    selected = i;
                }
            }

            int picked = AiKit.menu(ui, "stash_menu", rx, y + top + 24.0F + 92.0F + 48.0F, rw, items, subs, selected);
            if (picked >= 0) {
                this.rules = this.rules.withStash(places.get(picked).spec());
                this.menu = null;
            } else if (picked == AiKit.MENU_CLOSED) {
                this.menu = null;
            }
        } else if (this.menu.equals("done")) {
            MineRules.WhenDone[] all = MineRules.WhenDone.values();
            String[] items = new String[all.length];
            for (int i = 0; i < all.length; i++) {
                items[i] = this.whenDoneWords(all[i]);
            }

            float my = y + top + 24.0F + 150.0F + 224.0F + 50.0F;
            int picked = AiKit.menu(ui, "done_menu", rx + rw - 300.0F, Math.min(my, this.oy + 1080.0F - 140.0F), 300.0F, items, null,
                    this.rules.whenDone().ordinal());
            if (picked >= 0) {
                this.rules = this.rules.withWhenDone(all[picked]);
                this.menu = null;
            } else if (picked == AiKit.MENU_CLOSED) {
                this.menu = null;
            }
        }
    }

    /** {@link MineRules} with some switches changed (null keeps the old value). */
    private static MineRules copy(MineRules r, @Nullable Boolean fortune, @Nullable Boolean neverBreak, @Nullable Boolean torches,
                                  @Nullable Boolean hotbar, @Nullable Boolean eat, @Nullable Integer eatBelow) {
        return new MineRules(r.whenFull(), r.slotsLeft(), r.stash(), r.junk(), fortune != null ? fortune : r.fortune(), r.silkTouch(),
                neverBreak != null ? neverBreak : r.neverBreakTool(), r.toolFloor(), hotbar != null ? hotbar : r.hotbarOnly(),
                torches != null ? torches : r.torches(), eat != null ? eat : r.eat(), eatBelow != null ? eatBelow : r.eatBelow(),
                r.whenDone());
    }

    static AiSettings settings() {
        return JelloAi.get().settings();
    }
}
