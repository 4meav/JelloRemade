package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.legit.HeldItemInfo;
import com.mentalfrostbyte.jello.module.impl.gui.legit.HorseStats;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.mixin.hud.CooldownInstanceAccessor;
import com.mentalfrostbyte.mixin.hud.ItemCooldownsAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.UseCooldown;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * Item use cooldowns (ender pearl, chorus fruit, shield, ...) read from your own {@code ItemCooldowns}, the same
 * numbers that draw the grey sweep over the item in your hotbar: in a movable box with names and seconds left, in
 * rings beside the hotbar, or both. Lists each cooldown group once.
 */
public class Cooldowns extends Module {
    private static final String BACKGROUND = PvpHudModule.BACKGROUND;
    /** The items with their own switch, in the order they list. Any other cooldown lists after them. */
    private static final Item[] KNOWN = {Items.ENDER_PEARL, Items.CHORUS_FRUIT, Items.WIND_CHARGE, Items.GOAT_HORN, Items.SHIELD};
    private static final String[] NAMES = {"Ender pearl", "Chorus fruit", "Wind charge", "Goat horn", "Shield"};
    private static final Identifier ICON_GROUP = Identifier.fromNamespaceAndPath("jello", "cooldown_icon");

    /** One running cooldown. {@code served} is the part already waited out, 0 to 1. */
    record Cooling(Identifier group, ItemStack icon, String name, float seconds, float served) {
        /** "0.6", or whole seconds for the long ones. */
        String time() {
            return this.seconds < 99.95F ? String.format(java.util.Locale.ROOT, "%.1f", this.seconds)
                    : Integer.toString(Math.round(this.seconds));
        }
    }

    private final ModeSetting placement;
    private final ModeSetting hotbarStyle;
    private final ModeSetting boxStyle;
    private final BooleanSetting[] items = new BooleanSetting[KNOWN.length];
    private final BooleanSetting background;
    private final BooleanSetting readySound;
    private final NumberSetting<Integer> size;

    private final Set<Identifier> running = new HashSet<>();
    private LocalPlayer runningFor;

    /**
     * The box's default height above the bottom edge, in window pixels: higher while Held Item Info is on or Horse
     * Stats' riding line is up, whose boxes sit between it and the hotbar.
     */
    int boxOffsetY() {
        Client client = Client.getInstance();
        Minecraft mc = Minecraft.getInstance();
        if (client == null) {
            return 180;
        }
        double scale = mc.getWindow().getGuiScale();
        Module held = client.getModule(HeldItemInfo.class);
        HorseStats horse = client.getModule(HorseStats.class);
        int ride = horse != null && horse.rideLineTop() > 0 ? 40 : 0;
        if (held != null && held.isEnabled()) {
            return (int) Math.round(86 * scale) + 108 + ride;
        }
        return 180 + ride;
    }

    public Cooldowns() {
        super(ModuleCategory.GUI, "Cooldowns", "Shows item cooldowns such as ender pearls and chorus fruit");
        this.registerSetting(this.placement = new ModeSetting("Placement", "Where the cooldowns show", "Both", "Both", "Box", "Hotbar"));
        this.registerSetting(this.hotbarStyle = new ModeSetting("By the hotbar", "Rings that fill, or only the items", "Ring", "Ring", "Icon"));
        this.registerSetting(this.boxStyle = new ModeSetting("In the box", "A bar under each row, or only the text", "Bar", "Bar", "Text"));
        for (int i = 0; i < KNOWN.length; i++) {
            this.registerSetting(this.items[i] = new BooleanSetting(NAMES[i], "Show the " + NAMES[i].toLowerCase(java.util.Locale.ROOT) + " cooldown", true));
        }
        this.registerSetting(this.background = new BooleanSetting(BACKGROUND, "Draw the translucent box behind the text", true));
        this.registerSetting(this.readySound = new BooleanSetting("Ready sound", "A sound when a cooldown is over", false));
        this.registerSetting(this.size = new NumberSetting<Integer>("Size", "How big the box and rings are, in percent", 100.0F, 50.0F, 150.0F, 1.0F));
        HudRegistry.register(new CooldownsBox(this));
    }

    @Override
    public void onDisable() {
        this.running.clear();
        this.runningFor = null;
        super.onDisable();
    }

    boolean showsBox() {
        return !"Hotbar".equals(this.placement.getCurrentValue());
    }

    boolean barsInBox() {
        return "Bar".equals(this.boxStyle.getCurrentValue());
    }

    boolean hasBackground() {
        return this.background.getCurrentValue();
    }

