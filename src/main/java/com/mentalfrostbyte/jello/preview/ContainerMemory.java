package com.mentalfrostbyte.jello.preview;

import com.mentalfrostbyte.jello.module.impl.gui.InventoryPreview;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDLMouse;

import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Contents of the containers opened this session (filled by {@link ContainerWatcher}), keyed by dimension and block
 * position; both halves of a double chest map to one entry. Cleared on disconnect. While the module's memory key is
 * held and the crosshair is on a remembered container (or an ender chest, from {@link EnderChestCache}), a HUD element
 * shows its panel next to the crosshair.
 */
public final class ContainerMemory {
    public record Entry(String title, List<ItemStack> slots, int columns, long seenAt) {
    }

    private static final Map<GlobalPos, Entry> ENTRIES = new HashMap<>();
    /** TODO(release-remove): set by the dev harness to stand in for the held memory key. */
    public static boolean devForceKey;

    private ContainerMemory() {
    }

    public static void put(GlobalPos pos, Entry entry) {
        ENTRIES.put(pos, entry);
    }

    public static @Nullable Entry get(GlobalPos pos) {
        return ENTRIES.get(pos);
    }

    public static void clear() {
        ENTRIES.clear();
    }

    public static int size() {
        return ENTRIES.size();
    }

    /** The panel for what the crosshair is on, or null. */
    public static @Nullable PreviewContent lookedAt() {
        Minecraft minecraft = Minecraft.getInstance();
        HitResult hit = minecraft.hitResult;
        if (minecraft.level == null || !(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }

        BlockPos pos = blockHit.getBlockPos();
        if (minecraft.level.getBlockState(pos).is(Blocks.ENDER_CHEST)) {
            return EnderChestCache.current() != null ? Previews.enderChest() : null;
        }

        Entry entry = ENTRIES.get(GlobalPos.of(minecraft.level.dimension(), pos));
        return entry == null ? null : PreviewContent.grid(entry.title(), PreviewPanel.ago(entry.seenAt()), entry.slots(), entry.columns(), PreviewContent.NO_TINT);
    }

    /** HUD element (after the crosshair). */
    public static void extractHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        InventoryPreview module = InventoryPreview.active();
        Minecraft minecraft = Minecraft.getInstance();
        if (module == null || !module.on(InventoryPreview.MEMORY) || minecraft.gui.screen() != null
                || !(devForceKey || isHeld(module.memoryKey()))) {
            return;
        }

        PreviewContent content = lookedAt();
        if (content == null) {
            return;
        }

        float sigmaPerGui = GuiItems.sigmaPerGui();
        PreviewPanel.Size size = PreviewPanel.size(content);
        float centerX = graphics.guiWidth() * sigmaPerGui / 2.0F;
        float centerY = graphics.guiHeight() * sigmaPerGui / 2.0F;
        PreviewPanel.drawPanel(graphics, content, centerX + 24.0F, centerY - size.height() / 2.0F, 1.0F);
    }

    /** Whether a keybind setting's key is physically held (as {@code combat.util.PhysicalKeys}: SDL key state, SDL button mask). */
    public static boolean isHeld(KeybindSetting setting) {
        if (!setting.isBound()) {
            return false;
        }
        InputConstants.Key key = setting.getKey();
        int value = key.getValue();
        if (value < 0) {
            return false;
        }
        return switch (key.getType()) {
            case KEYBOARD -> InputConstants.isKeyDown(value);
            case MOUSE -> value > 0 && value <= 32
                    && (SDLMouse.SDL_GetMouseState((FloatBuffer) null, (FloatBuffer) null) & (1 << (value - 1))) != 0;
        };
    }
}
