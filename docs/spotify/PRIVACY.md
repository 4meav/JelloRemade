# Jello and Spotify: privacy text (draft for the website)

Draft for the Jello website (user step U5). The in-game Privacy page says the same in short. Nothing here is live until
it is published; the in-game "Privacy" link opens the in-game page until there is a website address for it.

## Spotify in Jello

Jello can connect to your Spotify account so you can see and control what Spotify plays while you are in Minecraft.
This is optional and off until you set it up.

**Who Jello talks to.** Jello's Spotify connection runs on your computer. Jello talks to Spotify directly, through a
Spotify app that you create and own. Jello's makers run no server for it and receive nothing from it.

**What Jello asks Spotify for.** When you sign in, Spotify asks you to allow these permissions:

- see what is playing, your devices and your queue (`user-read-playback-state`, `user-read-currently-playing`);
- control playback: play, pause, skip, seek, volume, shuffle, repeat and the device (`user-modify-playback-state`);
- see your recently played songs (`user-read-recently-played`);
- see your playlists, including private and collaborative ones (`playlist-read-private`, `playlist-read-collaborative`);
- see and change your Liked Songs, only when you press "+" (`user-library-read`, `user-library-modify`).

Jello uses this only to show it in Jello and to do what you ask. It also sends Spotify the searches you type in Jello.

**What Jello keeps.**

- Your sign-in (Spotify's access and refresh tokens): in Windows Credential Manager on Windows; in memory only on macOS
  and Linux, where it is gone when Jello closes.
- Your Client ID, your Spotify account's display name and your Spotify settings (show in HUD, how often to check):
  in Jello's settings file on your computer.
- Song names, lists and album art: in memory only, gone when Jello closes. Jello never saves Spotify's album art to
  disk.

Nothing is sent to Jello's makers or to anyone other than Spotify.

**How to stop.** Press Disconnect in Jello Settings › Music: Jello deletes the sign-in and everything it read from
Spotify at once. You can also remove Jello's access on Spotify's site under Account › Manage apps. Spotify's own
privacy policy covers what Spotify does with your data: https://www.spotify.com/legal/privacy-policy/
