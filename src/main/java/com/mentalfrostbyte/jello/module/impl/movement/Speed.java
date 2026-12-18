package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.speed.*;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/Speed}: the 21 upstream modes in upstream order (config index), plus "Strafe"
 * (new, Meteor parity, 07 §B.3) at the end so old configs keep their mode index.
 * <ul>
 *   <li>Day one: Vanilla, Strafe, Legit, SlowHop, Boost, LowHop. The other modes are P2 and stay F3's stubs.</li>
 *   <li>The lagback packet arrives on the netty thread; the counter reset and the toggle run on the client thread.</li>
 * </ul>
 */
public class Speed extends ModuleWithModuleSettings {
    /** Ticks since the last server teleport; HypixelSpeed and others read it. Client thread only. */
    public static int tickCounter;

    public Speed() {
        super(
                ModuleCategory.MOVEMENT,
                "Speed",
                "Vroom vroom",
                new VanillaSpeed(),
                new UpdatedNCPSpeed(),
                new HypixelSpeed(),
                new HypixelNewSpeed(),
                new AACSpeed(),
                new OldAACSpeed(),
                new ViperMCSpeed(),
                new SlowHopSpeed(),
                new NCPSpeed(),
                new LegitSpeed(),
                new CubecraftSpeed(),
                new YPortSpeed(),
                new MinemenSpeed(),
                new BoostSpeed(),
                new VerusSpeed(),
                new VulcanSpeed(),
                new LowHopSpeed(),
                new InvadedSpeed(),
                new MineplexSpeed(),
                new GommeSpeed(),
                new TestSpeed(),
                new StrafeSpeed()
        );
        this.registerSetting(new BooleanSetting("Lag back checker", "Disable speed when you get lag back", true));
        tickCounter = 0;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        tickCounter++;
    }

    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (!(event.packet instanceof ClientboundPlayerPositionPacket)) {
            return;
        }

        mc.execute(() -> {
            if (mc.player == null) {
                return;
            }

            tickCounter = 0;
            if (this.isEnabled() && this.getBooleanValueFromSettingName("Lag back checker") && mc.player.tickCount > 2) {
                Client.getInstance().notificationManager.send("Speed", JelloText.t("modtext.speed.lagback", "Disabled speed due to lagback."));
                this.toggle();
            }
        });
    }
}
