package com.mentalfrostbyte.jello.debug.capture;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.mixin.menus.MouseHandlerAccessor;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lane V capture mode for the new client: runs a {@code tests/visual/scenarios/*.txt} script and writes the frames the
 * comparator diffs against the old client's references.
 * <ul>
 *   <li>{@code SIGMA_CAPTURE_SCENARIO=<scenario.txt>} and {@code SIGMA_CAPTURE_OUT=<dir>} turn it on (same environment-variable
 *   pattern as lane F2's {@code CompatTestScreen}).</li>
 *   <li>Output, as in the old client's capture fork: {@code <dir>/<name>.png} (RGB), {@code manifest.jsonl} (name, file,
 *   sha256 of the RGB bytes, size, GUI scale, frame) and {@code env.json}.</li>
 *   <li>A frame is read back after {@code GameRenderer.render} and before the swapchain blit
 *   ({@code mixin.capture.MinecraftCaptureMixin}).</li>
 * </ul>
 * <p>The clock is the fork's: {@link SigmaClock} gets a virtual source that starts at {@link #EPOCH} when the scenario starts
 * and advances 16 ms per rendered frame unless pinned ({@code open} pins t0, {@code at ms} pins t0 + ms, {@code run ms}
 * lets it run for about ms). Input is injected into the {@link SigmaScreenHost} queues, as the fork injects into
 * {@code GuiManager}.
 * <p>Supported so far: {@code mode}, {@code open none|clickgui|gallery <page>}, {@code mark}, {@code at}, {@code run},
 * {@code unpin}, {@code frames}, {@code capture}, {@code mouse}, {@code point}, {@code tree}, {@code click [right]},
 * {@code key}, {@code type}, {@code scroll}, {@code clear-frames}, {@code log}, {@code quit}. Any other command stops the run with exit status 3,
 * so missing coverage is never silent.
 * Development tool; remove before release with the rest of {@code jello/debug/capture}.
 */
public final class CaptureRunner {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Capture");
    private static final String SCENARIO = System.getenv("SIGMA_CAPTURE_SCENARIO");
    private static final String OUT = System.getenv("SIGMA_CAPTURE_OUT");
    public static final boolean ENABLED = SCENARIO != null && OUT != null;
    public static final long EPOCH = 1_600_000_000_000L;
    private static final long FRAME_STEP_MS = 16L;

    private static List<String> lines;
    private static int pc;
    private static boolean started;
    private static boolean ending;
    private static boolean done;
    private static int waitFrames;
    private static int frame;
    private static int pendingWrites;
    private static String pendingCapture;
    private static double[] mouse;
    private static GalleryScreen gallery;
    private static volatile long now = EPOCH;
    private static boolean pinned;
    private static boolean repin;
    private static long t0 = EPOCH;
    private static int pendingRelease = -1;
    private static String pendingChars = "";

    private CaptureRunner() {
    }

    /** {@code Minecraft.renderFrame} HEAD: runs scenario commands between frames. */
    public static void beforeFrame(Minecraft mc) {
        if (!ENABLED || done) {
            return;
        }

        frame++;
        if (started && !pinned) {
            now += FRAME_STEP_MS;
        }
        if (mouse != null) {
            ((MouseHandlerAccessor) mc.mouseHandler).sigma$setXpos(mouse[0]);
            ((MouseHandlerAccessor) mc.mouseHandler).sigma$setYpos(mouse[1]);
        }

        if (!started) {
            if (mc.gui.overlay() != null || mc.gui.screen() == null) {
                return;
            }
            started = true;
            start(mc);
        }

        if (ending) {
            if (pendingWrites == 0) {
                done = true;
                LOGGER.info("[capture] scenario finished");
                exitSoon(0);
                mc.stop();
            }
            return;
        }

        if (pendingRelease >= 0) {
            SigmaScreenHost host = SigmaScreenHost.current();
            if (host != null) {
                host.enqueueMouseButton(pendingRelease, 0);
            }
            pendingRelease = -1;
        }
        if (pendingCapture != null) {
            return;
        }
        if (!pendingChars.isEmpty()) {
            SigmaScreenHost host = SigmaScreenHost.current();
            if (host != null) {
                host.enqueueChar(pendingChars.codePointAt(0));
            }
            pendingChars = pendingChars.substring(Character.charCount(pendingChars.codePointAt(0)));
            return;
        }
        if (waitFrames > 0) {
            waitFrames--;
            return;
        }
        if (repin) {
            pinned = true;
            repin = false;
        }

        while (pc < lines.size()) {
            String line = lines.get(pc++).trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            try {
                if (execute(mc, line)) {
                    return;
                }
            } catch (RuntimeException e) {
                LOGGER.error("[capture] FAILED at line {}: {}", pc, line, e);
                done = true;
                exitSoon(3);
                mc.stop();
                return;
            }
        }
        ending = true;
    }

    /** After {@code GameRenderer.render}, before the swapchain blit: reads back the frame a {@code capture} asked for. */
    public static void afterRender(Minecraft mc) {
        if (!ENABLED || pendingCapture == null) {
            return;
        }

        String name = pendingCapture;
        pendingCapture = null;
        pendingWrites++;
        int captureFrame = frame;
        double guiScale = mc.getWindow().getGuiScale();
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                write(name, image, captureFrame, guiScale);
            } catch (IOException e) {
                LOGGER.error("[capture] could not write {}", name, e);
            } finally {
                pendingWrites--;
            }
        });
    }

    private static void start(Minecraft mc) {
        try {
            lines = Files.readAllLines(Path.of(SCENARIO), StandardCharsets.UTF_8);
            Files.createDirectories(Path.of(OUT));
            Files.deleteIfExists(Path.of(OUT, "manifest.jsonl"));
            writeEnv();
            SigmaClock.setSource(() -> now);
        } catch (IOException e) {
            throw new IllegalStateException("capture: cannot read " + SCENARIO + " or write " + OUT, e);
        }
        LOGGER.info("[capture] scenario {} starts; out {}", SCENARIO, OUT);
    }

    /** @return true when the runner must wait for frames before the next command */
    private static boolean execute(Minecraft mc, String line) {
        String[] parts = line.split("\\s+", 2);
        String cmd = parts[0];
        String arg = parts.length > 1 ? parts[1].trim() : "";
        switch (cmd) {
            case "mode" -> {
                Client.getInstance().setupClient(ClientMode.valueOf(arg.toUpperCase(Locale.ROOT)));
                gallery = null;
                mc.gui.setScreen(new TitleScreen());
                return true;
            }
            case "open" -> {
                pinned = true;
                t0 = now;
                String[] a = arg.split("\\s+");
                switch (a[0]) {
                    case "none" -> {
                        gallery = null;
                        mc.gui.setScreen(null);
                    }
                    case "gallery" -> {
                        if (gallery == null || SigmaScreenHost.current() == null || SigmaScreenHost.current().getRoot() != gallery) {
                            gallery = new GalleryScreen();
                            SigmaScreenHost.open(gallery);
                        }
                        gallery.showPage(a[1]);
                    }
                    case "clickgui" -> {
                        gallery = null;
                        mc.gui.setScreen(new ClickGuiHolder(Component.literal("Click GUI")));
                    }
                    default -> throw new UnsupportedOperationException("open " + a[0] + " is not supported in the new client yet");
                }
                return false;
            }
            case "clear-frames" -> {
                // the old fork clears its framebuffer each frame without a world; 26.x always does
                return false;
            }
            case "mark" -> {
                t0 = now;
                return false;
            }
            case "at" -> {
                now = t0 + Long.parseLong(arg);
                pinned = true;
                return false;
            }
            case "run" -> {
                // let the clock run 16 ms per frame for ~ms, then pin it again (chained animations)
                pinned = false;
                waitFrames = (int) ((Long.parseLong(arg) + 15) / 16);
                repin = true;
                return true;
            }
            case "unpin" -> {
                pinned = false;
                return false;
            }
            case "frames" -> {
                waitFrames = Integer.parseInt(arg) - 1;
                return true;
            }
            case "capture" -> {
                pendingCapture = arg;
                return true;
            }
            case "mouse" -> {
                String[] xy = arg.split("\\s+");
                mouse = new double[]{coord(mc, xy[0]), coord(mc, xy[1])};
                return false;
            }
            case "point" -> {
                // point <element text or name> [| fx fy]: mouse to that fraction of the element box
                String[] p = arg.split("\\s*\\|\\s*");
                CustomGuiScreen e = find(host(mc).getRoot(), p[0]);
                if (e == null) {
                    throw new IllegalArgumentException("no visible element " + p[0]);
                }
                float fx = 0.5F;
                float fy = 0.5F;
                if (p.length > 1) {
                    String[] f = p[1].split("\\s+");
                    fx = Float.parseFloat(f[0]);
                    fy = Float.parseFloat(f[1]);
                }
                mouse = new double[]{e.method13271() + (int) (e.getWidthA() * fx), e.method13272() + (int) (e.getHeightA() * fy)};
                return false;
            }
            case "tree" -> {
                dump(host(mc).getRoot(), "");
                return false;
            }
            case "click" -> {
                int button = arg.equals("right") ? 1 : 0;
                host(mc).enqueueMouseButton(button, 1);
                pendingRelease = button;
                return true;
            }
            case "key" -> {
                host(mc).enqueueKey(switch (arg) {
                    case "escape" -> GLFW.GLFW_KEY_ESCAPE;
                    case "enter" -> GLFW.GLFW_KEY_ENTER;
                    default -> Integer.parseInt(arg);
                }, 1);
                return false;
            }
            case "type" -> {
                pendingChars = arg; // one character per frame, like a real user
                return true;
            }
            case "scroll" -> {
                host(mc).enqueueScroll(Double.parseDouble(arg));
                return false;
            }
            case "log" -> {
                LOGGER.info("[capture] {}", arg);
                return false;
            }
            case "quit" -> {
                pc = lines.size();
                return false;
            }
            default -> throw new UnsupportedOperationException(cmd + " is not supported in the new client yet");
        }
    }

    private static SigmaScreenHost host(Minecraft mc) {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host == null) {
            throw new IllegalStateException("no Sigma screen is open (" + mc.gui.screen() + ")");
        }
        return host;
    }

    /** Integers, or w/h/cx/cy with an optional +-offset; window pixels = Sigma coordinates. */
    private static int coord(Minecraft mc, String s) {
        int w = mc.getWindow().getScreenWidth();
        int h = mc.getWindow().getScreenHeight();
        Matcher m = Pattern.compile("(w|h|cx|cy)?([+-]?\\d+)?").matcher(s);
        if (!m.matches() || (m.group(1) == null && m.group(2) == null)) {
            throw new IllegalArgumentException("bad coordinate " + s);
        }
        int base = m.group(1) == null ? 0 : switch (m.group(1)) {
            case "w" -> w;
            case "h" -> h;
            case "cx" -> w / 2;
            default -> h / 2;
        };
        return base + (m.group(2) == null ? 0 : Integer.parseInt(m.group(2)));
    }

    /** Depth-first, visible elements only; matches text first, then name. */
    private static CustomGuiScreen find(CustomGuiScreen e, String what) {
        if (e == null || !e.isSelfVisible()) {
            return null;
        }
        if (what.equals(e.getText()) || what.equals(e.getName())) {
            return e;
        }
        for (CustomGuiScreen c : e.getChildren()) {
            CustomGuiScreen r = find(c, what);
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    private static void dump(CustomGuiScreen e, String indent) {
        LOGGER.info("[capture] tree {}{} name={} text={} box={},{},{}x{}{}", indent, e.getClass().getSimpleName(), e.getName(),
                e.getText(), e.method13271(), e.method13272(), e.getWidthA(), e.getHeightA(), e.isSelfVisible() ? "" : " hidden");
        for (CustomGuiScreen c : e.getChildren()) {
            dump(c, indent + "  ");
        }
    }

    private static void write(String name, NativeImage image, int captureFrame, double guiScale) throws IOException {
        int w = image.getWidth();
        int h = image.getHeight();
        BufferedImage rgbImage = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        byte[] rgb = new byte[w * h * 3];
        int i = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = image.getPixel(x, y);
                rgbImage.setRGB(x, y, argb & 0xFFFFFF);
                rgb[i++] = (byte) (argb >> 16);
                rgb[i++] = (byte) (argb >> 8);
                rgb[i++] = (byte) argb;
            }
        }

        Path file = Path.of(OUT, name + ".png");
        Files.createDirectories(file.getParent());
        ImageIO.write(rgbImage, "png", file.toFile());

        JsonObject m = new JsonObject();
        m.addProperty("name", name);
        m.addProperty("file", name + ".png");
        m.addProperty("sha256", sha256(rgb));
        m.addProperty("width", w);
        m.addProperty("height", h);
        m.addProperty("guiScale", guiScale);
        m.addProperty("frame", captureFrame);
        Files.writeString(Path.of(OUT, "manifest.jsonl"), m + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        LOGGER.info("[capture] captured {}", name);
    }

    private static void writeEnv() throws IOException {
        DeviceInfo info = RenderSystem.getDevice().getDeviceInfo();
        JsonObject env = new JsonObject();
        env.addProperty("glVendor", info.vendorName());
        env.addProperty("glRenderer", info.name());
        env.addProperty("glVersion", info.driverInfo());
        env.addProperty("backend", info.backendName());
        env.addProperty("javaVersion", System.getProperty("java.version"));
        env.addProperty("javaVendor", System.getProperty("java.vendor"));
        env.addProperty("os", System.getProperty("os.name") + " " + System.getProperty("os.version"));
        try (Writer out = Files.newBufferedWriter(Path.of(OUT, "env.json"), StandardCharsets.UTF_8)) {
            out.write(env.toString());
        }
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The JVM can linger after {@code Minecraft.stop}; a capture run must end. */
    private static void exitSoon(int code) {
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(15000L);
            } catch (InterruptedException ignored) {
            }
            Runtime.getRuntime().halt(code);
        }, "capture-exit");
        t.setDaemon(true);
        t.start();
    }
}
