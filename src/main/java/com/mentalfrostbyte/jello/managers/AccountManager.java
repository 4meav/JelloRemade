package com.mentalfrostbyte.jello.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.Account;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.AccountLoginException;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.system.FileUtil;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

/**
 * The alt list ({@code sigma5/alts.json}). Lane C2 owns login in Phase 1.
 * <p>TODO(C2):
 * <ul>
 *   <li>{@link #login(Account)}: replace the game's {@code User} (26.3 {@code Minecraft.user} is a final field and
 *   {@code User} is immutable; upstream mutated {@code Session} fields).</li>
 *   <li>{@code BanListener} (upstream registered in {@code init()}): records bans from disconnect packets; needs
 *   F1's {@code EventReceivePacket}.</li>
 * </ul>
 */
public class AccountManager extends Manager {
	private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Accounts");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public ArrayList<Account> accounts = new ArrayList<>();
	public final Path altsFile;
	private String email;

	public AccountManager() {
		this(FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("alts.json"));
	}

	public AccountManager(Path altsFile) {
		this.altsFile = altsFile;
		this.loadAltsFromFile();
	}

	public void updateAccount(Account account) {
		for (int i = 0; i < this.accounts.size(); i++) {
			if (this.accounts.get(i).getEmail().equals(account.getEmail())) {
				this.accounts.set(i, account);
				return;
			}
		}
		this.accounts.add(account);
	}

	public void removeAccount(Account account) {
		this.accounts.removeIf(existing -> existing.getEmail().equals(account.getEmail()));
	}

	public boolean containsAccount(Account account) {
		for (Account existing : this.accounts) {
			if (existing.getEmail().equals(account.getEmail())) {
				return true;
			}
		}
		return false;
	}

	/** Upstream overload name kept: the account logged in last, or null. */
	public Account containsAccount() {
		for (Account account : this.accounts) {
			if (account.getEmail().equals(this.email)) {
				return account;
			}
		}
		return null;
	}

	/** Logs into {@code account} and makes it the game's session. Returns false if the login failed. */
	public boolean login(Account account) {
		try {
			User user = account.login();
			// TODO(C2): install user as Minecraft's session.
			this.email = account.getEmail();
			return true;
		} catch (AccountLoginException exception) {
			LOGGER.warn("Login failed for {}: {}", account.getKnownName(), exception.getMessage());
			return false;
		}
	}

	/** Upstream: logs in without switching the session, to refresh the account's name, UUID and skin. */
	public boolean updateSelectedEmail(Account account) {
		try {
			account.login();
			this.email = account.getEmail();
			return true;
		} catch (AccountLoginException exception) {
			return false;
		}
	}

	public void removeAccountDirectly(Account account) {
		this.accounts.remove(account);
	}

	public ArrayList<Account> getAccounts() {
		return this.accounts;
	}

	/** Writes {@code alts.json} atomically. */
	public void saveAlts() {
		JsonArray array = new JsonArray();
		for (Account account : this.accounts) {
			array.add(account.toJSON());
		}
		JsonObject json = new JsonObject();
		json.add("alts", array);
		try {
			Files.createDirectories(this.altsFile.getParent());
			FileUtil.writeAtomically(this.altsFile, GSON.toJson(json));
		} catch (IOException exception) {
			LOGGER.error("Could not save {}", this.altsFile, exception);
		}
	}

	/** A missing file is an empty list; a bad entry is skipped and logged instead of dropping the rest. */
	private void loadAltsFromFile() {
		if (!Files.isRegularFile(this.altsFile)) {
			return;
		}
		JsonArray alts;
		try {
			JsonObject json = JsonParser.parseString(Files.readString(this.altsFile, StandardCharsets.UTF_8)).getAsJsonObject();
			alts = json.has("alts") ? json.getAsJsonArray("alts") : new JsonArray();
		} catch (IOException | RuntimeException exception) {
			LOGGER.error("Could not read {}", this.altsFile, exception);
			return;
		}
		for (JsonElement element : alts) {
			try {
				this.accounts.add(new Account(element.getAsJsonObject()));
			} catch (IOException | RuntimeException exception) {
				LOGGER.warn("Skipping a broken entry in {}", this.altsFile, exception);
			}
		}
	}

	public String getEmail() {
		return this.email;
	}

	public boolean isCurrentAccount(Account account) {
		return this.email != null
				? account.getEmail().equals(this.email)
				: account.getKnownName().equals(MinecraftUtil.mc.getUser().getName());
	}
}
