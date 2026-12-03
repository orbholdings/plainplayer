# PlainPlayer: previous notes and release details

[Project overview](README.md) · [Current user guide](USER-GUIDE.md) · [GitHub Releases](https://github.com/orbholdings/plainplayer/releases)

These notes describe several earlier releases. For current install and setup steps, use the user guide above.

PlainPlayer is a free, local-first Android audio and video player built on Media3.
It runs on Android phones and Android TV, plays your own files without an account, and supports optional online sources.
PlainPlayer 3.5.0 adds the TubeHaus video library directly to **Online Video** on Android 7.1 and later in the default profile. It updates regular PlainPlayer instead of installing alongside it. See [TubeHaus and upgrade testing](TUBEHAUS.md), [Online Video](ONLINE-VIDEO-UPDATE.md), and [Music](MUSIC-UPDATE.md).
Version 3.3.0 adds a December Christmas cinema banner and a 25-door advent calendar,
with daily film reveals, TV remote support and per-profile opened-door history.
See CHRISTMAS-UPDATE.md for installation and behaviour.

Version 3.2.10 adds season-specific title-playlist entries. A series can appear more than
once in a timeline, with its seasons interleaved between films. Each **OPEN SEASON** button
opens the correct season while retaining the series' original title and IMDb identity.
Version 3.2.9 makes cast names clickable. Tap a cast member on a film or series detail page
to browse their acting credits, with separate films and TV lists, newest-first/A–Z sorting,
and a title filter. Opening a credit uses its actual IMDb link and returns to the filmography
on Back; Back from the filmography returns to the original title.
Version 3.2.8 adds portable title-playlist imports under **More → Playlists → Import playlist**.
The included Facebook documentary playlist contains seven verified titles in reel order, with
Big Vape correctly saved as a series. Imports add to the device's playlists; importing the same
file again adds only missing titles and retains user edits. Version 3.2.7 lets discovery films
and series live in the same named playlists as local and TorBox
files. Search cards and discovery title pages now offer **+ LIST**; reopening a saved title returns
to its artwork/details page so a source or episode can be chosen later. **Play all** safely skips
these title bookmarks and continues to queue the playlist's playable files. Version 3.2.6 keeps
plain title searches such as “Resident Evil” on the complete Cinemeta result
set instead of allowing an optional AI reply to narrow them to one remake. It also refreshes the
older one-title cache on upgrade. Version 3.2.5 fixed franchise searches such as “all the different
Walking Dead TV shows.” It removes
request filler words before catalogue expansion, preserves the useful multiword franchise name,
and refreshes incomplete saved shelves once on upgrade. Version 3.2.4 expanded AI discovery to as
many as 20 suggested titles, supplemented broad requests with verified Cinemeta matches, and
invalidated the older short-result search cache. Version 3.2.3
also added an on-demand public-IP test to the permanently app-only VPN. Run it once while
disconnected to save a local comparison fingerprint, then again while connected; PlainPlayer shows
its current IPv4 or IPv6 address and clearly reports whether the VPN exit differs. The lookup runs
only when requested and sends no TorBox, AI or profile credentials. Version 3.2.2 permanently locks
the embedded VPN to PlainPlayer's package. Imported application
rules are removed, the generated WireGuard configuration is verified before connection, and the
whole-device switch has been removed. Android still displays its normal VPN key icon while the
tunnel is active; that icon indicates an active VPN service, not that every app is routed through
it. Version 3.2.1 keeps Home, Library, Offline and More visible as persistent bottom navigation across
the Home and TorBox screens. It moves the old developer-resource footer into More and keeps Library
and Offline inside the same recognisable app shell. Version 3.2.0 added an optional built-in
WireGuard VPN while retaining the quieter, artwork-led
Home screen introduced in 3.1.0: one search field, a featured title,
clean Continue Watching cards, focused discovery rows and four bottom navigation destinations.
Built-in rows cover popular films, popular horror, releases from the current year and series.
Create your own AI shelves from a description, then reopen their saved picks without another AI
request. This release also adds recent searches, reusable search results, library badges and
password-protected backup and restore. It preserves the 3.0.4 search-result stability fixes and
the Picture-in-Picture position fix, device-aware source ranking, smart downloads, the optional
phone remote, Android TV integration, playback diagnostics and subtitle controls.
It retains hybrid Smart Search in the TorBox browser. Natural requests are parsed
privately on the device while the user types; an optional encrypted OpenRouter configuration can
add free-model recommendations when **Search** is pressed or an AI shelf is explicitly created
or refreshed. Every recommendation is resolved
against real Cinemeta metadata before it is displayed, and provider failure falls back to the
private parser. The AI provider never receives the TorBox token, library, file names, torrent
results, or stream links. The player retains exact-next series playback, subtitles, Add & Play,
fail-safe Google Cast, private playlists, size and 4K filters, editable artwork, remote-control
support, landscape fullscreen, audio-language selection, and video-stall recovery without ads or
analytics. A standard WireGuard `.conf` can now be encrypted on-device and connected before
TorBox is contacted, with PlainPlayer-only routing and drop protection enabled by default.

## Included in version 3.2.10

- Playlist format version 2 accepts an optional integer `season` (1–999) on series entries
- Whole-series bookmarks and individual seasons have separate identities; repeat imports
  merge missing seasons without changing the user's existing order or playlist name
- Season labels survive storage and backup/restore, and opening a season selects it in the
  existing episode guide; reopening a normal title resets the selection
- Missing episode metadata retains the requested season and offers an exact episode search
- Existing version 1 playlists, local/TorBox playback and cast filmographies remain compatible
- Included Marvel playlists contain 82 MCU timeline entries and 95 companion entries grouped
  by continuity. The accompanying watch-order guide explains alternate universes and crossovers
- Tests cover the actual supplied playlist imports, season persistence, identity and ordering,
  malformed input, backup/restore, UI launch intents and incomplete episode guides

## Included in version 3.2.9

- Cast chips open a dedicated actor filmography, preserving the originating title and scroll
- The complete public TMDB acting-credit table is read, rather than Cinemeta's 20-film actor
  search; films include TV movies and voice roles, while TV appearances have their own tab
- Film and TV totals, a title filter, newest-first/A–Z sorting, and **Show more** make every
  returned credit accessible without creating hundreds of views at once
- Duplicate credits are merged by TMDB identity and crew-only credits are excluded; ambiguous
  person names are presented as a choice instead of silently selecting the first result
- A selected credit's linked IMDb ID opens the existing title page, with watchlist/playlist and
  source controls. Credits without an IMDb link can still be viewed on TMDB
- Network work runs off the UI thread, with retry/error states and stale-callback protection
- No new account or API key is required. Public TMDB pages and their external IMDb links supply
  the credits; source links are visible on the filmography screen. Availability and completeness
  depend on TMDB's listings and public page format. A blocked or changed page reports an error
  instead of presenting an empty or truncated list as complete
- Tests exercise a recorded 173-title acting table (126 films / 47 TV shows), role/type filtering,
  identity resolution, cast clicks, list controls, back navigation and late network callbacks

## Included in version 3.2.8

- **Import playlist** reads a `.ppplaylist.json` file through Android's document picker and
  previews the playlist name and title count before adding it
- Imports preserve existing playlists, profiles, settings and viewing progress; a stable import
  ID prevents duplicate playlists and title IDs prevent duplicate entries on repeat imports
- The complete file is validated before saving, with a 1 MiB / 500-title limit and explicit
  movie/series identities; only title bookmarks are imported
- `playlists/Facebook-Documentaries.ppplaylist.json` contains Big Vape: The Rise and Fall of Juul
  (2023, series), Merchants of Doubt (2014), The Corporation (2003), The Bleeding Edge (2018),
  Sugar Coated (2015), The Devil We Know (2018) and Dark Money (2018)
- The playlist stores titles and artwork, not video files. Open a saved title to choose a source
  or episode through the existing discovery flow
- Tests cover the supplied seven-title file, preservation of existing data, repeat imports,
  malformed/oversized files, and the document-picker action

### Import the supplied playlist

1. Install the 3.2.8 APK as an update to the existing app.
2. Download `Facebook-Documentaries.ppplaylist.json` to the device.
3. Open **More → Playlists → Import playlist**, select the file, and tap **Import**.
4. Open a title in the playlist to view its details and available sources.

### Portable title-playlist format

The UTF-8 JSON root contains `format: "PlainPlayerPlaylist"`, `version: 1` or `version: 2`, a stable `id`
(letters, numbers, dots, hyphens or underscores; at most 100 characters), `name` (at most
60 characters), and `entries`. Each entry requires `title`, `imdbId` and `mediaType`
(`movie` or `series`). Optional strings are `year`, `description`, `posterUrl` and
`backgroundUrl`; artwork URLs must use HTTPS. Extra provenance fields are ignored.
Version 2 additionally permits `season`, an integer from 1 to 999, only on series entries.
The original series title and original premiere year must be retained; season labels are
generated by the app. Version 1 must not contain season fields. A version 2 file requires
PlainPlayer 3.2.10 or later. Separate seasons of one series are deduplicated by series ID
and season; a bookmark without `season` still refers to the whole series.
The import ID identifies the destination playlist; reimporting merges missing entries and
preserves its current name, order and other entries.

## Included in version 3.2.7

- Every IMDb-backed film or series search card now has **+ LIST** beside **Open title**
- Discovery detail pages can save the title even when no playable TorBox file is available yet
- Saved titles retain their IMDb ID, type, year, description and artwork links, then reopen the
  full title page for source or episode selection
- Discovery bookmarks coexist with existing local and TorBox entries; **Play all** ignores them
  without reporting a failed or filtered media file
- Duplicate title bookmarks are prevented per playlist, and the additive playlist format remains
  compatible with existing playlists and encrypted backups
- Automated coverage verifies title persistence, duplicate protection, non-playable queue
  behaviour, title-page navigation and the new search-card action

## Included in version 3.2.6

- Plain title searches now go directly to Cinemeta and retain every matching film and series
- Optional AI can no longer replace a franchise result list with one guessed edition or remake
- AI remains available for descriptive requests such as **zombie films from the 2000s**
- Cached one-title results from the previous search schema are cleared once on upgrade; search
  history, shelf definitions and other profile data remain intact
- A regression fixture verifies that a one-title **Resident Evil (2026)** AI response still yields
  the 2002 film, Apocalypse, Extinction, Afterlife, Retribution, The Final Chapter, Welcome to
  Raccoon City and the 2026 result

## Included in version 3.2.5

- Franchise requests now search Cinemeta using the meaningful title phrase—for example,
  **walking dead**—even when the AI provider returns only a short list
- Filler words such as **all**, **different**, **every**, **franchise** and **spin-off** no longer
  consume the limited catalogue-expansion queries
- Saved AI shelf results from the previous search schema are cleared on upgrade while shelf
  definitions and search history remain intact
- Broad AI requests can now return up to 20 distinct title suggestions instead of four
- Sparse recommendation lists are supplemented with relevant Cinemeta search or genre results,
  deduplicated by IMDb title, and displayed up to the existing 50-title result ceiling
- Requests such as **Christmas films** are recognised as discovery searches and expanded as the
  user expects; version 3.2.6 supersedes the former single-AI-candidate handling for plain titles
- The old short-result cache is cleared once on upgrade; search history and custom Home rows remain
  intact, and successful new searches continue to be cached for 24 hours
- **Settings → Private VPN → Check PlainPlayer IP** performs an on-demand IPv4/IPv6 lookup from
  PlainPlayer's own app connection
- A disconnected test saves only a one-way local fingerprint; a connected test reports
  **VPN verified** when the app's exit IP differs and warns when it is unchanged
- The check never runs in the background and sends no TorBox token, OpenRouter key, profile,
  library or playback information

## VPN routing retained from version 3.2.2

- VPN routing is permanently restricted to `com.plainplayer.app`; other apps use the normal network
- Imported `IncludedApplications` and `ExcludedApplications` rules are replaced with one verified
  PlainPlayer allow-list before every connection
- The whole-device routing option has been removed, including for existing installations that had
  previously selected it
- Settings now explains that Android's system VPN key icon remains visible for an app-only VPN

## Navigation improvements retained from version 3.2.1

- Home, Library, Offline and More now stay pinned at the bottom of the TorBox browser
- Library and Offline switch in place instead of losing the main app navigation
- The old API/SDK footer has moved into More, alongside local files, playlists, VPN and settings
- Selecting the active destination again scrolls its root screen back to the top

## VPN improvements retained from version 3.2.0

- **Settings → Private VPN** imports or pastes a standard WireGuard `.conf`. The official
  WireGuard tunnel engine is embedded; Proton VPN Free is linked as the recommended no-cost
  source of a configuration, but any compatible provider or self-hosted server can be used
- Android Keystore encrypts the complete configuration and private key. VPN material is excluded
  from PlainPlayer backups and Android app backup remains disabled
- **PlainPlayer only** routing is mandatory, so other apps are unaffected
- **Auto-connect for TorBox** waits for the VPN before TorBox/Cinemeta network work. If connection
  fails, the screen offers Retry, Settings, or an explicit unprotected bypass for that app session
- **Block & pause if VPN drops** prevents new protected TorBox requests, closes an active TorBox
  playback connection at its exact position, and automatically prepares/resumes it after reconnect
- The landing page stays uncluttered; current VPN state is available under **More → Private VPN**
- The embedded tunnel retains Android 6/API 23 support and includes 32/64-bit ARM and x86 builds
- See [VPN.md](VPN.md) for setup, routing, privacy and limitation details

## Retained Home and backup improvements from version 3.1.0

- A featured backdrop, compact search, Discover/Horror/current-year/Series filters and bottom
  Home/Library/Offline/More navigation; file opening, playlists and settings live under **More**
- Continue Watching uses readable film and programme names, episode labels and progress instead
  of release filenames. Existing cached artwork is reused when available
- **Popular tonight**, **Popular horror**, **New for 2026** (advancing each year) and
  **Series worth starting** use current Cinemeta catalogue criteria and retain catalogue order
- **More → Create an AI shelf** saves a name and a prompt such as “popular horror films from
  2026.” AI runs only on creation or explicit refresh; later Home visits show the saved titles.
  Use the refresh symbol to update a custom shelf, or hold its heading to remove it
- **More → Choose home rows** controls visibility. **See all** opens that row's saved verified
  results without another AI call
- Profile-owned recent searches and up to 40 cached title-result lists; repeated explicit
  searches reuse successful results for 24 hours. The Search refresh button or holding
  **Search** requests fresh results. Provider failures and empty results do not replace a saved hit
- Positive **In library** badges based on the latest loaded library, with release years used to
  distinguish same-name films
- **Settings → Backup & Restore** saves an encrypted `.ppbackup` file containing profiles,
  playback progress, watchlists, playlists, search history, shelf definitions and player
  preferences. Choose a password of at least eight characters. Restore validates and previews
  the backup before replacing that data; remember the password because it is not stored
- Backups exclude account keys, tokens and media files. Existing account connections stay on
  the device; local files may need selecting again after a restore. Remote access and automatic
  adding must be enabled again explicitly
- TV layouts keep search in the header and use the built-in D-pad keyboard. Search input,
  scroll positions and focus survive asynchronous shelf updates
- 68 automated tests cover search fixes, caching, catalogue criteria, shelf creation, mobile/TV
  screen actions, persistent navigation, library matching, authenticated backup failures, VPN
  routing-policy changes and public-IP parsing/comparison

## Retained search fixes from version 3.0.4

- Descriptive Search submissions use the configured AI; from version 3.2.6, plain title searches
  deliberately bypass AI so the complete Cinemeta match list cannot be narrowed to one title
- An explicit submission owns its result until the query really changes. Delayed typing callbacks,
  whitespace, invisible keyboard formatting and equivalent text updates cannot hide the returned card
- The display filter uses the same canonical query as parsing and lookup, preserving a film card
  that matches a descriptive query even when the title itself does not contain every query word
- Eight Android screen tests use the actual EditText, Search button, background callbacks and rendered
  cards, with controlled provider/catalogue replies; they cover late typing events and real edits
- The TorBox header displays the installed build version so updates are easy to verify

- AI titles such as “Last Christmas (2019)” are searched by their bare title, with the year used
  separately to choose the right film when several titles have the same name
- An identified film cannot be removed as a similar-title seed unless the user asked for alternatives;
  only explicit user filters control rating, release year, runtime and library-only restrictions
- Wrapped replies, common title-list aliases and multipart responses preserve actionable titles;
  a named recommendation with its year can be recovered from the explanation when needed
- Catalogue integration tests check the complete provider-reply-to-title-list path, including
  the original cast-clue request and explicit rating/similarity constraints

- OpenRouter requests leave reasoning settings at provider defaults, so the free router can select
  models that require reasoning; a 4,096-token completion budget allows thinking and the final JSON
- Private fallback searches meaningful theme words, keeps source-show names separate from target
  titles, and requires available metadata for explicit actor-name checks; cross-title clues such as
  “the actress from Game of Thrones” clearly request AI when the AI service is unavailable
- Unrelated popular titles are omitted when they do not match the private search constraints

- Picture-in-Picture treats incoming media intents as one-shot commands, so an Android window
  relaunch cannot reopen the same TorBox stream at position zero
- The AI parser accepts response variants used by free models while still rejecting replies
  with no search fields
- Media3 ExoPlayer 1.11.0 playback engine
- Cinematic launcher with Continue Watching, Next Episode, Watchlist, popular discovery and
  recent-history shelves; local profiles keep each person's history and preferences separate
- Device-aware torrent ranking favours sources the current hardware can actually decode, with
  compatible, balanced and best-quality modes
- Picture-in-Picture on supported phones and boxes, plus an optional token-protected phone remote
  served only on the local network for playback controls and TV search entry
- Playback diagnostics record codec, resolution, audio format, dropped frames and automatic video
  recoveries without including tokens or media URLs
- Smart downloads can be restricted to Wi-Fi, queue the next 1–3 series episodes and optionally
  remove watched offline copies
- Android TV Continue Watching channel populated from the active local profile
- Decoder fallback plus Media3's asynchronous codec queueing on Android 6–11 to reduce video
  stalls on older TV boxes and high-frame-rate files
- Detects when video frames stop while audio and playback time continue, then safely restarts the
  video decoder at the same position (up to two automatic attempts per title)
- Keeps the CPU and network awake during active playback so long streams are not interrupted by
  aggressive media-box power management
- Opens local audio and video through Android's private system file picker
- Optional TorBox v1 connection for completed torrents, Usenet downloads, and web downloads
- Loads every TorBox library page with the official `offset` and `limit` parameters; there is
  no 500-file application cutoff
- Named on-device playlists that can mix local files, completed offline downloads, and TorBox
  library items; playlists can be renamed, reordered, and played as Media3 queues
- Previous and next queue controls plus a fullscreen **Playlists** return button on TV devices
- Remote Back explicitly reopens the originating series/library or playlist screen instead of
  relying on the media box to preserve Android's previous activity
- A fullscreen, scrollable D-pad keyboard keeps every row reachable on low-resolution TV boxes;
  Cancel and Search/Done are also fixed at the top rather than occupying a covering bottom bar
- A shared TorBox **Filter** with 2/4/8/15/25 GB presets, a custom maximum, and an optional
  4K/2160p/UHD block; it applies to both the library and discovered torrent candidates
- Clear counts show how many library files or discovery results are hidden by the active filter
- Groups release-style filenames into Movies, Series, and Music & Audio poster shelves
- Merges season packs for the same programme even when folder names use different season years or
  alternate apostrophe spelling, preventing later seasons from becoming separate title cards
- Recently Played shelf, two-column poster grids, and cinematic title-detail screens
- Fetches IMDb-backed titles, descriptions, years, and posters from Cinemeta, then caches them
  locally; generated artwork keeps every unmatched title usable
- Loads Cinemeta's detailed title metadata on demand: backdrop, runtime, IMDb rating, genres, cast,
  every catalogued season, episode names, air dates, summaries, and thumbnails
- Uses a Stremio-inspired title screen with a full-width artwork hero, compact information chips,
  horizontal season tabs, and thumbnail episode rows that remain D-pad friendly on televisions
- Matches each catalogued episode to completed TorBox files and labels it **In library**,
  **Hidden by filter**, or **Not in TorBox library**; duplicate releases offer a file chooser
- Missing episodes have an exact **Search episode** action for the existing filtered Torrentio
  Lite source search; **Back to series** returns to the same season, while files excluded by the
  size/4K filter offer a direct route back to the filter controls
- **Edit poster** on every title page can choose a replacement image from the device, reset to
  online artwork, or retry a failed online poster; custom images remain private to PlainPlayer
- A **Library** view and instant on-device search by title, year, episode, filename,
  format, or source
- Progressively renders very large poster grids in 80-title batches while keeping every loaded
  file searchable and accessible
- IMDb-backed movie and series title search through Stremio's Cinemeta catalog
- Opens TorBox on the new **Search** tab and displays poster artwork beside Cinemeta title results
- Private natural-language Smart Search understands media type, genres, decades/year ranges,
  minimum IMDb rating, maximum runtime, cast, similar-title requests, and **in my library**
- Optional OpenAI-compatible AI interpretation with a one-tap OpenRouter `openrouter/free` preset;
  the endpoint, model and encrypted API key remain user-controlled
- Live search while typing never calls the AI provider or consumes its allowance; pressing
  **Search** uses the configured AI for every explicit submission
- AI recommendations are suggestions only: PlainPlayer resolves them through Cinemeta and keeps
  the existing title, episode, torrent review, and Add & Play confirmation flow
- **Test & Save AI Search** validates a key with one small request, while a 20-second provider
  timeout, visible search stages, and a readable fallback error prevent an AI request appearing
  to hang; recommended titles and Cinemeta details are resolved concurrently
- Starts discovery automatically after a 500 ms typing pause, narrows the already-visible cards
  immediately on the device, and ignores stale network responses from older query text
- Makes the full search card selectable and opens the same cinematic title screen used by the
  library, including hero artwork, synopsis, runtime, IMDb rating, genres, cast and season tabs
- Replaces manual season/episode number entry with clickable Cinemeta episode rows and returns to
  the same title and season after reviewing torrent candidates
- Torrent candidate lookup through Torrentio Lite after the user chooses a title
- Direct IMDb URL and `tt...` ID input
- A confirmation step before a valid info-hash magnet is added to the user's TorBox account
- **Add & Play** follows the returned TorBox torrent ID/hash, bypasses the cached list while
  checking readiness, selects the requested episode from multi-file packs, and starts playback
  automatically; uncached downloads offer **Try Play Again** instead of pretending they are ready
- Explicitly sends Media3 the play command after a newly prepared TorBox stream opens, instead of
  leaving the player waiting on its first frame
- A remembered **Autoplay next episode** toggle on series pages, enabled by default; later
  available episodes are ordered, duplicate releases are removed, and the size/4K filter is
  respected when PlainPlayer builds the Media3 queue
- Series autoplay queues at most 50 episodes already present in the selected TorBox pack or
  library
- A separate **Auto-find missing episodes** option, disabled until the user explicitly enables
  and confirms it; the playback service checks completed TorBox torrents first, then selects the
  highest-ranked Torrentio result allowed by the active size/4K filter and adds it to TorBox
- Exact-next preparation runs while the current episode plays; later queued episodes are held
  back at a gap so playback never jumps from episode 1 to episode 3 while episode 2 is preparing
- Automatic series preparation follows Cinemeta's catalogue across season boundaries and stops
  cleanly if no matching source is available or TorBox cannot prepare it
- Streams TorBox audio and video through the same Media3 player
- Google Cast route buttons in the home header and fullscreen controls, plus Android's media
  output switcher; compatible HTTPS TorBox streams can move between the device and a Cast target
- Preserves the complete mixed playlist when returning from Cast while omitting local and
  app-private offline entries that a remote receiver cannot access
- Falls back to normal local playback on Android boxes without usable Google Play services
- Starts the local player and home screen before optional Cast services, preventing incompatible
  Cast or Google Play components from blocking PlainPlayer at launch
- Saves selected TorBox files into PlainPlayer's app folder for offline playback
- Encrypts the TorBox API token with Android Keystore; the plaintext token is never saved
- Does not retain temporary TorBox stream URLs in playback history
- Play, pause, scrub, jump back or forward 10 seconds, speed, volume, and mute controls
- Pinch-to-zoom video from 100% to 500%, drag the enlarged picture in any direction, and double-tap
  the left or right half to jump back or forward 10 seconds with on-screen confirmation
- Automatically switches video into immersive fullscreen when the phone rotates to landscape
- Shows an **Audio** picker whenever a file exposes multiple supported audio tracks
- Shows a **Subs** selector for video with **Off**, **Automatic**, and individual embedded tracks;
  the chosen subtitle language is reused on later compatible episodes
- Can attach an external SRT, VTT, ASS/SSA, or TTML subtitle through Android's private file picker;
  external subtitle files remain on the device and are not sent to Cast receivers
- Profile-scoped subtitle language order, size, vertical position and system/outline/high-contrast/
  yellow styles; optional OpenSubtitles search uses the user's encrypted consumer key and supports
  a −10 to +10 second timing adjustment during download
- Built-in D-pad keyboard for search, TorBox tokens, and numeric filters on TV/media boxes
- Visible remote focus feedback and a fullscreen **Library** button on television devices
- Playing from TorBox preserves the library in Android's back stack, so Back returns to the menu
- Background audio playback plus notification, lock-screen, Bluetooth, and headset controls
- Android Auto audio-app declaration and browsable recent-audio library
- Android Auto voice/media search intent support
- Can be chosen from another app's **Open with** menu

Local files and completed TorBox downloads remain playable without a connection. Network access
is used only for optional TorBox/title discovery, explicitly enabled AI interpretation, streams
and downloads, and Cast device discovery or control.

## TorBox setup

1. Select **Library** or submit a search from the PlainPlayer home screen.
2. Copy the API token from your TorBox settings and paste it into PlainPlayer.
3. Tap **Test & Connect**. PlainPlayer validates it against the official TorBox v1 API,
   then encrypts it with a non-exportable Android Keystore key.
4. **Search** is the default tab. Browse **Library**, **Torrents**, or **Offline** when needed.
   Movies, series, and audio are grouped into poster shelves. The cleaner top bar hides the
   separate Usenet and Web tabs, while **Library** still includes
   completed files from those sources. Series with differently dated season packs are merged into
   one title. Open a poster to browse every season and episode in Cinemeta—not only episodes already
   in TorBox—or type in the search field to filter the already-loaded library without another
   TorBox request. Missing episodes have an exact **Search episode** action.
5. In **Search**, start typing a title, paste an IMDb URL, or paste an IMDb `tt...` ID. Visible
   cards narrow immediately and Cinemeta refreshes them automatically after a half-second pause.
   You can also type requests such as “highly rated sci-fi under 100 minutes” or “funny British
   series from the last five years.” Tap **AI** to configure an optional OpenRouter key and its
   free-model router. Typing remains private; the provider receives only the search phrase when
   **Search** is deliberately pressed (unless a matching saved result is reused), or you explicitly
   create or refresh an AI shelf. If AI is disabled, unavailable, or rate-limited, the local
   Smart Search continues automatically.
   Select anywhere on a result card to open its cinematic details. For a series, select a season
   and then the episode row; use **Autoplay next episode** to control whether later available
   episodes are queued. Enable **Auto-find missing episodes** only if you also want PlainPlayer to
   fill an exact gap automatically. For a movie, choose **Find torrent sources**.
6. Review the Torrentio Lite candidates and explicitly confirm **Add & Play**. PlainPlayer
   accepts only torrent info-hash results and creates the magnet locally. Manual discovery never
   changes the TorBox account before this confirmation. It then monitors that exact item, opens
   the selected file, and starts it as soon as it is ready. The separately confirmed auto-find
   option may add the exact next series episode without another per-episode prompt. If an uncached
   torrent is still downloading, use **Try Play Again** later. The TorBox token is never sent to
   either discovery provider.
7. Choose **Play** to stream or **Save offline** to let Android download the file in the
   background. Large libraries continue through every TorBox API page. Poster grids reveal the
   loaded catalog in batches, and search always covers the complete result immediately.
8. To replace missing or incorrect artwork, open a title and choose **Edit poster**. Select an
   image from the device; **Edit poster** can later restore or retry the online artwork.
9. Use **Filter** beside the TorBox tabs to exclude files above a chosen size or hide releases
   labelled 4K, 2160p, 4320p, 8K, or UHD. Use **+ List** beside a file, or add every file on a
   title page, then manage and play the queue from **More → Playlists** on the home screen.
10. During video playback, use **Subs** to turn subtitles off, choose an embedded track, attach a
    subtitle file, or search OpenSubtitles after adding your own encrypted consumer key in
    **Settings**. Size, position, style and online timing shift are also configured there.

The in-app setup screen links to the [full TorBox API documentation](https://api-docs.torbox.app/),
the official [TypeScript SDK](https://github.com/TorBox-App/torbox-sdk-js), and the official
[Python SDK](https://github.com/TorBox-App/torbox-sdk-py). The Search footer also identifies
[Cinemeta](https://v3-cinemeta.strem.io/manifest.json) and
[Torrentio Lite](https://torrentio.strem.fun/lite/manifest.json). See [TORBOX.md](TORBOX.md)
for the implemented endpoint, provider, and security details.

PlainPlayer uses embedded tracks and files chosen from the device without an account. Optional
online search contacts only `api.opensubtitles.com` after the user supplies an OpenSubtitles
consumer key and deliberately chooses **Search OpenSubtitles**; the key is encrypted with Android
Keystore and never included in diagnostics.

## Android Auto

PlainPlayer is registered as an Android Auto media app. Android Auto supplies the driver-safe
browser and playback screen; PlainPlayer does not mirror or force its phone interface into the
car display.

1. Install PlainPlayer and open an audio file on the phone at least once.
2. For this sideloaded build, enable Android Auto developer mode and turn on **Unknown sources**
   in Android Auto's developer settings.
3. Reconnect Android Auto. PlainPlayer should appear in the media/app launcher.

The car library contains the last persistently opened audio file. That can be a local file or a
completed TorBox offline download. An active TorBox audio stream can use Android Auto playback
controls, but expiring online links are deliberately not placed in the browsable car library.
Video remains unavailable through Android Auto; phone and TV-box playback are unaffected.

## Google Cast

Tap the Cast icon in PlainPlayer's header or its fullscreen controls, then choose a Cast-enabled
device on the same Wi-Fi network. Android's media notification can also transfer playback using
the output switcher. PlainPlayer uses the standard Google Cast receiver, so the receiver must
support the file's container and codecs; PlainPlayer does not transcode media.

TorBox streams use receiver-accessible HTTPS links and are eligible for Cast. Android
`content://` files and app-private TorBox downloads cannot be fetched directly by a separate Cast
device, so they remain phone/TV-box-only in version 3.2.6. External subtitle files are also local
and cannot be fetched by the standard Cast receiver. When a mixed playlist is transferred,
PlainPlayer sends its online entries and restores the complete local queue after disconnection.
Disconnect Cast before opening a local or downloaded file.

## Android TV and media boxes

PlainPlayer detects Android TV, Leanback, and remote-only Android boxes. Selecting a text field
opens PlainPlayer's own fullscreen, scrollable D-pad keyboard instead of relying on a paired phone
keyboard. Cancel and Search/Done stay visible at the top, while a second Search/Done key remains at
the end of the scrollable key grid. Focusable controls enlarge when selected, and fullscreen
TorBox video keeps a **Series** or **Library** button at the top-left; playlist playback shows
**Playlists** in the same position. The remote Back button explicitly returns from playback to the
originating TorBox or playlist page, even when the box lost the previous activity. The **Audio**
and **Subs** controls are focusable with the remote.
If a device codec stops producing pictures while the audio continues, PlainPlayer automatically
reinitialises that decoder at the current position without disconnecting its MediaSession.

Custom posters are copied into PlainPlayer's private app storage. They survive normal app
updates, require no broad storage permission, and are removed if PlainPlayer is uninstalled.

## Privacy and permissions

- `INTERNET`: optional title/torrent/subtitle discovery plus TorBox browsing, streaming, and downloading
- `ACCESS_NETWORK_STATE`: Cast route discovery and connection-state handling
- Foreground media playback and wake lock: background audio and Media3 system controls
- Android's standard VPN approval and VPN status indicator appear only after a WireGuard
  configuration is imported and the user chooses to connect
- No broad storage or all-files-access permission
- No contacts, location, microphone, camera, advertising ID, account, or analytics permission
- App backup is disabled so encrypted TorBox, AI and WireGuard credentials are not copied to
  another device

Local files are selected through Android's Storage Access Framework. Offline TorBox files are
stored under PlainPlayer's app-specific external downloads directory, require no storage
permission, and are removed when the app is uninstalled.

## Open in Android Studio

Open this folder as an existing Android project. It uses Java 17 source compatibility with core
library desugaring, Android
Gradle Plugin 8.10.1, Media3 1.11.0, compile/target SDK 36, minimum SDK 23 (Android 6.0), and
JDK 17 or newer.

Android 5.x and older cannot install this Media3 1.11 build. If an older device already runs
Android 6.0 or newer but playback still fails, record its model, Android version, and the file's
codec/resolution so a device-specific decoder fallback can be tested.

## Command-line build

Use JDK 17+, Android SDK Platform 36 and Build Tools 36.1.0. Set `ANDROID_SDK_ROOT` or `ANDROID_HOME`, then run:

    bash build-apk.sh

Without release credentials the script builds an unsigned release APK in `app/build/outputs/apk/release/`.
For an installable local development build, run `gradle :app:assembleDebug` with Gradle 8.13 and use the debug APK in `app/build/outputs/apk/debug/`.

To sign a release, set all four variables in your local shell or CI secret store:
`PLAINPLAYER_KEYSTORE_FILE`, `PLAINPLAYER_KEYSTORE_PASSWORD`, `PLAINPLAYER_KEY_ALIAS` and `PLAINPLAYER_KEY_PASSWORD`.
Keep the keystore outside this repository. To install an upgrade over another build with the same package name, both must have the same signing certificate. A locally debug-signed APK cannot replace a previous preview signed with a different certificate.

Use media you have permission to access. PlainPlayer is not affiliated with YouTube, TubeHaus, TorBox, or the catalogues it can optionally connect to.

## Optional support

PlainPlayer is free. If you find it useful and want to support development, [buy me a coffee](https://square.link/u/kAddgU4q). You can also find this link under **Settings → About PlainPlayer**. It opens Square in your browser and is never required to use the app.

## Licence

PlainPlayer source is licensed under the [GNU General Public License, version 3](LICENSE).
Third-party libraries retain their own licences and notices. This release includes a modified copy of TubeHaus Android, with its original GPLv3 licence kept in the module.