    float scale() {
        return this.size.getCurrentValue() / 100.0F;
    }

    /** The running cooldowns whose switch is on, in a steady order. */
    List<Cooling> cooling(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        List<Cooling> list = new ArrayList<>();
        if (mc.player == null) {
            return list;
        }
        ItemCooldowns cooldowns = mc.player.getCooldowns();
        ItemCooldownsAccessor access = (ItemCooldownsAccessor) cooldowns;
        float now = access.sigma$tickCount() + partialTicks;
        for (Map.Entry<Identifier, ?> entry : access.sigma$cooldowns().entrySet()) {
            CooldownInstanceAccessor instance = (CooldownInstanceAccessor) (Object) entry.getValue();
            float left = instance.sigma$endTime() - now;
            if (left <= 0.0F) {
                continue;
            }
            ItemStack icon = iconFor(mc.player, cooldowns, entry.getKey());
            if (icon.isEmpty()) {
                continue;
            }
            int known = known(icon);
            if (known >= 0 && !this.items[known].getCurrentValue()) {
                continue;
            }
            float total = Math.max(1.0F, instance.sigma$endTime() - instance.sigma$startTime());
            String name = known >= 0 ? cooldownName(known) : icon.getHoverName().getString();
            list.add(new Cooling(entry.getKey(), unwashed(icon), name, left / 20.0F, Math.max(0.0F, Math.min(1.0F, 1.0F - left / total))));
        }
        list.sort(Comparator.<Cooling>comparingInt(c -> {
            int known = known(c.icon());
            return known < 0 ? KNOWN.length : known;
        }).thenComparing(c -> c.group().toString()));
        return list;
    }

    static List<Cooling> sample() {
        return List.of(sample(Items.ENDER_PEARL, 0, 0.6F, 0.4F), sample(Items.CHORUS_FRUIT, 1, 0.8F, 0.2F));
    }

    private static String cooldownName(int index) {
        return switch (index) {
            case 0 -> JelloText.t("modtext.cooldowns.enderPearl", "Ender pearl");
            case 1 -> JelloText.t("modtext.cooldowns.chorusFruit", "Chorus fruit");
            case 2 -> JelloText.t("modtext.cooldowns.windCharge", "Wind charge");
            case 3 -> JelloText.t("modtext.cooldowns.goatHorn", "Goat horn");
            default -> JelloText.t("modtext.cooldowns.shield", "Shield");
        };
    }

    private static Cooling sample(Item item, int known, float seconds, float served) {
        return new Cooling(BuiltInRegistries.ITEM.getKey(item), unwashed(new ItemStack(item)), cooldownName(known), seconds, served);
    }

    /** The icon in a cooldown group nothing ever starts, so vanilla does not lay its white cooldown wash over it. */
    private static ItemStack unwashed(ItemStack icon) {
        ItemStack shown = icon.copy();
        shown.set(DataComponents.USE_COOLDOWN, new UseCooldown(1.0F, Optional.of(ICON_GROUP)));
        return shown;
    }

    private static int known(ItemStack stack) {
        for (int i = 0; i < KNOWN.length; i++) {
            if (stack.is(KNOWN[i])) {
                return i;
            }
        }
        return -1;
    }

    /** An item of the cooldown's group: one you carry, else the item of the same name (your last pearl is gone). */
    private static ItemStack iconFor(LocalPlayer player, ItemCooldowns cooldowns, Identifier group) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && group.equals(cooldowns.getCooldownGroup(stack))) {
                return stack.copyWithCount(1);
            }
        }
        return BuiltInRegistries.ITEM.getOptional(group).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.player == null) {
            return;
        }
        Set<Identifier> now = new HashSet<>();
        for (Cooling cooling : this.cooling(0.0F)) {
            now.add(cooling.group());
        }
        // a new player object (respawn, another world) starts with no cooldowns: that is not one running out
        if (mc.player == this.runningFor && this.readySound.getCurrentValue() && !now.containsAll(this.running)) {
            mc.getSoundManager().play(SoundCompat.ui(SoundEvents.NOTE_BLOCK_PLING, 1.6F));
        }
        this.running.clear();
        this.running.addAll(now);
        this.runningFor = mc.player;
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if ("Box".equals(this.placement.getCurrentValue()) || mc.player == null || mc.player.isSpectator() || HudState.isDebugOpen()) {
            return;
        }
        List<Cooling> list = this.cooling(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        if (!list.isEmpty()) {
            CooldownRings.draw(list, "Ring".equals(this.hotbarStyle.getCurrentValue()), this.scale());
        }
    }
}
