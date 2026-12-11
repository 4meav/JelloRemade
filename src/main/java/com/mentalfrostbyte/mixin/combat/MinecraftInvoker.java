package com.mentalfrostbyte.mixin.combat;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Lane M1 invokers on {@link Minecraft}.
 * <ul>
 *     <li>{@code startAttack()}: AutoClicker clicks through the vanilla attack path (1.16 {@code clickMouse}).</li>
 *     <li>{@code pick(float)}: KillAura refreshes the crosshair hit result right after it sets its server rotation
 *     (1.16 {@code gameRenderer.getMouseOver(1.0F)}). The pick moved from GameRenderer to Minecraft in 26.x.</li>
 * </ul>
 */
@Mixin(Minecraft.class)
public interface MinecraftInvoker {
    @Invoker("startAttack")
    boolean sigmaCombat$startAttack();

    @Invoker("pick")
    void sigmaCombat$pick(float partialTicks);
}
