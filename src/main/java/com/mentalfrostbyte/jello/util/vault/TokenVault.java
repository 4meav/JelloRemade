package com.mentalfrostbyte.jello.util.vault;

/**
 * Where Jello keeps a secret between launches (a sign-in token, a key), never in Jello's own files: Windows Credential
 * Manager on Windows ({@link WinCredVault}), memory only elsewhere until the macOS/Linux work adds Keychain and
 * libsecret ({@link MemoryVault}: the player signs in each launch). Spotify's terms ask for tokens to be encrypted at
 * rest (Developer Terms Annex II.A), which is why the Spotify sign-in lives here.
 *
 * <p>Each user of the vault picks its own targets ({@code Jello/spotify/<client id>}); Windows keeps one generic
 * credential per target.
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

    /** The vault's name for a privacy line ("Windows Credential Manager"). */
    String displayName();

    /**
     * The vault for this computer.
     *
     * @param service the label of the vault's lines in Jello's log ("Jello Spotify")
     * @param comment what Credential Manager shows beside each entry written ("Jello: Spotify sign-in")
     */
    static TokenVault open(String service, String comment) {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("win")) {
            TokenVault win = WinCredVault.tryCreate(service, comment);
            if (win != null) {
                return win;
            }
        }
        return new MemoryVault();
    }
}
