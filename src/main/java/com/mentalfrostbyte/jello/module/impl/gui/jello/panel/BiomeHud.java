package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.jello.Coords;
import com.mentalfrostbyte.jello.module.impl.gui.jello.ServerInfoHUD;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

import java.util.Objects;

/** The biome and dimension you are in, in the left column under Coords and ServerInfo. */
public class BiomeHud extends Module {
    private static final float TEXT = 15.0F;
    private static final float HEIGHT = 26.0F;

    private final ModuleHudElement hudElement = new ModuleHudElement(this, "jello.biome");
    private String lastBiome;

    public BiomeHud() {
        super(ModuleCategory.GUI, "Biome HUD", "Shows the biome and dimension you are in");
        this.setAvailableOnClassic(false);
        this.registerSetting(new BooleanSetting("Biome", "Shows the biome's name", true));
        this.registerSetting(new BooleanSetting("Dimension", "Shows the dimension", true));
        this.registerSetting(new BooleanSetting("Colour dot", "A dot in the dimension's colour", true));
        this.registerSetting(new BooleanSetting("Notify on new biome", "A notification when you enter another biome", false));
        HudRegistry.register(this.hudElement);
    }

    @Override
    public void onEnable() {
        this.lastBiome = null;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null || mc.level == null) {
            return;
        }
        String biome = biomeName();
        if (!Objects.equals(biome, this.lastBiome)) {
            if (this.lastBiome != null && this.getBooleanValueFromSettingName("Notify on new biome")
                    && Client.getInstance().notificationManager != null) {
                Client.getInstance().notificationManager.send(biome, dimensionName(mc.level.dimension()), 2500);
            }
            this.lastBiome = biome;
        }
    }

    /** The biome under the player, by its translated name. */
    public static String biomeName() {
        if (mc.player == null || mc.level == null) {
            return "-";
        }
        return mc.level.getBiome(mc.player.blockPosition()).unwrapKey().map(key -> {
            Identifier id = key.identifier();
            String translation = Util.makeDescriptionId("biome", id);
            return Language.getInstance().has(translation) ? I18n.get(translation) : title(id.getPath());
        }).orElse("-");
    }

    public static String dimensionName(ResourceKey<Level> dimension) {
        if (dimension == Level.OVERWORLD) {
            return JelloText.t("modtext.biomehud.overworld", "Overworld");
        }
        if (dimension == Level.NETHER) {
            return JelloText.t("modtext.biomehud.nether", "Nether");
        }
        return dimension == Level.END ? JelloText.t("modtext.biomehud.end", "End") : title(dimension.identifier().getPath());
    }

    /** The dot colour of a dimension. */
    public static int dimensionColour(ResourceKey<Level> dimension) {
        if (dimension == Level.NETHER) {
            return 0xFFE5534B;
        }
        return dimension == Level.END ? 0xFFC9A7FF : 0xFF9FD8FF;
    }

    private static String title(String path) {
        String words = path.replace('_', ' ');
        StringBuilder out = new StringBuilder(words.length());
        boolean start = true;
        for (char c : words.toCharArray()) {
            out.append(start ? Character.toUpperCase(c) : c);
            start = c == ' ';
        }
        return out.toString();
    }

    @EventTarget
    @LowestPriority
    public void onRender2D(EventRender2DOffset event) {
        if (!this.isEnabled() || mc.player == null || mc.level == null || HudState.isDebugOpen() || HudState.isHudHidden()
                || !this.hudElement.isShown()) {
            return;
        }
        boolean showBiome = this.getBooleanValueFromSettingName("Biome");
        boolean showDimension = this.getBooleanValueFromSettingName("Dimension");
        if (!showBiome && !showDimension) {
            return;
        }
        boolean dot = this.getBooleanValueFromSettingName("Colour dot");
        String biome = showBiome ? biomeName() : "";
        String dimension = showDimension ? dimensionName(mc.level.dimension()) : "";

        // Under Coords and ServerInfo, which draw at the stack's offset without moving it.
        float y = event.getYOffset() + slot();
        float textX = 8.0F + (dot ? 26.0F : 11.0F);
        float biomeWidth = biome.isEmpty() ? 0.0F : Panels.width(biome, TEXT);
        float gap = biome.isEmpty() || dimension.isEmpty() ? 0.0F : 8.0F;
        float width = textX - 8.0F + biomeWidth + gap + Panels.width(dimension, TEXT) + 11.0F;
        this.hudElement.track(8, Math.round(y), Math.round(width), Math.round(HEIGHT));
        this.hudElement.pushPlacement();

        int colour = dimensionColour(mc.level.dimension());
        HudUx.frame(() -> {
            if (dot) {
                HudUx.round(8.0F + 11.0F, y + (HEIGHT - 8.0F) / 2.0F, 8.0F, 8.0F, 4.0F, colour);
            }
            float textY = y + (HEIGHT - Panels.lineHeight(TEXT)) / 2.0F;
            Panels.text(textX, textY, biome, TEXT, Panels.white(0.95F));
            Panels.text(textX + biomeWidth + gap, textY, dimension, TEXT, Panels.white(biome.isEmpty() ? 0.95F : 0.6F));
        });
        this.hudElement.popPlacement();
    }

    /** Pixels below the stack's offset: after the coordinates line and the ServerInfo line, when they show. */
    private static float slot() {
        Coords coords = (Coords) Client.getInstance().moduleManager.getModuleByClass(Coords.class);
        ServerInfoHUD server = (ServerInfoHUD) Client.getInstance().moduleManager.getModuleByClass(ServerInfoHUD.class);
        boolean coordsOn = coords != null && coords.isEnabled();
        boolean serverOn = server != null && server.isEnabled();
        float y = 0.0F;
        if (coordsOn || serverOn) {
            y = 24.0F + (coordsOn ? coords.extraHeight() : 0);
        }
        if (serverOn) {
            y += 32.0F + server.extraHeight();
        }
        return y;
    }
}
