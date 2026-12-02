# PlainPlayer 3.4.0 — Your music, your way

Install over the existing app. Christmas and automatic subtitles remain included. Open **Music** in the bottom navigation.

## No-server setup

- Choose **Find music on this device** and grant Android audio access to scan the device’s indexed audio library.
- Or choose **＋ → Import audio files**, including files exposed by Google Drive or another installed Android document provider. Select one or several files. The files are copied into PlainPlayer’s private storage for offline listening; the original stays untouched. An internet connection is needed while importing cloud files.
- Google Drive must be installed/signed in and available in Android’s file picker. Availability depends on the device, especially Android TV. This is offline import, not a live Drive catalogue, background cloud sync or direct cloud streaming.
- No server, Spotify account or subscription is required. No advertising or music-provider network calls are added to the Music section.

## Library and playback

Browse album artwork, artists and songs; search title, artist and album; favourite songs; create named playlists. Open a song’s **•••** menu to play next, add to the queue, favourite, add to a playlist or remove it from the current playlist. Long-press a playlist to rename or delete it. Imported copies can be removed from a song’s menu without deleting the original.

The dedicated player offers artwork, a position slider, previous/next, shuffle, repeat one/all, and an editable queue. Playback uses the existing background media service and system notification controls. Scanning never changes or deletes device music files. MP3, FLAC, M4A, AAC, WAV and Ogg support depends on the device’s codecs. Album organisation depends on file metadata; missing artwork uses a record-style placeholder.

The indexed music library is also exposed through the existing media-browser service. Physical Android Auto, phone, TV and Bluetooth behaviour still needs device testing. Local-file playback does not stream to Cast.

Favourites and playlists belong to the active PlainPlayer profile. The physical device library and offline copies are shared within this app installation. Scans and metadata reading run off the UI thread. The app caches artwork in memory, keeps a persistent index, and deduplicates repeated imports of the same provider URI. Each imported file is limited to 1 GB; insufficient device space or unreadable files are reported in the import result.

Uninstalling PlainPlayer removes its offline imported copies, favourites and playlists. Keep original files in your own storage. Android permission revocation or deleting original device files may require granting access, refreshing, or importing again.

## Cloud and public distribution

Self-hosted Navidrome can be an optional future source for people who have a server. It is not a prerequisite for ordinary users. A direct, continuously synced Google Drive library is a separate integration and is not included in this release.
