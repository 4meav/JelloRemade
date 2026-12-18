package com.mentalfrostbyte.jello.module.impl.render.b5;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.jspecify.annotations.Nullable;

/**
 * Skin Layers 3D: the outer skin layer (hat, jacket, sleeves, trousers) of nearby players as one-pixel cubes instead of a
 * flat shell. One mesh per skin, drawn with the skin like the game's own layers; the flat shell is hidden only where a
 * 3D one is drawn, and only for the parts the player shows.
 */
public class SkinLayers3D extends Module {
    public static final int HAT = 1;
    public static final int JACKET = 2;
    public static final int RIGHT_SLEEVE = 4;
    public static final int LEFT_SLEEVE = 8;
    public static final int RIGHT_PANTS = 16;
    public static final int LEFT_PANTS = 32;

    public final NumberSetting<Float> distance;
    public final BooleanSetting hat;
    public final BooleanSetting jacket;
    public final BooleanSetting sleeves;
    public final BooleanSetting trousers;

    public SkinLayers3D() {
        super(ModuleCategory.RENDER, "SkinLayers3D", "Draws the outer skin layer of nearby players in 3D");
        this.registerSetting(this.distance = new NumberSetting<>("Distance", "Players within this many blocks get 3D layers", 12.0F, 4.0F, 32.0F, 1.0F));
        this.registerSetting(this.hat = new BooleanSetting("Hat", "The head's outer layer", true));
        this.registerSetting(this.jacket = new BooleanSetting("Jacket", "The body's outer layer", true));
        this.registerSetting(this.sleeves = new BooleanSetting("Sleeves", "The arms' outer layers", true));
        this.registerSetting(this.trousers = new BooleanSetting("Trousers", "The legs' outer layers", true));
    }

    public static @Nullable SkinLayers3D active() {
        if (Client.getInstance().moduleManager == null) {
            return null;
        }
        Module module = Client.getInstance().moduleManager.getModuleMap().get(SkinLayers3D.class);
        return module instanceof SkinLayers3D layers && layers.isEnabled() ? layers : null;
    }

    /**
     * After the game filled in a player's render state: takes over the parts it can draw in 3D (turning their flat shell
     * off) and returns them as bits for {@link SkinLayers3DLayer}.
     */
    public int takeOver(AvatarRenderState state) {
        float max = this.distance.getCurrentValue();
        if (state.isInvisible || state.isSpectator || state.distanceToCameraSq > max * max) {
            return 0;
        }
        SkinLayerMesh.Mesh mesh = SkinLayerMesh.get(state.skin);
        if (mesh == null) {
            return 0;
        }
        int parts = 0;
        if (this.hat.getCurrentValue() && state.showHat && mesh.hat() != null) {
            parts |= HAT;
            state.showHat = false;
        }
        if (this.jacket.getCurrentValue() && state.showJacket && mesh.jacket() != null) {
            parts |= JACKET;
            state.showJacket = false;
        }
        if (this.sleeves.getCurrentValue() && state.showRightSleeve && mesh.rightSleeve() != null) {
            parts |= RIGHT_SLEEVE;
            state.showRightSleeve = false;
        }
        if (this.sleeves.getCurrentValue() && state.showLeftSleeve && mesh.leftSleeve() != null) {
            parts |= LEFT_SLEEVE;
            state.showLeftSleeve = false;
        }
        if (this.trousers.getCurrentValue() && state.showRightPants && mesh.rightPants() != null) {
            parts |= RIGHT_PANTS;
            state.showRightPants = false;
        }
        if (this.trousers.getCurrentValue() && state.showLeftPants && mesh.leftPants() != null) {
            parts |= LEFT_PANTS;
            state.showLeftPants = false;
        }
        return parts;
    }
}
