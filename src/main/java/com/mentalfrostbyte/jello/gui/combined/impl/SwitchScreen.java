package com.mentalfrostbyte.jello.gui.combined.impl;

import com.mentalfrostbyte.Client;

import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import com.mentalfrostbyte.jello.compat.via.VersionRange;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.base.elements.impl.image.Image;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.system.math.SmoothInterpolator;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import com.mojang.blaze3d.Blaze3D;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;
import org.slf4j.Logger;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * The mode-select screen: No Addons, Jello Legit or Jello, over the portal art, right after the loading splash.
 * <p>Lane b5-splash (direction A): the original layout, cards and hover, with the cards' names and version ranges drawn
 * live ({@link ModeCard}, from {@link VersionRange}), a line under the cards that describes the card under the pointer
 * or keyboard focus, "Remember my choice" ({@link ModeStart}), the keys (arrows, Tab, Enter or Space, 1/2/3, Escape
 * when a mode is already running), and after a pick the splash look with "Starting Jello Legit" while the modules
 * build. Opening it no longer drops the running mode, so Escape goes back; a switch saves the running mode first.
 * Under 600 units tall the description sits closer and Remember and the links share the bottom row.
 */
public class SwitchScreen extends Screen {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static Animation anim = new Animation(1050, 200, Animation.Direction.BACKWARDS);
    public static float field21070;
    public static float field21071;

    private static final ClientMode[] MODES = {ClientMode.NOADDONS, ClientMode.LEGIT, ClientMode.JELLO};
    private static final int CHECKBOX = 3;
    private static final int WHITE = 0xFFFEFEFE;
    private static final int AMBER = 0xFFF5B14A;
    /** Marks the add-on's name in a translated line, so it can be drawn in the medium face wherever it lands. */
    private static final char MARK = '\u0001';

    /**
     * The social row. Each icon opens Jello's own page; one with no Jello page yet stays hidden (user, 2026-12-17:
     * point them at Jello's pages). Jello has none of the three yet.
     */
    private static final Social[] SOCIALS = {
            new Social("youtube", Resources.youtubePNG, 65, null),
            new Social("reddit", Resources.redditPNG, 36, null),
            new Social("guilded", Resources.guildedPNG, 32, null),
    };

    private record Social(String name, Texture icon, int width, @Nullable String url) {
    }

    /** A pick being started: the splash shows while the modules build, then the mode's main menu. */
    private static final class Start {
        final ClientMode mode;
        final long startedAt = SigmaClock.millis();
        boolean queued;
        volatile boolean built;
        long builtAt;
        float builtProgress;
        boolean left;

        Start(ClientMode mode) {
            this.mode = mode;
        }
    }

    private static @Nullable Start start;

    private final ModeCard[] cards = new ModeCard[3];
    private final RememberBox rememberBox;
    private final boolean small;
    private final int cardsBottom;
    private final int lineY;
    /** Keyboard focus: a card (0-2), the checkbox (3), or none (-1). */
    private int focus = -1;
    /** The bottom card Up returns to. */
    private int lastBottom = 1;
    /** Keycaps and the key legend show: the keyboard was used, or the launcher focused a card. */
    private boolean keyboard;
    /** The focus came from the launcher's profile and has not moved. */
    private boolean fromLauncher;
    private boolean remember;
    private VersionRange range;
    private VersionRange.Hint hint;
    private long rangeAt;

