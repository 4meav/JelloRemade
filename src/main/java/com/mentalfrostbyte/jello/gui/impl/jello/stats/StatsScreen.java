package com.mentalfrostbyte.jello.gui.impl.jello.stats;

import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.MapFrame;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.MapsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.stats.ServerStats;
import com.mentalfrostbyte.jello.stats.StatCounters;
import com.mentalfrostbyte.jello.stats.StatsTracker;
import com.mentalfrostbyte.jello.stats.StatsTracker.Span;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Stats: what you did this session, today and over all time, on soft cards in the Baritone Hub's frame. Session /
 * Today / All time switch at the top left, the leave-summary switch and Reset (with a confirm) at the top right.
 * Numbers count up when the screen opens or the span changes. Reads {@link StatsTracker} only; refreshes once a second.
 */
public class StatsScreen extends JelloCardScreen {
    public static final int WIDTH = 900;
    public static final int HEIGHT = 540;
    private static Span lastSpan = Span.SESSION;

    public StatsScreen() {
        super("Stats", "Stats", WIDTH, HEIGHT, 0);
        ServerStats current = StatsTracker.get().current();
        this.card.subtitle = current != null ? current.name : "Not in a world";
        this.card.addToList(new Dashboard(this.card, "dashboard", 0, 0, this.card.getWidthA(), this.card.getHeightA()));
    }

    /** Opens on {@code span} (the dev harness picks All time). */
    public static void openOn(Span span) {
        lastSpan = span;
        UxScreens.openByName(com.mentalfrostbyte.jello.stats.StatsPalette.SCREEN);
    }

    /** Everything on the card: one element that draws the cards and hit-tests its own controls. */
    private static final class Dashboard extends Element {
        private static final int PAD = 24;
        private static final int GAP = 14;
        private static final int TOP = 70;
        private static final int SEG_W = 92;
        private static final int SEG_H = 30;
        private static final int ACTIVITY_DAYS = 14;

        private Span span = lastSpan;
        private StatCounters data;
        private List<Map.Entry<ServerStats, Long>> servers = List.of();
        private double[][] days = new double[0][];
        private long refreshedAt;
        private final Spring reveal = new Spring(0.0F, Spring.SOFT_OMEGA);
        private final Spring segment = new Spring(lastSpan.ordinal());
        private final Spring confirmShown = new Spring(0.0F, Spring.FAST_OMEGA);
        private boolean confirming;
        private int mouseX = -1;
        private int mouseY = -1;
        /** Click targets laid out by the last draw, in card coordinates. */
        private final List<Hit> hits = new ArrayList<>();
        private final Map<String, Object[]> blocks = new HashMap<>();
        private final Spring knob;

        private record Hit(float x, float y, float w, float h, Runnable action) {
            boolean contains(float px, float py) {
                return px >= this.x && px <= this.x + this.w && py >= this.y && py <= this.y + this.h;
            }
        }

        Dashboard(CustomGuiScreen parent, String name, int x, int y, int width, int height) {
            super(parent, name, x, y, width, height, false);
            this.knob = new Spring(StatsTracker.get().summaryOnLeave() ? 1 : 0, Spring.FAST_OMEGA);
            this.refresh();
            this.reveal.target(1.0F);
            this.onClick((screen, button) -> {
                float px = this.mouseX - this.method13271();
                float py = this.mouseY - this.method13272();
                for (Hit hit : new ArrayList<>(this.hits)) {
                    if (hit.contains(px, py)) {
                        hit.action().run();
                        return;
                    }
                }
            });
        }

        private void refresh() {
            StatsTracker tracker = StatsTracker.get();
            this.data = tracker.span(this.span);
            this.servers = tracker.servers(this.span);
            this.days = this.span == Span.SESSION ? null : tracker.days(ACTIVITY_DAYS);
            this.refreshedAt = System.currentTimeMillis();
        }

        private void select(Span span) {
            if (span == this.span) {
                return;
            }
            this.span = span;
            lastSpan = span;
            this.confirming = false;
            this.segment.target(span.ordinal());
            this.refresh();
            this.reveal.snap(0.0F).target(1.0F);
        }

