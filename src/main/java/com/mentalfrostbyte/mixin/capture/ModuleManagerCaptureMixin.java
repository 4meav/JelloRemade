package com.mentalfrostbyte.mixin.capture;

import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Lane V capture mode (development only): {@code module-rows <file>} keeps the ClickGUI and TabGUI rows to the old
 * client's modules, so screenshots compare the rows both clients have.
 */
@Mixin(value = ModuleManager.class, remap = false)
public class ModuleManagerCaptureMixin {
    @Inject(method = "getModulesByCategory", at = @At("RETURN"), cancellable = true)
    private void sigma$captureRows(ModuleCategory category, CallbackInfoReturnable<List<Module>> cir) {
        if (CaptureRunner.filtersModuleRows()) {
            cir.setReturnValue(CaptureRunner.filterModuleRows(cir.getReturnValue()));
        }
    }
}
