package com.mentalfrostbyte.jello.managers.util.account.microsoft;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;

import java.util.Date;

/** A ban an account received on a server, stored in {@code alts.json} as {@code {"server": ip, "until": millis}}. */
public class Ban {
	/**
	 * {@code until == 1} in {@code alts.json} (old files) loads as this value, which the alt manager shows as
	 * "Compromised ban (unbannable)!" ({@code BanListener}'s compromised-account kick); {@code Long.MAX_VALUE} is
	 * "Permanently banned!". Same as upstream.
	 */
	public static final long COMPROMISED = Long.MAX_VALUE - 1;

	private final String serverIP;
	private final Date date;

	public Ban(String serverIP, Date date) {
		this.serverIP = serverIP;
		this.date = date;
	}

	public Ban(JsonObject json) {
		long bannedUntil = json.get("until").getAsLong();
		if (bannedUntil == 1L) {
			bannedUntil = COMPROMISED;
		}
		this.serverIP = json.get("server").getAsString();
		this.date = new Date(bannedUntil);
	}

	public JsonObject asJSONObject() {
		JsonObject json = new JsonObject();
		json.addProperty("server", this.serverIP);
		json.addProperty("until", this.date.getTime());
		return json;
	}

	public String getServerIP() {
		return this.serverIP;
	}

	public Date getDate() {
		return this.date;
	}

	/** The saved server entry with this ban's address, or null. Reads {@code servers.dat}. */
	public ServerData getServer() {
		ServerList servers = new ServerList(Minecraft.getInstance());
		servers.load();
		for (int i = 0; i < servers.size(); i++) {
			ServerData server = servers.get(i);
			if (server.ip.equals(this.serverIP)) {
				return server;
			}
		}
		return null;
	}
}
