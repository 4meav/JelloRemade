package com.mentalfrostbyte.jello.gui.impl.jello.mainmenu;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.changelog.Changelog;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.impl.FloatingBubble;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.combined.impl.LoadingScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Alert;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.system.math.MathHelper;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import org.newdawn.slick.opengl.Texture;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import net.minecraft.client.Minecraft;
import org.apache.commons.lang3.ArrayUtils;
import com.mentalfrostbyte.compat.gl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Locale.Category;
import java.util.Random;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

public class MainMenuScreen extends Screen {
    public static long currentTime = 0L;
    private int field20966 = 0;
    private int field20967 = 0;
    private boolean field20968 = true;
    public JelloMainMenu mainMenuScreen;
    public Animation field20972 = new Animation(200, 200, Animation.Direction.BACKWARDS);
    public Animation animation = new Animation(200, 200, Animation.Direction.BACKWARDS);
    private final Animation field20974 = new Animation(325, 325);
    private final Animation field20975 = new Animation(800, 800);
    private static Texture background;
    public List<FloatingBubble> bubbles = new ArrayList<>();

    private static String[] goodbyeTitles() {
        return new String[]{
            JelloText.t("screens.mainmenu.bye.title1", "Goodbye."),
            JelloText.t("screens.mainmenu.bye.title2", "See you soon."),
            JelloText.t("screens.mainmenu.bye.title3", "Bye!"),
            JelloText.t("screens.mainmenu.bye.title4", "Au revoir"),
            JelloText.t("screens.mainmenu.bye.title5", "See you!"),
            JelloText.t("screens.mainmenu.bye.title6", "Ciao!"),
            JelloText.t("screens.mainmenu.bye.title7", "Adios"),
            JelloText.t("screens.mainmenu.bye.title8", "Farewell"),
            JelloText.t("screens.mainmenu.bye.title9", "See you later!"),
            JelloText.t("screens.mainmenu.bye.title10", "Have a good day!"),
            JelloText.t("screens.mainmenu.bye.title11", "See you arround."),
            JelloText.t("screens.mainmenu.bye.title12", "See you tomorrow!"),
            JelloText.t("screens.mainmenu.bye.title13", "Goodbye, friend."),
            JelloText.t("screens.mainmenu.bye.title14", "Logging out."),
            JelloText.t("screens.mainmenu.bye.title15", "Signing off!"),
            JelloText.t("screens.mainmenu.bye.title16", "Shutting down."),
            JelloText.t("screens.mainmenu.bye.title17", "Was good to see you!")
        };
    }

    private static String[] goodbyeMessages() {
        return new String[]{
            JelloText.t("screens.mainmenu.bye.msg1", "The two hardest things to say in life are hello for the first time and goodbye for the last."),
            JelloText.t("screens.mainmenu.bye.msg2", "Don’t cry because it’s over, smile because it happened."),
            JelloText.t("screens.mainmenu.bye.msg3", "It’s time to say goodbye, but I think goodbyes are sad and I’d much rather say hello. Hello to a new adventure."),
            JelloText.t("screens.mainmenu.bye.msg4", "We’ll meet again, Don’t know where, don’t know when, But I know we’ll meet again, some sunny day."),
            JelloText.t("screens.mainmenu.bye.msg5", "This is not a goodbye but a 'see you soon'."),
            JelloText.t("screens.mainmenu.bye.msg6", "You are my hardest goodbye."),
            JelloText.t("screens.mainmenu.bye.msg7", "Goodbyes are not forever, are not the end; it simply means I’ll miss you until we meet again."),
            JelloText.t("screens.mainmenu.bye.msg8", "Good friends never say goodbye. They simply say \"See you soon\"."),
            JelloText.t("screens.mainmenu.bye.msg9", "Every goodbye always makes the next hello closer."),
            JelloText.t("screens.mainmenu.bye.msg10", "Where's the good in goodbye?"),
            JelloText.t("screens.mainmenu.bye.msg11", "And I'm sorry, so sorry. But, I have to say goodbye.")
        };
    }

    /** Picked once per run; the words are looked up when drawn, so they follow the language. */
    private static final int TITLE_INDEX = new Random().nextInt(17);
    private static final int MESSAGE_INDEX;
    /** French easter-egg quotes, added to the pool when the display language is French. */
    private static final String[] FRENCH_MESSAGES = {"Mon salut jamais dans la fuite, avant d'm'éteindre, faut m'débrancher", "Prêt à partir pour mon honneur"};
    private static final boolean FRENCH;

