package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.managers.data.Manager;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Friend and enemy name lists (lower-cased), stored in config.json as {@code "friends"} and {@code "enemies"}.
 * <p><b>Naming trap fixed</b>: upstream {@code isFriend} checked the ENEMIES list and {@code isFriendPure} was the real
 * friend check. Here {@link #isFriend} is the friend check and {@link #isEnemy} the enemy check. When porting,
 * {@code isFriendPure(x)} → {@code isFriend(x)} and {@code isFriend(x)} → {@code isEnemy(x)} (KillAura's FriendSorter
 * prioritises enemies). Other renames: {@code method27001..27008} → add/get/remove/clear Friend(s)/Enem(y/ies).
 * <p>Pick-block on an entity toggles friend status (upstream {@code onKeyPress}); lane D adds that handler once F1's
 * events are on main, using {@code mc.crosshairPickEntity} and {@code mc.options.keyPickItem}.
 */
public class FriendManager extends Manager {
	public List<String> pureTextFriends = new CopyOnWriteArrayList<>();
	public List<String> enemies = new CopyOnWriteArrayList<>();
	private JsonObject config;

	/** TODO(D): super.init() + loadFrom(Client.getInstance().config) once F1's Client is on main. */
	@Override
	public void init() {
		super.init();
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
		return this.pureTextFriends.contains(name.toLowerCase(Locale.ROOT));
	}

	public boolean isEnemy(Entity entity) {
		return this.isEnemy(entity.getName().getString());
	}

	public boolean isEnemy(String name) {
		return this.enemies.contains(name.toLowerCase(Locale.ROOT));
	}

	/** Was {@code method27001}. False if already a friend. */
	public boolean addFriend(String name) {
		if (this.isFriend(name)) {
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
