# TorBox v1 integration

PlainPlayer uses a compact Android-native REST client for the subset of TorBox v1 needed by a
media player. This avoids bundling a server-oriented SDK and its transitive dependencies into
the APK while following the same public contract as TorBox's official generated SDKs.

## Authoritative TorBox resources

- API base: <https://api.torbox.app>
- Full API documentation: <https://api-docs.torbox.app/>
- Official TorBox API collection: <https://www.postman.com/torbox/torbox-api/overview>
- Official GitHub organisation: <https://github.com/TorBox-App>
- Official TypeScript SDK: <https://github.com/TorBox-App/torbox-sdk-js>
- Official Python SDK: <https://github.com/TorBox-App/torbox-sdk-py>
- Official Java SDK: <https://github.com/TorBox-App/torbox-sdk-java>

The TypeScript and Python SDKs are reference implementations for their own runtimes; they are
not APK dependencies. PlainPlayer's Java client lives in `TorBoxClient.java`.

## Endpoints used in version 3.2.7

| Feature | TorBox v1 endpoint | Authentication |
| --- | --- | --- |
| Browse torrents | `GET /v1/api/torrents/mylist` | Bearer token |
| Stream/download torrent file | `GET /v1/api/torrents/requestdl` | Token query parameter required by TorBox |
| Browse Usenet | `GET /v1/api/usenet/mylist` | Bearer token |
| Stream/download Usenet file | `GET /v1/api/usenet/requestdl` | Token query parameter required by TorBox |
| Browse web downloads | `GET /v1/api/webdl/mylist` | Bearer token |
| Stream/download web file | `GET /v1/api/webdl/requestdl` | Token query parameter required by TorBox |
| Add a confirmed discovery result | `POST /v1/api/torrents/createtorrent` | Bearer token |
| Monitor an Add & Play item | `GET /v1/api/torrents/mylist?id=…&bypass_cache=true` | Bearer token |
| Prepare an opted-in missing next episode | The same `createtorrent`, `mylist`, and `requestdl` routes | Bearer/token parameter as above |

PlainPlayer requests a fresh temporary download URL immediately before streaming or handing a
download to Android. It does not save the token-bearing request URL. The **Library** and source-tab
search fields filter the already-loaded lists entirely on the device and do not call another
endpoint. Every `mylist` route is followed in 1,000-job pages with TorBox's documented `offset`
and `limit` query parameters until the final page, so PlainPlayer no longer truncates the
library at 500 playable files.

When **Settings → Private VPN → Auto-connect for TorBox** is enabled, version 3.2.7 does not begin
these authenticated or public catalogue requests until the embedded WireGuard tunnel is connected.
With drop protection enabled, the shared TorBox transport rejects new requests while the tunnel is
down. The user can deliberately allow direct networking for the current app session from the
visible VPN error screen; there is no silent fallback.

Version 3.0.4 filters the completed file list locally after every page has loaded. The selected
maximum size and optional 4K/2160p/UHD rule also filter Torrentio candidate metadata and TorBox
items when a playlist is prepared. The filter never deletes, cancels, or changes anything in the
user's TorBox account.

TorBox's separate Search API host used by version 1.3 is no longer used. It was not reliably
resolving or accepting connections and its discovery route is not part of the main TorBox v1
OpenAPI contract.

## Discovery providers

| Step | Public endpoint shape | Credential sent |
| --- | --- | --- |
| Find series titles | `GET https://v3-cinemeta.strem.io/catalog/series/top/search={query}.json` | None |
| Find movie titles | `GET https://v3-cinemeta.strem.io/catalog/movie/top/search={query}.json` | None |
| Browse a Smart Search genre | `GET https://v3-cinemeta.strem.io/catalog/{type}/top/genre={genre}.json` | None |
| Load a complete title/episode guide | `GET https://v3-cinemeta.strem.io/meta/{type}/{imdbId}.json` | None |
| Find movie torrent streams | `GET https://torrentio.strem.fun/lite/stream/movie/{imdbId}.json` | None |
| Find episode torrent streams | `GET https://torrentio.strem.fun/lite/stream/series/{imdbId}:{season}:{episode}.json` | None |

