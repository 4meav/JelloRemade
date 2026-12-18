package com.mentalfrostbyte.mixin.b5qol;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mentalfrostbyte.jello.module.impl.player.b5qol.GuiScale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.object.book.BookModel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Quaternionfc;
import org.joml.Vector2f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/**
 * GUI Scale: the pictures a container screen draws apart from its pose (the player in the inventory, the armour stand
 * in the smithing table, the enchanting book) follow its inventory scale.
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsGuiScaleMixin {
    @WrapMethod(method = "entity")
    private void jello$guiScaleEntity(EntityRenderState state, float scale, Vector3fc translation, Quaternionfc rotation,
                                      @Nullable Quaternionfc cameraAngle, int x0, int y0, int x1, int y1, Operation<Void> original) {
        if (GuiScale.drawing() == 1.0F) {
            original.call(state, scale, translation, rotation, cameraAngle, x0, y0, x1, y1);
            return;
        }
        Matrix3x2f pose = ((GuiGraphicsExtractor) (Object) this).pose();
        Vector2f a = pose.transformPosition(x0, y0, new Vector2f());
        Vector2f b = pose.transformPosition(x1, y1, new Vector2f());
        original.call(state, scale * pose.m00(), translation, rotation, cameraAngle, Math.round(a.x), Math.round(a.y), Math.round(b.x), Math.round(b.y));
    }

    @WrapMethod(method = "book")
    private void jello$guiScaleBook(BookModel model, Identifier texture, float scale, float open, float flip,
                                    int x0, int y0, int x1, int y1, Operation<Void> original) {
        if (GuiScale.drawing() == 1.0F) {
            original.call(model, texture, scale, open, flip, x0, y0, x1, y1);
            return;
        }
        Matrix3x2f pose = ((GuiGraphicsExtractor) (Object) this).pose();
        Vector2f a = pose.transformPosition(x0, y0, new Vector2f());
        Vector2f b = pose.transformPosition(x1, y1, new Vector2f());
        original.call(model, texture, scale * pose.m00(), open, flip, Math.round(a.x), Math.round(a.y), Math.round(b.x), Math.round(b.y));
    }
}
