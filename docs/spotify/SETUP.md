# Spotify in Jello (experimental)

Jello can show and control the Spotify app you already use, on this PC, your phone or a speaker. The music keeps
playing in Spotify; Jello is a remote. Nothing from Spotify is mixed into Jello Music's lists, and only one of the two
plays at a time.

Spotify only lets a personal app reach its owner and five other people, so every player makes their own free Spotify
app once. It takes about two minutes.

## What you need

- A Spotify account. Playing, pausing and skipping from Jello need **Spotify Premium**. A Free account still sees what
  is playing, its playlists and Liked Songs (Jello switches to "view only" by itself).
- Spotify switched on in Jello's feature switches, and the Jello or Jello Legit mode.

## Make your Spotify app

1. Open Jello Settings › Music and press **Set up** next to Spotify.
2. Press **Open the Spotify developer dashboard**, sign in, and choose **Create app**.
3. Fill in:
   - **App name:** anything, for example "My Jello player". Spotify doesn't allow names starting with "Spot".
   - **Redirect URI:** `http://127.0.0.1:43821/callback` (press **Copy** in Jello). Use `127.0.0.1`, not `localhost`.
   - **API:** Web API.
4. Save, open the app's settings, and copy its **Client ID**. Never copy the Client secret: Jello doesn't need it.
5. Paste the Client ID into Jello and press **Continue in browser**. Spotify asks you to allow Jello; Jello finishes
   by itself when you come back.

## Using it

- **Now Playing** (the music player's big screen): the chip at the top left picks Jello Music or Spotify; the chip at
  the right picks the device Spotify plays on. The "+" next to the song adds it to Liked Songs.
- **Click GUI music panel**: the switch under "Jello music" shows Spotify's side, with Search, Liked Songs, Recently
  Played and your playlists. Lists show 20 songs; "OPEN SPOTIFY" opens the rest in Spotify.
- **HUD**: the song in the bottom-left corner, the status pill and a toast when the song changes. Jello Settings ›
  Music turns them off and sets how often Jello checks Spotify (2, 4 or 10 seconds).
- **Minecraft's music**: while Spotify plays, the menu and game soundtrack stop, and come back when Spotify pauses or
  stops. Jukeboxes, note blocks and every other sound play as usual. Turn it off in Jello Settings › Music ("Stop
  Minecraft's music while Spotify plays").
- **Spotlight**: type "spotify" for play/pause, next and previous song, Play Liked Songs and search. "spotify" and
  some words (for example "spotify night drive") searches Spotify in the Click GUI music panel. With a Free account
  only the search rows stay, once Spotify has said "Premium required" (or you chose "Show what's playing only").

## Sign-in and privacy

- On Windows the sign-in is kept in Windows Credential Manager. On macOS and Linux it is kept in memory only, so you
  sign in again each time Jello starts.
- Your Client ID and the Spotify settings are kept in Jello's folder. Song names and album art stay in memory.
- **Disconnect** in Jello Settings › Music deletes the sign-in at once. You can also remove Jello's access on Spotify's
  site (Account › Manage apps).

## When something goes wrong

| What you see | What to do |
|---|---|
| "Couldn't connect" with an address to copy | The redirect URI in your Spotify app must be exactly `http://127.0.0.1:43821/callback`. |
| "Spotify doesn't know this Client ID" | Copy the Client ID again from your app's page in the dashboard. |
| "Playback control needs Premium" | Free accounts can only watch. Choose "Show what's playing only". |
| "No Spotify device" | Open Spotify on your PC or phone and play something once, then press Refresh under "Play on". |
| "Spotify limit reached" | Your app used its quota for now. Jello waits, then tries again. |
