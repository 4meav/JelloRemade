package com.mentalfrostbyte.jello.module.impl.render.j6;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * RangeCircle (render wave, no upstream code): a ring on the ground around players, as far as they can hit. "Use reach"
 * takes each player's own entity interaction range (3 blocks in survival); otherwise every ring has the Radius set.
 * <p>Look follows the other world modules: an α .08 disc and a .6 ring, depth tested so rings behind terrain hide.
 */
public class RangeCircle extends Module {
    private static final double LIFT = 0.02;

    private final BooleanSetting self;
    private final BooleanSetting others;
    private final BooleanSetting reach;
    private final NumberSetting<Float> radius;
    private final NumberSetting<Float> distance;
    private final ColorSetting selfColor;
    private final ColorSetting othersColor;

    public RangeCircle() {
        super(ModuleCategory.RENDER, "RangeCircle", "Draws reach circles around players");
        this.registerSetting(this.self = new BooleanSetting("Self", "A circle around you", true));
        this.registerSetting(this.others = new BooleanSetting("Players", "Circles around other players", true));
        this.registerSetting(this.reach = new BooleanSetting("Use reach", "Each player's own attack reach", true));
        this.registerSetting(this.radius = new NumberSetting<>("Radius", "Circle radius in blocks", 3.0F, 1.0F, 8.0F, 0.1F));
        this.registerSetting(this.distance = new NumberSetting<>("Range", "Only players this close to you", 32.0F, 8.0F, 128.0F, 1.0F));
        this.registerSetting(this.selfColor = new ColorSetting("Self color", "Your circle", 0xFF3BC8FF));
        this.registerSetting(this.othersColor = new ColorSetting("Players color", "Other players' circles", 0xFFFF5A5A));
        this.radius.setHidden(this.reach::getCurrentValue);
        this.selfColor.setHidden(() -> !this.self.getCurrentValue());
        this.othersColor.setHidden(() -> !this.others.getCurrentValue());
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null || mc.level == null) {
            return;
        }

        boolean drawSelf = this.self.getCurrentValue();
        boolean drawOthers = this.others.getCurrentValue();
        if (!drawSelf && !drawOthers) {
            return;
        }

        Vec3 cam = WorldRender.cameraPos();
        double maxSq = this.distance.getCurrentValue() * this.distance.getCurrentValue();
        try (Ui6World world = Ui6World.begin()) {
            world.depth(true).lineWidth(2.0F);
            for (Player player : mc.level.players()) {
                boolean isSelf = player == mc.player;
                if (isSelf ? !drawSelf
                        : !drawOthers || !player.isAlive() || player.isSpectator() || EspTargets.isBot(player)
                        || player.distanceToSqr(mc.player) > maxSq) {
                    continue;
                }

                double r = this.reach.getCurrentValue() ? player.entityInteractionRange() : this.radius.getCurrentValue();
                int color = isSelf ? this.selfColor.getCurrentValue() : this.othersColor.getCurrentValue();
                double x = WorldRender.lerpX(player) - cam.x;
                double y = WorldRender.lerpY(player) - cam.y + LIFT;
                double z = WorldRender.lerpZ(player) - cam.z;
                world.disc(x, y, z, r, RenderUtil.applyAlpha(color, 0.08F));
                world.circle(x, y, z, r, RenderUtil.applyAlpha(color, 0.6F));
            }
        }
    }
}