        @Override
        public void updatePanelDimensions(int newHeight, int newWidth) {
            super.updatePanelDimensions(newHeight, newWidth);
            this.mouseX = newHeight;
            this.mouseY = newWidth;
        }

        private boolean hover(float x, float y, float w, float h) {
            float px = this.mouseX - this.method13271() + this.xA;
            float py = this.mouseY - this.method13272() + this.yA;
            return this.method13298() && px >= x && px <= x + w && py >= y && py <= y + h;
        }

        private void hit(float x, float y, float w, float h, Runnable action) {
            this.hits.add(new Hit(x - this.xA, y - this.yA, w, h, action));
        }

        @Override
        public void draw(float partialTicks) {
            if (System.currentTimeMillis() - this.refreshedAt > 1000L) {
                this.refresh();
            }
            this.hits.clear();
            float a = partialTicks;
            float t = this.reveal.get();
            float ease = 1.0F - (1.0F - Math.min(1.0F, t)) * (1.0F - Math.min(1.0F, t)) * (1.0F - Math.min(1.0F, t));
            int x0 = this.xA;
            int y0 = this.yA;

            this.drawHeader(x0, y0, a);

            int colW = (this.widthA - PAD * 2 - GAP * 2) / 3;
            int row1 = 210;
            int row2 = this.heightA - TOP - row1 - GAP - PAD;
            int c1 = x0 + PAD;
            int c2 = c1 + colW + GAP;
            int c3 = c2 + colW + GAP;
            int r1 = y0 + TOP;
            int r2 = r1 + row1 + GAP;
            StatCounters d = this.data;
            this.playtimeCard(c1, r1, colW, row1, d, ease, a);
            this.distanceCard(c2, r1, colW, row1, d, ease, a);
            this.combatCard(c3, r1, colW, row1, d, ease, a);
            this.blocksCard(c1, r2, colW, row2, d, ease, a);
            this.deathsCard(c2, r2, colW, row2, d, a);
            int half = (row2 - GAP) / 2;
            this.activityCard(c3, r2, colW, half, ease, a);
            this.serversCard(c3, r2 + half + GAP, colW, row2 - half - GAP, a);
        }

        // ---- header: span switch, leave summary, reset ----

