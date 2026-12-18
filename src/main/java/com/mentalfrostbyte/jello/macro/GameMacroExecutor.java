package com.mentalfrostbyte.jello.macro;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.util.StringUtil;
import org.apache.commons.lang3.StringUtils;

/**
 * Runs macro steps in game: {@code .} lines through Sigma's {@link CommandManager} (exactly as if typed), {@code /}
 * lines with {@link ClientPacketListener#sendCommand} and chat with {@link ClientPacketListener#sendChat} (both signed
 * as vanilla does; chat still passes Sigma's own chat hook).
 */
final class GameMacroExecutor implements MacroExecutor {
    @Override
    public void execute(MacroStep step) throws MacroException {
        switch (step) {
            case MacroStep.SigmaCommand command -> {
                CommandManager commands = Client.getInstance().commandManager;
                if (commands == null || !commands.handleChatMessage(normalize(command.text()))) {
                    throw new MacroException(JelloText.t("macro.noCommands", "Jello commands are not available"));
                }
            }
            case MacroStep.ServerCommand command -> connection().sendCommand(normalize(command.command()));
            case MacroStep.Chat chat -> connection().sendChat(normalize(chat.text()));
            case MacroStep.Wait ignored -> {
            }
        }
    }

    @Override
    public void report(String message) {
        MinecraftUtil.addChatMessage(CommandManager.CHAT_PREFIX + " " + message);
    }

    /** What the chat box does to a typed line before sending it ({@code ChatScreen.normalizeChatMessage}). */
    private static String normalize(String text) {
        return StringUtil.trimChatMessage(StringUtils.normalizeSpace(text.trim()));
    }

    private static ClientPacketListener connection() throws MacroException {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null || Minecraft.getInstance().player == null) {
            throw new MacroException(JelloText.t("macro.notInWorld", "not in a world"));
        }
        return connection;
    }
}
