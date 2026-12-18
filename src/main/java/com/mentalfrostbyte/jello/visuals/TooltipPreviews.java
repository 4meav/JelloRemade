package com.mentalfrostbyte.jello.visuals;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.gui.ui6.vanilla.VanillaUi;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import com.mentalfrostbyte.compat.DyeCompat;

/**
 * ShulkerInfo previews (Meteor's ShulkerInfo): container contents (shulker boxes and anything with a
 * {@code container} component), the ender chest, filled maps and food values. Supplied through
 * {@code ItemStack.getTooltipImage()} (visuals mixin) and drawn by the vanilla tooltip as extra components.
 * <p>
 * This is the vanilla-styled path, usable in both client modes. The Jello ShulkerInfo panel (old look, drawn with the
 * compat RenderUtil) lives in the module; while it is live, shulker boxes in container screens get no vanilla grid.
 */
public final class TooltipPreviews {
    private static final int SLOT = 18;
    private static final int PADDING = 2;
    private static final int SATURATION = 0xFFFFC94A;
    private static final Identifier FOOD_FULL = Identifier.withDefaultNamespace("hud/food_full");
    private static final Identifier FOOD_HALF = Identifier.withDefaultNamespace("hud/food_half");
    private static final Identifier FOOD_EMPTY = Identifier.withDefaultNamespace("hud/food_empty");
    private static boolean registered;

    private TooltipPreviews() {
    }

    /** Which previews ShulkerInfo shows. */
    public static final class Settings {
        public volatile boolean containers = true;
        public volatile boolean enderChest = true;
        public volatile boolean maps = true;
        public volatile boolean food = true;
        /** The Jello ShulkerInfo panel draws shulker boxes in container screens: no vanilla grid for them. */
        public volatile boolean jelloShulkerPanel;
    }

    /** A container grid: {@code items} in slot order (empties keep their place), 9 per row. */
    public record ContainerPreview(List<ItemStack> items, int tint) implements TooltipComponent {
    }

    public record MapPreview(MapId id) implements TooltipComponent {
    }

    public record FoodPreview(int nutrition, float saturation) implements TooltipComponent {
    }

