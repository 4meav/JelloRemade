package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.CameraType;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Hold a key to look behind you: the camera switches to vanilla's third-person front view (it faces the player) and
 * returns to the previous view on release. Only the camera changes; the player's rotation is never touched, so the
 * server sees nothing.
 */
public class Snaplook extends Module {
    public static final String KEY = "Key";

    private CameraType previous;

    public Snaplook() {
        super(ModuleCategory.RENDER, "Snaplook", "Hold a key to look behind you, release to snap back");
        this.registerSetting(new KeybindSetting(KEY, "Hold to look behind you", "key.keyboard.v"));
    }

    @Override
    public void onDisable() {
        this.restore();
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        KeybindSetting setting = (KeybindSetting) this.getSettingMap().get(KEY);
        boolean held = setting.isBound() && mc.gui.screen() == null && VisualsHooks.camera == null
                && InputConstants.isKeyDown(setting.getKey().getValue());
        if (held) {
            if (this.previous == null) {
                this.previous = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            }
        } else {
            this.restore();
        }
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.previous = null;
    }

    private void restore() {
        if (this.previous != null) {
            mc.options.setCameraType(this.previous);
            this.previous = null;
        }
    }
}
