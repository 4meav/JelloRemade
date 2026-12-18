package com.mentalfrostbyte.compat.dev;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.module.impl.render.jello.esp.util.Class2329;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.util.game.render.BlurEngine;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.world.item.ItemStack;
import com.mentalfrostbyte.jello.managers.SoundManager;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Items;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.newdawn.slick.opengl.TextureImpl;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import com.mentalfrostbyte.compat.SoundCompat;
import com.mentalfrostbyte.compat.HudCompat;

/**
 * Development-only check of the compat world mode ({@code EventRender3D}): a filled box with its wireframe drawn
 * through walls, a depth-tested box sunk into the ground, a stencil outline, a halo masked by a glowing armor stand's
 * silhouette, a tracer and a billboard panel with Jello text; on the HUD, the player model ({@code drawEntityOnScreen}).
 * <p>
 * F8 toggles it in a development environment. With {@code SIGMA_COMPAT_TEST=world} it recreates the flat
 * "Sigma dev world", looks south, draws, and with {@code SIGMA_COMPAT_TEST_OUT} set saves a screenshot there and stops
 * the game. Remove before release (temporary, lane B).
 */
public final class WorldTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final boolean AUTO = "world".equals(System.getenv("SIGMA_COMPAT_TEST"));
    private static final @Nullable String SCREENSHOT_PATH = System.getenv("SIGMA_COMPAT_TEST_OUT");
    private static final String WORLD_ID = "Sigma dev world";
    /** With {@code SIGMA_COMPAT_TEST_BLUR=1} the automated run also turns on the GUI screen blur (radius 20). */
    private static final boolean SCREEN_BLUR = "1".equals(System.getenv("SIGMA_COMPAT_TEST_BLUR"));

    private static boolean registered;
    private static boolean enabled = AUTO;
    private static boolean worldRequested;
    private static int ticksInWorld;
    private static boolean captured;

    private WorldTest() {
    }

    public static void onKey(int action, int key) {
        if (action == InputConstants.PRESS && key == InputConstants.KEY_F8 && isDev()) {
            enabled = !enabled;
        }
    }

    public static void tick(Minecraft mc) {
        if (!isDev()) {
            return;
        }

        if (!registered) {
            registered = true;
            SigmaFrame.addWorldPassListener(WorldTest::draw);
            HudCompat.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath("sigma", "dev_world_test"),
                    (graphics, deltaTracker) -> drawHud(graphics));
        }

        if (!AUTO) {
            return;
        }

        // The automated run must not stop on the pause menu when its window is in the background.
        mc.options.pauseOnLostFocus = false;
        GuiManager.get().setHqIngameBlur(true);
        if (SCREEN_BLUR) {
            RenderUtil2.blurActive = true;
            RenderUtil2.blurRadius = 20;
        }
        if (mc.level == null) {
            if (!worldRequested && mc.gui.screen() != null && mc.gui.overlay() == null) {
                worldRequested = true;
                openWorld(mc);
            }

            return;
        }

        if (mc.player == null) {
            return;
        }

        mc.player.setYRot(0.0F);
        mc.player.setXRot(25.0F);
        if (++ticksInWorld == 10 && mc.getSingleplayerServer() != null) {
            // A glowing armor stand: vanilla draws its silhouette into the entity outline target (R4 mask).
            double x = Math.floor(mc.player.getX()) + 5.5, y = Math.floor(mc.player.getY()), z = Math.floor(mc.player.getZ()) + 5.5;
            MinecraftServer server = mc.getSingleplayerServer();
            server.execute(() -> {
                ArmorStand stand = new ArmorStand(server.overworld(), x, y, z);
                stand.setGlowingTag(true);
                server.overworld().addFreshEntity(stand);
            });
        }

        if (ticksInWorld == 20) {
            // Every Sigma UI sound once (sounds.json): the log shows "unknown soundEvent" for any that is missing.
            for (int i = 0; i < SoundManager.VALID_SOUNDS.size(); i++) {
                String name = SoundManager.VALID_SOUNDS.get(i);
                mc.getSoundManager().playDelayed(SoundCompat.ui(
                        SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("sigma", "ui." + name)), 1.0F), i * 8);
            }
        }

        if (ticksInWorld == 100 && SCREENSHOT_PATH != null && !captured) {
            captured = true;
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(mc, image));
        }
    }

    /** Recreates the world every run: reopening it can stop on a confirmation screen. */
    private static void openWorld(Minecraft mc) {
        if (mc.getLevelSource().levelExists(WORLD_ID)) {
            try (LevelStorageSource.LevelStorageAccess access = mc.getLevelSource().createAccess(WORLD_ID)) {
                access.deleteLevel();
            } catch (IOException e) {
                LOGGER.error("Could not delete {}", WORLD_ID, e);
            }
        }

        LevelSettings settings = new LevelSettings(WORLD_ID, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD_ID, settings, SelectWorldScreen.TEST_OPTIONS, WorldPresets::createTestWorldDimensions, mc.gui.screen());
    }

    private static void save(Minecraft mc, NativeImage image) {
        try (image) {
            File file = new File(SCREENSHOT_PATH);
            Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
            image.writeToFile(file);
            LOGGER.info("World test screenshot saved to {}", file.getAbsolutePath());
        } catch (IOException e) {
            LOGGER.error("Could not save the world test screenshot", e);
        }

        mc.stop();
    }

    /** Drawn the way 1.16 modules draw in {@code EventRender3D}: camera-relative coordinates, raw GL. */
    private static void draw() {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled || mc.player == null || mc.level == null) {
            return;
        }

        Camera camera = mc.gameRenderer.mainCamera();
        Vec3 cam = camera.position();
        double bx = Math.floor(mc.player.getX()) + 0.5;
        double by = Math.floor(mc.player.getY());
        double bz = Math.floor(mc.player.getZ()) + 5.5;

        // Through walls (depth test off, the 1.16 default): box at alpha .14 drawn twice per face, plus wireframe.
        BoundingBox box = new BoundingBox(bx - 0.5 - cam.x, by - cam.y, bz - 0.5 - cam.z, bx + 0.5 - cam.x, by + 1.0 - cam.y, bz + 0.5 - cam.z);
        RenderUtil.render3DColoredBox(box, 0x2400A0FF);
        RenderUtil.renderWireframeBox(box, 0xFF00A0FF);

        // Depth tested against the level: half of it is under the ground, so only the top half shows.
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        AABB sunk = new AABB(bx + 2.0 - cam.x, by - 0.5 - cam.y, bz - 0.5 - cam.z, bx + 3.0 - cam.x, by + 0.5 - cam.y, bz + 0.5 - cam.z);
        RenderUtil.render3DColoredBox(sunk, 0x60FF5050);
        RenderUtil.renderWireframeBox(sunk, 1.0F, 0xFFFF5050);
        GL11.glDisable(GL11.GL_DEPTH_TEST);

        // Stencil outline as BoxOutlineESP: the box fills the mask, then a wide wireframe is drawn only outside it.
        BoundingBox outlined = new BoundingBox(bx - 3.0 - cam.x, by - cam.y, bz - 0.5 - cam.z, bx - 2.0 - cam.x, by + 1.0 - cam.y, bz + 0.5 - cam.z);
        RenderUtil.method11476();
        RenderUtil.render3DColoredBox(outlined, 0xFFFFFFFF);
        RenderUtil.method11477(Class2329.field15941);
        RenderUtil.renderWireframeBox(outlined, 6.0F, 0xFFFFD000);
        RenderUtil.method11478();
        TextureImpl.unbind();

        // Entity silhouette mask as Jello Shadow ESP: a halo around each glowing armor stand, drawn outside its silhouette.
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof ArmorStand) {
                RenderUtil.useEntityOutlineMask(Class2329.field15941);
                GL11.glPushMatrix();
                GL11.glTranslated(entity.getX() - cam.x, entity.getY() + entity.getBbHeight() / 2.0 - cam.y, entity.getZ() - cam.z);
                GL11.glRotatef(-camera.yRot(), 0.0F, 1.0F, 0.0F);
                GL11.glScalef(-0.02F, -0.02F, 0.02F);
                RenderUtil.drawRect(-30.0F, -62.0F, 30.0F, 62.0F, 0x9000FF80);
                GL11.glPopMatrix();
                RenderUtil.method11478();
            }
        }

        // Tracer: from a point in front of the eyes to the outlined box, smooth-shaded, GL_LINE_SMOOTH as Tracers.
        GL11.glShadeModel(GL11.GL_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(2.0F);
        Vec3 look = mc.player.getViewVector(1.0F);
        GL11.glBegin(GL11.GL_LINES);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glVertex3d(look.x, look.y, look.z);
        GL11.glColor4f(0.0F, 1.0F, 0.4F, 1.0F);
        GL11.glVertex3d(bx - 2.5 - cam.x, by + 0.5 - cam.y, bz - cam.z);
        GL11.glEnd();
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glEnable(GL11.GL_TEXTURE_2D);

        // Billboard above the box, as Nametags does it (modules unbind Slick's cached texture after other GL drawing).
        TextureImpl.unbind();
        GL11.glPushMatrix();
        GL11.glTranslated(bx - cam.x, by + 1.6 - cam.y, bz - cam.z);
        GL11.glRotatef(-camera.yRot(), 0.0F, 1.0F, 0.0F);
        GL11.glRotatef(camera.xRot(), 1.0F, 0.0F, 0.0F);
        GL11.glScalef(-0.02F, -0.02F, 0.02F);
        RenderUtil.drawRect(-60.0F, -14.0F, 60.0F, 14.0F, 0xC0202028);
        // drawRect ends with blend off and Slick text inherits it: enable it as Nametags does.
        GL11.glEnable(GL11.GL_BLEND);
        RenderUtil.drawString(ResourceRegistry.JelloLightFont20, -52.0F, -10.0F, "Sigma world mode → ✓ 日本", 0xFFFFFFFF);
        // R5: an item on the billboard, as Nametags' furnace tag draws its output item.
        RenderUtil.drawRect(64.0F, -14.0F, 96.0F, 14.0F, 0xC0202028);
        RenderUtil.drawItem(new ItemStack(Items.IRON_INGOT), 66, -12, 28, 24);
        GL11.glPopMatrix();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** HUD panel with the player model, as InfoHUD draws it (CR-M6-4). */
    private static void drawHud(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled || mc.player == null) {
            return;
        }

        SigmaFrame.begin(graphics, true);
        try {
            // HQ in-game blur under a panel, as TabGUI draws its background.
            BlurEngine.drawBlur(150, 300, 160, 120);
            RenderUtil.startScissor(150.0F, 300.0F, 160.0F, 120.0F);
            BlurEngine.endBlur();
            RenderUtil.restoreScissor();
            RenderUtil.drawRect(150.0F, 300.0F, 310.0F, 420.0F, 0x30FFFFFF);
            GL11.glEnable(GL11.GL_BLEND);
            RenderUtil.drawString(ResourceRegistry.JelloLightFont14, 156.0F, 304.0F, "HQ blur", 0xFFFFFFFF);

            // drawItem: 45 (NameTags), a block at 45, 32 (InfoHUD armour), an enchanted item (glint), 16, and one under a
            // scaled matrix.
            RenderUtil.drawRect(320.0F, 300.0F, 600.0F, 420.0F, 0x80202028);
            RenderUtil.drawItem(new ItemStack(Items.DIAMOND_SWORD), 330, 330, 45, 45);
            RenderUtil.drawItem(new ItemStack(Items.GRASS_BLOCK), 385, 330, 45, 45);
            RenderUtil.drawItem(new ItemStack(Items.IRON_CHESTPLATE), 440, 336, 32, 32);
            RenderUtil.drawItem(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE), 482, 336, 32, 32);
            RenderUtil.drawItem(new ItemStack(Items.CHEST), 524, 344, 16, 16);
            GL11.glPushMatrix();
            GL11.glTranslatef(550.0F, 330.0F, 0.0F);
            GL11.glScalef(2.5F, 2.5F, 1.0F);
            RenderUtil.drawItem(new ItemStack(Items.OAK_STAIRS), 0, 0, 16, 16);
            GL11.glPopMatrix();
            GL11.glEnable(GL11.GL_BLEND);
            RenderUtil.drawString(ResourceRegistry.JelloLightFont14, 326.0F, 304.0F, "drawItem", 0xFFFFFFFF);
            RenderUtil.drawRect(330.0F, 380.0F, 375.0F, 384.0F, 0xFFFF4040);

            RenderUtil.drawRect(10.0F, 300.0F, 130.0F, 470.0F, 0x80202028);
            RenderUtil.drawEntityOnScreen(70, 455, 75, mc.player);
            GL11.glEnable(GL11.GL_BLEND);
            RenderUtil.drawString(ResourceRegistry.JelloLightFont14, 16.0F, 304.0F, "drawEntityOnScreen", 0xFFFFFFFF);
        } finally {
            SigmaFrame.end();
        }
    }

    private static boolean isDev() {
        return FabricLoader.getInstance().isDevelopmentEnvironment();
    }
}
