package com.mentalfrostbyte.jello.module.impl.misc.protect;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Size checks for {@link AntiCrash}: text components, item stacks and NBT. Every walk is depth-bounded and stops as
 * soon as a budget is spent, so measuring a hostile payload is cheap and cannot overflow the stack.
 * <p>Legitimate content stays below the limits: a full 100-page book is about 100k characters and a few hundred
 * nodes, gradient-heavy chat a few thousand nodes; crash payloads are millions of nodes, nesting in the hundreds, or
 * translation fallbacks that expand exponentially ({@code %1$s%1$s...} nested in itself).
 */
final class PayloadGuard {
    /**
     * One component tree (a chat line, a title, a name, a book page). Gradient text makes one node per character,
     * so a busy tab list header reaches a few thousand nodes legitimately.
     */
    static final Budget TEXT = new Budget(64, 8192, 32767);
    /** All the text of one item stack, nested items included. */
    static final Budget ITEM = new Budget(64, 32768, 131072);
    /** A block entity's NBT (signs, banners, lecterns). */
    static final int NBT_MAX_DEPTH = 32;
    static final int NBT_MAX_CHARS = 65536;
    /** Shulkers in shulkers in bundles: deeper nesting is dropped. */
    private static final int MAX_ITEM_NESTING = 4;

    record Budget(int maxDepth, int maxNodes, int maxChars) {
    }

    /** Running totals of one measurement. */
    static final class Meter {
        final Budget budget;
        long nodes;
        long chars;
        boolean exceeded;

        Meter(Budget budget) {
            this.budget = budget;
        }

        void add(long nodes, long chars) {
            this.nodes += nodes;
            this.chars += chars;
            if (this.nodes > this.budget.maxNodes() || this.chars > this.budget.maxChars()) {
                this.exceeded = true;
            }
        }
    }

    private PayloadGuard() {
    }

    // ---- components ------------------------------------------------------------------------------------------------

    static boolean oversized(@Nullable Component component) {
        if (component == null) {
            return false;
        }
        Meter meter = new Meter(TEXT);
        measure(component, 0, meter);
        return meter.exceeded;
    }

    static void measure(@Nullable Component component, int depth, Meter meter) {
        if (component == null || meter.exceeded) {
            return;
        }
        if (depth > meter.budget.maxDepth()) {
            meter.exceeded = true;
            return;
        }

        meter.add(1, 0);
        if (component.getContents() instanceof PlainTextContents plain) {
            meter.add(0, plain.text().length());
        } else if (component.getContents() instanceof TranslatableContents translatable) {
            String fallback = translatable.getFallback();
            String format = fallback != null ? fallback : translatable.getKey();
            meter.add(0, translatable.getKey().length() + (fallback != null ? fallback.length() : 0));
            // Every placeholder copies its argument: count each argument once per reference.
            long references = Math.max(1, format.chars().filter(c -> c == '%').count());
            for (Object arg : translatable.getArgs()) {
                if (meter.exceeded) {
                    return;
                }
                if (arg instanceof Component argComponent) {
                    long nodes = meter.nodes;
                    long chars = meter.chars;
                    measure(argComponent, depth + 1, meter);
                    meter.add((meter.nodes - nodes) * (references - 1), (meter.chars - chars) * (references - 1));
                } else if (arg != null) {
                    meter.add(0, String.valueOf(arg).length() * references);
                }
            }
        }

        HoverEvent hover = component.getStyle().getHoverEvent();
        if (hover instanceof HoverEvent.ShowText text) {
            measure(text.value(), depth + 1, meter);
        } else if (hover instanceof HoverEvent.ShowEntity entity) {
            entity.entity().name.ifPresent(name -> measure(name, depth + 1, meter));
        } else if (hover instanceof HoverEvent.ShowItem item) {
            measureTemplate(item.item(), depth + 1, meter);
        }

        for (Component sibling : component.getSiblings()) {
            if (meter.exceeded) {
                return;
            }
            measure(sibling, depth + 1, meter);
        }
    }

