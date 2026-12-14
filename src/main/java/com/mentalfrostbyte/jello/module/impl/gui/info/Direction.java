package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Which way you face, "North · towards -Z", in eight directions or four. The axes are the ones the F3 screen names,
 * so it also tells you which coordinate grows as you walk. Off by default; legit-safe.
 */
public class Direction extends Module {
    static final String DIRECTIONS = "Directions";

    /** Clockwise from south (yaw 0), every 45 degrees: name, then the axes you move along. */
    private static final String[][] EIGHT = {
            {"South", "+Z"}, {"South-west", "-X +Z"}, {"West", "-X"}, {"North-west", "-X -Z"},
            {"North", "-Z"}, {"North-east", "+X -Z"}, {"East", "+X"}, {"South-east", "+X +Z"}
    };

    public Direction() {
        super(ModuleCategory.GUI, "Direction", "Shows which way you are facing");
        this.registerSetting(new ModeSetting(DIRECTIONS, "Eight directions, or only the four main ones", 0, "8", "4"));
        HudRegistry.register(new InfoText(this, "sigma.direction", null, () -> 0, () -> 0, 20, 20, false, this::line,
                () -> InfoText.Line.of("North", "· towards -Z")));
    }

    private InfoText.Line line() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        float yaw = Mth.wrapDegrees(mc.player.getYRot());
        int index = "4".equals(this.getStringSettingValueByName(DIRECTIONS))
                ? Math.floorMod(Math.round(yaw / 90.0F), 4) * 2
                : Math.floorMod(Math.round(yaw / 45.0F), 8);
        return InfoText.Line.of(EIGHT[index][0], "· towards " + EIGHT[index][1]);
    }
}
