package com.mentalfrostbyte.jello.gui.impl.jello.altmanager;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.alerts.AlertComponent;
import com.mentalfrostbyte.jello.gui.base.alerts.ComponentType;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Alert;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Dropdown;
import com.mentalfrostbyte.jello.gui.base.elements.impl.VerticalScrollBar;
import com.mentalfrostbyte.jello.gui.base.elements.impl.altmanager.AccountUI;
import com.mentalfrostbyte.jello.gui.base.elements.impl.altmanager.Head;
import com.mentalfrostbyte.jello.gui.base.elements.impl.altmanager.Info;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.gui.impl.jello.proxy.ProxyPicker;
import com.mentalfrostbyte.jello.gui.impl.others.AccountSorter;
import com.mentalfrostbyte.jello.gui.impl.others.MicrosoftLoginFlow;
import com.mentalfrostbyte.jello.managers.AccountManager;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.Account;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.MicrosoftLogin;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.sorting.AccountCompareType;
import com.mentalfrostbyte.jello.network.proxy.ProxyStore;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.SmoothInterpolator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

public class AltManagerScreen extends Screen {
    private int field21005;
    private float field21006;
    private boolean field21008 = true;
    private ScrollableContentPanel alts;
    private final ScrollableContentPanel altView;
    private Alert loginDialog;
    private Alert deleteAlert;
    private Alert microsoftAlert;
    private MicrosoftLoginFlow microsoftLogin;
    private static String deviceCodeText() {
        return JelloText.t("screens.altmanager.deviceCode", "Device code");
    }

    private static String webLoginText() {
        return JelloText.t("screens.altmanager.webLogin", "Web login");
    }
    private final float field21014 = 0.65F;
    private final float field21015 = 1.0F - this.field21014;
    private final int titleOffset = 30;
    private final Head head;
    private final Info info;
    public AccountManager accountManager = Client.getInstance().accountManager;
    private AccountCompareType accountSortType = AccountCompareType.DateAdded;
    private String accountFilter = "";
    private final TextField searchBox;
    /** b5-proxy (board 03): the account's proxy menu, opened from the field under the account's name. */
    private final ProxyPicker proxyPicker = new ProxyPicker();
    private int mouseX;
    private int mouseY;

    public static AltManagerScreen instance;

