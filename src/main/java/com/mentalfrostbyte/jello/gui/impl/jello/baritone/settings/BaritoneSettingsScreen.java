package com.mentalfrostbyte.jello.gui.impl.jello.baritone.settings;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Checkbox;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.NavList;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.pathing.PathingSettings;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Every Baritone setting, generated from {@link PathingSettings}: a group list on the left (search and
 * "Changed only" above it), one group's rows on the right, or every match while searching. Rows follow the
 * SettingPanel idiom: name and description on the left, the control on the right (Checkbox for booleans,
 * a text field for numbers, colours and lists), a reset arrow when changed. "Reset to Sigma defaults" asks for
 * a second click. Saved when the screen closes.
 */
public class BaritoneSettingsScreen extends JelloCardScreen {
    public static final int WIDTH = 780;
    public static final int HEIGHT = 520;
    public static final int SIDEBAR = 220;
    private static final int ROW = 64;
    private static final long CONFIRM_MS = 3000L;

    private final @Nullable PathingSettings settings;
    private final TextField search;
    private final Checkbox changedOnly;
    private final NavList groups;
    private final TextButton resetAll;
    private ScrollableContentPanel rows;
    private List<String> shown = List.of();
    private long resetArmedAt;
    /** Last edit time, 0 when saved. Saves 1 s after the last change, so a close by any path keeps edits. */
    private static long dirtyAt;

    public BaritoneSettingsScreen() {
        super("BaritoneSettings", JelloText.t("pathing.screen.settings.title", "Baritone settings"), WIDTH, HEIGHT, SIDEBAR);
        this.settings = W2Services.pathing().settings();
        this.card.sidebarLabel = JelloText.t("pathing.screen.settings.sidebar", "Settings");
        this.card.subtitle = this.settings != null ? JelloText.t("pathing.screen.settings.count", "{0} settings", this.settings.all().size()) : null;
        int w = this.card.getWidthA();
        int h = this.card.getHeightA();

        this.card.addToList(new Labels(this.card));
        this.card.addToList(this.search = new TextField(this.card, "search", 20, 62, SIDEBAR - 40, 28, TextField.field20741, "", JelloText.t("pathing.screen.settings.search", "Search"),
                ResourceRegistry.JelloLightFont18));
        this.search.setRoundedThingy(false);
        this.card.addToList(this.changedOnly = new Checkbox(this.card, "changedOnly", 20, 102, 24, 24));
        List<String> titles = new ArrayList<>();
        for (PathingSettings.Group group : PathingSettings.Group.values()) {
            titles.add(groupTitle(group));
        }
        // Nine groups share what is left of the sidebar: 40 px rows on a full card, down to 26 on a short window.
        int rowHeight = Math.max(26, Math.min(40, (h - 136 - 12) / titles.size()));
        this.card.addToList(this.groups = new NavList(this.card, "groups", 0, 136, SIDEBAR, rowHeight, titles, 0, index -> this.search.setText("")));

        String back = "« " + JelloText.t("pathing.screen.common.hub", "Hub");
        add(this.card, new TextButton(this.card, "back", SIDEBAR - 24 - GuiUx.width(ResourceRegistry.JelloLightFont14, back), 30,
                GuiUx.width(ResourceRegistry.JelloLightFont14, back), 20, ColorHelper.field27961, back, ResourceRegistry.JelloLightFont14))
                .onClick((screen, button) -> { this.onClose(); AiScreens.openHub(); }); // B5-AI
        String reset = JelloText.t("pathing.screen.settings.resetDefaults", "Reset to Jello defaults");
        this.card.addToList(this.resetAll = new TextButton(this.card, "resetAll", w - 30 - GuiUx.width(ResourceRegistry.JelloLightFont18, reset) - 40, h - 44,
                GuiUx.width(ResourceRegistry.JelloLightFont18, reset) + 40, 24, new ColorHelper(JelloDraw.RED), reset, ResourceRegistry.JelloLightFont18));
        this.resetAll.onClick((screen, button) -> this.onResetAll());
        this.resetAll.setSelfVisible(this.settings != null);

        this.rows = new ScrollableContentPanel(this.card, "rows", SIDEBAR, 0, w - SIDEBAR, h - 64);
        this.card.addToList(this.rows);
    }

