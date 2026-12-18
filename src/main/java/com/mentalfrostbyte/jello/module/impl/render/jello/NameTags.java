package com.mentalfrostbyte.jello.module.impl.render.jello;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.ui6.world.WorldLabels;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderWorldLabels;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderNameTag;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.FriendManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.jello.esp.util.Class8781;
import com.mentalfrostbyte.jello.module.impl.render.jello.nametags.FurnaceTracker;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.player.combat.CombatUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetDataPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;
import team.sdhq.eventBus.annotations.EventTarget;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map.Entry;
import java.util.UUID;

/**
 * Jello NameTags, its 1.16 name ("Nametags", the Meteor spelling it had for a while, is a legacy name, so configs saved
 * under it still load). Jello-only.
 * <p>
 * Ported verbatim on lane B's world mode, then drawn on UI 6 in screen space ({@code WorldLabels}).
 * Changes for 26.x:
 * <ul>
 *     <li>the vanilla tag is hidden through {@code EventRenderNameTag} only; 1.16 also forced the synced
 *     {@code CUSTOM_NAME_VISIBLE} flag to false every frame, which 26.x ignores client-side;</li>
 *     <li>"Mob Owners" names come from the tab list (owners who are online) instead of the third-party
 *     {@code api.ashcon.app} lookup (research 03 §9);</li>
 *     <li>the furnace panel no longer predicts the smelt result (no client recipes on 26.x), see
 *     {@link FurnaceTracker}; blast furnaces and smokers are tracked too;</li>
 *     <li>friends / enemies use D's fixed names: old {@code isFriendPure} → {@code isFriend}, old {@code isFriend} →
 *     {@code isEnemy}.</li>
 *     <li>new "Items" setting (07 Meteor parity, default off): held items and armour in a row above the tag.</li>
 * </ul>
 */
public class NameTags extends Module {
    public static final HashMap<String, Texture> field24003 = new HashMap<>();

    static {
        field24003.put("Tomygaims", Resources.tomyPNG);
        field24003.put("Andro24", Resources.androPNG);
        field24003.put("Gretorm", Resources.lpPNG);
        field24003.put("Flyinqq", Resources.codyPNG);
        field24003.put("cxbot", Resources.cxPNG);
    }

    public int backgroundColor = RenderUtil.applyAlpha(
            RenderUtil.method17690(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor(), 75.0F), 0.5F);
    public final HashMap<BlockPos, FurnaceTracker> furnaceTrackers = new HashMap<>();
    public BlockPos currentBlockPos;
    public final List<Entity> entities = new ArrayList<>();
    public boolean trackFurnaces = false;

    public NameTags() {
        super(ModuleCategory.RENDER, "NameTags", "Render better name tags");
        this.addLegacyName("Nametags");
        this.registerSetting(new BooleanSetting("Magnify", "Scales nametags to keep them readable", true));
        this.registerSetting(new BooleanSetting("Furnaces", "Shows furnaces info once open", true));
        this.registerSetting(new BooleanSetting("Mob Owners", "Shows mob owners", true));
        // New in the port (07 Meteor parity): off by default, so the default look is the old one.
        this.registerSetting(new BooleanSetting("Items", "Shows held items and armour above the tag", false));
        this.setAvailableOnClassic(false);
    }

    @Override
    public void onDisable() {
        this.entities.clear();
        this.furnaceTrackers.clear();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.level == null || mc.player == null) {
            return;
        }
        this.trackFurnaces = this.getBooleanValueFromSettingName("Furnaces");
        if (!this.trackFurnaces) {
            this.furnaceTrackers.clear();
        } else {
            Iterator<Entry<BlockPos, FurnaceTracker>> iterator = this.furnaceTrackers.entrySet().iterator();
            while (iterator.hasNext()) {
                Entry<BlockPos, FurnaceTracker> entry = iterator.next();
                if (!(mc.level.getBlockState(entry.getKey()).getBlock() instanceof AbstractFurnaceBlock)) {
                    iterator.remove();
                } else {
                    entry.getValue().updateSmelting();
                }
            }
        }

