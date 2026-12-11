package com.mentalfrostbyte.jello.module.impl.render.classic.esp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EntityGlow;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;

/**
 * "Vanilla" ESP (Jello and Classic): vanilla's glow outline in team colour on every target.
 * <p>
 * 1.16 called {@code Entity.setGlowing} every tick; on 26.x the client reads the server's glowing flag, so local writes
 * do nothing. The targets are fed to {@link EntityGlow} instead, which the worldrender mixin consults when vanilla
 * extracts each entity's render state. No tick handler is needed, and disabling restores the server's real flags
 * (1.16 cleared everyone's flag, including legitimately glowing entities).
 */
@InDevelopment
public class VanillaESP extends Module {
    public VanillaESP() {
        super(ModuleCategory.RENDER, "Vanilla", "Draws a line arround players");
    }

    @Override
    public void onEnable() {
        // Colour null = keep the team colour, as 1.16 did.
        EntityGlow.set(entity -> EspTargets.isTarget(this, entity), null);
    }

    @Override
    public void onDisable() {
        EntityGlow.clear();
    }
}
