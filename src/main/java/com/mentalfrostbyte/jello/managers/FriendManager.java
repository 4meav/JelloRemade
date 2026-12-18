package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.entity.Entity;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Friend and enemy name lists (lower-cased), stored in config.json as {@code "friends"} and {@code "enemies"}.
 * <p><b>Naming trap fixed</b>: upstream {@code isFriend} checked the ENEMIES list and {@code isFriendPure} was the real
 * friend check. Here {@link #isFriend} is the friend check and {@link #isEnemy} the enemy check. When porting,
 * {@code isFriendPure(x)} → {@code isFriend(x)} and {@code isFriend(x)} → {@code isEnemy(x)} (KillAura's FriendSorter
 * prioritises enemies). Other renames: {@code method27001..27008} → add/get/remove/clear Friend(s)/Enem(y/ies).
 * <p>Pick-block on an entity toggles friend status ({@link #onKeyPress}).
 */
public class FriendManager extends Manager implements MinecraftUtil {
	public List<String> pureTextFriends = new CopyOnWriteArrayList<>();
	public List<String> enemies = new CopyOnWriteArrayList<>();
	/** Jello Network friends (lower-cased) while signed in. They count as friends and are never saved here. */
	private volatile Set<String> networkFriends = Set.of();
	private JsonObject config;

	/** Registers the pick-block handler and loads the lists from the client's config.json. */
	@Override
	public void init() {
		super.init();
		this.loadFrom(Client.getInstance().config);
	}

	/**
	 * Pick-block (middle click by default) on an entity toggles it as a friend, as upstream {@code onKeyPress}. Key
	 * repeats are ignored, so holding a keyboard-bound pick key toggles once.
	 */
	@EventTarget
	public void onKeyPress(EventKeyPress event) {
		Entity target = mc.crosshairPickEntity;
		if (event.isPressed() || target == null || !mc.options.keyPickItem.matches(toInputKey(event.getKey()))) {
			return;
		}

		String name = target.getName().getString();
		CommandManager commands = Client.getInstance().commandManager;
		commands.resetPrefix();
		if (this.isNetworkFriend(name) && !this.pureTextFriends.contains(name.toLowerCase(Locale.ROOT))) {
			MinecraftUtil.addChatMessage(commands.getPrefix() + " " + JelloText.t("notify.friend.network", "{0} is your friend on Jello.", name));
		} else if (this.isFriend(name)) {
			this.removeFriend(name);
			MinecraftUtil.addChatMessage(commands.getPrefix() + " " + JelloText.t("notify.friend.removed", "{0} is no longer your friend.", name));
		} else {
			this.addFriend(name);
			MinecraftUtil.addChatMessage(commands.getPrefix() + " " + JelloText.t("notify.friend.added", "{0} is now your friend.", name));
		}
	}

	/** EventKeyPress codes: mouse buttons are 0-7, keyboard keys are GLFW key codes (32 and up). */
	private static InputConstants.Key toInputKey(int code) {
		return code < 8 ? InputConstants.Type.MOUSE.getOrCreate(code) : InputConstants.Type.KEYBOARD.getOrCreate(code);
	}

	/** Reads {@code friends}/{@code enemies} from config.json and remembers the object for saves. */
	public void loadFrom(JsonObject config) {
		this.config = config;
		this.pureTextFriends.clear();
		this.enemies.clear();
		readNames(config, "friends", this.pureTextFriends);
		readNames(config, "enemies", this.enemies);
	}

	public boolean isFriend(Entity entity) {
		return this.isFriend(entity.getName().getString());
	}

	public boolean isFriend(String name) {
		return this.pureTextFriends.contains(name.toLowerCase(Locale.ROOT)) || this.isNetworkFriend(name);
	}

	public boolean isNetworkFriend(String name) {
		return this.networkFriends.contains(name.toLowerCase(Locale.ROOT));
	}

	/** The names must be lower-cased. */
	public void setNetworkFriends(Set<String> names) {
		this.networkFriends = Set.copyOf(names);
	}

	/** This computer's list followed by the Network friends it does not name. */
	public List<String> getAllFriends() {
		List<String> all = new ArrayList<>(this.pureTextFriends);
		this.networkFriends.stream().filter(name -> !this.pureTextFriends.contains(name)).sorted().forEach(all::add);
		return all;
	}

	public boolean isEnemy(Entity entity) {
		return this.isEnemy(entity.getName().getString());
	}

	public boolean isEnemy(String name) {
		return this.enemies.contains(name.toLowerCase(Locale.ROOT));
	}

	/** Was {@code method27001}. False if already on this computer's list. */
	public boolean addFriend(String name) {
		if (this.pureTextFriends.contains(name.toLowerCase(Locale.ROOT))) {
			return false;
		}
		this.pureTextFriends.add(name.toLowerCase(Locale.ROOT));
		this.saveFriends();
		return true;
	}

	/** Was {@code method27002}. False if already an enemy. */
	public boolean addEnemy(String name) {
		if (this.isEnemy(name)) {
			return false;
		}
		this.enemies.add(name.toLowerCase(Locale.ROOT));
		this.saveEnemies();
		return true;
	}

	/** Was {@code method27003}. */
	public List<String> getFriends() {
		return this.pureTextFriends;
	}

	/** Was {@code method27004}. */
	public List<String> getEnemies() {
		return this.enemies;
	}

	/** Was {@code method27005}. */
	public boolean removeFriend(String name) {
		boolean removed = this.pureTextFriends.remove(name.toLowerCase(Locale.ROOT));
		if (removed) {
			this.saveFriends();
		}
		return removed;
	}

	/** Was {@code method27006}. */
	public boolean removeEnemy(String name) {
		boolean removed = this.enemies.remove(name.toLowerCase(Locale.ROOT));
		if (removed) {
			this.saveEnemies();
		}
		return removed;
	}

	/** Was {@code method27007}. False if the list was already empty. */
	public boolean clearFriends() {
		if (this.pureTextFriends.isEmpty()) {
			return false;
		}
		this.pureTextFriends.clear();
		this.saveFriends();
		return true;
	}

	/** Was {@code method27008}. False if the list was already empty. */
	public boolean clearEnemies() {
		if (this.enemies.isEmpty()) {
			return false;
		}
		this.enemies.clear();
		this.saveEnemies();
		return true;
	}

	/** Writes {@code "friends"} into the in-memory config (persisted by the client's config save). */
	public void saveFriends() {
		writeNames("friends", this.pureTextFriends);
	}

	/** Writes {@code "enemies"} into the in-memory config (persisted by the client's config save). */
	public void saveEnemies() {
		writeNames("enemies", this.enemies);
	}

	private void writeNames(String key, List<String> names) {
		if (this.config == null) {
			return;
		}
		JsonArray array = new JsonArray();
		names.forEach(array::add);
		this.config.add(key, array);
	}

	private static void readNames(JsonObject config, String key, List<String> into) {
		if (config == null || !config.has(key) || !config.get(key).isJsonArray()) {
			return;
		}
		for (JsonElement element : config.getAsJsonArray(key)) {
			if (element.isJsonPrimitive()) {
				into.add(element.getAsString().toLowerCase(Locale.ROOT));
			}
		}
	}
}
