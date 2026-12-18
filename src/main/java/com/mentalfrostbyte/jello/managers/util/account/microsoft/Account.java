package com.mentalfrostbyte.jello.managers.util.account.microsoft;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import net.minecraft.client.User;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import net.minecraft.core.UUIDUtil;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.util.BufferedImageUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * An entry of {@code sigma5/alts.json}. Old files load: {@code token} is Base64 (not encryption), {@code skin} is a
 * Base64 PNG.
 * <p>Three kinds of alt:
 * <ul>
 *   <li><b>Microsoft</b>: {@code msaSession} holds MinecraftAuth's refresh session (Base64 JSON), made by the device
 *   code or browser login. {@link #login()} refreshes it and returns a premium {@link User}.</li>
 *   <li><b>Offline</b>: the "email" is a 2-16 character player name; {@link #login()} returns an offline user.</li>
 *   <li><b>Legacy</b>: an upstream alt saved with a password. Microsoft no longer accepts passwords (upstream logged
 *   in with OpenAuth {@code loginWithCredentials}), so the password is dropped on load, never written back, and the alt
 *   asks to be added again with Microsoft login ({@code legacyPremium}).</li>
 * </ul>
 * Passwords are never stored (doc 05 section 6.6). The {@code password} key is still written, always empty, so the
 * old client can read the file.
 * <p>TODO(C2, P1): {@code updateSkin()} (async skin download for the 3D model). Dropped: {@code getAccountType()} ({@code Session.Type} no longer exists in 26.3) and the
 * {@code finalize()} that freed the head texture.
 */
public class Account {
	public static final String DEFAULT_UUID = "8667ba71-b85a-4004-af54-457a9734eed7";
	private static final Pattern OFFLINE_NAME = Pattern.compile("[a-zA-Z0-9_]{2,16}");

	private String knownName = "Unknown name";
	private String uuid = DEFAULT_UUID;
	private String email;
	private ArrayList<Ban> bans = new ArrayList<>();
	private long lastUsed;
	private final long dateAdded;
	private int useCount;
	private BufferedImage skin;
	private String token = "";
	/** MinecraftAuth's session JSON; empty for offline and legacy alts. */
	private String msaSession = "";
	/** An upstream alt saved with a password: needs Microsoft login again. */
	private boolean legacyPremium;
	private Texture head;
	private volatile BufferedImage headImage;
	private boolean headRequested;

	public Account(String email, String password, ArrayList<Ban> bans, String knownName) {
		this.email = email;
		// PORT: never keep a password; one given here (old callers) marks a legacy alt.
		this.legacyPremium = password != null && !password.isEmpty();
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
			// PORT: read only to spot a legacy premium alt, then dropped.
			this.legacyPremium = !decodeBase64(json.get("password").getAsString()).isEmpty();
		}
		if (json.has("legacyPremium")) {
			this.legacyPremium = json.get("legacyPremium").getAsBoolean();
		}
		if (json.has("msaSession")) {
			this.msaSession = decodeBase64(json.get("msaSession").getAsString());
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

	/**
	 * The alt's face for the list (upstream: {@code ImageUtil.loadTextureFromURL("https://crafatar.com/avatars/" + uuid)}
	 * on the render thread, which froze the list while it downloaded). PORT: the download runs on a worker thread; the
	 * default head shows until it arrives, and the texture is made on the render thread. In capture mode the bundled
	 * head, as in the old capture fork (whose network is off).
	 */
	public Texture setHeadTexture() {
		if (CaptureRunner.ENABLED) {
			return Resources.head;
		}
		if (this.head == null && this.headImage != null) {
			try {
				this.head = BufferedImageUtil.getTexture("head", this.headImage);
			} catch (IOException ignored) {
				// Keep the default head.
			}
			this.headImage = null;
		}
		if (!this.headRequested) {
			this.headRequested = true;
			String url = "https://crafatar.com/avatars/" + this.getFormattedUUID();
			Thread download = new Thread(() -> {
				try {
					this.headImage = ImageIO.read(URI.create(url).toURL());
				} catch (IOException | IllegalArgumentException ignored) {
					// Offline or unknown: the default head stays.
				}
			}, "Sigma alt head");
			download.setDaemon(true);
			download.start();
		}
		return this.head != null ? this.head : Resources.head;
	}

	public void markUsed() {
		this.lastUsed = System.currentTimeMillis();
	}

	/** A Microsoft alt from a fresh device code or browser login. */
	public static Account microsoft(MicrosoftLogin.Result result) {
		Account account = new Account(result.name(), "", null, result.name());
		account.msaSession = result.sessionJson();
		account.uuid = result.uuid().toString();
		return account;
	}

	/** Whether a Microsoft login of {@code result} belongs to this alt: the same profile, or the legacy alt it replaces. */
	public boolean matchesMicrosoft(MicrosoftLogin.Result result) {
		return (this.isMicrosoft() || this.legacyPremium)
				&& (result.uuid().toString().equals(this.uuid) || result.name().equalsIgnoreCase(this.knownName));
	}

	/** A Microsoft login for this alt (see {@link #matchesMicrosoft}): new session, its bans and use count are kept. */
	public void applyMicrosoft(MicrosoftLogin.Result result) {
		this.msaSession = result.sessionJson();
		this.knownName = result.name();
		this.uuid = result.uuid().toString();
		this.legacyPremium = false;
	}

	/** An offline alt. Callers check {@link #isValidOfflineName} first. */
	public static Account offline(String name) {
		Account account = new Account(name, "", null, name);
		account.uuid = UUIDUtil.createOfflinePlayerUUID(name).toString();
		return account;
	}

	public static boolean isValidOfflineName(String name) {
		return name != null && OFFLINE_NAME.matcher(name).matches();
	}

	public boolean isMicrosoft() {
		return !this.msaSession.isEmpty();
	}

	public boolean needsMicrosoftLogin() {
		return this.legacyPremium && this.msaSession.isEmpty();
	}

	/**
	 * Logs in and returns the new session; it does not install it ({@code AccountManager.login} does). A Microsoft alt
	 * refreshes its tokens over the network, so call this off the render thread.
	 */
	public User login() throws AccountLoginException {
		if (this.isMicrosoft()) {
			MicrosoftLogin.Result result = MicrosoftLogin.refresh(this.msaSession);
			this.msaSession = result.sessionJson();
			this.knownName = result.name();
			this.uuid = result.uuid().toString();
			return new User(result.name(), result.uuid(), result.accessToken(), Optional.empty(), Optional.empty());
		}
		if (this.legacyPremium) {
			throw new AccountLoginException(JelloText.t("managers.account.noPasswords", "Microsoft no longer accepts passwords. Add this alt again with Microsoft login."));
		}
		if (!isValidOfflineName(this.email)) {
			throw new AccountLoginException(JelloText.t("managers.account.badOfflineName", "Not a valid offline name: {0}", this.email));
		}
		UUID id = UUIDUtil.createOfflinePlayerUUID(this.email);
		this.knownName = this.email;
		this.uuid = id.toString();
		return new User(this.email, id, "", Optional.empty(), Optional.empty());
	}

	public boolean isPossibleRefreshToken(String token) {
		return token.length() > 100 || token.matches("^[A-Za-z0-9+/=]+$");
	}

	public JsonObject toJSON() {
		JsonObject json = new JsonObject();
		json.add("bans", this.makeBanJSONArray());
		json.addProperty("email", this.email);
		json.addProperty("password", encodeBase64(""));
		json.addProperty("legacyPremium", this.legacyPremium);
		json.addProperty("msaSession", encodeBase64(this.msaSession));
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
	 * Despite the upstream name, true means "offline account": no Microsoft session and not a legacy password alt.
	 */
	public boolean isEmailAValidEmailFormat() {
		return !this.isMicrosoft() && !this.legacyPremium;
	}
}
