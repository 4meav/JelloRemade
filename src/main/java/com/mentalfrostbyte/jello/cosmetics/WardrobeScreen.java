package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.compat.gl.GuiBridge;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.authlib.GameProfile;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * The Wardrobe, in the Jello Settings style: a white rounded card on the blurred background, a grey category column
 * (the selected one a blue row), a turnable player preview, and a grid of tiles for the category. A tile click wears
 * the cosmetic (one per category; clicking it again takes it off) or, on the Emotes tab, puts the emote on the wheel or
 * takes it off and plays it on the preview. Everything is saved at once in {@code sigma5/cosmetics.json}.
 * <p>
 * Sizes run from a compact layout at 854x480 to the design at 1920x1080 ({@link #m}), as Jello Settings.
 */
public final class WardrobeScreen extends Screen {
    private static final int ACCENT = UxRender.ACCENT;
    private static final int WHITE = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.86F);
    private static final int SUB = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.45F);
    private static final int CATEGORY_INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.78F);
    private static final int GREY = 0xFF6B6B72;
    private static final int COLUMN = 0xFFF3F4F6;
    private static final int TILE = 0xFFF7F8FA;
    private static final int TILE_OVER = 0xFFF0F2F5;
    private static final int SEARCH = 0xFFF4F5F7;
    private static final int PREVIEW_TOP = 0xFFEEF2F7;
    private static final int PREVIEW_BOTTOM = 0xFFE2E8F0;
    private static final int BUTTON_BORDER = 0xFFC9D2DE;
    private static final float SMALL = 480.0F / 1080.0F;
    private static final int FADE_MS = 220;
    private static final String FOOTER = "Only you see Jello cosmetics: they show in third person, the inventory and here. "
            + "Other players see your normal skin.";
    private static final String NETWORK_FOOTER = "Orbit is on. Turn the switch off and your cosmetics show only to "
            + "you, in third person and here.";
    private static final String VISIBLE_TEXT = "Friends and other Jello players see your cosmetics and emotes. "
            + "Everyone else sees your normal skin.";
    /** How long a looping emote plays on the preview. */
    private static final float PREVIEW_LOOP_SECONDS = 4.0F;

    private static final CosmeticCategory[] CATEGORIES = CosmeticCategory.values();
    private static int lastCategory;

    private final long openedAt = System.nanoTime();
    private final CosmeticView view = new CosmeticView(true);
    private int category = lastCategory;
    private long switchedAt = System.currentTimeMillis() - FADE_MS;
    private int mouseX;
    private int mouseY;
    private float scroll;
    private float scrollTarget;
    private String search = "";
    private float yaw = -24.0F;
    private float yawTarget = -24.0F;
    private float zoom = 1.0F;
    private float zoomTarget = 1.0F;
    private boolean dragging;
    private int dragX;
    private @Nullable Emote previewEmote;
    private long previewEmoteAt;
    private @Nullable Emote selectedEmote;
    private String notice = "";
    private long noticeAt;
    private @Nullable AvatarRenderState menuState;
    private @Nullable CompletableFuture<Optional<PlayerSkin>> menuSkin;

    // Sizes for this window (measure()).
    private float k;
    private TrueTypeFont titleFont;
    private TrueTypeFont subtitleFont;
    private TrueTypeFont categoryFont;
    private TrueTypeFont footerFont;
    private TrueTypeFont headingFont;
    private TrueTypeFont descriptionFont;
    private TrueTypeFont tileFont;
    private TrueTypeFont chipFont;
    private TrueTypeFont smallFont;
    private int cardX;
    private int cardY;
    private int cardW;
    private int cardH;
    private int cardR;
    private int columnW;
    private int previewW;
    private int gridX;
    private int gridW;
    private int pad;
    private int tilesTop;
    private int tileW;
    private int tileH;
    private int gap;
    private int footerTop;
    private int searchX;
    private int searchY;
    private int searchW;
    private int searchH;
    private int buttonsY;
    private int buttonH;
    /** The "Visible to Jello users" box; no height while the Network is off. */
    private int visibleTop;
    private int visibleH;
    private float visibleKnob = -1.0F;
    private final int[] buttonX = new int[3];
    private final int[] buttonW = new int[3];

    public WardrobeScreen() {
        super("Wardrobe");
        this.setListening(false);
        if (Minecraft.getInstance().level != null) {
            UxRender.blur();
        }
        if (this.category == CosmeticCategory.EMOTES.ordinal()) {
            List<Emote> wheel = CosmeticStore.wheel();
            this.selectedEmote = wheel.isEmpty() ? null : wheel.getFirst();
        }
    }

    /** Opens the Wardrobe (Spotlight, pause menu, main menu). */
    public static void open() {
        UxScreens.open(WardrobeScreen::new);
    }

    /** For the dev harness: shows a category without the fade. */
    public void showCategory(CosmeticCategory category) {
        this.select(category.ordinal());
        this.switchedAt = System.currentTimeMillis() - FADE_MS;
    }

    /** For the dev harness: plays an emote on the preview. */
    public void previewEmote(Emote emote) {
        this.previewEmote = emote;
        this.previewEmoteAt = System.nanoTime();
        this.selectedEmote = emote;
    }

    // =====================================================================================================
    // Sizes
    // =====================================================================================================

    private int m(int compact, int full) {
        return Math.round(compact + (full - compact) * this.k);
    }

    private float mf(float compact, float full) {
        return compact + (full - compact) * this.k;
    }

    private void measure(int w, int h) {
        float scale = Math.min(w / 1920.0F, h / 1080.0F);
        this.k = Math.max(0.0F, Math.min(1.0F, (scale - SMALL) / (1.0F - SMALL)));
        this.titleFont = WardrobeFonts.medium(this.mf(25, 50));
        this.subtitleFont = WardrobeFonts.light(this.mf(14, 20));
        this.categoryFont = WardrobeFonts.light(this.mf(18, 25));
        this.footerFont = WardrobeFonts.light(this.mf(12, 18));
        this.headingFont = WardrobeFonts.light(this.mf(24, 36));
        this.descriptionFont = WardrobeFonts.light(this.mf(12, 20));
        this.tileFont = WardrobeFonts.light(this.mf(14, 20));
        this.chipFont = WardrobeFonts.light(this.mf(12, 14));
        this.smallFont = WardrobeFonts.light(this.mf(12, 18));

        int top = this.m(78, 150);
        this.cardW = Math.max(360, Math.min(this.m(806, 1440), w - 2 * this.m(24, 80)));
        this.cardH = Math.max(220, Math.min(this.m(388, 794), h - top - this.m(14, 40)));
        this.cardX = (w - this.cardW) / 2;
        this.cardY = Math.max(top, Math.min((h - this.cardH) / 2 + this.m(30, 71), h - this.m(14, 24) - this.cardH));
        this.cardR = this.m(10, 14);
        this.columnW = this.m(168, 300);
        this.previewW = this.m(214, 420);
        this.gridX = this.cardX + this.columnW + this.previewW;
        this.gridW = this.cardW - this.columnW - this.previewW;
        this.pad = this.m(16, 34);
        this.gap = this.m(8, 16);
        this.tilesTop = this.cardY + this.m(78, 142);
        this.tileW = (this.gridW - 2 * this.pad - 2 * this.gap) / 3;
        this.tileH = this.m(84, 186);
        this.visibleH = networkOn() ? this.m(52, 112) : 0;
        this.visibleTop = this.cardY + this.m(72, 128);
        if (this.visibleH > 0) {
            this.tilesTop = this.visibleTop + this.visibleH + this.gap;
        }
        List<String> footer = WardrobeFonts.wrap(this.smallFont, footerText(), this.gridW - 2 * this.pad);
        this.footerTop = this.cardY + this.cardH - this.m(10, 20) - footer.size() * (this.smallFont.getHeight() + this.m(1, 3));
        this.searchW = this.m(116, 236);
        this.searchH = this.m(24, 40);
        this.searchX = this.gridX + this.gridW - this.pad - this.searchW;
        this.searchY = this.cardY + this.m(18, 36);
        this.buttonH = this.m(22, 36);
        this.buttonsY = this.cardY + this.cardH - this.m(12, 26) - this.buttonH;
    }

    // =====================================================================================================
    // Tiles
    // =====================================================================================================

    private record Tile(@Nullable Cosmetic cosmetic, @Nullable Emote emote, String name) {
    }

    private List<Tile> tiles() {
        CosmeticCategory current = CATEGORIES[this.category];
        String query = this.search.trim().toLowerCase(Locale.ROOT);
        List<Tile> tiles = new ArrayList<>();
        if (current == CosmeticCategory.EMOTES) {
            for (Emote emote : Emote.values()) {
                if (query.isEmpty() || emote.title.toLowerCase(Locale.ROOT).contains(query)) {
                    tiles.add(new Tile(null, emote, emote.title));
                }
            }
        } else {
            for (Cosmetic cosmetic : Cosmetic.of(current)) {
                if (query.isEmpty() || cosmetic.name().toLowerCase(Locale.ROOT).contains(query)) {
                    tiles.add(new Tile(cosmetic, null, cosmetic.name()));
                }
            }
        }
        return tiles;
    }

    private int tileX(int index) {
        return this.gridX + this.pad + (index % 3) * (this.tileW + this.gap);
    }

    private int tileY(int index) {
        return this.tilesTop + (index / 3) * (this.tileH + this.gap) - Math.round(this.scroll);
    }

    private int maxScroll(int count) {
        int rows = (count + 2) / 3;
        int content = rows * this.tileH + Math.max(0, rows - 1) * this.gap;
        return Math.max(0, content - (this.footerTop - this.m(6, 10) - this.tilesTop));
    }

    private boolean on(Tile tile) {
        return tile.cosmetic != null ? CosmeticStore.isEquipped(tile.cosmetic) : tile.emote != null && CosmeticStore.onWheel(tile.emote);
    }

    private void click(Tile tile) {
        UxRender.sound("clicksound");
        if (tile.cosmetic != null) {
            CosmeticStore.toggle(tile.cosmetic);
        } else if (tile.emote != null) {
            if (!CosmeticStore.toggleWheel(tile.emote)) {
                this.notice = "The wheel is full (16). Take one off first.";
                this.noticeAt = System.currentTimeMillis();
            }
            this.previewEmote(tile.emote);
        }
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    private void select(int index) {
        if (index < 0 || index >= CATEGORIES.length || index == this.category) {
            return;
        }
        this.category = index;
        lastCategory = index;
        this.switchedAt = System.currentTimeMillis();
        this.scroll = 0.0F;
        this.scrollTarget = 0.0F;
        this.search = "";
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        if (this.dragging) {
            this.yawTarget += (mouseX - this.dragX) * 0.6F;
            this.yaw = this.yawTarget;
            this.dragX = mouseX;
        }
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    private boolean inside(int x, int y, int w, int h) {
        return this.mouseX >= x && this.mouseX < x + w && this.mouseY >= y && this.mouseY < y + h;
    }

    private int categoryTop(int i) {
        return this.cardY + this.m(16, 30) + i * (this.m(34, 60) + 1);
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (super.onClick(mouseX, mouseY, mouseButton)) {
            return true;
        }
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (mouseButton != 0) {
            return false;
        }
        // Categories.
        for (int i = 0; i < CATEGORIES.length; i++) {
            if (this.inside(this.cardX, this.categoryTop(i), this.columnW, this.m(34, 60))) {
                if (i != this.category) {
                    UxRender.sound("clicksound");
                    this.select(i);
                }
                return true;
            }
        }
        // Preview: the buttons, else start turning it.
        int previewX = this.cardX + this.columnW;
        if (this.inside(previewX, this.cardY, this.previewW, this.cardH)) {
            for (int b = 0; b < 3; b++) {
                if (this.inside(this.buttonX[b], this.buttonsY, this.buttonW[b], this.buttonH)) {
                    UxRender.sound("clicksound");
                    switch (b) {
                        case 0 -> this.yawTarget = Math.round(this.yaw / 360.0F) * 360.0F;
                        case 1 -> this.yawTarget = Math.round((this.yaw - 180.0F) / 360.0F) * 360.0F + 180.0F;
                        default -> this.previewEmote(this.emoteToPlay());
                    }
                    return true;
                }
            }
            this.dragging = true;
            this.dragX = mouseX;
            return true;
        }
        if (this.visibleH > 0 && this.inside(this.switchX(), this.switchY(), this.switchW(), this.switchH())) {
            UxRender.sound("clicksound");
            NetworkClient client = NetworkClient.get();
            client.setShowCosmetics(!client.choices().showCosmetics());
            return true;
        }
        // Tiles.
        if (this.fade() < 1.0F || mouseY < this.tilesTop || mouseY >= this.footerTop) {
            return false;
        }
        List<Tile> tiles = this.tiles();
        for (int i = 0; i < tiles.size(); i++) {
            if (this.inside(this.tileX(i), this.tileY(i), this.tileW, this.tileH)) {
                this.click(tiles.get(i));
                return true;
            }
        }
        return false;
    }

    @Override
    public void onClick2(int mouseX, int mouseY, int mouseButton) {
        super.onClick2(mouseX, mouseY, mouseButton);
        if (mouseButton == 0) {
            this.dragging = false;
        }
    }

    @Override
    public void voidEvent3(float amount) {
        super.voidEvent3(amount);
        if (this.inside(this.cardX + this.columnW, this.cardY, this.previewW, this.cardH)) {
            this.zoomTarget = MthCompat.clamp(this.zoomTarget + amount * 0.1F, 0.75F, 1.6F);
        } else if (this.inside(this.gridX, this.cardY, this.gridW, this.cardH)) {
            int max = this.maxScroll(this.tiles().size());
            this.scrollTarget = MthCompat.clamp(this.scrollTarget - amount * this.m(40, 70), 0.0F, max);
        }
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (keyCode == 256) {
            if (!this.search.isEmpty()) {
                this.search = "";
                return;
            }
            this.close();
        } else if (keyCode == 259) {
            if (!this.search.isEmpty()) {
                this.search = this.search.substring(0, this.search.length() - 1);
                this.scrollTarget = 0.0F;
            }
        } else if (keyCode == 264 || keyCode == 265) {
            this.select(Math.floorMod(this.category + (keyCode == 264 ? 1 : -1), CATEGORIES.length));
        }
    }

    @Override
    public void charTyped(char typed) {
        super.charTyped(typed);
        if (typed >= ' ' && typed != 127 && this.search.length() < 24) {
            this.search += typed;
            this.scrollTarget = 0.0F;
        }
    }

    private void close() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            mc.gui.setScreen(new TitleScreen());
        } else {
            UxScreens.close();
        }
    }

    private Emote emoteToPlay() {
        if (this.selectedEmote != null) {
            return this.selectedEmote;
        }
        List<Emote> wheel = CosmeticStore.wheel();
        return wheel.isEmpty() ? Emote.WAVE : wheel.getFirst();
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public int getFPS() {
        return 60;
    }

    private float fade() {
        float t = Math.min(1.0F, (float) (System.currentTimeMillis() - this.switchedAt) / FADE_MS);
        return 1.0F - (1.0F - t) * (1.0F - t);
    }

    @Override
    public void draw(float partialTicks) {
        this.measure(this.getWidthA(), this.getHeightA());
        this.drawBackground();

        String esc = "Esc to close";
        int escW = this.subtitleFont.getWidth(esc);
        RenderUtil.drawString(this.titleFont, this.cardX, this.cardY - this.m(62, 128), WardrobeFonts.fit(this.titleFont, "Wardrobe", this.cardW - escW - 20), WHITE);
        RenderUtil.drawString(this.subtitleFont, this.cardX + this.m(2, 3), this.cardY - this.m(28, 56),
                WardrobeFonts.fit(this.subtitleFont, subtitle(), this.cardW - escW - 20),
                UxRender.alpha(WHITE, 0.9F));
        RenderUtil.drawString(this.subtitleFont, this.cardX + this.cardW - escW, this.cardY - this.m(48, 92), esc, UxRender.alpha(WHITE, 0.8F));

        UxRender.shadow(this.cardX, this.cardY, this.cardW, this.cardH, this.cardR, this.m(18, 30), this.m(5, 8), 0.16F);
        UxRender.round(this.cardX, this.cardY, this.cardW, this.cardH, this.cardR, COLUMN);
        UxRender.round(this.cardX + this.columnW, this.cardY, this.cardW - this.columnW, this.cardH, this.cardR, WHITE);
        UxRender.rect(this.cardX + this.columnW, this.cardY, this.cardR, this.cardH, WHITE);
        this.drawCategories();
        this.drawPreview();
        this.drawGrid();
        super.draw(1.0F);
    }

    private void drawBackground() {
        int w = this.getWidthA();
        int h = this.getHeightA();
        if (Minecraft.getInstance().level == null) {
            RenderUtil.drawImage(-this.mouseX / 2, (int) (this.mouseY / (float) Math.max(1, h) * -114.0F), w * 2, h + 114, Resources.panoramaPNG);
        } else {
            UxRender.rect(0, 0, w, h, 0x4A0B1220);
            // Deeper behind the title, so the HUD's corners (the watermark, effect icons) recede under it.
            RenderUtil.method11431(0, 0, w, this.cardY, 0x990B1220, 0x000B1220);
        }
    }

    private void drawCategories() {
        int rowH = this.m(34, 60);
        int textX = this.cardX + this.m(20, 40);
        int textW = this.columnW - this.m(20, 40) - this.m(10, 16);
        for (int i = 0; i < CATEGORIES.length; i++) {
            int top = this.categoryTop(i);
            boolean selected = i == this.category;
            if (selected) {
                UxRender.rect(this.cardX, top, this.columnW, rowH, ACCENT);
            } else if (this.inside(this.cardX, top, this.columnW, rowH)) {
                UxRender.rect(this.cardX, top, this.columnW, rowH, 0x0A000000);
            }
            RenderUtil.drawString(this.categoryFont, textX, top + (rowH - this.categoryFont.getHeight()) / 2.0F,
                    WardrobeFonts.fit(this.categoryFont, CATEGORIES[i].title, textW), selected ? WHITE : CATEGORY_INK);
        }
        int bottom = this.cardY + this.cardH;
        int count = CosmeticStore.equippedCount();
        int emotes = CosmeticStore.wheel().size();
        RenderUtil.drawString(this.footerFont, textX, bottom - this.m(42, 66),
                count + " equipped" + (emotes > 0 ? " · " + emotes + (emotes == 1 ? " emote" : " emotes") : ""), SUB);
        RenderUtil.drawString(this.footerFont, textX, bottom - this.m(26, 44), "Saved automatically", SUB);
    }

    // ---- preview ----

    private void drawPreview() {
        int x = this.cardX + this.columnW;
        int w = this.previewW;
        int y = this.cardY;
        int h = this.cardH;
        RenderUtil.method11431(x, y, x + w, y + h, PREVIEW_TOP, PREVIEW_BOTTOM);
        String hint = "Drag to turn · scroll to zoom";
        RenderUtil.drawString(this.smallFont, x + (w - this.smallFont.getWidth(hint)) / 2.0F, y + this.m(12, 24), hint, GREY);

        // Animate.
        this.yaw += (this.yawTarget - this.yaw) * 0.25F;
        this.zoom += (this.zoomTarget - this.zoom) * 0.25F;
        float time = (System.nanoTime() - this.openedAt) / 1.0E9F;
        this.view.time = time;
        this.view.wingSpread = 1.0F;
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

        int feetY = this.buttonsY - this.m(40, 84);
        int headroom = y + this.m(34, 64);
        // Room for the open wings (about a block each side) and the pet beside the feet.
        float perBlock = Math.min((feetY - headroom) / 2.9F, w / 2.2F) * this.zoom;
        float feetX = x + w / 2.0F;
        UxRender.round(feetX - perBlock * 0.55F, feetY - perBlock * 0.07F, perBlock * 1.1F, perBlock * 0.14F, perBlock * 0.07F, 0x16000000);
        EntityRenderState state = this.previewState();
        if (state != null) {
            UxRender.clip(x, y, w, h);
            GuiBridge.drawEntityState(feetX, feetY, perBlock, state, 1.8F, new Quaternionf());
            UxRender.unclip();
        }
        this.drawButtons(x, w);
    }

    private void drawButtons(int x, int w) {
        String[] labels = {"Front", "Back", "Play emote"};
        int padX = this.m(10, 16);
        int between = this.m(5, 10);
        int icon = this.m(8, 12);
        int total = 0;
        for (int b = 0; b < 3; b++) {
            this.buttonW[b] = this.smallFont.getWidth(labels[b]) + 2 * padX + (b == 2 ? icon + this.m(4, 6) : 0);
            total += this.buttonW[b];
        }
        total += 2 * between;
        int bx = x + (w - total) / 2;
        for (int b = 0; b < 3; b++) {
            this.buttonX[b] = bx;
            boolean over = this.inside(bx, this.buttonsY, this.buttonW[b], this.buttonH);
            float r = this.buttonH / 2.0F;
            UxRender.round(bx, this.buttonsY, this.buttonW[b], this.buttonH, r, over ? 0xFFF4F7FB : 0xFFFFFFFF);
            UxRender.roundStroke(bx, this.buttonsY, this.buttonW[b], this.buttonH, r, 1.0F, BUTTON_BORDER);
            int tx = bx + padX;
            if (b == 2) {
                UxIcons.PLAY.draw(tx + icon / 2.0F, this.buttonsY + this.buttonH / 2.0F, icon, ACCENT);
                tx += icon + this.m(4, 6);
            }
            RenderUtil.drawString(this.smallFont, tx, this.buttonsY + (this.buttonH - this.smallFont.getHeight()) / 2.0F, labels[b], INK);
            bx += this.buttonW[b] + between;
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
        // Shown without a helmet or an elytra, so the hat and the wings can be seen.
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

    // ---- grid ----

    private void drawGrid() {
        CosmeticCategory current = CATEGORIES[this.category];
        float alpha = this.fade();
        int rise = Math.round((1.0F - alpha) * this.m(6, 10));
        int x = this.gridX + this.pad;
        int textRight = this.searchX - this.m(10, 16);
        RenderUtil.drawString(this.headingFont, x, this.cardY + this.m(14, 30) + rise, WardrobeFonts.fit(this.headingFont, current.title, textRight - x),
                UxRender.alpha(INK, alpha));
        boolean showNotice = !this.notice.isEmpty() && System.currentTimeMillis() - this.noticeAt < 3000L;
        String description = showNotice ? this.notice : current.hint;
        RenderUtil.drawString(this.descriptionFont, x, this.cardY + this.m(46, 84) + rise,
                WardrobeFonts.fit(this.descriptionFont, description, this.gridX + this.gridW - this.pad - x), UxRender.alpha(showNotice ? 0xFFE0492B : GREY, alpha));
        this.drawSearch();

        List<Tile> tiles = this.tiles();
        int max = this.maxScroll(tiles.size());
        this.scrollTarget = MthCompat.clamp(this.scrollTarget, 0.0F, max);
        this.scroll += (this.scrollTarget - this.scroll) * 0.35F;
        if (Math.abs(this.scrollTarget - this.scroll) < 0.5F) {
            this.scroll = this.scrollTarget;
        }
        int viewTop = this.tilesTop - this.m(4, 6);
        int viewBottom = this.footerTop - this.m(6, 10);
        UxRender.clip(this.gridX, viewTop, this.gridW, viewBottom - viewTop);
        for (int i = 0; i < tiles.size(); i++) {
            int ty = this.tileY(i) + rise;
            if (ty + this.tileH < viewTop || ty > viewBottom) {
                continue;
            }
            this.drawTile(tiles.get(i), this.tileX(i), ty, alpha, ty >= viewTop && ty + this.tileH <= viewBottom + this.tileH);
        }
        UxRender.unclip();
        if (tiles.isEmpty()) {
            String none = "Nothing matches \"" + this.search + "\"";
            RenderUtil.drawString(this.descriptionFont, x, this.tilesTop + this.m(6, 10), WardrobeFonts.fit(this.descriptionFont, none, this.gridW - 2 * this.pad), GREY);
        }
        if (max > 0) {
            int trackH = viewBottom - this.tilesTop;
            int content = trackH + max;
            int barH = Math.max(this.m(20, 30), Math.round(trackH * (float) trackH / content));
            int barY = this.tilesTop + Math.round((trackH - barH) * this.scroll / max);
            UxRender.round(this.gridX + this.gridW - this.m(9, 12), barY, 3.0F, barH, 1.5F, 0x2E000000);
        }

        int lineH = this.smallFont.getHeight() + this.m(1, 3);
        int ly = this.footerTop;
        if (this.visibleH > 0) {
            this.drawVisible(x, rise);
        }
        for (String line : WardrobeFonts.wrap(this.smallFont, footerText(), this.gridW - 2 * this.pad)) {
            RenderUtil.drawString(this.smallFont, x, ly, line, GREY);
            ly += lineH;
        }
    }

    // ---- Jello Network ----

    private static boolean networkOn() {
        return NetworkEntry.active() && NetworkClient.get().joined();
    }

    private static String footerText() {
        return networkOn() && NetworkClient.get().choices().showCosmetics() ? NETWORK_FOOTER : FOOTER;
    }

    private static String subtitle() {
        return networkOn() ? "Every cosmetic and emote is free. Saved on this computer, and in your account if cloud sync is on."
                : "Every cosmetic and emote is free and saved on this computer.";
    }

    private int switchW() {
        return this.m(30, 60);
    }

    private int switchH() {
        return this.m(18, 36);
    }

    private int switchX() {
        return this.gridX + this.gridW - this.pad - this.m(12, 24) - this.switchW();
    }

    private int switchY() {
        return this.visibleTop + (this.visibleH - this.switchH()) / 2;
    }

    private void drawVisible(int x, int rise) {
        boolean on = NetworkClient.get().choices().showCosmetics();
        int y = this.visibleTop + rise;
        int width = this.gridW - 2 * this.pad;
        float radius = this.m(8, 14);
        int accent = Ui6Theme.accent();
        UxRender.round(x, y, width, this.visibleH, radius, Ui6Color.lerp(Ui6Theme.card(), accent, 0.1F));
        UxRender.roundStroke(x, y, width, this.visibleH, radius, 1.0F, Ui6Color.lerp(Ui6Theme.card(), accent, 0.26F));

        int square = this.m(28, 56);
        int left = x + this.m(10, 22);
        int squareY = y + (this.visibleH - square) / 2;
        UxRender.round(left, squareY, square, square, this.m(7, 14), Ui6Theme.card());
        int badge = this.m(18, 36);
        int badgeX = left + (square - badge) / 2;
        int badgeY = squareY + (square - badge) / 2;
        UxRender.round(badgeX, badgeY, badge, badge, badge * 0.31F, accent);
        TrueTypeFont letter = WardrobeFonts.medium(this.mf(14, 25));
        RenderUtil.drawString(letter, badgeX + (badge - letter.getWidth("J")) / 2.0F, badgeY + (badge - letter.getHeight()) / 2.0F,
                "J", Ui6Theme.onAccent());

        int textX = left + square + this.m(10, 18);
        int textW = this.switchX() - this.m(8, 18) - textX;
        List<String> lines = WardrobeFonts.wrap(this.smallFont, VISIBLE_TEXT, textW);
        int lineH = this.smallFont.getHeight() + this.m(0, 1);
        TrueTypeFont heading = WardrobeFonts.medium(this.mf(14, 20));
        int textY = y + (this.visibleH - heading.getHeight() - this.m(2, 4) - lines.size() * lineH) / 2;
        RenderUtil.drawString(heading, textX, textY, WardrobeFonts.fit(heading, "Visible to Jello users", textW), INK);
        int lineY = textY + heading.getHeight() + this.m(2, 4);
        for (String line : lines) {
            RenderUtil.drawString(this.smallFont, textX, lineY, line, Ui6Color.lerp(Ui6Theme.card(), Ui6Theme.ink(), 0.77F));
            lineY += lineH;
        }

        float target = on ? 1.0F : 0.0F;
        this.visibleKnob = this.visibleKnob < 0.0F ? target : this.visibleKnob + (target - this.visibleKnob) * 0.3F;
        float h = this.switchH();
        int sy = this.switchY() + rise;
        UxRender.round(this.switchX(), sy, this.switchW(), h, h / 2.0F,
                on ? Ui6Theme.accentPressed() : Ui6Color.lerp(Ui6Theme.card(), Ui6Theme.ink(), 0.48F));
        float knob = h - this.m(4, 6);
        float inset = (h - knob) / 2.0F;
        UxRender.round(this.switchX() + inset + (this.switchW() - knob - 2.0F * inset) * this.visibleKnob, sy + inset, knob, knob,
                knob / 2.0F, Ui6Theme.card());
    }

    private void drawSearch() {
        float r = this.searchH / 2.0F;
        UxRender.round(this.searchX, this.searchY, this.searchW, this.searchH, r, SEARCH);
        float iconSize = this.searchH * 0.42F;
        float iconX = this.searchX + this.m(10, 16) + iconSize / 2.0F;
        UxIcons.SEARCH.draw(iconX, this.searchY + this.searchH / 2.0F, iconSize, GREY);
        float tx = iconX + iconSize / 2.0F + this.m(6, 10);
        float ty = this.searchY + (this.searchH - this.smallFont.getHeight()) / 2.0F;
        float room = this.searchX + this.searchW - this.m(10, 14) - tx;
        if (this.search.isEmpty()) {
            RenderUtil.drawString(this.smallFont, tx, ty, "Search", GREY);
        } else {
            String shown = this.search;
            while (shown.length() > 1 && this.smallFont.getWidth(shown) > room) {
                shown = shown.substring(1);
            }
            RenderUtil.drawString(this.smallFont, tx, ty, shown, INK);
            if ((System.currentTimeMillis() / 500L) % 2L == 0L) {
                float cx = tx + this.smallFont.getWidth(shown) + 1.0F;
                UxRender.rect(cx, ty + 1.0F, 1.0F, this.smallFont.getHeight() - 2.0F, INK);
            }
        }
    }

    private void drawTile(Tile tile, int x, int y, float alpha, boolean hoverable) {
        boolean on = this.on(tile);
        boolean over = hoverable && this.mouseY >= this.tilesTop && this.mouseY < this.footerTop && this.inside(x, y, this.tileW, this.tileH);
        float r = this.m(8, 12);
        UxRender.round(x, y, this.tileW, this.tileH, r, UxRender.alpha(over ? TILE_OVER : TILE, alpha));
        if (on) {
            UxRender.roundStroke(x, y, this.tileW, this.tileH, r, this.mf(1.5F, 2.0F), UxRender.alpha(ACCENT, alpha));
        }
        int labelH = this.tileFont.getHeight() + this.m(10, 18);
        float iconCx = x + this.tileW / 2.0F;
        float iconCy = y + (this.tileH - labelH) / 2.0F + this.m(4, 8);
        float iconSize = Math.min(this.tileW * 0.55F, (this.tileH - labelH) * 0.72F);
        if (tile.cosmetic != null) {
            WardrobeIcons.draw(tile.cosmetic, iconCx, iconCy, iconSize, alpha);
        } else if (tile.emote != null) {
            float time = (System.nanoTime() - this.openedAt) / 1.0E9F;
            float t = over ? (tile.emote.loops() ? time : time % tile.emote.seconds) : tile.emote.seconds > 0.0F ? Math.min(0.9F, tile.emote.seconds * 0.4F) : 0.6F;
            UxRender.circle(iconCx, iconCy, iconSize * 0.5F, UxRender.alpha(UxRender.mix(tile.emote.color, 0xFFFFFFFF, 0.82F), alpha));
            EmoteFigure.draw(tile.emote, t, iconCx, iconCy, iconSize * 0.78F, UxRender.alpha(tile.emote.color, alpha));
        }
        int pad = this.m(8, 14);
        String chip = tile.emote != null ? "On wheel" : "Equipped";
        int chipW = 0;
        if (on) {
            int chipH = this.chipFont.getHeight() + this.m(4, 8);
            chipW = this.chipFont.getWidth(chip) + this.m(10, 16);
            int cx = x + this.tileW - pad - chipW;
            int cy = y + this.m(6, 10);
            UxRender.round(cx, cy, chipW, chipH, chipH / 2.0F, UxRender.alpha(ACCENT, alpha));
            RenderUtil.drawString(this.chipFont, cx + (chipW - this.chipFont.getWidth(chip)) / 2.0F, cy + (chipH - this.chipFont.getHeight()) / 2.0F,
                    chip, UxRender.alpha(0xFFFFFFFF, alpha));
        }
        RenderUtil.drawString(this.tileFont, x + pad, y + this.tileH - this.tileFont.getHeight() - this.m(6, 12),
                WardrobeFonts.fit(this.tileFont, tile.name, this.tileW - 2 * pad), UxRender.alpha(INK, alpha));
    }
}
