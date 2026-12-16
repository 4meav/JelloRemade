package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.FriendManager;

import java.util.List;

/** {@code .friend add|remove|list|clear [name]}. The list includes Jello Network friends; the rest is this computer's. */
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
		return manager.getAllFriends();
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
		if (Client.getInstance().friendManager.isNetworkFriend(name)) {
			return "\"" + name + "\" is a Jello friend. Remove them from the friends list.";
		}
		return "\"" + name + "\" is not your friend :(.";
	}
}