    public AltManagerScreen() {
        super("Alt Manager");
        instance = this;
        this.setListening(false);
        List<String> sortingOptions = new ArrayList<>();
        sortingOptions.add(JelloText.t("screens.altmanager.sort.alphabetical", "Alphabetical"));
        sortingOptions.add(JelloText.t("screens.altmanager.sort.bans", "Bans"));
        sortingOptions.add(JelloText.t("screens.altmanager.sort.dateAdded", "Date Added"));
        sortingOptions.add(JelloText.t("screens.altmanager.sort.lastUsed", "Last Used"));
        sortingOptions.add(JelloText.t("screens.altmanager.sort.useCount", "Use count"));
        List<String> servers = new ArrayList<>();
        ServerList serverList = new ServerList(Minecraft.getInstance());
        serverList.load();
        int serverListSize = serverList.size();

        for (int i = 0; i < serverListSize; i++) {
            ServerData server = serverList.get(i);
            if (!servers.contains(server.ip)) {
                servers.add(server.ip);
            }
        }

        this.getLoginDialog();
        this.deleteAltAlert();
        this.addToList(
                this.alts = new ScrollableContentPanel(
                        this,
                        "alts",
                        0,
                        114,
                        (int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21014) - 4,
                        Minecraft.getInstance().getWindow().getScreenHeight() - 119 - this.titleOffset
                )
        );
        this.addToList(
                this.altView = new ScrollableContentPanel(
                        this,
                        "altView",
                        (int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21014),
                        114,
                        (int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21015) - this.titleOffset,
                        Minecraft.getInstance().getWindow().getScreenHeight() - 119 - this.titleOffset
                )
        );
        this.alts.setListening(false);
        this.altView.setListening(false);
        this.alts.method13515(false);
        this.altView
                .addToList(
                        this.head = new Head(
                                this.altView,
                                "",
                                (int) (
                                        (float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21015
                                                - (float) ((int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21015))
                                )
                                        / 2
                                        - 10,
                                Minecraft.getInstance().getWindow().getScreenHeight() / 12,
                                (int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21015),
                                350,
                                "8667ba71-b85a-4004-af54-457a9734eed7"
                        )
                );
        this.altView
                .addToList(
                        this.info = new Info(
                                this.altView,
                                "info",
                                (int) (
                                        (float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21015
                                                - (float) ((int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21015))
                                )
                                        / 2
                                        - 10,
                                this.method13374(),
                                (int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21015),
                                500
                        )
                );
        Dropdown filterDropdown = new Dropdown(this, "drop", (int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21014) - 220, 44, 200, 32, sortingOptions, 0);
        filterDropdown.method13643(servers, 1);
        filterDropdown.method13656(2);
        this.addToList(filterDropdown);
        filterDropdown.onPress(var2 -> {
            switch (filterDropdown.getIndex()) {
                case 0:
                    this.accountSortType = AccountCompareType.Alphabetical;
                    break;
                case 1:
                    this.accountSortType = AccountCompareType.Bans;
                    this.accountFilter = filterDropdown.method13645(1).method13636().get(filterDropdown.method13645(1).method13640());
                    break;
                case 2:
                    this.accountSortType = AccountCompareType.DateAdded;
                    break;
                case 3:
                    this.accountSortType = AccountCompareType.LastUsed;
                    break;
                case 4:
                    this.accountSortType = AccountCompareType.UseCount;
            }

            this.updateAccountList(false);
        });
        this.addToList(
                this.searchBox = new TextField(
                        this,
                        "textbox",
                        (int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21014),
                        44,
                        150,
                        32,
                        TextField.field20741,
                        "",
                        JelloText.t("screens.common.search", "Search..."),
                        ResourceRegistry.JelloLightFont18
                )
        );
        this.searchBox.setFont(ResourceRegistry.JelloLightFont18);
        this.searchBox.addChangeListener(var1 -> this.updateAccountList(false));
        TextButton addButton;
        this.addToList(addButton = new TextButton(this, "btnt", this.getWidthA() - 90, 43, 70, 30, ColorHelper.field27961, JelloText.t("screens.altmanager.addPlus", "Add +"), ResourceRegistry.JelloLightFont25));
        this.alts.method13242();
        addButton.onClick((var1, var2) -> this.toggleLoginDialog());
    }

    /** What the "Add +" button does; also used by the development screenshot hook ({@code DevShot}). */
    public void toggleLoginDialog() {
        if (this.method13369()) {
            this.loginDialog.method13603(!this.loginDialog.isHovered());
        }
    }

    private void method13360(Account acc, boolean var2) {
        AccountUI accountUI;
        this.alts.addToList(
                        accountUI = new AccountUI(
                                this.alts,
                                acc.getEmail(),
                                this.titleOffset,
                                (100 + this.titleOffset / 2) * this.method13370(),
                                this.alts.getWidthA() - this.titleOffset * 2 + 4,
                                100,
                                acc
                        )
                );
        if (!var2) {
            accountUI.field20805 = new Animation(0, 0);
        }

        if (this.accountManager.isCurrentAccount(acc)) {
            accountUI.setAccountListRefreshing(true);
        }

        accountUI.method13247((var2x, var3) -> {
            if (var3 != 0) {
                this.deleteAlert.onPress(element -> {
                    this.accountManager.removeAccountDirectly(accountUI.selectedAccount);
                    this.info.handleSelectedAccount(null);
                    this.head.handleSelectedAccount(null);
                    this.updateAccountList(false);
                });
                this.deleteAlert.setFocused(true);
                this.deleteAlert.method13603(true);
            } else {
                if (this.head.account == accountUI.selectedAccount && accountUI.method13168()) {
                    this.loginToAccount(accountUI);
                } else {
                    this.altView.method13512(0);
                }

                this.head.handleSelectedAccount(accountUI.selectedAccount);
                this.info.handleSelectedAccount(accountUI.selectedAccount);

                for (CustomGuiScreen var7 : this.alts.getChildren()) {
                    if (!(var7 instanceof VerticalScrollBar)) {
                        for (CustomGuiScreen var9 : var7.getChildren()) {
                            ((AccountUI) var9).method13166(false);
                        }
                    }
                }

                accountUI.method13166(true);
            }
        });
        if (Client.getInstance().accountManager.isCurrentAccount(acc)) {
            this.head.handleSelectedAccount(accountUI.selectedAccount);
            this.info.handleSelectedAccount(accountUI.selectedAccount);
            accountUI.method13167(true, true);
        }
    }

    public static void login() {

    }

    public void loginToAccount(AccountUI account) {
        account.setLoadingIndicator(true);
        // PORT: the login (network) stays on its own thread; the widget and sound updates go back to the render
        // thread, since 26.3's sound engine and the component tree are not thread-safe.
        new Thread(() -> {
            boolean success = this.accountManager.login(account.selectedAccount);
            // A Microsoft alt in a game without MinecraftAuth (not started from the Jello launcher): say why, not
            // only the grey cross. Its saved session is kept for when the library is there.
            boolean noMicrosoftLogin = !success && MicrosoftLogin.UNAVAILABLE.equals(this.accountManager.getLastError());
            Minecraft.getInstance().execute(() -> {
                if (!success) {
                    account.setErrorState(114);
                    Client.getInstance().soundManager.play("error");
                    if (noMicrosoftLogin) {
                        this.showMicrosoftAlert(List.of(MicrosoftLogin.UNAVAILABLE), JelloText.t("screens.common.ok", "Ok"));
                    }
                } else {
                    this.method13368();
                    account.setAccountListRefreshing(true);
                    Client.getInstance().soundManager.play("connect");
                    this.updateAccountList(false);
                }
                account.setLoadingIndicator(false);
            });
        }, "Sigma alt login").start();
    }

    /**
     * PORT: upstream asked for Email + Password ("Add alt", "Cookie login", "Web login"). Microsoft dropped password
     * logins, so the dialog takes offline usernames ("Add alt"; one per line for a list, like upstream's email:pass
     * lists) and adds Microsoft alts with the device code: "Device code" shows the code, "Web login" also opens the
     * Microsoft page with the code filled in. Both run through {@link Alert#SPECIAL_BUTTON_HANDLERS}.
     */
    private void getLoginDialog() {
        AlertComponent header = new AlertComponent(ComponentType.HEADER, JelloText.t("screens.altmanager.addAlt", "Add Alt"), 50);
        AlertComponent firstline1 = new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("screens.altmanager.loginHint1", "Login with your microsoft"), 15);
        AlertComponent firstline2 = new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("screens.altmanager.loginHint2", "account, or add a name!"), 25);
        String usernameText = JelloText.t("screens.altmanager.username", "Username");
        String deviceCode = deviceCodeText();
        String webLogin = webLoginText();
        AlertComponent usernameInput = new AlertComponent(ComponentType.SECOND_LINE, usernameText, 50);
        AlertComponent button = new AlertComponent(ComponentType.BUTTON, JelloText.t("screens.altmanager.addAltButton", "Add alt"), 50);
        AlertComponent button2 = new AlertComponent(ComponentType.BUTTON, deviceCode, 50);
        AlertComponent button3 = new AlertComponent(ComponentType.BUTTON, webLogin, 50);
        Alert.SPECIAL_BUTTON_HANDLERS.put(deviceCode, alert -> this.startMicrosoftLogin(alert, false));
        Alert.SPECIAL_BUTTON_HANDLERS.put(webLogin, alert -> this.startMicrosoftLogin(alert, true));
        this.addToList(this.loginDialog = new Alert(this, "Add alt dialog", true, "Add Alt", header, firstline1, firstline2, usernameInput, button, button2, button3));

        this.loginDialog.onPress(element -> {
            String[] names = this.loginDialog.getInputMap().get(usernameText).replace("\r", "\n").split("\n");
            for (String name : names) {
                name = name.trim();
                if (Account.isValidOfflineName(name)) {
                    Account account = Account.offline(name);
                    if (!this.accountManager.containsAccount(account)) {
                        this.accountManager.updateAccount(account);
                    }
                }
            }

            this.updateAccountList(false);
        });
    }