        private void drawHeader(int x0, int y0, float a) {
            float sx = x0 + PAD;
            float sy = y0 + 22;
            UxRender.round(sx, sy, SEG_W * 3, SEG_H, SEG_H / 2.0F, UxRender.alpha(UxRender.TEXT, 0.06F * a));
            float knobX = sx + this.segment.get() * SEG_W;
            UxRender.shadow(knobX + 2, sy + 2, SEG_W - 4, SEG_H - 4, (SEG_H - 4) / 2.0F, 4, 1, 0.10F * a);
            UxRender.round(knobX + 2, sy + 2, SEG_W - 4, SEG_H - 4, (SEG_H - 4) / 2.0F, UxRender.alpha(UxRender.WHITE, a));
            for (Span span : Span.values()) {
                float x = sx + span.ordinal() * SEG_W;
                boolean on = span == this.span;
                UxRender.textCentered(UxRender.LIGHT14, x + SEG_W / 2.0F, sy + (SEG_H - UxRender.height(UxRender.LIGHT14)) / 2.0F, span.label,
                        UxRender.alpha(on ? UxRender.ACCENT : UxRender.TEXT, (on ? 1.0F : this.hover(x, sy, SEG_W, SEG_H) ? 0.75F : 0.5F) * a));
                this.hit(x, sy, SEG_W, SEG_H, () -> this.select(span));
            }

            float right = x0 + this.widthA - PAD;
            float confirm = this.confirmShown.target(this.confirming ? 1 : 0).get();
            if (confirm > 0.02F) {
                float ca = confirm * a;
                String resetLabel = "Reset";
                float resetW = UxRender.width(UxRender.LIGHT14, resetLabel) + 28;
                float cancelW = UxRender.width(UxRender.LIGHT14, "Cancel") + 28;
                float rx = right - resetW;
                float cx = rx - 8 - cancelW;
                UxRender.round(rx, sy, resetW, SEG_H, SEG_H / 2.0F, UxRender.alpha(UxRender.RED, (this.hover(rx, sy, resetW, SEG_H) ? 1.0F : 0.88F) * ca));
                UxRender.textCentered(UxRender.LIGHT14, rx + resetW / 2, sy + (SEG_H - UxRender.height(UxRender.LIGHT14)) / 2.0F, resetLabel, UxRender.alpha(UxRender.WHITE, ca));
                UxRender.round(cx, sy, cancelW, SEG_H, SEG_H / 2.0F, UxRender.alpha(UxRender.TEXT, (this.hover(cx, sy, cancelW, SEG_H) ? 0.1F : 0.06F) * ca));
                UxRender.textCentered(UxRender.LIGHT14, cx + cancelW / 2, sy + (SEG_H - UxRender.height(UxRender.LIGHT14)) / 2.0F, "Cancel", UxRender.alpha(UxRender.TEXT, 0.7F * ca));
                String question = "Reset " + this.span.label.toLowerCase(Locale.ROOT) + " stats? This can't be undone.";
                UxRender.text(UxRender.LIGHT14, cx - 14 - UxRender.width(UxRender.LIGHT14, question), sy + (SEG_H - UxRender.height(UxRender.LIGHT14)) / 2.0F, question,
                        UxRender.alpha(UxRender.TEXT, 0.6F * ca));
                if (this.confirming) {
                    this.hit(rx, sy, resetW, SEG_H, () -> {
                        StatsTracker.get().reset(this.span);
                        this.confirming = false;
                        this.refresh();
                        this.reveal.snap(0.0F).target(1.0F);
                    });
                    this.hit(cx, sy, cancelW, SEG_H, () -> this.confirming = false);
                }
            }
            if (confirm < 0.98F) {
                float na = (1.0F - confirm) * a;
                String reset = "Reset " + this.span.label.toLowerCase(Locale.ROOT);
                float resetW = UxRender.width(UxRender.LIGHT14, reset) + 28;
                float rx = right - resetW;
                boolean hovered = this.hover(rx, sy, resetW, SEG_H);
                UxRender.round(rx, sy, resetW, SEG_H, SEG_H / 2.0F, UxRender.alpha(UxRender.TEXT, (hovered ? 0.1F : 0.06F) * na));
                UxRender.textCentered(UxRender.LIGHT14, rx + resetW / 2, sy + (SEG_H - UxRender.height(UxRender.LIGHT14)) / 2.0F, reset,
                        UxRender.alpha(UxRender.TEXT, 0.7F * na));
                // the end-of-session card switch
                String label = "Summary on leave";
                float sw = 30;
                float swX = rx - 22 - sw;
                float swY = sy + (SEG_H - 18) / 2.0F;
                boolean on = StatsTracker.get().summaryOnLeave();
                float k = this.knob.target(on ? 1 : 0).get();
                UxRender.round(swX, swY, sw, 18, 9, UxRender.alpha(UxRender.mix(UxRender.mix(UxRender.WHITE, UxRender.TEXT, 0.18F), UxRender.ACCENT, k), na));
                UxRender.shadow(swX + 2 + 12 * k, swY + 2, 14, 14, 7, 4, 1, 0.12F * na);
                UxRender.circle(swX + 9 + 12 * k, swY + 9, 7, UxRender.alpha(UxRender.WHITE, na));
                float labelW = UxRender.width(UxRender.LIGHT14, label);
                UxRender.text(UxRender.LIGHT14, swX - 10 - labelW, sy + (SEG_H - UxRender.height(UxRender.LIGHT14)) / 2.0F, label, UxRender.alpha(UxRender.TEXT, 0.55F * na));
                if (!this.confirming) {
                    this.hit(rx, sy, resetW, SEG_H, () -> this.confirming = true);
                    this.hit(swX - 10 - labelW, sy, labelW + 10 + sw, SEG_H, () -> StatsTracker.get().setSummaryOnLeave(!StatsTracker.get().summaryOnLeave()));
                }
            }
        }

        // ---- cards ----

        private static void soft(float x, float y, float w, float h, float a) {
            UxRender.round(x, y, w, h, 12, UxRender.alpha(UxRender.TEXT, 0.035F * a));
        }

        private static void label(float x, float y, String text, float a) {
            UxRender.text(UxRender.LIGHT14, x + 16, y + 14, text, UxRender.alpha(UxRender.TEXT, 0.5F * a));
        }

