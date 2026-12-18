package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import team.sdhq.eventBus.annotations.EventTarget;

import java.awt.image.BufferedImage;
import java.util.Arrays;

/** Keeps a map on screen: the one you hold, or one you chose with a key. */
public class MapHud extends PanelModule {
    private static final float PAD = 8.0F;
    private static final float CAPTION = 24.0F;
    private static final int PIXELS = 128;
    private static final String CHOOSE_KEY = "Choose key";

    private MapId held;
    private MapId lastHeld;
    private MapId chosen;
    /** The colours the texture was made from, and the texture. */
    private byte[] painted;
    private MapId paintedId;
    private Ui6Texture texture;
    private long paintedAt;

    public MapHud() {
        super(ModuleCategory.GUI, "Map HUD", "Keeps a map on your screen", "jello.map");
        this.registerSetting(new ModeSetting("Map", "Which map is shown", 0, "Held or chosen", "Held", "Chosen"));
        this.registerSetting(new KeybindSetting(CHOOSE_KEY, "Keeps the map you hold on screen"));
        this.registerSetting(new NumberSetting<Float>("Size", "Width of the map in pixels", 192.0F, 96.0F, 384.0F, 16.0F));
        this.registerSetting(new NumberSetting<Float>("Opacity", "How solid the map is, in percent", 90.0F, 20.0F, 100.0F, 5.0F));
        this.registerSetting(new BooleanSetting("Markers", "Shows the map's markers", true));
        this.registerSetting(new BooleanSetting("Keep when put away", "Keeps the last held map on screen", true));
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.held = null;
        this.lastHeld = null;
        this.chosen = null;
        this.paintedId = null;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null) {
            return;
        }
        this.held = mapIn(mc.player.getMainHandItem());
        if (this.held == null) {
            this.held = mapIn(mc.player.getOffhandItem());
        }
        if (this.held != null) {
            this.lastHeld = this.held;
        }
    }

    private static MapId mapIn(ItemStack stack) {
        return stack.get(DataComponents.MAP_ID);
    }

    /** The key keeps the held map; pressed with empty hands it lets go of the chosen one. */
    @EventTarget
    public void onKey(EventKeyPress event) {
        if (!this.isEnabled() || event.isPressed() || mc.player == null || mc.gui.screen() != null) {
            return;
        }
        String name = this.getStringSettingValueByName(CHOOSE_KEY);
        if (name != null && !KeybindSetting.UNBOUND.equals(name) && KeyManager.toGlfwKey(name) == event.getKey()) {
            this.chosen = this.held;
            if (this.held == null) {
                this.lastHeld = null;
            }
        }
    }

    /** The map to show, or null. */
    private MapId shownId() {
        String mode = this.getStringSettingValueByName("Map");
        MapId last = this.getBooleanValueFromSettingName("Keep when put away") ? this.lastHeld : this.held;
        if ("Held".equals(mode)) {
            return this.held != null ? this.held : last;
        }
        if ("Chosen".equals(mode)) {
            return this.chosen;
        }
        if (this.held != null) {
            return this.held;
        }
        return this.chosen != null ? this.chosen : last;
    }

    private String source(MapId id) {
        if (id.equals(this.held)) {
            return JelloText.t("modtext.maphud.held", "Held");
        }
        return id.equals(this.chosen) ? JelloText.t("modtext.maphud.chosen", "Chosen") : JelloText.t("modtext.maphud.lastHeld", "Last held");
    }

    private MapItemSavedData data() {
        MapId id = this.shownId();
        return id == null || mc.level == null ? null : mc.level.getMapData(id);
    }

    @Override
    protected boolean hasContent() {
        return this.data() != null;
    }

    @Override
    protected SigmaHudElement.Anchor anchor() {
        return SigmaHudElement.Anchor.BOTTOM_RIGHT;
    }

    @Override
    protected int offsetX() {
        return 10;
    }

    @Override
    protected int offsetY() {
        return 218;
    }

    private float size() {
        return this.getNumberValueBySettingName("Size");
    }

    @Override
    protected SigmaHudElement.Size measure(boolean preview) {
        float size = this.size();
        return new SigmaHudElement.Size(Math.round(size + PAD * 2), Math.round(size + PAD * 2 + CAPTION));
    }

    @Override
    protected void draw(boolean preview) {
        float size = this.size();
        float alpha = this.getNumberValueBySettingName("Opacity") / 100.0F;
        Ui6Canvas canvas = HudUx.canvas();
        Panels.card(0.0F, 0.0F, size + PAD * 2, size + PAD * 2 + CAPTION);
        MapId id = preview ? null : this.shownId();
        MapItemSavedData data = preview ? null : this.data();
        float inner = size * 0.91F;
        float offset = PAD + (size - inner) / 2.0F;
        // the map's parchment, then what was explored
        HudUx.round(PAD, PAD, size, size, 0.0F, ((int) (alpha * 255) << 24) | 0xD6BE96);
        if (data != null) {
            Ui6Texture picture = this.texture(id, data);
            canvas.image(picture, offset, offset, inner, inner, 0.0F, Ui6Canvas.Fit.STRETCH, ((int) (alpha * 255) << 24) | 0xFFFFFF);
            if (this.getBooleanValueFromSettingName("Markers")) {
                for (MapDecoration decoration : data.getDecorations()) {
                    marker(offset + (decoration.x() / 2.0F + 64.0F) / PIXELS * inner,
                            offset + (decoration.y() / 2.0F + 64.0F) / PIXELS * inner, decoration.rot() * 22.5F);
                }
            }
        }
        float y = size + PAD + 6.0F;
        Panels.text(PAD + 2.0F, y, id == null ? JelloText.t("modtext.maphud.map", "Map") : JelloText.t("modtext.maphud.mapNumber", "Map #{0}", id.id()), 16.0F, Panels.white(0.95F));
        Panels.right(size + PAD - 2.0F, y, id == null ? JelloText.t("modtext.maphud.none", "None") : this.source(id), 16.0F, Panels.white(0.55F));
    }

    /** An arrow pointing where a marker faces. */
    private static void marker(float x, float y, float degrees) {
        double a = Math.toRadians(degrees + 180.0F);
        float sin = (float) Math.sin(a);
        float cos = (float) Math.cos(a);
        float[] arrow = {0.0F, -8.0F, 5.5F, 6.0F, 0.0F, 3.0F, -5.5F, 6.0F};
        float[] turned = new float[arrow.length];
        for (int i = 0; i < arrow.length; i += 2) {
            turned[i] = x + arrow[i] * cos - arrow[i + 1] * sin;
            turned[i + 1] = y + arrow[i] * sin + arrow[i + 1] * cos;
        }
        HudUx.convex(new float[]{turned[0], turned[1], turned[2], turned[3], turned[4], turned[5]}, 0xFFFFFFFF);
        HudUx.convex(new float[]{turned[0], turned[1], turned[4], turned[5], turned[6], turned[7]}, 0xFFFFFFFF);
        float[] outline = Arrays.copyOf(turned, turned.length + 2);
        outline[turned.length] = turned[0];
        outline[turned.length + 1] = turned[1];
        HudUx.polyline(outline, 1.2F, 0xFF000000);
    }

    /** The map's colours as a texture, made again when they change (looked at twice a second). */
    private Ui6Texture texture(MapId id, MapItemSavedData data) {
        long now = System.nanoTime();
        boolean other = this.texture == null || !id.equals(this.paintedId);
        if (other || now - this.paintedAt > 500_000_000L && !Arrays.equals(this.painted, data.colors)) {
            BufferedImage image = new BufferedImage(PIXELS, PIXELS, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < PIXELS * PIXELS; i++) {
                int packed = data.colors[i] & 0xFF;
                // the first four packed values are "nothing explored": left clear, so the parchment shows
                image.setRGB(i % PIXELS, i / PIXELS, packed < 4 ? 0 : 0xFF000000 | MapColor.getColorFromPackedId(packed));
            }
            this.painted = data.colors.clone();
            this.paintedId = id;
            this.paintedAt = now;
            if (this.texture != null) {
                this.texture.release();
            }
            this.texture = Ui6Texture.of("jello map hud", image);
        }
        return this.texture;
    }
}
