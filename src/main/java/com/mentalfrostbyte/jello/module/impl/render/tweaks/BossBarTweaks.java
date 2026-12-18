package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.visx.VisxHooks;
import com.mentalfrostbyte.jello.module.legacy.LegacyEntry;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Boss bar options: move it in the HUD editor, scale it, or hide it. "Style" Stacked draws boss bars with the same
 * name, colour and style once with a "×N" count (ten withers make one bar instead of a wall): that is
 * {@code mixin.visx.BossHealthOverlayVisxMixin}, through {@link VisxHooks}. The wrap here is around the whole boss
 * overlay, so the stacking (which replaces what the overlay draws) works underneath. Off: vanilla.
 * <p>Beta 5 took BossBarStack in: "BossBarStack" is a legacy name, and its entries load as the Stacked style (or
 * Vanilla when its "Stack" was off) with its Hide and Scale ({@link LegacyEntry}).
 */
public class BossBarTweaks extends TweakModule {
    static final String LEGACY = "BossBarStack";
    static final String STYLE = "Style";
    static final String VANILLA = "Vanilla";
    static final String STACKED = "Stacked";

    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.tweaks.bossbar");
    /** How many bars were drawn last, for the editor's frame. */
    private int bars = 1;

    public BossBarTweaks() {
        super(ModuleCategory.RENDER, "BossBar", "Moves, scales and stacks the boss bars");
        this.addLegacyName(LEGACY);
        this.registerSetting(new ModeSetting(STYLE, JelloText.t("module.bossbar.style", "Stacked draws identical boss bars once, with a count"), 0, VANILLA, STACKED));
        this.registerSetting(new NumberSetting<Float>("Scale", "Size of the boss bars", 1.0F, 0.5F, 2.0F, 0.05F));
        this.registerSetting(new BooleanSetting("Hide", "Hides the boss bars", false));
        HudRegistry.register(this.hudElement);

        for (Setting<?> setting : this.getSettingMap().values()) {
            setting.addObserver(changed -> this.publish(this.isEnabled()));
        }
    }

    @Override
    protected void publish(boolean on) {
        if (on) {
            TweakHooks.bossBar = this;
        } else if (TweakHooks.bossBar == this) {
            TweakHooks.bossBar = null;
        } else if (TweakHooks.bossBar != null) {
            return; // an instance of another client mode owns the hooks
        }
        // The stacking mixin draws the bars at full size and never hides them: the wrap scales and hides.
        VisxHooks.bossBars = on && STACKED.equals(this.getStringSettingValueByName(STYLE));
        VisxHooks.bossStack = true;
        VisxHooks.bossHide = false;
        VisxHooks.bossScale = 1.0F;
    }

    /** An old BossBarStack entry becomes the Stacked style with its Hide and Scale. */
    @Override
    public JsonObject initialize(JsonObject config) {
        return super.initialize(LegacyEntry.merge(config, this.getName(), LEGACY, legacy -> {
            JsonElement stack = LegacyEntry.value(legacy, "Stack");
            boolean stacked = stack == null || !stack.isJsonPrimitive() || Boolean.parseBoolean(stack.getAsString());
            JsonArray options = new JsonArray();
            LegacyEntry.put(options, STYLE, new JsonPrimitive(stacked ? STACKED : VANILLA));
            LegacyEntry.copy(legacy, "Hide", options, "Hide");
            LegacyEntry.copy(legacy, "Scale", options, "Scale");
            return options;
        }));
    }

    /** Draws the boss overlay through {@code vanilla}, placed and scaled; {@code count} is how many bars exist. */
    public void draw(GuiGraphicsExtractor graphics, int count, Runnable vanilla) {
        if (this.getBooleanValueFromSettingName("Hide") || !this.hudElement.isShown()) {
            return;
        }
        if (count > 0) {
            this.bars = count;
        }

        float scale = this.getNumberValueBySettingName("Scale");
        // Vanilla: 182 wide bars centred at the top, 19 apart, starting at y 3 (the name sits above the bar at y 12).
        float pivotX = graphics.guiWidth() / 2.0F;
        float height = Math.min(this.bars * 19.0F, graphics.guiHeight() / 3.0F);
        HudBox.push(graphics, this.hudElement, scale, pivotX, 0.0F);
        vanilla.run();
        graphics.pose().popMatrix();
        HudBox.track(graphics, this.hudElement, scale, pivotX, 0.0F, pivotX - 91.0F, 3.0F, pivotX + 91.0F, 3.0F + height);
    }
}
