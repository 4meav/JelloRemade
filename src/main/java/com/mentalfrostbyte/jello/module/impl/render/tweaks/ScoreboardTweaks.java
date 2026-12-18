package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.info.ScoreboardRestyle;
import com.mentalfrostbyte.jello.module.legacy.LegacyEntry;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;

/**
 * Scoreboard, in one of two styles.
 * <ul>
 *   <li><b>Vanilla</b>: Lunar/Badlion style options for the vanilla sidebar: move it in the HUD editor, scale, hide the
 *       red numbers, background opacity, text shadow. Drawing goes through {@code mixin.pvptweaks.HudTweaksMixin},
 *       which wraps the vanilla sidebar: nothing is redrawn here, so every server's scoreboard keeps working.</li>
 *   <li><b>Jello</b>: the sidebar redrawn as Jello glass ({@link ScoreboardRestyle}, a HUD element of its own).</li>
 * </ul>
 * Scale and "Hide scoreboard" apply to both. Off: vanilla.
 * <p>Beta 5 took Scoreboard Restyle in: "Scoreboard Restyle" is a legacy name, and its entries load as the Jello style
 * with its settings ({@link LegacyEntry}).
 */
public class ScoreboardTweaks extends TweakModule {
    static final String LEGACY = "Scoreboard Restyle";
    static final String STYLE = "Style";
    static final String VANILLA = "Vanilla";
    static final String JELLO = "Jello";
    private static final String HIDE = "Hide scoreboard";

    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.tweaks.scoreboard", () -> !this.jelloStyle());
    private final ScoreboardRestyle restyle;
    /** Which of the two background fills the sidebar draws next (header, then body). */
    private int fill;
    private float left;
    private float top;
    private float right;
    private float bottom;

    public ScoreboardTweaks() {
        super(ModuleCategory.RENDER, "Scoreboard", "Moves, scales and restyles the sidebar scoreboard");
        this.addLegacyName(LEGACY);
        this.registerSetting(new ModeSetting(STYLE, JelloText.t("module.scoreboard.style", "Vanilla tweaks the sidebar; Jello redraws it as glass"), 0, VANILLA, JELLO));
        this.registerSetting(new NumberSetting<Float>(ScoreboardRestyle.SCALE, "Size of the scoreboard", 1.0F, 0.5F, 2.0F, 0.05F));
        this.registerSetting(new BooleanSetting("Hide numbers", "Hides the red score numbers", false).setHidden(this::jelloStyle));
        this.registerSetting(new NumberSetting<Integer>("Background opacity", "How much of the vanilla background shows, in percent", 100.0F, 0.0F, 100.0F, 1.0F)
                .setHidden(this::jelloStyle));
        this.registerSetting(new BooleanSetting("Text shadow", "Draws the text with a shadow", false).setHidden(this::jelloStyle));
        this.registerSetting(new BooleanSetting(ScoreboardRestyle.KEEP_COLORS, "Keeps the server's text colours", true)
                .setHidden(() -> !this.jelloStyle()));
        this.registerSetting(new BooleanSetting(HIDE, "Hides the scoreboard", false));
        HudRegistry.register(this.hudElement);
        this.restyle = new ScoreboardRestyle(this, () -> this.jelloStyle() && !this.getBooleanValueFromSettingName(HIDE));
    }

    private boolean jelloStyle() {
        return JELLO.equals(this.getStringSettingValueByName(STYLE));
    }

    /** The Jello style's board. */
    public ScoreboardRestyle restyle() {
        return this.restyle;
    }

    @Override
    protected void publish(boolean on) {
        if (on) {
            TweakHooks.scoreboard = this;
        } else if (TweakHooks.scoreboard == this) {
            TweakHooks.scoreboard = null;
        }
    }

    /** An old Scoreboard Restyle entry becomes the Jello style with its settings. */
    @Override
    public JsonObject initialize(JsonObject config) {
        return super.initialize(LegacyEntry.merge(config, this.getName(), LEGACY, legacy -> {
            JsonArray options = LegacyEntry.put(new JsonArray(), STYLE, JELLO);
            LegacyEntry.copy(legacy, ScoreboardRestyle.KEEP_COLORS, options, ScoreboardRestyle.KEEP_COLORS);
            LegacyEntry.copy(legacy, ScoreboardRestyle.SCALE, options, ScoreboardRestyle.SCALE);
            return options;
        }));
    }

    public boolean hidesNumbers() {
        return this.getBooleanValueFromSettingName("Hide numbers");
    }

    public boolean textShadow(boolean vanilla) {
        return vanilla || this.getBooleanValueFromSettingName("Text shadow");
    }

    /** Draws the sidebar through {@code vanilla}, placed and scaled. The Jello style draws its own board. */
    public void draw(GuiGraphicsExtractor graphics, Runnable vanilla) {
        if (this.getBooleanValueFromSettingName(HIDE) || this.jelloStyle() || !this.hudElement.isShown()) {
            return;
        }

        float scale = this.getNumberValueBySettingName(ScoreboardRestyle.SCALE);
        // The sidebar hugs the right edge and is centred vertically.
        float pivotX = graphics.guiWidth() - 1;
        float pivotY = graphics.guiHeight() / 2.0F;
        this.fill = 0;
        HudBox.push(graphics, this.hudElement, scale, pivotX, pivotY);
        vanilla.run();
        graphics.pose().popMatrix();
        if (this.fill >= 2) {
            HudBox.track(graphics, this.hudElement, scale, pivotX, pivotY, this.left, this.top, this.right, this.bottom);
        }
    }

    /** The colour of the sidebar's next background fill; also records the sidebar's rectangle. */
    public int fill(int x0, int y0, int x1, int y1, int color) {
        if (this.fill == 0) {
            this.left = x0;
            this.top = y0;
            this.right = x1;
        } else {
            this.bottom = y1;
        }
        this.fill++;

        float opacity = this.getNumberValueBySettingName("Background opacity") / 100.0F;
        return ARGB.color(Math.round(ARGB.alpha(color) * opacity), color);
    }
}
