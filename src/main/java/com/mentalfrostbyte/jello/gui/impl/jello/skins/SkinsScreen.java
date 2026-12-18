package com.mentalfrostbyte.jello.gui.impl.jello.skins;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.GuiBridge;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinLibrary.Skin;
import com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinLibrary.SkinException;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;
import org.joml.Quaternionf;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.opengl.renderer.SGL;
import org.newdawn.slick.util.BufferedImageUtil;
import org.slf4j.Logger;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.compat.DynamicTextures;

/**
 * Skins (lane C2): a library of skins and a one-click switch, in the Jello Settings style. Over the blurred panorama (in
 * a world: the blurred game) sit a bold title and one white rounded card:
 * <ul>
 *   <li>left, on a soft grey gradient: Classic / Slim arms, the selected skin as a player model that turns when
 *   dragged, and its name;</li>
 *   <li>right: "Library" with Add from file (a PNG picker) and Copy a player's skin (by name), then the skins in five
 *   columns, each a face and a name, the selected one ringed in blue and the one the account wears marked "Worn";
 *   right-click a skin, or its "..." button, to rename or delete it;</li>
 *   <li>a bottom bar that says what Wear does (or how the last action went) and the blue Wear button.</li>
 * </ul>
 * Wear uploads the skin to the signed-in Microsoft account ({@link SkinServices#upload}) and then shows it on the local
 * player. The account's current skin is saved into the library the first time the screen sees it. Opened from the main
 * menu's top row and the Spotlight's "Skins" command.
 * <p>
 * Sizes run from a compact layout at Minecraft's default 854x480 window to the full one at 1920x1080 and up, as Jello
 * Settings does.
 */
