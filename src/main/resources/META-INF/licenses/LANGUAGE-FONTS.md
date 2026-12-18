# Fonts Jello downloads for some languages

Jello's own faces lack some Polish and Russian letters and all Chinese and Japanese ones. For those languages the client and the launcher download one of the fonts below the first time the language is used. Neither app ships the font files themselves.
- Each file comes unmodified from Google Fonts' repository at commit `f8656d9819bfc7754f09a597410c58825a5efcfc`. Its SHA-256 is checked before every use.
- Both apps keep the files in one cache folder: `%LOCALAPPDATA%\Jello\fonts`, `~/Library/Caches/Jello/fonts` or `~/.cache/Jello/fonts`.
- The client draws them at the weights of its own light, regular and medium faces. It makes those instances itself and keeps no modified font file.

| Font | File | Used for | Licence (full text here) | Source |
|---|---|---|---|---|
| Inter | `Inter[opsz,wght].ttf` | Polish, Russian | SIL OFL 1.1 (`inter-OFL-1.1.txt`) | <https://github.com/google/fonts/tree/f8656d9819bfc7754f09a597410c58825a5efcfc/ofl/inter> |
| Noto Sans SC | `NotoSansSC[wght].ttf` | Chinese (Simplified) | SIL OFL 1.1 (`noto-sans-sc-OFL-1.1.txt`) | <https://github.com/google/fonts/tree/f8656d9819bfc7754f09a597410c58825a5efcfc/ofl/notosanssc> |
| Noto Sans JP | `NotoSansJP[wght].ttf` | Japanese | SIL OFL 1.1 (`noto-sans-jp-OFL-1.1.txt`) | <https://github.com/google/fonts/tree/f8656d9819bfc7754f09a597410c58825a5efcfc/ofl/notosansjp> |