    private void startMicrosoftLogin(Alert dialog, boolean openBrowser) {
        dialog.method13603(false);
        if (this.microsoftLogin != null) {
            this.microsoftLogin.cancel();
        }

        this.microsoftLogin = MicrosoftLoginFlow.start(openBrowser, new MicrosoftLoginFlow.Listener() {
            @Override
            public void onCode(MicrosoftLogin.DeviceCode code) {
                // "https://www.microsoft.com/link" is wider than the alert; the short form opens the same page.
                String uri = code.verificationUri().replaceFirst("^https?://(www\\.)?", "");
                AltManagerScreen.this.showMicrosoftAlert(List.of(JelloText.t("screens.altmanager.goTo", "Go to {0}", uri), JelloText.t("screens.altmanager.andEnter", "and enter {0}", code.userCode())), JelloText.t("screens.common.cancel", "Cancel"));
            }

            @Override
            public void onSuccess(Account account) {
                AltManagerScreen.this.hideMicrosoftAlert();
                AltManagerScreen.this.updateAccountList(false);
                Client.getInstance().soundManager.play("connect");
            }

            @Override
            public void onFailure(String message) {
                AltManagerScreen.this.showMicrosoftAlert(List.of(JelloText.t("screens.altmanager.loginFailed", "Login failed:"), message), JelloText.t("screens.common.ok", "Ok"));
                Client.getInstance().soundManager.play("error");
            }
        });
    }

