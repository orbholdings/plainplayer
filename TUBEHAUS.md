# TubeHaus in PlainPlayer 3.5.0

This release updates regular PlainPlayer (`com.plainplayer.app`). It does not update the separate TubeHaus Preview app or copy data out of that app. Export from the separate preview first if you want its library in regular PlainPlayer.

- **Online Video** opens the TubeHaus library inside PlainPlayer on Android 7.1+ in the default adult profile. The original saved-link shelf and official player remain under **Saved links**; older Android versions and other profiles keep the original shelf. No companion app or server is required.
- The app copies legacy saved links into local Watch Later once per video ID without removing them from the original shelf. This is disabled if a TubeHaus server has been configured. Imports can read YouTube Takeout subscription CSV, NewPipe, FreeTube, Invidious, TubeHaus backups and OPML. There is no direct sync of YouTube's private Watch Later list.
- Picture-in-picture requires Android 8+ and device permission. For screen-off audio, check **Background play** in video settings. Playback availability varies by video. Use the official player or open YouTube if the built-in player cannot play a link.
- If the built-in screen fails to start, reopen PlainPlayer and select **More → Saved links and official player → Copy TubeHaus crash details**. The report stays on the device unless you share it.

## Upgrading and checking your setup

1. Back up settings and playlists from 3.4.3. Note one playlist and one saved video, then install the signed APK over 3.4.3 without uninstalling. Confirm settings and playlists remain and the saved video appears in both the original shelf and local Watch Later.
2. Play a video, press Home to check picture-in-picture, and lock the screen to check audio and media controls. Reopen it and switch tabs. Confirm local PlainPlayer playback still works afterward.
3. On Android TV, check focus, playback, Back, and switching from Online Video to the local library using only a remote.

## Source

This module contains a modified integration of TubeHaus Android 2.5.0, [upstream commit e0d7d8c](https://github.com/biolend83/tubehaus/tree/e0d7d8cfd737023e69a2079461508bc83ff09c17), under GPLv3. Its licence is in `tubehaus-native/LICENSE`; the Pretendard font is distributed under its accompanying SIL Open Font License. PlainPlayer is not an official TubeHaus build. This integration does not ship TubeHaus's standalone updater or Android Auto entry point.

Use JDK 17+, Gradle 8.13, SDK 36 and Android Build Tools 36.1.0. Run `gradle :app:assembleRelease` and `gradle :app:testReleaseUnitTest :tubehaus-native:testReleaseUnitTest`. Keep private signing credentials outside this repository.

## Playlist improvements inspired by TubeHaus 2.9

- **Fit my time** queues videos from the current list that fit a budget from 5 minutes to 6 hours (including a 3 hr 30 min preset), in displayed order. On a public playlist, use the button beside the playlist actions. In Watch Later, Liked videos or a saved playlist, use **More → Fit my time**. It uses currently loaded videos with known runtimes, skips live videos and Shorts, and does not autoplay unrelated suggestions when the fitted queue ends. The estimate uses full video durations at normal playback speed; it is not a wall-clock timer.
- Long YouTube playlists now follow the video list’s own continuation instead of a page-level continuation that can lead to recommendations after the first 100 videos. Scroll down to load more before fitting or saving an online playlist.

Based on features and behaviour described in the [TubeHaus 2.9 release notes](https://github.com/biolend83/tubehaus/releases/tag/app-v2.9.0) and the [upstream playlist investigation by DrSkyfaR](https://github.com/biolend83/tubehaus/pull/478).
