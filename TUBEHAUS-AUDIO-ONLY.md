# TubeHaus audio-only listening (draft)

On Android, open a video's player settings and turn on **Audio only (driving)**.
It applies to the current item and subsequent queue items until switched off or the app's playback session is recreated. On Android, switching changes the selected video track without reopening the media or changing whether playback is paused. The player replaces the picture with an Audio only panel. Home and screen lock keep the sound playing without opening picture-in-picture. Normal video returns when switched off, subject to the existing music and Android Auto audio-only rules.

This controls local playback; disconnect casting before turning it on. It is not a dedicated Android Auto interface or a hands-free driving dashboard. Use existing notification, Bluetooth or lock-screen playback controls.

The Android player disables video track selection. Separate DASH audio can therefore play without downloading video segments. Combined files or live streams may still carry video bytes; this is not an MP3 conversion or download feature.

## Continuous playback

- Queues and playlists already advance automatically.
- **Autoplay related videos**, now available in the player settings, controls whether related suggestions continue after the queue ends. Turning it off cancels an outstanding next-item countdown; it does not disable queue playback.
- Calm mode prevents automatic video advancement, including queued videos.
- Sleep timers and repeat settings retain their existing behaviour.
- Music queues advance using their own queue, repeat and radio logic.
- Audio-only mode remains active across ordinary video queue transitions.

## Validation required before release

Before shipping, test a signed preview on a physical phone. The public stable release is separate.

Check on a phone: toggle while playing and paused; verify position and audio; lock the screen; advance two queued items; inspect network traffic for absence of video segment requests with a DASH source; turn video back on; test combined/live sources; confirm autoplay off cancels the suggestion countdown while explicit queues still advance; check Calm mode and sleep timers. Verify that enabling while casting is rejected.

Build and run the project's tests using DEVELOPMENT.md before merging.
