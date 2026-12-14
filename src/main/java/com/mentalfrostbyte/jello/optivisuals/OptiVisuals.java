package com.mentalfrostbyte.jello.optivisuals;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;

/**
 * Jello Settings' Visuals page (lane M3): OptiFine-style options written for this client. Started once, when Minecraft
 * makes its model manager, which is before the first resource load: the model plugin (Natural textures, Better grass)
 * and the Dynamic lights tick. The options themselves are in {@link VisualsPrefs}.
 */
public final class OptiVisuals {
    private static boolean started;

    private OptiVisuals() {
    }

    public static void start() {
        if (started) {
            return;
        }
        started = true;
        VisualsPrefs.load();
        PreparableModelLoadingPlugin.register(NaturalTextures::load, (natural, context) -> {
            NaturalTextures.apply(natural);
            VisualsBlockModel.reloaded();
            context.modifyBlockModelAfterBake().register((model, ctx) -> VisualsBlockModel.wrap(model, ctx.state()));
        });
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            VisualsPrefs.load();
            VisualsMods.tick();
            DynamicLights.tick(minecraft);
        });
    }

    /** True for a block model Natural textures or Better grass can change (for the dev check). */
    public static boolean changes(BlockStateModel model) {
        return model instanceof VisualsBlockModel;
    }
}
