package com.mentalfrostbyte.jello.module.impl.gui.legit;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Health on one row, absorption included, in place of vanilla's stacked rows. "Layers" colours each further 20 health,
 * "Number" writes it, "Squeeze" overlaps every heart. It only redraws vanilla's own hearts (and, when asked, the
 * mount's); the higher layer colours are made from the current resource pack's heart sprite.
 */
public class CompactHearts extends Module {
    static final String STYLE = "Style";
    static final String ABSORPTION = "Absorption";
    static final String NUMBER = "Show number";
    static final String LOWER_ARMOR = "Lower armour bar";
    static final String MOUNT = "Mount hearts too";

    private static final int GOLD_TEXT = 0xFFFFD750;
    private static final int WHITE_TEXT = 0xFFFFFFFF;
    /** Layer 0 is vanilla's red; each further 20 health takes the next colour. */
    private static final int[] LAYERS = {0, 0xFF8A14, 0x9BD43A, 0x3ED6C5, 0x4C8CFF, 0xB26BFF};
    private static final Map<String, Identifier> TINTED = new HashMap<>();

    public CompactHearts() {
        super(ModuleCategory.GUI, "Compact Hearts", "Your health on one row, absorption included");
        this.registerSetting(new ModeSetting(STYLE, "How the one row shows high health", 0, "Layers", "Number", "Squeeze"));
        this.registerSetting(new ModeSetting(ABSORPTION, "Gold hearts after the row, or over it", 0, "Beside", "On top"));
        this.registerSetting(new BooleanSetting(NUMBER, "Write how many absorption hearts you have", true));
        this.registerSetting(new BooleanSetting(LOWER_ARMOR, "Move the armour bar down onto the hearts", true));
        this.registerSetting(new BooleanSetting(MOUNT, "Put your mount's hearts on one row as well", false));
    }

