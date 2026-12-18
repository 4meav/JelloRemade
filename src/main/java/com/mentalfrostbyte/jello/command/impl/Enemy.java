package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.FriendManager;

import java.util.List;

/** {@code .enemy add|remove|list|clear [name]}: the targets KillAura sorts first. */
public class Enemy extends NameListCommand {
	public Enemy() {
		super("enemy", () -> JelloText.t("command.enemy.desc", "Manage enemies"), "enemies", "target");
	}

	@Override
	protected String addedMessage(String name) {
		return JelloText.t("command.enemy.added", "\"{0}\" is now your enemy.", name);
	}

	@Override
	protected String alreadyMessage(String name) {
		return JelloText.t("command.enemy.already", "\"{0}\" is already your enemy.", name);
	}

	@Override
	protected String removedMessage(String name) {
		return JelloText.t("command.enemy.removed", "\"{0}\" is no longer your enemy.", name);
	}

	@Override
	protected String listTitle(int count) {
		return JelloText.t("command.enemy.list", "Enemies : ({0})", count);
	}

	@Override
	protected String clearedMessage() {
		return JelloText.t("command.enemy.cleared", "Cleared all your enemies.");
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
		return JelloText.t("command.enemy.empty", "You have no enemies.");
	}

	@Override
	protected String notListedMessage(String name) {
		return JelloText.t("command.enemy.notListed", "\"{0}\" is not your enemy.", name);
	}
}
