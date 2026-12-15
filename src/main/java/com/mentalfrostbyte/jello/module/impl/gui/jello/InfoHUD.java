package com.mentalfrostbyte.jello.module.impl.gui.jello;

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
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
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
 *   <li>Drawn on UI 6 in logical units, following the style switch (Jello 6: coordinates in a glass pill).</li>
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
        // Logical units from here; track() takes Sigma units.
        float screenHeight = HudState.height() / HudCanvas.k();
        int bottom = Math.round(screenHeight) - lift;
        boolean showPlayer = this.getBooleanValueFromSettingName("Show Player");
        boolean modelBeside = showPlayer && this.playerModel.isAtDefaultPlace()
                && HudLayoutStore.get(this.playerModel).shown();
        int left = modelBeside ? InfoHudPlayerModel.WIDTH + 2 * 10 : 14;
        int armorCount = !showPlayer && this.getBooleanValueFromSettingName("Show Armor") ? this.countArmor() : 0;
        boolean coords = !this.getStringSettingValueByName("Cords").equals("None");

        // Bounding box of the block: the 1.16 armour column (if drawn) and the coordinates.
        float width = (armorCount > 0 ? 32 + 10 : 0) + (coords ? this.coordinatesWidth() : 0);
        int top = armorCount > 0 ? bottom - 14 - 32 * armorCount : bottom - 42;
        this.hudElement.track(HudCanvas.sigma(left), HudCanvas.sigma(top), Math.max(HudCanvas.sigma(width), 1),
                HudCanvas.sigma(bottom - 14 + 6 - top));
        this.hudElement.pushPlacement();

        HudCanvas.draw(c -> {
            int x = left;
            if (armorCount > 0) {
                x += this.renderArmorStatus(c, x, bottom - 14) + 10;
            }
            if (coords) {
                this.renderCoordinates(c, x, screenHeight - (42 + lift));
            }
        });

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

    private float coordinatesWidth() {
        String coordinates = this.getFormattedCoordinates(this.getStringSettingValueByName("Cords").equals("Precise"));
        return Math.max(HudLook.text().width("Facing South", 20), HudLook.strong().width(coordinates, 20));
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

    private void renderCoordinates(Ui6Canvas c, float x, float y) {
        String coordinates = this.getFormattedCoordinates(this.getStringSettingValueByName("Cords").equals("Precise"));
        if (HudLook.six()) {
            // the Jello 6 coordinates pill
            float width = HudLook.strong().width(coordinates, 16) + 24.0F;
            HudLook.card(c, x - 2.0F, y - 1.0F, width, 28.0F);
            c.text(HudLook.strong(), coordinates, x + 10.0F, y + 13.0F - HudLook.strong().lineHeight(16) / 2.0F, 16, 0xFFFFFFFF);
            return;
        }
        c.text(HudLook.strong(), coordinates, x, y, 20, HudLook.alpha(0xFEFEFE, 0.8F));
    }

    /** 1.16 {@code armorInventory} order: boots, leggings, chestplate, helmet (drawn bottom to top). */
    private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    private int renderArmorStatus(Ui6Canvas c, int x, int y) {
        int armorCount = 0;

        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack armorPiece = mc.player.getItemBySlot(slot);
            if (!armorPiece.isEmpty()) {
                armorCount++;
                int armorY = y - 32 * armorCount;
                // An undamaged copy, so vanilla's durability bar does not sit under the Jello one.
                ItemStack icon = armorPiece.copy();
                if (icon.isDamageableItem()) {
                    icon.setDamageValue(0);
                }
                c.item(icon, x, armorY, 32, false);
                float durability = 1.0F - (float) armorPiece.getDamageValue() / (float) armorPiece.getMaxDamage();
                if (durability != 1.0F) {
                    c.rect(x + 2, armorY + 28, 28.0F, 5.0F, HudLook.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
                    c.rect(x + 2, armorY + 28, 28.0F * durability, 3.0F, HudLook.alpha(durability > 0.2
                            ? ClientColors.DARK_SLATE_GREY.getColor() : ClientColors.PALE_YELLOW.getColor(), 0.9F));
                }
            }
        }
        return armorCount != 0 ? 32 : -7;
    }
}
