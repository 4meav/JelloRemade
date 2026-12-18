package com.mentalfrostbyte.jello.gui.base.elements.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.Block;
import org.newdawn.slick.TrueTypeFont;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Searchable multi-select list for block, item and entity-type list settings (new in the port; the old client only had
 * the item-grid {@link Picker}). Same frame as {@link Picker} (search field on top, scroll view below); the rows use the
 * ClickGUI module-list look: a selected entry is a blue row with light text, like an enabled module. Each row has a
 * 16 px item icon (blocks: their item, entity types: their spawn egg) and the translated name.
 * <p>With an empty search the selected entries come first, then the rest by name. A search keeps the entries whose name
 * starts with the text, then those whose name or id contains it.
 */
public class RegistryPicker<T> extends Element {
    public static final int ROW = 28;
    private static final int ICON = 16;
    private static final int TEXT_INDENT = 32;
    static final TrueTypeFont ROW_FONT = ResourceRegistry.JelloLightFont18;

    public record Entry<T>(T value, String name, String id, ItemStack icon) {
    }

    private final List<Entry<T>> entries;
    private final List<T> selected = new ArrayList<>();
    private final TextField search;
    private ScrollableContentPanel list;

    public RegistryPicker(CustomGuiScreen parent, String name, int x, int y, int width, int height, List<Entry<T>> entries, List<T> selected) {
        super(parent, name, x, y, width, height, false);
        this.entries = entries;
        this.selected.addAll(selected);
        this.addToList(this.search = new TextField(this, "textbox", 0, 0, width, 32, TextField.field20741, "", JelloText.t("screens.picker.search", "Search..."), ResourceRegistry.JelloLightFont14));
        this.search.setFont(ResourceRegistry.JelloLightFont18);
        this.search.addChangeListener(field -> this.rebuild(this.search.getText()));
        this.rebuild("");
    }

    /** Every entry of a block, item or entity-type registry (air excluded), sorted by name. */
    public static <T> List<Entry<T>> entries(Registry<T> registry) {
        List<Entry<T>> result = new ArrayList<>();
        for (T value : registry) {
            Identifier id = registry.getKey(value);
            if (id == null || value == Items.AIR || value instanceof Block block && block.defaultBlockState().isAir()) {
                continue;
            }

            result.add(new Entry<>(value, displayName(value, id), id.toString(), icon(value)));
        }

        result.sort(Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    private static String displayName(Object value, Identifier id) {
        if (value instanceof Block block) {
            return block.getName().getString();
        } else if (value instanceof Item item) {
            return item.getName(item.getDefaultInstance()).getString();
        } else if (value instanceof EntityType<?> type) {
            return type.getDescription().getString();
        }
        return id.getPath();
    }

    private static ItemStack icon(Object value) {
        if (value instanceof Block block) {
            Item item = block.asItem();
            return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
        } else if (value instanceof Item item) {
            return new ItemStack(item);
        } else if (value instanceof EntityType<?> type) {
            return SpawnEggItem.byId(type).map(holder -> new ItemStack(holder.value())).orElse(ItemStack.EMPTY);
        }
        return ItemStack.EMPTY;
    }

    public List<T> getSelected() {
        return this.selected;
    }

    /** Replaces the selection (a profile or config load); does nothing when it is unchanged. */
    public void setSelected(List<T> values) {
        if (!this.selected.equals(values)) {
            this.selected.clear();
            this.selected.addAll(values);
            this.rebuild(this.search.getText());
        }
    }

    private List<Entry<T>> visibleEntries(String query) {
        String text = query.toLowerCase(Locale.ROOT).trim();
        List<Entry<T>> result = new ArrayList<>();
        if (text.isEmpty()) {
            for (Entry<T> entry : this.entries) {
                if (this.selected.contains(entry.value())) {
                    result.add(entry);
                }
            }
            for (Entry<T> entry : this.entries) {
                if (!this.selected.contains(entry.value())) {
                    result.add(entry);
                }
            }
            return result;
        }

        for (Entry<T> entry : this.entries) {
            if (entry.name().toLowerCase(Locale.ROOT).startsWith(text)) {
                result.add(entry);
            }
        }
        for (Entry<T> entry : this.entries) {
            if (!result.contains(entry) && (entry.name().toLowerCase(Locale.ROOT).contains(text) || entry.id().contains(text))) {
                result.add(entry);
            }
        }
        return result;
    }

    private void rebuild(String query) {
        this.runThisOnDimensionUpdate(() -> {
            if (this.list != null) {
                this.removeChildren(this.list);
            }

            this.addToList(this.list = new ScrollableContentPanel(this, "scrollview", 0, 40, this.widthA, this.heightA - 40));
            int y = 0;
            for (Entry<T> entry : this.visibleEntries(query)) {
                Row row = new Row(this.list.getButton(), "row" + entry.id(), 0, y, this.widthA, ROW, entry);
                this.list.addToList(row);
                y += ROW;
            }
        });
    }

    private void toggle(Entry<T> entry, Row row) {
        if (!this.selected.remove(entry.value())) {
            this.selected.add(entry.value());
        }
        row.style(this.selected.contains(entry.value()));
        this.callUIHandlers();
    }

    static ColorHelper rowColors(boolean selected) {
        int clear = RenderUtil2.applyAlpha(-3487030, 0.0F);
        return new ColorHelper(!selected ? 1895167477 : -14047489, !selected ? clear : -14042881)
                .setTextColor(!selected ? ClientColors.DEEP_TEAL.getColor() : ClientColors.LIGHT_GREYISH_BLUE.getColor())
                .method19412(FontSizeAdjust.field14488);
    }

    static String fit(String text, int width) {
        if (GuiUx.width(ROW_FONT, text) <= width) {
            return text;
        }

        String ellipsis = "...";
        int end = text.length();
        while (end > 0 && GuiUx.width(ROW_FONT, text.substring(0, end) + ellipsis) > width) {
            end--;
        }
        return text.substring(0, end).trim() + ellipsis;
    }

    private final class Row extends Button {
        private final Entry<T> entry;

        Row(CustomGuiScreen parent, String name, int x, int y, int width, int height, Entry<T> entry) {
            super(parent, name, x, y, width, height, rowColors(false), fit(entry.name(), width - TEXT_INDENT - 14), ROW_FONT);
            this.entry = entry;
            this.method13034(TEXT_INDENT);
            this.style(RegistryPicker.this.selected.contains(entry.value()));
            this.onClick((screen, mouseButton) -> {
                if (mouseButton == 0) {
                    RegistryPicker.this.toggle(this.entry, this);
                }
            });
        }

        void style(boolean selected) {
            this.setTextColor(rowColors(selected));
        }

        @Override
        public void draw(float partialTicks) {
            // Only the rows inside the scroll view are drawn (a block list has over a thousand).
            ScrollableContentPanel view = RegistryPicker.this.list;
            if (view != null) {
                int top = view.method13272();
                int rowTop = this.method13272();
                if (rowTop + this.getHeightA() < top || rowTop > top + view.getHeightA()) {
                    return;
                }
            }

            super.draw(partialTicks);
            if (!this.entry.icon().isEmpty()) {
                // super.draw leaves the row's own translation applied, so this is in row coordinates.
                GuiUx.item(this.entry.icon(), 8, (this.getHeightA() - ICON) / 2, ICON);
            }
        }
    }
}