    public SwitchScreen() {
        super("Switch");
        this.setListening(false);
        this.small = this.getHeightA() < 600;
        this.refreshRange();

        int bigWidth = 537;
        int smallWidth = 264;
        int bigHeight = 93;
        int smallHeight = 61;
        int x = (this.getWidthA() - bigWidth) / 2;
        int y = (this.getHeightA() - bigHeight) / 2 + 14;
        this.cardsBottom = y + bigHeight + 9 + smallHeight;
        this.lineY = this.cardsBottom + (this.small ? 10 : 22);

        this.cards[0] = new ModeCard(this, "pb", x, y, bigWidth, bigHeight, Resources.noaddonsArtPNG, ClientMode.NOADDONS,
                JelloText.t("mode.noaddons", "No Addons"), 1, this::rangeLabel);
        // Jello Legit (the PvP, HUD and quality-of-life modules servers allow) took Classic's place.
        this.cards[1] = new ModeCard(this, "pb2", x, bigHeight + y + 9, smallWidth, smallHeight, Resources.legitArtPNG, ClientMode.LEGIT,
                JelloText.t("switch.card.legit", "Legit"), 2, this::rangeLabel);
        this.cards[2] = new ModeCard(this, "pb3", x + smallWidth + 9, bigHeight + y + 9, smallWidth, smallHeight, Resources.jelloArtPNG,
                ClientMode.JELLO, JelloText.t("switch.card.jello", "Jello"), 3, this::rangeLabel);
        for (int i = 0; i < this.cards.length; i++) {
            int index = i;
            this.addToList(this.cards[i]);
            this.cards[i].onClick((parent, button) -> this.pick(index));
        }

        // "Remember my choice" starts ticked only while a mode is remembered (off by default).
        this.remember = ModeStart.remembered() != null;
        if (this.small) {
            this.rememberBox = new RememberBox(this, x, this.getHeightA() - 43, 14.0F, false);
        } else {
            this.rememberBox = new RememberBox(this, 0, this.rememberY(), 15.0F, true);
            this.rememberBox.setXA((int) ((this.getWidthA() - this.rememberBox.lineWidth) / 2.0F));
        }
        this.addToList(this.rememberBox);
        this.rememberBox.onClick((parent, button) -> this.remember = !this.remember);

        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            ClientMode preselect = ModeStart.preselect();
            if (preselect != null) {
                this.focus = indexOf(preselect);
                this.lastBottom = this.focus > 0 ? this.focus : 1;
                this.keyboard = this.focus >= 0;
                this.fromLauncher = this.keyboard && preselect == ModeStart.launcherMode();
            }
        }

