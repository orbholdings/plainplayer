# PlainPlayer 3.4.1 preview: Online Video

These are historical notes about the saved-link shelf. For the built-in TubeHaus player introduced in 3.5.0, see the [current user guide](USER-GUIDE.md#use-online-video-and-watch-later).

Open **Online Video** on Home. Choose **Add YouTube link**, paste the link for a single video, optionally name it, and save. On TV you can also type the 11-character video ID using the remote. Select the saved item and press Play in the official embedded YouTube player. If embedding is unavailable, select **Open in YouTube**. If the standalone TubeHaus app is installed and advertises support for the link, the same screen shows **Open in TubeHaus**.

Saved links live on the device, separately for each adult profile. The shelf is unavailable in child profiles. PlainPlayer doesn't download YouTube audio or video or send saved links to a server. The official YouTube player needs internet and can show ads. Some videos can't be embedded. The existing Music library and offline import are separate. No YouTube API key or TubeHaus server is required for this feature.

The Android package handoff uses a canonical YouTube URL. No TubeHaus source or stream extraction is included in PlainPlayer.

## Device checks before release

- Samsung: add a YouTube share link, reopen PlainPlayer to confirm it remains saved, start the embedded player, and check the external fallback with a video that disallows embedding.
- Mi Box: use the remote to reach Online Video, enter a video ID, move between the player and fallback buttons, and return with Back.
- With TubeHaus installed, verify the saved link opens the same video there. Without it, the separate button should not appear.
- Verify Music imports and offline playback still work. This is a development-signed preview, not a public store release.

## PlainPlayer 3.4.2 follow-up

- The same bottom navigation appears on Home, Music, Online Video and the TorBox Library/Offline screens.
- Embedded playback pauses when its screen is no longer visible. PlainPlayer saves the latest playback checkpoint locally. Go back to Online Video, choose **Resume at…**, then use YouTube's play control.
- **Open YouTube Watch Later** opens the private list in YouTube, using the account signed in there. YouTube does not expose that special list through its official Data API, so this is not a sync.
- Use YouTube's **Share → PlainPlayer** on videos you want to save, or use **Import links or a playlist file**. Import accepts pasted links, a text list, or CSV with video IDs in the first column. If an export includes a Watch Later file, select the CSV or text file itself, not the entire archive.
