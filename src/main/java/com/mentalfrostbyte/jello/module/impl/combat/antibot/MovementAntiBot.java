package com.mentalfrostbyte.jello.module.impl.combat.antibot;

import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.util.combat.AntiBotBase;
import com.mentalfrostbyte.jello.managers.util.combat.BotRecognitionTechnique;
import com.mentalfrostbyte.jello.util.game.player.combat.CombatUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashMap;
import java.util.Map;

/**
 * AntiBot "Advanced": a player counts as human once it has been seen standing (or walking far away) on the ground for
 * {@link #HUMAN_TICKS} ticks, or after one complete vanilla-looking jump.
 * <p>
 * Changes from upstream:
 * <ul>
 *     <li>The jump check read the relative-move packet's pitch byte as the vertical delta ("prob wrong will fix") on
 *     the Netty thread, so it never matched a real jump. It now measures the arc on the main thread from position
 *     deltas: a rise of 1.0 to 1.35 blocks (vanilla jumps rise 1.25) that lands 0 to 0.32 blocks above its take-off
 *     height. The landing window is upstream's net window (0..1300 in 1/4096 blocks); upstream's rise window
 *     (2900..3500) was tuned against the pitch byte and is replaced. Thresholds: verify in game.</li>
 *     <li>Counters are dropped for removed entities and on world change (upstream kept every entity forever).</li>
 *     <li>Dead upstream helpers ({@code method22756/22757}, commented out) are not ported.</li>
 * </ul>
 * AntiBot registers this instance on the event bus (upstream's AntiBotBase did it in its constructor and leaked).
 */
public class MovementAntiBot extends AntiBotBase {
    /** Upstream {@code field31118}. */
    public static final int HUMAN_TICKS = 30;
    private static final double MIN_JUMP_RISE = 1.0;
    private static final double MAX_JUMP_RISE = 1.35;
    private static final double MAX_LANDING_ABOVE_START = 1300 / 4096.0;

    /** Upstream {@code field31116}: ticks of human-looking behaviour per player. */
    private final Map<Entity, Integer> humanTicks = new HashMap<>();
    private final Map<Entity, JumpArc> arcs = new HashMap<>();

    public MovementAntiBot() {
        super("Movement", "Detects bots based on movement patterns", BotRecognitionTechnique.PATTERNS);
    }

    @Override
    public boolean isBot(Entity entity) {
        return this.humanTicks.getOrDefault(entity, 0) < HUMAN_TICKS;
    }

    @Override
    public boolean isNotBot(Entity entity) {
        return this.humanTicks.getOrDefault(entity, 0) >= HUMAN_TICKS;
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.humanTicks.clear();
        this.arcs.clear();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (mc.player.tickCount < 10) {
            this.humanTicks.clear();
            this.arcs.clear();
        }
        this.humanTicks.keySet().removeIf(Entity::isRemoved);
        this.arcs.keySet().removeIf(Entity::isRemoved);

        for (Player player : CombatUtil.getPlayers()) {
            if (player == null || player == mc.player) {
                continue;
            }

            boolean onGround = BlockUtil.isAboveBounds(player, 0.01F);
            boolean moved = player.getX() != player.xo || player.getY() != player.yo || player.getZ() != player.zo;
            boolean suspicious = !onGround || player.isInvisible() || (player.distanceTo(mc.player) <= 5.0F && moved);
            if (suspicious) {
                if (this.humanTicks.getOrDefault(player, 0) < HUMAN_TICKS) {
                    this.humanTicks.put(player, 0);
                }
            } else {
                this.humanTicks.merge(player, 1, Integer::sum);
            }

            this.trackJump(player, onGround);
        }
    }

    private void trackJump(Player player, boolean onGround) {
        JumpArc arc = this.arcs.computeIfAbsent(player, p -> new JumpArc(p.getY()));
        if (onGround) {
            if (arc.airborne) {
                double landedAbove = player.getY() - arc.startY;
                if (arc.rise >= MIN_JUMP_RISE && arc.rise <= MAX_JUMP_RISE
                        && landedAbove >= 0.0 && landedAbove <= MAX_LANDING_ABOVE_START) {
                    this.humanTicks.merge(player, HUMAN_TICKS, Integer::sum);
                }
            }
            arc.airborne = false;
            arc.rise = 0.0;
            arc.startY = player.getY();
        } else {
            arc.airborne = true;
            arc.rise += Math.max(0.0, player.getY() - player.yo);
        }
    }

    private static final class JumpArc {
        double startY;
        double rise;
        boolean airborne;

        JumpArc(double startY) {
            this.startY = startY;
        }
    }
}