    public static float field20982;
    public Alert alert;

    public MainMenuScreen() {
        super("Main Screen");
        this.setListening(false);
        currentTime = nanos();
        if (background == null) {
            background = Resources.createScaledAndProcessedTexture2("com/mentalfrostbyte/gui/resources/background/panorama5.png", 0.075F, 8);
        }

        this.field20974.changeDirection(Animation.Direction.BACKWARDS);
        this.field20975.changeDirection(Animation.Direction.BACKWARDS);
        int var3 = Minecraft.getInstance().getWindow().getScreenWidth() * Minecraft.getInstance().getWindow().getScreenHeight() / 14000;
        Random var4 = new Random();

        for (int var5 = 0; var5 < var3; var5++) {
            int var6 = var4.nextInt(Minecraft.getInstance().getWindow().getScreenWidth());
            int var7 = var4.nextInt(Minecraft.getInstance().getWindow().getScreenHeight());
            int var8 = 7 + var4.nextInt(5);
            int var9 = (1 + var4.nextInt(4)) * (!var4.nextBoolean() ? 1 : -1);
            int var10 = 1 + var4.nextInt(2);
            this.bubbles.add(new FloatingBubble(this, Integer.toString(var5), var6, var7, var8, var9, var10));
        }

        this.addToList(this.mainMenuScreen = new JelloMainMenu(this, "main", 0, 0, this.widthA, this.heightA));
    }

    public void goOut() {
        this.field20972.changeDirection(Animation.Direction.BACKWARDS);
    }

    public void method13341() {
        this.field20972.changeDirection(Animation.Direction.FORWARDS);
        this.animation.changeDirection(Animation.Direction.FORWARDS);
    }

    /** The Changelog button: the Jello 6 changelog, a UI 6 screen over this menu. */
    public void animateIn() {
        Changelog.open();
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        for (CustomGuiScreen var6 : this.bubbles) {
            var6.updatePanelDimensions(newHeight, newWidth);
        }

        super.updatePanelDimensions(newHeight, newWidth);
    }

    @Override
    public void draw(float partialTicks) {
        float transitionProgress = MathHelper.calculateTransition(this.field20972.calcPercent(), 0.0F, 1.0F, 1.0F);
        if (this.field20972.getDirection() == Animation.Direction.BACKWARDS) {
            transitionProgress = MathHelper.calculateBackwardTransition(this.field20972.calcPercent(), 0.0F, 1.0F, 1.0F);
        }

        float scaleOffset = 0.07F * transitionProgress;
        this.mainMenuScreen.method13279(1.0F - scaleOffset, 1.0F - scaleOffset);
        this.mainMenuScreen.setHovered(this.field20972.calcPercent() == 0.0F);
        long elapsedTime = nanos() - currentTime;
        field20982 = Math.min(10.0F, Math.max(0.0F, (float) elapsedTime / 1.810361E7F / 2.0F));
        currentTime = nanos();
        int offsetY = -this.getHeightO();
        float offsetX = (float) this.getWidthO() / (float) this.getWidthA() * -114.0F;
        if (this.field20968) {
            this.field20966 = (int) offsetX;
            this.field20967 = offsetY;
            this.field20968 = false;
        }

        float deltaX = offsetX - (float) this.field20966;
        float deltaY = (float) (offsetY - this.field20967);
        if (Minecraft.getInstance().gui.overlay() != null) {
            if (offsetX != (float) this.field20966) {
                this.field20966 = (int) ((float) this.field20966 + deltaX * field20982);
            }

            if (offsetY != this.field20967) {
                this.field20967 = (int) ((float) this.field20967 + deltaY * field20982);
            }
        } else {
            this.field20974.changeDirection(Animation.Direction.FORWARDS);
            this.field20975.changeDirection(Animation.Direction.FORWARDS);
            float parallaxFactor = 0.5F - (float) this.field20967 / (float) Minecraft.getInstance().getWindow().getScreenWidth() * -1.0F;
            float backgroundOpacity = 1.0F - this.field20974.calcPercent();
            float foregroundOpacity = 1.0F - this.field20975.calcPercent();

            float screenScale = (float) this.getWidthA() / 1920.0F;
            int backgroundWidth = (int) (600.0F * screenScale);
            int middleWidth = (int) (450.0F * screenScale);
            int foregroundWidth = 0;

            GuiUx.image(
                    (float) this.field20967 - (float) backgroundWidth * parallaxFactor,
                    (float) this.field20966,
                    (float) (this.getWidthA() * 2 + backgroundWidth),
                    (float) (this.getHeightA() + 114),
                    Resources.backgroundPNG
            );
            GuiUx.image(
                    (float) this.field20967 - (float) middleWidth * parallaxFactor,
                    (float) this.field20966,
                    (float) (this.getWidthA() * 2 + middleWidth),
                    (float) (this.getHeightA() + 114),
                    Resources.middlePNG
            );

            for (CustomGuiScreen bubble : this.bubbles) {
                GL11.glPushMatrix();
                bubble.draw(partialTicks);
                GL11.glPopMatrix();
            }

            GuiUx.image(
                    (float) this.field20967 - (float) foregroundWidth * parallaxFactor,
                    (float) this.field20966,
                    (float) (this.getWidthA() * 2 + foregroundWidth),
                    (float) (this.getHeightA() + 114),
                    Resources.foregroundPNG
            );


            GuiUx.image(
                    (float) this.field20967,
                    (float) (this.field20966 - 50),
                    (float) (this.getWidthA() * 2),
                    (float) (this.getHeightA() + 200),
                    background,
                    RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), transitionProgress)
            );