        private static void big(float x, float y, String text, float a) {
            UxRender.text(UxRender.LIGHT36, x, y, text, UxRender.alpha(UxRender.TEXT, 0.85F * a));
        }

        private static void small(float x, float y, String text, float opacity, float a) {
            UxRender.text(UxRender.LIGHT12, x, y, text, UxRender.alpha(UxRender.TEXT, opacity * a));
        }

        private static void empty(float x, float y, float w, float h, String line, float a) {
            UxRender.textCentered(UxRender.LIGHT14, x + w / 2, y + h / 2 - 2, line, UxRender.alpha(UxRender.TEXT, 0.4F * a));
        }

        private static String count(double value) {
            long n = Math.round(value);
            if (n >= 1_000_000L) {
                return String.format(Locale.ROOT, "%.1fM", n / 1_000_000.0);
            }
            if (n >= 10_000L) {
                return String.format(Locale.ROOT, "%.1fk", n / 1000.0);
            }
            return String.format(Locale.ROOT, "%,d", n);
        }

        private void playtimeCard(float x, float y, float w, float h, StatCounters d, float e, float a) {
            soft(x, y, w, h, a);
            label(x, y, "Playtime", a);
            long play = d.playMs();
            if (play < 1000L) {
                empty(x, y, w, h, "Starts counting when you join a world", a);
                return;
            }
            float cx = x + 70;
            float cy = y + 106;
            float r = 44;
            float active = (float) d.activeMs / (float) play;
            UxRender.arc(cx, cy, r, 9, 0, 360, UxRender.alpha(UxRender.TEXT, 0.07F * a));
            UxRender.arc(cx, cy, r, 9, 0, 360 * active * e, UxRender.alpha(UxRender.ACCENT, a));
            UxRender.arc(cx, cy, r, 9, 360 * active * e, 360 * e, UxRender.alpha(UxRender.ORANGE, 0.75F * a));
            String pct = Math.round(active * 100 * e) + "%";
            UxRender.textCentered(UxRender.LIGHT25, cx, cy - 13, pct, UxRender.alpha(UxRender.TEXT, 0.8F * a));
            UxRender.textCentered(UxRender.LIGHT12, cx, cy + 10, "active", UxRender.alpha(UxRender.TEXT, 0.45F * a));
            float tx = x + 136;
            big(tx, y + 50, StatsTracker.formatTime((long) (play * e)), a);
            UxRender.circle(tx + 4, y + 108, 4, UxRender.alpha(UxRender.ACCENT, a));
            small(tx + 14, y + 102, "Active  " + StatsTracker.formatTime((long) (d.activeMs * e)), 0.6F, a);
            UxRender.circle(tx + 4, y + 128, 4, UxRender.alpha(UxRender.ORANGE, 0.75F * a));
            small(tx + 14, y + 122, "AFK  " + StatsTracker.formatTime((long) (d.afkMs * e)), 0.6F, a);
            if (this.days != null) {
                double[] series = column(this.days, 0);
                this.spark(x + 16, y + h - 34, w - 32, 22, series, UxRender.ACCENT, e, a);
                small(x + 16, y + h - 10 - 4, "Last " + ACTIVITY_DAYS + " days", 0.35F, a);
            } else {
                small(tx, y + 146, "Since " + clock(StatsTracker.get().sessionStart()), 0.4F, a);
            }
        }

