package com.mentalfrostbyte.jello.managers.util.account.microsoft;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.User;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * An entry of {@code sigma5/alts.json}. The JSON format is unchanged, so old files load: {@code password} and
 * {@code token} are Base64 (not encryption), {@code skin} is a Base64 PNG.
 * <p>Lane C2 owns authentication in Phase 1. TODO(C2):
 * <ul>
 *   <li>{@link #login()}: Microsoft login (upstream: OpenAuth {@code loginWithCredentials}; Microsoft no longer
 *   accepts password logins, so use the device-code flow), token logins and offline names.</li>
 *   <li>{@code setHeadTexture()} (needs F2's {@code Texture}) and {@code updateSkin()} (async skin download).</li>
 * </ul>
 * Dropped: {@code getAccountType()} ({@code Session.Type} no longer exists in 26.3) and the {@code finalize()} that
 * freed the head texture.
 */
public class Account {
	public static final String DEFAULT_UUID = "8667ba71-b85a-4004-af54-457a9734eed7";
	private static final Pattern OFFLINE_NAME = Pattern.compile("[a-zA-Z0-9_]{2,16}");

	private String knownName = "Unknown name";
	private String uuid = DEFAULT_UUID;
	private String email;
	private String password = "";
	private ArrayList<Ban> bans = new ArrayList<>();
	private long lastUsed;
	private final long dateAdded;
	private int useCount;
	private BufferedImage skin;
	private String token = "";

	public Account(String email, String password, ArrayList<Ban> bans, String knownName) {
		this.email = email;
		this.password = password;
		this.dateAdded = System.currentTimeMillis();
		if (bans != null) {
			this.bans = bans;
		}
		if (knownName != null) {
			this.knownName = knownName;
		}
	}

	public Account(String username, String playerID, String token) {
		this(username, playerID, null, null);
		this.token = token;
	}

	public Account(String email, String password, ArrayList<Ban> bans) {
		this(email, password, bans, null);
	}

	public Account(String email, String password) {
		this(email, password, null, null);
	}

	public Account(JsonObject json) throws IOException {
		if (json.has("email")) {
			this.email = json.get("email").getAsString();
		}
		if (json.has("password")) {
			this.password = decodeBase64(json.get("password").getAsString());
		}
		if (json.has("token")) {
			this.token = decodeBase64(json.get("token").getAsString());
		}
		if (json.has("bans")) {
			for (JsonElement ban : json.getAsJsonArray("bans")) {
				this.bans.add(new Ban(ban.getAsJsonObject()));
			}
		}
		if (json.has("knownName")) {
			this.knownName = json.get("knownName").getAsString();
		}
		if (json.has("knownUUID")) {
			this.uuid = json.get("knownUUID").getAsString();
		}
		this.dateAdded = json.has("dateAdded") ? json.get("dateAdded").getAsLong() : System.currentTimeMillis();
		if (json.has("lastUsed")) {
			this.lastUsed = json.get("lastUsed").getAsLong();
		}
		if (json.has("useCount")) {
			this.useCount = json.get("useCount").getAsInt();
		}
		if (json.has("skin")) {
			this.skin = ImageIO.read(new ByteArrayInputStream(parseBase64Binary(json.get("skin").getAsString())));
		}
	}

	public static String encodeBase64(String s) {
		return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
	}

	/** MIME decoder: upstream's commons-codec output had line breaks every 76 characters. */
	public static String decodeBase64(String s) {
		return new String(parseBase64Binary(s), StandardCharsets.UTF_8);
	}

	public static byte[] parseBase64Binary(String base64String) {
		return Base64.getMimeDecoder().decode(base64String);
	}

	/** Inserts the dashes OpenAuth leaves out of profile ids. */
	public static String fixUUID(String uuidString) {
		return uuidString.replaceFirst("(\\p{XDigit}{8})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}+)", "$1-$2-$3-$4-$5");
	}

	public void updateUsedCount() {
		this.useCount++;
	}

	public ArrayList<Ban> getBans() {
		return this.bans;
	}

	public String getEmail() {
		return this.email;
	}

	public String getKnownName() {
		return this.knownName;
	}

	public String getName() {
		return this.knownName;
	}

	public String getUUID() {
		return this.uuid;
	}

	public String getFormattedUUID() {
		return this.uuid.replace("-", "");
	}

	public String getPassword() {
		return this.password;
	}

	public void setPassword(String password) {
		this.password = password;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public void registerBan(Ban ban) {
		this.unbanFromServerIP(ban.getServerIP());
		this.bans.add(ban);
	}

	public void unbanFromServerIP(String serverIP) {
		this.bans.removeIf(ban -> ban.getServerIP().equals(serverIP));
	}

	public void setName(String name) {
		this.knownName = name;
	}

	public void setUuid(String uuid) {
		this.uuid = uuid;
	}

	public BufferedImage getSkin() {
		return this.skin;
	}

	public String getToken() {
		return this.token;
	}

	public void markUsed() {
		this.lastUsed = System.currentTimeMillis();
	}

	/** Logs in and returns the new session. TODO(C2): see the class comment. */
	public User login() throws AccountLoginException {
		throw new UnsupportedOperationException("TODO(C2)");
	}

	public boolean isPossibleRefreshToken(String token) {
		return token.length() > 100 || token.matches("^[A-Za-z0-9+/=]+$");
	}

	public JsonObject toJSON() {
		JsonObject json = new JsonObject();
		json.add("bans", this.makeBanJSONArray());
		json.addProperty("email", this.email);
		json.addProperty("password", encodeBase64(this.password == null ? "" : this.password));
		json.addProperty("token", encodeBase64(this.token == null ? "" : this.token));
		json.addProperty("knownName", this.knownName);
		json.addProperty("knownUUID", this.uuid);
		json.addProperty("useCount", this.useCount);
		json.addProperty("lastUsed", this.lastUsed);
		json.addProperty("dateAdded", this.dateAdded);
		if (this.skin != null) {
			try {
				ByteArrayOutputStream png = new ByteArrayOutputStream();
				ImageIO.write(this.skin, "png", png);
				json.addProperty("skin", Base64.getEncoder().encodeToString(png.toByteArray()));
			} catch (IOException ignored) {
				// The skin is a cache; drop it rather than fail the save.
			}
		}
		return json;
	}

	public JsonArray makeBanJSONArray() {
		JsonArray array = new JsonArray();
		for (Ban ban : this.bans) {
			array.add(ban.asJSONObject());
		}
		return array;
	}

	public int getUseCount() {
		return this.useCount;
	}

	public long getLastUsed() {
		return this.lastUsed;
	}

	public long getDateAdded() {
		return this.dateAdded;
	}

	public Ban getBanInfo(String serverIP) {
		for (Ban ban : this.bans) {
			if (ban.getServerIP().equals(serverIP)) {
				return ban;
			}
		}
		return null;
	}

	/**
	 * Despite the upstream name, true means "offline account": no password, or the "email" is a plain 2-16 character
	 * player name.
	 */
	public boolean isEmailAValidEmailFormat() {
		if (this.password == null || this.password.isEmpty()) {
			return true;
		}
		return this.email != null && OFFLINE_NAME.matcher(this.email).matches();
	}
}
