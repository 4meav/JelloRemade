package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockBreaker;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * One click mines a block to the end, wherever you look afterwards. New module (module wave, player lane).
 * <p>A left click on a block is taken over (vanilla's attack is cancelled) and the block is queued; the blocks are then
 * mined one after another with the dig packets through {@link BlockBreaker} (START, the vanilla per-tick progress with
 * whatever you hold, STOP), so the crosshair no longer matters. The usual crack shows on the block. Clicking a queued
 * block again takes it off the queue. A block that gets out of reach is given up (the server refuses digs past reach + 1).
 * <p>While it has blocks to mine, vanilla's held-attack mining is paused ({@code MinecraftWaveMixin}), because it
 * would restart the server's break timer on the block under the crosshair. Creative is left to vanilla (instant).
 */
public class PacketMine extends Module {
    private final NumberSetting<Float> queueSize;
    private final BlockBreaker breaker = new BlockBreaker();
    private final Deque<Queued> queue = new ArrayDeque<>();

    private record Queued(BlockPos pos, Direction face) {
    }

    public PacketMine() {
        super(ModuleCategory.WORLD, "PacketMine", "Mine a block with one click, then look away");
        this.registerSetting(this.queueSize = new NumberSetting<>("Queue", "How many clicked blocks it keeps, the one being mined included", 5.0F, 1.0F, 20.0F, 1.0F));
    }

    private static @Nullable PacketMine active() {
        return ItemModuleUtil.findModule("PacketMine") instanceof PacketMine module && module.isEnabled() ? module : null;
    }

    /** True while PacketMine has a block to mine: vanilla's held-attack mining waits. */
    public static boolean holdsAttack() {
        PacketMine module = active();
        return module != null && (module.breaker.isActive() || !module.queue.isEmpty());
    }

    @Override
    public void onEnable() {
        this.queue.clear();
    }

    @Override
    public void onDisable() {
        this.breaker.abort(mc, mc.player, mc.level);
        this.queue.clear();
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.breaker.abort(mc, null, null);
        this.queue.clear();
    }

    @EventTarget
    public void onClick(EventClick event) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (!this.isEnabled() || event.getButton() != EventClick.Button.LEFT || player == null || level == null || mc.gameMode == null
                || player.getAbilities().instabuild || player.isSpectator()
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0F
                || player.blockActionRestricted(level, pos, mc.gameMode.getPlayerMode())) {
            return;
        }

        event.setCancelled(true);
        if (pos.equals(this.breaker.pos())) {
            this.breaker.abort(mc, player, level);
            return;
        }
        if (this.queue.removeIf(queued -> queued.pos().equals(pos))) {
            return;
        }
        int queued = this.queue.size() + (this.breaker.isActive() ? 1 : 0);
        if (queued < this.queueSize.getCurrentValue().intValue()) {
            this.queue.add(new Queued(pos.immutable(), hit.getDirection()));
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (!this.isEnabled() || player == null || level == null || mc.gameMode == null) {
            return;
        }

        if (this.breaker.isActive()) {
            if (player.isWithinBlockInteractionRange(this.breaker.pos(), 1.0)) {
                this.breaker.tick(mc, player, level);
                return;
            }
            this.breaker.abort(mc, player, level);
        }

        // One START per tick; blocks that are gone or out of reach are skipped.
        Queued next;
        while ((next = this.queue.poll()) != null) {
            if (!level.getBlockState(next.pos()).isAir() && player.isWithinBlockInteractionRange(next.pos(), 1.0)) {
                this.breaker.start(mc, player, level, next.pos(), next.face());
                return;
            }
        }
    }
}