        private void distanceCard(float x, float y, float w, float h, StatCounters d, float e, float a) {
            soft(x, y, w, h, a);
            label(x, y, "Distance", a);
            double total = d.distance();
            if (total < 1.0) {
                empty(x, y, w, h, "Walk somewhere and it shows up here", a);
                return;
            }
            big(x + 16, y + 34, StatsTracker.formatDistance(total * e), a);
            String[] names = {"Walked", "Sprinted", "Flown", "Boat", "Elytra"};
            double[] values = {d.walked, d.sprinted, d.flown, d.boated, d.elytra};
            double max = 1.0;
            for (double v : values) {
                max = Math.max(max, v);
            }
            float rowY = y + 84;
            float barW = w - 32;
            for (int i = 0; i < names.length; i++) {
                float ry = rowY + i * 21;
                boolean none = values[i] < 0.5;
                small(x + 16, ry, names[i], none ? 0.3F : 0.6F, a);
                String value = StatsTracker.formatDistance(values[i] * e);
                small(x + w - 16 - UxRender.width(UxRender.LIGHT12, value), ry, value, none ? 0.3F : 0.6F, a);
                UxRender.round(x + 16, ry + 16, barW, 3, 1.5F, UxRender.alpha(UxRender.TEXT, 0.06F * a));
                if (!none) {
                    UxRender.round(x + 16, ry + 16, Math.max(3, barW * (float) (values[i] / max) * e), 3, 1.5F, UxRender.alpha(UxRender.ACCENT, 0.8F * a));
                }
            }
            if (d.pathed >= 1.0 || d.jobs > 0) {
                small(x + 16, y + h - 18, "Baritone  " + StatsTracker.formatDistance(d.pathed * e) + "  ·  " + d.jobs + (d.jobs == 1 ? " job" : " jobs")
                        + "  ·  " + d.chains + (d.chains == 1 ? " chain" : " chains"), 0.45F, a);
            }
        }

        private void combatCard(float x, float y, float w, float h, StatCounters d, float e, float a) {
            soft(x, y, w, h, a);
            label(x, y, "Combat", a);
            if (d.kills() == 0 && d.deaths == 0 && d.dealt < 0.5 && d.taken < 0.5 && d.totems == 0) {
                empty(x, y, w, h, "No fights yet", a);
                return;
            }
            String kd = d.deaths == 0 ? (d.kills() == 0 ? "-" : count(d.kills() * e)) : String.format(Locale.ROOT, "%.2f", d.kills() / (double) d.deaths * e);
            big(x + 16, y + 34, kd, a);
            small(x + 22 + UxRender.width(UxRender.LIGHT36, kd), y + 56, "K/D", 0.45F, a);
            float col = (w - 32) / 3.0F;
            this.stat(x + 16, y + 96, "Mobs", count(d.mobKills * e), a);
            this.stat(x + 16 + col, y + 96, "Players", count(d.playerKills * e), a);
            this.stat(x + 16 + col * 2, y + 96, "Deaths", count(d.deaths * e), a);
            this.stat(x + 16, y + 146, "Hearts dealt", count(d.dealt / 2.0 * e), a);
            this.stat(x + 16 + col, y + 146, "Hearts taken", count(d.taken / 2.0 * e), a);
            this.stat(x + 16 + col * 2, y + 146, "Totems", count(d.totems * e), a);
        }

        private void stat(float x, float y, String caption, String value, float a) {
            small(x, y, caption, 0.45F, a);
            UxRender.text(UxRender.LIGHT20, x, y + 14, value, UxRender.alpha(UxRender.TEXT, 0.8F * a));
        }

        private Object[] block(String id) {
            return this.blocks.computeIfAbsent(id, key -> {
                Identifier ident = Identifier.tryParse(key);
                Block block = ident == null ? null : BuiltInRegistries.BLOCK.getValue(ident);
                String name = block == null ? key : block.getName().getString();
                ItemStack stack = block == null ? ItemStack.EMPTY : new ItemStack(block.asItem());
                return new Object[]{name, stack};
            });
        }

        private static boolean ore(String id) {
            return id.endsWith("_ore") || id.endsWith("ancient_debris");
        }

