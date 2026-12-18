package com.mentalfrostbyte.jello.preview;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.gui.InventoryPreview;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.List;
import com.mentalfrostbyte.compat.HudCompat;

/**
 * Glue between the game and lane PREVIEW's modules. {@link #install()} registers the Fabric callbacks once (from the
 * modules' constructors); the {@code mixin.preview} injectors call the static entry points. Every entry point does
 * nothing unless its module is registered and enabled.
 */
public final class PreviewHooks {
    private static boolean installed;

    private PreviewHooks() {
    }

    public static void install() {
        if (installed) {
            return;
        }
        installed = true;

        ClientTooltipComponentCallback.EVENT.register(data -> data instanceof JelloTooltip.Data preview ? new JelloTooltip(preview.content()) : null);
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> addShiftHint(stack, lines));
        ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> ContainerWatcher.onScreenInit(screen));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide()) {
                ContainerWatcher.onUseBlock(level, hit.getBlockPos());
            }
            return InteractionResult.PASS;
        });
        ClientTickEvents.END_CLIENT_TICK.register(ContainerWatcher::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
            ContainerWatcher.reset();
            ContainerMemory.clear();
            EnderChestCache.clearLoaded();
        });
        HudCompat.attachElementAfter(VanillaHudElements.HELD_ITEM_TOOLTIP, id("held_item_preview"), HeldPreviewHud::extract);
        HudCompat.attachElementAfter(VanillaHudElements.CROSSHAIR, id("container_memory"), ContainerMemory::extractHud);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("sigma", path);
    }

    /** {@code ItemStack.getTooltipImage} RETURN: the Jello preview of {@code stack}, or null to keep vanilla's. */
    public static @Nullable TooltipComponent tooltipImage(ItemStack stack) {
        InventoryPreview module = InventoryPreview.active();
        if (module == null) {
            return null;
        }
        PreviewContent content = Previews.forTooltip(stack, module);
        return content != null ? new JelloTooltip.Data(content) : null;
    }

    /** The Jello component of a tooltip about to be drawn, or null if it has none. */
    public static @Nullable ClientTooltipComponent findJello(List<ClientTooltipComponent> components) {
        for (ClientTooltipComponent component : components) {
            if (component instanceof JelloTooltip) {
                return component;
            }
        }
        return null;
    }

    private static void addShiftHint(ItemStack stack, List<Component> lines) {
        InventoryPreview module = InventoryPreview.active();
        if (module != null && module.on(InventoryPreview.SHIFT_ONLY) && !Minecraft.getInstance().hasShiftDown()
                && Previews.hasPreview(stack, module)) {
            lines.add(Component.literal(JelloText.t("preview.holdShift", "Hold Shift to preview")).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /**
     * {@code AbstractContainerScreen.mouseClicked} HEAD: a middle click on a shulker box with contents opens the peek
     * screen. Returns true if it consumed the click.
     */
    public static boolean middleClickPeek(@Nullable Slot hovered, MouseButtonEvent event) {
        InventoryPreview module = InventoryPreview.active();
        if (module == null || !module.on(InventoryPreview.PEEK) || event.button() != InputConstants.MOUSE_BUTTON_MIDDLE
                || hovered == null || !Previews.isShulker(hovered.getItem()) || Previews.shulker(hovered.getItem()) == null) {
            return false;
        }

        PeekScreen.open(hovered.getItem());
        return true;
    }
}
