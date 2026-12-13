package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mojang.datafixers.util.Pair;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.util.BufferedImageUtil;
import team.sdhq.eventBus.annotations.EventTarget;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.util.UUID;

/**
 * 1.16 Murderer: in Hypixel Murder Mystery, the player who is seen holding a sword is the murderer. Shows their name and
 * face bottom right, in the 1.16 layout.
 * <p>Port notes:
 * <ul>
 * <li>Equipment packets arrive on the Netty thread; the entity is looked up on the main thread.</li>
 * <li>Upstream downloaded the face from crafatar on a raw thread and made the GL texture there, without a GL context,
 * so it usually failed. Now the download runs on a daemon thread and the texture is made on the render thread (as the
 * alt list does); the default head shows until it arrives.</li>
 * <li>"Chat Message" was a no-op upstream (its public chat line was commented out). It now writes a client-side chat
 * line that only you see.</li>
 * <li>Upstream only reset on respawn packets; a world change resets too.</li>
 * </ul>
 */
public class Murderer extends Module {
	private volatile String murdererName = "";
	private volatile boolean foundMurderer;
	private volatile BufferedImage pendingHead;
	private Texture murdererHead;
	private UUID headFor;

	public Murderer() {
		super(ModuleCategory.MISC, "Murderer", "Detects murderer in murder mystery minigame on hypixel");
		this.registerSetting(new BooleanSetting("GUI", "Shows a GUI with info on the murderer", true));
		this.registerSetting(new BooleanSetting("Chat Message", "Sends a message with the murderer's name", true));
	}

	@Override
	public void onDisable() {
		this.reset();
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.reset();
	}

	@EventTarget
	public void onReceive(EventReceivePacket event) {
		if (event.packet instanceof ClientboundRespawnPacket) {
			this.foundMurderer = false;
		} else if (event.packet instanceof ClientboundSetEquipmentPacket packet && holdsSword(packet)) {
			mc.execute(() -> this.onSword(packet.getEntity()));
		}
	}

	private static boolean holdsSword(ClientboundSetEquipmentPacket packet) {
		for (Pair<EquipmentSlot, ItemStack> pair : packet.getSlots()) {
			if (pair.getSecond() != null && pair.getSecond().is(ItemTags.SWORDS)) {
				return true;
			}
		}
		return false;
	}

	private void onSword(int entityId) {
		if (!this.isEnabled() || mc.level == null || mc.player == null) {
			return;
		}
		Entity entity = mc.level.getEntity(entityId);
		if (!(entity instanceof Player player) || player == mc.player) {
			return;
		}
		String name = player.getName().getString();
		if (!this.foundMurderer || !name.equalsIgnoreCase(this.murdererName)) {
			this.murdererName = name;
			this.foundMurderer = true;
			if (this.getBooleanValueFromSettingName("Chat Message")) {
				MinecraftUtil.addChatMessage("Murderer is " + name + ", detected by Jello client");
			}
			this.requestHead(player.getUUID());
		}
	}

	private void requestHead(UUID uuid) {
		if (uuid.equals(this.headFor)) {
			return;
		}
		this.headFor = uuid;
		this.releaseHead();
		this.pendingHead = null;
		String url = "https://crafatar.com/avatars/" + uuid.toString().replace("-", "") + "?size=48";
		Thread download = new Thread(() -> {
			try {
				BufferedImage image = ImageIO.read(URI.create(url).toURL());
				if (uuid.equals(this.headFor)) {
					this.pendingHead = image;
				}
			} catch (IOException | IllegalArgumentException ignored) {
				// Offline or unknown: the default head stays.
			}
		}, "Sigma murderer head");
		download.setDaemon(true);
		download.start();
	}

	@EventTarget
	public void onRender(EventRender2DOffset event) {
		if (!this.foundMurderer || mc.player == null || HudState.isHudHidden() || !this.getBooleanValueFromSettingName("GUI")) {
			return;
		}
		BufferedImage image = this.pendingHead;
		if (image != null) {
			this.pendingHead = null;
			try {
				this.releaseHead();
				this.murdererHead = BufferedImageUtil.getTexture("murderer", image);
			} catch (IOException ignored) {
				// Keep the default head.
			}
		}

		TrueTypeFont font = ResourceRegistry.JelloLightFont20;
		String name = this.murdererName;
		int width = HudState.width();
		int height = HudState.height();
		int nameWidth = font.getWidth(name);
		RenderUtil.drawRoundedRect((float) (width - nameWidth - 90), (float) (height - 130), (float) (width - 10), (float) (height - 10), 1342177280);
		RenderUtil.drawImage((float) (width - nameWidth - 80), (float) (height - 120), 50.0F, 100.0F,
			this.murdererHead != null ? this.murdererHead : Resources.head);
		RenderUtil.drawString(font, (float) (width - nameWidth - 20), (float) (height - font.getHeight(name) - 60), name, -1);
	}

	private void reset() {
		this.foundMurderer = false;
		this.murdererName = "";
		this.headFor = null;
		this.pendingHead = null;
		this.releaseHead();
	}

	/** Main (render) thread only. */
	private void releaseHead() {
		if (this.murdererHead != null) {
			this.murdererHead.release();
			this.murdererHead = null;
		}
	}
}
