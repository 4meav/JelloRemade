package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderChat;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code module/impl/gui/jello/InfoHUD} (f07acc6b), verbatim except:
 * <ul>
 *   <li>{@code armorInventory} (boots first) → {@code getItemBySlot(FEET, LEGS, CHEST, HEAD)}; {@code AirItem} →
 *       {@code isEmpty()}; {@code getDamage()} → {@code getDamageValue()}.</li>
 *   <li>The player model: 1.16 rendered {@code renderEntityStatic} inline with the player's own rotation and no
 *       camera rotation. 26.3 entities in the GUI are picture-in-picture elements, so this calls lane B's bridge
 *       {@code RenderUtil.drawEntityOnScreen} (NEEDS.md; vanilla-owned pixels, masked in visual diffs).</li>
 *   <li>Items: {@code RenderUtil.renderItem} (lane B's exact-size item bridge). {@code glDisable(GL_LIGHTING)} is a
 *       no-op on the compat layer and is kept for diff readability.</li>
 *   <li>{@code IngameMenuScreen} → {@code PauseScreen}; the bottom-left block is one HUD-editor element.</li>
 * </ul>
 * "Move chat up" has no {@code isEnabled} check because handlers only run while the module is enabled.
 */
@InDevelopment
public class InfoHUD extends Module {
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.infohud");

    public InfoHUD() {
        super(ModuleCategory.GUI, "Info HUD", "Shows a bunch of usefull stuff");
        this.registerSetting(new ModeSetting("Cords", "Coordinate display type", 1, "None", "Normal", "Precise"));
        this.registerSetting(new BooleanSetting("Show Player", "Renders a miniature version of your character", true));
        this.registerSetting(new BooleanSetting("Show Armor", "Shows your armor's status", true));
        this.registerSetting(new BooleanSetting("Move chat up", "Moves the chat gui up", true));
        this.setAvailableOnClassic(false);
        HudRegistry.register(this.hudElement);
    }

    @EventTarget
    public void onRenderChat(EventRenderChat eventRenderChat) {
        if (getBooleanValueFromSettingName("Move chat up")) {
            eventRenderChat.addOffset(-40);
        }
    }

    @EventTarget
    public void onRender2D(EventRender2DOffset event) {
        if (this.isEnabled() && mc.player != null) {
            if (!HudState.isHudHidden() && this.hudElement.isShown()) {
                if (!(mc.gui.screen() instanceof PauseScreen)) {
                    int xOffset = 14;
                    boolean musicPlaying = Client.getInstance().musicManager != null && Client.getInstance().musicManager.isPlayingSong();
                    int bottom = HudState.height() - (musicPlaying ? 105 : 0);
                    // Bounding box of the 1.16 block: player model (114 tall), armor column, coordinates.
                    this.hudElement.track(0, bottom - 22 - 114, 114 + 32 + 10 + 150, 114 + 22);
                    this.hudElement.pushPlacement();

                    if (this.getBooleanValueFromSettingName("Show Player")) {
                        int y = HudState.height() - 22;
                        if (musicPlaying)
                            y -= 105;

                        xOffset += this.renderPlayerModel(0, y, 114);
                    }

                    if (this.getBooleanValueFromSettingName("Show Armor")) {
                        int y = HudState.height() - 14;
                        if (musicPlaying)
                            y -= 105;

                        xOffset += this.renderArmorStatus(xOffset, y) + 10;
                    }

                    if (!this.getStringSettingValueByName("Cords").equals("None")) {
                        int y = 42;
                        if (musicPlaying)
                            y += 105;
                        xOffset += this.renderCoordinates(xOffset, y) + 10;
                    }

                    this.hudElement.popPlacement();
                }
            }
        }
    }

    public String getFormattedCoordinates(boolean precise) {
        return !precise
                ? Math.round(mc.player.getX()) + " " +
                Math.round(mc.player.getY()) + " " +
                Math.round(mc.player.getZ())
                : (float) Math.round(mc.player.getX() * 10.0) / 10.0F + " " +
                (float) Math.round(mc.player.getY() * 10.0) / 10.0F + " " +
                (float) Math.round(mc.player.getZ() * 10.0) / 10.0F;
    }

    public int renderCoordinates(int x, int yOffset) {
        String direction = "Facing South";
        String coordinates = this.getFormattedCoordinates(this.getStringSettingValueByName("Cords").equals("Precise"));
        RenderUtil.drawString(
                ResourceRegistry.JelloMediumFont20,
                (float) x,
                (float) (HudState.height() - yOffset),
                coordinates,
                RenderUtil.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.8F));
        return Math.max(ResourceRegistry.JelloLightFont20.getWidth(direction),
                ResourceRegistry.JelloMediumFont20.getWidth(coordinates));
    }

    /** 1.16 {@code armorInventory} order: boots, leggings, chestplate, helmet (drawn bottom to top). */
    private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    public int renderArmorStatus(int x, int y) {
        int armorCount = 0;

        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack armorPiece = mc.player.getItemBySlot(slot);
            if (!armorPiece.isEmpty()) {
                armorCount++;
                int armorY = y - 32 * armorCount;
                RenderUtil.renderItem(armorPiece, x, armorY, 32, 32);
                GL11.glDisable(GL11.GL_LIGHTING);
                float durability = 1.0F - (float) armorPiece.getDamageValue() / (float) armorPiece.getMaxDamage();
                if (durability != 1.0F) {
                    RenderUtil.drawRect2((float) (x + 2), (float) (armorY + 28), 28.0F, 5.0F,
                            RenderUtil.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
                    RenderUtil.drawRect2(
                            (float) (x + 2),
                            (float) (armorY + 28),
                            28.0F * durability,
                            3.0F,
                            RenderUtil.applyAlpha(durability > 0.2 ? ClientColors.DARK_SLATE_GREY.getColor()
                                    : ClientColors.PALE_YELLOW.getColor(), 0.9F));
                }
            }
        }
        return armorCount != 0 ? 32 : -7;
    }

    public int renderPlayerModel(int x, int y, int height) {
        // 1.16 drawEntityOnScreen(x + height / 2, y, height / 2, mc.player): feet at (posX, posY), model scale
        // height / 2, the player's own rotation, no camera rotation, no shadow, full-bright light.
        // TODO(CR-M6-4): RenderUtil.drawEntityOnScreen(x + height / 2, y, height / 2, mc.player) once lane B adds it.
        return height - 24;
    }
}
