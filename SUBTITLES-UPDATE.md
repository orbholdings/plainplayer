# PlainPlayer 3.3.1 — Automatic subtitles

Install over the existing app. The Christmas calendar remains included.

For identified films and episodes, embedded subtitles in your preferred languages are used first. If absent, PlainPlayer searches the public OpenSubtitles v3 Stremio add-on and downloads a matching subtitle. No API key is required for this route. Only the title/episode ID is sent, not your playback URL or TorBox credentials.

The default for an unset subtitle preference is now preferred-language subtitles (English initially). Saved Off and Foreign dialogue only preferences are preserved. Select SUBS → Automatic to enable full subtitles. Settings → Online subtitles can disable automatic online searches separately.

SUBS → Find online subtitles / try another lists alternatives ranked by language order and overlap with the release filename. Matching is best effort, not a guarantee of frame-perfect timing. The timing shift in Settings applies when selecting/downloading again; positive values display captions later. Downloaded files are cached.

Foreign dialogue only downloads only explicitly marked forced subtitles; full dialogue is never substituted. The personal API-key route remains available as a manual alternative. Provider failures do not stop playback.

Unidentified local and raw library files without a confirmed title ID are not guessed automatically. Embedded subtitles and manually chosen subtitle files remain supported. Downloaded subtitles currently play on this device, not Cast.

Requests are invalidated when switching videos or manually choosing subtitles. Attaching subtitles retains playback position and play/pause state.

Tests cover language/release ranking, forced filtering, exact episode addressing, SRT/VTT timing and media identity preservation. Public film/episode searches and subtitle download were checked live during development. Physical phone/TV playback has not been tested here.
