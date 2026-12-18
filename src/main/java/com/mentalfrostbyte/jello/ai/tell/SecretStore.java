package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

/**
 * Where Tell Jello keeps the API key. The OS credential store comes from b5-spotify's vault once it is on main (one
 * adapter class); until then {@link MemorySecretStore} keeps it for the session.
 */
public interface SecretStore {
    /** The secret, or null when there is none or it can't be read. */
    @Nullable String read(String target);

    /** Saves {@code secret}; false when the store refused it. */
    boolean write(String target, String secret);

    void delete(String target);

    /** True when the secret survives a restart (Settings says "Saved in Windows Credential Manager"). */
    boolean persistent();
}
