package com.mentalfrostbyte.jello.gui.impl.jello.b5screens;

import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.gui.ui6.vanilla.VanillaUi;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeFinder;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeMemory;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeText;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import com.mentalfrostbyte.compat.ScreenCompat;

/**
 * Trade Finder beside vanilla's trade screen (board 06, Jello 6 and Jello 5): a search field, this villager's trades,
 * the trades of the villagers you have seen (cheapest or nearest first), trades close to the search, and Show on Atlas /
 * Forget this one for the row picked. Vanilla's trade rows that match the search are outlined, the others dimmed.
 * <p>{@code mixin.b5screens.MerchantScreenMixin} moves the trade screen left by {@link #shift(int)} so the two sit in the
 * middle together. A screen too narrow for both keeps vanilla's layout and has no panel. Rows are worked out again only
 * when the search, the order or what {@link TradeMemory} holds changes, never per frame.
 */
public final class TradeFinderPanel {
    /** Board px per GUI unit: board 06 draws the trade screen 1.75 times its GUI size. */
    private static final float K = 1.0F / 1.75F;
    private static final int VANILLA_W = 276;
    private static final float WIDE = 410.0F * K;
    private static final float NARROWEST = 180.0F;
    private static final float GAP = 13.0F;
    private static final float MARGIN = 8.0F;
    private static final float PAD = 22.0F * K;
    private static final float TITLE = 26.0F * K;
    private static final float TITLE_LINE = TITLE * 1.2F;
    private static final float FIELD_H = 40.0F * K;
    private static final float FIELD_TEXT = 17.0F * K;
    private static final float LABEL = 12.0F * K;
    private static final float LABEL_LINE = LABEL * 1.2F;
    private static final float LABEL_ABOVE = 14.0F * K;
    private static final float LABEL_BELOW = 6.0F * K;
    private static final float ROW_H = 54.0F * K;
    private static final float NAME = 16.0F * K;
    private static final float SUB = 13.0F * K;
    private static final float ICON = 24.0F * K;
    private static final float PRICE_ICON = 18.0F * K;
    private static final float BUTTON_H = 36.0F * K;
    private static final float BUTTON_TEXT = 16.0F * K;
    private static final float BUTTONS_ABOVE = 22.0F * K;
    /** How far the place of a waypoint may be from a villager for the villager to take its name. */
    private static final double PLACE_RANGE = 128.0;
    private static final int CLOSE_ROWS = 3;
    private static final int MAX_QUERY = 40;

    private static boolean installed;
    private static @Nullable State state;

    private TradeFinderPanel() {
    }

