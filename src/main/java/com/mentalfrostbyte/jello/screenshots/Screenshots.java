package com.mentalfrostbyte.jello.screenshots;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.ui6.vanilla.JelloButton;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.impl.jello.screenshots.ScreenshotsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.managers.NotificationManager;
import com.mentalfrostbyte.jello.managers.util.notifs.Notice;
import com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.util.BufferedImageUtil;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import com.mentalfrostbyte.compat.MouseCompat;

/**
 * Jello's screenshots: the ways in (Spotlight, the "Screenshots" bind, a pause-menu button) and the toast after F2.
 * <p>
 * The toast is a Jello notification ("Screenshot saved", "Copy · Upload · Open", the shot as its icon). Like every
 * toast it takes clicks while chat is open: a click on Copy copies the image, on Upload uploads it and copies the
 * link, anywhere else opens the manager on that shot. Without chat, the Spotlight's "Copy last screenshot" and
 * "Upload last screenshot" do the same from the keyboard.
 */
public final class Screenshots {
    /** Keybind and GuiManager name. */
    public static final String SCREEN = "Screenshots";
    public static String toastTitle() {
        return JelloText.t("screenshots.toast.title", "Screenshot saved");
    }

    public static String toastActions() {
        return JelloText.t("screenshots.toast.copy", "Copy") + " · " + JelloText.t("screenshots.toast.upload", "Upload") + " · "
                + JelloText.t("screenshots.toast.open", "Open");
    }

    private static final int TOAST_MS = 6000;
    private static boolean installed;
    private static @Nullable Texture toastIcon;
    /** The shot the last toast is about. */
    private static @Nullable Path toastShot;

    private Screenshots() {
    }

