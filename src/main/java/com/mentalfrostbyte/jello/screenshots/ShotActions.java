package com.mentalfrostbyte.jello.screenshots;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * What the game cannot do itself (it runs AWT headless): put an image on the clipboard, show a file in the file
 * manager, and move a file to the Recycle Bin / Trash. Each runs the operating system's own tool on a background
 * thread and reports back on the render thread. The file's path goes to the tool through an environment variable,
 * never spliced into a script. Delete only ever moves to the trash: when that fails, the file stays where it is.
 */
public final class ShotActions {
    private static final String PATH_VAR = "JELLO_SHOT";
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Jello screenshot actions");
        thread.setDaemon(true);
        return thread;
    });

    private ShotActions() {
    }

    /** The trash's name on this system, for messages. */
    public static String trashName() {
        return switch (Util.getPlatform()) {
            case WINDOWS -> JelloText.t("screenshots.trash.windows", "Recycle Bin");
            default -> JelloText.t("screenshots.trash.other", "Trash");
        };
    }

    /** Copies a link (or any text) to the clipboard; render thread. */
    public static void copyText(String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
    }

    /** Why an image could not be copied: on Linux it takes wl-copy (Wayland) or xclip (X11), and neither ships with every system. */
    public static String copyImageFailure() {
        return Util.getPlatform() == Util.OS.LINUX
                ? com.mentalfrostbyte.jello.i18n.JelloText.t("screenshots.copy.no_tool_linux", "Couldn't copy the image: install wl-clipboard (Wayland) or xclip (X11)")
                : com.mentalfrostbyte.jello.i18n.JelloText.t("screenshots.copy.failed", "Couldn't copy the image (no image clipboard tool)");
    }

    public static void copyImage(Path file, Consumer<Boolean> done) {
        run(done, () -> switch (Util.getPlatform()) {
            case WINDOWS -> exec(file, "powershell.exe", "-NoProfile", "-NonInteractive", "-STA", "-Command",
                    "Add-Type -AssemblyName System.Windows.Forms,System.Drawing; $i=[System.Drawing.Image]::FromFile($env:" + PATH_VAR
                            + "); [System.Windows.Forms.Clipboard]::SetImage($i); $i.Dispose()");
            case OSX -> exec(file, "osascript", "-e", "set the clipboard to (read (POSIX file (system attribute \"" + PATH_VAR + "\")) as «class PNGf»)");
            default -> exec(file, "sh", "-c", "if [ -n \"$WAYLAND_DISPLAY\" ]; then wl-copy --type image/png < \"$" + PATH_VAR
                    + "\"; else xclip -selection clipboard -t image/png -i \"$" + PATH_VAR + "\"; fi");
        });
    }

    public static void showInFolder(Path file, Consumer<Boolean> done) {
        run(done, () -> switch (Util.getPlatform()) {
            case WINDOWS -> {
                // Explorer answers 1 even when it worked.
                exec(file, "explorer.exe", "/select," + file.toAbsolutePath());
                yield true;
            }
            case OSX -> exec(file, "open", "-R", file.toAbsolutePath().toString());
            default -> exec(file, "xdg-open", file.toAbsolutePath().getParent().toString());
        });
    }

    /** Opens {@code url} (a fixed http(s) link of ours) in the default browser. */
    public static void openLink(String url, Consumer<Boolean> done) {
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            done.accept(false);
            return;
        }
        Path none = Path.of(".");
        run(done, () -> switch (Util.getPlatform()) {
            case WINDOWS -> exec(none, "rundll32.exe", "url.dll,FileProtocolHandler", url);
            case OSX -> exec(none, "open", url);
            default -> exec(none, "xdg-open", url);
        });
    }

    /** Moves {@code file} to the trash; {@code done} gets true only when the file is gone from the folder. */
    public static void moveToTrash(Path file, Consumer<Boolean> done) {
        run(done, () -> {
            switch (Util.getPlatform()) {
                case WINDOWS -> exec(file, "powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                        "Add-Type -AssemblyName Microsoft.VisualBasic; [Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile($env:" + PATH_VAR
                                + ", 'OnlyErrorDialogs', 'SendToRecycleBin')");
                case OSX -> exec(file, "osascript", "-e", "tell application \"Finder\" to delete (POSIX file (system attribute \"" + PATH_VAR + "\") as alias)");
                default -> {
                    if (!exec(file, "gio", "trash", file.toAbsolutePath().toString())) {
                        exec(file, "kioclient5", "move", file.toAbsolutePath().toString(), "trash:/");
                    }
                }
            }
            return !Files.exists(file);
        });
    }

    private interface Job {
        boolean run() throws IOException, InterruptedException;
    }

    private static void run(Consumer<Boolean> done, Job job) {
        worker.execute(() -> {
            boolean ok;
            try {
                ok = job.run();
            } catch (IOException e) {
                Client.logger.warn("Screenshot action failed: {}", e.getMessage());
                ok = false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                ok = false;
            }
            boolean result = ok;
            Minecraft.getInstance().execute(() -> done.accept(result));
        });
    }

    private static boolean exec(Path file, String... command) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(List.of(command));
        builder.environment().put(PATH_VAR, file.toAbsolutePath().toString());
        builder.redirectErrorStream(true);
        builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            return false;
        }
        if (!process.waitFor(20, TimeUnit.SECONDS)) {
            process.destroy();
            return false;
        }
        return process.exitValue() == 0;
    }
}