    /** The preview for {@code stack}, or empty when it has none or ShulkerInfo is off. */
    public static Optional<TooltipComponent> preview(ItemStack stack) {
        Settings settings = VisualsHooks.tooltips;
        if (settings == null || stack.isEmpty()) {
            return Optional.empty();
        }

        ensureRegistered();
        if (settings.containers) {
            ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
            if (contents != null && contents.nonEmptyItemCopyStream().findAny().isPresent()) {
                boolean shulker = stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock;
                if (shulker && settings.jelloShulkerPanel && Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?>) {
                    return Optional.empty();
                }
                int size = shulker ? 27 : Math.max(9, (contents.size() + 8) / 9 * 9);
                NonNullList<ItemStack> items = NonNullList.withSize(size, ItemStack.EMPTY);
                contents.copyInto(items);
                return Optional.of(new ContainerPreview(items, shulker ? shulkerTint(stack) : 0xF0100010));
            }
        }

        if (settings.enderChest && stack.is(Items.ENDER_CHEST)) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null) {
                Container enderChest = minecraft.player.getEnderChestInventory();
                NonNullList<ItemStack> items = NonNullList.withSize(enderChest.getContainerSize(), ItemStack.EMPTY);
                boolean any = false;
                for (int i = 0; i < items.size(); i++) {
                    items.set(i, enderChest.getItem(i));
                    any |= !items.get(i).isEmpty();
                }

                // The client only knows the ender chest after one has been opened on this server.
                if (any) {
                    return Optional.of(new ContainerPreview(items, 0xF0102018));
                }
            }
        }

        if (settings.maps) {
            MapId mapId = stack.get(DataComponents.MAP_ID);
            if (mapId != null && Minecraft.getInstance().level != null && MapItem.getSavedData(mapId, Minecraft.getInstance().level) != null) {
                return Optional.of(new MapPreview(mapId));
            }
        }

        if (settings.food) {
            FoodProperties food = stack.get(DataComponents.FOOD);
            if (food != null && food.nutrition() > 0) {
                return Optional.of(new FoodPreview(food.nutrition(), food.saturation()));
            }
        }

        return Optional.empty();
    }

    private static int shulkerTint(ItemStack stack) {
        DyeColor color = stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock shulkerBox
            ? shulkerBox.getColor()
            : null;
        if (color == null) {
            return 0xF0402050;
        }

        int rgb = DyeCompat.textureDiffuse(color) & 0xFFFFFF;
        // Darken so the slots stay readable.
        int r = (rgb >> 16 & 0xFF) / 3;
        int g = (rgb >> 8 & 0xFF) / 3;
        int b = (rgb & 0xFF) / 3;
        return 0xF0000000 | r << 16 | g << 8 | b;
    }

    private static void ensureRegistered() {
        if (!registered) {
            registered = true;
            ClientTooltipComponentCallback.EVENT.register(TooltipPreviews::toClient);
        }
    }

    private static @Nullable ClientTooltipComponent toClient(TooltipComponent component) {
        return switch (component) {
            case ContainerPreview preview -> new ClientContainerPreview(preview);
            case MapPreview preview -> new ClientMapPreview(preview.id());
            case FoodPreview preview -> new ClientFoodPreview(preview);
            default -> null;
        };
    }

    private record ClientContainerPreview(ContainerPreview preview) implements ClientTooltipComponent {
        private int rows() {
            return (this.preview.items().size() + 8) / 9;
        }

        @Override
        public int getHeight(Font font) {
            return this.rows() * SLOT + PADDING * 2 + 2;
        }

        @Override
        public int getWidth(Font font) {
            return 9 * SLOT + PADDING * 2;
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            int width = 9 * SLOT + PADDING * 2;
            int height = this.rows() * SLOT + PADDING * 2;
            List<ItemStack> items = this.preview.items();
            // The panel and its cells first, then the items over them.
            VanillaUi.draw(graphics, c -> {
                VanillaUi.box(c, x, y, width, height, "tooltip", this.preview.tint());
                for (int i = 0; i < items.size(); i++) {
                    VanillaUi.box(c, x + PADDING + i % 9 * SLOT + 1, y + PADDING + i / 9 * SLOT + 1, SLOT - 2, SLOT - 2,
                            "checkbox", 0x30FFFFFF);
                }
            });
            for (int i = 0; i < items.size(); i++) {
                int slotX = x + PADDING + i % 9 * SLOT;
                int slotY = y + PADDING + i / 9 * SLOT;
                ItemStack item = items.get(i);
                if (!item.isEmpty()) {
                    graphics.item(item, slotX + 1, slotY + 1);
                    graphics.itemDecorations(font, item, slotX + 1, slotY + 1);
                }
            }
        }
    }

    private static final class ClientMapPreview implements ClientTooltipComponent {
        private static final int SIZE = 64;
        private final MapId id;
        private final MapRenderState state = new MapRenderState();

        private ClientMapPreview(MapId id) {
            this.id = id;
        }

        @Override
        public int getHeight(Font font) {
            return SIZE + 2;
        }

        @Override
        public int getWidth(Font font) {
            return SIZE;
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null) {
                return;
            }

            MapItemSavedData data = MapItem.getSavedData(this.id, minecraft.level);
            if (data == null) {
                return;
            }

            minecraft.getMapRenderer().extractRenderState(this.id, data, this.state);
            graphics.pose().pushMatrix();
            graphics.pose().translate(x, y);
            graphics.pose().scale(SIZE / 128.0F, SIZE / 128.0F);
            graphics.map(this.state);
            graphics.pose().popMatrix();
        }
    }

    private record ClientFoodPreview(FoodPreview preview) implements ClientTooltipComponent {
        private int icons() {
            return (this.preview.nutrition() + 1) / 2;
        }

        @Override
        public int getHeight(Font font) {
            return 11;
        }

        @Override
        public int getWidth(Font font) {
            return this.icons() * 8 + 1 + 4 + font.width(this.saturationText());
        }

        private String saturationText() {
            return String.format("%.1f", this.preview.saturation());
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            int icons = this.icons();
            for (int i = 0; i < icons; i++) {
                int iconX = x + i * 8;
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, FOOD_EMPTY, iconX, y, 9, 9);
                boolean half = i * 2 + 1 == this.preview.nutrition();
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, half ? FOOD_HALF : FOOD_FULL, iconX, y, 9, 9);
            }

            if (VanillaUi.six()) {
                VanillaUi.draw(graphics, c -> VanillaUi.text(c, this.saturationText(), x + icons * 8 + 5, y, 9,
                        SATURATION, Ui6Canvas.Align.LEFT));
            } else {
                graphics.text(font, this.saturationText(), x + icons * 8 + 5, y + 1, SATURATION, true);
            }
        }
    }
}
