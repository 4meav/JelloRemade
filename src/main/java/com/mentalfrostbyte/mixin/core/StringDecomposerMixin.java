package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.sugar.Local;
import com.mentalfrostbyte.jello.hooks.TextReplacer;
import net.minecraft.client.StringSplitter;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.StringDecomposer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * E28 {@code EventReplaceText}: rewrites each string before it is turned into glyphs, the funnel every drawn or
 * measured string goes through (as in 1.16).
 * <p>
 * Not for {@code StringSplitter}'s line-break and width-limit finders, or calls that start at an offset: they map
 * the positions they get back into the original string, so a longer replacement could index past its end (1.16 had
 * that crash). Wrapping and clipping then work on the original text; drawing and plain widths see the replacement.
 */
@Mixin(StringDecomposer.class)
public abstract class StringDecomposerMixin {

    @ModifyVariable(
            method = "iterateFormatted(Ljava/lang/String;ILnet/minecraft/network/chat/Style;Lnet/minecraft/network/chat/Style;Lnet/minecraft/util/FormattedCharSink;)Z",
            at = @At("HEAD"), argsOnly = true, ordinal = 0
    )
    private static String sigma$replaceText(String text, @Local(argsOnly = true) int offset, @Local(argsOnly = true) FormattedCharSink output) {
        if (text == null || text.isEmpty() || offset != 0 || output.getClass().getEnclosingClass() == StringSplitter.class) {
            return text;
        }

        return TextReplacer.replace(text);
    }
}
