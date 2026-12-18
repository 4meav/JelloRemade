package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fuse time in seconds above primed TNT. Only TNT you have a clear line of sight to gets a label (a block in the way
 * hides it, as it hides the TNT itself), so it shows nothing you could not see.
 */
public class TntCountdown extends Module {
    private record Label(String text, float x, float y) {
    }

    private final List<Label> labels = new ArrayList<>();

    public TntCountdown() {
        super(ModuleCategory.RENDER, "TNT Countdown", "Shows the fuse time above primed TNT you can see");
        this.registerSetting(new ColorSetting("Color", "The countdown color", 0xFFFFFFFF));
        this.registerSetting(new NumberSetting<Float>("Range", "How far away TNT is labeled", 32.0F, 8.0F, 64.0F, 1.0F));
    }

    @Override
    public void onDisable() {
        this.labels.clear();
        super.onDisable();
    }

    /** Projects each visible TNT while the world matrices are active. */
    @EventTarget
    public void onRender3D(EventRender3D event) {
        this.labels.clear();
        if (mc.player == null || mc.level == null) {
            return;
        }
        double range = this.getNumberValueBySettingName("Range");
        Vec3 camera = WorldRender.cameraPos();
        float partial = WorldRender.partialTicks();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof PrimedTnt tnt) || tnt.distanceTo(mc.player) > range || !mc.player.hasLineOfSight(tnt)) {
                continue;
            }
            double[] screen = RenderUtil.worldToScreen(
                    WorldRender.lerpX(tnt) - camera.x,
                    WorldRender.lerpY(tnt) - camera.y + tnt.getBbHeight() + 0.5,
                    WorldRender.lerpZ(tnt) - camera.z);
            if (screen != null && screen[2] >= 0.0 && screen[2] < 1.0) {
                float seconds = Math.max(0.0F, tnt.getFuse() - partial) / 20.0F;
                this.labels.add(new Label(JelloText.t("modtext.tntcountdown.seconds", "{0}s", String.format(Locale.ROOT, "%.1f", seconds)), (float) screen[0], (float) screen[1]));
            }
        }
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if (this.labels.isEmpty()) {
            return;
        }
        int color = this.parseSettingValueToIntBySettingName("Color");
        HudUx.frame(() -> {
            for (Label label : this.labels) {
                HudUx.text(HudUx.LIGHT20, label.x() - HudUx.width(HudUx.LIGHT20, label.text()) / 2.0F,
                        label.y() - HudUx.height(HudUx.LIGHT20) / 2.0F, label.text(), color);
            }
        });
    }
}
