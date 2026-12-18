package com.mentalfrostbyte.jello.util.vault;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Windows Credential Manager (the vault the launcher keeps its Microsoft sign-in in), through JNA: a generic
 * credential per target, persisted for this Windows user and encrypted by Windows. jna-platform 5.17 has no
 * {@code CredReadW} binding, so the four calls and {@code CREDENTIALW} are declared here.
 */
public final class WinCredVault implements TokenVault {
    private static final int CRED_TYPE_GENERIC = 1;
    private static final int CRED_PERSIST_LOCAL_MACHINE = 2;
    /** Windows' cap on a generic credential's blob. */
    private static final int MAX_BLOB = 2560;
    private static final int ERROR_NOT_FOUND = 1168;

    private final Advapi api;
    private final Logger logger;
    private final String comment;

    private WinCredVault(Advapi api, Logger logger, String comment) {
        this.api = api;
        this.logger = logger;
        this.comment = comment;
    }

    /**
     * The vault, or null when advapi32 can't be loaded.
     *
     * @param service the label of the vault's lines in Jello's log ("Jello Spotify")
     * @param comment what Credential Manager shows beside each entry written ("Jello: Spotify sign-in")
     */
    public static WinCredVault tryCreate(String service, String comment) {
        Logger logger = LogManager.getLogger(service);
        try {
            return new WinCredVault(Native.load("Advapi32", Advapi.class), logger, comment);
        } catch (Throwable t) {
            logger.warn("Windows Credential Manager is not available: {}", t.getClass().getSimpleName());
            return null;
        }
    }

    @Override
    public String read(String target) {
        PointerByReference out = new PointerByReference();
        if (!this.api.CredReadW(new WString(target), CRED_TYPE_GENERIC, 0, out)) {
            return null;
        }
        Pointer p = out.getValue();
        try {
            Credential c = new Credential(p);
            c.read();
            if (c.CredentialBlob == null || c.CredentialBlobSize <= 0) {
                return null;
            }
            return new String(c.CredentialBlob.getByteArray(0, c.CredentialBlobSize), StandardCharsets.UTF_8);
        } finally {
            this.api.CredFree(p);
        }
    }

    @Override
    public boolean write(String target, String secret) {
        byte[] blob = secret.getBytes(StandardCharsets.UTF_8);
        if (blob.length > MAX_BLOB) {
            this.logger.warn("\"{}\" is too long for Credential Manager ({} bytes)", this.comment, blob.length);
            return false;
        }
        Memory memory = new Memory(Math.max(1, blob.length));
        memory.write(0, blob, 0, blob.length);
        Credential c = new Credential();
        c.Type = CRED_TYPE_GENERIC;
        c.TargetName = new WString(target);
        c.Comment = new WString(this.comment);
        c.CredentialBlobSize = blob.length;
        c.CredentialBlob = memory;
        c.Persist = CRED_PERSIST_LOCAL_MACHINE;
        c.UserName = new WString("Jello");
        c.write();
        try {
            boolean ok = this.api.CredWriteW(c, 0);
            if (!ok) {
                this.logger.warn("Credential Manager refused \"{}\" (error {})", this.comment, Native.getLastError());
            }
            return ok;
        } finally {
            memory.clear();
        }
    }

    @Override
    public boolean delete(String target) {
        if (this.api.CredDeleteW(new WString(target), CRED_TYPE_GENERIC, 0)) {
            return true;
        }
        return Native.getLastError() == ERROR_NOT_FOUND;
    }

    @Override
    public boolean persistent() {
        return true;
    }

    @Override
    public String displayName() {
        return "Windows Credential Manager";
    }

    /** {@code CREDENTIALW}; {@code LastWritten} (a FILETIME) is two DWORDs. */
    @SuppressWarnings("unused")
    public static class Credential extends Structure {
        public int Flags;
        public int Type;
        public WString TargetName;
        public WString Comment;
        public int LastWrittenLow;
        public int LastWrittenHigh;
        public int CredentialBlobSize;
        public Pointer CredentialBlob;
        public int Persist;
        public int AttributeCount;
        public Pointer Attributes;
        public WString TargetAlias;
        public WString UserName;

        public Credential() {
            super();
        }

        public Credential(Pointer p) {
            super(p);
        }

        @Override
        protected List<String> getFieldOrder() {
            return List.of("Flags", "Type", "TargetName", "Comment", "LastWrittenLow", "LastWrittenHigh", "CredentialBlobSize",
                    "CredentialBlob", "Persist", "AttributeCount", "Attributes", "TargetAlias", "UserName");
        }
    }

    @SuppressWarnings("checkstyle:MethodName")
    interface Advapi extends StdCallLibrary {
        boolean CredReadW(WString target, int type, int flags, PointerByReference credential);

        boolean CredWriteW(Credential credential, int flags);

        boolean CredDeleteW(WString target, int type, int flags);

        void CredFree(Pointer buffer);
    }
}
