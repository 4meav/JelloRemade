package com.mentalfrostbyte.jello.module.impl.gui.legit;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The enchantments and durability of the item in your hand, above the hotbar. It shows for a few seconds after you
 * switch (or all the time), and can take the place of vanilla's item name. Only your own inventory is read.
 */
public class HeldItemInfo extends Module {
    static final String SHOW = "Show";
    static final String STAYS = "Stays for";
    static final String ENCHANTMENTS = "Enchantments";
    static final String SHORT_NAMES = "Short names";
    static final String DURABILITY = "Durability";
    static final String DURABILITY_BAR = "Durability bar";
    static final String OFFHAND = "Offhand item";
    static final String REPLACE_NAME = "Replace item name";
    static final String BACKGROUND = "Background";

    private static final int WIDTH = 340;
    private static final int PAD_X = 12;
    private static final int LINE = 20;
    private static final float FADE_MS = 250.0F;

    private static final Map<String, String> SHORT = Map.ofEntries(
            Map.entry("sharpness", "Sharp"), Map.entry("unbreaking", "Unb"), Map.entry("looting", "Loot"),
            Map.entry("fire_aspect", "Fire"), Map.entry("mending", "Mend"), Map.entry("protection", "Prot"),
            Map.entry("fire_protection", "F.Prot"), Map.entry("blast_protection", "B.Prot"),
            Map.entry("projectile_protection", "P.Prot"), Map.entry("efficiency", "Eff"), Map.entry("fortune", "Fort"),
            Map.entry("silk_touch", "Silk"), Map.entry("feather_falling", "Feather"), Map.entry("knockback", "KB"),
            Map.entry("sweeping_edge", "Sweep"), Map.entry("infinity", "Inf"), Map.entry("power", "Pow"),
            Map.entry("punch", "Punch"), Map.entry("flame", "Flame"), Map.entry("thorns", "Thorns"));

    private ItemStack lastHeld = ItemStack.EMPTY;
    private int lastSlot = -1;
    private long shownAt;

    private final Element element;

    public HeldItemInfo() {
        super(ModuleCategory.GUI, "Held Item Info", "Enchantments and durability of your item");
        this.registerSetting(new ModeSetting(SHOW, "A few seconds after switching, or all the time", 0, "On switch", "Always"));
        this.registerSetting(new NumberSetting<Float>(STAYS, "Seconds it stays after switching", 3.0F, 1.0F, 10.0F, 0.5F));
        this.registerSetting(new BooleanSetting(ENCHANTMENTS, "List the enchantments", true));
        this.registerSetting(new BooleanSetting(SHORT_NAMES, "Short enchantment names on one line", false));
        this.registerSetting(new ModeSetting(DURABILITY, "How durability is written", 0, "Number", "Percent", "Off"));
        this.registerSetting(new BooleanSetting(DURABILITY_BAR, "A bar for the durability left", true));
        this.registerSetting(new BooleanSetting(OFFHAND, "Show the offhand item too", false));
        this.registerSetting(new BooleanSetting(REPLACE_NAME, "Hide vanilla's item name while the box shows", true));
        this.registerSetting(new BooleanSetting(BACKGROUND, "Draw the translucent box behind the text", true));
        this.element = new Element(this);
        HudRegistry.register(this.element);
    }

    /** True while the box is on screen in place of vanilla's item name. */
    public boolean replacesItemName() {
        return LegitHud.live(this) && this.getBooleanValueFromSettingName(REPLACE_NAME) && this.element.live() != null;
    }

    /** One item's lines. */
    record Section(String name, List<String> lines, @Nullable String durability, float fraction) {
    }

    record Content(List<Section> sections, float alpha) {
    }

    private static final class Element extends BoxElement<Content> {
        private final HeldItemInfo owner;

        Element(HeldItemInfo owner) {
            super(owner, "legit.held_item", Anchor.BOTTOM_CENTER);
            this.owner = owner;
        }

