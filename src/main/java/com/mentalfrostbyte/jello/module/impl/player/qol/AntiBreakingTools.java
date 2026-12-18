package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * Warns (notification and sound) when the held tool is about to break, and can stop block breaking with it
 * (mixin.pvpqol.MultiPlayerGameModeMixin). It never switches items for you.
 */
public class AntiBreakingTools extends Module {
    public static final String THRESHOLD = "Uses left";
    public static final String WARN = "Warn";
    public static final String SOUND = "Sound";
    public static final String BLOCK = "Stop breaking";

    private Item warnedItem;
    private int warnedSlot = -1;
    private long lastBlockNoticeMs;

    public AntiBreakingTools() {
        super(ModuleCategory.PLAYER, "AntiBreakingTools", "Warns before your tool breaks");
        this.registerSetting(new NumberSetting<Integer>(THRESHOLD, "Warn when the tool has this many uses left or fewer", 10, 1, 100, 1));
        this.registerSetting(new BooleanSetting(WARN, "Show a notification", true));
        this.registerSetting(new BooleanSetting(SOUND, "Play a warning sound", true));
        this.registerSetting(new BooleanSetting(BLOCK, "Stop breaking blocks with a tool about to break", false));
    }

    public static @Nullable AntiBreakingTools active() {
        AntiBreakingTools module = Client.getInstance().getModule(AntiBreakingTools.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** Uses left on a damageable tool, or -1 if it is not one. */
    public static int usesLeft(ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem() || !stack.has(DataComponents.TOOL)) {
            return -1;
        }
        return stack.getMaxDamage() - stack.getDamageValue();
    }

    private boolean low(ItemStack stack) {
        int left = usesLeft(stack);
        return left >= 0 && left <= Math.round(this.getNumberValueBySettingName(THRESHOLD));
    }

    /** True while block breaking must be stopped: the option is on and the held tool is about to break. */
    public boolean blocksBreaking() {
        if (!this.getBooleanValueFromSettingName(BLOCK) || mc.player == null || mc.player.getAbilities().instabuild) {
            return false;
        }
        if (!this.low(mc.player.getMainHandItem())) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (now - this.lastBlockNoticeMs > 3000L) {
            this.lastBlockNoticeMs = now;
            Client.getInstance().notificationManager.send("Anti Breaking Tools", JelloText.t("modtext.antibreakingtools.stopped", "Stopped: tool is about to break"), 2000);
        }
        return true;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        ItemStack held = mc.player.getMainHandItem();
        int slot = mc.player.getInventory().getSelectedSlot();
        if (!this.low(held)) {
            this.warnedItem = null;
            return;
        }
        // Once per tool: until it is swapped for another or repaired above the threshold.
        if (held.getItem() == this.warnedItem && slot == this.warnedSlot) {
            return;
        }
        this.warnedItem = held.getItem();
        this.warnedSlot = slot;

        if (this.getBooleanValueFromSettingName(WARN)) {
            Client.getInstance().notificationManager.send("Anti Breaking Tools",
                    JelloText.t("modtext.antibreakingtools.usesLeft", "{0}: {1} uses left", held.getHoverName().getString(), usesLeft(held)), 3000);
        }
        if (this.getBooleanValueFromSettingName(SOUND)) {
            mc.getSoundManager().play(SoundCompat.ui(SoundEvents.ANVIL_LAND, 1.0F));
        }
    }
}
