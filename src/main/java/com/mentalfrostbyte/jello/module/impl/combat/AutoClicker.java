package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.player.action.EventPlace;
import com.mentalfrostbyte.jello.event.impl.player.action.EventUseItem;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.killaura.InteractAutoBlock;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.mixin.combat.MinecraftInvoker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.HitResult;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HighestPriority;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Clicks for the player while the attack key is held.
 * <p>
 * Settings as upstream: the click rate is "Base CPS" plus a random offset between minus "Min CPS" and plus "Max CPS"
 * (at least 1 CPS). Clicks go through vanilla's attack path ({@code Minecraft.startAttack}), like upstream's
 * {@code clickMouse}, in the tick-aligned key window ({@link EventPlace}), and pause while a block is being mined.
 * <p>
 * Changes from upstream:
 * <ul>
 *     <li>The click interval is rolled once per click; upstream re-rolled it every tick, which biased the rate
 *     towards the fastest interval.</li>
 *     <li>"1.9+ Cooldown" reads the held item's attack strength (same rule).</li>
 *     <li>"AutoBlock" blocks with a {@code blocks_attacks} item (shield) in either hand; swords no longer block.</li>
 * </ul>
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class AutoClicker extends Module {
    private long lastClickMs;
    private long intervalMs;

    public AutoClicker() {
        super(ModuleCategory.COMBAT, "AutoClicker", "Longpress your attack keybind to hit entities automaticly");
        this.registerSetting(new NumberSetting<Integer>("Base CPS", "Base click per seconds.", 1, 1, 20, 1));
        this.registerSetting(new NumberSetting<Integer>("Min CPS", "Minimum click per seconds randomization.", 1, 1, 20, 1));
        this.registerSetting(new NumberSetting<Integer>("Max CPS", "Maximum click per seconds randomization.", 1, 1, 20, 1));
        this.registerSetting(new BooleanSetting("AutoBlock", "Automatically blocks for you.", false));
        this.registerSetting(new BooleanSetting("Hover Check", "Blocks only if you are hovering the target.", false));
        this.registerSetting(new NumberSetting<Integer>("Auto Block Ticks", "Autoblock frecuency.", 1, 1, 5, 1));
        this.registerSetting(new BooleanSetting("1.9+ Cooldown", "Use attack cooldown (1.9+).", false));
    }

    @Override
    public void onEnable() {
        this.resetTimer();
    }

    @EventTarget
    @HighestPriority
    public void onPlace(EventPlace event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null || !player.isAlive() || mc.gameMode == null) {
            return;
        }

        if (!mc.options.keyAttack.isDown()) {
            this.resetTimer();
            return;
        }

        // Upstream skipped the cooldown check for items that recharge in under 1.26 ticks (fast attack speed).
        if (this.getBooleanValueFromSettingName("1.9+ Cooldown")
                && player.getCurrentItemAttackStrengthDelay() >= 1.26F
                && player.getAttackStrengthScale(0.0F) < 1.0F) {
            return;
        }

        if (mc.gameMode.isDestroying()) {
            return;
        }

        if (System.currentTimeMillis() - this.lastClickMs > this.intervalMs) {
            ((MinecraftInvoker) mc).sigmaCombat$startAttack();
            this.resetTimer();
        }
    }

    /** Presses use every "Auto Block Ticks" ticks while attacking, for block-hitting. */
    @EventTarget
    @HighestPriority
    public void onUseItem(EventUseItem event) {
        LocalPlayer player = mc.player;
        if (player == null || !mc.options.keyAttack.isDown() || !this.getBooleanValueFromSettingName("AutoBlock")) {
            return;
        }
        if (InteractAutoBlock.blockingHand(player) == null) {
            return;
        }
        if (this.getBooleanValueFromSettingName("Hover Check")
                && mc.hitResult != null && mc.hitResult.getType() != HitResult.Type.ENTITY) {
            return;
        }

        int every = Math.max(1, (int) this.getNumberValueBySettingName("Auto Block Ticks"));
        if (player.tickCount % every == 0) {
            event.useItem = true;
        }
    }

    private void resetTimer() {
        this.lastClickMs = System.currentTimeMillis();
        int base = (int) this.getNumberValueBySettingName("Base CPS");
        int minus = (int) this.getNumberValueBySettingName("Min CPS");
        int plus = (int) this.getNumberValueBySettingName("Max CPS");
        int cps = Math.max(1, base + ThreadLocalRandom.current().nextInt(-minus, plus + 1));
        this.intervalMs = 1000L / cps;
    }
}