    @Override
    protected void onClose() {
        if (this.settings != null) {
            this.settings.save();
            dirtyAt = 0L;
        }
    }

    static void changed() {
        dirtyAt = System.currentTimeMillis();
    }

    private void onResetAll() {
        long now = System.currentTimeMillis();
        if (now - this.resetArmedAt < CONFIRM_MS && this.settings != null) {
            this.settings.resetToSigmaDefaults();
            this.settings.save();
            this.resetArmedAt = 0L;
            this.shown = List.of();
        } else {
            this.resetArmedAt = now;
        }
    }

    private List<PathingSettings.Entry> visible() {
        if (this.settings == null) {
            return List.of();
        }
        String query = this.search.getText().trim().toLowerCase(Locale.ROOT);
        PathingSettings.Group group = PathingSettings.Group.values()[this.groups.selected()];
        List<PathingSettings.Entry> entries = new ArrayList<>();
        for (PathingSettings.Entry entry : this.settings.all()) {
            boolean match = query.isEmpty() ? entry.group() == group
                    : entry.name().toLowerCase(Locale.ROOT).contains(query) || pretty(entry.name()).toLowerCase(Locale.ROOT).contains(query)
                    || entry.description() != null && entry.description().toLowerCase(Locale.ROOT).contains(query);
            if (match && (!this.changedOnly.method13703() || entry.isModified())) {
                entries.add(entry);
            }
        }
        return entries;
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        this.resetAll.setText(System.currentTimeMillis() - this.resetArmedAt < CONFIRM_MS ? JelloText.t("pathing.screen.settings.resetConfirm", "Click again to reset all") : JelloText.t("pathing.screen.settings.resetDefaults", "Reset to Jello defaults"));
        if (this.settings == null) {
            return;
        }
        if (dirtyAt > 0L && System.currentTimeMillis() - dirtyAt > 1000L) {
            this.settings.save();
            dirtyAt = 0L;
        }

        int[] changed = new int[PathingSettings.Group.values().length];
        for (PathingSettings.Entry entry : this.settings.all()) {
            if (entry.isModified()) {
                changed[entry.group().ordinal()]++;
            }
        }
        for (int i = 0; i < changed.length; i++) {
            this.groups.setBadge(i, changed[i] > 0 ? String.valueOf(changed[i]) : null);
        }

        List<PathingSettings.Entry> entries = this.visible();
        List<String> names = new ArrayList<>();
        for (PathingSettings.Entry entry : entries) {
            names.add(entry.name());
        }
        if (!names.equals(this.shown)) {
            this.shown = names;
            this.runThisOnDimensionUpdate(() -> this.rebuild(entries));
        }
    }

    private void rebuild(List<PathingSettings.Entry> entries) {
        int offset = this.rows.method13513();
        boolean sameView = this.rows.getButton().getChildren().size() == entries.size();
        this.card.removeChildren(this.rows);
        this.rows = new ScrollableContentPanel(this.card, "rows", SIDEBAR, 0, this.card.getWidthA() - SIDEBAR, this.card.getHeightA() - 64);
        this.rows.method13515(true);
        for (int i = 0; i < entries.size(); i++) {
            this.rows.addToList(new Row(this.rows.getButton(), "row" + i, 0, i * ROW, this.card.getWidthA() - SIDEBAR - 12, ROW, entries.get(i)));
        }
        this.rows.method13512(sameView ? offset : 0);
        this.card.addToList(this.rows);
    }