    /** The module when it is on, else null. Read by the HUD mixin. */
    public static @Nullable CompactHearts active() {
        Client client = Client.getInstance();
        CompactHearts module = client == null ? null : client.getModule(CompactHearts.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public boolean lowersArmor() {
        return this.getBooleanValueFromSettingName(LOWER_ARMOR);
    }

    public boolean compactsMount() {
        return this.getBooleanValueFromSettingName(MOUNT);
    }

    /** Draws the row where vanilla's first row goes: ({@code left}, {@code y}) in GUI pixels. */
    public void draw(GuiGraphicsExtractor graphics, Player player, int left, int y, float maxHealth, int health,
                     int oldHealth, int absorption, boolean blink) {
        boolean hardcore = player.level().getLevelData().isHardcore();
        String type = type(player);
        String container = "container" + (hardcore ? "_hardcore" : "") + (blink ? "_blinking" : "");
        if (health + absorption <= 4) {
            y += (int) (System.currentTimeMillis() / 100L & 1L); // vanilla's low-health shiver, on the whole row
        }
        switch (this.getStringSettingValueByName(STYLE)) {
            case "Number" -> this.number(graphics, left, y, container, type, hardcore, health, absorption);
            case "Squeeze" -> this.squeeze(graphics, left, y, container, type, hardcore, maxHealth, health, absorption);
            default -> this.layers(graphics, left, y, container, type, hardcore, health, oldHealth, absorption, blink);
        }
    }

    private void layers(GuiGraphicsExtractor graphics, int left, int y, String container, String type, boolean hardcore,
                        int health, int oldHealth, int absorption, boolean blink) {
        int layer = Math.max(0, (health - 1) / 20);
        int top = health - layer * 20;
        for (int i = 0; i < 10; i++) {
            int x = left + i * 8;
            sprite(graphics, container, x, y);
            if (blink && layer == 0 && i * 2 < Math.min(20, oldHealth)) {
                sprite(graphics, name(type, hardcore, i * 2 + 1 == oldHealth) + "_blinking", x, y);
            }
            if (layer > 0 && i * 2 + 1 >= top) {
                this.heart(graphics, x, y, layer - 1, type, hardcore, false);
            }
            if (i * 2 < top) {
                this.heart(graphics, x, y, layer, type, hardcore, i * 2 + 1 == top);
            }
        }
        if (absorption <= 0) {
            return;
        }
        if ("On top".equals(this.getStringSettingValueByName(ABSORPTION))) {
            for (int i = 0; i < Math.min(10, (absorption + 1) / 2); i++) {
                sprite(graphics, "absorbing" + (hardcore ? "_hardcore" : "") + (i * 2 + 1 == absorption ? "_half" : "_full"),
                        left + i * 8, y);
            }
            if (this.getBooleanValueFromSettingName(NUMBER) && absorption > 20) {
                text(graphics, Integer.toString((absorption + 1) / 2), left + 83, y + 1, GOLD_TEXT);
            }
            return;
        }
        int x = left + 82;
        sprite(graphics, container, x, y);
        sprite(graphics, "absorbing" + (hardcore ? "_hardcore" : "") + "_full", x, y);
        if (this.getBooleanValueFromSettingName(NUMBER)) {
            text(graphics, Integer.toString((absorption + 1) / 2), x + 9, y + 1, GOLD_TEXT);
        }
    }

    private void number(GuiGraphicsExtractor graphics, int left, int y, String container, String type, boolean hardcore,
                        int health, int absorption) {
        sprite(graphics, container, left, y);
        sprite(graphics, name(type, hardcore, false), left, y);
        String text = Integer.toString(health);
        text(graphics, text, left + 11, y + 1, WHITE_TEXT);
        if (absorption > 0) {
            int x = left + 15 + Minecraft.getInstance().font.width(text);
            sprite(graphics, container, x, y);
            sprite(graphics, "absorbing" + (hardcore ? "_hardcore" : "") + "_full", x, y);
            text(graphics, Integer.toString(absorption), x + 11, y + 1, GOLD_TEXT);
        }
    }

    private void squeeze(GuiGraphicsExtractor graphics, int left, int y, String container, String type, boolean hardcore,
                         float maxHealth, int health, int absorption) {
        int red = (int) Math.ceil(Math.max(maxHealth, health) / 2.0);
        int total = red + (absorption + 1) / 2;
        float step = total <= 10 ? 8.0F : 72.0F / (total - 1);
        for (int i = 0; i < total; i++) {
            int x = left + Math.round(i * step);
            sprite(graphics, container, x, y);
            if (i < red) {
                if (i * 2 < health) {
                    sprite(graphics, name(type, hardcore, i * 2 + 1 == health), x, y);
                }
            } else {
                int gold = (i - red) * 2 + 1;
                sprite(graphics, "absorbing" + (hardcore ? "_hardcore" : "") + (gold == absorption ? "_half" : "_full"), x, y);
            }
        }
    }

    /** The mount's health as one heart and a number, ending at {@code right}. */
    public void drawMount(GuiGraphicsExtractor graphics, LivingEntity mount, int right, int y) {
        String text = Integer.toString((int) Math.ceil(mount.getHealth()));
        int x = right - 9;
        graphics.blitSprite(GuiPipeline.TEXTURED, Identifier.withDefaultNamespace("hud/heart/vehicle_container"), x, y, 9, 9);
        graphics.blitSprite(GuiPipeline.TEXTURED, Identifier.withDefaultNamespace("hud/heart/vehicle_full"), x, y, 9, 9);
        text(graphics, text, x - 2 - Minecraft.getInstance().font.width(text), y + 1, WHITE_TEXT);
    }

    private static String type(Player player) {
        if (player.hasEffect(MobEffects.POISON)) {
            return "poisoned_";
        }
        if (player.hasEffect(MobEffects.WITHER)) {
            return "withered_";
        }
        return player.isFullyFrozen() ? "frozen_" : "";
    }

    private static String name(String type, boolean hardcore, boolean half) {
        return type + (hardcore ? "hardcore_" : "") + (half ? "half" : "full");
    }

    private void heart(GuiGraphicsExtractor graphics, int x, int y, int layer, String type, boolean hardcore, boolean half) {
        if (layer <= 0 || !type.isEmpty()) {
            sprite(graphics, name(type, hardcore, half), x, y);
            return;
        }
        int color = LAYERS[Math.min(layer, LAYERS.length - 1)];
        Identifier tinted = tinted(name("", hardcore, half), color);
        if (tinted == null) {
            sprite(graphics, name(type, hardcore, half), x, y);
        } else {
            graphics.blit(GuiPipeline.TEXTURED, tinted, x, y, 0.0F, 0.0F, 9, 9, 9, 9);
        }
    }

    private static void sprite(GuiGraphicsExtractor graphics, String name, int x, int y) {
        graphics.blitSprite(GuiPipeline.TEXTURED, Identifier.withDefaultNamespace("hud/heart/" + name), x, y, 9, 9);
    }

    private static void text(GuiGraphicsExtractor graphics, String text, int x, int y, int color) {
        graphics.text(Minecraft.getInstance().font, text, x, y, color, true);
    }

    /**
     * The resource pack's heart sprite with its red recoloured, made once. Multiplying the sprite by a tint cannot turn
     * red into orange or blue, so the red pixels are redrawn at their own brightness.
     */
    private static @Nullable Identifier tinted(String heart, int rgb) {
        String key = heart + "_" + Integer.toHexString(rgb);
        Identifier id = TINTED.get(key);
        if (id != null) {
            return id;
        }
        Minecraft mc = Minecraft.getInstance();
        var resource = mc.getResourceManager().getResource(Identifier.withDefaultNamespace("textures/gui/sprites/hud/heart/" + heart + ".png"));
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
            for (int x = 0; x < image.getWidth(); x++) {
                for (int y = 0; y < image.getHeight(); y++) {
                    int argb = image.getPixel(x, y);
                    int r = argb >> 16 & 0xFF;
                    int g = argb >> 8 & 0xFF;
                    if (argb >>> 24 != 0 && r > 60 && r > g * 1.4F) {
                        float k = r / 255.0F;
                        image.setPixel(x, y, argb & 0xFF000000 | Math.round((rgb >> 16 & 0xFF) * k) << 16
                                | Math.round((rgb >> 8 & 0xFF) * k) << 8 | Math.round((rgb & 0xFF) * k));
                    }
                }
            }
            id = Identifier.fromNamespaceAndPath("sigma", "compact_hearts/" + key);
            // 26.4 has no DynamicTexture: the pixels are uploaded once and the image freed, as vanilla's favicons do.
            TextureResources texture = TextureResources.from2dImage(() -> "compact heart " + key, image);
            mc.getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
            TINTED.put(key, id);
            return id;
        } catch (IOException e) {
            return null;
        }
    }
}
