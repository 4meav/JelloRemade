package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.managers.FriendManager;

import java.util.List;

/** {@code .friend add|remove|list|clear [name]}. */
public class Friend extends NameListCommand {
	public Friend() {
		super("friend", "friends", "Manage friends", "friends", "f");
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
		return manager.getFriends();
	}

	@Override
	protected boolean clear(FriendManager manager) {
		return manager.clearFriends();
	}

	@Override
	protected String emptyMessage() {
		return "You have no friends :(";
	}

	@Override
	protected String notListedMessage(String name) {
		return "\"" + name + "\" is not your friend :(.";
	}
}