    /**
     * The device code (or the error), in an alert like the others; its button cancels a running login. Each paragraph
     * is wrapped to the alert's 240 px text width, with the line spacing of upstream's two-line dialogs.
     */
    private void showMicrosoftAlert(List<String> paragraphs, String buttonText) {
        this.runThisOnDimensionUpdate(() -> {
            this.hideMicrosoftAlert();
            List<String> lines = new ArrayList<>();
            for (String paragraph : paragraphs) {
                lines.addAll(wrap(paragraph, 240));
            }

            List<AlertComponent> components = new ArrayList<>();
            components.add(new AlertComponent(ComponentType.HEADER, "Microsoft", 50));
            for (int i = 0; i < lines.size(); i++) {
                components.add(new AlertComponent(ComponentType.FIRST_LINE, lines.get(i), i == lines.size() - 1 ? 40 : 15));
            }

            components.add(new AlertComponent(ComponentType.BUTTON, buttonText, 50));
            this.addToList(this.microsoftAlert = new Alert(this, "microsoft", true, "Microsoft", components.toArray(new AlertComponent[0])));
            this.microsoftAlert.onPress(element -> {
                if (this.microsoftLogin != null) {
                    this.microsoftLogin.cancel();
                    this.microsoftLogin = null;
                }
            });
            this.microsoftAlert.method13603(true);
        });
    }

