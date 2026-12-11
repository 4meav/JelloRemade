package com.mentalfrostbyte.jello.hooks;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * Keeps the game mode's current block break alive while a module drives it. Vanilla's {@code Minecraft.continueAttack}
 * calls {@code MultiPlayerGameMode.stopDestroyBlock()} on every tick the attack key is up (or the crosshair is off a
 * block). On the first such tick of a break it sends ABORT_DESTROY_BLOCK, zeroes the progress and clears
 * {@code isDestroying()}; a module that restarts whenever {@code !gameMode.isDestroying()} then starts over every tick
 * and never finishes a non-instant block, and one that only calls {@code continueDestroyBlock} loses a tick and shows
 * the server an abort. While any holder answers true that call is skipped, so the module can mine through
 * {@code gameMode.startDestroyBlock}/{@code continueDestroyBlock} (with block-prediction sequence numbers) instead of
 * sending its own dig packets.
 * <p>
 * Register once, typically in the module's constructor, with a supplier that also checks the module is enabled, so a
 * disabled module never holds: {@code BreakHold.add(() -> this.isEnabled() && this.breaking)}. The module aborts its
 * own break when it stops. Render thread; {@code continueAttack} runs before the player tick ({@code EventUpdate}).
 */
public final class BreakHold {
    private static final List<BooleanSupplier> HOLDERS = new CopyOnWriteArrayList<>();

    private BreakHold() {
    }

    public static void add(BooleanSupplier holder) {
        HOLDERS.add(holder);
    }

    public static void remove(BooleanSupplier holder) {
        HOLDERS.remove(holder);
    }

    /** True when a holder keeps the current break. */
    public static boolean isHeld() {
        for (BooleanSupplier holder : HOLDERS) {
            if (holder.getAsBoolean()) {
                return true;
            }
        }
        return false;
    }
}
