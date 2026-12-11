package com.mentalfrostbyte.jello.module.impl.item.craft.dev;

import net.fabricmc.api.ClientModInitializer;

/**
 * TODO(release-remove): optional client entrypoint that arms {@link CraftDevCheck} before AutoCraft is registered in
 * {@code ModuleRegistry}. Not named by the mod's own {@code fabric.mod.json}; a throwaway test mod jar holding only a
 * {@code fabric.mod.json} with this class as its {@code client} entrypoint is added with {@code -Dfabric.addMods}.
 * Inert unless {@code SIGMA_CRAFT_TEST} is set in a development launch.
 */
public final class CraftDevBoot implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CraftDevCheck.register();
    }
}
