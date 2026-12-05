# PlainPlayer user guide

[Back to PlainPlayer](README.md) · [Download the latest Android APK](https://github.com/orbholdings/plainplayer/releases/latest)

1. [Install or update](#install-or-update)
2. [Play files and build a music library](#play-files-and-build-a-music-library)
3. [Use Online Video and Watch Later](#use-online-video-and-watch-later)
4. [Manage playlists, profiles and backups](#manage-playlists-profiles-and-backups)
5. [Playback, subtitles and the TV remote](#playback-subtitles-and-the-tv-remote)
6. [Connect your TorBox account](#connect-your-torbox-account)
7. [Optional online sources, Cast and Android Auto](#optional-online-sources-cast-and-android-auto)
8. [Troubleshoot](#troubleshoot)

## Install or update

**Android phone or tablet**

1. Open [GitHub Releases](https://github.com/orbholdings/plainplayer/releases/latest). Under **Assets**, download the file ending in `.apk`; the source ZIP is for developers.
2. Open the APK. If Android asks, allow app installs for the browser or file manager you used. You can revoke that permission afterwards.
3. Open PlainPlayer. Local media does not need an account, API key or server.

**Android TV or Google TV**

1. Download the same APK. If the TV has no convenient browser, transfer the file from a phone or computer using USB or a file transfer method you already use.
2. Open the APK in a TV file manager and allow installs for that file manager if Android prompts you. Open PlainPlayer from the TV's app list.
3. Use the direction buttons to move focus, OK to select, and Back to return. On remote-only devices, supported text fields open a D-pad keyboard. Use its **Search** or **Done** action to finish.

**Updating regular PlainPlayer:** Save an encrypted backup and keep your original media files. Install the signed update **without uninstalling** the current app. That is how Android retains the existing app data. If it reports a signature conflict, stop and back up first rather than clearing data; a debug build or a build signed by someone else cannot be replaced with this APK in place.

**Coming from the separate TubeHaus preview:** It has its own data and won't be replaced by regular PlainPlayer. Make a TubeHaus export in the preview, then import it in the regular app's built-in Online Video section. For the base app use Android 6 or later; built-in Online Video requires Android 7.1+ and the default adult profile.


## Play files and build a music library

- **Play one file:** From **Home**, choose **More → Open a local file** and pick an audio or video file in Android's picker.
- **Scan music:** Select **Music → Find music on this device** and grant audio access. Browse by album, artist or song, or search by name. The scan does not change your files.
- **Import music:** From the empty Music screen choose **Choose files / import from Drive**. If the library already has music, use **＋ → Import audio files (including Drive)**. Select one or more files. Drive or another provider must be available in Android's picker, and cloud files need a connection while being copied. Keep enough free space and keep the original files elsewhere.
- **Play and queue:** Open a song to play it, or use its **•••** menu to play next, add to the queue, favourite it, or add it to a playlist. Use the player for shuffle and repeat. Background music can be controlled from Android's media notification.

## Use Online Video and Watch Later

1. Select **Online Video** in the bottom navigation. **Browse** is the feed; use the search icon to look for a specific video. **Subscriptions**, **Watch Later** and **Video library** are inside this section. On phones, swipe the row of tabs sideways if you don't see one.
2. Open a supported video to play it. Use its video menu to save it to **Watch Later**; open a channel to subscribe. You can also share a supported YouTube link from Android using **Share → PlainPlayer**.
3. To bring an existing library across, open Online Video's settings and choose the import option, or use the import option offered at first launch. Supply a compatible export rather than account credentials. Supported formats include YouTube Takeout subscription CSV, NewPipe, FreeTube, Invidious, a TubeHaus backup, and OPML.
4. For pasted links or supported text/CSV lists, use **Saved links → Import links or a playlist file**. For a single link use **Add YouTube link**. The original shelf also offers the official player or opening a link in YouTube. When no TubeHaus server is configured, existing PlainPlayer saved links are copied into local Watch Later once per video ID and the originals remain in Saved links.
5. On Android 8 and up, allow picture-in-picture for PlainPlayer in Android settings, start a video in the built-in player, and press Home. For screen-off audio, turn on **Background play** in Online Video settings, start playback and lock the screen. The original official player may behave differently; playback depends on the video and device.

**Your official YouTube Watch Later list does not sync.** Use **Open YouTube Watch Later** in the original shelf to open it in YouTube, or import a compatible export if you have one. See [TubeHaus notes](TUBEHAUS.md) for limitations and attribution.

### Download a video or just its audio

1. In **Online Video**, play a supported video you have permission to save.
2. Tap **Download** under the video. Pick **Video** and a quality, or **Audio only**.
3. Open **Online Video → Video library → Downloads** to play your saved copy. You can also tap the progress or **Downloaded** button under that video.
4. To keep a separate file in Android’s Downloads or another folder, open the saved item’s menu and choose **Save to Files**. PlainPlayer uses the original file format (such as MP4, M4A or WebM), not MP3 conversion.

These downloads are for the built-in TubeHaus player. This is not a general downloader for X/Twitter or other websites, and live streams are not supported.

## Manage playlists, profiles and backups

- **Music playlists:** Add songs from their **•••** menus. Long-press a playlist to rename or delete it. This does not delete the original audio.
- **PlainPlayer playlists:** Use **More → Playlists**. Add from a supported title or file with **+ List**. Use **Import playlist** for `.ppplaylist.json` files, including the [examples in this repository](playlists/). Title bookmarks point to titles or seasons; they do not contain video files.
- **Profiles:** Use the profile controls to switch profiles when sharing the same device. Music favourites and playlists belong to the active profile. The physical music library is shared by the app installation. The built-in TubeHaus library is restricted to the default adult profile.
- **Backup:** Open **More → Settings and backups → Backup & Restore → Save an encrypted backup**. Choose a password of at least eight characters and save the `.ppbackup` somewhere you can access even if the app is removed. Use **Restore a backup** to select the file, enter the password and review the import. It covers PlainPlayer profiles, progress, watchlists, playlists, home shelves and preferences. It doesn't include media files or provider credentials. Export your separate TubeHaus data in TubeHaus when you want to move that library.

## Playback, subtitles and the TV remote

- Use **Audio** to pick a language track when a file has several. Use **Subs** for embedded subtitles or to open a subtitle file such as SRT or VTT. For recognised films and episodes, **Automatic** prefers embedded subtitles before trying an online match when enabled. An unidentified local file needs embedded subtitles or a manually selected file; the app does not guess its title.
- If captions are wrong, choose **Find online subtitles / try another** or load another file. Change timing in settings and reselect the subtitle if necessary. Internet access is only needed for the online match. See [automatic subtitles](SUBTITLES-UPDATE.md) for more detail.
- On TV, use the remote to select **Audio** or **Subs**. Back returns to your library or playlist. If an older box gives sound but no picture, try another file or a lower-resolution source; decoding depends on the device.
- In December, the **Christmas Cinema** banner on Home opens the seasonal film calendar. It provides ideas, not bundled films. See [Christmas Cinema](CHRISTMAS-UPDATE.md).

## Connect your TorBox account

TorBox is optional. PlainPlayer connects to an account you already have; you don't enter your TorBox email or password in PlainPlayer.

1. Sign in to TorBox in your browser. Open [TorBox Settings](https://torbox.app/settings), then choose **Account → API Key → Copy API Key**. TorBox calls it an API key; PlainPlayer’s field calls it an API token.
2. In PlainPlayer, open **Library**. Paste the key into **TorBox API token** on the **Connect TorBox** screen, then select **Test & Connect**. If you're already connected and want to replace the key, select **Token** in the Library header.
3. Open a completed item from **Library**. Choose **Play** to stream it or **Save offline** if you want a copy on this device.

If the connection fails, copy the current key again and make sure you paste the whole value. Keep the key private: don't include it in screenshots, GitHub issues or messages. PlainPlayer encrypts it on the device and does not include it in its backups.

## Optional online sources, Cast and Android Auto

| Feature | How to start |
| --- | --- |
| **Smart Search** | In Search, use a title, IMDb link/ID, or a plain-language request. Adding your OpenRouter key via **AI** is optional; the app's basic search remains available without it. |
| **App-only WireGuard** | Go to **More → Settings and backups → Private VPN**, import a compatible `.conf`, and approve Android's VPN prompt. It routes PlainPlayer only, not your whole device or a separate Cast receiver. See the [VPN guide](VPN.md). |
| **Google Cast** | Tap the Cast icon and choose a compatible receiver on the same Wi-Fi network. The receiver needs to be able to fetch and decode the stream. Local and app-private downloads, and downloaded subtitle files, do not cast via the standard receiver. |
| **Android Auto** | PlainPlayer can expose supported music through Android Auto's media interface. Open or scan playable audio on your phone first. Availability can vary for sideloaded apps and head units; the interface is audio-only. |

## Troubleshoot

| If you see… | Try this |
| --- | --- |
| **App not installed** | Check your Android version, available space, install permission and signing compatibility. Don't uninstall just to try again before saving a backup. |
| **Music library is empty** | Grant audio access, then refresh from **Music → ＋** or import a file. A cloud provider must be installed and signed in to appear in Android's picker. |
| **Online Video shows only Saved links** | Check that you're in the default adult profile on Android 7.1 or later. Other eligible profiles and older phones use the original shelf. |
| **A video won't play** | Try the official player or **Open in YouTube** from the saved-link shelf. Some videos don't support the same playback modes. |
| **PiP does not appear or audio stops** | Check Android's PiP permission, the built-in player's **Background play** setting, and whether the video plays in the built-in player first. |
| **The built-in screen closes unexpectedly** | Reopen PlainPlayer and use **More → Saved links and official player → Copy TubeHaus crash details**. Review the copied report before sharing it. |
| **Need help with something else** | [Open a GitHub issue](https://github.com/orbholdings/plainplayer/issues) with the app version, device model, Android version, and what you tapped. Leave out API keys, backup passwords and private links. |
