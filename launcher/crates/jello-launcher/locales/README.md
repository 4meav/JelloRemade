# Translating the Jello launcher

Thank you for helping. These files hold every word the launcher shows. One file per language:

| File | Language |
|---|---|
| `en.json` | English: the source, always complete |
| `de.json` | Deutsch |
| `es.json` | Español |
| `fr.json` | Français |
| `pt-BR.json` | Português (Brasil) |
| `pl.json` | Polski |
| `ru.json` | Русский |
| `ja.json` | 日本語 |
| `zh-Hans.json` | 简体中文 |

The files are built into the launcher, so a change shows up in the next build.

## How to help

1. Fork the repository on GitHub and edit your language's file (the GitHub web editor is fine).
2. Fix the words you know are wrong or clumsy. When you have read a word and it is right, add its key to
   `status/<language>.json` under `"reviewed"` with an empty value, like `"skins.wear": ""`. The build's
   language test fills in a short hash of the English text you checked (`JELLO_I18N_WRITE=1 cargo test -p
   jello-core --test i18n_files`); a maintainer can run it for you. When the English text changes later, the
   hash no longer matches and that key counts as a draft again until someone reviews it once more.
3. Open a pull request. Say which part of the launcher you checked.

Every language started as a machine draft. The Settings → Language list shows "Draft · 12% reviewed" until a
native speaker has reviewed at least 90% of the keys; then the note goes away.

## The format

i18next v4 JSON with flat keys:

```json
{
  "settings.general.motion.title": "Bewegung",
  "media.count_one": "{{count}} Element",
  "media.count_other": "{{count}} Elemente"
}
```

- **Keys** never change: only the text after the colon is yours. Keep the file sorted by key (a test checks it,
  and `JELLO_I18N_WRITE=1` sorts it for you, see below).
- **Placeholders** such as `{{name}}`, `{{count}}` or `{{version}}` are filled in by the launcher. Keep each one
  exactly as it is, but move it wherever your grammar needs it.
- **A missing key** shows in English. Leave a key out rather than leaving its text empty.
- **Plurals** are separate keys with a suffix. Your language needs these forms:

  | Language | Forms |
  |---|---|
  | English, Deutsch, Español | `_one` (1), `_other` |
  | Français, Português (Brasil) | `_one` (0 and 1), `_other`; `_many` for millions is optional |
  | Polski | `_one` (1), `_few` (2–4, 22–24, …), `_many` (0, 5–21, 25–31, …), `_other` |
  | Русский | `_one` (1, 21, 31, …), `_few` (2–4, 22–24, …), `_many` (0, 5–20, 25–30, …), `_other` |
  | 日本語, 简体中文 | `_other` only |

  Any language may add `_zero` for a nicer text when the count is 0 ("No screenshots yet").

## Words that are never translated

Product and brand names stay as they are in every language:

- **Jello**, **Jello Orbit**, **Orbit**, **Jello Launcher**
- **Minecraft**, **Fabric**, **Java**, **Microsoft**, **Xbox**, **Mojang**, **Modrinth**, **GitHub**, **Windows**,
  **macOS**, **Linux**
- the modes **Jello** and **Legit**
- version numbers, profile names, folder paths, server names, player names and anything else that comes from the
  player or the internet

## Length

- The sidebar is narrow: nav labels (`nav.*`) should stay under about 16 characters, or they end in "…".
- Buttons and the choices of a segmented control size to their words, but very long words push other things
  aside. Prefer the short everyday word.
- Row titles and subtitles may wrap to two lines.

If you can, check your language in the launcher itself (below), or ask in your pull request for screenshots.

## Seeing your language

```
cd launcher
cargo run -p jello-launcher -- --lang de
cargo run -p jello-launcher -- --snapshot settings settings-de.png --lang de
```

`JELLO_SYSTEM_LANG=de` makes the launcher believe the computer's language is German ("Match this computer").

`JELLO_TEXT_OVERFLOW=1` lists, while the launcher runs, every text that doesn't fit its box: "wide" (runs past it),
"tall" (wraps into more lines than there is room for) or "cut" (ends in "…"). A shorter word usually fixes it.

```
JELLO_TEXT_OVERFLOW=1 cargo run -p jello-launcher -- --snapshot settings settings-de.png --lang de
```

## Checks

`cargo test -p jello-core --test i18n_files` checks every file: keys that English doesn't have, placeholders that
differ from English, missing plural forms, empty texts, and sorting. To sort the files and drop keys English no
longer has:

```
JELLO_I18N_WRITE=1 cargo test -p jello-core --test i18n_files
```

For developers: write new text as `t!("area.thing")` (or `t!("area.thing", name = value)`) from `jello_core::t`,
and add the key to `en.json` only. The other languages fall back to English until someone translates it.
