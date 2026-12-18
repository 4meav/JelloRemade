package com.mentalfrostbyte.jello.music.spotify.vault;

/**
 * Where the Spotify refresh token is kept between launches. Spotify's terms ask for tokens to be encrypted at rest
 * (Developer Terms Annex II.A), so it never goes into Jello's own files: Windows Credential Manager on Windows
 * ({@link WinCredVault}), memory only elsewhere until the macOS/Linux work adds Keychain and libsecret
 * ({@link MemoryVault}: sign in each launch).
 */
public interface TokenVault {
    /** The secret saved under {@code target}, or null. */
    String read(String target);

    /** Saves (or replaces) {@code secret} under {@code target}; false when the vault refused. */
    boolean write(String target, String secret);

    /** Removes {@code target}; true when nothing is left under it. */
    boolean delete(String target);

    /** True when what it holds survives a restart. */
    boolean persistent();

    /** The vault's name for the Music page's privacy line ("Windows Credential Manager"). */
    String displayName();

    /** The vault for this computer. */
    static TokenVault system() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("win")) {
            TokenVault win = WinCredVault.tryCreate();
            if (win != null) {
                return win;
            }
        }
        return new MemoryVault();
    }
}
