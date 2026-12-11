package com.mentalfrostbyte.jello.gui.impl.others;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.AccountManager;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.Account;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.AccountLoginException;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.MicrosoftLogin;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;

import java.net.URI;

/**
 * The "add a Microsoft alt" flow shared by the Jello and Classic alt managers: device code on a worker thread, then
 * the new alt is added and saved on the render thread, where the callbacks run too.
 * <p>{@code openBrowser} is the "Web login" button: it opens Microsoft's page with the code already filled in. The
 * user clicked for it, so opening the browser is expected; nothing opens one unasked.
 */
public final class MicrosoftLoginFlow {
    public interface Listener {
        /** The code to show ("Go to ..., enter ..."). */
        void onCode(MicrosoftLogin.DeviceCode code);

        /** The alt was added to the account manager and saved. */
        void onSuccess(Account account);

        void onFailure(String message);
    }

    private final Thread thread;
    private volatile boolean cancelled;

    private MicrosoftLoginFlow(boolean openBrowser, Listener listener) {
        this.thread = new Thread(() -> this.run(openBrowser, listener), "Sigma Microsoft login");
        this.thread.setDaemon(true);
    }

    public static MicrosoftLoginFlow start(boolean openBrowser, Listener listener) {
        MicrosoftLoginFlow flow = new MicrosoftLoginFlow(openBrowser, listener);
        flow.thread.start();
        return flow;
    }

    /** The Cancel button: no callback runs after this. */
    public void cancel() {
        this.cancelled = true;
        this.thread.interrupt();
    }

    private void run(boolean openBrowser, Listener listener) {
        Minecraft mc = Minecraft.getInstance();
        try {
            MicrosoftLogin.Result result = MicrosoftLogin.deviceCodeLogin(code -> {
                if (openBrowser) {
                    Blaze3D.openUri(URI.create(code.directUri()));
                }
                mc.execute(() -> {
                    if (!this.cancelled) {
                        listener.onCode(code);
                    }
                });
            });
            if (this.cancelled) {
                return;
            }
            // The alt list is the screens' data: change it on the render thread.
            mc.execute(() -> {
                if (this.cancelled) {
                    return;
                }
                AccountManager accounts = Client.getInstance().accountManager;
                // Logging in again, or an upstream email alt's first Microsoft login, updates that alt (keeping its
                // bans and use count) instead of adding a second one.
                Account account = accounts.getAccounts().stream().filter(existing -> existing.matchesMicrosoft(result)).findFirst().orElse(null);
                if (account != null) {
                    account.applyMicrosoft(result);
                } else {
                    account = Account.microsoft(result);
                    accounts.updateAccount(account);
                }
                accounts.saveAlts();
                listener.onSuccess(account);
            });
        } catch (AccountLoginException exception) {
            if (!this.cancelled) {
                mc.execute(() -> listener.onFailure(exception.getMessage()));
            }
        }
    }
}
