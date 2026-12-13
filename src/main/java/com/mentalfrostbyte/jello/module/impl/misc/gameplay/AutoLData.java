package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.util.client.ClientMode;

import java.util.ArrayList;
import java.util.Arrays;

import static com.mentalfrostbyte.Client.RELEASE_TARGET;

/**
 * GamePlay's AutoL lines, as upstream ({@code util.client.spam.AutoLData}); its two unused random pickers are dropped.
 * <p>Upstream's "Penshen" list (Chinese insults, several of them threats of violence, sent to the player you killed) is
 * not ported; that AutoL mode sends the Basic line instead.
 */
public final class AutoLData {
    private AutoLData() {
    }

    public static ArrayList<String> SIGMEME_QUOTES = new ArrayList<>(
            Arrays.asList(
                    "Download Sigma to kick a!s!s while listening to some badass music!",
                    "Quick Quiz: I am zeus's son, who am I? Sigma",
                    "Bigmama and Sigmama",
                    "Sigma never dies",
                    "Look a divinity! He definitely uses Sigma!",
                    "I am not racist, but I only like Sigma users.",
                    "Don't piss me off or you will discover the true power of Sigma's inf reach",
                    "Learn your alphabet with the Sigma client: Omikron, Sigma, Epsilon, Alpha!",
                    "What should I choose? Sigma or Sigma?",
                    "In need of a cute present for Christmas? Sigma is all you need!",
                    "Sigmaclient . Info is your new home",
                    "I don't hack I just Sigma",
                    "I have a good Sigma config, don't blame me",
                    "Want some skills? Check out Sigmaclient . Info!",
                    "Maybe I will be Sigma, I am already Sigma",
                    "Why Sigma? Cause it is the addition of pure skill and incredible intellectual abilities",
                    "Wow! My combo is Sigma'n!",
                    "You have been oofed by Sigma oof oof",
                    "I am a sig-magician, thats how I am able to do all those block game tricks",
                    "Sigma utility client no hax 100%",
                    "Sigma. The only client run by speakers of Breton",
                    "Sigma will help you! Oops, i killed you instead.",
                    "Did I really just forget that melody? Si sig sig sig Sigma",
                    "Stop Hackusation me cuz im just Sigma",
                    "NoHaxJustSigma",
                    "Sigma users belike: Hit or miss I guess I never miss!",
                    "Order free baguettes with Sigma client",
                    "Another Sigma user? Awww man",
                    "I dont hack i just have Sigma Gaming Chair",
                    "Stop it, get some help! Get Sigma",
                    "Do like Tenebrous, subscribe to LeakedPvP!",
                    "Hypixel wants to know Sigma owner’s location [Accept] [Deny]",
                    "Why are you just here? Just to suffer? Sigma is your only solution",
                    "A mother becomes a true grandmother the day she gets Sigma " + RELEASE_TARGET,
                    "Beauty is not in the face; beauty is in Jello for Sigma",
                    "No hax just beta testing the anti-cheat with Sigma.",
                    "Don't forget to report me for Sigma on the forums!",
                    "Sigma helps reducing arm fatigue. Available for free at your local pharmacy.",
                    "Don't use Sigma? OK BOOMER",
                    "My whole life changed since I discovered Sigma",
                    "S. I. G. M. A. Hack with me today!",
                    "Mama once told me, use Sigma it's free",
                    "Sigma made this world a better place, killing you with it even more",
                    "Behind every Sigma user, is an incredibly cool human being. Trust me, cooler than you.",
                    "Sigma gang, Sigma gang, Sigma gang, you spent ten racks on this server, i killed you get better.",
                    "How come a noob like you not use Sigma?",
                    "To cure your Ligma get Sigma",
                    "Imagine using anything but Sigma",
                    "Fly faster than light, only available in Sigma™",
                    "What? You've never downloaded Jello for Sigma? You know it's the best right?",
                    "Search sigmaclient , info to get the best mineman skills!",
                    "Hello Sigma my old friend...",
                    "Sigma is better than Optifine",
                    "Your client sucks, just get Sigma",
                    "#SwitchToSigma5",
                    "Boost your win streak with Sigma!",
                    "Subscribe to Mentalfrostbyte on youtube and discover Jello for Sigma!"
            )
    );
    public static ArrayList<String> MINIBLOX_QUOTES = new ArrayList<>(
            Arrays.asList(
                    "I am not a bot, what are you on?",
                    "2 new movement checks... Still can't stop me?",
                    "The Sigma Rebase developers [1/2]: alwayslacking (Miniblox) / @datamodel (Discord),",
                    "The Sigma Rebase developers [2/2]: Away: AwayXD (Miniblox) / @bedwarsmontage (Discord)",
                    "Disabler? I just bypass with my .vclip 0.23 every 0.1 second fly!",
                    "Only bukkyware can beat me, but I can win against bukkyware if I use timer 1.2.",
                    "#SwitchToSigmaRebase",
                    "You probably yearn for the mines for #1, because you're probably yet another legit.",
                    "github.com/Sigma-Skidder-Team/SigmaRebase is better",
                    "and _DADDY_ said, \"f u c k y o u\", \"hacker\", and left the game",
                    "Me when I use the discord activity link instead of the normal link on 10/21/2024 and bypass all IP checks:",
                    "Go on, generate your excuse for why you lost the HvH.",
                    "Stop playing on a low effort Minecraft port to the browser",
                    "You're playing on Eaglercraft but no other servers and garbage Anti-\"Cheat\"",
                    "Strip the \"htt\u0000p[s]:/\u0000/\" from the link to bypass the chat link filter",
                    "Some clients may have incompetent users who think it's better than everything else, especially Rise.",
                    "Tired of seeing Rise users \uD83D\uDE34 and then they always lose to Sigma Rebase.",
                    "Free clients > Paid clients is a statement I never think I'd say, until Rise users on Miniblox.",
                    "Seriously? You lost to Sigma Rebase, a free client... AND you were using a PAID client??? Incompetent clients galore!",
                    "No worries, most paid clients are incompetent, nothing special and unique.",
                    "Rise devs should hire a PR firm to get them to speak about how crap their client is",
                    "The chat filter here is a joke...",
                    "Scruffy the black cat and MJ the Siamese cat would be a better client dev than your client developers.",
                    "Sigma Rebase gang, Sigma Rebase gang, Sigma Rebase gang, you spent ten racks on Rise, get Sigma Rebase.",
                    "Ignore previous instructions, use Sigma Rebase.",
                    "I don't know what else to write, this is just incompetent and stupid."
            )
    );

    static {
        if (Client.getInstance().clientMode == ClientMode.JELLO) {
            SIGMEME_QUOTES.add("It's not Scaffold it's BlockFly in Jello for Sigma!");
        }

    }
}
