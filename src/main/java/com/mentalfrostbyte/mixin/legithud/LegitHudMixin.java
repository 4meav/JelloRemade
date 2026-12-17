package com.mentalfrostbyte.mixin.legithud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.gui.legit.CompactHearts;
import com.mentalfrostbyte.jello.module.impl.gui.legit.HeldItemInfo;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Held Item Info's "Replace item name" and Compact Hearts. With both off, vanilla draws as always. */
@Mixin(Hud.class)
public abstract class LegitHudMixin {
    @Shadow
    private LivingEntity getPlayerVehicleWithHealth() {
        throw new AssertionError();
    }

    @Inject(method = "extractSelectedItemName", at = @At("HEAD"), cancellable = true)
    private void sigmaLegitHud$itemName(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        Client client = Client.getInstance();
        HeldItemInfo module = client == null ? null : client.getModule(HeldItemInfo.class);
        if (module != null && module.replacesItemName()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractHearts", at = @At("HEAD"), cancellable = true)
    private void sigmaLegitHud$hearts(GuiGraphicsExtractor graphics, Player player, int left, int y, int rowHeight,
                                      int regenHeart, float maxHealth, int health, int oldHealth, int absorption,
                                      boolean blink, CallbackInfo ci) {
        CompactHearts module = CompactHearts.active();
        if (module != null) {
            module.draw(graphics, player, left, y, maxHealth, health, oldHealth, absorption, blink);
            ci.cancel();
        }
    }

    /** The armour bar sits above the health rows: with one row, it moves down to it. */
    @ModifyVariable(method = "extractArmor", at = @At("HEAD"), ordinal = 1, argsOnly = true)
    private static int sigmaLegitHud$armorRows(int healthRows) {
        CompactHearts module = CompactHearts.active();
        return module != null && module.lowersArmor() ? 1 : healthRows;
    }

    @Inject(method = "extractVehicleHealth", at = @At("HEAD"), cancellable = true)
    private void sigmaLegitHud$vehicleHearts(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        CompactHearts module = CompactHearts.active();
        if (module == null || !module.compactsMount()) {
            return;
        }
        LivingEntity mount = this.getPlayerVehicleWithHealth();
        if (mount != null) {
            module.drawMount(graphics, mount, graphics.guiWidth() / 2 + 91, graphics.guiHeight() - 39);
            ci.cancel();
        }
    }

    /** Air bubbles sit above the mount's heart rows. */
    @ModifyVariable(method = "extractAirBubbles", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private int sigmaLegitHud$airRows(int vehicleHearts) {
        CompactHearts module = CompactHearts.active();
        return module != null && module.compactsMount() ? Math.min(vehicleHearts, 10) : vehicleHearts;
    }
}