    private static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String candidate = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (!line.isEmpty() && ResourceRegistry.JelloLightFont20.getWidth(candidate) > width) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }

        lines.add(line.toString());
        return lines;
    }

    private void hideMicrosoftAlert() {
        if (this.microsoftAlert != null) {
            this.microsoftAlert.method13603(false);
            this.removeChildren(this.microsoftAlert);
            this.microsoftAlert = null;
        }
    }

    private void deleteAltAlert() {
        AlertComponent title = new AlertComponent(ComponentType.HEADER, JelloText.t("screens.altmanager.deleteTitle", "Delete?"), 50);
        AlertComponent firstLine = new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("screens.altmanager.deleteLine1", "Are you sure you want"), 15);
        AlertComponent secondLine = new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("screens.altmanager.deleteLine2", "to delete this alt?"), 40);
        AlertComponent button = new AlertComponent(ComponentType.BUTTON, JelloText.t("screens.common.delete", "Delete"), 50);
        this.addToList(this.deleteAlert = new Alert(this, "delete", true, "Delete", title, firstLine, secondLine, button));
    }

    @Override
    public void draw(float partialTicks) {
        this.drawBackground();
        GuiUx.floatingPanel(
                (int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21014),
                114,
                (int) ((float) Minecraft.getInstance().getWindow().getScreenWidth() * this.field21015) - this.titleOffset,
                Minecraft.getInstance().getWindow().getScreenHeight() - 119 - this.titleOffset,
                ClientColors.LIGHT_GREYISH_BLUE.getColor()
        );
        this.method13367();
        this.drawTitle();
        super.draw(partialTicks);
        this.info.setPickerOpen(this.proxyPicker.isOpen());
        this.proxyPicker.draw(this.mouseX, this.mouseY, 1.0F);
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (this.proxyPicker.click(mouseX, mouseY)) {
            return true;
        }
        float[] field = this.info.proxyField();
        if (mouseButton == 0 && field != null && !this.alertShowing()
                && mouseX >= field[0] && mouseX < field[0] + field[2] && mouseY >= field[1] && mouseY < field[1] + field[3]) {
            this.openProxyPicker(field);
            return true;
        }
        return super.onClick(mouseX, mouseY, mouseButton);
    }

    private boolean alertShowing() {
        return this.loginDialog != null && this.loginDialog.isHovered() || this.deleteAlert != null && this.deleteAlert.isHovered()
                || this.microsoftAlert != null && this.microsoftAlert.isHovered();
    }

    /** No proxy, each proxy, Manage proxies…; opens under the field, or over it when there is no room below. */
    private void openProxyPicker(float[] field) {
        UUID uuid = Info.uuid(this.info.account());
        if (uuid == null) {
            return;
        }
        ProxyStore store = ProxyStore.get();
        String chosen = store.accountProxy(uuid);
        List<ProxyPicker.Item> items = new ArrayList<>();
        items.add(ProxyPicker.Item.of(com.mentalfrostbyte.jello.i18n.JelloText.t("proxy.ui.none", "No proxy"),
                com.mentalfrostbyte.jello.i18n.JelloText.t("proxy.ui.direct", "connect directly"), chosen == null,
                () -> store.setAccountProxy(uuid, null)));
        ProxyPicker.addProxies(items, chosen, id -> store.setAccountProxy(uuid, id));
        float h = ProxyPicker.height(null, items);
        float below = field[1] + field[3] + 6;
        float y = below + h <= this.heightA - 10 ? below : Math.max(10, field[1] - 6 - h);
        this.proxyPicker.open(field[0], y, field[2], null, items);
    }

    private void drawTitle() {
        int xPos = this.xA + this.titleOffset;
        int yPos = this.yA + this.titleOffset;
        int color = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.8F);
        GuiUx.text(ResourceRegistry.JelloLightFont40, (float) xPos, (float) yPos, "Jello", color);
        GuiUx.text(ResourceRegistry.JelloLightFont25, (float) (xPos + GuiUx.afterJello(ResourceRegistry.JelloLightFont40)), (float) (yPos + 15), JelloText.t("screens.altmanager.title", "Alt Manager"), color);
    }

    private void method13367() {
        float var3 = 1.0F;

        for (CustomGuiScreen var5 : this.alts.getChildren()) {
            if (!(var5 instanceof VerticalScrollBar)) {
                for (CustomGuiScreen var7 : var5.getChildren()) {
                    if (var7 instanceof AccountUI accountUI) {
                        if (var7.getYA() <= Minecraft.getInstance().getWindow().getScreenHeight() && this.alts.method13513() == 0) {
                            if (var3 > 0.2F) {
                                accountUI.field20805.changeDirection(Animation.Direction.FORWARDS);
                            }

                            float var9 = SmoothInterpolator.interpolate(accountUI.field20805.calcPercent(), 0.51, 0.82, 0.0, 0.99);
                            accountUI.method13284((int) (-((1.0F - var9) * (float) (var7.getWidthA() + 30))));
                            var3 = accountUI.field20805.calcPercent();
                        } else {
                            accountUI.method13284(0);
                            accountUI.field20805.changeDirection(Animation.Direction.FORWARDS);
                        }
                    }
                }
            }
        }
    }

    private void method13368() {
        for (CustomGuiScreen screen : this.alts.getChildren()) {
            if (!(screen instanceof VerticalScrollBar)) {
                for (CustomGuiScreen child : screen.getChildren()) {
                    AccountUI accountUI = (AccountUI) child;
                    accountUI.setAccountListRefreshing(false);
                }
            }
        }
    }

    private boolean method13369() {
        for (CustomGuiScreen var5 : this.alts.getChildren()) {
            if (!(var5 instanceof VerticalScrollBar)) {
                for (CustomGuiScreen var7 : var5.getChildren()) {
                    if (var7.method13280() != 0 && var7.getXA() > this.widthA) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    private int method13370() {
        int var3 = 0;

        for (CustomGuiScreen var5 : this.alts.getChildren()) {
            if (!(var5 instanceof VerticalScrollBar)) {
                for (CustomGuiScreen ignored : var5.getChildren()) {
                    var3++;
                }
            }
        }

        return var3;
    }

    private void drawBackground() {
        int var3 = this.getHeightO() * -1;
        float var4 = (float) this.getWidthO() / (float) this.getWidthA() * -114.0F;
        if (this.field21008) {
            this.field21006 = (float) ((int) var4);
            this.field21005 = var3;
            this.field21008 = false;
        }

        float var5 = var4 - this.field21006;
        float var6 = (float) (var3 - this.field21005);
        GuiUx.image((float) this.field21005, this.field21006, (float) (this.getWidthA() * 2), (float) (this.getHeightA() + 114), Resources.panoramaPNG);
        float var7 = 0.5F;
        if (var4 != this.field21006) {
            this.field21006 += var5 * var7;
        }

        if (var3 != this.field21005) {
            this.field21005 = (int) ((float) this.field21005 + var6 * var7);
        }

        GuiUx.rect(0.0F, 0.0F, (float) this.getWidthA(), (float) this.getHeightA(), RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.95F));
    }

    @Override
    public void keyPressed(int keyCode) {
        if (keyCode == 256 && this.proxyPicker.isOpen()) {
            this.proxyPicker.close();
            return;
        }
        super.keyPressed(keyCode);
        if (keyCode == 256) {
            if (this.microsoftLogin != null) {
                this.microsoftLogin.cancel();
            }

            Minecraft.getInstance().gui.setScreen(new TitleScreen());
        }
    }

    @Override
    public JsonObject toConfigWithExtra(JsonObject config) {
        this.accountManager.saveAlts();
        return config;
    }

    @Override
    public void loadConfig(JsonObject config) {
        for (CustomGuiScreen var5 : this.alts.getChildren()) {
            if (!(var5 instanceof VerticalScrollBar)) {
                for (CustomGuiScreen var7 : var5.getChildren()) {
                    this.alts.method13234(var7);
                }
            }
        }

        this.updateAccountList(true);
    }

    public void updateAccountList(boolean forceRefresh) {
        List<Account> var5 = AccountSorter.sortByInputAltAccounts(this.accountManager.getAccounts(), this.accountSortType, this.accountFilter, this.searchBox.getText());
        this.runThisOnDimensionUpdate(new AccountListUpdater(this, this, var5, forceRefresh));
    }

    public int method13374() {
        return Minecraft.getInstance().getWindow().getScreenHeight() / 12 + 280 + Minecraft.getInstance().getWindow().getScreenHeight() / 12;
    }

    // $VF: synthetic method
    public static ScrollableContentPanel method13382(AltManagerScreen instance) {
        return instance.alts;
    }

    // $VF: synthetic method
    public static ScrollableContentPanel method13383(AltManagerScreen instance, ScrollableContentPanel var1) {
        return instance.alts = var1;
    }

    // $VF: synthetic method
    public static float method13384(AltManagerScreen instance) {
        return instance.field21014;
    }

    // $VF: synthetic method
    public static int getTitleOffset(AltManagerScreen instance) {
        return instance.titleOffset;
    }

    // $VF: synthetic method
    public static void method13386(AltManagerScreen instance, Account var1, boolean var2) {
        instance.method13360(var1, var2);
    }
}