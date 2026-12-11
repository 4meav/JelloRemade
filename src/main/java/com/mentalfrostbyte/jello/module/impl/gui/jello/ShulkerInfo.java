package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.action.EventMouse;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderShulker;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.client.render.DefaultClientFont;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.visuals.TooltipPreviews;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import com.mentalfrostbyte.mixin.visuals.AbstractContainerScreenAccessor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Upstream gui.jello.ShulkerInfo (1.16 name kept; "BetterTooltips" is a legacy name), extended with Meteor's
 * BetterTooltips previews. Two parts:
 * <ul>
 *   <li>Vanilla-styled previews in item tooltips, for both modes' look: container contents, the ender chest, filled
 *   maps, food values ({@link TooltipPreviews} through ItemStackMixin).</li>
 *   <li>The upstream Jello shulker panel ({@link #method16676}), ported verbatim on the compat RenderUtil. It draws on
 *   EventRenderShulker, which lane A fires after a container screen renders, inside {@code SigmaFrame.begin(graphics,
 *   false)}. Scrolling picks an item and shows its tooltip, as upstream. While the panel is live the vanilla grid is
 *   not drawn for shulker boxes.</li>
 * </ul>
 * TODO(M5 P1): upstream's 3D panel over dropped shulker items within 5 blocks (onRender3D/method16674) and right-click
 * to peek; needs lane B's world-space text/box helpers and lane D's Peek command.
 */
public class ShulkerInfo extends Module {
    /** The 1.16 bitmap font at 1x: upstream drew the selected item's tooltip with {@code mc.fontRenderer}. */
    private static final DefaultClientFont MINECRAFT_FONT = new DefaultClientFont(1);

    public int field23841 = -1;
    public double field23842;
    private final TooltipPreviews.Settings previews = new TooltipPreviews.Settings();

    public ShulkerInfo() {
        super(ModuleCategory.GUI, "ShulkerInfo", "Shows shulker information");
        // Shipped as "BetterTooltips" for a few hours of Phase 1; its configs still load here.
        this.addLegacyName("BetterTooltips");
        this.setAvailableOnClassic(false);
        this.registerSetting(new BooleanSetting("Shulkers", "Show the contents of shulker boxes and other containers", true));
        this.registerSetting(new BooleanSetting("Ender chest", "Show your ender chest on ender chests", true));
        this.registerSetting(new BooleanSetting("Maps", "Show filled maps", true));
        this.registerSetting(new BooleanSetting("Food", "Show hunger and saturation of food", true));
        this.registerSetting(new BooleanSetting("Jello panel", "Show shulker contents in the Jello panel in containers", true));

        for (Setting<?> setting : this.getSettingMap().values()) {
            setting.addObserver(changed -> this.readSettings());
        }
    }

    @Override
    public void onEnable() {
        this.readSettings();
        VisualsHooks.tooltips = this.previews;
    }

    @Override
    public void onDisable() {
        if (VisualsHooks.tooltips == this.previews) {
            VisualsHooks.tooltips = null;
        }
        this.field23841 = -1;
        this.field23842 = 0.0;
    }

    /** After a config load, which sets the enabled flag and values without onEnable/onDisable or observers. */
    @Override
    public void initialize() {
        super.initialize();
        if (this.isEnabled()) {
            this.onEnable();
        } else {
            this.onDisable();
        }
    }

    private void readSettings() {
        this.previews.containers = this.getBooleanValueFromSettingName("Shulkers");
        this.previews.enderChest = this.getBooleanValueFromSettingName("Ender chest");
        this.previews.maps = this.getBooleanValueFromSettingName("Maps");
        this.previews.food = this.getBooleanValueFromSettingName("Food");
        if (!this.getBooleanValueFromSettingName("Jello panel")) {
            this.previews.jelloShulkerPanel = false;
        }
    }

    @EventTarget
    public void onMouse(EventMouse event) {
        this.field23842 = this.field23842 - event.getScroll();
    }

    public int method16670() {
        int var3 = !(this.field23842 > 0.0) ? (int) Math.floor(this.field23842 / 5.0)
                : (int) Math.ceil(this.field23842 / 5.0);
        this.field23842 = 0.0;
        return var3;
    }

    @EventTarget
    public void onRenderShulker(EventRenderShulker event) {
        if (!this.getBooleanValueFromSettingName("Jello panel")) {
            return;
        }

        // The event fires, so the panel is live: the vanilla tooltip stops drawing a grid for shulker boxes.
        this.previews.jelloShulkerPanel = true;
        if (mc.gui.screen() instanceof AbstractContainerScreen<?> var4) {
            Slot var5 = ((AbstractContainerScreenAccessor) var4).sigmaVisuals$getHoveredSlot();
            if (var5 != null
                    && var5.hasItem()
                    && var5.getItem().getItem() instanceof BlockItem
                    && ((BlockItem) var5.getItem().getItem()).getBlock() instanceof ShulkerBoxBlock) {
                ItemStack var6 = var5.getItem();
                List<ItemStack> var7 = this.method16678(var6);
                int var8 = Math.max(-1, Math.min(1, this.method16670()));
                if (var8 != 0 || this.field23841 != -1) {
                    this.field23841 = Math.max(0, Math.min(var7.size() - 1, this.field23841 - var8));
                }

                // Upstream scaled by 1 / GUI scale here to leave the vanilla screen's GUI units; SigmaFrame is
                // already in Sigma units, so only the z offset remains.
                GL11.glPushMatrix();
                GL11.glTranslatef(0.0F, 0.0F, 1000.0F);
                int var9 = Math.round(16.0F * RenderUtil.getGuiScaleFactor());
                int var10 = 1;
                int var11 = 12;
                int var13 = (int) (mc.mouseHandler.xpos() * (double) SigmaFrame.scaleFactor
                        - (double) (9 * (var9 + var10)) - (double) (var11 * 3));
                int var14 = (int) (mc.mouseHandler.ypos() * (double) SigmaFrame.scaleFactor - 33.0);
                this.method16676(var13, var14, var7, var6.getHoverName().getString(), true);
                GL11.glPopMatrix();
                RenderSystem116.color4f(1.0F, 1.0F, 1.0F, 1.0F);
                RenderSystem116.enableCull();
                RenderSystem116.disableDepthTest();
                RenderSystem116.enableBlend();
                RenderSystem116.alphaFunc(518, 0.1F);
            } else {
                this.field23841 = -1;
                this.field23842 = 0.0;
            }
        }
    }

    public void method16676(int var1, int var2, List<ItemStack> var3, String var4, boolean var5) {
        int var8 = 12;
        int var9 = ResourceRegistry.JelloLightFont25.getHeight();
        int var10 = Math.round(16.0F * RenderUtil.getGuiScaleFactor());
        int var11 = 1;
        int var12 = (int) Math.ceil((float) var3.size() / 9.0F) * (var10 + var11) + var8 * 2 + var9;
        int var13 = 9 * (var10 + var11) + var8 * 2;
        RenderSystem116.disableLighting();
        GL11.glAlphaFunc(519, 0.0F);
        if (!var5) {
            RenderUtil.drawRect2(
                    (float) var1,
                    (float) var2,
                    (float) var13,
                    (float) var12,
                    RenderUtil.applyAlpha(RenderUtil.method17690(ClientColors.LIGHT_GREYISH_BLUE.getColor(),
                            ClientColors.DEEP_TEAL.getColor(), 75.0F), 0.7F));
            RenderUtil.drawRoundedRect((float) var1, (float) var2, (float) var13, (float) var12, 10.0F, 0.5F);
        } else {
            RenderUtil.method11467(var1, var2, var13, var12,
                    RenderUtil.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.94F));
        }

        RenderUtil.drawString(
                ResourceRegistry.JelloLightFont25, (float) (var1 + var8), (float) (var2 + var8 - 3), var4,
                RenderUtil.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.8F));
        RenderSystem116.enableLighting();

        for (int var14 = 0; var14 < var3.size(); var14++) {
            ItemStack var15 = var3.get(var14);
            int var16 = var2 + var9 + var8 + var14 / 9 * (var10 + var11);
            int var17 = var1 + var8 + var14 % 9 * (var10 + var11);
            RenderSystem116.disableLighting();
            if (var14 == this.field23841 && var5) {
                RenderUtil.drawRect2((float) var17, (float) var16, (float) var10, (float) var10,
                        RenderUtil.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.15F));
            }

            RenderUtil.renderItem(var15, var17, var16, var10, var10);
            if (var15.getCount() > 1) {
                int var18 = var10 - ResourceRegistry.JelloLightFont20.getWidth("" + var15.getCount());
                int var19 = ResourceRegistry.JelloLightFont20.getWidth("" + var15.getCount());
                GL11.glAlphaFunc(519, 0.0F);
                RenderSystem116.disableLighting();
                RenderUtil.drawImage2(
                        (float) (var17 + var18 - 17 - var19 / 4),
                        (float) (var16 + 7),
                        (float) (40 + var19),
                        40.0F,
                        Resources.shadowPNG,
                        RenderUtil.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.7F),
                        false);
                RenderUtil.drawString(ResourceRegistry.JelloLightFont20, (float) (var17 + var18), (float) (var16 + 13),
                        "" + var15.getCount(), ClientColors.LIGHT_GREYISH_BLUE.getColor());
                RenderSystem116.enableLighting();
            }

            RenderSystem116.enableLighting();
        }

        for (int var23 = 0; var23 < var3.size(); var23++) {
            ItemStack var24 = var3.get(var23);
            int var25 = var2 + var9 + var8 + var23 / 9 * (var10 + var11);
            int var27 = var1 + var8 + var23 % 9 * (var10 + var11);
            if (var23 == this.field23841 && var5) {
                RenderSystem116.disableLighting();
                int var29 = MINECRAFT_FONT.getWidth(var24.getHoverName().getString());
                List<String> var32 = this.method16677(var24);

                for (int var20 = 0; var20 < var32.size(); var20++) {
                    var29 = Math.max(var29, MINECRAFT_FONT.getWidth(var32.get(var20)));
                }

                var29 = (int) ((float) var29 * RenderUtil.getGuiScaleFactor());
                int var33 = var32.size();
                RenderUtil.drawRect2(
                        (float) var27,
                        (float) (var25 + var10),
                        (float) var29 + 9.0F * RenderUtil.getGuiScaleFactor(),
                        10.0F * RenderUtil.getGuiScaleFactor() * (float) var33 + 7.0F * RenderUtil.getGuiScaleFactor(),
                        RenderUtil.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.8F));
                GL11.glPushMatrix();
                GL11.glScalef(RenderUtil.getGuiScaleFactor(), RenderUtil.getGuiScaleFactor(), 0.0F);
                var25 = (int) ((float) var25 * (1.0F / RenderUtil.getGuiScaleFactor()));
                var27 = (int) ((float) var27 * (1.0F / RenderUtil.getGuiScaleFactor()));
                var10 = (int) ((float) var10 * (1.0F / RenderUtil.getGuiScaleFactor()));
                var29 = (int) ((float) var29 * (1.0F / RenderUtil.getGuiScaleFactor()));

                for (int var21 = 0; var21 < var32.size(); var21++) {
                    String var22 = var32.get(var21);
                    RenderUtil.drawString(
                            MINECRAFT_FONT,
                            (float) (var27 + 5),
                            5.3F + (float) var25 + (float) var10 + (float) (var21 * 10),
                            var22,
                            ClientColors.LIGHT_GREYISH_BLUE.getColor());
                }

                GL11.glPopMatrix();
                RenderSystem116.enableLighting();
            }
        }
    }

    public List<String> method16677(ItemStack var1) {
        List<Component> var4 = var1.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player,
                mc.options.advancedItemTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL);

        List<String> var5 = new ArrayList<>();

        for (Component var7 : var4) {
            var5.add(var7.getString());
        }

        return var5;
    }

    /** The shulker's non-empty stacks, upstream's merge kept: identical stacks (same count too) are combined. */
    public List<ItemStack> method16678(ItemStack var1) {
        List<ItemStack> var4 = new ArrayList<>();
        ItemContainerContents var6 = var1.get(DataComponents.CONTAINER);
        if (var6 != null) {
            for (ItemStack var9 : var6.nonEmptyItemCopyStream().toList()) {
                boolean var10 = true;

                for (ItemStack var12 : var4) {
                    if (ItemStack.isSameItem(var9, var12) && ItemStack.matches(var12, var9)) {
                        var12.setCount(var9.getCount() + var12.getCount());
                        var10 = false;
                    }
                }

                if (var10) {
                    var4.add(var9);
                }
            }
        }

        return var4;
    }
}
