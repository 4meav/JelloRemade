package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The server's sidebar scoreboard as Jello glass: the title centred over a divider, each "Label: value" row split
 * into a label on the left and its value on the right, the red score numbers hidden, and the last line as a small
 * footer. "Keep server colours" (on by default) keeps the server's text colours. Numeric values tween.
 * <p>Opt-in and Legit-safe: it shows exactly the lines the server sends, in vanilla's order (15 at most). While it is
 * on, {@code mixin.combat.HudRestyleMixin} skips vanilla's sidebar; off, vanilla is untouched. Moves in the HUD editor;
 * the editor has no scale handle, so "Scale" is a setting.
 * <p>Beta 5: the Jello style of the Scoreboard module ({@code render.tweaks.ScoreboardTweaks}), which owns the settings
 * ({@value #KEEP_COLORS}, {@value #SCALE}); it was the "Scoreboard Restyle" module before.
 */
public final class ScoreboardRestyle {
    public static final String KEEP_COLORS = "Keep server colours";
    public static final String SCALE = "Scale";

    private final Module module;
    private final BooleanSupplier on;

    /** Registers the board; {@code on} says when {@code module} (on) draws in this style. Call from its constructor. */
    public ScoreboardRestyle(Module module, BooleanSupplier on) {
        this.module = module;
        this.on = on;
        HudRegistry.register(new Board(this));
    }

    /** True while the restyle replaces vanilla's sidebar. */
    public boolean replacesVanilla() {
        return InfoStyle.live(this.module) && this.on.getAsBoolean();
    }

    /** One row of the sidebar. {@code value} is empty for a row with no "label: value" split. */
    private record Row(List<InfoStyle.Run> label, List<InfoStyle.Run> value, String key) {
        boolean blank() {
            return this.label.isEmpty() && this.value.isEmpty();
        }
    }

    private record Sidebar(List<InfoStyle.Run> title, List<Row> rows, @Nullable Row footer) {
    }

    /** The board, a movable HUD element. */
    static final class Board implements SigmaHudElement {
        private static final float PAD_X = 12.0F;
        private static final float PAD_Y = 9.0F;
        private static final float ROW_GAP = 4.0F;
        private static final Comparator<PlayerScoreEntry> ORDER = Comparator.comparing(PlayerScoreEntry::value).reversed()
                .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);

        private final ScoreboardRestyle module;
        private final Spring shown = new Spring(0.0F, Spring.SOFT_OMEGA);
        private final Spring width = new Spring(0.0F, Spring.SOFT_OMEGA);
        private final Spring height = new Spring(0.0F, Spring.SOFT_OMEGA);
        /** Numeric values by row label, so they tween. */
        private final Map<String, Spring> numbers = new HashMap<>();
        private @Nullable Sidebar sidebar;
        private @Nullable String objectiveName;

        Board(ScoreboardRestyle module) {
            this.module = module;
        }

        @Override
        public String id() {
            return "sigma.scoreboard.restyle";
        }

        @Override
        public String displayName() {
            return "Scoreboard";
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.MIDDLE_RIGHT;
        }

        @Override
        public int defaultOffsetX() {
            return 8;
        }

        @Override
        public int defaultOffsetY() {
            return 0;
        }

        @Override
        public boolean isVisible() {
            return this.module.replacesVanilla();
        }

        private float scale() {
            return InfoStyle.scale() * this.module.module.getNumberValueBySettingName(SCALE);
        }

        @Override
        public Size size() {
            float s = this.scale();
            if (this.shown.get() < 0.01F && this.shown.target() == 0.0F) {
                float[] sample = measure(sample());
                return new Size((int) Math.ceil(sample[0] * s), (int) Math.ceil(sample[1] * s));
            }
            return new Size((int) Math.ceil(this.width.get() * s), (int) Math.ceil(this.height.get() * s));
        }

        @Override
        public void render(float partialTicks) {
            Minecraft mc = Minecraft.getInstance();
            Sidebar next = mc.level != null && mc.player != null && !VisualsHooks.noScoreboard ? this.read(mc) : null;
            if (next == null && InfoStyle.editorOpen()) {
                next = sample();
            }

            if (next != null) {
                boolean appearing = this.shown.get() < 0.02F;
                float[] size = measure(next);
                if (appearing) {
                    this.width.snap(size[0]);
                    this.height.snap(size[1]);
                }
                this.width.target(size[0]);
                this.height.target(size[1]);
                this.sidebar = next;
                this.shown.target(1.0F);
            } else {
                this.shown.target(0.0F);
            }

            float a = this.shown.get();
            Sidebar sidebar = this.sidebar;
            if (a < 0.01F || sidebar == null) {
                return;
            }

            InfoStyle.push(this.scale());
            try {
                HudUx.frame(() -> this.draw(sidebar, this.width.get(), this.height.get(), a));
            } finally {
                InfoStyle.pop();
            }
        }

        // ---- reading the sidebar as vanilla does (Hud.extractScoreboardSidebar / displayScoreboardSidebar) ----------

        private @Nullable Sidebar read(Minecraft mc) {
            Scoreboard scoreboard = mc.level.getScoreboard();
            Objective objective = null;
            PlayerTeam team = scoreboard.getPlayersTeam(mc.player.getScoreboardName());
            if (team != null && team.getColor().isPresent()) {
                DisplaySlot slot = team.getColor().get().displaySlot();
                if (slot != null) {
                    objective = scoreboard.getDisplayObjective(slot);
                }
            }
            if (objective == null) {
                objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
            }
            if (objective == null) {
                return null;
            }
            if (!objective.getName().equals(this.objectiveName)) {
                this.objectiveName = objective.getName();
                this.numbers.clear();
            }

            int white = 0xFFFFFFFF;
            List<Row> rows = new ArrayList<>();
            scoreboard.listPlayerScores(objective).stream().filter(entry -> !entry.isHidden()).sorted(ORDER).limit(15).forEach(entry -> {
                Component name = PlayerTeam.formatNameForTeam(scoreboard.getPlayersTeam(entry.owner()), entry.ownerName());
                rows.add(row(InfoStyle.runs(name, white)));
            });
            return sidebar(InfoStyle.runs(objective.getDisplayName(), white), rows);
        }

        private static Sidebar sidebar(List<InfoStyle.Run> title, List<Row> rows) {
            Row footer = null;
            if (rows.size() >= 2 && !rows.get(rows.size() - 1).blank()) {
                footer = rows.remove(rows.size() - 1);
            }
            // Blank spacer rows at either end add nothing once there is a divider and padding.
            while (!rows.isEmpty() && rows.get(0).blank()) {
                rows.remove(0);
            }
            while (!rows.isEmpty() && rows.get(rows.size() - 1).blank()) {
                rows.remove(rows.size() - 1);
            }
            return new Sidebar(title, rows, footer);
        }

        /** Splits "Label: value" at the first colon; a row without one is all label. */
        private static Row row(List<InfoStyle.Run> runs) {
            String plain = InfoStyle.plain(runs);
            int colon = plain.indexOf(':');
            if (colon > 0 && colon < plain.length() - 1) {
                List<InfoStyle.Run> label = InfoStyle.trim(InfoStyle.slice(runs, 0, colon));
                List<InfoStyle.Run> value = InfoStyle.trim(InfoStyle.slice(runs, colon + 1, plain.length()));
                if (!value.isEmpty() && !label.isEmpty()) {
                    return new Row(label, value, InfoStyle.plain(label));
                }
            }
            List<InfoStyle.Run> all = InfoStyle.trim(runs);
            return new Row(all, List.of(), InfoStyle.plain(all));
        }

        private static Sidebar sample() {
            int white = 0xFFFFFFFF;
            List<Row> rows = new ArrayList<>();
            rows.add(row(List.of(new InfoStyle.Run(JelloText.t("modtext.scoreboard.sampleKills", "Kills: "), white), new InfoStyle.Run("3", 0xFF55FFFF))));
            rows.add(row(List.of(new InfoStyle.Run(JelloText.t("modtext.scoreboard.samplePlayersLeft", "Players left: 6"), white))));
            rows.add(row(List.of(new InfoStyle.Run(JelloText.t("modtext.scoreboard.sampleMap", "Map: Siege"), white))));
            rows.add(row(List.of(new InfoStyle.Run("play.example.net", 0xFFFFFF55))));
            return sidebar(List.of(new InfoStyle.Run("SKYWARS", 0xFFFFFF55)), rows);
        }

        // ---- layout and drawing -----------------------------------------------------------------------------------

        private static float rowHeight() {
            return HudUx.height(HudUx.LIGHT14) + ROW_GAP;
        }

        /** {width, height}. */
        private static float[] measure(Sidebar sidebar) {
            float w = InfoStyle.width(HudUx.LIGHT20, sidebar.title());
            float h = PAD_Y + HudUx.height(HudUx.LIGHT20) + 6 + 1 + 7;
            for (Row row : sidebar.rows()) {
                if (row.blank()) {
                    h += rowHeight() / 2.0F;
                    continue;
                }
                float rw = InfoStyle.width(HudUx.LIGHT14, row.label());
                if (!row.value().isEmpty()) {
                    rw += 24 + InfoStyle.width(HudUx.LIGHT14, row.value());
                }
                w = Math.max(w, rw);
                h += rowHeight();
            }
            if (sidebar.footer() != null) {
                List<InfoStyle.Run> footer = footerRuns(sidebar.footer());
                w = Math.max(w, InfoStyle.width(HudUx.LIGHT12, footer));
                h += 4 + HudUx.height(HudUx.LIGHT12) + 2;
            }
            h += PAD_Y - ROW_GAP;
            return new float[]{Math.max(130.0F, w + 2 * PAD_X), h};
        }

        private static List<InfoStyle.Run> footerRuns(Row footer) {
            if (footer.value().isEmpty()) {
                return footer.label();
            }
            List<InfoStyle.Run> runs = new ArrayList<>(footer.label());
            runs.add(new InfoStyle.Run(": ", runs.isEmpty() ? 0xFFFFFFFF : runs.get(runs.size() - 1).color()));
            runs.addAll(footer.value());
            return runs;
        }

        private void draw(Sidebar sidebar, float w, float h, float a) {
            boolean keep = this.module.module.getBooleanValueFromSettingName(KEEP_COLORS);
            InfoStyle.glass(0, 0, w, h, 10.0F, a);
            HudUx.clip(0, 0, w, h);
            try {
                float y = PAD_Y;
                float titleW = InfoStyle.width(HudUx.LIGHT20, sidebar.title());
                InfoStyle.drawRuns(HudUx.LIGHT20, (w - titleW) / 2.0F, y, sidebar.title(), keep, 0xFFFFFFFF, a);
                y += HudUx.height(HudUx.LIGHT20) + 6;
                HudUx.hairline(PAD_X, y, w - 2 * PAD_X, HudUx.alpha(0xFFFFFFFF, 0.14F * a));
                y += 1 + 7;

                for (Row row : sidebar.rows()) {
                    if (row.blank()) {
                        y += rowHeight() / 2.0F;
                        continue;
                    }
                    InfoStyle.drawRuns(HudUx.LIGHT14, PAD_X, y, row.label(), keep, row.value().isEmpty() ? 0xFFFFFFFF : 0x9EFFFFFF, a);
                    if (!row.value().isEmpty()) {
                        this.drawValue(row, w - PAD_X, y, keep, a);
                    }
                    y += rowHeight();
                }

                if (sidebar.footer() != null) {
                    y += 4;
                    List<InfoStyle.Run> footer = footerRuns(sidebar.footer());
                    float fw = InfoStyle.width(HudUx.LIGHT12, footer);
                    InfoStyle.drawRuns(HudUx.LIGHT12, (w - fw) / 2.0F, y, footer, keep, 0x73FFFFFF, keep ? 0.6F * a : a);
                }
            } finally {
                HudUx.unclip();
            }
        }

        /** The value right-aligned at {@code right}; a whole number tweens from its last value. */
        private void drawValue(Row row, float right, float y, boolean keep, float a) {
            String plain = InfoStyle.plain(row.value());
            if (plain.matches("-?\\d{1,9}")) {
                int target = Integer.parseInt(plain);
                Spring spring = this.numbers.computeIfAbsent(row.key(), key -> new Spring(target));
                spring.target(target);
                String shown = String.valueOf(Math.round(spring.get()));
                int color = keep ? HudUx.mix(row.value().get(0).color(), 0xFFFFFFFF, 0.12F) : 0xFFFFFFFF;
                HudUx.tabularRight(HudUx.LIGHT14, right, y, shown, HudUx.alpha(color, a));
                return;
            }
            float vw = InfoStyle.width(HudUx.LIGHT14, row.value());
            InfoStyle.drawRuns(HudUx.LIGHT14, right - vw, y, row.value(), keep, 0xFFFFFFFF, a);
        }
    }
}