    private static void measureTemplate(ItemStackTemplate template, int depth, Meter meter) {
        measure(template.get(DataComponents.CUSTOM_NAME), depth, meter);
        measure(template.get(DataComponents.ITEM_NAME), depth, meter);
        ItemLore lore = template.get(DataComponents.LORE);
        if (lore != null) {
            for (Component line : lore.lines()) {
                measure(line, depth, meter);
            }
        }
        WrittenBookContent book = template.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (book != null) {
            for (Filterable<Component> page : book.pages()) {
                measure(page.raw(), depth, meter);
            }
        }
    }

    /** A short, flat copy of the visible text: literal parts only, no translations or hover text. */
    static Component flatten(Component component, int maxLength) {
        StringBuilder text = new StringBuilder();
        collect(component, 0, text, maxLength);
        return Component.literal(text.length() >= maxLength ? text.substring(0, maxLength) + "..." : text.toString());
    }

    private static void collect(Component component, int depth, StringBuilder text, int maxLength) {
        if (depth > TEXT.maxDepth() || text.length() >= maxLength) {
            return;
        }
        if (component.getContents() instanceof PlainTextContents plain) {
            text.append(plain.text(), 0, Math.min(plain.text().length(), maxLength - text.length()));
        }
        for (Component sibling : component.getSiblings()) {
            collect(sibling, depth + 1, text, maxLength);
        }
    }

    // ---- items -----------------------------------------------------------------------------------------------------

    /**
     * {@code stack} itself when it is within limits, else a copy without the oversized parts (name, lore, book
     * contents, nested items). {@code removed} collects what was taken out, for the notification.
     */
    static ItemStack sanitize(ItemStack stack, List<String> removed) {
        return sanitize(stack, 0, removed);
    }

    private static ItemStack sanitize(ItemStack stack, int nesting, List<String> removed) {
        if (stack == null || stack.isEmpty()) {
            return stack;
        }

        ItemStack copy = null;
        if (oversized(stack.get(DataComponents.CUSTOM_NAME))) {
            copy = stack.copy();
            copy.remove(DataComponents.CUSTOM_NAME);
            removed.add("oversized item name");
        }
        if (oversized(stack.get(DataComponents.ITEM_NAME))) {
            copy = copy != null ? copy : stack.copy();
            copy.remove(DataComponents.ITEM_NAME);
            removed.add("oversized item name");
        }

        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null && oversized(lore.lines(), TEXT)) {
            copy = copy != null ? copy : stack.copy();
            copy.remove(DataComponents.LORE);
            removed.add("oversized lore");
        }

        WrittenBookContent written = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (written != null && (oversized(pagesOf(written), ITEM) || anyPageOversized(written))) {
            copy = copy != null ? copy : stack.copy();
            copy.remove(DataComponents.WRITTEN_BOOK_CONTENT);
            removed.add("oversized book");
        }