public class SkinsScreen extends Screen {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int ACCENT = UxRender.ACCENT;
    private static final int WHITE = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.88F);
    private static final int SUB = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F);
    private static final int BAR_INK = 0xFF3A3A40;
    private static final int ERROR = 0xFFC8423C;
    private static final int PANEL_TOP = 0xFFEEF2F7;
    private static final int PANEL_BOTTOM = 0xFFE2E8F0;
    private static final int TILE = 0xFFF7F8FA;
    private static final int TILE_HOVER = 0xFFEEF0F4;
    private static final int PILL = 0xFFF4F5F7;
    private static final int PILL_HOVER = 0xFFE9EBEF;
    private static final int BAR = 0xFFF4F8FE;
    private static final int FACE_EMPTY = 0xFFDCE0E6;

    private static final int[] LIGHT_SIZES = {12, 14, 18, 20, 24, 25, 28, 36, 40, 50};
    private static final TrueTypeFont[] LIGHT = {ResourceRegistry.JelloLightFont12, ResourceRegistry.JelloLightFont14,
            ResourceRegistry.JelloLightFont18, ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont24, ResourceRegistry.JelloLightFont25,
            ResourceRegistry.JelloLightFont28, ResourceRegistry.JelloLightFont36, ResourceRegistry.JelloLightFont40, ResourceRegistry.JelloLightFont50};
    private static final int[] MEDIUM_SIZES = {20, 25, 40, 50};
    private static final TrueTypeFont[] MEDIUM = {ResourceRegistry.JelloMediumFont20, ResourceRegistry.JelloMediumFont25,
            ResourceRegistry.JelloMediumFont40, ResourceRegistry.JelloMediumFont50};
    private static final float SMALL = 480.0F / 1080.0F;
    private static final int COLUMNS = 5;

    private static String about() {
        return JelloText.t("screens.skins.about", "Wear sets it on your Minecraft account, so every server and player sees it. Your old skin stays in the library.");
    }

    private static String emptyTitle() {
        return JelloText.t("screens.skins.empty.title", "Your library is empty");
    }

    private static String emptySub() {
        return JelloText.t("screens.skins.empty.sub", "Add a PNG from your computer, or copy a player's skin by name.");
    }

    private enum Status { INFO, BUSY, OK, ERROR }

    private static @Nullable SkinsScreen active;
    private static boolean tickInstalled;
    private static int textureSerial;
    /**
     * The last Wear in this game session (account, skin id, arms): Minecraft's profile can take a while to show a new
     * skin, so until it names a library skin this is what is marked "Worn".
     */
    private static @Nullable UUID lastWornAccount;
    private static @Nullable String lastWornId;
    private static boolean lastWornSlim;
    /** What the local player shows after a Wear; kept after the screen closes, replaced by the next Wear. */
    private static @Nullable Identifier wornTexture;

    private final Minecraft mc = Minecraft.getInstance();
    private final boolean inWorld;
    private final AvatarRenderState model = new AvatarRenderState();
    private final Map<String, CompletableFuture<BufferedImage>> images = new HashMap<>();
    private final Map<String, Texture> faces = new HashMap<>();
    private final Map<String, Identifier> bodies = new HashMap<>();
    private final TextField copyField;
    private final TextField renameField;

    private @Nullable Skin selected;
    /** The library skin the account wears, as far as this screen knows, and its arm model. */
    private @Nullable Skin worn;
    private boolean wornSlim;
    private boolean accountRead;
    private Status status = Status.INFO;
    private String message = about();
    private boolean busy;
    private boolean wearing;
    private boolean copying;
    private @Nullable Skin renaming;
    private @Nullable Skin menuSkin;
    private int menuX;
    private int menuY;
    private boolean confirmDelete;
    private float scroll;
    private float scrollTarget;
    private float yaw = -24.0F;
    private float yawTarget = -24.0F;
    private boolean dragging;
    private int dragX;
    private int mouseX;
    private int mouseY;
    private float bgX;
    private float bgY;
    private boolean bgInit = true;
    private boolean closing;

    // Sizes for this window (measure()).
    private float k;
    private TrueTypeFont titleFont;
    private TrueTypeFont subtitleFont;
    private TrueTypeFont headingFont;
    private TrueTypeFont pillFont;
    private TrueTypeFont nameFont;
    private TrueTypeFont tileFont;
    private TrueTypeFont hintFont;
    private TrueTypeFont chipFont;
    private TrueTypeFont barFont;
    private int cardX;
    private int cardY;
    private int cardW;
    private int cardH;
    private int cardR;
    private int titleUp;
    private int escUp;
    private int subtitleUp;
    private int textGap;
    private int columnW;
    private int segTop;
    private int segH;
    private int segPad;
    private int nameUp;
    private int hintUp;
    private int feetUp;
    private int modelTop;
    private int contentX;
    private int contentRight;
    private int padTop;
    private int headerH;
    private int pillH;
    private int pillPad;
    private int pillGap;
    private int gridTop;
    private int gridBottom;
    private int gap;
    private int tileW;
    private int tileH;
    private int tileR;
    private int face;
    private int faceTop;
    private int tileNameUp;
    private int chipH;
    private int chipPad;
    private int chipInset;
    private int ring;
    private int barX;
    private int barY;
    private int barW;
    private int barH;
    private int barR;
    private int barPad;
    private int buttonH;
    private int buttonPad;
    private int menuItemH;
    private int menuPad;
    private int menuR;
    private int dots;

    // Hit areas written while drawing.
    private int segX;
    private int segW;
    private int segMid;
    private int addX1;
    private int addX2;
    private int copyX1;
    private int copyX2;
    private int pillY;
    private int confirmX1;
    private int confirmX2;
    private int cancelX1;
    private int cancelX2;
    private int wearX1;
    private int wearX2;
    private int wearY;
    private int menuW;

    public SkinsScreen() {
        super("Skins");
        this.setListening(false);
        SkinsScreen previous = active;
        if (previous != null && previous != this) {
            previous.dispose();
        }
        active = this;
        if (!tickInstalled) {
            tickInstalled = true;
            ClientTickEvents.END_CLIENT_TICK.register(SkinsScreen::tickActive);
        }
        this.inWorld = this.mc.level != null;
        if (this.inWorld) {
            UxRender.blur();
        }
        this.measure(this.getWidthA(), this.getHeightA());

        this.model.entityType = EntityTypes.PLAYER;
        this.model.boundingBoxWidth = 0.6F;
        this.model.boundingBoxHeight = 1.8F;
        this.model.eyeHeight = 1.62F;
        this.model.bodyRot = 180.0F;
        this.model.showHat = true;
        this.model.showJacket = true;
        this.model.showLeftPants = true;
        this.model.showRightPants = true;
        this.model.showLeftSleeve = true;
        this.model.showRightSleeve = true;
        this.model.showCape = false;

        this.addToList(this.copyField = new TextField(this, "player name", 0, 0, 10, this.pillH, TextField.field20741, "", JelloText.t("screens.skins.playerName", "Player name"), this.pillFont));
        this.copyField.setFont(this.pillFont);
        this.copyField.setRoundedThingy(false);
        this.copyField.setSelfVisible(false);
        this.addToList(this.renameField = new TextField(this, "skin name", 0, 0, 10, 10, TextField.field20741, "", JelloText.t("screens.skins.name", "Name"), this.tileFont));
        this.renameField.setFont(this.tileFont);
        this.renameField.setRoundedThingy(false);
        this.renameField.setSelfVisible(false);

        if (this.mc.getUser().getProfileId().equals(lastWornAccount)) {
            this.worn = SkinLibrary.byId(lastWornId);
            this.wornSlim = lastWornSlim;
        }
        List<Skin> skins = SkinLibrary.skins();
        this.selected = this.worn != null ? this.worn : skins.isEmpty() ? null : skins.get(0);
        this.readAccount();
    }

    // =====================================================================================================
    // Sizes
    // =====================================================================================================

    private int m(int compact, int full) {
        return Math.round(compact + (full - compact) * this.k);
    }

    private TrueTypeFont light(int compact, int full) {
        return nearest(LIGHT_SIZES, LIGHT, compact + (full - compact) * this.k);
    }

    private TrueTypeFont medium(int compact, int full) {
        return nearest(MEDIUM_SIZES, MEDIUM, compact + (full - compact) * this.k);
    }

    private static TrueTypeFont nearest(int[] sizes, TrueTypeFont[] fonts, float size) {
        int best = 0;
        for (int i = 1; i < sizes.length; i++) {
            if (Math.abs(sizes[i] - size) < Math.abs(sizes[best] - size)) {
                best = i;
            }
        }
        return fonts[best];
    }

    /** The card as Jello Settings sizes it, and the library inside it. */
    private void measure(int w, int h) {
        float scale = Math.min(w / 1920.0F, h / 1080.0F);
        this.k = Math.max(0.0F, Math.min(1.0F, (scale - SMALL) / (1.0F - SMALL)));
        this.titleFont = this.medium(25, 50);
        this.subtitleFont = this.light(14, 20);
        this.headingFont = this.light(24, 36);
        this.pillFont = this.light(14, 20);
        this.nameFont = this.light(18, 25);
        this.tileFont = this.light(14, 20);
        this.hintFont = this.light(12, 18);
        this.chipFont = this.light(12, 14);
        this.barFont = this.light(14, 20);

        int top = this.m(78, 150);
        int bottom = this.m(14, 24);
        this.cardW = Math.max(400, Math.min(this.m(806, 1320), w - 2 * this.m(24, 80)));
        this.cardH = Math.max(260, Math.min(this.m(388, 794), h - top - this.m(14, 40)));
        this.cardX = (w - this.cardW) / 2;
        this.cardY = Math.max(top, Math.min((h - this.cardH) / 2 + this.m(30, 71), h - bottom - this.cardH));
        this.cardR = this.m(10, 14);
        this.titleUp = this.m(62, 128);
        this.escUp = this.m(48, 92);
        this.subtitleUp = this.m(28, 56);
        this.textGap = this.m(14, 20);

        this.columnW = Math.min(this.m(240, 410), Math.round(this.cardW * 0.34F));
        this.segTop = this.m(14, 28);
        this.segH = this.m(26, 40);
        this.segPad = this.m(12, 20);
        this.nameUp = this.m(50, 80);
        this.hintUp = this.m(27, 44);
        this.feetUp = this.m(64, 104);
        this.modelTop = this.segTop + this.segH + this.m(12, 24);

        int padX = this.m(22, 40);
        this.contentX = this.cardX + this.columnW + padX;
        this.contentRight = this.cardX + this.cardW - padX;
        this.padTop = this.m(16, 30);
        this.pillH = this.m(28, 42);
        this.pillPad = this.m(12, 18);
        this.pillGap = this.m(6, 10);
        this.headerH = Math.max(this.headingFont.getHeight(), this.pillH);
        this.gridTop = this.cardY + this.padTop + this.headerH + this.m(12, 22);

        this.barH = this.m(54, 80);
        this.barR = this.m(8, 12);
        this.barPad = this.m(12, 18);
        this.barX = this.contentX;
        this.barW = this.contentRight - this.contentX;
        this.barY = this.cardY + this.cardH - this.m(16, 30) - this.barH;
        this.buttonH = this.m(30, 46);
        this.buttonPad = this.m(14, 24);
        this.gridBottom = this.barY - this.m(10, 18);

        this.gap = this.m(8, 14);
        this.tileW = (this.contentRight - this.contentX - (COLUMNS - 1) * this.gap) / COLUMNS;
        this.tileH = Math.round(this.tileW * 0.9F);
        this.tileR = this.m(8, 12);
        this.face = Math.round(this.tileH * 0.4F);
        this.faceTop = Math.round(this.tileH * 0.16F);
        this.tileNameUp = this.m(24, 36);
        this.chipH = this.chipFont.getHeight() + this.m(4, 6);
        this.chipPad = this.m(6, 9);
        this.chipInset = this.m(6, 9);
        this.ring = this.m(2, 3);
        this.menuItemH = this.m(26, 36);
        this.menuPad = this.m(10, 16);
        this.menuR = this.m(6, 9);
        this.dots = this.m(18, 26);
    }

    /** {@code text} cut to {@code width} with "..."; the same string when it fits. */
    private static String fit(TrueTypeFont font, String text, int width) {
        if (GuiUx.width(font, text) <= width) {
            return text;
        }
        int dots = GuiUx.width(font, "...");
        int end = text.length();
        while (end > 0 && GuiUx.width(font, text.substring(0, end)) + dots > width) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + "...";
    }

    /** {@code text} in at most {@code lines} lines of {@code width}, the last cut with "..." if it runs over. */
    private static List<String> wrap(TrueTypeFont font, String text, int width, int lines) {
        List<String> out = new ArrayList<>();
        String rest = text.strip();
        while (!rest.isEmpty() && out.size() < lines) {
            if (out.size() == lines - 1 || GuiUx.width(font, rest) <= width) {
                out.add(fit(font, rest, width));
                break;
            }
            int end = rest.length();
            int space = -1;
            for (int i = 0; i < rest.length(); i++) {
                if (rest.charAt(i) == ' ') {
                    if (GuiUx.width(font, rest.substring(0, i)) > width) {
                        break;
                    }
                    space = i;
                }
            }
            if (space <= 0) {
                out.add(fit(font, rest, width));
                break;
            }
            end = space;
            out.add(rest.substring(0, end));
            rest = rest.substring(end + 1).strip();
        }
        return out;
    }

    // =====================================================================================================
    // Account
    // =====================================================================================================

    /** Reads what the account wears; saves it into the library the first time (an account skin not seen before). */
    private void readAccount() {
        SkinServices.accountSkin().whenCompleteAsync((remote, failure) -> {
            this.accountRead = true;
            if (remote == null || this.closing) {
                return;
            }
            Skin known = SkinLibrary.byHash(remote.hash());
            if (known == null && remote.hash() != null && remote.png().length > 0 && !SkinLibrary.wasImported(remote.hash())) {
                try {
                    SkinLibrary.decode(remote.png());
                    known = SkinLibrary.add(remote.png(), remote.name(), remote.slim(), "account", remote.hash());
                } catch (SkinException | IOException e) {
                    LOGGER.warn("Could not save this account's skin: {}", e.getMessage());
                }
            }
            if (known != null) {
                // The profile names a library skin: that is the one worn (else this session's last Wear stays).
                this.worn = known;
                this.wornSlim = remote.slim();
                if (this.selected == null || SkinLibrary.skins().size() == 1) {
                    this.selected = known;
                }
            } else if (remote.hash() == null && !this.mc.getUser().getProfileId().equals(lastWornAccount)) {
                this.worn = null;
            }
        }, this.mc);
    }

    // =====================================================================================================
    // Actions
    // =====================================================================================================

    private void say(Status status, String message) {
        this.status = status;
        this.message = message;
    }

    private void select(@Nullable Skin skin) {
        if (skin != this.selected) {
            this.selected = skin;
            if (this.status != Status.BUSY) {
                this.say(Status.INFO, about());
            }
        }
    }

    private void addFromFile() {
        if (this.busy || SkinFilePicker.isOpen()) {
            return;
        }
        SkinFilePicker.pick(path -> {
            if (path == null || this.closing) {
                return;
            }
            this.busy = true;
            this.say(Status.BUSY, JelloText.t("screens.skins.adding", "Adding {0}...", path.getFileName()));
            CompletableFuture.supplyAsync(() -> {
                try {
                    if (Files.size(path) > SkinLibrary.MAX_BYTES) {
                        throw new SkinException(JelloText.t("screens.skins.err.tooBig", "That file is too big to be a skin."));
                    }
                    byte[] png = Files.readAllBytes(path);
                    SkinLibrary.decode(png);
                    return png;
                } catch (IOException e) {
                    throw new CompletionException(new SkinException(JelloText.t("screens.skins.err.fileUnread", "That file couldn't be read.")));
                } catch (SkinException e) {
                    throw new CompletionException(e);
                }
            }, Util.ioPool()).whenCompleteAsync((png, failure) -> {
                this.busy = false;
                if (failure != null) {
                    this.say(Status.ERROR, messageOf(failure));
                    return;
                }
                String name = SkinLibrary.nameOf(path);
                this.added(png, name.isEmpty() ? "Skin" : name, SkinLibrary.looksSlim(png), "file", null);
            }, this.mc);
        });
    }

    private void startCopy() {
        if (this.busy) {
            return;
        }
        this.copying = true;
        this.copyField.setText("");
        this.copyField.setSelfVisible(true);
        this.copyField.setFocused(true);
    }

    private void endCopy() {
        this.copying = false;
        this.copyField.setFocused(false);
        this.copyField.setSelfVisible(false);
    }

    private void copyPlayer() {
        String name = this.copyField.getText() == null ? "" : this.copyField.getText().strip();
        if (name.isEmpty() || this.busy) {
            return;
        }
        this.endCopy();
        this.busy = true;
        this.say(Status.BUSY, JelloText.t("screens.skins.lookingUp", "Looking up {0}...", name));
        CompletableFuture.supplyAsync(() -> {
            try {
                return SkinServices.playerSkin(name);
            } catch (SkinException e) {
                throw new CompletionException(e);
            }
        }, Util.nonCriticalIoPool()).whenCompleteAsync((remote, failure) -> {
            this.busy = false;
            if (failure != null) {
                this.say(Status.ERROR, messageOf(failure));
                return;
            }
            Skin known = SkinLibrary.byHash(remote.hash());
            if (known != null) {
                this.select(known);
                this.scrollTo(known);
                this.say(Status.OK, JelloText.t("screens.skins.alreadyIn", "{0}'s skin is already in your library as {1}.", remote.name(), known.name));
                return;
            }
            this.added(remote.png(), remote.name(), remote.slim(), "player", remote.hash());
        }, this.mc);
    }

    private void added(byte[] png, String name, boolean slim, String source, @Nullable String hash) {
        try {
            Skin skin = SkinLibrary.add(png, name, slim, source, hash);
            this.select(skin);
            this.scrollTo(skin);
            this.say(Status.OK, JelloText.t("screens.skins.added", "Added {0}. Wear puts it on your account.", skin.name));
        } catch (IOException e) {
            LOGGER.warn("Could not save a skin", e);
            this.say(Status.ERROR, JelloText.t("screens.skins.err.save", "Couldn't save the skin in your Jello folder."));
        }
    }

    private void startRename(Skin skin) {
        this.closeMenu();
        this.endCopy();
        this.renaming = skin;
        this.scrollTo(skin);
        this.renameField.setText(skin.name);
        this.renameField.setSelfVisible(true);
        this.renameField.setFocused(true);
        this.renameField.method13148();
    }

    private void endRename(boolean keep) {
        Skin skin = this.renaming;
        if (skin == null) {
            return;
        }
        this.renaming = null;
        if (keep && this.renameField.getText() != null) {
            SkinLibrary.rename(skin, this.renameField.getText());
        }
        this.renameField.setFocused(false);
        this.renameField.setSelfVisible(false);
    }

    private void delete(Skin skin) {
        List<Skin> skins = SkinLibrary.skins();
        int index = skins.indexOf(skin);
        SkinLibrary.delete(skin);
        this.forget(skin);
        if (this.worn == skin) {
            this.worn = null;
        }
        if (this.selected == skin) {
            List<Skin> left = SkinLibrary.skins();
            this.selected = left.isEmpty() ? null : left.get(Math.max(0, Math.min(left.size() - 1, index)));
        }
        this.say(Status.INFO, JelloText.t("screens.skins.deleted", "Deleted {0}.", skin.name));
    }

    private void setSlim(boolean slim) {
        if (this.selected != null && !this.busy) {
            SkinLibrary.setSlim(this.selected, slim);
        }
    }

    private boolean isWorn(@Nullable Skin skin) {
        return skin != null && skin == this.worn && skin.slim == this.wornSlim;
    }

    private void wear() {
        Skin skin = this.selected;
        if (skin == null || this.busy || this.isWorn(skin)) {
            return;
        }
        if (!SkinServices.signedIn()) {
            this.say(Status.ERROR, JelloText.t("screens.skins.err.offline", "This account is offline, so its skin can't change. Sign in with Microsoft in the Alt Manager."));
            return;
        }
        this.wearWith(this.mc.getUser().getAccessToken());
    }

    /**
     * Wear with {@code token}: the upload, then the library and the local player. {@code DevShot} calls this with a
     * made-up token against a mock server ({@code -Dsigma.skins.api}); the real button passes the account's.
     */
    public void wearWith(String token) {
        Skin skin = this.selected;
        if (skin == null || this.busy) {
            return;
        }
        byte[] png;
        try {
            png = SkinLibrary.read(skin);
            SkinLibrary.decode(png);
        } catch (IOException | SkinException e) {
            this.say(Status.ERROR, JelloText.t("screens.skins.err.missing", "That skin's file is missing or damaged in sigma5/skins."));
            return;
        }
        boolean slim = skin.slim;
        this.busy = true;
        this.wearing = true;
        this.say(Status.BUSY, JelloText.t("screens.skins.putting", "Putting {0} on your account...", skin.name));
        CompletableFuture.supplyAsync(() -> {
            try {
                return SkinServices.upload(token, png, slim);
            } catch (SkinException e) {
                throw new CompletionException(e);
            }
        }, Util.nonCriticalIoPool()).whenCompleteAsync((uploaded, failure) -> {
            this.busy = false;
            this.wearing = false;
            if (failure != null) {
                this.say(Status.ERROR, messageOf(failure));
                return;
            }
            if (uploaded.hash() != null) {
                SkinLibrary.setHash(skin, uploaded.hash());
            }
            this.worn = skin;
            this.wornSlim = slim;
            lastWornAccount = this.mc.getUser().getProfileId();
            lastWornId = skin.id;
            lastWornSlim = slim;
            BufferedImage image = this.image(skin);
            if (image != null) {
                SkinServices.applyLocally(PlayerSkin.insecure(wornTexture(image), null, null, slim ? PlayerModelType.SLIM : PlayerModelType.WIDE));
            }
            this.say(Status.OK, JelloText.t("screens.skins.worn", "{0} is on your account now. On a server, others see it after you rejoin.", skin.name));
        }, this.mc);
    }

    private static String messageOf(Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        if (cause instanceof SkinException skin) {
            return skin.getMessage();
        }
        LOGGER.warn("Skins: unexpected failure", cause);
        return JelloText.t("screens.skins.err.generic", "Something went wrong. Try again.");
    }

    private void close() {
        if (this.closing) {
            return;
        }
        this.closing = true;
        this.endRename(true);
        if (this.inWorld) {
            UxRender.unblur();
            this.mc.gui.setScreen(null);
        } else {
            this.mc.gui.setScreen(new TitleScreen());
        }
    }

    // =====================================================================================================
    // Textures
    // =====================================================================================================

    /** The decoded skin, once read (any skin is read off the render thread on first use). */
    private @Nullable BufferedImage image(Skin skin) {
        CompletableFuture<BufferedImage> image = this.images.computeIfAbsent(skin.id, id -> CompletableFuture.supplyAsync(() -> {
            try {
                return SkinLibrary.decode(SkinLibrary.read(skin));
            } catch (IOException | SkinException e) {
                throw new CompletionException(e);
            }
        }, Util.ioPool()));
        return image.isDone() && !image.isCompletedExceptionally() ? image.join() : null;
    }

    private @Nullable Texture faceOf(Skin skin) {
        Texture texture = this.faces.get(skin.id);
        if (texture == null) {
            BufferedImage image = this.image(skin);
            if (image != null) {
                try {
                    texture = BufferedImageUtil.getTexture("skin " + skin.id, image, SGL.GL_NEAREST);
                    this.faces.put(skin.id, texture);
                } catch (IOException e) {
                    LOGGER.warn("Could not upload a skin face", e);
                }
            }
        }
        return texture;
    }

    private PlayerSkin bodyOf(@Nullable Skin skin) {
        if (skin != null) {
            Identifier id = this.bodies.get(skin.id);
            if (id == null) {
                BufferedImage image = this.image(skin);
                if (image != null) {
                    id = register("preview_" + textureSerial++, image);
                    this.bodies.put(skin.id, id);
                }
            }
            if (id != null) {
                return PlayerSkin.insecure(new ClientAsset.ResourceTexture(id, id), null, null, skin.slim ? PlayerModelType.SLIM : PlayerModelType.WIDE);
            }
        }
        PlayerSkin fallback = DefaultPlayerSkin.get(this.mc.getUser().getProfileId());
        return skin == null ? fallback : PlayerSkin.insecure(fallback.body(), null, null, skin.slim ? PlayerModelType.SLIM : PlayerModelType.WIDE);
    }

    private static Identifier register(String name, BufferedImage image) {
        NativeImage pixels = new NativeImage(64, 64, true);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                pixels.setPixel(x, y, image.getRGB(x, y));
            }
        }
        Identifier id = Identifier.fromNamespaceAndPath("sigma", "skins/" + name);
        DynamicTextures.register(id, () -> "Jello skin " + name, pixels);
        return id;
    }

    private static ClientAsset.Texture wornTexture(BufferedImage image) {
        Identifier previous = wornTexture;
        Identifier id = register("worn_" + textureSerial++, image);
        wornTexture = id;
        if (previous != null) {
            DynamicTextures.release(previous);
        }
        return new ClientAsset.ResourceTexture(id, id);
    }

    private void forget(Skin skin) {
        this.images.remove(skin.id);
        Texture face = this.faces.remove(skin.id);
        if (face != null) {
            face.release();
        }
        Identifier body = this.bodies.remove(skin.id);
        if (body != null) {
            DynamicTextures.release(body);
        }
    }

    /** Frees this screen's textures once it is no longer shown. */
    private static void tickActive(Minecraft mc) {
        SkinsScreen screen = active;
        if (screen == null) {
            return;
        }
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host == null || host.getRoot() != screen) {
            screen.dispose();
            active = null;
        }
    }

    private void dispose() {
        this.closing = true;
        for (Texture face : this.faces.values()) {
            face.release();
        }
        this.faces.clear();
        for (Identifier body : this.bodies.values()) {
            DynamicTextures.release(body);
        }
        this.bodies.clear();
        this.images.clear();
    }

    // =====================================================================================================
    // Grid
    // =====================================================================================================

    private int rows() {
        return (SkinLibrary.skins().size() + COLUMNS - 1) / COLUMNS;
    }

    private int maxScroll() {
        int height = this.rows() * (this.tileH + this.gap) - this.gap;
        return Math.max(0, height - (this.gridBottom - this.gridTop));
    }

    private int tileX(int index) {
        return this.contentX + index % COLUMNS * (this.tileW + this.gap);
    }

    /** The tile's top on screen at the current scroll. */
    private int tileY(int index) {
        return this.gridTop + index / COLUMNS * (this.tileH + this.gap) - Math.round(this.scroll);
    }

    private int tileAt(int x, int y) {
        if (x < this.contentX || x >= this.contentRight || y < this.gridTop || y >= this.gridBottom) {
            return -1;
        }
        List<Skin> skins = SkinLibrary.skins();
        for (int i = 0; i < skins.size(); i++) {
            int tx = this.tileX(i);
            int ty = this.tileY(i);
            if (x >= tx && x < tx + this.tileW && y >= ty && y < ty + this.tileH) {
                return i;
            }
        }
        return -1;
    }

    private void scrollTo(Skin skin) {
        int index = SkinLibrary.skins().indexOf(skin);
        if (index < 0) {
            return;
        }
        int top = index / COLUMNS * (this.tileH + this.gap);
        int view = this.gridBottom - this.gridTop;
        if (top < this.scrollTarget) {
            this.scrollTarget = top;
        } else if (top + this.tileH > this.scrollTarget + view) {
            this.scrollTarget = top + this.tileH - view;
        }
        this.scrollTarget = Math.max(0, Math.min(this.maxScroll(), this.scrollTarget));
    }

    private boolean overDots(int index, int x, int y) {
        int tx = this.tileX(index) + this.chipInset;
        int ty = this.tileY(index) + this.chipInset;
        return x >= tx && x < tx + this.dots && y >= ty && y < ty + this.dots;
    }

    private void openMenu(Skin skin, int x, int y) {
        this.endRename(true);
        this.endCopy();
        this.menuSkin = skin;
        this.confirmDelete = false;
        this.menuW = Math.max(GuiUx.width(this.pillFont, JelloText.t("screens.skins.menu.rename", "Rename")), GuiUx.width(this.pillFont, JelloText.t("screens.skins.menu.deleteForGood", "Delete for good"))) + 2 * this.menuPad;
        this.menuX = Math.min(x, this.getWidthA() - this.menuW - 4);
        this.menuY = Math.min(y, this.getHeightA() - 2 * this.menuItemH - 12);
    }

    private void closeMenu() {
        this.menuSkin = null;
        this.confirmDelete = false;
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        if (this.dragging) {
            this.yawTarget += (mouseX - this.dragX) * 0.7F;
            this.dragX = mouseX;
        }
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (super.onClick(mouseX, mouseY, mouseButton)) {
            return true;
        }
        if (this.closing) {
            return false;
        }
        // The open menu takes the click, or closes.
        if (this.menuSkin != null) {
            Skin skin = this.menuSkin;
            if (mouseButton == 0 && mouseX >= this.menuX && mouseX < this.menuX + this.menuW && mouseY >= this.menuY
                    && mouseY < this.menuY + 2 * this.menuItemH + 8) {
                int item = (mouseY - this.menuY - 4) / this.menuItemH;
                if (item == 0) {
                    this.startRename(skin);
                } else if (item == 1) {
                    if (this.confirmDelete) {
                        this.closeMenu();
                        this.delete(skin);
                    } else {
                        this.confirmDelete = true;
                    }
                }
                return true;
            }
            this.closeMenu();
            return true;
        }
        if (this.renaming != null) {
            this.endRename(true);
        }

        List<Skin> skins = SkinLibrary.skins();
        int tile = this.tileAt(mouseX, mouseY);
        if (mouseButton == 1) {
            if (tile >= 0) {
                this.select(skins.get(tile));
                this.openMenu(skins.get(tile), mouseX, mouseY);
                return true;
            }
            return false;
        }
        if (mouseButton != 0) {
            return false;
        }
        if (tile >= 0) {
            Skin skin = skins.get(tile);
            if (this.overDots(tile, mouseX, mouseY) && (this.selected == skin || this.hovered(tile))) {
                this.select(skin);
                this.openMenu(skin, this.tileX(tile) + this.chipInset, this.tileY(tile) + this.chipInset + this.dots);
                return true;
            }
            if (skin != this.selected) {
                UxRender.sound("clicksound");
            }
            this.select(skin);
            return true;
        }

        boolean onHeader = mouseY >= this.pillY && mouseY < this.pillY + this.pillH;
        if (this.copying) {
            if (onHeader && mouseX >= this.confirmX1 && mouseX < this.confirmX2) {
                this.copyPlayer();
                return true;
            }
            if (onHeader && mouseX >= this.cancelX1 && mouseX < this.cancelX2) {
                this.endCopy();
                return true;
            }
        } else if (onHeader && mouseX >= this.addX1 && mouseX < this.addX2) {
            UxRender.sound("clicksound");
            this.addFromFile();
            return true;
        } else if (onHeader && mouseX >= this.copyX1 && mouseX < this.copyX2) {
            UxRender.sound("clicksound");
            this.startCopy();
            return true;
        }

        if (mouseY >= this.wearY && mouseY < this.wearY + this.buttonH && mouseX >= this.wearX1 && mouseX < this.wearX2) {
            this.wear();
            return true;
        }

        // Left column: the arms switch, else a drag turns the model.
        if (mouseX >= this.cardX && mouseX < this.cardX + this.columnW && mouseY >= this.cardY && mouseY < this.cardY + this.cardH) {
            int segY = this.cardY + this.segTop;
            if (mouseY >= segY && mouseY < segY + this.segH && mouseX >= this.segX && mouseX < this.segX + this.segW) {
                this.setSlim(mouseX >= this.segMid);
                return true;
            }
            this.dragging = true;
            this.dragX = mouseX;
            return true;
        }
        return false;
    }

    @Override
    public void onClick2(int mouseX, int mouseY, int mouseButton) {
        super.onClick2(mouseX, mouseY, mouseButton);
        this.dragging = false;
    }

    @Override
    public void voidEvent3(float amount) {
        super.voidEvent3(amount);
        if (this.mouseX >= this.contentX && this.mouseX < this.contentRight && this.mouseY >= this.gridTop && this.mouseY < this.gridBottom) {
            this.closeMenu();
            this.endRename(true);
            this.scrollTarget = Math.max(0.0F, Math.min(this.maxScroll(), this.scrollTarget - amount * (this.tileH + this.gap) * 0.5F));
        }
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (this.closing) {
            return;
        }
        boolean enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (this.menuSkin != null) {
                this.closeMenu();
            } else if (this.renaming != null) {
                this.endRename(false);
            } else if (this.copying) {
                this.endCopy();
            } else {
                this.close();
            }
            return;
        }
        if (this.renaming != null) {
            if (enter) {
                this.endRename(true);
            }
            return;
        }
        if (this.copying) {
            if (enter) {
                this.copyPlayer();
            }
            return;
        }
        List<Skin> skins = SkinLibrary.skins();
        if (skins.isEmpty() || this.menuSkin != null) {
            return;
        }
        int index = Math.max(0, skins.indexOf(this.selected));
        int next = switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> index - 1;
            case GLFW.GLFW_KEY_RIGHT -> index + 1;
            case GLFW.GLFW_KEY_UP -> index - COLUMNS;
            case GLFW.GLFW_KEY_DOWN -> index + COLUMNS;
            default -> index;
        };
        if (next != index && next >= 0 && next < skins.size()) {
            this.select(skins.get(next));
            this.scrollTo(skins.get(next));
        }
    }

    private boolean hovered(int index) {
        return this.menuSkin == null && this.tileAt(this.mouseX, this.mouseY) == index;
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public int getFPS() {
        return 60;
    }

    @Override
    public void draw(float partialTicks) {
        if (this.closing) {
            return;
        }
        this.drawBackground();
        String esc = JelloText.t("screens.skins.escClose", "Esc to close");
        int escW = GuiUx.width(this.subtitleFont, esc);
        GuiUx.text(this.titleFont, this.cardX, this.cardY - this.titleUp, fit(this.titleFont, JelloText.t("screens.skins.title", "Skins"), this.cardW - escW - this.textGap), WHITE);
        GuiUx.text(this.subtitleFont, this.cardX + this.m(2, 3), this.cardY - this.subtitleUp,
                fit(this.subtitleFont, JelloText.t("screens.skins.subtitle", "Keep a library of skins and switch with one click."), this.cardW - escW - this.textGap), UxRender.alpha(WHITE, 0.9F));
        GuiUx.text(this.subtitleFont, this.cardX + this.cardW - escW, this.cardY - this.escUp, esc, UxRender.alpha(WHITE, 0.8F));

        UxRender.shadow(this.cardX, this.cardY, this.cardW, this.cardH, this.cardR, this.m(18, 30), this.m(5, 8), 0.16F);
        UxRender.round(this.cardX, this.cardY, this.cardW, this.cardH, this.cardR, WHITE);
        this.drawColumn();
        this.drawLibrary();
        this.drawBar();
        super.draw(partialTicks);
        this.drawMenu();
    }

    /** Left: the gradient, the arms switch, the turning model and the skin's name. */
    private void drawColumn() {
        int x = this.cardX;
        int y = this.cardY;
        int h = this.cardH;
        int r = this.cardR;
        UxRender.round(x, y, this.columnW + r, 2 * r, r, PANEL_TOP);
        int step = 3;
        for (int sy = y + r; sy < y + h - r; sy += step) {
            float t = (float) (sy - y) / (float) h;
            UxRender.rect(x, sy, this.columnW, Math.min(step, y + h - r - sy), UxRender.mix(PANEL_TOP, PANEL_BOTTOM, t));
        }
        UxRender.round(x, y + h - 2 * r, this.columnW + r, 2 * r, r, PANEL_BOTTOM);
        UxRender.rect(x + this.columnW, y, r, h, WHITE);

        Skin skin = this.selected;
        boolean slim = skin != null ? skin.slim : DefaultPlayerSkin.get(this.mc.getUser().getProfileId()).model() == PlayerModelType.SLIM;

        // Classic arms / Slim arms.
        String classic = JelloText.t("screens.skins.arms.classic", "Classic arms");
        String slimText = JelloText.t("screens.skins.arms.slim", "Slim arms");
        int half = Math.max(GuiUx.width(this.pillFont, classic), GuiUx.width(this.pillFont, slimText)) + 2 * this.segPad;
        this.segW = Math.min(2 * half + 6, this.columnW - 2 * this.m(12, 20));
        half = (this.segW - 6) / 2;
        this.segX = x + (this.columnW - this.segW) / 2;
        this.segMid = this.segX + 3 + half;
        int segY = y + this.segTop;
        UxRender.round(this.segX, segY, this.segW, this.segH, this.segH / 2.0F, WHITE);
        int inner = this.segH - 6;
        int onX = slim ? this.segMid : this.segX + 3;
        UxRender.round(onX, segY + 3, half, inner, inner / 2.0F, skin == null ? UxRender.alpha(ACCENT, 0.45F) : ACCENT);
        int textY = segY + (this.segH - this.pillFont.getHeight()) / 2;
        String left = fit(this.pillFont, classic, half - 8);
        String right = fit(this.pillFont, slimText, half - 8);
        GuiUx.text(this.pillFont, this.segX + 3 + (half - GuiUx.width(this.pillFont, left)) / 2.0F, textY, left, slim ? INK : WHITE);
        GuiUx.text(this.pillFont, this.segMid + (half - GuiUx.width(this.pillFont, right)) / 2.0F, textY, right, slim ? WHITE : INK);

        // The model, feet on a soft shadow.
        this.yaw += (this.yawTarget - this.yaw) * 0.45F;
        int feetY = y + h - this.feetUp;
        int top = y + this.modelTop;
        float scale = Math.min((feetY - top) / 2.05F, this.columnW * 0.62F);
        float cx = x + this.columnW / 2.0F;
        float shadowW = scale * 0.55F;
        float shadowH = Math.max(3.0F, scale * 0.07F);
        float[] ellipse = new float[48];
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2 * i / 24;
            ellipse[2 * i] = cx + (float) Math.cos(a) * shadowW;
            ellipse[2 * i + 1] = feetY + (float) Math.sin(a) * shadowH;
        }
        UxRender.convex(ellipse, 0x1F000000);
        this.model.skin = this.bodyOf(skin);
        this.model.ageInTicks = (float) (SigmaClock.millis() % 600_000L) / 50.0F;
        this.model.walkAnimationPos = 0.0F;
        this.model.walkAnimationSpeed = 0.0F;
        GuiBridge.drawEntityState(cx, feetY, scale, this.model, this.model.boundingBoxHeight,
                new Quaternionf().rotateX((float) Math.toRadians(-4.0)).rotateY((float) Math.toRadians(this.yaw)));

        int textW = this.columnW - 2 * this.m(12, 20);
        String name = skin != null ? skin.name : JelloText.t("screens.skins.defaultSkin", "Default skin");
        String shown = fit(this.nameFont, name, textW);
        GuiUx.text(this.nameFont, cx - GuiUx.width(this.nameFont, shown) / 2.0F, y + h - this.nameUp, shown, INK);
        String hint = fit(this.hintFont, JelloText.t("screens.skins.dragHint", "Drag to turn"), textW);
        GuiUx.text(this.hintFont, cx - GuiUx.width(this.hintFont, hint) / 2.0F, y + h - this.hintUp, hint, SUB);
    }

    /** Right: "Library", its two actions and the grid of skins. */
    private void drawLibrary() {
        int headTop = this.cardY + this.padTop;
        this.pillY = headTop + (this.headerH - this.pillH) / 2;
        int textY = this.pillY + (this.pillH - this.pillFont.getHeight()) / 2;
        int width = this.contentRight - this.contentX;
        int pillsLeft;
        if (this.copying) {
            String copy = JelloText.t("screens.skins.copy", "Copy");
            String cancel = JelloText.t("screens.common.cancel", "Cancel");
            int copyW = GuiUx.width(this.pillFont, copy) + 2 * this.pillPad;
            int cancelW = GuiUx.width(this.pillFont, cancel) + this.pillPad;
            int fieldW = Math.min(this.m(150, 240), width - copyW - cancelW - 2 * this.pillGap - GuiUx.width(this.headingFont, JelloText.t("screens.skins.library", "Library")) - this.textGap);
            this.cancelX2 = this.contentRight;
            this.cancelX1 = this.cancelX2 - cancelW;
            this.confirmX2 = this.cancelX1 - this.pillGap;
            this.confirmX1 = this.confirmX2 - copyW;
            int fieldX = this.confirmX1 - this.pillGap - fieldW;
            pillsLeft = fieldX;
            UxRender.round(fieldX, this.pillY, fieldW, this.pillH, this.pillH / 2.0F, PILL);
            UxRender.roundStroke(fieldX, this.pillY, fieldW, this.pillH, this.pillH / 2.0F, 1.0F, UxRender.alpha(ACCENT, 0.7F));
            this.copyField.setXA(fieldX + this.pillPad - 4);
            this.copyField.setYA(this.pillY);
            this.copyField.setWidthA(fieldW - 2 * this.pillPad + 8);
            this.copyField.setHeightA(this.pillH);
            boolean ready = this.copyField.getText() != null && !this.copyField.getText().isBlank();
            UxRender.round(this.confirmX1, this.pillY, copyW, this.pillH, this.pillH / 2.0F, ready ? ACCENT : UxRender.alpha(ACCENT, 0.45F));
            GuiUx.text(this.pillFont, this.confirmX1 + this.pillPad, textY, copy, WHITE);
            boolean overCancel = this.over(this.cancelX1, this.pillY, cancelW, this.pillH);
            GuiUx.text(this.pillFont, this.cancelX1 + this.pillPad / 2.0F, textY, cancel, overCancel ? INK : SUB);
        } else {
            String add = JelloText.t("screens.skins.addFromFile", "Add from file");
            String copy = JelloText.t("screens.skins.copyPlayer", "Copy a player's skin");
            int addW = GuiUx.width(this.pillFont, add) + 2 * this.pillPad;
            int copyW = GuiUx.width(this.pillFont, copy) + 2 * this.pillPad;
            this.copyX2 = this.contentRight;
            this.copyX1 = this.copyX2 - copyW;
            this.addX2 = this.copyX1 - this.pillGap;
            this.addX1 = this.addX2 - addW;
            pillsLeft = this.addX1;
            boolean enabled = !this.busy;
            this.pill(this.addX1, addW, add, textY, enabled && !SkinFilePicker.isOpen());
            this.pill(this.copyX1, copyW, copy, textY, enabled);
        }
        int headingY = headTop + (this.headerH - this.headingFont.getHeight()) / 2;
        GuiUx.text(this.headingFont, this.contentX, headingY, fit(this.headingFont, JelloText.t("screens.skins.library", "Library"), pillsLeft - this.contentX - this.textGap), INK);

        List<Skin> skins = SkinLibrary.skins();
        int max = this.maxScroll();
        this.scrollTarget = Math.max(0.0F, Math.min(max, this.scrollTarget));
        this.scroll += (this.scrollTarget - this.scroll) * 0.35F;
        if (Math.abs(this.scrollTarget - this.scroll) < 0.5F) {
            this.scroll = this.scrollTarget;
        }
        if (skins.isEmpty()) {
            int mid = (this.gridTop + this.gridBottom) / 2;
            String title = fit(this.nameFont, emptyTitle(), width);
            String sub = fit(this.tileFont, this.accountRead || !SkinServices.signedIn() ? emptySub() : JelloText.t("screens.skins.reading", "Reading your account's skin..."), width);
            GuiUx.text(this.nameFont, this.contentX + (width - GuiUx.width(this.nameFont, title)) / 2.0F, mid - this.nameFont.getHeight(), title, INK);
            GuiUx.text(this.tileFont, this.contentX + (width - GuiUx.width(this.tileFont, sub)) / 2.0F, mid + this.m(4, 8), sub, SUB);
            return;
        }

        boolean clipped = max > 0;
        if (clipped) {
            UxRender.clip(this.contentX - this.ring - 1, this.gridTop - this.ring - 1, width + 2 * this.ring + 2, this.gridBottom - this.gridTop + 2 * this.ring + 2);
        }
        for (int i = 0; i < skins.size(); i++) {
            int ty = this.tileY(i);
            if (ty + this.tileH < this.gridTop - this.ring || ty > this.gridBottom + this.ring) {
                continue;
            }
            this.drawTile(skins.get(i), i, this.tileX(i), ty);
        }
        if (clipped) {
            UxRender.unclip();
            float view = this.gridBottom - this.gridTop;
            float total = view + max;
            float barH = Math.max(this.m(20, 30), view * view / total);
            float barY = this.gridTop + (view - barH) * (this.scroll / max);
            UxRender.round(this.cardX + this.cardW - this.m(9, 12), barY, 3, barH, 1.5F, 0x2E000000);
        }
    }

    private void pill(int x, int w, String text, int textY, boolean enabled) {
        boolean over = enabled && this.menuSkin == null && this.over(x, this.pillY, w, this.pillH);
        UxRender.round(x, this.pillY, w, this.pillH, this.pillH / 2.0F, over ? PILL_HOVER : PILL);
        GuiUx.text(this.pillFont, x + this.pillPad, textY, text, enabled ? INK : SUB);
    }

    private boolean over(int x, int y, int w, int h) {
        return this.mouseX >= x && this.mouseX < x + w && this.mouseY >= y && this.mouseY < y + h;
    }

    private void drawTile(Skin skin, int index, int x, int y) {
        boolean selected = skin == this.selected;
        boolean hover = this.hovered(index);
        UxRender.round(x, y, this.tileW, this.tileH, this.tileR, hover && !selected ? TILE_HOVER : TILE);
        if (selected) {
            UxRender.roundStroke(x - 1, y - 1, this.tileW + 2, this.tileH + 2, this.tileR + 1, this.ring, ACCENT);
        }

        int fx = x + (this.tileW - this.face) / 2;
        int fy = y + this.faceTop;
        Texture face = this.faceOf(skin);
        if (face != null) {
            // 5.1 smoothed these faces; Jello 6 keeps the pixels sharp
            boolean smooth = !GuiUx.six();
            GuiUx.pixels(fx, fy, this.face, this.face, face, 8, 8, 8, 8, smooth, 0xFFFFFFFF);
            GuiUx.pixels(fx, fy, this.face, this.face, face, 40, 8, 8, 8, smooth, 0xFFFFFFFF);
        } else {
            UxRender.round(fx, fy, this.face, this.face, 3, FACE_EMPTY);
        }

        if (skin != this.renaming) {
            String name = fit(this.tileFont, skin.name, this.tileW - 2 * this.m(6, 10));
            GuiUx.text(this.tileFont, x + (this.tileW - GuiUx.width(this.tileFont, name)) / 2.0F, y + this.tileH - this.tileNameUp, name, INK);
        } else {
            int fieldW = this.tileW - 2 * this.m(4, 6);
            int fieldH = this.tileFont.getHeight() + this.m(8, 10);
            int fieldX = x + (this.tileW - fieldW) / 2;
            int fieldY = y + this.tileH - this.tileNameUp - (fieldH - this.tileFont.getHeight()) / 2;
            UxRender.round(fieldX, fieldY, fieldW, fieldH, this.m(5, 7), WHITE);
            UxRender.roundStroke(fieldX, fieldY, fieldW, fieldH, this.m(5, 7), 1.0F, ACCENT);
            this.renameField.setXA(fieldX + 2);
            this.renameField.setYA(fieldY);
            this.renameField.setWidthA(fieldW - 4);
            this.renameField.setHeightA(fieldH);
        }

        if (this.isWorn(skin) || skin == this.worn) {
            String worn = JelloText.t("screens.skins.wornChip", "Worn");
            int chipW = GuiUx.width(this.chipFont, worn) + 2 * this.chipPad;
            int cx = x + this.tileW - this.chipInset - chipW;
            int cy = y + this.chipInset;
            UxRender.round(cx, cy, chipW, this.chipH, this.chipH / 2.0F, this.isWorn(skin) ? ACCENT : UxRender.alpha(ACCENT, 0.5F));
            GuiUx.text(this.chipFont, cx + this.chipPad, cy + (this.chipH - this.chipFont.getHeight()) / 2.0F, worn, WHITE);
        }

        // The "..." button for the menu, on the selected or hovered tile.
        if ((selected || hover) && skin != this.renaming) {
            int dx = x + this.chipInset;
            int dy = y + this.chipInset;
            boolean overDots = this.overDots(index, this.mouseX, this.mouseY);
            if (overDots || this.menuSkin == skin) {
                UxRender.round(dx, dy, this.dots, this.dots, this.dots / 2.0F, 0x14000000);
            }
            float r = Math.max(1.2F, this.dots / 14.0F);
            for (int i = -1; i <= 1; i++) {
                UxRender.circle(dx + this.dots / 2.0F + i * r * 3.2F, dy + this.dots / 2.0F, r, SUB);
            }
        }
    }

    /** The bottom bar: what Wear does or how the last action went, and the Wear button. */
    private void drawBar() {
        UxRender.round(this.barX, this.barY, this.barW, this.barH, this.barR, BAR);
        Skin skin = this.selected;
        boolean worn = this.isWorn(skin);
        String label;
        if (this.wearing) {
            label = JelloText.t("screens.skins.wearing", "Wearing...");
        } else if (skin == null) {
            label = JelloText.t("screens.skins.wear", "Wear");
        } else if (worn) {
            label = JelloText.t("screens.skins.wornChip", "Worn");
        } else {
            label = JelloText.t("screens.skins.wearName", "Wear {0}", skin.name);
        }
        int maxButton = this.barW / 2;
        String shown = fit(this.barFont, label, maxButton - 2 * this.buttonPad);
        int buttonW = GuiUx.width(this.barFont, shown) + 2 * this.buttonPad;
        this.wearX2 = this.barX + this.barW - this.barPad;
        this.wearX1 = this.wearX2 - buttonW;
        this.wearY = this.barY + (this.barH - this.buttonH) / 2;
        boolean enabled = skin != null && !this.busy && !worn;
        boolean over = enabled && this.menuSkin == null && this.over(this.wearX1, this.wearY, buttonW, this.buttonH);
        int color = !enabled ? UxRender.alpha(ACCENT, 0.45F) : over ? UxRender.mix(ACCENT, 0xFF000000, 0.08F) : ACCENT;
        UxRender.round(this.wearX1, this.wearY, buttonW, this.buttonH, this.buttonH / 2.0F, color);
        GuiUx.text(this.barFont, this.wearX1 + this.buttonPad, this.wearY + (this.buttonH - this.barFont.getHeight()) / 2.0F, shown, WHITE);

        int textW = this.wearX1 - this.barX - 2 * this.barPad;
        int lineH = this.barFont.getHeight() + this.m(1, 3);
        int maxLines = Math.max(1, Math.min(2, (this.barH - 8) / lineH));
        List<String> lines = wrap(this.barFont, this.message, textW, maxLines);
        int textY = this.barY + (this.barH - lines.size() * lineH) / 2 + 1;
        int ink = switch (this.status) {
            case ERROR -> ERROR;
            case BUSY -> SUB;
            default -> BAR_INK;
        };
        for (String line : lines) {
            GuiUx.text(this.barFont, this.barX + this.barPad, textY, line, ink);
            textY += lineH;
        }
    }

    private void drawMenu() {
        Skin skin = this.menuSkin;
        if (skin == null) {
            return;
        }
        int h = 2 * this.menuItemH + 8;
        UxRender.shadow(this.menuX, this.menuY, this.menuW, h, this.menuR, this.m(10, 16), this.m(3, 5), 0.18F);
        UxRender.round(this.menuX, this.menuY, this.menuW, h, this.menuR, WHITE);
        String[] items = {JelloText.t("screens.skins.menu.rename", "Rename"), this.confirmDelete ? JelloText.t("screens.skins.menu.deleteForGood", "Delete for good") : JelloText.t("screens.skins.menu.delete", "Delete")};
        for (int i = 0; i < items.length; i++) {
            int iy = this.menuY + 4 + i * this.menuItemH;
            if (this.over(this.menuX, iy, this.menuW, this.menuItemH)) {
                UxRender.rect(this.menuX + 4, iy, this.menuW - 8, this.menuItemH, 0x0C000000);
            }
            int ink = i == 1 ? ERROR : INK;
            GuiUx.text(this.pillFont, this.menuX + this.menuPad, iy + (this.menuItemH - this.pillFont.getHeight()) / 2.0F, items[i], ink);
        }
    }

    /** Out of a world: the blurred panorama, as behind Jello Settings. In a world: the blurred game, a little darker. */
    private void drawBackground() {
        int w = this.getWidthA();
        int h = this.getHeightA();
        if (this.inWorld) {
            UxRender.rect(0, 0, w, h, 0x59000000);
            return;
        }
        float targetY = (float) this.mouseY / (float) Math.max(1, h) * -114.0F;
        float targetX = -this.mouseX;
        if (this.bgInit) {
            this.bgInit = false;
            this.bgX = targetX;
            this.bgY = targetY;
        }
        this.bgX += (targetX - this.bgX) * 0.5F;
        this.bgY += (targetY - this.bgY) * 0.5F;
        GuiUx.image((int) this.bgX, (int) this.bgY, w * 2, h + 114, Resources.panoramaPNG);
    }

    // =====================================================================================================
    // Development screenshots
    // =====================================================================================================

    /** {@code DevShot}: selects the skin at {@code index}. */
    public void devSelect(int index) {
        List<Skin> skins = SkinLibrary.skins();
        if (index >= 0 && index < skins.size()) {
            this.select(skins.get(index));
        }
    }

    /** {@code DevShot}: the Wear button, as clicked (refused for an offline account). */
    public void devWear() {
        this.wear();
    }

    /** {@code DevShot}: opens the menu of the selected skin, as a right-click on it. */
    public void devMenu() {
        int index = SkinLibrary.skins().indexOf(this.selected);
        if (index >= 0) {
            this.openMenu(this.selected, this.tileX(index) + this.tileW / 2, this.tileY(index) + this.tileH / 2);
        }
    }

    /** {@code DevShot}: the copy prompt with {@code name} typed, and with {@code run} its Copy pressed. */
    public void devCopy(String name, boolean run) {
        this.startCopy();
        this.copyField.setText(name);
        if (run) {
            this.copyPlayer();
        }
    }

    /** {@code DevShot}: Add from file's dialog (the system's own window, outside the game's framebuffer). */
    public void devPick() {
        this.addFromFile();
    }

    /** {@code DevShot}: the arms switch. */
    public void devSlim(boolean slim) {
        this.setSlim(slim);
    }

    /** {@code DevShot}: turns the model. */
    public void devYaw(float yaw) {
        this.yaw = yaw;
        this.yawTarget = yaw;
    }

    /** Where the file picker would add from; for {@code DevShot}'s add-from-file run. */
    public void devAdd(Path file) {
        try {
            byte[] png = Files.readAllBytes(file);
            SkinLibrary.decode(png);
            this.added(png, SkinLibrary.nameOf(file), SkinLibrary.looksSlim(png), "file", null);
        } catch (IOException e) {
            this.say(Status.ERROR, JelloText.t("screens.skins.err.fileUnread", "That file couldn't be read."));
        } catch (SkinException e) {
            this.say(Status.ERROR, e.getMessage());
        }
    }
}