    /** A setting group's sidebar title, translated. */
    private static String groupTitle(PathingSettings.Group group) {
        return switch (group) {
            case MOVEMENT -> JelloText.t("pathing.screen.settings.group.movement", "Movement");
            case PATHFINDING -> JelloText.t("pathing.screen.settings.group.pathfinding", "Pathfinding");
            case RENDER -> JelloText.t("pathing.screen.settings.group.render", "Render & colours");
            case BUILDER -> JelloText.t("pathing.screen.settings.group.builder", "Builder");
            case ELYTRA -> JelloText.t("pathing.screen.settings.group.elytra", "Elytra");
            case CHAT -> JelloText.t("pathing.screen.settings.group.chat", "Chat & notifications");
            case MINING -> JelloText.t("pathing.screen.settings.group.mining", "Mining");
            case AUTOMATION -> JelloText.t("pathing.screen.settings.group.automation", "Explore, farm & follow");
            case CACHE -> JelloText.t("pathing.screen.settings.group.cache", "Cache & waypoints");
        };
    }

    /** "allowBreak" → "Allow break". */
    static String pretty(String name) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (i == 0) {
                out.append(Character.toUpperCase(c));
            } else if (Character.isUpperCase(c) && !Character.isUpperCase(name.charAt(i - 1))) {
                out.append(' ').append(Character.toLowerCase(c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** Sidebar labels and the empty / unavailable text; drawn under the widgets. */
    private class Labels extends Element {
        Labels(CustomGuiScreen parent) {
            super(parent, "labels", 0, 0, parent.getWidthA(), parent.getHeightA(), false);
        }

        @Override
        public void draw(float partialTicks) {
            GuiUx.text(ResourceRegistry.JelloLightFont18, this.xA + 52, this.yA + 114, JelloText.t("pathing.screen.settings.changedOnly", "Changed only"),
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.7F * partialTicks), FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
            int x = this.xA + SIDEBAR + 30;
            if (BaritoneSettingsScreen.this.settings == null) {
                JelloDraw.heading(x, this.yA + 25, JelloText.t("pathing.screen.settings.notAvailable", "Not available"), partialTicks);
                String reason = W2Services.pathing().unavailableReason();
                JelloDraw.note(x, this.yA + 62, reason != null ? reason : JelloText.t("pathing.screen.settings.noBackend", "The pathing backend has no settings"), partialTicks);
            } else if (BaritoneSettingsScreen.this.shown.isEmpty()) {
                JelloDraw.note(x, this.yA + 30, BaritoneSettingsScreen.this.changedOnly.method13703() ? JelloText.t("pathing.screen.settings.nothingChanged", "Nothing changed here") : JelloText.t("pathing.screen.settings.noMatch", "No setting matches"), partialTicks);
            }
            super.draw(partialTicks);
        }
    }

    /** One setting: name, description, control, reset arrow. */
    private static class Row extends Element {
        private static final int FIELD_W = 160;
        private final PathingSettings.Entry entry;
        private @Nullable Checkbox box;
        private @Nullable TextField field;
        private final TextButton reset;
        private boolean invalid;

        Row(CustomGuiScreen parent, String name, int x, int y, int width, int height, PathingSettings.Entry entry) {
            super(parent, name, x, y, width, height, false);
            this.entry = entry;
            int controlW;
            if (entry.kind() == PathingSettings.Kind.BOOLEAN) {
                controlW = 24;
                this.addToList(this.box = new Checkbox(this, "value", width - 30 - 24, (height - 24) / 2, 24, 24));
                this.box.method13705(Boolean.TRUE.equals(entry.value()), false);
                this.box.onPress(element -> {
                    entry.set(this.box.method13703());
                    changed();
                });
            } else {
                controlW = FIELD_W;
                this.addToList(this.field = new TextField(this, "value", width - 30 - FIELD_W, (height - 30) / 2, FIELD_W, 30, TextField.field20741,
                        entry.valueAsString(), JelloText.t("pathing.screen.settings.none", "none"), ResourceRegistry.JelloLightFont14));
                this.field.setRoundedThingy(false);
                this.field.addChangeListener(field -> {
                    this.invalid = !entry.setFromString(field.getText().trim());
                    if (!this.invalid) {
                        changed();
                    }
                });
            }
            this.addToList(this.reset = new TextButton(this, "reset", width - 30 - controlW - 14 - GuiUx.width(ResourceRegistry.JelloLightFont14, JelloText.t("pathing.screen.settings.reset", "Reset")), (height - 20) / 2,
                    GuiUx.width(ResourceRegistry.JelloLightFont14, JelloText.t("pathing.screen.settings.reset", "Reset")), 20, ColorHelper.field27961, JelloText.t("pathing.screen.settings.reset", "Reset"), ResourceRegistry.JelloLightFont14));
            this.reset.onClick((screen, button) -> {
                entry.reset();
                changed();
                this.invalid = false;
                if (this.box != null) {
                    this.box.method13705(Boolean.TRUE.equals(entry.value()), false);
                }
                if (this.field != null) {
                    this.field.setText(entry.valueAsString());
                }
            });
        }

        @Override
        public void updatePanelDimensions(int newHeight, int newWidth) {
            super.updatePanelDimensions(newHeight, newWidth);
            this.reset.setSelfVisible(this.entry.isModified());
        }

        @Override
        public void draw(float partialTicks) {
            int textW = this.widthA - 30 - FIELD_W - 70;
            if (this.entry.isModified()) {
                GuiUx.box((float) this.xA, (float) (this.yA + 14), 3.0F, (float) (this.heightA - 28), RenderUtil2.applyAlpha(JelloDraw.BLUE, partialTicks));
            }
            GuiUx.text(ResourceRegistry.JelloLightFont20, this.xA + 30, this.yA + 14,
                    JelloDraw.fit(ResourceRegistry.JelloLightFont20, pretty(this.entry.name()), textW), RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * partialTicks));
            String detail = this.invalid ? JelloText.t("pathing.screen.settings.invalid", "Not a valid {0}", kindName(this.entry.kind())) : this.entry.description();
            if (detail != null) {
                GuiUx.text(ResourceRegistry.JelloLightFont14, this.xA + 30, this.yA + 38,
                        JelloDraw.fit(ResourceRegistry.JelloLightFont14, detail, textW),
                        RenderUtil2.applyAlpha(this.invalid ? JelloDraw.RED : JelloDraw.TEXT, (this.invalid ? 0.9F : 0.5F) * partialTicks));
            }
            if (this.entry.kind() == PathingSettings.Kind.COLOR && this.entry.value() instanceof Integer rgb) {
                GuiUx.circle(this.xA + this.widthA - 30 - FIELD_W - 12, this.yA + this.heightA / 2.0F, 14.0F, RenderUtil2.applyAlpha(rgb | 0xFF000000, partialTicks));
            }
            JelloDraw.rule(this.xA + 30, this.yA + this.heightA - 1, this.widthA - 60, partialTicks);
            super.draw(partialTicks);
        }

        private static String kindName(PathingSettings.Kind kind) {
            return switch (kind) {
                case INT, LONG -> JelloText.t("pathing.screen.settings.kind.whole", "whole number");
                case FLOAT, DOUBLE -> JelloText.t("pathing.screen.settings.kind.number", "number");
                case COLOR -> JelloText.t("pathing.screen.settings.kind.colour", "colour (#rrggbb)");
                case BLOCK_LIST -> JelloText.t("pathing.screen.settings.kind.blocks", "block list");
                case ITEM_LIST -> JelloText.t("pathing.screen.settings.kind.items", "item list");
                case TEXT, BOOLEAN -> JelloText.t("pathing.screen.settings.kind.value", "value");
            };
        }
    }
}