        @Override
        public int defaultOffsetX() {
            return 0;
        }

        /** Above the hearts and hunger, which vanilla draws in GUI pixels, and above a mount's line while riding. */
        @Override
        public int defaultOffsetY() {
            int base = (int) Math.round(86 * Minecraft.getInstance().getWindow().getGuiScale());
            Client client = Client.getInstance();
            HorseStats horse = client == null ? null : client.getModule(HorseStats.class);
            int line = horse == null ? 0 : horse.rideLineTop();
            return line == 0 ? base : Math.max(base, line + 8);
        }

        @Override
        protected @Nullable Content live() {
            return this.owner.content();
        }

        @Override
        protected Content sample() {
            return new Content(List.of(new Section(JelloText.t("modtext.helditeminfo.sampleItem", "Diamond Sword"),
                    List.of(JelloText.t("modtext.helditeminfo.sampleLine1", "Sharpness V · Unbreaking III · Looting III"), JelloText.t("modtext.helditeminfo.sampleLine2", "Fire Aspect II · Mending")), "1161 / 1561", 1161 / 1561.0F)), 1.0F);
        }

        @Override
        protected Size measure(Content content) {
            int height = LegitHud.PAD * 2;
            for (Section section : content.sections()) {
                height += 22 + section.lines().size() * LINE;
                if (section.durability() != null || this.owner.showsBar() && section.fraction() >= 0.0F) {
                    height += 21;
                }
            }
            height += Math.max(0, content.sections().size() - 1) * 6;
            return new Size(WIDTH, height);
        }

        @Override
        protected void paint(Content content, Size size) {
            float alpha = content.alpha();
            if (this.owner.getBooleanValueFromSettingName(BACKGROUND)) {
                LegitHud.box(0, 0, size.width(), size.height(), alpha);
            }
            float y = LegitHud.PAD;
            float centre = size.width() / 2.0F;
            for (Section section : content.sections()) {
                HudUx.textCentered(HudUx.LIGHT18, centre, y + (22 - HudUx.height(HudUx.LIGHT18)) / 2.0F,
                        section.name(), LegitHud.fade(LegitHud.TEXT, alpha));
                y += 22;
                for (String line : section.lines()) {
                    HudUx.textCentered(HudUx.LIGHT14, centre, y + (LINE - HudUx.height(HudUx.LIGHT14)) / 2.0F,
                            line, LegitHud.fade(LegitHud.DETAIL, alpha));
                    y += LINE;
                }
                boolean bar = this.owner.showsBar() && section.fraction() >= 0.0F;
                if (section.durability() != null || bar) {
                    float textWidth = section.durability() == null ? 0 : HudUx.tabularWidth(HudUx.LIGHT14, section.durability());
                    float barWidth = size.width() - PAD_X * 2 - (textWidth > 0 ? textWidth + 8 : 0);
                    float rowY = y + 5;
                    if (bar) {
                        LegitHud.bar(PAD_X, rowY + 7, barWidth, section.fraction(), 0.2F, alpha);
                    }
                    if (section.durability() != null) {
                        HudUx.tabularRight(HudUx.LIGHT14, size.width() - PAD_X, rowY + (16 - HudUx.height(HudUx.LIGHT14)) / 2.0F,
                                section.durability(), LegitHud.fade(LegitHud.DETAIL, alpha));
                    }
                    y += 21;
                }
                y += 6;
            }
        }
    }

    private boolean showsBar() {
        return this.getBooleanValueFromSettingName(DURABILITY_BAR);
    }

