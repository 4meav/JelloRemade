package com.mentalfrostbyte.jello.network.proxy;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where proxy passwords live: the shared credential vault ({@code jello.util.vault.TokenVault}, Windows Credential
 * Manager), never {@code proxies.json}.
 *
 * <p>The vault comes from lane b5-spotify and isn't on main while this lane is built, so {@link #system()} finds it by
 * name. Once both are merged this can call {@code TokenVault.open} directly; until then, and on systems without a
 * vault, passwords are kept for this launch only ({@link #memory()}).
 */
public interface ProxySecrets {
    @Nullable String read(String target);

    boolean write(String target, String secret);

    boolean delete(String target);

    /** True when what it holds survives a restart. */
    boolean persistent();

    /** "Windows Credential Manager", for the privacy line. */
    String displayName();

    String SERVICE = "Jello Proxies";
    String COMMENT = "Jello: proxy password";

    /** The vault for this computer, or memory when there is none. */
    static ProxySecrets system() {
        Logger log = LoggerFactory.getLogger("Jello Proxy");
        try {
            Class<?> vault = Class.forName("com.mentalfrostbyte.jello.util.vault.TokenVault");
            Object instance = vault.getMethod("open", String.class, String.class).invoke(null, SERVICE, COMMENT);
            Method read = vault.getMethod("read", String.class);
            Method write = vault.getMethod("write", String.class, String.class);
            Method delete = vault.getMethod("delete", String.class);
            boolean persistent = (Boolean) vault.getMethod("persistent").invoke(instance);
            String name = (String) vault.getMethod("displayName").invoke(instance);
            return new ProxySecrets() {
                @Override
                public @Nullable String read(String target) {
                    try {
                        return (String) read.invoke(instance, target);
                    } catch (ReflectiveOperationException e) {
                        log.warn("Couldn't read a proxy password from the vault", e);
                        return null;
                    }
                }

                @Override
                public boolean write(String target, String secret) {
                    try {
                        return (Boolean) write.invoke(instance, target, secret);
                    } catch (ReflectiveOperationException e) {
                        log.warn("Couldn't save a proxy password in the vault", e);
                        return false;
                    }
                }

                @Override
                public boolean delete(String target) {
                    try {
                        return (Boolean) delete.invoke(instance, target);
                    } catch (ReflectiveOperationException e) {
                        log.warn("Couldn't delete a proxy password from the vault", e);
                        return false;
                    }
                }

                @Override
                public boolean persistent() {
                    return persistent;
                }

                @Override
                public String displayName() {
                    return name;
                }
            };
        } catch (ClassNotFoundException e) {
            log.info("No credential vault in this build: proxy passwords last until the game closes");
        } catch (ReflectiveOperationException | RuntimeException e) {
            log.warn("The credential vault didn't open: proxy passwords last until the game closes", e);
        }
        return memory();
    }

    /** Passwords for this launch only (and tests). */
    static ProxySecrets memory() {
        Map<String, String> secrets = new ConcurrentHashMap<>();
        return new ProxySecrets() {
            @Override
            public @Nullable String read(String target) {
                return secrets.get(target);
            }

            @Override
            public boolean write(String target, String secret) {
                secrets.put(target, secret);
                return true;
            }

            @Override
            public boolean delete(String target) {
                secrets.remove(target);
                return true;
            }

            @Override
            public boolean persistent() {
                return false;
            }

            @Override
            public String displayName() {
                return "memory";
            }
        };
    }
}