        this.entities.clear();
        for (Player player : BlockUtil.sortPlayersFarthestFirst(CombatUtil.getAllPlayersInWorld())) {
            if (player != mc.player && !isLocalCopy(player) && !player.isInvisible() && !EspTargets.isBot(player)) {
                this.entities.add(player);
            }
        }
    }

    /** Freecam / Blink style client-side copies of the local player (old: {@code Freecam.player}, {@code Blink.clientPlayerEntity}). */
    private static boolean isLocalCopy(Player player) {
        return player instanceof RemotePlayer && player.getUUID().equals(mc.player.getUUID());
    }

    @EventTarget
    public void onSendPacket(EventSendPacket event) {
        if (event.getPacket() instanceof ServerboundUseItemOnPacket packet && mc.level != null) {
            BlockPos pos = packet.hitResult().getBlockPos();
            if (mc.level.getBlockState(pos).getBlock() instanceof AbstractFurnaceBlock) {
                this.currentBlockPos = pos;
            }
        }
    }

    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        // Netty thread (plan D8 keeps the old semantics): only touch our own maps here.
        if (event.getPacket() instanceof ClientboundOpenScreenPacket packet) {
            MenuType<?> type = packet.getType();
            if ((type == MenuType.FURNACE || type == MenuType.BLAST_FURNACE || type == MenuType.SMOKER)
                    && this.currentBlockPos != null && this.trackFurnaces) {
                this.furnaceTrackers.put(this.currentBlockPos, new FurnaceTracker(packet.getContainerId()));
            }
        }

        if (event.getPacket() instanceof ClientboundContainerSetSlotPacket packet) {
            FurnaceTracker tracker = this.getFurnaceTrackerByWindowId(packet.getContainerId());
            if (tracker != null) {
                tracker.setSlot(packet.getSlot(), packet.getItem());
            }
        }

        if (event.getPacket() instanceof ClientboundContainerSetContentPacket packet) {
            FurnaceTracker tracker = this.getFurnaceTrackerByWindowId(packet.containerId());
            if (tracker != null) {
                for (int slot = 0; slot < Math.min(3, packet.items().size()); slot++) {
                    tracker.setSlot(slot, packet.items().get(slot));
                }
            }
        }

        if (event.getPacket() instanceof ClientboundContainerSetDataPacket packet) {
            FurnaceTracker tracker = this.getFurnaceTrackerByWindowId(packet.getContainerId());
            if (tracker != null) {
                tracker.setData(packet.getId(), packet.getValue());
            }
        }
    }

    public FurnaceTracker getFurnaceTrackerByWindowId(int windowId) {
        for (FurnaceTracker tracker : this.furnaceTrackers.values()) {
            if (tracker.windowId == windowId) {
                return tracker;
            }
        }
        return null;
    }

    @EventTarget
    public void onLabels(EventRenderWorldLabels event) {
        if (mc.level == null || mc.player == null) {
            return;
        }
        boolean magnify = this.getBooleanValueFromSettingName("Magnify");

        for (Entity entity : this.entities) {
            float scale = 1.0F;
            if (magnify) {
                scale = (float) Math.max(1.0, Math.sqrt(PositionUtil.calculateDistanceSquared(entity) / 30.0));
            }
            PositionUtil.Vector3d pos = PositionUtil.getEntityPosition(entity);
            this.drawNametag(event.labels, pos.x, pos.y + (double) entity.getBbHeight(), pos.z, entity, scale, null);
        }

        for (Entry<BlockPos, FurnaceTracker> entry : this.furnaceTrackers.entrySet()) {
            float scale = 1.0F;
            if (magnify) {
                scale = (float) Math.max(0.8F, Math.sqrt(PositionUtil.calculateDistanceSquared(entry.getKey()) / 30.0));
            }
            this.drawFurnaceNametag(event.labels, entry.getKey(), entry.getValue(), scale);
        }

        if (this.getBooleanValueFromSettingName("Mob Owners")) {
            for (Entity entity : mc.level.entitiesForRendering()) {
                String owner = ownerName(entity);
                if (owner != null) {
                    float scale = 1.0F;
                    if (magnify) {
                        scale = (float) Math.max(1.0, Math.sqrt(PositionUtil.calculateDistanceSquared(entity) / 30.0));
                    }
                    PositionUtil.Vector3d pos = PositionUtil.getEntityPosition(entity);
                    this.drawNametag(event.labels, pos.x, pos.y + (double) entity.getBbHeight(), pos.z, entity, scale, owner);
                }
            }
        }
    }

    /** Owner name for tamed animals and horses, from the tab list; null when there is none or the owner is offline. */
    private static String ownerName(Entity entity) {
        if (!(entity instanceof OwnableEntity ownable) || !(entity instanceof LivingEntity) || mc.getConnection() == null) {
            return null;
        }
        EntityReference<LivingEntity> reference = ownable.getOwnerReference();
        if (reference == null) {
            return null;
        }
        UUID uuid = reference.getUUID();
        PlayerInfo info = mc.getConnection().getPlayerInfo(uuid);
        return info == null ? null : info.getProfile().name();
    }

    private void drawFurnaceNametag(WorldLabels labels, BlockPos furnacePos, FurnaceTracker furnace, float scale) {
        labels.billboard(furnacePos.getX() + 0.5, furnacePos.getY() + 1.0 + 0.6F - 0.33333334F * (1.0F - scale),
                furnacePos.getZ() + 0.5, 0.008F * scale, () -> this.furnacePanel(furnace));
    }

    /** The furnace panel, centred on the origin. */
    private void furnacePanel(FurnaceTracker furnace) {
        TrueTypeFont font = ResourceRegistry.JelloLightFont25;
        float smeltingProgress = furnace.smeltProgress == 0.0F ? 0.0F : Math.min(furnace.smeltTime / furnace.smeltProgress, 1.0F);
        float cooldownProgress = furnace.cooldown == 0 ? 0.0F : Math.min((float) furnace.smeltDelay / (float) furnace.cooldown, 1.0F);
        int padding = 14;
        ItemStack outputItem = furnace.refreshOutput();
        int nameplateWidth = outputItem != null
                ? Math.max(GuiUx.width(ResourceRegistry.JelloLightFont20, outputItem.getHoverName().getString()), 50)
                : 37;

        int boxWidth = 51 + nameplateWidth + padding * 2;
        int boxHeight = 85 + padding * 2;
        int text = ClientColors.LIGHT_GREYISH_BLUE.getColor();

        GL11.glTranslated(-boxWidth / 2, -boxHeight / 2, 0.0);

        WorldLabels.panel(0.0F, 0.0F, boxWidth, boxHeight, this.backgroundColor, 20.0F);
        GuiUx.text(font, padding, padding - 5, JelloText.t("modtext.nametags.furnace", "Furnace"), text);
        if (outputItem == null) {
            GuiUx.text(ResourceRegistry.JelloLightFont20, padding + 15, padding + 40, JelloText.t("modtext.nametags.empty", "Empty"), RenderUtil.applyAlpha(text, 0.6F));
        } else {
            WorldLabels.icon(outputItem, padding, padding + 27, 45.0F);
            GuiUx.text(ResourceRegistry.JelloLightFont20, padding + 51, 40.0F, outputItem.getHoverName().getString(), text);
            GuiUx.text(ResourceRegistry.JelloLightFont14, padding + 51, 62.0F, JelloText.t("modtext.nametags.count", "Count: {0}", outputItem.getCount()), text);
        }

        WorldLabels.bar(0.0F, boxHeight - 12.0F, boxWidth, 6.0F, cooldownProgress, RenderUtil.applyAlpha(-106750, 0.3F));
        WorldLabels.bar(0.0F, boxHeight - 6.0F, boxWidth, 6.0F, smeltingProgress, RenderUtil.applyAlpha(text, 0.75F));
    }

    private void drawNametag(WorldLabels labels, double x, double y, double z, Entity entity, float scale, String nameOverride) {
        if (!(entity instanceof LivingEntity living)) {
            return;
        }
        String shown = nameOverride == null ? entity.getName().getString().replaceAll("§.", "") : nameOverride;
        Module nameProtect = Client.getInstance().moduleManager.getModuleByName("NameProtect");
        if (nameProtect != null && nameProtect.isEnabled() && shown.equals(mc.getUser().getName())) {
            shown = nameProtect.getStringSettingValueByName("Username");
        }

        if (shown.isEmpty()) {
            return;
        }

        String name = shown;
        labels.billboard(x, y + 0.6F - 0.33333334F * (1.0F - scale), z, 0.009F * scale, () -> this.namePanel(living, name));
    }

    /** A living entity's tag, its name's centre on x = 0. */
    private void namePanel(LivingEntity living, String name) {
        TrueTypeFont font = ResourceRegistry.JelloLightFont25;
        String health = (float) Math.round(living.getHealth() * 10.0F) / 10.0F + "";
        float healthFraction = Math.min(living.getHealth() / living.getMaxHealth(), 1.0F);
        int text = ClientColors.LIGHT_GREYISH_BLUE.getColor();

        int background = this.backgroundColor;
        FriendManager friends = Client.getInstance().friendManager;
        if (friends != null) {
            if (friends.isFriend(living)) {
                background = RenderUtil.applyAlpha(-16171506, 0.5F);
            } else if (friends.isEnemy(living)) {
                background = RenderUtil.applyAlpha(-6750208, 0.5F);
            }
        }

        int strip = RenderUtil.applyAlpha(!(living instanceof Player player)
                ? text
                : new Color(Class8781.method31663(player)).getRGB(), 0.5F);
        int halfWidth = GuiUx.width(font, name) / 2;
        int height = font.getHeight() + 27;
        if (!field24003.containsKey(name)) {
            WorldLabels.panel(-halfWidth - 10, -25.0F, halfWidth * 2 + 20, height, background, 20.0F);
        } else {
            // a few names carry a picture to their left; the panel stays square against it
            int rainbow = Color.getHSBColor((float) (System.currentTimeMillis() % 10000L) / 10000.0F, 0.5F, 1.0F).getRGB();
            GuiUx.pixels(-halfWidth - 10 - 31, -25.0F, height, height, field24003.get(name), RenderUtil.applyAlpha(rainbow, 0.7F));
            GuiUx.image(-halfWidth - 10 - 31 + height, -25.0F, 14.0F, height, Resources.shadowRightPNG,
                    RenderUtil.applyAlpha(text, 0.6F));
            GuiUx.shadow(-halfWidth - 10 - 31, -25.0F, halfWidth * 2 + 20 + 31 + 27, height, 20.0F, 0.5F);
            GL11.glTranslatef(27.0F, 0.0F, 0.0F);
            GuiUx.box(-halfWidth - 10, -25.0F, halfWidth * 2 + 20, height, background);
        }

        float hurt = living.hurtTime / 3.0F;
        WorldLabels.bar(-halfWidth - 10, font.getHeight() - 1 - hurt, halfWidth * 2 + 20, 3.0F + hurt, healthFraction, strip);

        if (this.getBooleanValueFromSettingName("Items")) {
            drawItemRow(living);
        }

        GL11.glTranslated(-halfWidth, 0.0, 0.0);
        String healthLabel = JelloText.t("modtext.nametags.health", "Health: ");
        if (GuiUx.width(ResourceRegistry.JelloLightFont14, JelloText.t("modtext.nametags.healthSample", "Health: 20.0")) > GuiUx.width(font, name)) {
            healthLabel = JelloText.t("modtext.nametags.healthShort", "H: ");
        }

        GuiUx.text(font, 0.0F, -20.0F, name, text);
        GuiUx.text(ResourceRegistry.JelloLightFont14, 0.0F, 10.0F, healthLabel + health, text);
    }

    /** Main hand, armour from the helmet down, then off hand: the order Meteor's item row uses. */
    private static final EquipmentSlot[] ITEM_ROW = {EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST,
            EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND};
    private static final int ITEM_SIZE = 28;
    private static final int ITEM_GAP = 4;

    /** New in the port: the entity's non-empty {@link #ITEM_ROW} items, centred in a row just above the tag's box. */
    private static void drawItemRow(LivingEntity living) {
        List<ItemStack> items = new ArrayList<>();
        for (EquipmentSlot slot : ITEM_ROW) {
            ItemStack stack = living.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                items.add(stack);
            }
        }
        int x = -(items.size() * (ITEM_SIZE + ITEM_GAP) - ITEM_GAP) / 2;
        for (ItemStack stack : items) {
            WorldLabels.icon(stack, x, -25 - ITEM_GAP - ITEM_SIZE, ITEM_SIZE);
            x += ITEM_SIZE + ITEM_GAP;
        }
    }

    /** Hide the vanilla tag of every entity we draw our own for. */
    @EventTarget
    public void onRenderNameTag(EventRenderNameTag event) {
        Entity entity = event.getEntity();
        if (entity instanceof Player
                || this.getBooleanValueFromSettingName("Mob Owners") && ownerName(entity) != null) {
            event.cancelled = true;
        }
    }
}