        private void blocksCard(float x, float y, float w, float h, StatCounters d, float e, float a) {
            soft(x, y, w, h, a);
            label(x, y, "Blocks", a);
            long mined = d.minedTotal();
            if (mined == 0 && d.placed == 0) {
                empty(x, y, w, h, "Nothing mined yet", a);
                return;
            }
            String minedText = count(mined * e);
            big(x + 16, y + 34, minedText, a);
            small(x + 22 + UxRender.width(UxRender.LIGHT36, minedText), y + 56, "mined", 0.45F, a);
            String placed = count(d.placed * e) + " placed";
            small(x + w - 16 - UxRender.width(UxRender.LIGHT12, placed), y + 56, placed, 0.55F, a);

            List<Map.Entry<String, Integer>> top = new ArrayList<>(d.mined.entrySet());
            top.sort((p, q) -> Integer.compare(q.getValue(), p.getValue()));
            int max = top.isEmpty() ? 1 : top.get(0).getValue();
            float rowY = y + 86;
            int rows = Math.min(4, top.size());
            for (int i = 0; i < rows; i++) {
                Map.Entry<String, Integer> entry = top.get(i);
                Object[] info = this.block(entry.getKey());
                float ry = rowY + i * 26;
                UxRender.item((ItemStack) info[1], x + 16, ry, 18);
                String value = count(entry.getValue() * e);
                float valueW = UxRender.width(UxRender.LIGHT14, value);
                UxRender.textFit(UxRender.LIGHT14, x + 42, ry + 1, (String) info[0], (int) (w - 42 - 26 - valueW), UxRender.alpha(UxRender.TEXT, 0.75F * a));
                UxRender.text(UxRender.LIGHT14, x + w - 16 - valueW, ry + 1, value, UxRender.alpha(UxRender.TEXT, 0.6F * a));
                UxRender.round(x + 42, ry + 22, (w - 58) * entry.getValue() / (float) max * e, 2, 1, UxRender.alpha(ore(entry.getKey()) ? UxRender.ORANGE : UxRender.ACCENT, 0.55F * a));
            }
            if (top.isEmpty()) {
                small(x + 16, rowY + 4, "Only placing so far", 0.4F, a);
            }
            // top ores, deepslate and plain variants together ("Iron 319")
            Map<String, Integer> oreTotals = new java.util.LinkedHashMap<>();
            for (Map.Entry<String, Integer> entry : top) {
                if (ore(entry.getKey())) {
                    String name = ((String) this.block(entry.getKey())[0]).replace("Deepslate ", "").replace("Nether ", "").replace(" Ore", "");
                    oreTotals.merge(name, entry.getValue(), Integer::sum);
                }
            }
            List<Map.Entry<String, Integer>> oreList = new ArrayList<>(oreTotals.entrySet());
            oreList.sort((p, q) -> Integer.compare(q.getValue(), p.getValue()));
            StringBuilder ores = new StringBuilder();
            for (int i = 0; i < Math.min(3, oreList.size()); i++) {
                ores.append(i > 0 ? "  \u00b7  " : "").append(oreList.get(i).getKey()).append(' ').append(count(oreList.get(i).getValue() * e));
            }
            String footer = ores.length() > 0 ? "Ores  " + ores : "Picked up " + count(d.pickedUp * e) + "  ·  XP " + count(d.xp * e);
            UxRender.textFit(UxRender.LIGHT12, x + 16, y + h - 18, footer, (int) (w - 32), UxRender.alpha(UxRender.TEXT, 0.45F * a));
        }

        private void deathsCard(float x, float y, float w, float h, StatCounters d, float a) {
            soft(x, y, w, h, a);
            label(x, y, "Deaths", a);
            if (d.deathList.isEmpty()) {
                empty(x, y, w, h, "No deaths. Keep it that way.", a);
                return;
            }
            String total = d.deaths + (d.deaths == 1 ? " death" : " deaths");
            small(x + w - 16 - UxRender.width(UxRender.LIGHT12, total), y + 15, total, 0.45F, a);
            Minecraft mc = Minecraft.getInstance();
            ServerStats current = StatsTracker.get().current();
            String dim = mc.level == null ? null : mc.level.dimension().identifier().toString();
            int rows = Math.min(d.deathList.size(), (int) ((h - 44) / 42));
            for (int i = 0; i < rows; i++) {
                StatCounters.Death death = d.deathList.get(i);
                float ry = y + 40 + i * 42;
                boolean here = current != null && current.key.equals(death.server) && death.dim != null && death.dim.equals(dim);
                String link = "Show on map";
                float linkW = UxRender.width(UxRender.LIGHT12, link);
                float textW = w - 32 - (here ? linkW + 12 : 0);
                if (i > 0) {
                    UxRender.rect(x + 16, ry - 6, w - 32, 1, UxRender.alpha(UxRender.TEXT, 0.05F * a));
                }
                UxRender.textFit(UxRender.LIGHT14, x + 16, ry, death.cause, (int) textW, UxRender.alpha(UxRender.TEXT, 0.75F * a));
                String where = death.x + ", " + death.y + ", " + death.z + "  ·  " + dimName(death.dim) + "  ·  " + ago(death.at);
                UxRender.textFit(UxRender.LIGHT12, x + 16, ry + 18, where, (int) textW, UxRender.alpha(UxRender.TEXT, 0.4F * a));
                if (here) {
                    float lx = x + w - 16 - linkW;
                    boolean hovered = this.hover(lx - 4, ry, linkW + 8, 30);
                    UxRender.text(UxRender.LIGHT12, lx, ry + 9, link, UxRender.alpha(UxRender.ACCENT, (hovered ? 1.0F : 0.8F) * a));
                    this.hit(lx - 4, ry, linkW + 8, 30, () -> showOnMap(death.x, death.z));
                }
            }
        }

