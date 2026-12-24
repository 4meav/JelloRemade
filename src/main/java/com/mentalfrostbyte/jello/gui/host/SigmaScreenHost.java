package com.mentalfrostbyte.jello.gui.host;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubContent;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingScreen;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import com.mentalfrostbyte.compat.MouseCompat;

/**
 * The one vanilla screen that hosts Sigma's component tree (doc 04 section 6.7). It replaces the old
 * parallel screen stack in {@link GuiManager}.
 *
 * <ul>
 *   <li>Input callbacks only enqueue, translated to GLFW key codes and 0-based buttons.</li>
 *   <li>{@link #extractRenderState} runs, in order: {@code SigmaFrame.begin}, the input drain in the old
 *       {@code GuiManager.endTick} order, {@code root.updatePanelDimensions(rawMouseX, rawMouseY)} once,
 *       {@code root.draw(1.0F)}, {@code SigmaFrame.end}.</li>
 *   <li>The mouse is read raw from {@code MouseHandler} in window pixels, clamped to the window.</li>
 *   <li>Navigation swaps the root ({@link #setRoot}); a resize rebuilds it.</li>
 * </ul>
 */
public class SigmaScreenHost extends Screen {
    private static final Logger LOGGER = LogUtils.getLogger();

    private CustomGuiScreen root;
    private @Nullable Supplier<? extends CustomGuiScreen> factory;
    private final @Nullable Screen holder;
    private boolean pause;

    private final List<Integer> keysPressed = new ArrayList<>();
    private final List<Integer> modifiersPressed = new ArrayList<>();
    private final List<Integer> mouseButtonsPressed = new ArrayList<>();
    private final List<Integer> mouseButtonsReleased = new ArrayList<>();
    private final List<Integer> charsTyped = new ArrayList<>();
    private double scroll;
    private boolean textInput;

    public SigmaScreenHost(CustomGuiScreen root) {
        this(root, null, null);
    }

    /**
     * @param root    the Sigma screen to show
     * @param factory builds a fresh root on resize; null rebuilds through the root's no-arg constructor
     * @param holder  the vanilla screen this host replaces, if any. Its title and {@code isPauseScreen}
     *                carry over, as the old holder stayed vanilla's current screen.
     */
    public SigmaScreenHost(CustomGuiScreen root, @Nullable Supplier<? extends CustomGuiScreen> factory, @Nullable Screen holder) {
        super(holder != null ? holder.getTitle() : Component.literal(root.getName()));
        this.root = root;
        this.factory = factory;
        this.holder = holder;
        this.pause = holder == null || holder.isPauseScreen();
    }

    /** Opens a host showing {@code root}. */
    public static SigmaScreenHost open(CustomGuiScreen root) {
        SigmaScreenHost host = new SigmaScreenHost(root);
        Minecraft.getInstance().gui.setScreen(host);
        return host;
    }

    // ---- screen-blur guard ----

    /** A Sigma screen was showing with the screen blur on, so a blur still on after it is Sigma's to clear. */
    private static boolean blurShownBySigma;

    /**
     * Each Sigma screen turns the screen blur off in its own close path ({@code RenderUtil2.resetShaders}). A screen
     * replaced without that path ({@code setScreen(null)}, a server-opened container, a disconnect screen) left the
     * blur on the world; 1.16 did the same. Runs after every {@code setScreen} ({@code GuiMixin}) and every client
     * tick ({@link GuiManager}); it never touches the blur while a Sigma screen is showing, so open and close
     * animations are unchanged. The {@link MenuBlur} (shown, fading out, or about to take over for the screen that
     * just opened) clears its own.
     *
     * @param screenChanged a screen change clears any blur when no Sigma screen is showing; a tick clears only a
     *                      blur a Sigma screen showed (dev harnesses that set the blur directly keep theirs)
     */
    public static void guardBlur(boolean screenChanged) {
        if (current() != null) {
            if (RenderUtil2.blurActive) {
                blurShownBySigma = true;
            }

            return;
        }

        if (MenuBlur.holds() || RenderUtil2.blurActive && MenuBlur.covers(Minecraft.getInstance().gui.screen())) {
            blurShownBySigma = false;
            return;
        }

        if (RenderUtil2.blurActive && (screenChanged || blurShownBySigma)) {
            RenderUtil2.resetShaders();
        }

        blurShownBySigma = false;
    }

