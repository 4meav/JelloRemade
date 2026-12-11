package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.EntityTypeListSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Using (right click) a chosen block or entity does not open or trigger it. New module (no upstream).
 * <ul>
 *   <li>Blocks: with an item in hand the click is sent as a sneaking click, so the item is used on the block (a block
 *       is placed against a chest without opening it); with empty hands nothing is sent. The sneak goes to the server
 *       as a player-input packet just around that one click, so it never shows.</li>
 *   <li>Entities: the interaction is not sent, so the click falls through to using the held item, as when aiming at
 *       nothing.</li>
 * </ul>
 * The hooks are in {@code MinecraftNoInteractMixin} (vanilla's use click only).
 */
public class NoInteract extends Module {
    private final BlockListSetting blocks;
    private final EntityTypeListSetting entities;

    public NoInteract() {
        super(ModuleCategory.PLAYER, "NoInteract", "Don't open chosen blocks or entities when you use them");
        this.registerSetting(new BooleanSetting("Containers", "Any block with an inventory or a menu (chests, furnaces, crafting tables...)", true));
        this.registerSetting(this.blocks = new BlockListSetting("Blocks", "More blocks not to interact with"));
        this.registerSetting(this.entities = new EntityTypeListSetting("Entities", "Entities not to interact with",
                EntityTypes.VILLAGER, EntityTypes.WANDERING_TRADER));
    }

    /** The enabled NoInteract, or null. */
    private static @Nullable NoInteract active() {
        return ItemModuleUtil.findModule("NoInteract") instanceof NoInteract module && module.isEnabled() ? module : null;
    }

    /** True if using {@code entity} should be skipped. */
    public static boolean skipsEntity(Entity entity) {
        NoInteract module = active();
        return module != null && module.entities.contains(entity.getType());
    }

    /**
     * Wraps vanilla's {@code useItemOn} call in the use click so a chosen block is not used: the call is made as a
     * sneaking click with an item in hand, and not at all with empty hands.
     */
    public static InteractionResult useItemOn(LocalPlayer player, BlockHitResult hit, Supplier<InteractionResult> vanilla) {
        NoInteract module = active();
        Minecraft mc = Minecraft.getInstance();
        if (module == null || mc.level == null || mc.getConnection() == null || !module.skipsBlock(hit.getBlockPos())) {
            return vanilla.get();
        }
        if (player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
            return InteractionResult.PASS;
        }

        Input real = player.input.keyPresses;
        if (real.shift()) {
            return vanilla.get();
        }
        Input sneaking = new Input(real.forward(), real.backward(), real.left(), real.right(), real.jump(), true, real.sprint());
        mc.getConnection().send(new ServerboundPlayerInputPacket(sneaking));
        player.input.keyPresses = sneaking;
        try {
            return vanilla.get();
        } finally {
            player.input.keyPresses = real;
            mc.getConnection().send(new ServerboundPlayerInputPacket(real));
        }
    }

    private boolean skipsBlock(BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        boolean container = state.getBlock() instanceof EnderChestBlock || state.getMenuProvider(mc.level, pos) != null;
        return container && this.getBooleanValueFromSettingName("Containers") || this.blocks.contains(state.getBlock());
    }
}