Cinemeta provides IMDb-backed title metadata and artwork for both discovery and the grouped
TorBox library. Opening a matched title requests the detailed meta object so PlainPlayer can show
runtime, rating, genres, cast and the complete season/episode catalogue, then associate its
`season` and `episode` numbers with completed TorBox filenames. Positive title metadata is stored
in private app preferences and images are cached in the app cache; neither is required to play a
file. PlainPlayer also lets the user replace a title's artwork with an image copied into private
app storage or retry the online image. Custom artwork never leaves the device. Torrentio Lite follows the
Stremio stream protocol. PlainPlayer ignores direct stream URLs and accepts only stream objects with a valid
torrent `infoHash`. It creates the magnet locally from the hash and advertised tracker sources
and keeps it only in process memory. Manual discovery sends it to TorBox only after the user
confirms the account change. The separate auto-find setting is itself an explicit confirmation
that the exact next series episode may be added without another prompt. Direct IMDb URLs and
`tt...` IDs are supported. TMDB IDs require a separate mapping key,
so PlainPlayer asks the user to search by title or use the corresponding IMDb ID.

Version 3.0.4 keeps the top navigation to **Search**, **Library**, **Torrents**, and **Offline**, with
artwork-backed Cinemeta discovery selected by default. Usenet and web-download files remain
supported and are still included in **Library**, but their
separate source tabs are hidden. Every Cinemeta episode is shown even without a matched TorBox
file; **Search episode** queries Torrentio Lite for that exact IMDb ID, season, and episode and
can return to the same series page afterward.

Discovery starts automatically after the user pauses typing for 500 ms. While that debounced
Cinemeta request is pending, PlainPlayer narrows the last visible title set locally so the screen
reacts to every keystroke. Each edit invalidates older requests, preventing a slower stale
response from replacing newer results. The TorBox token is not involved in these searches.

## Hybrid Smart Search and OpenRouter

`SmartSearch.java` provides a deterministic local parser and ranker. It recognises direct titles,
media type, common genres and moods, years and decades, minimum rating, maximum runtime, cast,
similar-title requests, and an optional TorBox-library-only constraint. It builds Cinemeta title
and catalogue requests, applies the resulting metadata filters, and attaches a short match reason
to each card. This path works without an AI account.

The **AI** screen optionally stores an OpenAI-compatible chat-completions endpoint, model ID and
API key. Its OpenRouter preset uses
`POST https://openrouter.ai/api/v1/chat/completions` with model `openrouter/free`. OpenRouter still
requires the user to create an account and API key; free-model availability and request limits are
provider-controlled and may change. The key is encrypted with a separate Android Keystore AES/GCM
key. Removing AI search deletes both its ciphertext and Keystore entry without affecting TorBox.

Live search never contacts the AI endpoint. An explicit **Search** press sends the typed phrase whenever
AI is configured, without relying on the private parser's confidence or query classification. No TorBox token, library metadata, filenames, IMDb result,
torrent candidate, magnet, or playback URL is included. The response is constrained to a small
JSON search plan; title suggestions are independently resolved to IMDb-backed Cinemeta records.
AI titles are searched by their bare names. Parenthesised release years and object year hints
are used to disambiguate same-name films, rather than being added to the catalogue query.
User-requested filters remain authoritative: AI-invented rating, date, runtime and library-only
restrictions are not applied. Similar-title seeds are accepted only for an explicit similarity
request; identifying a film from a cast clue does not exclude that film from its own results.
The parser accepts common title-list aliases and nested plans, and prefers actionable titles over
standalone metadata parts. If necessary it can recover a title and year explicitly recommended
in the explanation. An unresolved cast clue without a searchable AI title gives a clear retry error.
AI cannot add a torrent, choose a file, or bypass the existing confirmation. Invalid responses,
network errors, rejected keys, and provider limits all fall back to the local Smart Search.
OpenRouter requests deliberately omit reasoning overrides: mandatory-reasoning models can be
chosen by the free router. The 4,096-token completion budget is shared by reasoning and the final
answer. Other compatible endpoints keep the existing 1,000-token limit.
Private fallback queries meaningful film themes in Cinemeta. It separates cast-source titles from
target film titles and explicitly requests AI for cross-title cast clues: Cinemeta supplies only
partial casts, which cannot reliably resolve those clues. Direct actor-name checks require matching
metadata. Popularity alone never counts as evidence for a requested theme or cast.
The settings screen's **Test & Save AI Search** action performs one validation request.
Searches time out after 20 seconds, show their current OpenRouter/Cinemeta stage, and surface the
provider error while retaining private fallback results. AI title suggestions are capped and the
independent Cinemeta matches are fetched concurrently so a slow metadata host cannot serialize
dozens of requests.

