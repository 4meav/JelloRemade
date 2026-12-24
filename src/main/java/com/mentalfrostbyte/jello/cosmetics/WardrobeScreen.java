package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubContent;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The Wardrobe (boards 01 and 02 of b5-wardrobe), drawn on UI 6 in either style: the player on the left, turned by
 * dragging anywhere or by the ring under the feet, seen from the front, side or back, standing or in the air; under it
 * the five things you can wear, each with its picture, × to take it off and + to go to its tab. On the right, one row of
 * tabs (a dot where something is worn), a search field, and a grid of pictures of the real models with "None" first; the
 * worn one has a ring and a tick. A click wears it (one per category; again takes it off) or, on the Emotes tab, puts the
 * emote on the wheel or takes it off and plays it on the preview. Everything is saved at once in
 * {@code jello/cosmetics.json}.
 * <p>
 * Coordinates are the board's 1920 x 1080 units; the screen scales down in a smaller window.
 */
public final class WardrobeScreen extends Ui6Screen implements HubContent {
    private static final float PANEL_W = 1440.0F;
    private static final float PANEL_H = 706.0F;
    private static final float PREVIEW_W = 560.0F;
    private static final float TILE_W = 190.0F;
    private static final float TILE_H = 210.0F;
    private static final float TILE_GAP = 16.0F;
    private static final int COLUMNS = 4;
    private static final float GRID_TOP = 136.0F;
    private static final float FOOT_H = 74.0F;
    /** How long a looping emote plays on the preview. */
    private static final float PREVIEW_LOOP_SECONDS = 4.0F;
    private static final String THUMBNAILS = "assets/sigma/gui/jello/cosmetics/";
    private static final String PANORAMA = "assets/sigma/gui/background/panorama5.png";
    private static final CosmeticCategory[] CATEGORIES = CosmeticCategory.values();
    /** The Wearing strip, in board order. */
    private static final CosmeticCategory[] SLOTS = {CosmeticCategory.CAPES, CosmeticCategory.WINGS, CosmeticCategory.HATS,
            CosmeticCategory.HALOS, CosmeticCategory.PETS};
    private static final float[] VIEW_YAW = {0.0F, 90.0F, 180.0F};
    private static int lastCategory = CosmeticCategory.WINGS.ordinal();

    private final long openedAt = System.nanoTime();
    private final CosmeticView view = new CosmeticView(true);
    private final Ui6TextModel search = new Ui6TextModel().maxLength(24);
    private final float[] ring = new float[2 * 49];
    private int category = lastCategory;
    private long switchedAt = System.currentTimeMillis();
    private float scroll;
    private float scrollTarget;
    private float yaw = 180.0F;
    private float yawTarget = 180.0F;
    private int viewSide = 2;
    private float zoom = 1.0F;
    private float zoomTarget = 1.0F;
    private boolean air = true;
    private @Nullable Emote previewEmote;
    private long previewEmoteAt;
    private @Nullable Emote selectedEmote;
    private String notice = "";
    private long noticeAt;
    private @Nullable AvatarRenderState menuState;
    private @Nullable CompletableFuture<Optional<PlayerSkin>> menuSkin;

    // The look of this frame (Jello 6 or Jello 5).
    private boolean six;
    private Ui6Font font;
    private int ink;
    private int sub;
    private int muted;

    public WardrobeScreen() {
        super(Component.literal(JelloText.t("wardrobe.title", "Wardrobe")));
        if (this.category == CosmeticCategory.EMOTES.ordinal()) {
            List<Emote> wheel = CosmeticStore.wheel();
            this.selectedEmote = wheel.isEmpty() ? null : wheel.getFirst();
        }
    }

    /** Opens the Wardrobe (Spotlight, pause menu, main menu, Orbit) and returns it. */
    public static WardrobeScreen open() {
        WardrobeScreen screen = new WardrobeScreen();
        Minecraft.getInstance().gui.setScreen(screen);
        return screen;
    }

    /** For the dev harness: shows a category without the fade. */
    public void showCategory(CosmeticCategory category) {
        this.select(category.ordinal());
        this.switchedAt = 0L;
    }

    /** For the dev harness: plays an emote on the preview. */
    public void previewEmote(Emote emote) {
        this.previewEmote = emote;
        this.previewEmoteAt = System.nanoTime();
        this.selectedEmote = emote;
    }

    @Override
    public HubPage hubPage() {
        return HubPage.COSMETICS;
    }

    @Override
    public boolean hubTyping() {
        return this.ui.input.isCapturingText();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        if (JelloHub.shown(this)) {
            JelloHub.draw(graphics, this);
            JelloUi.jello6(() -> super.extractRenderState(graphics));
        } else {
            super.extractRenderState(graphics);
        }
    }

    @Override
    protected float density() {
        if (JelloHub.shown(this)) {
            return JelloHub.density() * Math.min(JelloHub.PANE_W / PANEL_W, JelloHub.PANE_H / PANEL_H);
        }
        float unit = Ui6Scale.get();
        float fit = Math.min(Ui6Scale.framebufferWidth() / unit / 1920.0F, Ui6Scale.framebufferHeight() / unit / 1080.0F);
        return Math.max(0.5F, Math.min(1.25F, fit));
    }