    /** Once, from the first client tick. */
    public static void install() {
        if (installed) {
            return;
        }
        installed = true;
        PaletteIndex.registerAction(() -> PaletteIndex.action("open:screenshots", JelloText.t("screenshots.palette.open", "Screenshots"),
                JelloText.t("screenshots.palette.openDetail", "Browse, copy and upload your F2 shots"), UxIcons.LIST,
                Screenshots::open));
        PaletteIndex.registerAction(() -> ShotLibrary.shots().isEmpty() && ShotLibrary.newest() == null ? null
                : PaletteIndex.action("screenshots:copy-last", JelloText.t("screenshots.palette.copyLast", "Copy last screenshot"),
                JelloText.t("screenshots.palette.copyLastDetail", "Puts the newest shot on the clipboard"), UxIcons.COPY,
                Screenshots::copyLast));
        PaletteIndex.registerAction(() -> ShotLibrary.shots().isEmpty() ? null
                : PaletteIndex.action("screenshots:upload-last", JelloText.t("screenshots.palette.uploadLast", "Upload last screenshot"),
                JelloText.t("screenshots.palette.uploadLastDetail", "To {0}; the link is copied", Uploader.host().displayName()),
                UxIcons.GO, Screenshots::uploadLast));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> Thumbnails.sweep());
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (screen instanceof PauseScreen pause && pause.showsPauseMenu() && UxRender.jello()) {
                Screens.getWidgets(screen).add(new JelloButton(6, 6, 90, 20, Component.literal(SCREEN), b -> open()));
            }
        });
    }

    public static void open() {
        ScreenshotsScreen.openOn(null);
    }

    // ---- F2 ----

    /** The world or server a shot is being taken in, for the manager's details line. */
    public static @Nullable String currentWorld() {
        Minecraft mc = Minecraft.getInstance();
        try {
            IntegratedServer server = mc.getSingleplayerServer();
            if (server != null) {
                return server.getWorldData().getLevelName();
            }
            ServerData data = mc.getCurrentServer();
            return data != null ? data.name : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** F2 saved {@code file} (screenshot writer thread). */
    public static void onSaved(Path file, @Nullable String world) {
        ShotLibrary.rememberWorld(file.getFileName().toString(), world);
        if (Client.getInstance() == null || !Client.getInstance().clientMode.isJello()) {
            return;
        }
        BufferedImage icon = null;
        try {
            icon = Thumbnails.decode(file, Thumbnails.Kind.ICON);
        } catch (IOException | RuntimeException e) {
            Client.logger.warn("Could not read the new screenshot for its toast", e);
        }
        BufferedImage image = icon;
        Minecraft.getInstance().execute(() -> showToast(file, image));
    }

    private static void showToast(Path file, @Nullable BufferedImage image) {
        Texture previous = toastIcon;
        Texture texture = null;
        if (image != null) {
            try {
                texture = BufferedImageUtil.getTexture("screenshot-toast", image);
            } catch (IOException | RuntimeException e) {
                texture = null;
            }
        }
        toastShot = file;
        Notice notice = Notice.of(NoticeKind.GENERAL, toastTitle(), toastActions()).toastMs(TOAST_MS).onClick(Screenshots::toastClicked);
        if (texture != null) {
            notice.icon(texture);
        }
        Client.getInstance().notificationManager.post(notice);
        // The shown toast took the new icon (same title refreshes it), so the old one is no longer drawn.
        toastIcon = texture;
        if (previous != null && previous != texture) {
            previous.release();
        }
    }

    /** Which word of "Copy · Upload · Open" the cursor is on: a click on the toast with chat open. */
    private static void toastClicked() {
        Path file = toastShot;
        if (file == null) {
            return;
        }
        String word = wordUnderCursor();
        ShotLibrary.Shot shot = shotFor(file);
        if (shot == null) {
            return;
        }
        switch (word) {
            case "Copy" -> copy(shot);
            case "Upload" -> upload(shot);
            default -> ScreenshotsScreen.openOn(shot.name());
        }
    }

    private static String wordUnderCursor() {
        Minecraft mc = Minecraft.getInstance();
        float mx = (float) (MouseCompat.xpos(mc.mouseHandler) * SigmaFrame.getWindowWidth() / Math.max(1, mc.getWindow().getScreenWidth()));
        float my = (float) (MouseCompat.ypos(mc.mouseHandler) * SigmaFrame.getWindowHeight() / Math.max(1, mc.getWindow().getScreenHeight()));
        for (Notification n : Client.getInstance().notificationManager.getNotifications()) {
            if (!toastTitle().equals(n.title) || n.drawnW <= 0) {
                continue;
            }
            // NotificationManager draws the description at (x + HEIGHT + PADDING - 2, y + PADDING + title height).
            float x = n.drawnX + NotificationManager.HEIGHT + NotificationManager.PADDING - 2;
            float y = n.drawnY + NotificationManager.PADDING + ResourceRegistry.JelloLightFont20.getHeight(n.title);
            if (my < y - 4 || my > y + ResourceRegistry.JelloLightFont14.getHeight(toastActions()) + 6) {
                return "";
            }
            String[] words = {JelloText.t("screenshots.toast.copy", "Copy"), " · ", JelloText.t("screenshots.toast.upload", "Upload"), " · ",
                    JelloText.t("screenshots.toast.open", "Open")};
            String[] ids = {"Copy", " · ", "Upload", " · ", "Open"};
            for (int i = 0; i < words.length; i++) {
                String part = words[i];
                float w = ResourceRegistry.JelloLightFont14.getWidth(part);
                if (mx >= x - 3 && mx <= x + w + 3 && !part.startsWith(" ")) {
                    return ids[i];
                }
                x += w;
            }
        }
        return "";
    }

    private static ShotLibrary.@Nullable Shot shotFor(Path file) {
        ShotLibrary.refresh();
        return ShotLibrary.find(file.getFileName().toString());
    }

    // ---- shared actions (toast, Spotlight, manager) ----

    public static void copy(ShotLibrary.Shot shot) {
        ShotActions.copyImage(shot.file(), ok -> notice(ok ? JelloText.t("screenshots.copy.done", "Image copied") : JelloText.t("screenshots.copy.failedTitle", "Couldn't copy the image"),
                ok ? shot.name() : JelloText.t("screenshots.copy.noTool", "Your system has no image clipboard tool")));
    }

    public static void upload(ShotLibrary.Shot shot) {
        ShotLibrary.Upload existing = ShotLibrary.upload(shot.name());
        if (existing != null) {
            ShotActions.copyText(existing.url());
            notice(JelloText.t("screenshots.link.copied", "Link copied"), existing.url());
            return;
        }
        if (!ShotLibrary.uploadsConfirmed()) {
            // The first upload ever asks once, in the manager.
            ScreenshotsScreen.openOn(shot.name());
            ScreenshotsScreen.askToUpload(java.util.List.of(shot.name()));
            return;
        }
        notice(JelloText.t("screenshots.upload.running", "Uploading screenshot"), JelloText.t("screenshots.upload.to", "To {0}", Uploader.host().displayName()));
        Uploader.upload(shot, upload -> {
            if (upload != null) {
                ShotActions.copyText(upload.url());
                notice(JelloText.t("screenshots.upload.done", "Uploaded · link copied"), upload.url());
            } else {
                Uploader.Status status = Uploader.status(shot.name());
                notice(JelloText.t("screenshots.upload.failedKept", "Upload failed, kept on this computer"), status == null ? "" : status.message());
            }
        });
    }

    private static void copyLast() {
        ShotLibrary.Shot shot = ShotLibrary.newest();
        if (shot != null) {
            copy(shot);
        }
    }

    private static void uploadLast() {
        ShotLibrary.Shot shot = ShotLibrary.newest();
        if (shot != null) {
            upload(shot);
        }
    }

    private static void notice(String title, String detail) {
        Client.getInstance().notificationManager.post(Notice.of(NoticeKind.GENERAL, title, detail).toastMs(4000));
    }
}
