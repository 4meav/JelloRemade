package com.mentalfrostbyte.jello.module.impl.combat.aimbot;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.Aimbot;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.constructor.Rotation;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.world.entity.Entity;
import team.sdhq.eventBus.annotations.EventTarget;

/** Snaps the camera onto the target every frame, as upstream. */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class BasicAimbot extends Module {
    public BasicAimbot() {
        super(ModuleCategory.COMBAT, "Basic", "Automatically aims at players");
        this.registerSetting(new NumberSetting<>("Range", "Range value", 4.0F, 2.8F, 8.0F, 0.01F));
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null) {
            return;
        }
        Entity target = ((Aimbot) this.access()).getTarget(this.getNumberValueBySettingName("Range"));
        if (target == null) {
            return;
        }
        Rotation rotation = RotationService.getAdvancedRotation(target, false);
        if (rotation != null) {
            mc.player.setYRot(rotation.yaw);
            mc.player.setXRot(rotation.pitch);
        }
    }
}