    @Override
    public void onClose() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            mc.gui.setScreen(new TitleScreen());
        } else {
            super.onClose();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!this.ui.input.isCapturingText()) {
            if (event.isEscape() && !this.search.text().isEmpty()) {
                this.search.setText("");
                return true;
            }
            if (event.key() == InputConstants.KEY_DOWN || event.key() == InputConstants.KEY_UP) {
                this.select(Math.floorMod(this.category + (event.key() == InputConstants.KEY_DOWN ? 1 : -1), CATEGORIES.length));
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private void select(int index) {
        if (index < 0 || index >= CATEGORIES.length || index == this.category) {
            return;
        }
        this.category = index;
        lastCategory = index;
        this.switchedAt = System.currentTimeMillis();
        this.scroll = 0.0F;
        this.scrollTarget = 0.0F;
        this.search.setText("");
    }

    private float fade() {
        float t = Math.min(1.0F, (System.currentTimeMillis() - this.switchedAt) / 220.0F);
        return 1.0F - (1.0F - t) * (1.0F - t);
    }

    private float radius(float jello6) {
        return this.six ? jello6 : Math.min(jello6, 4.0F);
    }

    private static String title(CosmeticCategory category) {
        return JelloText.t("wardrobe.category." + category.name().toLowerCase(Locale.ROOT), category.title);
    }

    private static String hint(CosmeticCategory category) {
        return JelloText.t("wardrobe.hint." + category.name().toLowerCase(Locale.ROOT), category.hint);
    }

    private static String slotName(CosmeticCategory category) {
        return switch (category) {
            case CAPES -> JelloText.t("wardrobe.slot.cape", "Cape");
            case WINGS -> JelloText.t("wardrobe.slot.wings", "Wings");
            case HATS -> JelloText.t("wardrobe.slot.hat", "Hat");
            case HALOS -> JelloText.t("wardrobe.slot.halo", "Halo");
            default -> JelloText.t("wardrobe.slot.pet", "Pet");
        };
    }

    private static @Nullable Ui6Texture thumbnail(Cosmetic cosmetic) {
        return Ui6Texture.resource(THUMBNAILS + cosmetic.id() + ".png");
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    protected void draw(Ui6Context ui) {
        this.six = JelloUi.isUi6();
        this.font = this.six ? Ui6Context.medium() : Ui6Context.light();
        this.ink = this.six ? 0xFF1B1E23 : 0xFF010101;
        this.sub = this.six ? 0xFF3A3F47 : 0xFF333333;
        this.muted = this.six ? 0xFF8A919C : 0xFF888888;
        ui.setPalette(Ui6Palette.light());
        Ui6Canvas c = ui.canvas();

        if (JelloHub.shown(this)) {
            JelloHub.Pane pane = JelloHub.pane(ui.density());
            float left = pane.x() + (pane.w() - PANEL_W) / 2.0F;
            this.preview(ui, left, pane.y(), 0.0F);
            this.side(ui, left + PREVIEW_W, pane.y());
            return;
        }

        this.background(ui);
        float px = Math.round((ui.width() - PANEL_W) / 2.0F);
        float py = Math.round((ui.height() - PANEL_H) / 2.0F) + 3.0F;
        this.header(ui, px, py);

        ui.input.block("panel", px, py, PANEL_W, PANEL_H);
        float r = this.radius(16.0F);
        c.shadow(px, py, PANEL_W, PANEL_H, r, Ui6Tokens.shadow("card"));
        c.roundRect(px, py, PANEL_W, PANEL_H, r, this.six ? 0xFFFFFFFF : 0xFFFEFEFE);
        this.preview(ui, px, py, r);
        this.side(ui, px + PREVIEW_W, py);
    }

    private void background(Ui6Context ui) {
        Minecraft mc = Minecraft.getInstance();
        Ui6Canvas c = ui.canvas();
        if (mc.level != null) {
            ui.dimWorld(0.45F);
            c.gradientV(0.0F, 0.0F, ui.width(), ui.height() * 0.3F, 0.0F, 0x660B1220, 0x000B1220);
            return;
        }
        Ui6Texture panorama = Ui6Texture.resource(PANORAMA);
        if (panorama != null) {
            float shift = (ui.input.pointerX() / Math.max(1.0F, ui.width()) - 0.5F) * 40.0F;
            c.image(panorama, -40.0F - shift, -20.0F, ui.width() + 80.0F, ui.height() + 40.0F, 0.0F, Ui6Canvas.Fit.COVER, 0xFFFFFFFF);
        } else {
            c.rect(0.0F, 0.0F, ui.width(), ui.height(), 0xFF101826);
        }
        c.rect(0.0F, 0.0F, ui.width(), ui.height(), 0x4A0B1220);
    }

    private void header(Ui6Context ui, float px, float py) {
        Ui6Canvas c = ui.canvas();
        Ui6Font heading = this.six ? Ui6Context.medium() : Ui6Context.light();
        ui.textMiddle(heading, JelloText.t("wardrobe.title", "Wardrobe"), px, py - 106.0F, 56.0F, 0xFFFFFFFF);
        String subtitle = networkOn()
                ? JelloText.t("wardrobe.subtitleOrbit", "Every cosmetic and emote is free. Saved on this computer, and in your account if cloud sync is on.")
                : JelloText.t("wardrobe.subtitle", "Every cosmetic and emote is free and saved on this computer.");
        ui.textMiddle(Ui6Context.light(), c.fit(Ui6Context.light(), subtitle, 20.0F, PANEL_W - 260.0F), px + 3.0F, py - 56.0F, 20.0F, 0xDBFFFFFF);

        String close = JelloText.t("wardrobe.toClose", "to close");
        float closeW = c.textWidth(heading, close, 18.0F);
        float right = px + PANEL_W;
        ui.textMiddle(heading, close, right - closeW, py - 83.0F, 18.0F, 0xE6FFFFFF);
        float keyW = c.textWidth(Ui6Context.medium(), "Esc", 14.0F) + 16.0F;
        float keyX = right - closeW - 10.0F - keyW;
        c.roundRect(keyX, py - 96.0F, keyW, 26.0F, this.radius(6.0F), 0x29FFFFFF, 1.0F, 0x4DFFFFFF);
        ui.textMiddle(Ui6Context.medium(), "Esc", keyX + keyW / 2.0F, py - 83.0F, 14.0F, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
    }

    // ---- preview ----

    private void preview(Ui6Context ui, float px, float py, float r) {
        Ui6Canvas c = ui.canvas();
        int top = this.six ? 0xFFF1F4F8 : 0xFFF5F5F5;
        int bottom = this.six ? 0xFFE5EAF1 : 0xFFE9E9E9;
        if (r > 0.0F) {
            c.gradientV(px, py, PREVIEW_W + r, PANEL_H, r, top, bottom);
            c.rect(px + PREVIEW_W, py, r, PANEL_H, this.six ? 0xFFFFFFFF : 0xFFFEFEFE);
        } else {
            // In the Jello Hub: a tile of its own on the glass.
            c.roundRect(px, py, PREVIEW_W, PANEL_H, 16.0F, AiLook.tile());
        }

        // Turning: drag anywhere over the player, the wheel zooms.
        Ui6Input.State turn = ui.input.widget("turn", px, py + 60.0F, PREVIEW_W, 520.0F, false);
        if (turn.held()) {
            ui.input.ownDrag("turn");
            this.yawTarget += ui.input.deltaX() * 0.6F;
            this.yaw = this.yawTarget;
            this.viewSide = -1;
        }
        float wheel = ui.input.scroll("zoom", px, py + 60.0F, PREVIEW_W, 520.0F);
        if (wheel != 0.0F) {
            this.zoomTarget = Math.max(0.75F, Math.min(1.6F, this.zoomTarget + wheel * 0.1F));
        }

        String[] views = {JelloText.t("wardrobe.view.front", "Front"), JelloText.t("wardrobe.view.side", "Side"),
                JelloText.t("wardrobe.view.back", "Back")};
        int side = Ui6Controls.segmented(ui, "view", views, this.viewSide, px + 20.0F, py + 20.0F, 210.0F, 34.0F);
        if (side != this.viewSide && side >= 0) {
            this.viewSide = side;
            float target = VIEW_YAW[side];
            this.yawTarget = target + Math.round((this.yaw - target) / 360.0F) * 360.0F;
        }
        String[] poses = {JelloText.t("wardrobe.pose.ground", "On the ground"), JelloText.t("wardrobe.pose.air", "In the air")};
        this.air = Ui6Controls.segmented(ui, "pose", poses, this.air ? 1 : 0, px + PREVIEW_W - 20.0F - 240.0F, py + 20.0F, 240.0F, 34.0F) == 1;

        this.yaw += (this.yawTarget - this.yaw) * 0.25F;
        this.zoom += (this.zoomTarget - this.zoom) * 0.25F;
        this.animate();

        // The turntable: a soft shadow and a dashed ring under the feet, with a handle that follows the turn.
        float cx = px + PREVIEW_W / 2.0F;
        float feet = py + 520.0F;
        c.glow(cx - 120.0F, feet - 8.0F, 240.0F, 16.0F, 8.0F, 18.0F, 0x2E1B1E23);
        float rx = 184.0F;
        float ry = 38.0F;
        for (int i = 0; i <= 48; i++) {
            double a = Math.PI * 2.0 * i / 48.0;
            this.ring[2 * i] = cx + (float) Math.cos(a) * rx;
            this.ring[2 * i + 1] = feet + (float) Math.sin(a) * ry;
        }
        int accent = Ui6Theme.accent();
        c.polyline(this.ring, 2.0F, 7.0F, 6.0F, withAlpha(accent, 0.55F));

        double turnA = Math.toRadians(this.yaw);
        float hx = cx + (float) Math.sin(turnA) * rx;
        float hy = feet + (float) Math.cos(turnA) * ry;
        boolean behind = Math.cos(turnA) < 0.0;
        if (behind) {
            this.handle(ui, hx, hy, cx, feet, rx, ry);
        }
        EntityRenderState state = this.previewState();
        if (state != null) {
            c.push();
            c.clip(px, py + 58.0F, PREVIEW_W, 520.0F);
            float box = 2.35F / this.zoom;
            float h = 470.0F;
            c.model(state, box, px + 20.0F, feet - h * (0.5F + 0.5F / 1.1F), PREVIEW_W - 40.0F, h);
            c.pop();
        }

        if (!behind) {
            this.handle(ui, hx, hy, cx, feet, rx, ry);
        }

        ui.textMiddle(this.font, JelloText.t("wardrobe.turnHint", "Drag anywhere to turn · scroll to zoom"), cx, py + 575.0F, 14.0F,
                this.muted, Ui6Canvas.Align.CENTER);
        this.wearing(ui, px + 24.0F, py + PANEL_H - 20.0F - 96.0F);
    }

    /** The turntable's handle at (hx, hy): drag it around the ring to turn the player. */
    private void handle(Ui6Context ui, float hx, float hy, float cx, float feet, float rx, float ry) {
        Ui6Canvas c = ui.canvas();
        Ui6Input.State handle = ui.input.widget("handle", hx - 16.0F, hy - 16.0F, 32.0F, 32.0F, false);
        if (handle.held()) {
            ui.input.ownDrag("handle");
            float dx = (ui.input.pointerX() - cx) / rx;
            float dy = (ui.input.pointerY() - feet) / ry;
            float target = (float) Math.toDegrees(Math.atan2(dx, dy));
            this.yawTarget = target + Math.round((this.yaw - target) / 360.0F) * 360.0F;
            this.yaw = this.yawTarget;
            this.viewSide = -1;
        }
        c.shadow(hx - 11.0F, hy - 11.0F, 22.0F, 22.0F, this.radius(11.0F), Ui6Tokens.shadow("card"));
        c.roundRect(hx - 11.0F, hy - 11.0F, 22.0F, 22.0F, this.radius(11.0F), handle.hovered() || handle.held() ? Ui6Theme.accentHover() : Ui6Theme.accent());
    }

    private void animate() {
        float time = (System.nanoTime() - this.openedAt) / 1.0E9F;
        this.view.time = time;
        this.view.wingSpread = this.air ? 1.0F : 0.0F;
        this.view.emote = null;
        if (this.previewEmote != null) {
            Emote emote = this.previewEmote;
            float t = (System.nanoTime() - this.previewEmoteAt) / 1.0E9F;
            float length = emote.loops() ? PREVIEW_LOOP_SECONDS : emote.seconds;
            if (t >= length) {
                this.previewEmote = null;
            } else {
                this.view.emote = emote;
                this.view.emoteTime = t;
                this.view.emoteWeight = emote.loops() ? Emote.smooth(t / Emote.FADE_IN) * Emote.smooth((length - t) / Emote.FADE_OUT) : emote.weight(t);
            }
        }
    }

    /** The five slots under the preview: what is worn, × to take it off, + (or the picture) to go to its tab. */
    private void wearing(Ui6Context ui, float x, float y) {
        Ui6Canvas c = ui.canvas();
        float slotW = 92.0F;
        float gap = (PREVIEW_W - 48.0F - SLOTS.length * slotW) / (SLOTS.length - 1);
        float box = 72.0F;
        float r = this.radius(14.0F);
        int accent = Ui6Theme.accent();
        for (int i = 0; i < SLOTS.length; i++) {
            CosmeticCategory category = SLOTS[i];
            float sx = x + i * (slotW + gap) + (slotW - box) / 2.0F;
            float sy = y;
            Cosmetic worn = CosmeticStore.equipped(category);
            Ui6Input.State state = ui.input.widget("slot " + i, sx, sy, box, box, true);
            if (worn == null) {
                c.roundRect(sx, sy, box, box, r, state.hovered() ? 0x0F1B1E23 : 0x00000000, 2.0F, this.six ? 0xFFC3C9D2 : 0xFFC8C8C8);
                ui.textMiddle(Ui6Context.light(), "+", sx + box / 2.0F, sy + box / 2.0F - 1.0F, 26.0F, this.six ? 0xFFA9B0BB : 0xFFAAAAAA,
                        Ui6Canvas.Align.CENTER);
            } else {
                c.shadow(sx, sy, box, box, r, Ui6Tokens.shadow("card"));
                c.roundRect(sx, sy, box, box, r, 0xFFFFFFFF, 2.0F, accent);
                Ui6Texture picture = thumbnail(worn);
                if (picture != null) {
                    c.image(picture, sx + 4.0F, sy + 4.0F, box - 8.0F, box - 8.0F, 0.0F, Ui6Canvas.Fit.CONTAIN, 0xFFFFFFFF);
                }
            }
            if (state.clicked()) {
                this.select(category.ordinal());
            }
            ui.tooltip("slot " + i, state.hovered(), worn != null ? worn.label() : JelloText.t("wardrobe.pickOne", "Pick one"));
            if (worn != null && (state.hovered() || ui.input.widget("off " + i, sx + box - 22.0F, sy - 8.0F, 22.0F, 22.0F, false).hovered())) {
                float ox = sx + box - 11.0F;
                float oy = sy + 3.0F;
                Ui6Input.State off = ui.input.widget("off " + i, ox - 11.0F, oy - 11.0F, 22.0F, 22.0F, true);
                c.roundRect(ox - 11.0F, oy - 11.0F, 22.0F, 22.0F, this.radius(11.0F), off.hovered() ? 0xFF3A3F47 : 0xFF1B1E23);
                Ui6Icon.CLOSE.draw(c, ox, oy, 10.0F, 0xFFFFFFFF);
                if (off.clicked()) {
                    CosmeticStore.unequip(category);
                }
            }
            ui.textMiddle(this.font, slotName(category), sx + box / 2.0F, sy + box + 15.0F, 13.0F, this.six ? 0xFF69707C : 0xFF666666,
                    Ui6Canvas.Align.CENTER);
        }
    }

    /** The player for the preview: in game the real player (its own skin and cape), at the menu one built from the account. */
    private @Nullable EntityRenderState previewState() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        AvatarRenderState avatar;
        if (player != null && mc.level != null) {
            EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(player).createRenderState(player, 1.0F);
            if (!(state instanceof AvatarRenderState a)) {
                return null;
            }
            avatar = a;
            avatar.walkAnimationPos = 0.0F;
            avatar.walkAnimationSpeed = 0.0F;
            avatar.isCrouching = false;
            avatar.isFallFlying = false;
            avatar.isInvisible = false;
            avatar.swimAmount = 0.0F;
            avatar.capeFlap = 0.0F;
            avatar.capeLean = 0.0F;
            avatar.capeLean2 = 0.0F;
        } else {
            avatar = this.menuState();
        }
        avatar.bodyRot = 180.0F + this.yaw;
        avatar.yRot = 0.0F;
        avatar.xRot = 0.0F;
        avatar.ageInTicks = this.view.time * 20.0F;
        // Shown without a helmet or an elytra, so the hat, the halo and the wings can be seen.
        avatar.headEquipment = ItemStack.EMPTY;
        if (avatar.chestEquipment.has(DataComponents.GLIDER)) {
            avatar.chestEquipment = ItemStack.EMPTY;
        }
        this.view.attach(avatar);
        return avatar;
    }

    private AvatarRenderState menuState() {
        AvatarRenderState state = this.menuState;
        if (state == null) {
            state = new AvatarRenderState();
            state.entityType = EntityTypes.PLAYER;
            state.boundingBoxWidth = 0.6F;
            state.boundingBoxHeight = 1.8F;
            state.eyeHeight = 1.62F;
            state.showHat = true;
            state.showJacket = true;
            state.showLeftPants = true;
            state.showRightPants = true;
            state.showLeftSleeve = true;
            state.showRightSleeve = true;
            this.menuState = state;
        }
        Minecraft mc = Minecraft.getInstance();
        GameProfile profile = mc.getGameProfile();
        if (this.menuSkin == null) {
            this.menuSkin = mc.getSkinManager().get(profile).exceptionally(failure -> Optional.empty());
        }
        PlayerSkin skin = this.menuSkin.getNow(Optional.empty()).orElseGet(() -> DefaultPlayerSkin.get(profile.id()));
        Identifier cape = CosmeticsClient.active() ? CosmeticTextures.cape(CosmeticStore.equipped(CosmeticCategory.CAPES)) : null;
        if (cape != null) {
            skin = new PlayerSkin(skin.body(), new ClientAsset.ResourceTexture(cape, cape), skin.elytra(), skin.model(), skin.secure());
        }
        state.skin = skin;
        state.showCape = cape != null || skin.cape() != null;
        return state;
    }

    // ---- tabs, grid and footer ----

    private record Tile(@Nullable Cosmetic cosmetic, @Nullable Emote emote, String name) {
    }

    private List<Tile> tiles(CosmeticCategory current) {
        String query = this.search.text().trim().toLowerCase(Locale.ROOT);
        List<Tile> tiles = new ArrayList<>();
        if (current == CosmeticCategory.EMOTES) {
            for (Emote emote : Emote.values()) {
                if (query.isEmpty() || emote.label().toLowerCase(Locale.ROOT).contains(query)) {
                    tiles.add(new Tile(null, emote, emote.label()));
                }
            }
            return tiles;
        }
        if (query.isEmpty()) {
            tiles.add(new Tile(null, null, JelloText.t("wardrobe.none", "None")));
        }
        for (Cosmetic cosmetic : Cosmetic.of(current)) {
            if (query.isEmpty() || cosmetic.label().toLowerCase(Locale.ROOT).contains(query)) {
                tiles.add(new Tile(cosmetic, null, cosmetic.label()));
            }
        }
        return tiles;
    }

    private void side(Ui6Context ui, float sx, float py) {
        Ui6Canvas c = ui.canvas();
        float x = sx + 32.0F;
        float right = sx + PANEL_W - PREVIEW_W - 32.0F;
        CosmeticCategory current = CATEGORIES[this.category];
        float tabsRight = this.tabs(ui, x, py + 26.0F, right - x - 16.0F - 160.0F);
        float searchW = Math.max(160.0F, Math.min(230.0F, right - tabsRight - 16.0F));
        Ui6TextField.draw(ui, "search", this.search, right - searchW, py + 26.0F, searchW, 38.0F,
                JelloText.t("wardrobe.search", "Search"), Ui6Icon.SEARCH);

        float alpha = this.fade();
        float rise = (1.0F - alpha) * 10.0F;
        float capY = py + 108.0F + rise;
        ui.textMiddle(this.font, title(current), x, capY, 30.0F, withAlpha(this.ink, alpha));
        boolean showNotice = !this.notice.isEmpty() && System.currentTimeMillis() - this.noticeAt < 3000L;
        String hint = showNotice ? this.notice : hint(current);
        float hintSize = 16.0F;
        float titleW = c.textWidth(this.font, title(current), 30.0F);
        ui.textMiddle(this.font, c.fit(this.font, hint, hintSize, right - x - titleW - 24.0F), right, capY + 4.0F, hintSize,
                withAlpha(showNotice ? 0xFFE0492B : this.muted, alpha), Ui6Canvas.Align.RIGHT);

        this.grid(ui, current, x, py, alpha, rise);
        this.footer(ui, x, right, py + PANEL_H - FOOT_H);
    }

    /** One row of tabs, a dot on each where something is worn; narrower padding when they would not fit. Returns its right edge. */
    private float tabs(Ui6Context ui, float x, float y, float room) {
        Ui6Canvas c = ui.canvas();
        int accent = Ui6Theme.accent();
        float size = 17.0F;
        float[] labelW = new float[CATEGORIES.length];
        boolean[] dots = new boolean[CATEGORIES.length];
        float fixed = 8.0F * (CATEGORIES.length - 1);
        for (int i = 0; i < CATEGORIES.length; i++) {
            CosmeticCategory category = CATEGORIES[i];
            labelW[i] = c.textWidth(this.font, title(category), size);
            dots[i] = category == CosmeticCategory.EMOTES ? !CosmeticStore.wheel().isEmpty() : CosmeticStore.equipped(category) != null;
            fixed += labelW[i] + (dots[i] ? 15.0F : 0.0F);
        }
        float pad = Math.max(8.0F, Math.min(this.six ? 18.0F : 14.0F, (room - fixed) / (2.0F * CATEGORIES.length)));
        float at = x;
        for (int i = 0; i < CATEGORIES.length; i++) {
            CosmeticCategory category = CATEGORIES[i];
            String label = title(category);
            boolean worn = dots[i];
            float w = labelW[i] + 2.0F * pad + (worn ? 15.0F : 0.0F);
            boolean on = i == this.category;
            Ui6Input.State state = ui.input.widget("tab " + i, at, y, w, 38.0F, true);
            int fill = on ? accent : this.six ? (state.hovered() ? 0xFFE6E9EE : 0xFFF0F2F5) : (state.hovered() ? 0x0F000000 : 0x00000000);
            c.roundRect(at, y, w, 38.0F, this.radius(19.0F), fill);
            int text = on ? 0xFFFFFFFF : this.six ? 0xFF3A3F47 : 0xFF444444;
            ui.textMiddle(this.font, label, at + pad, y + 19.0F, size, text);
            if (worn) {
                float dx = at + w - pad - 3.5F;
                c.roundRect(dx - 3.5F, y + 15.5F, 7.0F, 7.0F, this.six ? 3.5F : 2.0F, on ? 0xFFFFFFFF : accent);
            }
            if (state.clicked()) {
                this.select(i);
            }
            at += w + 8.0F;
        }
        return at - 8.0F;
    }

    private void grid(Ui6Context ui, CosmeticCategory current, float x, float py, float alpha, float rise) {
        Ui6Canvas c = ui.canvas();
        List<Tile> tiles = this.tiles(current);
        float top = py + GRID_TOP;
        float bottom = py + PANEL_H - FOOT_H - 8.0F;
        int rows = (tiles.size() + COLUMNS - 1) / COLUMNS;
        float content = rows * TILE_H + Math.max(0, rows - 1) * TILE_GAP;
        float max = Math.max(0.0F, content - (bottom - top) + 8.0F);
        float wheel = ui.input.scroll("grid", x - 8.0F, top - 8.0F, COLUMNS * (TILE_W + TILE_GAP) + 8.0F, bottom - top + 8.0F);
        this.scrollTarget = Math.max(0.0F, Math.min(max, this.scrollTarget - wheel * 70.0F));
        this.scroll += (this.scrollTarget - this.scroll) * 0.35F;
        if (Math.abs(this.scrollTarget - this.scroll) < 0.5F) {
            this.scroll = this.scrollTarget;
        }

        c.push();
        c.clip(x - 12.0F, top - 8.0F, COLUMNS * (TILE_W + TILE_GAP) + 16.0F, bottom - top + 8.0F);
        ui.input.pushClip(x - 12.0F, top - 8.0F, COLUMNS * (TILE_W + TILE_GAP) + 16.0F, bottom - top + 8.0F);
        for (int i = 0; i < tiles.size(); i++) {
            float tx = x + (i % COLUMNS) * (TILE_W + TILE_GAP);
            float ty = top + (i / COLUMNS) * (TILE_H + TILE_GAP) - this.scroll + rise;
            if (ty + TILE_H < top - 8.0F || ty > bottom) {
                continue;
            }
            this.tile(ui, tiles.get(i), current, i, tx, ty, alpha);
        }
        ui.input.popClip();
        c.pop();

        if (tiles.isEmpty()) {
            ui.textMiddle(this.font, JelloText.t("wardrobe.nothing", "Nothing matches \"{0}\"", this.search.text()), x, top + 20.0F, 16.0F,
                    this.muted);
        }
        if (max > 0.0F) {
            float track = bottom - top;
            float bar = Math.max(30.0F, track * track / (track + max));
            float barY = top + (track - bar) * this.scroll / max;
            c.roundRect(x + COLUMNS * (TILE_W + TILE_GAP) - 6.0F, barY, 4.0F, bar, 2.0F, 0x2E000000);
        }
    }

    private void tile(Ui6Context ui, Tile tile, CosmeticCategory current, int index, float x, float y, float alpha) {
        Ui6Canvas c = ui.canvas();
        int accent = Ui6Theme.accent();
        boolean none = tile.cosmetic == null && tile.emote == null;
        boolean on = none ? CosmeticStore.equipped(current) == null
                : tile.cosmetic != null ? CosmeticStore.isEquipped(tile.cosmetic) : CosmeticStore.onWheel(tile.emote);
        Object id = "tile " + current.ordinal() + " " + index;
        Ui6Input.State state = ui.input.widget(id, x, y, TILE_W, TILE_H, true);
        float lift = ui.anim.value01(id, 0, state.hovered() && !on ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        float ty = y - 3.0F * lift;
        float r = this.radius(16.0F);
        if (lift > 0.01F) {
            c.shadow(x, ty, TILE_W, TILE_H, r, Ui6Tokens.shadow("card"));
        }
        int base = this.six ? 0xFFF4F6F9 : 0xFFF5F5F5;
        int fill = on ? (this.six ? 0xFFEAF3FE : 0xFFEDF5FF) : lerp(base, 0xFFFFFFFF, lift);
        if (on) {
            c.roundRect(x, ty, TILE_W, TILE_H, r, withAlpha(fill, alpha), 2.0F, withAlpha(accent, alpha));
        } else {
            c.roundRect(x, ty, TILE_W, TILE_H, r, withAlpha(fill, alpha));
        }

        float picX = x + 13.0F;
        float picY = ty + 6.0F;
        float pic = 164.0F;
        if (tile.cosmetic != null) {
            Ui6Texture picture = thumbnail(tile.cosmetic);
            if (picture != null) {
                c.image(picture, picX, picY, pic, pic, 0.0F, Ui6Canvas.Fit.CONTAIN, withAlpha(0xFFFFFFFF, alpha));
            }
        } else if (tile.emote != null) {
            float time = (System.nanoTime() - this.openedAt) / 1.0E9F;
            Emote emote = tile.emote;
            float t = state.hovered() ? (emote.loops() ? time : time % emote.seconds) : emote.seconds > 0.0F ? Math.min(0.9F, emote.seconds * 0.4F) : 0.6F;
            float cx = picX + pic / 2.0F;
            float cy = picY + pic / 2.0F;
            c.circle(cx, cy, 54.0F, withAlpha(lerp(emote.color, 0xFFFFFFFF, 0.82F), alpha));
            EmoteFigure.draw(new CanvasPen(c), emote, t, cx, cy, 84.0F, withAlpha(emote.color, alpha));
        } else {
            int grey = withAlpha(this.six ? 0xFFB9C0CA : 0xFFBBBBBB, alpha);
            float cx = picX + pic / 2.0F;
            float cy = picY + 76.0F;
            c.ring(cx, cy, 30.0F, 3.0F, grey);
            c.line(cx - 21.0F, cy + 21.0F, cx + 21.0F, cy - 21.0F, 3.0F, grey);
        }

        if (on) {
            float ck = 26.0F;
            float kx = x + TILE_W - 12.0F - ck;
            float ky = ty + 12.0F;
            c.roundRect(kx, ky, ck, ck, this.six ? ck / 2.0F : 4.0F, withAlpha(accent, alpha));
            Ui6Icon.CHECK.draw(c, kx + ck / 2.0F, ky + ck / 2.0F, 14.0F, withAlpha(0xFFFFFFFF, alpha));
            String label = tile.emote != null ? JelloText.t("wardrobe.onWheel", "On wheel") : JelloText.t("wardrobe.wearing", "Wearing");
            ui.textMiddle(this.font, label, x + TILE_W - 14.0F, ty + TILE_H - 22.0F, 13.0F, withAlpha(accent, alpha), Ui6Canvas.Align.RIGHT);
        }
        float nameRoom = TILE_W - 32.0F - (on ? 64.0F : 0.0F);
        ui.textMiddle(this.font, c.fit(this.font, tile.name, 17.0F, nameRoom), x + 16.0F, ty + TILE_H - 23.0F, 17.0F, withAlpha(this.ink, alpha));

        if (state.clicked() && alpha > 0.9F) {
            this.click(tile, current);
        }
    }

    private void click(Tile tile, CosmeticCategory current) {
        if (tile.cosmetic != null) {
            CosmeticStore.toggle(tile.cosmetic);
        } else if (tile.emote != null) {
            if (!CosmeticStore.toggleWheel(tile.emote)) {
                this.notice = JelloText.t("wardrobe.wheelFull", "The wheel is full (16). Take one off first.");
                this.noticeAt = System.currentTimeMillis();
            }
            this.previewEmote(tile.emote);
            return;
        } else {
            CosmeticStore.unequip(current);
        }
        if (current == CosmeticCategory.WINGS) {
            this.air = true;
            if (this.viewSide == 0) {
                this.viewSide = 2;
                this.yawTarget = 180.0F + Math.round((this.yaw - 180.0F) / 360.0F) * 360.0F;
            }
        }
    }

    private void footer(Ui6Context ui, float x, float right, float y) {
        Ui6Canvas c = ui.canvas();
        c.rect(x, y, right - x, 1.0F, this.six ? 0x121B1E23 : 0x1F000000);
        float mid = y + FOOT_H / 2.0F;
        float at = x;
        if (networkOn()) {
            NetworkClient client = NetworkClient.get();
            boolean on = client.choices().showCosmetics();
            float toggleY = mid - Ui6Controls.toggleHeight() / 2.0F;
            if (Ui6Controls.toggle(ui, "visible", on, at, toggleY) != on) {
                client.setShowCosmetics(!on);
            }
            at += Ui6Controls.toggleWidth() + 14.0F;
            String label = JelloText.t("wardrobe.visible", "Visible to Jello users");
            float w = c.textWidth(this.font, label, 16.0F);
            ui.textMiddle(this.font, label, at, mid, 16.0F, this.sub);
            ui.tooltip("visible help", ui.input.widget("visible help", at, mid - 12.0F, w, 24.0F, false).hovered(), on
                    ? JelloText.t("wardrobe.visibleOn", "Friends and other Jello players see your cosmetics and emotes. Everyone else sees your normal skin.")
                    : JelloText.t("wardrobe.visibleOff", "Only you see your cosmetics: in third person, the inventory and here."));
        } else {
            String label = JelloText.t("wardrobe.onlyYou", "Only you see them");
            float w = c.textWidth(this.font, label, 16.0F);
            ui.textMiddle(this.font, label, at, mid, 16.0F, this.sub);
            ui.tooltip("only you", ui.input.widget("only you", at, mid - 12.0F, w, 24.0F, false).hovered(),
                    JelloText.t("wardrobe.onlyYouHelp", "Cosmetics show in third person, the inventory and here. Other players see your normal skin."));
        }

        String play = JelloText.t("wardrobe.playEmote", "Play emote");
        float buttonH = 38.0F;
        float buttonW = Ui6Widgets.buttonWidth(ui, Ui6Icon.PLAY, play, buttonH);
        float bx = right - buttonW;
        if (Ui6Widgets.button(ui, "play", Ui6Icon.PLAY, play, bx, mid - buttonH / 2.0F, buttonW, buttonH, Ui6Widgets.ButtonKind.SECONDARY)) {
            this.previewEmote(this.emoteToPlay());
        }
        int worn = CosmeticStore.equippedCount();
        String saved = JelloText.t("wardrobe.saved", "{0} worn · saved automatically", worn);
        ui.textMiddle(this.font, saved, bx - 18.0F, mid, 15.0F, this.muted, Ui6Canvas.Align.RIGHT);
    }

    private Emote emoteToPlay() {
        if (this.selectedEmote != null) {
            return this.selectedEmote;
        }
        List<Emote> wheel = CosmeticStore.wheel();
        return wheel.isEmpty() ? Emote.WAVE : wheel.getFirst();
    }

    private static boolean networkOn() {
        return NetworkEntry.active() && NetworkClient.get().joined();
    }

    private static int withAlpha(int color, float alpha) {
        int a = Math.round((color >>> 24) * Math.max(0.0F, Math.min(1.0F, alpha)));
        return a << 24 | color & 0xFFFFFF;
    }

    private static int lerp(int a, int b, float t) {
        return CosmeticAtlas.mix(a, b, t);
    }

    /** The emote figures' pen on a UI 6 canvas. */
    private record CanvasPen(Ui6Canvas canvas) implements EmoteFigure.Pen {
        @Override
        public void line(float x0, float y0, float x1, float y1, float width, int color) {
            this.canvas.line(x0, y0, x1, y1, width, color);
        }

        @Override
        public void dot(float cx, float cy, float radius, int color) {
            this.canvas.circle(cx, cy, radius, color);
        }
    }
}
