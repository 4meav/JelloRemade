package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.component.SwingAnimation;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Random;

/**
 * Spazzes around for other players: random or spinning rotations in your movement packets (your own view does not
 * move), sneaking toggled every tick, and random arm swings.
 * <p>Port notes (upstream {@code player.Derp}):
 * <ul>
 *   <li>Sneak: 26.3 has no sneak action packet; this sends player-input packets with "shift" flipped every tick, and
 *       your real input again when turned off or when Sneak is off.</li>
 *   <li>Hit: 26.3 has no packet for a bare swing (the server drives swing animations), so the swing shows on your
 *       screen only. Upstream picked {@code Hand.values()[nextInt(1)]}, always the main hand; so does this.</li>
 * </ul>
 */
public class Derp extends Module {
    private final Random random = new Random();
    private boolean shift;
    private boolean sentFakeInput;
    private int hitCounter;
    private int spinYaw;

    public Derp() {
        super(ModuleCategory.PLAYER, "Derp", "Spazzes around");
        this.registerSetting(new ModeSetting("Rotation Mode", "Rotation Mode", 0, "Random", "Spin", "None"));
        this.registerSetting(new BooleanSetting("Hit", "Randomly hit", true));
        this.registerSetting(new BooleanSetting("Sneak", "Randomly sneak", true));
    }

    @Override
    public void onEnable() {
        this.spinYaw = mc.player != null ? (int) mc.player.getYRot() : 0;
        this.hitCounter = 0;
    }

    @Override
    public void onDisable() {
        this.restoreInput();
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || !event.isPre() || player == null || mc.getConnection() == null) {
            return;
        }

        if (this.getBooleanValueFromSettingName("Sneak")) {
            this.shift = !this.shift;
            Input real = player.input.keyPresses;
            mc.getConnection().send(new ServerboundPlayerInputPacket(new Input(real.forward(), real.backward(), real.left(),
                    real.right(), real.jump(), this.shift, real.sprint())));
            this.sentFakeInput = true;
        } else {
            this.restoreInput();
        }

        if (this.getBooleanValueFromSettingName("Hit") && ++this.hitCounter > this.random.nextInt(5) + 3) {
            this.hitCounter = 0;
            player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        }

        switch (this.getStringSettingValueByName("Rotation Mode")) {
            case "Random" -> {
                event.setYaw(this.random.nextFloat() * 360.0F);
                event.setPitch(this.random.nextFloat() * 180.0F - 90.0F);
            }
            case "Spin" -> {
                this.spinYaw = (this.spinYaw + 20) % 360;
                event.setYaw(this.spinYaw + this.random.nextFloat());
            }
            default -> {
            }
        }
    }

    /** Sends the real input so the server's sneak state matches the client again. */
    private void restoreInput() {
        if (this.sentFakeInput && mc.player != null && mc.getConnection() != null) {
            mc.getConnection().send(new ServerboundPlayerInputPacket(mc.player.input.keyPresses));
        }
        this.sentFakeInput = false;
    }
}