        this.addSocialRow(x + bigWidth);
    }

    private static int indexOf(ClientMode mode) {
        for (int i = 0; i < MODES.length; i++) {
            if (MODES[i] == mode) {
                return i;
            }
        }
        return -1;
    }

    private void addSocialRow(int cardsRight) {
        List<Social> shown = new ArrayList<>();
        for (Social social : SOCIALS) {
            if (social.url() != null) {
                shown.add(social);
            }
        }
        if (shown.isEmpty()) {
            return;
        }
        int gap = 20;
        int width = -gap;
        for (Social social : shown) {
            width += social.width() + gap;
        }
        int rowX = this.small ? cardsRight - width : (this.getWidthA() - width) / 2;
        int rowY = this.small ? this.getHeightA() - 46 : this.getHeightA() - 70;
        CustomGuiScreen row = new CustomGuiScreen(this, "socialbtns", rowX, rowY, width, 34);
        int at = 0;
        for (Social social : shown) {
            Image icon = new Image(row, social.name(), at, 0, social.width(), 34, social.icon());
            row.addToList(icon);
            String url = social.url();
            icon.onClick((parent, button) -> Blaze3D.openUri(URI.create(url)));
            at += social.width() + gap;
        }
        this.addToList(row);
    }

    // ---- range and lines ---------------------------------------------------------------------------------------

    private void refreshRange() {
        long now = System.nanoTime();
        if (this.range == null || now - this.rangeAt > 1_000_000_000L) {
            this.rangeAt = now;
            // the add-on may still be starting when the screen opens: look again each second
            this.range = VersionRange.current();
            this.hint = VersionRange.currentHint();
        }
    }

    private String rangeLabel() {
        return this.range.label();
    }

    /** A second line can show under the first: keep Remember below it either way, so it never jumps under the pointer. */
    private boolean secondLinePossible() {
        return this.hint != VersionRange.Hint.NONE || ViaCompat.isLoaded();
    }

    private int rememberY() {
        return this.cardsBottom + (this.secondLinePossible() ? 88 : 66);
    }

    private @Nullable ModeCard target() {
        for (ModeCard card : this.cards) {
            if (card.isPointerOver()) {
                return card;
            }
        }
        return this.focus >= 0 && this.focus < this.cards.length ? this.cards[this.focus] : null;
    }

    private static String description(ClientMode mode) {
        return switch (mode) {
            case NOADDONS -> ViaCompat.isLoaded()
                    ? JelloText.t("switch.desc.noaddons.addon", "Plain Minecraft {0}: Jello adds nothing in game. Other versions through the add-on’s own button.",
                    VersionRange.shortName(TargetVersion.NATIVE))
                    : JelloText.t("switch.desc.noaddons", "Plain Minecraft {0}: Jello adds nothing in game.", VersionRange.shortName(TargetVersion.NATIVE));
            case LEGIT -> JelloText.t("switch.desc.legit", "Jello’s PvP, HUD and quality-of-life modules. Each server’s rules turn off what it bans.");
            default -> JelloText.t("switch.desc.jello", "The full Jello client with every module. Use it only where the server allows it.");
        };
    }

    private void drawLines() {
        float centerX = this.getWidthA() / 2.0F;
        float size = this.small ? 13.0F : 16.0F;
        int main = GuiUx.alpha(WHITE, 0.82F);
        int muted = GuiUx.alpha(WHITE, 0.55F);
        ModeCard target = this.target();
        Ui6Font light = HudLook.text();
        Ui6Font medium = HudLook.strong();
        float y = this.lineY;

        if (target != null) {
            String text = description(target.mode);
            GuiUx.draw(c -> c.text(light, text, centerX, y, size, main, Ui6Canvas.Align.CENTER));
        } else if (this.range.multi()) {
            String head = JelloText.t("switch.range", "Every mode joins servers from {0} to {1}", this.range.low(), this.range.high());
            String tail = JelloText.t("switch.range.addon", " · {0} is on", ViaCompat.modName());
            float width = light.width(head, size, HudLook.unit()) + light.width(tail, size, HudLook.unit());
            GuiUx.draw(c -> {
                float w = c.text(light, head, centerX - width / 2.0F, y, size, main);
                c.text(light, tail, centerX - width / 2.0F + w, y, size, muted);
            });
        } else {
            String text = JelloText.t("switch.range.one", "This install joins {0} servers.", this.range.high());
            GuiUx.draw(c -> c.text(light, text, centerX, y, size, main, Ui6Canvas.Align.CENTER));
        }

        float y2 = y + (this.small ? 18.0F : 26.0F);
        float size2 = this.small ? 12.0F : 14.0F;
        if (target != null && target.mode == ClientMode.LEGIT && ViaCompat.isLoaded()) {
            String text = JelloText.t("switch.legit.ban", "Servers that ban {0} get a warning before you join.", ViaCompat.modName());
            GuiUx.draw(c -> c.text(light, text, centerX, y2, size2, AMBER, Ui6Canvas.Align.CENTER));
        } else if (this.hint == VersionRange.Hint.OFF) {
            String text = JelloText.t("switch.addon.off", "To join {0} to {1}, turn on {2} in the Jello Launcher: Mods, then restart.",
                    VersionRange.VIAFABRIC_LOW, VersionRange.VIAFABRIC_HIGH, MARK + "ViaFabric" + MARK);
            drawMarked(text, centerX, y2, size2, GuiUx.alpha(WHITE, 0.62F), light, medium);
        } else if (this.hint == VersionRange.Hint.NATIVE) {
            String text = JelloText.t("switch.addon.native", "{0} is set to {1}. Pick Auto-detect in the server list’s version menu to join the rest.",
                    MARK + ViaCompat.modName() + MARK, VersionRange.shortName(TargetVersion.NATIVE));
            drawMarked(text, centerX, y2, size2, GuiUx.alpha(WHITE, 0.62F), light, medium);
        }
    }

    /** One centred line whose {@link #MARK}ed parts are in the medium face. */
    private static void drawMarked(String text, float centerX, float y, float size, int color, Ui6Font light, Ui6Font medium) {
        String[] parts = text.split(String.valueOf(MARK), -1);
        float width = 0.0F;
        for (int i = 0; i < parts.length; i++) {
            width += (i % 2 == 0 ? light : medium).width(parts[i], size, HudLook.unit());
        }
        float left = centerX - width / 2.0F;
        GuiUx.draw(c -> {
            float x = left;
            for (int i = 0; i < parts.length; i++) {
                x += c.text(i % 2 == 0 ? light : medium, parts[i], x, y, size, color);
            }
        });
    }

    /** The key legend over the links (A3): arrows choose, Enter starts, 1 2 3 pick at once. */
    private void drawLegend() {
        Ui6Font light = HudLook.text();
        float size = 13.0F;
        int text = GuiUx.alpha(WHITE, 0.85F);
        int muted = GuiUx.alpha(WHITE, 0.55F);
        String choose = JelloText.t("switch.keys.choose", "choose");
        String startWord = JelloText.t("switch.keys.start", "start");
        String quick = JelloText.t("switch.keys.quick", "quick pick");
        String enter = JelloText.t("switch.keys.enter", "Enter");
        String from = this.fromLauncher && this.focus >= 0 && this.focus < MODES.length
                ? JelloText.t("switch.keys.launcher", "{0} is picked from your launcher profile", ModeStart.displayName(MODES[this.focus])) : null;
        float unit = HudLook.unit();
        float gap = 4.0F;
        float group = 14.0F;
        float enterWidth = Math.max(18.0F, HudLook.strong().width(enter, 11.0F, unit) + 10.0F);
        float width = 4 * 18.0F + 3 * gap + 6.0F + light.width(choose, size, unit) + group
                + enterWidth + 6.0F + light.width(startWord, size, unit) + group
                + 3 * 18.0F + 2 * gap + 6.0F + light.width(quick, size, unit)
                + (from != null ? group + light.width(from, size, unit) : 0.0F);
        float x = (this.getWidthA() - width) / 2.0F;
        float top = this.getHeightA() - 112.0F;
        for (int direction = 0; direction < 4; direction++) {
            drawArrowCap(x, top, direction);
            x += 18.0F + (direction < 3 ? gap : 6.0F);
        }
        x = this.legendWord(x, top, choose, size, text) + group;
        x += ModeCard.drawKeycap(x, top, enter, false) + 6.0F;
        x = this.legendWord(x, top, startWord, size, text) + group;
        for (int key = 1; key <= 3; key++) {
            x += ModeCard.drawKeycap(x, top, Integer.toString(key), false) + (key < 3 ? gap : 6.0F);
        }
        x = this.legendWord(x, top, quick, size, text);
        if (from != null) {
            this.legendWord(x + group, top, from, size, muted);
        }
    }

    private float legendWord(float x, float top, String word, float size, int color) {
        float[] end = {x};
        GuiUx.draw(c -> end[0] = x + c.text(HudLook.text(), word, x, top + 1.0F, size, color));
        return end[0];
    }

    /** An arrow key's cap: left, right, up, down (0-3). */
    private static void drawArrowCap(float x, float top, int direction) {
        int outline = GuiUx.alpha(WHITE, 0.55F);
        int glyph = GuiUx.alpha(WHITE, 0.85F);
        float cx = x + 9.0F;
        float cy = top + 9.0F;
        GuiUx.draw(c -> {
            c.roundRect(x, top, 18.0F, 18.0F, 4.0F, 0, 1.0F, outline);
            switch (direction) {
                case 0 -> c.triangle(cx - 3.5F, cy, cx + 2.5F, cy - 3.5F, cx + 2.5F, cy + 3.5F, 0.5F, glyph);
                case 1 -> c.triangle(cx + 3.5F, cy, cx - 2.5F, cy - 3.5F, cx - 2.5F, cy + 3.5F, 0.5F, glyph);
                case 2 -> c.triangle(cx, cy - 3.5F, cx - 3.5F, cy + 2.5F, cx + 3.5F, cy + 2.5F, 0.5F, glyph);
                default -> c.triangle(cx, cy + 3.5F, cx - 3.5F, cy - 2.5F, cx + 3.5F, cy - 2.5F, 0.5F, glyph);
            }
        });
    }

    // ---- picking ----------------------------------------------------------------------------------------------

    private void pick(int index) {
        if (start != null || index < 0 || index >= MODES.length) {
            return;
        }
        ClientMode mode = MODES[index];
        ModeStart.remember(mode, this.remember);
        ClientMode running = Client.getInstance().clientMode;
        if (running == mode) {
            Minecraft.getInstance().gui.setScreen(new TitleScreen()); // nothing to rebuild
            return;
        }
        if (running != ClientMode.INDETERMINATE) {
            Client.getInstance().saveClientData(); // the running mode's modules and layout, before they are rebuilt
        }
        LOGGER.info("Mode-select: starting {}{}", mode, this.remember ? " (remembered)" : "");
        start = new Start(mode);
        ModeStart.setStarting(mode, this.remember);
    }

    /** The splash look while the picked mode builds (A4), then its main menu. */
    private void drawStart(Start s) {
        if (!s.queued) {
            s.queued = true;
            // after this frame has shown the splash: building the modules holds the game thread for a moment
            Minecraft.getInstance().schedule(() -> {
                try {
                    Client.getInstance().setupClient(s.mode);
                } catch (RuntimeException e) {
                    LOGGER.error("Mode-select: could not start {}", s.mode, e);
                } finally {
                    s.builtAt = SigmaClock.millis();
                    s.built = true;
                }
            });
        }
        long now = SigmaClock.millis();
        float progress;
        if (!s.built) {
            float t = Math.min(1.0F, (now - s.startedAt) / 800.0F);
            progress = 0.3F + 0.55F * (1.0F - (1.0F - t) * (1.0F - t));
            s.builtProgress = progress;
        } else {
            float t = Math.min(1.0F, (now - s.builtAt) / 220.0F);
            progress = s.builtProgress + (1.0F - s.builtProgress) * t;
            if (t >= 1.0F && !s.left) {
                s.left = true;
                start = null;
                ModeStart.setStarting(null, false);
                Minecraft.getInstance().gui.setScreen(new TitleScreen());
            }
        }
        LoadingScreen.xd(1.0F, progress);
    }

    // ---- input ----------------------------------------------------------------------------------------------

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (start != null) {
            return;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_ESCAPE -> {
                // back to the running mode's menu; before the first pick there is nothing to go back to
                if (Client.getInstance().clientMode != ClientMode.INDETERMINATE) {
                    Minecraft.getInstance().gui.setScreen(new TitleScreen());
                }
                return;
            }
            case GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_KP_1 -> this.pick(0);
            case GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_KP_1 + 1 -> this.pick(1);
            case GLFW.GLFW_KEY_3, GLFW.GLFW_KEY_KP_1 + 2 -> this.pick(2);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                if (this.focus == CHECKBOX) {
                    this.remember = !this.remember;
                } else if (this.focus >= 0) {
                    this.pick(this.focus);
                }
            }
            case GLFW.GLFW_KEY_TAB -> this.moveFocus(shiftDown() ? (this.focus <= 0 ? CHECKBOX : this.focus - 1) : (this.focus + 1) % 4);
            case GLFW.GLFW_KEY_LEFT -> this.moveFocus(switch (this.focus) {
                case -1, 0, 2 -> 1;
                default -> this.focus;
            });
            case GLFW.GLFW_KEY_RIGHT -> this.moveFocus(switch (this.focus) {
                case -1, 0, 1 -> 2;
                default -> this.focus;
            });
            case GLFW.GLFW_KEY_UP -> this.moveFocus(switch (this.focus) {
                case CHECKBOX -> this.lastBottom;
                default -> 0;
            });
            case GLFW.GLFW_KEY_DOWN -> this.moveFocus(switch (this.focus) {
                case -1, 0 -> this.lastBottom;
                default -> CHECKBOX;
            });
            default -> {
            }
        }
    }

    private void moveFocus(int to) {
        if (to != this.focus) {
            this.fromLauncher = false;
        }
        this.focus = to;
        if (to == 1 || to == 2) {
            this.lastBottom = to;
        }
        this.keyboard = true;
    }

    private static boolean shiftDown() {
        try {
            return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    // ---- frame ------------------------------------------------------------------------------------------------

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        float var5 = (float) newHeight - field21070;
        float var6 = (float) newWidth - field21071;
        field21070 += var5 * 0.09F;
        field21071 += var6 * 0.09F;
        super.updatePanelDimensions(newHeight, newWidth);
    }

    @Override
    public void draw(float partialTicks) {
        if (LoadingScreen.back == null) {
            return;
        }
        Start s = start;
        if (s != null) {
            this.drawStart(s);
            return;
        }
        this.refreshRange();
        for (int i = 0; i < this.cards.length; i++) {
            this.cards[i].setFocusRing(this.focus == i);
            this.cards[i].setKeycap(this.keyboard);
        }
        this.rememberBox.keyFocus = this.focus == CHECKBOX;
        if (!this.small) {
            this.rememberBox.setYA(this.rememberY());
        }

        // PORT: the fade from the loading screen starts with the first frame no loading overlay covers. 1.16 drew
        // no screen under Sigma's overlay; 26.3 draws it under vanilla's fading startup overlay, which used up the
        // whole fade before the screen was visible. Held BACKWARDS, the fade stays at its start (the loading look).
        if (Minecraft.getInstance().gui.overlay() == null) {
            anim.changeDirection(Animation.Direction.FORWARDS);
        }
        int var4 = 40;
        float var5 = -field21070 / (float) Minecraft.getInstance().getWindow().getScreenWidth();
        float var6 = -field21071 / (float) Minecraft.getInstance().getWindow().getScreenHeight();
        GuiUx.image(
                (float) var4 * var5,
                (float) var4 * var6,
                (float) (Minecraft.getInstance().getWindow().getScreenWidth() + var4),
                (float) (Minecraft.getInstance().getWindow().getScreenHeight() + var4),
                LoadingScreen.back
        );
        float var7 = SmoothInterpolator.interpolate(anim.calcPercent(), 0.16, 0.71, 0.0, 0.99);
        int var8 = (Minecraft.getInstance().getWindow().getScreenWidth() - 455) / 2;
        int var9 = (int) ((float) ((Minecraft.getInstance().getWindow().getScreenHeight() - 78) / 2 - 14) - 116.0F * var7);
        GuiUx.box(
                0.0F,
                0.0F,
                (float) Minecraft.getInstance().getWindow().getScreenWidth(),
                (float) Minecraft.getInstance().getWindow().getScreenHeight(),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.3F)
        );
        super.draw(partialTicks);
        this.drawLines();
        if (this.keyboard && !this.small) {
            this.drawLegend();
        }
        GuiUx.image(
                0.0F,
                0.0F,
                (float) Minecraft.getInstance().getWindow().getScreenWidth(),
                (float) Minecraft.getInstance().getWindow().getScreenHeight(),
                LoadingScreen.background,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 1.0F - anim.calcPercent())
        );
        GuiUx.box(
                0.0F,
                0.0F,
                (float) Minecraft.getInstance().getWindow().getScreenWidth(),
                (float) Minecraft.getInstance().getWindow().getScreenHeight(),
                RenderUtil2.applyAlpha(0, 0.75F * (1.0F - anim.calcPercent()))
        );
        GuiUx.image((float) var8, (float) var9, 455.0F, 78.0F, LoadingScreen.sigmaLogo);
    }

    /**
     * "Remember my choice": a checkbox (round in Jello 5) and its label; on the big layout a quiet note after it says
     * how to change the mode later. The box and label take the click.
     */
    private final class RememberBox extends Button {
        private final float size;
        private final String label = JelloText.t("switch.remember", "Remember my choice");
        private final @Nullable String note;
        private final float labelWidth;
        final float lineWidth;
        boolean keyFocus;

        RememberBox(CustomGuiScreen parent, int x, int y, float size, boolean withNote) {
            super(parent, "remember", x, y, 1, 20);
            this.size = size;
            this.note = withNote ? JelloText.t("switch.remember.note", "Change it later with Switch on the main menu") : null;
            float unit = HudLook.unit();
            this.labelWidth = HudLook.text().width(this.label, size, unit);
            this.setWidthA((int) Math.ceil(16.0F + 9.0F + this.labelWidth));
            this.lineWidth = this.getWidthA() + (this.note != null ? 10.0F + HudLook.text().width(this.note, 13.0F, unit) : 0.0F);
        }

        @Override
        public void draw(float partialTicks) {
            float x = this.getXA();
            float y = this.getYA();
            float boxY = y + 2.0F;
            boolean round = !GuiUx.six();
            boolean on = SwitchScreen.this.remember;
            int accent = GuiUx.accent();
            int textColor = GuiUx.alpha(WHITE, 0.9F);
            float hover = this.method13298() ? 1.0F : 0.75F;
            GuiUx.draw(c -> {
                float r = round ? 8.0F : 5.0F;
                if (on) {
                    c.roundRect(x, boxY, 16.0F, 16.0F, r, accent);
                    c.polyline(new float[]{x + 4.5F, boxY + 8.5F, x + 7.0F, boxY + 11.0F, x + 11.8F, boxY + 5.5F}, 2.0F, 0.0F, 0.0F, WHITE);
                } else {
                    c.roundRect(x, boxY, 16.0F, 16.0F, r, 0, 1.5F, GuiUx.alpha(WHITE, hover));
                }
                c.text(HudLook.text(), this.label, x + 25.0F, y + 1.0F, this.size, textColor);
                if (this.note != null) {
                    c.text(HudLook.text(), this.note, x + 25.0F + this.labelWidth + 10.0F, y + 3.0F, 13.0F, GuiUx.alpha(WHITE, 0.55F));
                }
                if (this.keyFocus) {
                    float rr = round ? 0.0F : 3.0F;
                    c.roundRect(x - 5.0F, y - 3.0F, 25.0F + this.labelWidth + 10.0F, 26.0F, rr, 0, 2.0F, accent);
                }
            });
        }
    }
}