    public static void install() {
        if (installed) {
            return;
        }
        installed = true;
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof MerchantScreen merchant && screen instanceof MerchantView view && view.sigma$shift() > 0) {
                attach(merchant, view, width, height);
            }
        });
    }

    /** How far the trade screen moves left for the panel at this screen width: 0 with no panel. */
    public static int shift(int width) {
        float w = panelWidth(width);
        return w <= 0.0F || !TradeFinder.active() ? 0 : Math.round((GAP + w) / 2.0F);
    }

    private static float panelWidth(int width) {
        float w = Math.min(WIDE, width - VANILLA_W - GAP - 2.0F * MARGIN);
        return w < NARROWEST ? 0.0F : w;
    }

    // ------------------------------------------------------------------------------------------------ state

    /** One row: a trade of a villager, as the panel shows it. */
    private record Row(UUID villager, int offer, ItemStack icon, String name, String sub, int price, boolean emeralds,
                       double distance, boolean here) {
        boolean same(@Nullable Row other) {
            return other != null && other.villager.equals(this.villager) && other.offer == this.offer;
        }
    }

    private record Section(String label, boolean chip, List<Row> rows, @Nullable String empty) {
        float height() {
            float rows = this.rows.isEmpty() && this.empty != null ? ROW_H * 0.7F : this.rows.size() * ROW_H;
            return LABEL_ABOVE + LABEL_LINE + LABEL_BELOW + rows;
        }
    }

    private record Hit(float x, float y, float w, float h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
        }
    }

    /** What the panel keeps while its trade screen is open, across a resize. */
    private static final class State {
        final MerchantScreen screen;
        String query = "";
        boolean typing;
        boolean nearest;
        float scroll;
        @Nullable Row selected;
        List<Section> sections = List.of();
        int builtVersion = -1;
        @Nullable String builtQuery;
        boolean builtNearest;
        @Nullable UUID builtOpen;
        final List<Hit> hits = new ArrayList<>();
        float listTop;
        float listBottom;
        float content;
        // vanilla's trade rows that match, worked out again when the search or the offers change
        @Nullable String matchQuery;
        @Nullable MerchantOffers matchOffers;
        int matchSize = -1;
        boolean[] matches = new boolean[0];

        State(MerchantScreen screen) {
            this.screen = screen;
        }
    }

    private static void attach(MerchantScreen screen, MerchantView view, int width, int height) {
        State s = state != null && state.screen == screen ? state : null;
        if (s == null) {
            // A new trade screen: its villager is known once its offers come, just after this.
            s = new State(screen);
            TradeMemory.closed();
        }
        state = s;
        State panelState = s;
        int leftPos = (width - 2 * view.sigma$shift() - VANILLA_W) / 2;
        float x = leftPos + VANILLA_W + GAP;
        float w = panelWidth(width);
        Panel panel = new Panel(panelState, Math.round(x), Math.round(w));
        Screens.getWidgets(screen).add(panel);
        ScreenCompat.afterExtract(screen).register((s2, graphics, mouseX, mouseY, delta) -> outlineVanillaRows(panelState, view, graphics));
        ScreenMouseEvents.allowMouseScroll(screen).register((s2, mouseX, mouseY, scrollX, scrollY) -> {
            if (mouseX >= panel.getX() && mouseX < panel.getX() + panel.getWidth() && mouseY >= panelState.listTop
                    && mouseY < panelState.listBottom) {
                panelState.scroll = clampScroll(panelState, panelState.scroll - (float) scrollY * ROW_H);
                return false;
            }
            return true;
        });
    }

    private static float clampScroll(State s, float scroll) {
        float max = Math.max(0.0F, s.content - (s.listBottom - s.listTop));
        return Math.max(0.0F, Math.min(max, scroll));
    }

    // ------------------------------------------------------------------------------------------------ rows

    private static void rebuildIfChanged(State s) {
        UUID open = TradeMemory.open();
        if (s.builtVersion == TradeMemory.version() && s.query.equals(s.builtQuery) && s.nearest == s.builtNearest
                && Objects.equals(open, s.builtOpen)) {
            return;
        }
        // a new search or order picks its first result; a forget or a new trade keeps the pick if it is still there
        boolean newList = s.builtQuery != null && (!s.query.trim().equals(s.builtQuery.trim()) || s.nearest != s.builtNearest);
        s.builtVersion = TradeMemory.version();
        s.builtQuery = s.query;
        s.builtNearest = s.nearest;
        s.builtOpen = open;
        s.sections = build(s.query.trim(), s.nearest, open);
        Row keep = null;
        Row first = null;
        for (Section section : s.sections) {
            for (Row row : section.rows()) {
                if (!newList && row.same(s.selected)) {
                    keep = row;
                }
                if (first == null && !row.here()) {
                    first = row;
                }
            }
        }
        s.selected = keep != null ? keep : first;
        s.scroll = 0.0F;
    }

    private static List<Section> build(String query, boolean nearest, @Nullable UUID open) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 from = mc.player != null ? mc.player.position() : Vec3.ZERO;
        ResourceKey<Level> dimension = mc.level != null ? mc.level.dimension() : Level.OVERWORLD;
        long now = System.currentTimeMillis();
        List<Section> sections = new ArrayList<>();
        List<Row> matched = new ArrayList<>();
        Comparator<Row> order = nearest
                ? Comparator.comparingDouble(Row::distance).thenComparing(row -> !row.emeralds()).thenComparingInt(Row::price)
                : Comparator.<Row, Boolean>comparing(row -> !row.emeralds()).thenComparingInt(Row::price).thenComparingDouble(Row::distance);

        TradeMemory.Seen mine = open != null ? TradeMemory.get(open) : null;
        if (mine != null) {
            List<Row> rows = new ArrayList<>();
            for (int i = 0; i < mine.offers().size(); i++) {
                TradeMemory.Offer offer = mine.offers().get(i);
                if (query.isEmpty() || matches(query, offer.result())) {
                    rows.add(row(mine, i, true, costLine(offer), 0.0));
                }
            }
            matched.addAll(rows);
            if (!rows.isEmpty()) {
                sections.add(new Section(JelloText.t("b5screens.trades.thisVillager", "This {0}", mine.professionName()), false, rows, null));
            }
        }

        List<TradeMemory.Seen> others = new ArrayList<>();
        for (TradeMemory.Seen seen : TradeMemory.all()) {
            if (!seen.id().equals(open)) {
                others.add(seen);
            }
        }
        List<Row> seenRows = new ArrayList<>();
        for (TradeMemory.Seen seen : others) {
            double distance = seen.dimension().equals(dimension) ? from.distanceTo(Vec3.atCenterOf(seen.pos())) : Double.MAX_VALUE;
            String sub = TradeText.where(seen.professionName(), place(seen), distance == Double.MAX_VALUE ? dimensionName(seen.dimension())
                    : TradeText.distance(distance), TradeText.age(now - seen.seenAt()));
            for (int i = 0; i < seen.offers().size(); i++) {
                if (query.isEmpty() || matches(query, seen.offers().get(i).result())) {
                    seenRows.add(row(seen, i, false, sub, distance));
                }
            }
        }
        seenRows.sort(order);
        matched.addAll(seenRows);
        String empty = null;
        if (seenRows.isEmpty()) {
            empty = query.isEmpty() || others.isEmpty()
                    ? JelloText.t("b5screens.trades.noneSeen", "Villagers whose trades you open show up here.")
                    : JelloText.t("b5screens.trades.noneSells", "No one else you have seen sells that.");
        }
        sections.add(new Section(JelloText.t("b5screens.trades.seen", "Villagers you have seen · {0}", others.size()), true, seenRows, empty));

        if (!query.isEmpty() && !matched.isEmpty()) {
            Set<Item> kinds = new HashSet<>();
            for (Row row : matched) {
                kinds.add(row.icon().getItem());
            }
            List<Row> close = new ArrayList<>();
            for (TradeMemory.Seen seen : others) {
                double distance = seen.dimension().equals(dimension) ? from.distanceTo(Vec3.atCenterOf(seen.pos())) : Double.MAX_VALUE;
                for (int i = 0; i < seen.offers().size(); i++) {
                    ItemStack result = seen.offers().get(i).result();
                    if (kinds.contains(result.getItem()) && !matches(query, result)) {
                        String sub = TradeText.where(seen.professionName(), place(seen), distance == Double.MAX_VALUE
                                ? dimensionName(seen.dimension()) : TradeText.distance(distance), TradeText.age(now - seen.seenAt()));
                        close.add(row(seen, i, false, sub, distance));
                    }
                }
            }
            close.sort(order);
            if (!close.isEmpty()) {
                sections.add(new Section(JelloText.t("b5screens.trades.close", "Close to it"), false,
                        List.copyOf(close.subList(0, Math.min(CLOSE_ROWS, close.size()))), null));
            }
        }
        return sections;
    }

    private static Row row(TradeMemory.Seen seen, int index, boolean here, String sub, double distance) {
        TradeMemory.Offer offer = seen.offers().get(index);
        ItemStack a = offer.costA();
        ItemStack b = offer.costB();
        int price;
        boolean emeralds;
        if (a.is(Items.EMERALD) || b.is(Items.EMERALD)) {
            price = (a.is(Items.EMERALD) ? a.getCount() : 0) + (b.is(Items.EMERALD) ? b.getCount() : 0);
            emeralds = true;
        } else {
            price = a.getCount();
            emeralds = false;
        }
        return new Row(seen.id(), index, offer.result(), name(offer.result()), sub, price, emeralds, distance, here);
    }

    /** "Mending", "Unbreaking III" for a book; the item's own name for anything else. */
    private static String name(ItemStack result) {
        ItemEnchantments stored = result.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
        if (stored.isEmpty()) {
            return result.getHoverName().getString();
        }
        StringBuilder names = new StringBuilder();
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : stored.entrySet()) {
            if (!names.isEmpty()) {
                names.append(", ");
            }
            names.append(Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString());
        }
        return names.toString();
    }

    private static boolean matches(String query, ItemStack result) {
        return TradeText.matches(query, name(result) + " " + result.getHoverName().getString());
    }

    /** "9 emeralds and a book". */
    private static String costLine(TradeMemory.Offer offer) {
        return TradeText.cost(part(offer.costA()), offer.costB().isEmpty() ? null : part(offer.costB()));
    }

    private static String part(ItemStack stack) {
        return TradeText.part(stack.getCount(), stack.getHoverName().getString(), stack.is(Items.EMERALD));
    }

    /** The name of the nearest waypoint around the villager ("town hall"), or null. */
    private static @Nullable String place(TradeMemory.Seen seen) {
        Waypoint best = null;
        double bestDistance = PLACE_RANGE * PLACE_RANGE;
        for (Waypoint waypoint : WaypointStore.current().inDimension(seen.dimension())) {
            if (waypoint.type() != Waypoint.Type.MANUAL) {
                continue;
            }
            double distance = waypoint.pos().distSqr(seen.pos());
            if (distance < bestDistance) {
                best = waypoint;
                bestDistance = distance;
            }
        }
        return best != null ? best.name() : null;
    }

    private static String dimensionName(ResourceKey<Level> dimension) {
        if (dimension == Level.OVERWORLD) {
            return JelloText.t("b5screens.recap.overworld", "Overworld");
        } else if (dimension == Level.NETHER) {
            return JelloText.t("b5screens.recap.nether", "The Nether");
        } else if (dimension == Level.END) {
            return JelloText.t("b5screens.recap.end", "The End");
        }
        return dimension.identifier().getPath();
    }

    private static void showOnAtlas(Row row) {
        TradeMemory.Seen seen = TradeMemory.get(row.villager());
        if (seen != null) {
            AtlasEntry.show(seen.dimension(), seen.pos().getX() + 0.5, seen.pos().getZ() + 0.5);
        }
    }

    // ------------------------------------------------------------------------------------------------ drawing

    private record Style(boolean six, Ui6Font font, int card, float cardRadius, int ink, int sub, int label, int field,
                         float fieldRadius, int fieldBorder, int chip, int chipText, float chipRadius, int here, float hereRadius,
                         int picked, int line, int ghost, float buttonRadius) {
        static Style now() {
            return VanillaUi.six()
                    ? new Style(true, Ui6Context.medium(), 0xFFFFFFFF, 14.0F * K, 0xFF1B1E23, 0xFF9AA1AC, 0xFF9AA1AC, 0xFFEEF0F3,
                    10.0F * K, 0, 0xFFEEF0F3, 0xFF3A3F47, 8.0F * K, 0xFFE4F0FD, 8.0F * K, 0xFFF5F6F8, 0x0F000000, 0xFFEEF0F3, 18.0F * K)
                    : new Style(false, Ui6Context.light(), 0xFFFEFEFE, 6.0F * K, 0xFF010101, 0xFF9AA1AC, 0xFF888888, 0xFFF0F0F0,
                    6.0F * K, 0x1F000000, 0, 0xFF555555, 0.0F, 0xFFE8F2FE, 0.0F, 0xFFF5F5F5, 0x1A000000, 0xFFF0F0F0, 5.0F * K);
        }
    }

    /** The panel: one widget, so clicks and typing reach it through the screen as they reach vanilla's own. */
    private static final class Panel extends AbstractWidget {
        private final State s;

        Panel(State s, int x, int w) {
            super(x, 0, w, 0, Component.literal("Trade Finder"));
            this.s = s;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
            int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float delta = graphics.partialTicks();
            rebuildIfChanged(this.s);
            Screen screen = this.s.screen;
            float listHeight = 0.0F;
            for (Section section : this.s.sections) {
                listHeight += section.height();
            }
            float natural = PAD + TITLE_LINE + 12.0F * K + FIELD_H + listHeight + BUTTONS_ABOVE + BUTTON_H + PAD;
            float h = Math.min(natural, screen.height - 2.0F * MARGIN);
            float x0 = this.getX();
            float w = this.getWidth();
            float y0 = Math.round((screen.height - h) / 2.0F);
            this.setY((int) y0);
            this.setHeight((int) Math.ceil(h));
            this.s.content = listHeight;
            this.s.listTop = y0 + PAD + TITLE_LINE + 12.0F * K + FIELD_H;
            this.s.listBottom = y0 + h - PAD - BUTTON_H - BUTTONS_ABOVE;
            this.s.scroll = clampScroll(this.s, this.s.scroll);
            this.s.hits.clear();
            Style style = Style.now();
            VanillaUi.draw(graphics, c -> this.draw(c, style, x0, y0, w, h, mouseX, mouseY));
        }

        private void draw(Ui6Canvas c, Style st, float x0, float y0, float w, float h, int mouseX, int mouseY) {
            State s = this.s;
            c.shadow(x0, y0, w, h, st.cardRadius(), new ShadowStyle(0.0F, 2.0F * K, 20.0F * K, 0.0F, 0x38000000));
            c.roundRect(x0, y0, w, h, st.cardRadius(), st.card());
            float left = x0 + PAD;
            float inner = w - 2.0F * PAD;

            // Title and search field.
            c.text(st.font(), JelloText.t("b5screens.trades.title", "Trade Finder"), left, y0 + PAD, TITLE, st.ink(), Ui6Canvas.Align.LEFT);
            float fy = y0 + PAD + TITLE_LINE + 12.0F * K;
            c.roundRect(left, fy, inner, FIELD_H, st.fieldRadius(), st.field(), st.fieldBorder() != 0 ? K : 0.0F, st.fieldBorder());
            float iconR = 8.0F * K;
            float iconX = left + 14.0F * K + iconR;
            float mid = fy + FIELD_H / 2.0F;
            c.ring(iconX - 1.0F * K, mid - 1.0F * K, iconR - 1.0F * K, 2.0F * K, 0xFF9AA1AC);
            c.line(iconX + 4.0F * K, mid + 4.0F * K, iconX + 8.0F * K, mid + 8.0F * K, 2.0F * K, 0xFF9AA1AC);
            float textX = iconX + iconR + 10.0F * K;
            float textW = left + inner - 10.0F * K - textX;
            String shown = s.query.isEmpty() ? JelloText.t("b5screens.trades.search", "Search trades") : s.query;
            float textTop = mid - c.lineHeight(st.font(), FIELD_TEXT) / 2.0F;
            String fitted = s.query.isEmpty() ? c.fit(st.font(), shown, FIELD_TEXT, textW) : tail(c, st.font(), shown, textW);
            float typed = c.text(st.font(), fitted, textX, textTop, FIELD_TEXT, s.query.isEmpty() ? 0xFF9AA1AC : st.ink(), Ui6Canvas.Align.LEFT);
            if (s.typing && System.currentTimeMillis() / 500L % 2L == 0L) {
                float caretX = s.query.isEmpty() ? textX : textX + c.textWidth(st.font(), fitted, FIELD_TEXT);
                c.rect(caretX + 0.5F, textTop, 0.75F, c.lineHeight(st.font(), FIELD_TEXT), st.ink());
            }
            s.hits.add(new Hit(left, fy, inner, FIELD_H, () -> s.typing = true));

            // The list.
            c.push();
            c.clip(x0, s.listTop, w, s.listBottom - s.listTop);
            float y = s.listTop - s.scroll;
            for (Section section : s.sections) {
                y += LABEL_ABOVE;
                c.text(st.font(), section.label().toUpperCase(Locale.ROOT), left, y, LABEL, st.label(), Ui6Canvas.Align.LEFT);
                if (section.chip()) {
                    this.chip(c, st, left + inner, y + LABEL_LINE / 2.0F, mouseX, mouseY);
                }
                y += LABEL_LINE + LABEL_BELOW;
                if (section.rows().isEmpty() && section.empty() != null) {
                    c.text(st.font(), c.fit(st.font(), section.empty(), SUB, inner), left + 4.0F * K, y + 6.0F * K, SUB, st.sub(),
                            Ui6Canvas.Align.LEFT);
                    y += ROW_H * 0.7F;
                }
                for (Row row : section.rows()) {
                    this.row(c, st, row, left, y, inner, mouseX, mouseY);
                    y += ROW_H;
                }
            }
            c.pop();
            if (s.content > s.listBottom - s.listTop) {
                float track = s.listBottom - s.listTop;
                float thumb = Math.max(12.0F, track * track / s.content);
                float at = s.listTop + (track - thumb) * (s.scroll / (s.content - track));
                c.roundRect(x0 + w - PAD / 2.0F - 1.0F, at, 2.0F, thumb, 1.0F, 0x33000000);
            }

            // Show on Atlas and Forget this one, for the row picked.
            float by = y0 + h - PAD - BUTTON_H;
            Row picked = s.selected;
            float bx = this.button(c, st, JelloText.t("b5screens.trades.showOnAtlas", "Show on Atlas"), true, picked != null, left, by,
                    mouseX, mouseY, () -> {
                        if (s.selected != null) {
                            showOnAtlas(s.selected);
                        }
                    });
            this.button(c, st, JelloText.t("b5screens.trades.forget", "Forget this one"), false, picked != null, bx + 10.0F * K, by,
                    mouseX, mouseY, () -> {
                        if (s.selected != null) {
                            TradeMemory.forget(s.selected.villager());
                        }
                    });
        }

        private void chip(Ui6Canvas c, Style st, float right, float mid, int mouseX, int mouseY) {
            String label = this.s.nearest ? JelloText.t("b5screens.trades.nearest", "Nearest") : JelloText.t("b5screens.trades.cheapest", "Cheapest");
            float size = 13.0F * K;
            float arrowW = c.textWidth(st.font(), "›", size);
            float labelW = c.textWidth(st.font(), label, size);
            float pad = st.six() ? 10.0F * K : 4.0F * K;
            float w = (st.six() ? 10.0F * K : 0.0F) + labelW + 8.0F * K + arrowW + pad;
            float h = 22.0F * K;
            float x = right - w;
            float y = mid - h / 2.0F;
            boolean lit = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
            if (st.chip() != 0) {
                c.roundRect(x, y, w, h, st.chipRadius(), lit ? mix(st.chip(), 0xFF000000, 0.05F) : st.chip());
            }
            float tx = x + (st.six() ? 10.0F * K : 0.0F);
            float ty = mid - c.lineHeight(st.font(), size) / 2.0F;
            c.text(st.font(), label, tx, ty, size, st.chipText(), Ui6Canvas.Align.LEFT);
            c.text(st.font(), "›", tx + labelW + 8.0F * K, ty, size, 0xFF9AA1AC, Ui6Canvas.Align.LEFT);
            if (y + h > this.s.listTop && y < this.s.listBottom) {
                this.s.hits.add(new Hit(x, Math.max(y, this.s.listTop), w, Math.min(y + h, this.s.listBottom) - Math.max(y, this.s.listTop),
                        () -> this.s.nearest = !this.s.nearest));
            }
        }

        private void row(Ui6Canvas c, Style st, Row row, float x, float y, float w, int mouseX, int mouseY) {
            State s = this.s;
            boolean visible = y + ROW_H > s.listTop && y < s.listBottom;
            boolean lit = visible && mouseX >= x && mouseX < x + w && mouseY >= Math.max(y, s.listTop) && mouseY < Math.min(y + ROW_H, s.listBottom);
            if (row.here()) {
                c.roundRect(x, y, w, ROW_H - K, st.hereRadius(), st.here());
            } else if (row.same(s.selected)) {
                c.roundRect(x, y, w, ROW_H - K, st.hereRadius(), st.picked());
            } else if (lit) {
                c.roundRect(x, y, w, ROW_H - K, st.hereRadius(), st.picked() & 0x80FFFFFF);
            }
            if (!row.here()) {
                c.rect(x, y + ROW_H - K, w, K, st.line());
            }
            float pad = 4.0F * K;
            float mid = y + ROW_H / 2.0F;
            c.item(row.icon(), x + pad, mid - ICON / 2.0F, ICON, false);
            // price on the right: the number, then an emerald (or what the villager wants)
            float right = x + w - pad;
            ItemStack priceIcon = row.emeralds() ? new ItemStack(Items.EMERALD) : priceItem(row);
            c.item(priceIcon, right - PRICE_ICON, mid - PRICE_ICON / 2.0F, PRICE_ICON, false);
            String price = Integer.toString(row.price());
            float priceW = c.textWidth(st.font(), price, NAME);
            float priceX = right - PRICE_ICON - 3.0F * K - priceW;
            c.text(st.font(), price, priceX, mid - c.lineHeight(st.font(), NAME) / 2.0F, NAME, st.ink(), Ui6Canvas.Align.LEFT);
            float textX = x + pad + ICON + 10.0F * K;
            float textW = priceX - 10.0F * K - textX;
            float nameLine = NAME * 1.2F;
            float subLine = SUB * 1.2F;
            float top = mid - (nameLine + subLine) / 2.0F;
            c.text(st.font(), c.fit(st.font(), row.name(), NAME, textW), textX, top, NAME, st.ink(), Ui6Canvas.Align.LEFT);
            c.text(st.font(), c.fit(st.font(), row.sub(), SUB, textW), textX, top + nameLine, SUB, st.sub(), Ui6Canvas.Align.LEFT);
            if (visible) {
                float hy = Math.max(y, s.listTop);
                s.hits.add(new Hit(x, hy, w, Math.min(y + ROW_H, s.listBottom) - hy, () -> s.selected = row));
            }
        }

        private ItemStack priceItem(Row row) {
            TradeMemory.Seen seen = TradeMemory.get(row.villager());
            return seen != null && row.offer() < seen.offers().size() ? seen.offers().get(row.offer()).costA() : ItemStack.EMPTY;
        }

        /** Draws one of the panel's buttons and returns its right edge. */
        private float button(Ui6Canvas c, Style st, String label, boolean primary, boolean active, float x, float y, int mouseX, int mouseY,
                             Runnable action) {
            float w = c.textWidth(st.font(), label, BUTTON_TEXT) + 36.0F * K;
            boolean lit = active && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + BUTTON_H;
            c.push();
            c.opacity(active ? 1.0F : 0.45F);
            int fill = primary ? GuiUx.accent() : st.ghost();
            if (lit) {
                fill = primary ? mix(fill, 0xFFFFFFFF, 0.12F) : mix(fill, 0xFF000000, 0.06F);
            }
            c.roundRect(x, y, w, BUTTON_H, Math.min(st.buttonRadius(), BUTTON_H / 2.0F), fill);
            c.text(st.font(), label, x + w / 2.0F, y + (BUTTON_H - c.lineHeight(st.font(), BUTTON_TEXT)) / 2.0F, BUTTON_TEXT,
                    primary ? 0xFFFFFFFF : st.ink(), Ui6Canvas.Align.CENTER);
            c.pop();
            if (active) {
                this.s.hits.add(new Hit(x, y, w, BUTTON_H, action));
            }
            return x + w;
        }

        // ------------------------------------------------------------------------------------------------ input

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (!this.isMouseOver(event.x(), event.y())) {
                this.s.typing = false;
                return false;
            }
            if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
                return true;
            }
            this.s.typing = false;
            for (Hit hit : List.copyOf(this.s.hits)) {
                if (hit.contains(event.x(), event.y())) {
                    hit.action().run();
                    if (!this.s.typing) {
                        this.playDownSound(Minecraft.getInstance().getSoundManager());
                    }
                    break;
                }
            }
            return true;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            State s = this.s;
            if (!s.typing || event.isEscape()) {
                return false;
            }
            if (event.isConfirmation()) {
                s.typing = false;
            } else if (event.key() == InputConstants.KEY_BACKSPACE && !s.query.isEmpty()) {
                if (event.hasControlDownWithQuirk()) {
                    String trimmed = s.query.stripTrailing();
                    int space = trimmed.lastIndexOf(' ');
                    s.query = space < 0 ? "" : trimmed.substring(0, space + 1);
                } else {
                    s.query = s.query.substring(0, s.query.offsetByCodePoints(s.query.length(), -1));
                }
            } else if (event.isPaste()) {
                String pasted = Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("[\\r\\n\\t]+", " ");
                s.query = limit(s.query + pasted);
            } else if (event.isSelectAll() || event.isCut()) {
                if (event.isCut()) {
                    Minecraft.getInstance().keyboardHandler.setClipboard(s.query);
                }
                s.query = "";
            }
            // Every other key belongs to the field while typing: E must not close the screen, a number not swap a slot.
            return true;
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            if (!this.s.typing || !event.isAllowedChatCharacter()) {
                return false;
            }
            this.s.query = limit(this.s.query + event.codepointAsString());
            return true;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, Component.literal(JelloText.t("b5screens.trades.title", "Trade Finder")));
        }
    }

    private static String limit(String query) {
        return query.length() > MAX_QUERY ? query.substring(0, MAX_QUERY) : query;
    }

    /** The end of what was typed, when it no longer fits: the caret stays in view. */
    private static String tail(Ui6Canvas c, Ui6Font font, String text, float maxWidth) {
        String shown = text;
        while (shown.length() > 1 && c.textWidth(font, shown, FIELD_TEXT) > maxWidth) {
            shown = shown.substring(1);
        }
        return shown;
    }

    private static int mix(int a, int b, float t) {
        int ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
        int br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
        return a & 0xFF000000 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
    }

    // ------------------------------------------------------------------------------------------------ vanilla's trade rows

    /** Outlines vanilla's trade rows that match the search in the accent and dims the others, as the board. */
    private static void outlineVanillaRows(State s, MerchantView view, GuiGraphicsExtractor graphics) {
        String query = s.query.trim();
        if (query.isEmpty()) {
            return;
        }
        MerchantScreen screen = s.screen;
        MerchantOffers offers = screen.getMenu().getOffers();
        if (offers.isEmpty()) {
            return;
        }
        if (!query.equals(s.matchQuery) || offers != s.matchOffers || offers.size() != s.matchSize) {
            s.matchQuery = query;
            s.matchOffers = offers;
            s.matchSize = offers.size();
            s.matches = new boolean[offers.size()];
            for (int i = 0; i < offers.size(); i++) {
                MerchantOffer offer = offers.get(i);
                s.matches[i] = matches(query, offer.getResult());
            }
        }
        ScrollableLayout area = view.sigma$tradeArea();
        if (area == null) {
            return;
        }
        // The rows are the list's buttons, one per offer in order, where they are drawn (scrolled by the pixel).
        List<AbstractWidget> rows = new ArrayList<>();
        area.visitWidgets(list -> {
            if (list instanceof ContainerEventHandler container) {
                for (GuiEventListener child : container.children()) {
                    if (child instanceof AbstractWidget row) {
                        rows.add(row);
                    }
                }
            }
        });
        int accent = GuiUx.accent();
        VanillaUi.draw(graphics, c -> {
            // Rows scrolled half out of the list are cut at its edges, as vanilla cuts them; the outline may reach 2 past.
            c.clip(0.0F, area.getY() - 2.0F, screen.width, area.getHeight() + 4.0F);
            for (int i = 0; i < rows.size() && i < s.matches.length; i++) {
                AbstractWidget row = rows.get(i);
                if (row.getY() + row.getHeight() <= area.getY() || row.getY() >= area.getY() + area.getHeight()) {
                    continue;
                }
                float rx = row.getX(), ry = row.getY(), rw = row.getWidth(), rh = row.getHeight();
                if (s.matches[i]) {
                    c.roundRect(rx - 0.5F, ry - 0.5F, rw + 1.0F, rh + 1.0F, 0.0F, 0, 1.75F, accent);
                } else {
                    c.rect(rx, ry, rw, rh, 0x8CC6C6C6);
                }
            }
        });
    }
}