    /** The host vanilla is showing, or null. */
    public static @Nullable SigmaScreenHost current() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.gui != null && minecraft.gui.screen() instanceof SigmaScreenHost host ? host : null;
    }

    public CustomGuiScreen getRoot() {
        return this.root;
    }

    public @Nullable Screen getHolder() {
        return this.holder;
    }

    /**
     * Navigation within Sigma (the old {@code guiManager.handleScreen(new X())}): saves the current
     * root's layout, swaps in the new root, restores its layout and lays it out.
     */
    public void setRoot(CustomGuiScreen newRoot) {
        this.setRoot(newRoot, null);
    }

    public void setRoot(CustomGuiScreen newRoot, @Nullable Supplier<? extends CustomGuiScreen> newFactory) {
        GuiManager.saveScreenConfig(this.root, GuiManager.config());
        this.root = newRoot;
        this.factory = newFactory;
        GuiManager.loadScreenConfig(this.root, GuiManager.config());
        if (this.root != null) {
            int[] mouse = GuiManager.get().field41354;
            this.root.updatePanelDimensions(mouse[0], mouse[1]);
        }
    }

    /** Recreates the root (window resize), keeping its saved layout, as the old {@code onResize} did. */
    public void rebuildRoot() {
        if (this.root == null) {
            return;
        }

        GuiManager.saveScreenConfig(this.root, GuiManager.config());
        CustomGuiScreen rebuilt = null;
        try {
            if (this.factory != null) {
                rebuilt = this.factory.get();
            } else {
                rebuilt = this.root.getClass().getConstructor().newInstance();
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Could not rebuild Sigma screen {} after resize", this.root.getName(), e);
        }

        if (rebuilt != null) {
            this.root = rebuilt;
        }

        GuiManager.loadScreenConfig(this.root, GuiManager.config());
    }

    public void setPauseScreen(boolean pause) {
        this.pause = pause;
    }

    // ---- lifecycle ----

    @Override
    public void added() {
        GuiManager.updateScaleFactor();
        GuiManager.get().loadUIConfig(GuiManager.config());
        this.pollMouse();
        if (this.root != null) {
            int[] mouse = GuiManager.get().field41354;
            this.root.updatePanelDimensions(mouse[0], mouse[1]);
        }
    }

    @Override
    public void removed() {
        GuiManager.saveScreenConfig(this.root, GuiManager.config());
        this.stopTextInput();
    }

    @Override
    public void resize(int width, int height) {
        super.resize(width, height);
        GuiManager.updateScaleFactor();
        this.rebuildRoot();
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        if (this.root instanceof FileDrop target) {
            target.onFilesDrop(files);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return this.pause && JelloHub.content(this) == null;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        // Sigma screens handle escape themselves (key 256), as before.
        return false;
    }

    @Override
    public boolean isInputCaptured() {
        return this.root != null && this.root.method13227();
    }

    // ---- frame ----

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float a = graphics.partialTicks();
        // Sigma screens draw their own background; the screen blur is a separate pass (doc 04 section 6.4).
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float a = graphics.partialTicks();
        if (this.root == null) {
            return;
        }

        HubContent hub = JelloHub.content(this);
        if (hub != null) {
            JelloHub.draw(graphics, hub);
        }

        if (this.root instanceof ClickGuiScreen || this.root instanceof NowPlayingScreen) {
            // the ClickGUI and the music player keep their Jello 5 look in either style (user, 2026-12-17); input is
            // drained and laid out here too, so hit boxes match what is drawn
            JelloUi.jello5(() -> this.frame(graphics));
        } else if (hub != null) {
            JelloUi.jello6(() -> this.frame(graphics));
        } else {
            this.frame(graphics);
        }

        this.syncTextInput();
    }

    private void frame(GuiGraphicsExtractor graphics) {
        float zoom = this.zoom();
        if (zoom > 1.0F) {
            SigmaFrame.scaleFactorOverride = Ui6Scale.pixelRatio() * zoom;
        }
        try {
            this.pass(graphics);
        } finally {
            if (zoom > 1.0F) {
                SigmaFrame.scaleFactorOverride = -1.0F;
                GuiManager.updateScaleFactor();
            }
        }
    }

    /** Above 1 for a page of the Jello Hub that is drawn bigger on a big screen. */
    private float zoom() {
        HubContent hub = JelloHub.content(this);
        return hub != null && hub.hubZooms() ? JelloHub.zoom() : 1.0F;
    }

    private void pass(GuiGraphicsExtractor graphics) {
        SigmaFrame.begin(graphics, false);
        GuiManager.scaleFactor = SigmaFrame.scaleFactor;
        try {
            this.endTick();
            if (this.root != null && this.minecraft.gui.overlay() == null) {
                this.root.draw(1.0F);
            }
        } finally {
            SigmaFrame.end();
        }
    }

    /** The old {@code GuiManager.endTick}: clamp the mouse, drain the queues in order, lay out once. */
    private void endTick() {
        GuiManager manager = GuiManager.get();
        this.pollMouse();
        int mouseX = manager.field41354[0];
        int mouseY = manager.field41354[1];
        boolean overlay = this.minecraft.gui.overlay() != null;

        for (int key : this.keysPressed) {
            if (this.root != null) {
                this.root.keyPressed(key);
            }
        }

        for (int modifierPressed : this.modifiersPressed) {
            if (this.root != null) {
                this.root.modifierPressed(modifierPressed);
            }
        }

        for (int button : this.mouseButtonsPressed) {
            if (this.root != null && !overlay) {
                this.root.onClick(mouseX, mouseY, button);
            }
        }

        for (int button : this.mouseButtonsReleased) {
            if (this.root != null && !overlay) {
                this.root.onClick2(mouseX, mouseY, button);
            }
        }

        for (int chr : this.charsTyped) {
            if (this.root != null) {
                this.root.charTyped((char) chr);
            }
        }

        this.keysPressed.clear();
        this.modifiersPressed.clear();
        this.mouseButtonsPressed.clear();
        this.mouseButtonsReleased.clear();
        this.charsTyped.clear();
        if (this.scroll == 0.0) {
            manager.field41357 = false;
        } else {
            if (this.root != null && !overlay) {
                this.root.voidEvent3((float) this.scroll);
            }

            this.scroll = 0.0;
            manager.field41357 = true;
        }

        if (this.root != null) {
            this.root.updatePanelDimensions(mouseX, mouseY);
        }
    }

    private void pollMouse() {
        Window window = this.minecraft.getWindow();
        int[] mouse = GuiManager.get().field41354;
        float zoom = this.zoom();
        mouse[0] = Math.max(0, Math.min(window.getScreenWidth(), (int) (MouseCompat.xpos(this.minecraft.mouseHandler) / zoom)));
        mouse[1] = Math.max(0, Math.min(window.getScreenHeight(), (int) (MouseCompat.ypos(this.minecraft.mouseHandler) / zoom)));
    }

    /** SDL only delivers typed characters while text input is on; turn it on while a Sigma text field has focus. */
    private void syncTextInput() {
        boolean wanted = this.isInputCaptured();
        if (wanted && !this.textInput) {
            this.minecraft.textInputManager().startTextInput(this);
            this.textInput = true;
        } else if (!wanted && this.textInput) {
            this.stopTextInput();
        }
    }

    private void stopTextInput() {
        if (this.textInput) {
            this.minecraft.textInputManager().stopTextInput(this);
            this.textInput = false;
        }
    }

    // ---- input: enqueue only ----

    /** Old {@code GuiManager.handleKeyEvent}: GLFW key, GLFW action (1 press, 2 repeat, 0 release). */
    public void enqueueKey(int glfwKey, int action) {
        if (action == 1 || action == 2) {
            this.keysPressed.add(glfwKey);
        } else if (action == 0) {
            this.modifiersPressed.add(glfwKey);
        }
    }

    public void enqueueChar(int codePoint) {
        this.charsTyped.add(codePoint);
    }

    public void enqueueScroll(double amount) {
        this.scroll += amount;
    }

    /** Old {@code GuiManager.onMouseButtonCallback}: 0-based GLFW button, action 1 press / 0 release. */
    public void enqueueMouseButton(int glfwButton, int action) {
        if (action == 1) {
            this.mouseButtonsPressed.add(glfwButton);
        } else if (action == 0) {
            this.mouseButtonsReleased.add(glfwButton);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = GLFW.fromSdlKey(event.key());
        if (key != GLFW.GLFW_KEY_UNKNOWN) {
            this.enqueueKey(key, 1);
        }

        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        int key = GLFW.fromSdlKey(event.key());
        if (key != GLFW.GLFW_KEY_UNKNOWN) {
            this.enqueueKey(key, 0);
        }

        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        this.enqueueChar(event.codepoint());
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        this.enqueueMouseButton(GLFW.fromSdlButton(event.button()), 1);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        this.enqueueMouseButton(GLFW.fromSdlButton(event.button()), 0);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // The old hook got the raw wheel offset; 26.3 multiplies it by the wheel-sensitivity option first.
        double sensitivity = this.minecraft.options.mouseWheelSensitivity().get();
        this.enqueueScroll(sensitivity != 0.0 ? scrollY / sensitivity : scrollY);
        return true;
    }
}