        WritableBookContent writable = stack.get(DataComponents.WRITABLE_BOOK_CONTENT);
        if (writable != null && charsOf(writable) > ITEM.maxChars()) {
            copy = copy != null ? copy : stack.copy();
            copy.remove(DataComponents.WRITABLE_BOOK_CONTENT);
            removed.add("oversized book");
        }

        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null && container != ItemContainerContents.EMPTY) {
            ItemContainerContents cleaned = nesting >= MAX_ITEM_NESTING ? ItemContainerContents.EMPTY : sanitizeContainer(container, nesting, removed);
            if (cleaned != container) {
                copy = copy != null ? copy : stack.copy();
                copy.set(DataComponents.CONTAINER, cleaned);
                if (nesting >= MAX_ITEM_NESTING) {
                    removed.add("deeply nested items");
                }
            }
        }

        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && !bundle.isEmpty()) {
            BundleContents cleaned = nesting >= MAX_ITEM_NESTING ? BundleContents.EMPTY : sanitizeBundle(bundle, nesting, removed);
            if (cleaned != bundle) {
                copy = copy != null ? copy : stack.copy();
                copy.set(DataComponents.BUNDLE_CONTENTS, cleaned);
                if (nesting >= MAX_ITEM_NESTING) {
                    removed.add("deeply nested items");
                }
            }
        }

        return copy != null ? copy : stack;
    }

    private static ItemContainerContents sanitizeContainer(ItemContainerContents container, int nesting, List<String> removed) {
        List<ItemStack> items = container.itemCopies().toList();
        List<ItemStack> cleaned = new ArrayList<>(items.size());
        boolean changed = false;
        for (ItemStack item : items) {
            ItemStack result = sanitize(item, nesting + 1, removed);
            changed |= result != item;
            cleaned.add(result);
        }
        return changed ? container.copyWithContents(cleaned.stream()) : container;
    }

    private static BundleContents sanitizeBundle(BundleContents bundle, int nesting, List<String> removed) {
        List<ItemStack> items = bundle.itemCopies().toList();
        List<ItemStack> cleaned = new ArrayList<>(items.size());
        boolean changed = false;
        for (ItemStack item : items) {
            ItemStack result = sanitize(item, nesting + 1, removed);
            changed |= result != item;
            cleaned.add(result);
        }
        return changed ? bundle.copyWithContents(cleaned.stream()) : bundle;
    }

    private static List<Component> pagesOf(WrittenBookContent book) {
        List<Component> pages = new ArrayList<>(book.pages().size());
        for (Filterable<Component> page : book.pages()) {
            pages.add(page.raw());
            page.filtered().ifPresent(pages::add);
        }
        return pages;
    }

    private static boolean anyPageOversized(WrittenBookContent book) {
        for (Filterable<Component> page : book.pages()) {
            if (oversized(page.raw()) || page.filtered().map(PayloadGuard::oversized).orElse(false)) {
                return true;
            }
        }
        return false;
    }

    private static long charsOf(WritableBookContent book) {
        long chars = 0;
        for (Filterable<String> page : book.pages()) {
            chars += page.raw().length() + page.filtered().map(String::length).orElse(0);
        }
        return chars;
    }

    /** Whether {@code components} together exceed {@code budget}, or any one of them exceeds {@link #TEXT}. */
    private static boolean oversized(List<Component> components, Budget budget) {
        Meter total = new Meter(budget);
        for (Component component : components) {
            Meter one = new Meter(TEXT);
            measure(component, 0, one);
            if (one.exceeded) {
                return true;
            }
            total.add(one.nodes, one.chars);
            if (total.exceeded) {
                return true;
            }
        }
        return false;
    }

    // ---- NBT -------------------------------------------------------------------------------------------------------

    /** Whether {@code tag} nests deeper than {@link #NBT_MAX_DEPTH} or holds more than {@code maxChars} of strings and keys. */
    static boolean oversized(@Nullable Tag tag, int maxChars) {
        if (tag == null) {
            return false;
        }
        long[] chars = {0};
        return !walk(tag, 0, chars, maxChars);
    }

    /** False once the walk goes too deep or too large. */
    private static boolean walk(Tag tag, int depth, long[] chars, int maxChars) {
        if (depth > NBT_MAX_DEPTH) {
            return false;
        }
        if (tag instanceof CompoundTag compound) {
            for (var entry : compound.entrySet()) {
                chars[0] += entry.getKey().length();
                if (chars[0] > maxChars || !walk(entry.getValue(), depth + 1, chars, maxChars)) {
                    return false;
                }
            }
        } else if (tag instanceof ListTag list) {
            for (int i = 0; i < list.size(); i++) {
                if (!walk(list.get(i), depth + 1, chars, maxChars)) {
                    return false;
                }
            }
        } else if (tag instanceof StringTag string) {
            chars[0] += string.value().length();
        } else {
            chars[0] += 1;
        }
        return chars[0] <= maxChars;
    }
}
