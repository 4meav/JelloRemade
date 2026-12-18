package com.mentalfrostbyte.mixin.visx;

import com.mentalfrostbyte.jello.module.impl.render.visx.VisxHooks;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.BossEvent;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * BossBar's Stacked style (lane VISX's BossBarStack, which BossBar took in for beta 5). While it is on, the boss bars
 * are drawn here instead of by vanilla: the same
 * layout (182 px bars from y 12, 19 px apart, names above, stop at a third of the screen) but bars with the same
 * name, colour and style merged into one with a grey "×N", scaled about the top centre, or hidden. The bar of a group
 * is its first event's (the oldest). NoRender cancels {@code Gui.extractBossOverlay} before this is reached.
 */
@Mixin(BossHealthOverlay.class)
public abstract class BossHealthOverlayVisxMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private Map<UUID, LerpingBossEvent> events;

    @Shadow
    private void extractBar(GuiGraphicsExtractor graphics, int x, int y, BossEvent event) {
        throw new AssertionError();
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void sigmaVisx$bossBars(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!VisxHooks.bossBars) {
            return;
        }
        ci.cancel();
        if (VisxHooks.bossHide || this.events.isEmpty()) {
            return;
        }

        List<LerpingBossEvent> firsts = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        Map<String, Integer> index = new LinkedHashMap<>();
        for (LerpingBossEvent event : this.events.values()) {
            String key = VisxHooks.bossStack
                    ? event.getName().getString() + '\u0000' + event.getColor() + '\u0000' + event.getOverlay()
                    : event.getId().toString();
            Integer at = index.get(key);
            if (at == null) {
                index.put(key, firsts.size());
                firsts.add(event);
                counts.add(1);
            } else {
                counts.set(at, counts.get(at) + 1);
            }
        }

        graphics.nextStratum();
        float scale = VisxHooks.bossScale;
        int screenWidth = graphics.guiWidth();
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(screenWidth / 2.0F, 0.0F);
        pose.scale(scale, scale);
        pose.translate(-screenWidth / 2.0F, 0.0F);

        int yOffset = 12;
        for (int i = 0; i < firsts.size(); i++) {
            LerpingBossEvent event = firsts.get(i);
            int count = counts.get(i);
            this.extractBar(graphics, screenWidth / 2 - 91, yOffset, event);
            Component name = sigmaVisx$label(event.getName(), count);
            int width = this.minecraft.font.width(name);
            graphics.text(this.minecraft.font, name, screenWidth / 2 - width / 2, yOffset - 9, -1);
            yOffset += 10 + 9;
            if (yOffset * scale >= graphics.guiHeight() / 3.0F) {
                break;
            }
        }
        pose.popMatrix();
    }

    @Unique
    private static Component sigmaVisx$label(Component name, int count) {
        if (count <= 1) {
            return name;
        }
        MutableComponent label = name.copy();
        return label.append(Component.literal(" ×" + count).withStyle(ChatFormatting.GRAY));
    }
}
