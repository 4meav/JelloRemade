package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.managers.FriendManager;

import java.util.List;

/** {@code .enemy add|remove|list|clear [name]}: the targets KillAura sorts first. */
public class Enemy extends NameListCommand {
	public Enemy() {
		super("enemy", "enemies", "Manage enemies", "enemies", "target");
	}

	@Override
	protected boolean add(FriendManager manager, String name) {
		return manager.addEnemy(name);
	}

	@Override
	protected boolean remove(FriendManager manager, String name) {
		return manager.removeEnemy(name);
	}

	@Override
	protected List<String> list(FriendManager manager) {
		return manager.getEnemies();
	}

	@Override
	protected boolean clear(FriendManager manager) {
		return manager.clearEnemies();
	}

	@Override
	protected String emptyMessage() {
		return "You have no enemies.";
	}

	@Override
	protected String notListedMessage(String name) {
		return "\"" + name + "\" is not your enemy.";
	}
}