            GuiUx.box(
                    0.0F, 0.0F, (float) this.getWidthA(), (float) this.getHeightA(), RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), transitionProgress * 0.3F)
            );


            for (CustomGuiScreen object : this.getChildren()) {
                if (object.isSelfVisible()) {
                    GL11.glPushMatrix();
                    object.draw(partialTicks * (1.0F - transitionProgress));

                    GL11.glPopMatrix();
                }
            }


            if (foregroundOpacity > 0.0F && Client.getInstance().loading) {
                LoadingScreen.xd(backgroundOpacity, 1.0F);
                Client.getInstance().loading = false;
            }

            field20982 *= 0.7F;
            field20982 = Math.min(field20982, 1.0F);
            if (!this.field20968 && (foregroundOpacity == 0.0F || this.field20966 != 0 || this.field20967 != 0)) {
                if (offsetX != (float) this.field20966) {
                    this.field20966 = (int) ((float) this.field20966 + deltaX * field20982);
                }

                if (offsetY != this.field20967) {
                    this.field20967 = (int) ((float) this.field20967 + deltaY * field20982);
                }
            }

            if (this.animation.getDirection() == Animation.Direction.FORWARDS) {
                GuiUx.text(
                        ResourceRegistry.JelloMediumFont50,
                        (float) (this.widthA / 2),
                        (float) (this.heightA / 2 - 30),
                        goodbyeTitles()[TITLE_INDEX],
                        RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), this.animation.calcPercent()),
                        FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2,
                        FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
                );
                GuiUx.text(
                        ResourceRegistry.JelloLightFont18,
                        (float) (this.widthA / 2),
                        (float) (this.heightA / 2 + 30),
                        "\"" + currentMessage() + "\"",
                        RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), this.animation.calcPercent() * 0.5F),
                        FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2,
                        FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
                );
            }
        }
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (keyCode == 256) { //escape key
            this.goOut();
        }
    }

    static {
        Locale locale = Locale.getDefault(Category.DISPLAY);
        FRENCH = locale == Locale.FRANCE || locale == Locale.FRENCH;
        MESSAGE_INDEX = new Random().nextInt(11 + (FRENCH ? FRENCH_MESSAGES.length : 0));
    }

    private static String currentMessage() {
        String[] messages = goodbyeMessages();
        if (MESSAGE_INDEX < messages.length) {
            return messages[MESSAGE_INDEX];
        }

        return FRENCH_MESSAGES[MESSAGE_INDEX - messages.length];
    }

    /** PORT: upstream used System.nanoTime(); in capture mode (lane V) time comes from SigmaClock so frames repeat. */
    private static long nanos() {
        return SigmaClock.isWallClock() ? System.nanoTime() : SigmaClock.millis() * 1_000_000L;
    }
}