    private @Nullable Content content() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isSpectator()) {
            return null;
        }
        ItemStack held = mc.player.getMainHandItem();
        int slot = mc.player.getInventory().getSelectedSlot();
        long now = System.currentTimeMillis();
        if (slot != this.lastSlot || !ItemStack.isSameItem(held, this.lastHeld)) {
            this.lastSlot = slot;
            this.lastHeld = held.copy();
            this.shownAt = now;
        }

        float alpha = 1.0F;
        if ("On switch".equals(this.getStringSettingValueByName(SHOW))) {
            float left = this.getNumberValueBySettingName(STAYS) * 1000.0F - (now - this.shownAt);
            if (left <= 0.0F) {
                return null;
            }
            alpha = Math.min(1.0F, left / FADE_MS);
        }

        List<Section> sections = new ArrayList<>(2);
        Section main = this.section(held);
        if (main != null) {
            sections.add(main);
        }
        if (this.getBooleanValueFromSettingName(OFFHAND)) {
            Section off = this.section(mc.player.getOffhandItem());
            if (off != null) {
                sections.add(off);
            }
        }
        return sections.isEmpty() ? null : new Content(sections, alpha);
    }

    /** Null for an item with neither enchantments nor durability: vanilla's own name is enough for it. */
    private @Nullable Section section(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        List<String> names = this.getBooleanValueFromSettingName(ENCHANTMENTS) ? this.enchantments(stack) : List.of();
        boolean damageable = stack.getMaxDamage() > 0;
        if (names.isEmpty() && !damageable) {
            return null;
        }
        String text = null;
        float fraction = -1.0F;
        if (damageable) {
            int max = stack.getMaxDamage();
            int left = max - stack.getDamageValue();
            fraction = left / (float) max;
            String mode = this.getStringSettingValueByName(DURABILITY);
            if ("Number".equals(mode)) {
                text = left + " / " + max;
            } else if ("Percent".equals(mode)) {
                text = Math.round(fraction * 100.0F) + "%";
            }
        }
        return new Section(stack.getHoverName().getString(), wrap(names, WIDTH - PAD_X * 2), text, fraction);
    }

    private List<String> enchantments(ItemStack stack) {
        boolean shortNames = this.getBooleanValueFromSettingName(SHORT_NAMES);
        List<String> out = new ArrayList<>();
        add(out, stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY), shortNames);
        add(out, stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY), shortNames);
        return out;
    }

    private static void add(List<String> out, ItemEnchantments enchantments, boolean shortNames) {
        var entries = new ArrayList<>(enchantments.entrySet());
        entries.sort(Comparator.comparingInt(entry -> tooltipPlace(entry.getKey())));
        for (var entry : entries) {
            Holder<Enchantment> holder = entry.getKey();
            int level = entry.getIntValue();
            Component full = Enchantment.getFullname(holder, level);
            String name = full.getString();
            if (shortNames) {
                String path = holder.unwrapKey().map(ResourceKey::identifier).map(id -> id.getPath()).orElse("");
                String base = SHORT.get(path);
                if (base != null) {
                    String description = holder.value().description().getString();
                    name = base + (name.startsWith(description) ? name.substring(description.length()) : "");
                }
            }
            out.add(name);
        }
    }

    /** Where vanilla's tooltip lists an enchantment, so the box reads like it. */
    private static int tooltipPlace(Holder<Enchantment> enchantment) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            var order = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(EnchantmentTags.TOOLTIP_ORDER);
            if (order.isPresent()) {
                for (int i = 0; i < order.get().size(); i++) {
                    if (order.get().get(i).equals(enchantment)) {
                        return i;
                    }
                }
            }
        }
        return Integer.MAX_VALUE;
    }

    /** Joins the names with " · " into lines no wider than {@code width}. Measuring works outside a draw frame. */
    private static List<String> wrap(List<String> names, int width) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String name : names) {
            String next = line.isEmpty() ? name : line + " · " + name;
            if (!line.isEmpty() && HudUx.width(HudUx.LIGHT14, next) > width) {
                lines.add(line);
                next = name;
            }
            line = next;
        }
        if (!line.isEmpty()) {
            lines.add(line);
        }
        return lines;
    }
}
