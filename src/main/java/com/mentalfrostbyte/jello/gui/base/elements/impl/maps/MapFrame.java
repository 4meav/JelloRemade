package com.mentalfrostbyte.jello.gui.base.elements.impl.maps;

import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.base.interfaces.Class9693;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.Vec3i;
import com.mentalfrostbyte.compat.gl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class MapFrame extends Element {
    public Zoom field20647;
    public ChunkPos chunkPos;
    public int field20649 = 8;
    public float field20650 = 0.0F;
    public float field20651 = 0.0F;
    public int field20652;
    public int field20653;
    public Chunk field20654;
    public int field20655;
    public float field20656;
    public float field20657;
    public ChunkPos field20658;
    /** W2: the map is a snapshot; fetch it again when W1's revision moves, at most every 10 frames. */
    private int mapRevision = Integer.MIN_VALUE;
    private int framesSinceFetch;
    /** W2: the waypoint selected in the list; its pin is drawn larger with a halo. */
    public UUID selected;
    private final List<Class8041> field20659 = new ArrayList<>();
    private final List<Class9693> field20660 = new ArrayList<>();

    public MapFrame(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6) {
        super(var1, var2, var3, var4, var5, var6, false);
        int var9 = 90;
        int var10 = 40;
        int var11 = var5 - var10 - 10;
        int var12 = var6 - var9 - 10;
        this.addToList(this.field20647 = new Zoom(this, "zoom", var11, var12, var10, var9));
        this.chunkPos = ChunkPos.containing(Minecraft.getInstance().player.blockPosition());
        this.setListening(false);
    }

    public void method13076(boolean var1) {
        this.field20649 = Math.max(3, Math.min(33, !var1 ? this.field20649 + 1 : this.field20649 - 1));
        this.method13083();
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        if (this.field20909) {
            int var5 = newHeight - this.field20652;
            int var6 = newWidth - this.field20653;
            float var7 = ((float) this.field20649 - 1.0F) / (float) this.field20649;
            float var8 = (float) this.widthA / ((float) this.field20649 * 2.0F * var7);
            this.field20651 += (float) var5 / var8;
            this.field20650 += (float) var6 / var8;
        }

        this.field20652 = newHeight;
        this.field20653 = newWidth;
    }

    public void method13077(int var1, int var2) {
        // PORT: >> 4 instead of / 16, so negative coordinates centre on the right chunk.
        this.chunkPos = new ChunkPos(var1 >> 4, var2 >> 4);
        this.field20651 = -0.5F;
        this.field20650 = -0.5F;
        this.field20647.field20687 = true;
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (this.method13298() && mouseButton == 1) {
            int var6 = Math.max(this.widthA, this.heightA);
            float var7 = (float) (this.widthA - var6) / 2.0F;
            float var8 = (float) (this.heightA - var6) / 2.0F;
            float var9 = (float) mouseX - ((float) this.method13271() + var8 + (float) (var6 / 2));
            float var10 = (float) (Minecraft.getInstance().getWindow().getScreenHeight() - mouseY) - ((float) this.method13272() + var7 + (float) (var6 / 2));
            float var11 = (float) var6 / ((float) (this.field20649 - 1) * 2.0F);
            float var12 = (float) (this.chunkPos.x() * 16) - this.field20651 * 16.0F;
            float var13 = (float) (this.chunkPos.z() * 16) - this.field20650 * 16.0F;
            float var14 = var12 + var9 / var11 * 16.0F;
            float var15 = var13 - var10 / var11 * 16.0F;
            this.method13081(mouseX, mouseY, new Vec3i(Math.round(var14), 0, Math.round(var15)));
            return false;
        } else {
            this.method13083();
            return super.onClick(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void voidEvent3(float scroll) {
        super.voidEvent3(scroll);
        if (this.method13298()) {
            this.field20649 = Math.round(Math.max(3.0F, Math.min(33.0F, (float) this.field20649 + scroll / 10.0F)));
            this.method13083();
        }
    }

    @Override
    public void draw(float partialTicks) {
        Minecraft var4 = Minecraft.getInstance();
        // PORT: ChunkPos is an immutable record on 26.x.
        ChunkPos var5 = new ChunkPos(
                (int) ((double) this.chunkPos.x() - Math.floor(this.field20651)),
                (int) ((double) this.chunkPos.z() - Math.floor(this.field20650))
        );
        if (partialTicks != 1.0F) {
            this.field20647.field20687 = true;
        }

        this.framesSinceFetch++;
        boolean moved = this.field20654 == null || this.field20649 != this.field20655 || !this.field20658.equals(var5);
        int revision = W2Services.mapRevision();
        boolean stale = revision != this.mapRevision && this.framesSinceFetch >= 10;
        if (moved || stale) {
            this.field20654 = W2Services.mapTile(var5, this.field20649 * 2);
            this.mapRevision = revision;
            this.framesSinceFetch = 0;
            if (!moved) {
                // Same view, new pixels: the zoom buttons' blur samples the map under them.
                this.field20647.field20687 = true;
            }
        }

        if (this.field20654 == null || this.field20649 != this.field20655 || this.field20651 != this.field20657 || this.field20650 != this.field20656) {
            this.field20647.field20687 = true;
        }

        int var6 = Math.max(this.widthA, this.heightA);
        int var7 = (this.widthA - var6) / 2;
        int var8 = (this.heightA - var6) / 2;
        float var9 = (float) this.field20649 / ((float) this.field20649 - 1.0F);
        float var10 = (float) var6 / ((float) this.field20649 * 2.0F);
        double var11 = ((double) this.field20650 - Math.floor(this.field20650)) * (double) var10;
        double var13 = ((double) this.field20651 - Math.floor(this.field20651)) * (double) var10;
        // PORT: the old bindTexture(RESOURCE_LOCATION_EMPTY) is gone; method11453 binds its own texture.
        RenderUtil.startScissor(this.xA, this.yA, this.xA + this.widthA, this.yA + this.heightA, true);
        GL11.glPushMatrix();
        GL11.glTranslatef((float) (this.xA + this.widthA / 2), (float) (this.yA + this.heightA / 2), 0.0F);
        GL11.glScalef(var9, var9, 0.0F);
        GL11.glRotatef(-90.0F, 0.0F, 0.0F, 1.0F);
        GL11.glTranslatef((float) (-this.xA - this.widthA / 2), (float) (-this.yA - this.heightA / 2), 0.0F);
        GL11.glTranslated(-var11, var13, 0.0);
        // PORT: W1's tile cache can return null while a tile renders; upstream built it synchronously.
        if (this.field20654 != null) {
            RenderUtil.method11453(
                    (float) (this.xA + var7),
                    (float) (this.yA + var8),
                    (float) var6,
                    (float) var6,
                    this.field20654.field30546,
                    ClientColors.LIGHT_GREYISH_BLUE.getColor(),
                    0.0F,
                    0.0F,
                    (float) this.field20654.field30544,
                    (float) this.field20654.field30545,
                    true,
                    false
            );
        }
        GL11.glPopMatrix();

        // W2: pins come from the C6 store, only those in the player's dimension; the selected one is drawn last.
        WaypointStore store = W2Services.waypoints();
        Waypoint selectedPin = null;
        for (Waypoint var16 : store.inDimension(store.currentDimension())) {
            if (!var16.visible()) {
                continue;
            }
            if (var16.id().equals(this.selected)) {
                selectedPin = var16;
                continue;
            }
            this.drawPin(var16, var6, 1.0F);
        }
        if (selectedPin != null) {
            this.drawPin(selectedPin, var6, 1.25F);
        }

        RenderUtil.restoreScissor();
        int var22 = Math.round((float) (this.chunkPos.x() * 16) - this.field20651 * 16.0F);
        int var23 = Math.round((float) (this.chunkPos.z() * 16) - this.field20650 * 16.0F);
        String var24 = var22 + "  " + var23;
        RenderUtil.drawString(
                ResourceRegistry.JelloLightFont14,
                (float) (this.xA - ResourceRegistry.JelloLightFont14.getWidth(var24) - 23),
                (float) (this.yA + 35),
                var24,
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.4F)
        );
        this.field20656 = this.field20650;
        this.field20657 = this.field20651;
        this.field20655 = this.field20649;
        this.field20658 = var5;
        super.draw(partialTicks);
    }

    /**
     * W2: centres the map on a block, then pans it so the block's pin tip sits {@code tipFromTop} px below the
     * frame's top edge (room for the editor popover underneath). Returns the tip in frame coordinates.
     */
    public int[] focus(int x, int z, int tipFromTop) {
        this.method13077(x, z);
        float chunkPx = (float) Math.max(this.widthA, this.heightA) / ((float) (this.field20649 - 1) * 2.0F);
        this.field20650 -= (float) (this.tipOf(x, z)[1] - tipFromTop) / chunkPx;
        return this.tipOf(x, z);
    }

    /** drawPin's projection, in frame coordinates (no xA/yA). */
    private int[] tipOf(int x, int z) {
        float var21 = (float) Math.max(this.widthA, this.heightA) / ((float) (this.field20649 - 1) * 2.0F);
        float var19 = (float) x - ((float) (this.chunkPos.x() * 16) - this.field20651 * 16.0F) + 1.0F;
        float var20 = (float) z - ((float) (this.chunkPos.z() * 16) - this.field20650 * 16.0F) + 1.0F;
        return new int[]{Math.round(var19 * var21 / 16.0F) + this.widthA / 2, Math.round(var20 * var21 / 16.0F) + this.heightA / 2 + 4};
    }

    /** One map pin; the old loop body, scaled around the pin's tip. */
    private void drawPin(Waypoint waypoint, int var6, float scale) {
        float var17 = (float) (this.chunkPos.x() * 16) - this.field20651 * 16.0F;
        float var18 = (float) (this.chunkPos.z() * 16) - this.field20650 * 16.0F;
        float var19 = (float) waypoint.pos().getX() - var17 + 1.0F;
        float var20 = (float) waypoint.pos().getZ() - var18 + 1.0F;
        float var21 = (float) var6 / ((float) (this.field20649 - 1) * 2.0F);
        float tipX = (float) (this.xA + Math.round(var19 * var21 / 16.0F) + this.widthA / 2);
        float tipY = (float) (this.yA + Math.round(var20 * var21 / 16.0F) + this.heightA / 2 + 4);
        if (scale > 1.0F) {
            RenderUtil.drawCircle(tipX, tipY - 4.0F, 34.0F, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.8F));
            RenderUtil.drawCircle(tipX, tipY - 4.0F, 26.0F, RenderUtil2.applyAlpha(waypoint.color(), 0.35F));
        }
        RenderUtil.drawImage(tipX - 16.0F * scale, tipY - 46.0F * scale, 32.0F * scale, 46.0F * scale, Resources.waypointPNG, waypoint.color());
    }

    public final void method13080(Class8041 var1) {
        this.field20659.add(var1);
    }

    public final void method13081(int var1, int var2, Vec3i var3) {
        for (Class8041 var7 : this.field20659) {
            var7.method27609(this, var1, var2, var3);
        }
    }

    public final void method13082(Class9693 var1) {
        this.field20660.add(var1);
    }

    public final void method13083() {
        for (Class9693 var4 : this.field20660) {
            var4.method37947(this);
        }
    }

    public interface Class8041 {
        void method27609(MapFrame var1, int var2, int var3, Vec3i var4);
    }
}
