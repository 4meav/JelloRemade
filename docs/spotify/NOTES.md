# Spotify: release notes, changelog and logo files

## Release notes (for `launcher/release/notes/client-6.0.0-beta.5.md`)

Under "What's new":

- **Spotify (experimental)**: Jello can show and control the Spotify app on your PC, phone or speaker: in Now Playing,
  the Click GUI music panel (Search, Liked Songs, Recently Played, your playlists), the HUD corner, the status pill and
  toasts. Each player connects their own free Spotify app in Jello Settings › Music; playing from Jello needs Spotify
  Premium, and Free accounts can still watch. YouTube music in Jello is now called **Jello Music**, and only one of the
  two plays at a time. While Spotify plays, Minecraft's own music stops (jukeboxes still play), and the Spotlight
  has Spotify rows: type "spotify". It is off when Jello's Spotify switch is off.

Under "Known issues":

- Spotify in Jello is experimental. On macOS and Linux you sign in to Spotify again each time Jello starts.

## In-game changelog entry (for `ChangelogData`)

Title: **Spotify, experimental**. Text: "Jello can now show and control Spotify, on this PC or any other device. Set it
up once in Jello Settings › Music with your own free Spotify app; playing needs Premium. YouTube music is now Jello
Music." Art: a capture of Now Playing with the demo account (`tests/visual/scenarios/spotify-nowplaying.txt`).

## Spotify's logo files (user step U3)

Jello draws plain placeholders (a ring for the icon, a dashed "logo" box for the full logo) until Spotify's official
files are added. Put the unmodified files from Spotify's Design & Branding page here, with these names:

| File | What |
|---|---|
| `src/main/resources/assets/sigma/gui/music/spotify/icon-white.png` | Spotify icon, white (dark surfaces) |
| `src/main/resources/assets/sigma/gui/music/spotify/icon-black.png` | Spotify icon, black (light surfaces) |
| `src/main/resources/assets/sigma/gui/music/spotify/logo-white.png` | Full logo, white |
| `src/main/resources/assets/sigma/gui/music/spotify/logo-black.png` | Full logo, black |

The code picks them up by itself (`SpotifyMarks`). The full logo is drawn at least 70 px wide and the icon at least
21 px, as Spotify's rules ask; if the full logo's width-to-height isn't 3.3, change `SpotifyMarks.LOGO_ASPECT`.