Every discovery result card opens the detailed Cinemeta title view. Series use the complete
catalogued season tabs and episode rows; selecting an episode requests Torrentio Lite sources for
that exact IMDb ID, season and episode. Movies expose a single **Find torrent sources** action.
The old manual season/episode number dialog is no longer used, and Back returns through the title
screen to the original live-search results.

After **Add & Play**, PlainPlayer retains the `torrentId` and `hash` returned by `createtorrent`,
requests fresh status for that exact item, and waits for TorBox's `downloadFinished` or
`downloadPresent` flag. It matches the requested season/episode inside a multi-file torrent before
requesting a temporary stream URL. The local Media3 player is explicitly started when that URL is
ready. Cached files normally start during the readiness window; uncached downloads remain safely
in TorBox and expose **Try Play Again** in the result card.

Series pages include a remembered **Autoplay next episode** toggle, enabled by default. When it is
on, PlainPlayer constructs an ordered Media3 queue from later episodes that are already present in
the selected TorBox pack or grouped library title. Duplicate releases are omitted, the active
maximum-size and 4K filters still apply, and the initial queue is capped at 50 entries.

The separate **Auto-find missing episodes** setting is off until the user reads and confirms its
account-change warning. With both settings enabled, the playback service uses Cinemeta's ordered
episode catalogue to identify one exact next episode at a time. It checks completed torrent files
first, then queries Torrentio Lite only for a missing episode, chooses the highest-ranked result
allowed by the active filter, adds it through `createtorrent`, and monitors that exact ID/hash.
Later queued episodes are removed at a gap so playback cannot skip ahead; when TorBox returns a
playable file, Media3 inserts it immediately after the current item and resumes from an ended
player if necessary. The process stops when there is no next catalogue episode, no acceptable
source, a network error, or TorBox does not become ready during the preparation window.

General torrent uploads, Usenet job creation, queue control, deletion, RSS, notifications, and
account management remain outside this integration.

## Credential handling

1. The token is tested with a TorBox library request.
2. An AES key is generated inside Android Keystore and used with AES/GCM.
3. Only ciphertext and the random IV are stored in private app preferences.
4. Plaintext exists only in process memory while making TorBox calls.
5. Removing the token deletes both the encrypted bytes and the Keystore entry.
6. Android app backup is disabled.
7. The token is never attached to Cinemeta or Torrentio Lite requests.

Optional AI credentials use a different preferences file and Keystore alias. The OpenRouter or
custom-provider key is sent only to the HTTPS endpoint chosen on the AI settings screen and is
never attached to TorBox, Cinemeta, or Torrentio requests.

No token, token-bearing URL, or TorBox response is logged by PlainPlayer.

## Offline downloads

Android's `DownloadManager` performs downloads and provides its normal progress/completion
notification. Files are saved below PlainPlayer's app-specific external Downloads directory.
This works without broad storage permission from Android 6.0 onward. The Offline tab can play
or remove tracked files. A completed audio download may be remembered as PlainPlayer's recent
audio item and therefore appear in Android Auto.

## Search screen ownership and verification

The explicit Search/IME/remote action always uses the configured AI. A delayed private typing
search cannot supersede the same submitted query. Query identity uses Unicode compatibility
normalisation, canonical whitespace and removal of invisible format characters, consistently in
parsing, scheduling and the result display filter. A genuinely changed query invalidates previous
work, and stale callbacks are ignored. The search header exposes the installed build version.

`TorBoxSearchUiTest` runs eight Robolectric Android API 34 screen tests. They exercise the real
EditText, click listener, workers, main-loop callbacks and visible card text using deterministic
AI/catalogue transports. These complement the parser and catalogue integration tests; a live
OpenRouter request still requires a user-provided key on the device. The first UI test run needs
Internet access to obtain the test SDK.
