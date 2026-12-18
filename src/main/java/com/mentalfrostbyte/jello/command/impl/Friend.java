package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.FriendManager;

import java.util.List;

/** {@code .friend add|remove|list|clear [name]}. The list includes Jello Network friends; the rest is this computer's. */
public class Friend extends NameListCommand {
	public Friend() {
		super("friend", () -> JelloText.t("command.friend.desc", "Manage friends"), "friends", "f");
	}

	@Override
	protected String addedMessage(String name) {
		return JelloText.t("command.friend.added", "\"{0}\" is now your friend.", name);
	}

	@Override
	protected String alreadyMessage(String name) {
		return JelloText.t("command.friend.already", "\"{0}\" is already your friend.", name);
	}

	@Override
	protected String removedMessage(String name) {
		return JelloText.t("command.friend.removed", "\"{0}\" is no longer your friend.", name);
	}

	@Override
	protected String listTitle(int count) {
		return JelloText.t("command.friend.list", "Friends : ({0})", count);
	}

	@Override
	protected String clearedMessage() {
		return JelloText.t("command.friend.cleared", "Cleared all your friends.");
	}

	@Override
	protected boolean add(FriendManager manager, String name) {
		return manager.addFriend(name);
	}

	@Override
	protected boolean remove(FriendManager manager, String name) {
		return manager.removeFriend(name);
	}

	@Override
	protected List<String> list(FriendManager manager) {
		return manager.getAllFriends();
	}

	@Override
	protected boolean clear(FriendManager manager) {
		return manager.clearFriends();
	}

	@Override
	protected String emptyMessage() {
		return JelloText.t("command.friend.empty", "You have no friends :(");
	}

	@Override
	protected String notListedMessage(String name) {
		if (Client.getInstance().friendManager.isNetworkFriend(name)) {
			return JelloText.t("command.friend.networkFriend", "\"{0}\" is a Jello friend. Remove them from the friends list.", name);
		}
		return JelloText.t("command.friend.notListed", "\"{0}\" is not your friend :(.", name);
	}
}
