package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * GamePlay's AutoL lines, as upstream ({@code util.client.spam.AutoLData}); its two unused random pickers are dropped.
 * <p>Upstream's "Penshen" list (Chinese insults, several of them threats of violence, sent to the player you killed) is
 * not ported; that AutoL mode sends the Basic line instead.
 * <p>Jello rename: upstream's "Sigmeme" list (Sigma ads and puns, and Sigma community plugs) and its "Sigmeme" mode are
 * gone, and so are the Miniblox lines that named Sigma Rebase (its developers, GitHub link and plugs).
 */
public final class AutoLData {
    private AutoLData() {
    }

    public static ArrayList<String> MINIBLOX_QUOTES = new ArrayList<>(
            Arrays.asList(
                    "I am not a bot, what are you on?",
                    "2 new movement checks... Still can't stop me?",
                    "Disabler? I just bypass with my .vclip 0.23 every 0.1 second fly!",
                    "Only bukkyware can beat me, but I can win against bukkyware if I use timer 1.2.",
                    "You probably yearn for the mines for #1, because you're probably yet another legit.",
                    "and _DADDY_ said, \"f u c k y o u\", \"hacker\", and left the game",
                    "Me when I use the discord activity link instead of the normal link on 10/21/2024 and bypass all IP checks:",
                    "Go on, generate your excuse for why you lost the HvH.",
                    "Stop playing on a low effort Minecraft port to the browser",
                    "You're playing on Eaglercraft but no other servers and garbage Anti-\"Cheat\"",
                    "Strip the \"htt\u0000p[s]:/\u0000/\" from the link to bypass the chat link filter",
                    "Some clients may have incompetent users who think it's better than everything else, especially Rise.",
                    "Free clients > Paid clients is a statement I never think I'd say, until Rise users on Miniblox.",
                    "No worries, most paid clients are incompetent, nothing special and unique.",
                    "Rise devs should hire a PR firm to get them to speak about how crap their client is",
                    "The chat filter here is a joke...",
                    "Scruffy the black cat and MJ the Siamese cat would be a better client dev than your client developers.",
                    "I don't know what else to write, this is just incompetent and stupid."
            )
    );
}