        private void activityCard(float x, float y, float w, float h, float e, float a) {
            soft(x, y, w, h, a);
            label(x, y, this.span == Span.SESSION ? "Activity per minute" : "Activity per day", a);
            double[] blocks;
            double[] metres;
            if (this.span == Span.SESSION) {
                List<float[]> minutes = StatsTracker.get().minutes();
                int n = minutes.size();
                blocks = new double[n];
                metres = new double[n];
                for (int i = 0; i < n; i++) {
                    blocks[i] = minutes.get(i)[0];
                    metres[i] = minutes.get(i)[1];
                }
            } else {
                blocks = column(this.days, 1);
                metres = column(this.days, 2);
            }
            float lx = x + w - 16;
            String distLabel = "distance";
            lx -= UxRender.width(UxRender.LIGHT12, distLabel);
            small(lx, y + 15, distLabel, 0.5F, a);
            UxRender.circle(lx - 7, y + 21, 3, UxRender.alpha(UxRender.GREEN, a));
            lx -= 20 + UxRender.width(UxRender.LIGHT12, "blocks");
            small(lx, y + 15, "blocks", 0.5F, a);
            UxRender.circle(lx - 7, y + 21, 3, UxRender.alpha(UxRender.ACCENT, a));
            if (blocks.length < 2 || max(blocks) <= 0 && max(metres) <= 0) {
                empty(x, y + 8, w, h, this.span == Span.SESSION ? "Fills in minute by minute" : "Fills in day by day", a);
                return;
            }
            float cy = y + 38;
            float ch = h - 52;
            if (this.span == Span.SESSION && blocks.length <= 30) {
                // a short session: a pair of soft bars per minute reads better than a two-point line
                this.bars(x + 16, cy, w - 32, ch, blocks, metres, e, a);
                return;
            }
            this.spark(x + 16, cy, w - 32, ch, metres, UxRender.GREEN, e, a);
            this.spark(x + 16, cy, w - 32, ch, blocks, UxRender.ACCENT, e, a);
        }

        private void serversCard(float x, float y, float w, float h, float a) {
            soft(x, y, w, h, a);
            label(x, y, "Servers and worlds", a);
            if (this.servers.isEmpty()) {
                empty(x, y + 8, w, h, "Join a world to start", a);
                return;
            }
            ServerStats current = StatsTracker.get().current();
            int rows = Math.min(this.servers.size(), (int) ((h - 40) / 20));
            for (int i = 0; i < rows; i++) {
                Map.Entry<ServerStats, Long> entry = this.servers.get(i);
                float ry = y + 38 + i * 20;
                boolean here = entry.getKey() == current;
                if (here) {
                    UxRender.circle(x + 20, ry + 7, 3, UxRender.alpha(UxRender.GREEN, a));
                }
                String time = entry.getValue() >= 1000L ? StatsTracker.formatTime(entry.getValue()) : "-";
                float timeW = UxRender.width(UxRender.LIGHT12, time);
                UxRender.textFit(UxRender.LIGHT14, x + 30, ry, entry.getKey().name, (int) (w - 30 - 26 - timeW), UxRender.alpha(UxRender.TEXT, (here ? 0.8F : 0.65F) * a));
                small(x + w - 16 - timeW, ry + 2, time, 0.5F, a);
            }
            if (this.servers.size() == 1 && rows == 1 && h > 80) {
                small(x + 30, y + 62, "Other servers and worlds show up here", 0.35F, a);
            }
        }

