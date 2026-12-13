package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderChat;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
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
 *   <li>The player model is its own HUD element now, {@link InfoHudPlayerModel} (redesign 4, approved by the user):
 *       the model with armour bars beside it and active effects. "Show Player" shows it and "Show Armor" its bars.
 *       While it sits at its default place the coordinates are drawn to its right, as 1.16 drew them right of the
 *       model; with "Show Player" off and "Show Armor" on, the 1.16 armour column comes back in front of them.</li>
 *   <li>Items: {@code RenderUtil.renderItem} (lane B's exact-size item bridge). {@code glDisable(GL_LIGHTING)} is a
 *       no-op on the compat layer and is kept for diff readability.</li>
 *   <li>{@code IngameMenuScreen} → {@code PauseScreen}; the bottom-left block is one HUD-editor element.</li>
 * </ul>
 * "Move chat up" has no {@code isEnabled} check because handlers only run while the module is enabled.
 */
public class InfoHUD extends Module {
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.infohud");
    private final InfoHudPlayerModel playerModel = new InfoHudPlayerModel(this);

    public InfoHUD() {
        super(ModuleCategory.GUI, "Info HUD", "Shows a bunch of usefull stuff");
        this.registerSetting(new ModeSetting("Cords", "Coordinate display type", 1, "None", "Normal", "Precise"));
        this.registerSetting(new BooleanSetting("Show Player", "Renders a miniature version of your character", true));
        this.registerSetting(new BooleanSetting("Show Armor", "Shows your armor's status", true));
        this.registerSetting(new BooleanSetting("Move chat up", "Moves the chat gui up", true));
        this.setAvailableOnClassic(false);
        HudRegistry.register(this.hudElement);
        HudRegistry.register(this.playerModel);
    }

    @EventTarget
    public void onRenderChat(EventRenderChat eventRenderChat) {
        if (getBooleanValueFromSettingName("Move chat up")) {
            eventRenderChat.addOffset(-40);
        }
    }

    @EventTarget
    public void onRender2D(EventRender2DOffset event) {
        if (!this.isEnabled() || mc.player == null || HudState.isHudHidden() || !this.hudElement.isShown()
                || mc.gui.screen() instanceof PauseScreen) {
            return;
        }

        int lift = InfoHudPlayerModel.musicPlaying() ? 105 : 0;
        int bottom = HudState.height() - lift;
        boolean showPlayer = this.getBooleanValueFromSettingName("Show Player");
        boolean modelBeside = showPlayer && this.playerModel.isAtDefaultPlace()
                && HudLayoutStore.get(this.playerModel).shown();
        int left = modelBeside ? InfoHudPlayerModel.WIDTH + 2 * 10 : 14;
        int armorCount = !showPlayer && this.getBooleanValueFromSettingName("Show Armor") ? this.countArmor() : 0;
        boolean coords = !this.getStringSettingValueByName("Cords").equals("None");

        // Bounding box of the block: the 1.16 armour column (if drawn) and the coordinates.
        int width = (armorCount > 0 ? 32 + 10 : 0) + (coords ? this.coordinatesWidth() : 0);
        int top = armorCount > 0 ? bottom - 14 - 32 * armorCount : bottom - 42;
        this.hudElement.track(left, top, Math.max(width, 1), bottom - 14 + 6 - top);
        this.hudElement.pushPlacement();

        int x = left;
        if (armorCount > 0) {
            x += this.renderArmorStatus(x, bottom - 14) + 10;
        }
        if (coords) {
            this.renderCoordinates(x, 42 + lift);
        }

        this.hudElement.popPlacement();
    }

    private int countArmor() {
        int count = 0;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (!mc.player.getItemBySlot(slot).isEmpty()) {
                count++;
            }
        }
        return count;
    }

    private int coordinatesWidth() {
        String coordinates = this.getFormattedCoordinates(this.getStringSettingValueByName("Cords").equals("Precise"));
        return Math.max(ResourceRegistry.JelloLightFont20.getWidth("Facing South"), ResourceRegistry.JelloMediumFont20.getWidth(coordinates));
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
}
