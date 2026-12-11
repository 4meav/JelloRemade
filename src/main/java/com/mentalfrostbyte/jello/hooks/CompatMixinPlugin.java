package com.mentalfrostbyte.jello.hooks;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Config plugin of {@code sigma.compat.mixins.json}: a mixin under {@code mixin.compat.<modid>} applies only when that
 * mod is loaded, so the compat hooks stay required where they apply and absent elsewhere.
 */
public final class CompatMixinPlugin implements IMixinConfigPlugin {
    private static final String COMPAT_PACKAGE = "com.mentalfrostbyte.mixin.compat.";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!mixinClassName.startsWith(COMPAT_PACKAGE)) {
            return true;
        }

        String rest = mixinClassName.substring(COMPAT_PACKAGE.length());
        int dot = rest.indexOf('.');
        return dot < 0 || FabricLoader.getInstance().isModLoaded(rest.substring(0, dot));
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