        // ---- drawing helpers ----

        /** A soft sparkline: a faint fill under a thin line, scaled to its own max, drawn up to {@code e}. */
        private void spark(float x, float y, float w, float h, double[] values, int color, float e, float a) {
            int n = values.length;
            if (n < 2) {
                return;
            }
            double max = Math.max(1.0E-6, max(values));
            float[] line = new float[n * 2];
            for (int i = 0; i < n; i++) {
                line[i * 2] = x + w * i / (n - 1);
                line[i * 2 + 1] = y + h - (float) (values[i] / max) * h * e;
            }
            for (int i = 0; i + 1 < n; i++) {
                float[] quad = {line[i * 2], y + h, line[i * 2], line[i * 2 + 1], line[i * 2 + 2], line[i * 2 + 3], line[i * 2 + 2], y + h};
                UxRender.convex(quad, UxRender.alpha(color, 0.08F * a));
            }
            UxRender.polyline(line, 1.6F, UxRender.alpha(color, 0.85F * a));
        }

        /** Paired bars per minute (blocks, distance), each series scaled to its own max; newest at the right. */
        private void bars(float x, float y, float w, float h, double[] blocks, double[] metres, float e, float a) {
            int slots = Math.max(8, blocks.length);
            float slot = w / slots;
            float bar = Math.max(2, Math.min(8, slot * 0.3F));
            double maxBlocks = Math.max(1.0E-6, max(blocks));
            double maxMetres = Math.max(1.0E-6, max(metres));
            UxRender.rect(x, y + h, w, 1, UxRender.alpha(UxRender.TEXT, 0.06F * a));
            for (int i = 0; i < blocks.length; i++) {
                float sx = x + w - (blocks.length - i) * slot + slot / 2;
                float bh = (float) (blocks[i] / maxBlocks) * h * e;
                float mh = (float) (metres[i] / maxMetres) * h * e;
                if (bh > 0.5F) {
                    UxRender.round(sx - bar - 1, y + h - bh, bar, bh, Math.min(bar / 2, bh / 2), UxRender.alpha(UxRender.ACCENT, 0.8F * a));
                }
                if (mh > 0.5F) {
                    UxRender.round(sx + 1, y + h - mh, bar, mh, Math.min(bar / 2, mh / 2), UxRender.alpha(UxRender.GREEN, 0.8F * a));
                }
            }
        }

        private static double[] column(double[][] rows, int index) {
            double[] out = new double[rows.length];
            for (int i = 0; i < rows.length; i++) {
                out[i] = rows[i][index];
            }
            return out;
        }

        private static double max(double[] values) {
            double max = 0.0;
            for (double v : values) {
                max = Math.max(max, v);
            }
            return max;
        }

        private static String dimName(String dim) {
            if (dim == null) {
                return "?";
            }
            return switch (dim) {
                case "minecraft:overworld" -> "Overworld";
                case "minecraft:the_nether" -> "Nether";
                case "minecraft:the_end" -> "End";
                default -> dim.substring(dim.indexOf(':') + 1);
            };
        }

        private static String ago(long at) {
            long minutes = Math.max(0L, (System.currentTimeMillis() - at) / 60_000L);
            if (minutes < 1) {
                return "just now";
            }
            if (minutes < 60) {
                return minutes + " m ago";
            }
            long hours = minutes / 60;
            return hours < 48 ? hours + " h ago" : hours / 24 + " d ago";
        }

        private static String clock(long at) {
            java.time.LocalTime time = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalTime();
            return String.format(Locale.ROOT, "%d:%02d", time.getHour(), time.getMinute());
        }

        /** Opens Jello Maps centred on a death in this dimension. */
        private static void showOnMap(int x, int z) {
            if (!UxScreens.openByName(UxScreens.MAPS)) {
                return;
            }
            SigmaScreenHost host = SigmaScreenHost.current();
            if (host != null && host.getRoot() instanceof MapsScreen maps) {
                maps.runThisOnDimensionUpdate(() -> {
                    MapFrame frame = maps.field21036.field20614;
                    frame.focus(x, z, frame.getHeightA() / 2);
                });
            }
        }
    }
}
