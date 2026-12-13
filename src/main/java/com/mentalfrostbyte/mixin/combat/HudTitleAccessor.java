package com.mentalfrostbyte.mixin.combat;

import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Titles Restyle (M1) reads vanilla's title state: the text and the server's fade timings. */
@Mixin(Hud.class)
public interface HudTitleAccessor {
    @Accessor("title")
    Component sigmaInfo$title();

    @Accessor("subtitle")
    Component sigmaInfo$subtitle();

    @Accessor("titleTime")
    int sigmaInfo$titleTime();

    @Accessor("titleFadeInTime")
    int sigmaInfo$titleFadeInTime();

    @Accessor("titleStayTime")
    int sigmaInfo$titleStayTime();

    @Accessor("titleFadeOutTime")
    int sigmaInfo$titleFadeOutTime();
}
