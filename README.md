# PlainPlayer

**Play your own media on Android and Android TV.** PlainPlayer is a free, open-source player for the music and videos you already have, with optional online sources when you want them. You don't need a PlainPlayer account or a server to get started.

**[Download PlainPlayer for Android](https://github.com/orbholdings/plainplayer/releases/latest)** · [Full user guide](USER-GUIDE.md) · [Report a bug or suggest a feature](https://github.com/orbholdings/plainplayer/issues)

## Get started in three steps

1. **Install.** Open [GitHub Releases](https://github.com/orbholdings/plainplayer/releases/latest) and download the `.apk` under **Assets**. On Android TV, download it on another device and transfer it to the TV if needed.
2. **Pick something to play.** For a video or an individual audio file, start on **Home → More → Open a local file**. For albums and playlists, go to **Music → Find music on this device** or import audio using the file picker.
3. **Try Online Video.** In the default adult profile, **Online Video** opens the built-in TubeHaus library on Android 7.1 and later. Browse or search, subscribe, and save videos to your local Watch Later list.

> **Already using PlainPlayer?** Back up first under **More → Settings and backups → Backup & Restore**. Install the new APK **over your existing regular app without uninstalling**. The separately installed TubeHaus preview does not update in place; export from it first if you want to bring that library across.

## What you can do

| | |
| --- | --- |
| **Listen to your music** | Browse albums and artists, make playlists, and manage your queue. Import files from the device or a document provider such as Drive for offline listening. |
| **Watch online** | TubeHaus is built into Online Video. It supports subscriptions, export imports, picture-in-picture and screen-off audio on supported devices. The original saved links and official player are still available. |
| **Make it yours** | Save playlists and progress, use subtitle and audio-track controls, and back up your settings and library organisation. |
| **Watch on the TV** | Navigate with a D-pad remote. Cast supported online streams to a compatible receiver on the same network. |

<p align="center">
  <img src="docs/images/online-video-android.jpg" width="310" alt="PlainPlayer's Online Video screen on Android, showing Browse, Subscriptions and Watch Later above the shared bottom navigation">
</p>

## Connect your TorBox account (optional)

Already use TorBox? In [TorBox Settings](https://torbox.app/settings), go to **Account → API Key** and copy your key. In PlainPlayer, open **Library**, paste it into **TorBox API token**, then choose **Test & Connect**. Your completed TorBox files will appear in **Library**.

You don't need TorBox to play local files or use Online Video. [See the full TorBox setup steps](USER-GUIDE.md#connect-your-torbox-account).

## A few things to know

- **Android 6+** runs the base app. The built-in TubeHaus screen requires **Android 7.1+**, and picture-in-picture requires **Android 8+** and device permission.
- TubeHaus Watch Later is a **local list**. You can import compatible exports; it does not sync the private Watch Later list from your YouTube account.
- Drive import copies files to your device. It is not live cloud streaming. Online playback and Cast availability vary by video, device and source.

## More about PlainPlayer

- [Install, update, play, import and troubleshoot](USER-GUIDE.md)
- [TubeHaus integration and upstream credits](TUBEHAUS.md)
- [Build and contribute](DEVELOPMENT.md) · [Earlier release notes](VERSION-HISTORY.md)
- PlainPlayer is free. If it’s useful to you, you can optionally [buy me a coffee](https://square.link/u/kAddgU4q).

Licensed under [GPLv3](LICENSE). PlainPlayer is not affiliated with YouTube, TubeHaus, TorBox or the optional catalogues it connects to. Use media you have permission to access.
