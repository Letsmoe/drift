# Drift

A YouTube Music player. No server: every app talks to YouTube Music directly through a shared Go core. Anonymous by default; an optional YouTube Music sign-in is used only to import the user's library.

## Git

Commit the worktree first if it's dirty, then write your changes. Short, to-the-point commit title; a body explaining the change when the title doesn't carry it; ask if you're unsure what to write. On a feature branch, only commit what that branch is for.

No trailers, ever: no `Co-Authored-By` on a commit, no "Generated with Claude Code" on a PR.

## Writing

Commits and issues carry only what matters. Say the thing, explain what a reader won't see for themselves, stop. No restating the diff, no summarising what you just said, no section that exists because the format seemed to want one.

Write issues and their comments the way you'd explain it to a colleague, in complete sentences.

- Start with a 2–3 sentence summary: what happened, why, and the fix.
- Use short headings, with short paragraphs of normal prose under them.
- Never join ideas with arrows, slashes, colons or dashes. Write "first X, then Y" instead of "X → Y", and "A and B" instead of "A / B".
- Use at most two code identifiers per sentence. Say what each one does the first time it appears.
- Use bullets only for genuinely separate items, and make each bullet a full sentence.
- Use tables only for numbers or timelines.
- Use one date format everywhere: 2026-10-07 18:28.
- Put error messages, paths and commands in code formatting, and long logs in a collapsed `<details>` block.
- Put side findings in a short "Out of scope" section at the end.

## How we work

One agent at a time, with me giving feedback as it goes. Keep each step small enough for me to read in one sitting, and stop to show me rather than piling up work I then have to catch up on.

`main` is what I've reviewed.

Straight to `main`, no branch: typos, one-liners, and anything that only touches how we work rather than the app — this file, `.claude/skills/`, CI workflows, editor config.

Everything else happens on a feature branch off `main`, checked out in the repo root (`git switch -c <branch> main`). Name it `<issue-number>-<slug>` when there is an issue (`12-lyrics-offset`), `<slug>` when there isn't. One branch is one thing; anything found along the way gets written down as an issue and stays off the branch, unless the branch can't finish without it.

Worktrees only when several agents work alongside each other: then each agent gets its own under `.worktrees/<branch>` (`git worktree add .worktrees/<branch> -b <branch> main`), so they don't switch branches under one another.

Before starting on anything, check whether it is already half-built: `git branch` (and `git worktree list`, if agents worked in parallel) for the feature, and read what is on the branch. Sessions end mid-feature, and a branch is where that work is — starting again writes it a second time and loses whatever the first attempt learned. If a branch for it exists, continue on it.

No pull requests unless I ask for one. Review happens here, on the diff, before the merge.

## Issues

Issues on `letsmoe/drift` carry goals across sessions. A session ends and its context goes with it; an issue is the only thing that carries a goal to the next one. So:

- Work that finishes in this session, with me here, needs no issue.
- Work that won't finish in one session gets one, however loosely defined it still is.
- Something concrete found along the way, that isn't what we're doing now, gets one instead of being done.

Write them as soon as the list exists, not once the work starts.

This repo is on my personal account, not neoworks: write to GitHub with plain `gh`, never `gh bot`.

Every issue gets four labels: a type, a priority, an effort and an area. A personal repo has no issue types or issue fields, so all four are labels (`gh issue create --label type:bug --label priority:high --label effort:low --label area:core …`).

- **Type** — `type:bug` something is broken, `type:feature` something new, `type:task` everything else.
- **Priority** — `priority:urgent` drop everything, `priority:high` next up, `priority:medium` normal, `priority:low` nice to have.
- **Effort** — `effort:low` an hour or two, `effort:medium` about a day, `effort:high` several days or needs splitting.
- **Area**, exactly one of:
  - `area:extraction` — `innertube`, `stream`, `lyrics`: talking to YouTube
  - `area:core` — the rest of `core`: library, queue, recommendations, import, downloads, Listen Together
  - `area:desktop` — the Go backend, Rust shell and Svelte frontend
  - `area:android` — the Android app and `core/mobile`
  - `area:release` — CI, packaging, releases

Two areas is fine when an issue genuinely spans them; three means split it.

## Done means verified

Work is done when it has been shown to work, not when the code is written. Shown means one of:

- a test that fails without the fix and passes with it;
- shown in a running instance of the app (the `run` skill), with a screenshot, and one from before if you reproduced it.

`bun run lint` and `bun run test` pass on the branch either way, and `bun run test:live` when `innertube` or `stream` changed.

Then hand it over and stop: what changed in a sentence or two, the evidence, and the branch. When it has an issue, the evidence also goes on the issue as a comment — that comment is what I read, so it's written for someone who wasn't in the session.

Never launch or restart my installed app; run your own instance. When I tell you what's happening, that's the reproduction: take it as given and go find the cause.

## Merging

I review the branch's diff, and it merges into `main` when I say so — never before, and never without evidence. Switch back to `main` and merge with `git merge --no-ff <branch>`, so the branch stays one unit in the history; if it conflicts, resolve it in the merge commit. Push `main`. Then delete the branch (and its worktree, if it had one), and close its issue with `gh issue close <n>`.

## Releases

Publishing a GitHub release (`v<version>`) runs `.github/workflows/release.yml`. It still builds the Electron app, which is gone, so it fails until releases of the Rust shell are decided: `desktop:install` packages Linux only, macOS and Windows are not done. The version lives in `apps/desktop/frontend/package.json`. Release only from reviewed `main`.

## Layout

```
core/               Go module github.com/letsmoe/drift/core: the shared, UI-free core
  music/            domain types (Track, Artist, Album, Thumbnail): the one data shape every app sees
  innertube/        InnerTube client: client profiles, visitor ID, search, home feed, album/playlist/artist/podcast pages, radio, player; `AccountClient` (session-authenticated library reads, the only client that sends cookies); testdata/ holds trimmed real responses (the account/library fixtures are synthesized)
  stream/           resolver (profile chain → best audio URL, cached until expiry) + local HTTP proxy
  library/          local SQLite store (ratings, playlists, saved items, play + search history, impressions, response cache), embedded migrations
  queue/            playback queue: shuffle, repeat, autoplay extension through an Extender; UI-free, apps only render its State
  spotify/          Spotify sources without an account: data-export parser (zip/folder/JSON, plus Exportify CSV) + public playlist/album embed-page fetcher; parsing only, no matching
  importer/         library import: Spotify (matches tracks/albums/artists/podcasts to YouTube Music, remembers matches) or the YouTube Music account (exact IDs, no matching); writes likes/playlists/saved items
  account/          optional YouTube Music sign-in: validates + stores the session in the library, hands the importer an authenticated reader
  browsercookies/   desktop-only, UI-free: reads a signed-in browser session (Firefox family, Chromium family) or parses pasted cookies; runs only on the user's click
  recommend/        recommendation engine over the library + a Catalog (the innertube client): candidates → weighted ranking → diversity re-ranking; also the queue's autoplay Extender
  preview/          Discover's preview segments: the most replayed 30 s of a track from YouTube's heat map, or an estimate
  download/         offline downloads: persistent resumable queue, collections kept in sync, local files served by the stream proxy
  together/         Listen Together: signed identity + friends, Nostr signaling, WebRTC rooms with join approval, queue/playback sync, friends' presence
  jam/              local jam sessions: one host plays, guests on the same network queue songs (mDNS discovery, WebSocket link, join code or QR, host approval, adds that survive going offline)
  releases/         new releases feed: albums and singles of followed and loved artists, first-seen times kept in the library
  mobile/           gomobile adapter: the whole core behind one `Core` object, complex values as JSON strings (Android AAR)
apps/desktop/       desktop backend (Go module …/apps/desktop): core behind a loopback server (stream proxy, RPC WebSocket)
  shell/            Rust shell on svelte-gpui: starts the backend, plays audio (GStreamer), MPRIS player, opens links; runs the UI bundle
  frontend/         the UI: Svelte 5 on svelte-gpui (native, no DOM), bundled to dist/drift.js
  build/            appicon.png; bin/ and package/ are build output
apps/android/       Android app: Kotlin + Jetpack Compose + Media3, core via gomobile .aar; becomes the shared Compose Multiplatform app for iOS too
```

`go.work` ties the Go modules together; the root `package.json` is the bun workspace.

## Architecture

- **Core is a library, not a backend.** No API server, no GraphQL; the only HTTP server is the loopback stream proxy (on desktop it also serves the RPC socket, see Desktop). Desktop calls core through that RPC; mobile calls it through gomobile. Keep all logic (search, queue, stream resolving, caching, recommendations) in `core` so the UIs only display data.
- **Core API is idiomatic Go.** gomobile can't export slices or most structs; a thin adapter package (e.g. `core/mobile`) will wrap the API for mobile later. Don't bend `core` itself around gomobile.
- **Two UIs.** Desktop is Svelte on svelte-gpui (drawn natively, no webview); mobile is one Kotlin Compose Multiplatform app for Android and iOS. iOS is Kotlin too: what differs per platform (playback with Media3 or AVPlayer, the gomobile `.aar` or xcframework, system integration) sits behind a shared interface with an Android and an iOS implementation, both in Kotlin. Swift is limited to the app entry point Xcode needs. Keep platform APIs (Media3, Android `Context`) out of shared code. Desktop and mobile share no UI code, only data shapes through `core/music`.
- **Domain types carry camelCase JSON tags.** `bun run bindings` generates the TypeScript models from them (`frontend/src/lib/backend/generated/models.ts`).

### YouTube extraction (three layers)

1. **Metadata**: InnerTube JSON (search, browse, next) via the `WEB_REMIX` profile. The home feed is `browse` `FEmusic_home` plus continuations; continuation responses also carry an empty tab skeleton, so parse `continuationContents` first. Response structs model only the fields the parsers read; encoding/json matches InnerTube's camelCase keys case-insensitively, so they need no tags. Surprises: unfiltered `search` returns one flat list (a `musicCardShelfRenderer` plus one `itemSectionRenderer` per row, rows prefixed "Song • ", no shelf titles), so the parser groups rows by kind into shelves; album/playlist/podcast pages are `twoColumnBrowseResultsRenderer` with the rows in `secondaryContents`, durations in `fixedColumns`, and album rows leave out album, cover and (when equal to the album artist) artists; playlist continuation uses the `continuationItemRenderer` token and answers with `onResponseReceivedActions` (the `continuations` token is a different, wrong shape); podcast episodes are `musicMultiRowListItemRenderer` with spoken durations ("1 hr 5 min") and their continuation response does not name the show, so the `PodcastPage` continuation token wraps the show next to YouTube's token. Video view counts ("922K views") are rewritten as plays (`viewsAsPlays`) in `PlayCount` and card subtitles. Podcast show covers (`i.ytimg.com/pl_c/…/studio_square_thumbnail.jpg?sqp=…`) are signed and answer 404 a few days after they were issued, so `podcasts.Directory.RefreshSavedCovers` renews saved podcasts' covers (desktop: at startup and every 12 h, then the `saved-items` event).
2. **Stream URLs**: `player` requests via the `VISIONOS` profile, which returns plain, unciphered URLs that download fully without a PoToken (yt-dlp's default client without a JS runtime). Every request needs a visitor ID (`visitor_id` endpoint, fetched once per client); without it YouTube answers "Sign in to confirm you're not a bot". Stream URLs are bound to the requesting IP and expire after ~6 h.
3. **PoToken + cipher** (not built, not needed today): `WEB` is SABR-only, `tv` needs a TV session and `web_embedded` rejects music tracks, so there is no ciphered fallback client worth supporting right now. If `VISIONOS` dies, the fallback is yt-dlp's solver ([yt-dlp/ejs](https://github.com/yt-dlp/ejs), Unlicense) plus BotGuard, both run **in the platform webview** (Android WebView, WKWebView; the desktop shell has none, so it would need one added) behind an interface in core. Not goja: it could not finish solving one player.js (~3 MB) in 5 minutes.

Profile identities (versions, user agents) mirror yt-dlp's `INNERTUBE_CLIENTS` in `yt_dlp/extractor/youtube/_base.py`; when YouTube rejects a profile, check there first.

**Lyrics** (`core/lyrics`): YouTube first. The lyrics page (`MPLYt…` browse ID from the `next` tabs) is requested with the `ANDROID_MUSIC` profile, which returns per-line timestamps (`timedLyricsModel` → `cueRange.startTimeMilliseconds`); without them the `WEB_REMIX` page gives plain text. Lyrics hang on the audio track: music video IDs usually have none. When YouTube has no synced lyrics and the app allows it (opt-in, off by default; title/artist/album/duration go to a third party), LRCLIB (`lrclib.net/api/get`, then `/api/search` matched by title and ±3 s) is asked; its LRC is parsed by `ParseLRC`.

**Playback path:** the UI's `audio_load` command (the stream URL from `StreamURL(videoId)`) → the shell's GStreamer `playbin` → loopback proxy `GET /stream/{videoId}` → resolver → CDN. The proxy forwards `Range` for seeking and re-resolves once when the CDN answers 403/410. It always sends a `Range` upstream (`bytes=0-` when the player sends none, as GStreamer does on its first request): without one the CDN throttles to about playback speed and songs take seconds to start. Set `DRIFT_LOG=debug` to log every stream request. Desktop serves it on the backend's `127.0.0.1:<random>` origin; the engine gets the absolute URL. Mobile will reuse the same proxy. When a video is downloaded (see Downloads) the proxy serves the local file with `http.ServeContent` instead, so seeking and offline playback work with no player change; downloaded covers are at `GET /cover/{videoId}`.

Don't copy code from zemer-cipher or InnerTubeX (GPL-3.0, would make this app GPL) or MetrolistGroup/faraday (no license). Read them for reference only.

## Recommendations

`core/recommend` runs candidate generation → ranking → re-ranking per request; no ML, no account. Every tunable is in `weights.go`.

- **Signals** (per track, decay half-life 30 days, 6-half-life window, each play row its own signal): like 3, completed play (flag or ≥80%) 2, added to a playlist 1.5, partial play 1, clicked impression 0.5; negative: ignored impression −0.15 (cap 3), early skip −1.5 (stopped before 30 s and 50%, plays older than 5 min), dislike −3 (also excluded from all output, with no time window). Followed artists and saved albums add a fixed boost to their affinity.
- **Feedback** ("More of this", "Less like this", `Engine.Feedback`, table `recommendation_feedback`, migration 010, one row per track with the latest kind and how often it was repeated in a row; the opposite kind restarts at 1, `FeedbackNone` clears): one signal at the verdict's time, +2 for more and −2 for less, times the repeat count capped at 3. Less is as strong as a completed play in the other direction, so it pushes the track's first artist and album down (featured artists ÷√n) and is stronger than ignored impressions (−0.15, cap 3) but milder than a dislike (−3). Unlike a dislike it only hides the track itself: for 30 days after one verdict, for good after two in a row (`Profile.HiddenTracks`, dropped from the memoized feed at once like a block). More also seeds radios (2 ≥ the seed minimum). Any track can be rated, not only recommended ones; the track's metadata is stored with the verdict.
- **Reasons**: every `Item` and `Row` already carries a `Reason` (`kind`, `entityId`, `entityName` and the display `text`: "Because you listened to X", "More from X", "Explore X", "From your search “q”", "Rediscover", "Popular on YouTube Music", "Your evening mix"); apps show `Reason.Text` under recommended items. Queue autoplay and magic entries carry no reason (the `Extender` returns bare tracks).
- **Profile**: computed on demand, never stored. A track's weight goes fully to its first linked artist (÷√n to featured ones) and its album; each dimension is normalized to [−1, 1]. Seeds = strongest tracks with weight ≥ 1, top 8.
- **Time of day** (`daypart.go`, tunables `daypart*` in `weights.go`, no migration): plays (not likes, playlist adds or impressions) are weighed by how close the local hour they happened at is to the hour of the request. Each play's weight is multiplied by `0.65 + 0.35·scale·k`, with `k` a bell curve over the circular 24 hours (σ 3 h, wrapped around midnight) and `scale` the total weight divided by the kernel-weighted total over all plays, so only the _distribution_ over the day matters: a history spread evenly over the day, or all at one hour, leaves every track's weight as it was, and a user who plays jazz at 23:00 and techno at 08:00 sees jazz lead at night and techno in the morning. The factor is capped at 2.5, and fewer than 8 plays in the window do not lean at all. The lean feeds track weights, so affinities and seeds follow it. The hour is read in the user's zone: `Engine.SetLocation` (mobile `SetRecommendationTimeZone`, an IANA name; Android sends the device zone at startup and on every Home refresh; unset means the process's zone). A weekday and weekend split was left out.
  - **Dayparts**: morning 5 to 11, day 11 to 17, evening 17 to 22, night 22 to 5 (`DaypartAt`). They do not shape the lean; they key the memoized feed (`rankedFeed.daypart`, so a ranking built in the evening is rebuilt at 22:00 even inside its TTL) and name the mix.
  - **Mix row**: seeds whose weight at this hour is at least 1.25 times their all-day weight are daypart seeds. With at least 2 of them, the radios of the strongest 3 carry the reason `daypart` (entity ID the daypart, text "Your evening mix") instead of "Because you listened to X", so `Rows` shows them as one row. Flat histories give no such row. Android shows a small animated sun or moon (`DaypartGlyph`) before that row's title.
- **Candidate sources** (each item tagged with one, prior in `weights.go`): `related:radio` (radio of each seed), `affinity:artist` (top songs of the top 5 artists), `explore:artist` (top songs of up to 4 related artists the profile doesn't know), `rediscover` (liked/completed tracks unplayed for 30 days), `search` (last 3 searches), `youtube` (home feed songs; the cold-start source). Catalog calls run 4 at a time with a timeout, responses are cached in the library (radio/artist/search 24 h, home 1 h), and a failing source is logged and skipped.
- **Ranking**: `affinity + 0.6·prior − penalties` (played in the last day/week, fatigue from ignored impressions); disliked tracks are excluded. **Re-ranking** per 24-item page: ≤2 per artist, ≤3 per album, no source more than twice in a row, every 7th slot exploration; constraints drop weakest first.
- `Feed` memoizes the ranking (first page 10 min, later pages 30 min, `refresh` forces a re-rank); `Rows` groups by reason ("Because you listened to X", "More from <artist>") and drops thin and youtube-only rows. `Extend` (queue autoplay) takes the radio of the last played track, drops disliked/queued/played tracks and ranks by taste.
- **Steering** (`recommend.Steering`, `Engine.Steering`/`SetSteering`, stored as JSON in the new `setting` table, migration 011): two numbers in [-1, 1], 0 neutral (with both at 0 the ranking is exactly the unsteered one). `Feed`, `Rows`, `Extend` and `Mix` all read it; `SetSteering` drops the memoized feed, and `queue.RefreshRecommendations` replaces the upcoming autoplay and magic entries (the mobile `SetRecommendationSteering` does both). Tunables are the `steer*` and `exploration*` constants in `weights.go`.
  - **Novelty** (familiar −1, new +1): candidate priors of `affinity:artist` and `rediscover` shrink by 0.6·novelty and `explore:artist` grows by 0.8·novelty; every candidate's score gets `0.6·novelty·alignment`, with alignment +1 for a track whose artists and album the profile does not know, −affinity for a loved one and 0 for a known but not loved one (never a bonus for disliked artists); up to 3 more top-artist pages (familiar) or 4 more explored artists (new) are fetched; the reserved exploration slot comes every 3rd (new) to every 14th (familiar) item instead of every 7th.
  - **Energy** (calm −1, energetic +1) has no audio features behind it. It is judged from words in the title and album name (`energy.go`: acoustic, piano, lofi, chill, ambient, … against remix, club, workout, hype, …), +1 per energetic word, −1 per calm word, clamped; the score gets `0.8·energy·energyOf(track)`. Beyond |0.3| the `mood:search` source adds two song searches ("calm acoustic songs", "chill relaxing songs" or "energetic upbeat songs", "workout songs", cached 24 h) with prior `0.5·|energy|`, also for autoplay and magic shuffle, so the steering has such tracks to pick from. Limits: a track without a cue word is neutral and most are, so the effect is a tilt rather than a filter; a title cue says little about the real tempo ("Piano Remix" cancels out, a ballad called "Hype" does not); other languages are not covered. YouTube Music's mood and genre browse categories (`FEmusic_moods_and_genres`) were not used: innertube has no support for them, they list playlists rather than songs, and they would not help `Extend` and `Mix`, which only see radio tracks.
- **Discover** (`Engine.Discover`, swipe previews on mobile): the scored feed (steering applied) minus every track the user ever played, liked, or was shown in Discover in the last 30 days, re-ranked for variety, served in pages. Offset 0 builds the queue afresh (a new session never repeats), later offsets read it for 30 minutes so pages neither overlap nor skip. `RecordDiscoverView(track, source, watchedSeconds)` is the only signal path and writes no play rows, so history stays clean: under 5 s is an ignored impression (surface `discover`, −0.15, cap 3, plus fatigue), 15 s or more a clicked impression (+0.5), in between an impression on surface `discover:seen` that only keeps the track from coming back (the ignored-impression query leaves it out). A like is the normal rating, "More/Less" the normal feedback.
- **Preview segment** (`core/preview`): the catchiest 30 s. `innertube.Client.HeatMap` reads YouTube's "most replayed" curve (`frameworkUpdates.entityBatchUpdate.mutations[].payload.macroMarkersListEntity.markersList`, `MARKER_TYPE_HEATMAP`, slices of `startMillis`, `durationMillis`, `intensityScoreNormalized`) from the `next` response of the `WEB` profile (about 400 KB; the YouTube Music `next` carries none). `preview.FromHeatMap` takes the 30 s window with the highest mean intensity starting no earlier than 10 s (the first slices spike because of replayed intros), 4 s early for the run-up. Without a curve (or a track too short for one) `Estimate` starts 30% into the track, at most 60 s, pulled back so the preview fits. `Locator` caches curves in the library for 14 days (a track without one is cached as empty; a failed request is not) and `Quick` never touches the network.
- **Rabbit hole** (`hole.go`, `hole_state.go`): a chain of related artists as a plain `Hole` value (`StartHole`, `ExtendHole`, `ChooseHoleBranch`; the engine keeps no state about it, callers pass it back in). Each `HoleStep` carries the artist, up to 3 top songs and 3 to 4 `Candidates` (the related artists from the previous artist's page, chosen one first, `Chosen` its index). The next artist is the best related one not yet in the chain, not blocked and with at least one eligible song: score is `(0.5 + 0.8·novelty)·alignment − 0.05·shelf position`, alignment +1 unknown to the profile and −affinity for a loved artist, so unknown artists lead by default, known ones under familiar steering. Songs skip disliked, hidden and blocked tracks, tracks played in the last week and ones already in the chain. Pages come through the cached catalog (24 h). `ChooseHoleBranch` cuts the chain at the step and rebuilds up to 6 steps. Mobile (`core/mobile/hole.go`) keeps one current hole: `HoleStart`, `HoleExtend`, `HoleChoose`, `HoleState`, `HolePlay(fromStep)`; `HolePlay` queues the songs with context `hole:<id>`, and while the queue plays it autoplay (`engineExtender`) returns the steps the queue lacks, extending the hole by 2 first when it holds them all (a finished hole falls back to the radio). Starting another hole replaces the current one, so autoplay of the earlier one reverts to radio. Android: `ui/screens/hole` (route `RabbitHole`, entry points on the artist page and in the track action sheet), pure logic in `hole/HoleModel.kt`.
- **Hidden songs and artists** (`library/hidden.go`, no migration: the `track` and `artist` kinds of `recommendation_block`, so they sync like blocks): `Library.HiddenSet`, `IsHidden` (answers from a remembered set that every block write drops), `HiddenItems` (the Hidden page's list, songs with their cached metadata). A song is hidden itself or through any of its artists, featured ones included. The recommendation side was already there: `Profile.excludes` covers feed, rows, `Extend`, `Mix`, Discover and rabbit holes. Added: smart downloads and smart playlists (`smartUniverse`) leave hidden songs out and the smart download set refreshes on a block change, and mobile `Radio` drops them (except its own seed). **The queue skips, it does not refuse**: `queue.WithHidden` marks entries (`Entry.Hidden`, computed per state) and `Next`, `Advance` and `Previous` step over them, while `Play` and `Jump` still start one, so an album with a hidden track plays through it and a hidden song picked from search plays. It is the queue and not the callers because hiding must also work for entries already queued; `ApplyHidden` drops upcoming autoplay and magic entries that are hidden now and re-emits the state. If everything ahead is hidden, `Next` stays put. Mobile: `HideSong`, `HideArtist`, `UnhideSong`, `UnhideArtist`, `HiddenItems` (each re-applies exclusions to the memoized feed and the queue). Android: "Hide song" and "Hide artist" (confirmed) in the track sheet, "Hide artist" in the artist page's overflow, Settings, Recommendations, Hidden (`ui/screens/hidden`, swipe or Unhide, undo snackbar); `HiddenState` is the shared state, hidden songs are dimmed with an eye-off mark in track lists and the queue, feed tiles collapse like "Less like this", and the gapless and crossfade planners step over hidden entries like the core.
- **Magic shuffle** (`queue.SetMagicShuffle`, shuffle button cycles off → shuffle → magic): `Mix` merges the radios of up to 5 random user-queued tracks, ranked like `Extend`; the queue puts one recommendation (`Entry.Magic`) after every 3 upcoming user entries (≤30 per mix), mixes again when the user queues more, and removes the upcoming ones when magic shuffle or shuffle is turned off.

## Spotify import

`core/spotify` reads, `core/importer` matches and writes; no Spotify account or API is used (new Spotify developer apps are allowlist-only). Three sources:

- **Data export** (`my_spotify_data.zip`, an extracted folder or a single JSON): `YourLibrary.json` (liked `tracks`, `albums`, `artists`, `shows`) and `PlaylistN.json`. Parsed defensively (unknown/missing fields tolerated); the export has no durations and one artist string per track. Only `YourLibrary*`/`Playlist*` files are read.
- **Exportify** (exportify.net, a zip, folder or single `.csv`; `core/spotify/exportify.go`): one CSV per playlist, recognised by a header with `Track URI` and `Track Name` (columns are read by name, other CSVs are ignored). Artists are separated by `;`, `Duration (ms)` fills `Track.DurationMillis` for the matcher. `Liked_Songs.csv` becomes the liked tracks, `Saved_Albums.csv` is grouped by album into saved albums (no URI, so text keys), every other file is a playlist named after the file (`_` as space) with key `exportify:playlist:<file name>` (a trailing `_` marks a duplicate name, so keys stay unique; empty playlists are kept).
- **Public link** (`open.spotify.com/{playlist,album}/<id>`, `spotify:` URIs): the embed page `/embed/<kind>/<id>` carries `<script id="__NEXT_DATA__">` with `props.pageProps.state.data.entity` (`name`, `subtitle`, `trackList` [{uri, title, subtitle "A, B", duration ms}]). It needs a browser User-Agent and is **capped at 100 tracks** per playlist (the UI says so). An album link imports as one saved album.
- **Matching**: query `<title> <first artist>` (`SearchSongs`; albums/artists/podcasts via `Search` and the matching shelf kind). `scoreSong` (pure, in `score.go`) = 0.5 title similarity + 0.3 artist overlap (primary artist weighs 0.7) + 0.2 duration (full within 3 s, 0 beyond 15 s; left out when unknown); feat./remaster/edition noise is stripped; a live/remix/acoustic/... mismatch scales by 0.8, a duration >15 s off by 0.85. Thresholds: song 0.75, album 0.75, artist 0.88 (name only), podcast 0.8. Catalog calls run 4 at a time with a 150 ms pause; 8 failures in a row (or only failures) abort the import.
- **Stored matches**: `import_match` (source, source_uri) -> target id, score and the matched track/item as JSON; "no match" is stored too, so a re-import never searches again (`Options.RetryUnmatched` overrides). `import_playlist` links a Spotify playlist key to its local playlist: a re-import replaces that playlist's entries instead of duplicating it. Likes use `SetRating` (no fake play rows; already-liked tracks are left alone), albums/artists/podcasts use `Save`.
- **API**: `importer.New(lib, catalog, logger)`, `Preview(source)`, `Run(ctx, source, Options, onProgress)`, `Start`/`Cancel` for background runs (one import at a time). Desktop: `app_import.go` + `import-progress`/`import-done`/`import-error` events (shared with the YouTube account import); mobile: `core/mobile/importer.go` (path-based, JSON + `ImportListener`).

## YouTube Music account

Optional sign-in whose only job is reading the user's own library for import and re-sync. Catalog browsing, search, recommendations and playback stay anonymous: only `innertube.AccountClient` attaches the session, never the anonymous `Client` (so the account never touches stream fetching).

- **Cookies**: the `Cookie` header of music.youtube.com (needs `SAPISID` or `__Secure-3PAPISID`). Sources: desktop reads a signed-in browser (`core/browsercookies`) or the user pastes a header, request headers or a "Copy as cURL" command (`ParseCookieHeader`); Android will pass its WebView `CookieManager` cookies to `Core.YouTubeSignIn`. Sign-in validates with `account/account_menu` and stores the session only when that works.
- **Browser support** (implemented): Firefox, LibreWolf, Zen, Floorp, Waterfox on Linux/macOS/Windows (`cookies.sqlite` is copied with its `-wal` to a temp dir, read, deleted; only cookies a browser sends to music.youtube.com, unexpired, container tabs left out). Chrome, Chromium, Brave, Edge, Vivaldi on Linux (v10 "peanuts" key; v11 key from the Secret Service over D-Bus, KWallet through `kwallet-query` as fallback) and macOS (Keychain via `security`, best effort, untested). Chromium browsers on Windows are skipped (app-bound encryption); a profile that cannot be read is listed with a reason instead of failing the rest. Detection only runs from a UI click.
- **Auth**: `Authorization: SAPISIDHASH <ts>_<sha1("<ts> <SAPISID> https://music.youtube.com")>` plus `SAPISID1PHASH`/`SAPISID3PHASH` (built from `__Secure-1PAPISID`/`__Secure-3PAPISID`) space-separated, `Cookie`, `Origin`/`X-Origin: https://music.youtube.com`, `X-Goog-AuthUser: 0`, visitor ID. Signed-out answers (401/403, `logged_in` = 0 in `serviceTrackingParams`, no account header) become `innertube.ErrSessionExpired`.
- **Endpoints** (ytmusicapi `mixins/library.py`; parsers reuse `parseCard`/`parseSongs`, fixtures in `testdata/` are hand-synthesized in ytmusicapi's shapes, no real signed-in capture exists, so verify with `DRIFT_TEST_COOKIES=<cookie header> bun run test:live` after touching them): liked songs = browse `VLLM` (playlist continuations), `FEmusic_liked_playlists` (grid; `LM`/`SE` auto playlists skipped), `FEmusic_liked_albums` (grid), `FEmusic_library_corpus_artists` (subscriptions, list rows), `FEmusic_library_non_music_audio_list` (podcasts, grid), `account/account_menu` (name, handle, email, photo). Grids and lists follow `nextContinuationData`, `continuationItemRenderer` and `appendContinuationItemsAction` continuations.
- **Import**: source kind `youtube-account`, exact IDs, no `import_match`. Liked songs are liked oldest first (the newest YouTube like stays the newest local like; already-liked tracks are left alone), playlists mirror into local playlists via `ImportPlaylist` (source `youtube`, key = playlist ID without `VL`), albums/artists/podcasts use `Save`. Re-sync is running it again; `library.MarkYouTubeSynced` records the time.
- **Storage**: migration `003_youtube_session.sql`, one row (`youtube_session`: cookie header, account name/handle/email/photo, created/validated/last-synced). The cookie header is a credential: `Session` and `library.YouTubeSession` redact themselves in logs and formatting, errors never carry it. Sign-out deletes the row.

## Downloads

`core/download` is an in-app offline cache (like YouTube Music Premium), not exported music: the resolver's best audio stream is stored as-is under `<dataDir>/downloads/<videoId>.<webm|m4a>` next to a cover image (`<videoId>.cover.jpg`), `dataDir` being the directory of `library.db`.

- **Queue**: the `download` table (migration 004) is the persistent queue; states `queued`/`downloading`/`done`/`failed` (`paused` is only reported while the queue is paused or blocked). 2 workers, each streams into `<file>.part` with `Range` (always sent, like the proxy), resumes from the partial file, retries 4 times with backoff and re-resolves the URL when the CDN answers 403/410. Interrupted downloads continue at the next start. Progress events are throttled to ~4/s per download in core; the apps only forward them (desktop: RPC event `downloads`, mobile: `DownloadListener`).
- **Collections**: albums, YouTube playlists, local playlists, smart playlists and Liked Songs (`album`, `playlist`, `local`, `smartplaylist`, `likes` with id `liked`). A collection's tracks are recorded in `download_collection_track`; a file is deleted when it is neither downloaded explicitly (single-track download) nor listed by any collection (reference counting). **Keep downloaded** collections sync: local playlist/likes edits via `library.OnChange` (immediately), YouTube albums/playlists at startup, every 6 h and when their page opens (`RefreshCollection`).
- **Smart downloads** (`download/smart.go`, collection kind `smart`, id `smart`; no migration, the switch and the limit are `setting` rows `smart_downloads.enabled` and `smart_downloads.limit_megabytes`, default 2048, minimum 100): a computed collection that is always kept. Its tracks are the likes of the last 30 days (newest first, `LikedTracksSince`), then the top 100 most played songs of the last 90 days (`MostPlayedSongs`, listening time as in a recap), without repeats and without disliked tracks. They are taken in that priority order until the next one would pass the limit, then the rest is dropped (strict priority, so a big track never lets a lesser one in). A track counts with its real file size once downloaded, before that with duration × 160 kbit/s (240 s without a duration). Tracks that leave the set go through the normal reference counting, so a file another collection or an explicit download needs stays. It is recomputed at startup, every 6 h (`RefreshKept`), after any like change (`library.OnChange`) and when downloads are allowed again, but not by itself while `SetAllowDownloads(false)`; the user's own actions (switch, limit) always recompute. `SetSmartEnabled`, `SetSmartLimit`, `SmartStatus` (enabled, limit, bytes used by finished files, track and done counts) and `SmartVideoIDs` are the API (mobile: `SetSmartDownloads`, `SetSmartDownloadLimit`, `SmartDownloadStatus`, `SmartDownloadVideoIDs`). Removing the collection or `DeleteAll` turns it off. Android: Settings has the switch, the limit slider (512 MB to 10 GB) and an animated storage bar; the Downloads page lists the collection and marks its tracks with a "Smart" badge.
- **Offline**: Liked Songs, local playlists, downloaded lists and the queue work for downloaded tracks; `Downloaded()` lists carry the local cover as thumbnail. Catalog pages fail as before; autoplay and recommendation sources log network failures at debug level only.
- **Network policy**: `SetAllowDownloads(false)` (mobile "Download only on Wi-Fi") interrupts like pause; the setting itself lives in the app.
- Tests use an `httptest` fake CDN (Range, 403, cut transfers); `TestLiveDownloadsASearchedTrack` runs with `bun run test:live`.

## Smart playlists

`core/library/smart_*.go`, migration 016 (`smart_playlist`: id, name, rules JSON). A smart playlist stores rules, never tracks: `EvaluateSmartRules` works the tracks out in SQL each time (`SmartPlaylistPage`, `SmartPlaylists` for the listing, `CountSmartRules` for the editor's live count).

- **Rules**: `SmartRules{match all|any, conditions, sort, limit}`, defaults filled in by `normalized()` (all, most played, limit 100, at most 500; invalid rules are `ErrInvalidSmartRules`). Conditions: `liked`, `notPlayedForDays`, `playedAtLeast` (count within days, 0 days is ever), `playedInLastDays`, `addedInLastDays` (liked or put in a playlist), `artistIs`/`artistIsNot`/`albumIs` (a `SmartTarget` matched by ID, or by name when it has none), `artistPlayedUnder` (the track's first artist), `durationUnder`/`durationOver`, `inPlaylist`/`notInPlaylist`. Sorts: `mostPlayed`, `recentlyPlayed`, `recentlyLiked`, `random` (hashed with the UTC day, so stable for a day), `title`.
- **What counts**: the candidates are songs the user is tied to (liked, in a playlist or played) and not disliked. A play counts when it completed or ran 30 s, so skips are not plays. Only the `track` table is read, so the import match JSON is not needed.
- **Presets** (`SmartPresets`, `AddSmartPreset`): Forgotten favourites, On repeat, Fresh likes, Deep cuts you love.
- **Downloads**: collection kind `smartplaylist` (id = playlist ID), always kept. It refreshes on likes, any playlist edit and its own rule changes (`ChangeSmartPlaylist`), at startup, every 6 h and when its page opens, but not on plays: refreshing on a play would drop the playing song from "not played for 30 days" under the listener. Deleting the playlist removes the collection.
- **Android**: mobile `SmartPlaylists`, `SmartPlaylist`, `CreateSmartPlaylist`, `UpdateSmartPlaylist`, `DeleteSmartPlaylist`, `EvaluateSmartRules`, `CountSmartRules`, `SmartPlaylistPresets`, `AddSmartPlaylistPreset`. Smart playlists are listed in the Library with a sparkle on the cover (`ui/screens/smartplaylist`: page, rule editor, `describeRules` for the one-line summary, `SmartRulesDraft` for editing), but not in the playlist picker, as their songs cannot be picked. Play context `smartplaylist:<id>`.

## New releases

`core/releases`, migration 020 (`release`: browse ID, kind album or single, artist, year, cover, `first_seen_at`, `seen_at`, `notified_at`). `Service.Refresh` reads the artist pages of the followed artists (saved items) plus the taste profile's strongest 30 (affinity of at least 0.35, blocked artists left out), 4 at a time, and parses the `Albums` and `Singles & EPs` shelves (`parse.go`; cards carry only a year, "2024" or "Single • 2024", no exact date). Each artist's parsed releases are cached in the library for 11 h, a failing artist is skipped and when all fail the error is `ErrNoArtistReachable`.

- **What is new**: a release is new for 60 days after Drift first saw it (`SaveReleases` returns the ones it did not know) and only when its year is not older than the year 60 days ago, so an artist's back catalogue does not flood the feed the first time they are read. Releases without a year pass the year check. New to Drift is not the release day: a release from last month of an artist followed today counts as new today.
- **Seen and announced**: `MarkSeen`, `MarkAllSeen` set `seen_at`. `TakeAnnouncements` returns the unseen new releases once and marks them announced, so a notification never repeats and a release the user already opened is never announced.
- **Refresh**: `Run` refreshes 20 s after startup and every 12 h while the core lives (the mobile `Core` starts it); mobile `SetReleaseListener` hears what each of those found. Also mobile `Releases`, `UnseenReleaseCount`, `RefreshReleases`, `MarkReleasesSeen`, `MarkAllReleasesSeen`, `TakeReleaseAnnouncements`.
- **Android**: `ReleasesState` (app-wide list, reloads on the listener) feeds a "New releases" row on Home (unseen first, under the recent songs while something is unseen, below the recommendations otherwise), the `NewReleases` page (grouped This week, This month and Earlier by `groupReleases`, pull to refresh, a check to mark all seen) and a Library row. Unseen releases carry an accent dot (`UnseenDot`) that shrinks away when the release is opened. Pure logic is in `releases/` (`ReleaseGroups.kt`, `ReleaseNotificationContent.kt`).
- **Notification**: the Settings switch "New releases from artists you follow" (off by default, asks for the notification permission first) schedules `NewReleasesWorker` with WorkManager every 12 h on any network. The worker refreshes, takes the announcements and posts one grouped inbox-style notification (`NewReleaseNotifier`) only while the permission is granted; tapping it opens the page. Turning the switch on first marks what is unseen as announced, so only later finds notify.

## Listen Together

`core/together`, ported from otter's Watch Together (`apps/backend/internal/together`, same owner). No server: peers meet on public Nostr relays (`DefaultRelays`, ephemeral kind 25051), then talk peer-to-peer over a WebRTC data channel (pion, STUN only; symmetric NAT on both ends fails, like in otter).

- **Identity**: an Ed25519 key per user (migration 007, `together_identity`; the seed is a credential and redacts itself). The fixed user ID friends add is the first 60 bits of `sha256(publicKey)` as 12 symbols (`K7QD-9MZA-X2PT`). Every relay message is an envelope signed over `topic + body`, and receivers drop anything not signed by the ID it claims (`openSigned`), so nobody can pose as a trusted friend.
- **Topics**: each sealed with AES-GCM under an scrypt key derived from a user ID plus a salt; the topic is a hash of that key. Room = host's ID (`drift-room-v1`), invite inbox = recipient's ID, presence = sender's ID. Anyone who knows an ID can reach these topics; the signatures decide what is believed.
- **Rooms**: star around the host, who forwards between guests. A guest repeats `join` every 2 s; the host offers at once to trusted friends (`together_friend.trusted`) and keeps everyone else in `Requests` (answering `waiting`, guest status `awaiting`, 3 min patience) until the user accepts (optionally trusting them from then on) or declines (`declined`). Every new connection asks again.
- **Sync** (`sync.go`): queue states go around whole with a Lamport version + origin peer ID (ties break by origin, so everyone converges); receivers `queue.Adopt` them, keeping entry IDs so the current track doesn't restart. A guest shares nothing until it adopted the host's queue; only the host's autoplay extends (desktop's extender returns nothing while `Following()`). Play/pause/seek go out as playback messages (tolerance 0.75 s); the host also sends its position every 5 s (tolerance 2 s). New guests get the host's queue and extrapolated position.
- **Presence** (`presence.go`, lobby in `lobby.go`): while online and sharing (`share_presence`, on by default), the current track (smallest cover only), position, paused and whether a session is open go to the presence topic on changes (1 s debounce, seeks > 3 s) and every 20 s; friends are offline after 65 s of silence or an explicit offline message (sent on quit and when sharing is turned off). The lobby runs once the user has friends or used Listen Together; one relay subscription covers the inbox and all friends' presence topics.
- Desktop: `app_together.go`, events `together` (State) and `together-playback`; the player reports to `TogetherReportPlayback` every 5 s and on user actions. Tests run two instances over in-process signaling and loopback WebRTC; `TestLiveListenTogetherOverPublicRelays` uses the real relays (`bun run test:live`).

## Jam

`core/jam`: people in one room share a queue without accounts or internet. One phone, the host, plays; the others are remotes that see the queue and add songs. Its own package instead of a transport inside `core/together`, because a Listen Together room is built around Nostr relays, WebRTC and a signed identity from the first line; the jam reuses the parts that carry over (`queue.State`, the Lamport order with origin tie-break, the approval model) and swaps the rest.

- **Transport** (`transport.go`): `Transport`, `Listener` and `Link` are the seam; `WebSocketTransport` is the one built (gorilla, ping every 5 s, a link silent for two intervals is dead). Bluetooth or Wi-Fi Direct for rooms without a shared network would implement the same interfaces on the platform (and need their own code format); not built.
- **Discovery** (`discovery.go`, `discovery_mdns.go`): `Discovery` announces and browses `_driftjam._tcp`; the default is pure-Go mDNS (`grandcat/zeroconf`, MIT). zeroconf drops goodbyes and reports a service once, so browsing restarts every few seconds and a jam that stops answering is reported gone. Android cannot list interfaces from Go, so `core/mobile` takes a `JamPlatform` (`NsdManager`, the multicast lock and the device address) instead.
- **Joining** (`code.go`): a join code is the host's IPv4 address, port and a 4-byte session secret as 16 base32 symbols (`K7QD-9MZA-X2PT-4RHW`); the QR code is the same text behind `drift-jam://`, so any camera app opens Drift on it. Holding the secret gets a guest in at once; a guest found through discovery has no secret and waits in `State.Requests` until the host accepts (`Approve`) or declines (`Decline`, remembered per device for the session). After the first welcome a guest gets a token and returns without being asked again. Ten wrong secrets stop the host honouring secrets at all.
- **Queue**: the host owns the queue. `QueueChanged` bumps a version and sends the whole state to every online guest; guests keep it read-only in `State.Queue` and never touch their own playback queue. A guest's add is a message with a request ID; the host applies it with `queue.AddFrom(tracks, name)` (entries carry `AddedBy`) once per ID and acknowledges it inside the next queue message, or on its own for a repeat. A guest keeps unacknowledged adds in `State.Pending`, shows them as waiting and sends them again after every reconnect (backoff 1 s to 5 s, forever), so offline adds merge exactly once.
- **Sync of the player**: the host reports `ReportPlayback` on changes and every 5 s; guests only see it (`State.Playback`). The message set ignores unknown types and every connection starts with a versioned hello and welcome, which is where the party speaker (#62: every phone plays, clock sync messages) plugs in.
- **Mobile**: `core/mobile/jam.go` (`JamHost`, `JamJoin`, `JamJoinNearby`, `JamApprove`, `JamAdd`, `JamStartBrowsing` ..., state as `jam.State` JSON through `JamListener`). Android: `jam/` (`JamController`, `JamNetwork` seam, pure presentation) and `ui/screens/jam/`; the Library has a Jam row, search opens with "Add to jam" (`Routes.Search(jam = true)`), the queue sheet shows who added what, and Android 17's local network permission is requested before the first use.
- **Staying alive** (Android): while a jam is open (a host, or a guest until the jam ended or declined it, `JamState.needsKeepAlive`), `JamKeepAliveWatcher` starts `JamService` through the `JamKeepAlive` seam (the way `importing/` does with `ImportKeepAlive`). It is a `connectedDevice` foreground service whose ongoing notification (`jamNotificationContent`, pure) shows "Hosting a jam · 3 guests" or "In Alex's jam", offers "Let in" when exactly one guest waits, and "End" or "Leave". It holds a multicast lock and a Wi-Fi lock (`JamWifiLocks`) only while it runs and stops itself when the jam ends. The notification permission is asked once for import, jam and playback by `NotificationPermission` and `rememberNotificationPermissionAsk` (rationale first, a refusal is remembered).
- Tests run two jams over loopback WebSockets with a fake discovery (`jam_test.go`), plus one real mDNS round trip that skips without multicast.

## Desktop

Rust shell + Go backend, two processes. The shell is a crate on [svelte-gpui](https://github.com/neoworks-dev/svelte-gpui) (QuickJS runs the Svelte UI, GPUI draws it, no webview), which has to be checked out next to this repo (`neoworks/svelte-gpui`; a worktree reaches it through `.worktrees/svelte-gpui`). Everything about working with the shell, screenshots and packaging is in `apps/desktop/shell/README.md`.

- **Backend** (`apps/desktop`, binary `drift-backend`): `App` (package main) holds every method the UI calls. `main.go` listens on `127.0.0.1:0`, serves the stream proxy (`/stream`, `/cover`) and `/rpc` (no UI), then prints `drift-backend {"url":…,"token":…}` on stdout. With `-exit-with-stdin` (set by the shell) it shuts down when stdin closes, so it dies with the shell.
- **Data directory**: `<UserConfigDir>/drift` (`library.db`, `downloads/`). The app was called Otter Music before: `migrateLegacyDirectory` (`app.go`) renames an existing `<UserConfigDir>/otter-music` to it when the new one does not exist.
- **RPC** (`hub.go`, `rpc.go`): one WebSocket, JSON text messages. Request `{id, method, params: [...]}` → `{id, result}` or `{id, error}`; events `{event, data}` (`queue`, `downloads`, `import-progress`/`import-done`/`import-error`) go to every connection through `App.emit`. Any exported `App` method is callable (reflection, positional JSON params; returns nothing, a value, an error or both); `?token=` is required, the origin is not checked. Nothing here is specific to the shell, so a TUI, CLI or remote can be another client (`scripts/desktop-shot.ts` queues tracks this way).
- **Bindings**: `bun run bindings` = `go run . -bindings …` (`bindings.go`: reflection for types, the Go AST for parameter names) → `frontend/src/lib/backend/generated/{App,models}.ts`, interfaces grouped by Go package (`music.Track`, `main.QueueStep`); pointers are `T | null`, `omitempty` fields optional, `time.Time` a string. Transport: `#lib/backend/rpc.ts` (`call`, `onEvent`).
- **Shell** (`shell/src`): `main.rs` registers the commands the UI `invoke`s (typed in `#lib/backend/commands.ts`) and runs svelte-gpui; `backend.rs` starts `drift-backend` with `-exit-with-stdin` and reads its announcement (`backend_address` answers `{url, token}`); `external.rs` opens http(s) links in the browser (`open_external`). The backend binary is found through `DRIFT_BACKEND_BINARY`, next to the executable (also through a symlink), under `backend/` next to it, or in `build/bin` of the checkout. File dialogs are svelte-gpui's (`files.pickFiles`).
- **Audio** (`shell/src/audio.rs`, `audio/fade.rs`): two GStreamer `playbin` pipelines, slot 0 plays and slot 1 carries the ending song of a crossfade. The UI drives them with `audio_load`, `audio_play`, `audio_pause`, `audio_seek` (accurate), `audio_stop`, `audio_set_volume`, `audio_set_gain` and `audio_crossfade` (the engine fades both slots, equal power, on its own thread; the UI only says when), and gets `audio` events back (position, duration, state, buffering, ended, error). `gst-libav` is deliberately not needed (Opus decodes with base, AAC with `faad` from bad). `DRIFT_AUDIO_SINK=fakesink` plays to nowhere and `DRIFT_AUDIO_LOG=<file>` writes every event as a JSON line, so tests make no sound.
- **MPRIS** (`shell/src/mpris.rs`): the shell is `org.mpris.MediaPlayer2.drift` (`drift.instance<pid>` when another Drift holds the name) with `DesktopEntry` `drift`, so media keys, desktop widgets and `playerctl` work. The UI pushes song and state with `mpris_update` (`#lib/player/mprisBinding.svelte.ts`); requests come back as `mpris` events. There is no Raise, as the shell has no handle on the window.
- **UI state**: the host has no `localStorage`, so `#lib/storage.ts` keeps one JSON file, `<UserConfigDir>/drift/ui-state.json` (read before the app mounts, written back in the background), with the same `getItem`, `setItem` and `removeItem`.
- **Packaging** (Linux only so far): `desktop:install` runs svelte-gpui's `scripts/package.mjs` on `frontend/`, whose `package.json` holds the `"svelte-gpui"` metadata (name, id `dev.letsmoe.drift`, icon, `crate` pointing at `shell/`). It builds the shell with `--features package` (`Options::embedded`), so the bundle is inside one executable, and installs it with `drift-backend` next to it in `~/.local/share/drift`, a link in `~/.local/bin` and `drift.desktop`.

## Commands

Run from the repo root:

| Command                                       | What it does                                                                                                                                                                                  |
| --------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `bun install`                                 | install frontend deps                                                                                                                                                                         |
| `bun run tools`                               | install golangci-lint v2 into `~/go/bin`                                                                                                                                                      |
| `bun run desktop:dev`                         | fresh backend build, the UI bundle rebuilt on every save and the shell reloading it (`scripts/desktop-dev.ts`; `--plain` runs svelte-gpui's plain host with no audio; restart for Go changes) |
| `bun run desktop:build`                       | UI bundle (`frontend/dist/drift.js`), backend (`build/bin/drift-backend`), shell (`shell/target/release/drift`)                                                                               |
| `bun run desktop:start`                       | run the last build (shell with `--bundle`)                                                                                                                                                    |
| `bun run desktop:install`                     | build and package, then install for the current user (`scripts/install-desktop.ts`, Linux: `~/.local/share/drift` + `~/.local/bin` link + `drift.desktop`)                                    |
| `bun scripts/desktop-shot.ts OUT.png SECONDS` | screenshot of the app on svelte-gpui's offscreen display; `--shell` for the Rust shell, `--track JSON` to play something, `--path /album/ID` to open a page (see `shell/README.md`)           |
| `bun run lint:shell`                          | `cargo clippy` for the shell                                                                                                                                                                  |
| `bun run bindings`                            | regenerate `frontend/src/lib/backend/generated` after changing exported `App` methods or their types                                                                                          |
| `bun run android:core`                        | build `apps/android/app/libs/drift-core.aar` from `core/mobile` (needs gomobile + Android SDK/NDK; skips when up to date)                                                                     |
| `bun run android:build`                       | debug APK (`gradlew assembleDebug`; builds the core AAR first)                                                                                                                                |
| `bun run android:install`                     | install the debug build on the connected device/emulator                                                                                                                                      |
| `bun run android:start`                       | install, then launch the app                                                                                                                                                                  |
| `bun run android:logs`                        | logcat of the running app only                                                                                                                                                                |
| `bun run android:lint`                        | Android lint                                                                                                                                                                                  |
| `bun run test`                                | Go tests for core                                                                                                                                                                             |
| `bun run test:live`                           | live tests against real YouTube (`-tags live`), same as the daily canary                                                                                                                      |
| `bun run lint`                                | golangci-lint (core + desktop), prettier, eslint, svelte-check                                                                                                                                |
| `bun run format`                              | gofumpt + goimports via `golangci-lint fmt`, then prettier                                                                                                                                    |

After writing changes, run `bun run lint` and `bun run test` and fix everything they report; `bun run lint:shell` too when the shell changed. Run `bun run test:live` after touching `innertube` or `stream`.

## CI

- `.github/workflows/ci.yml`: core (golangci-lint, `go test -race`) and desktop (frontend lint/check, golangci-lint, `go test -race`, `desktop:build`, `lint:shell`) on push to main and PRs. The desktop job checks out svelte-gpui next to drift and installs GPUI's and GStreamer's development packages.
- `.github/workflows/canary.yml`: daily live tests against YouTube; on failure it opens an issue labelled `canary`, or comments on the open one. GitHub runner IPs may get bot-checked by YouTube more often than home connections, so a canary failure that doesn't reproduce locally may just be the runner.

## Frontend (apps/desktop/frontend)

- **svelte-gpui, not a browser**: the bundle runs in QuickJS and GPUI draws it, so there is no DOM, no CSS, no `localStorage` and no `<audio>`. Components are Svelte 5 built from svelte-gpui's primitives (`View`, `Text`, `Button`, `Image`, `Icon`, `Scroll`, `Popover`, …, imported from `@neoworks/svelte-gpui/ui`) and its kit (`@neoworks/svelte-gpui-ui`: `Button`, `Checkbox`, `Slider`, `LoadingSpinner`), styled with `Style` objects. Its docs are `svelte-gpui/docs` (`primitives.md`, `styles.md`, `web-differences.md`). `svelte.config.js` only turns runes on; the types resolve through the `paths` in `tsconfig.json`.
- **Build**: `build.mjs` calls svelte-gpui's `build()` on `src/main.ts` and writes `dist/drift.js`. It bakes in `DRIFT_BACKEND_URL`, `DRIFT_BACKEND_TOKEN` (for the plain host; the shell answers `backend_address` itself) and `DRIFT_START_PATH` (the page to open on, for screenshots). `virtual:pages` lists `src/pages/<Name>.svelte`, so a page is found by its file name.
- **Boot**: `main.ts` starts `Boot.svelte`, which loads the UI state file and the backend address and only then imports `App.svelte`, because the host answers files and commands only after `start()` and stores read their saved values when their module is evaluated.
- **Router** (`#lib/router.svelte.ts`): in memory, with the paths the web UI had (`/album/:id`, `/search?q=…`). `goto(path)`, `back()`, `forward()` and the reactive `router` (`path`, `href`, `params`, `query`, `page`); `App.svelte` shows `pages[router.page]` with `{ params, query }` as props. Pages fill their box and scroll themselves: long ones are blocks in a `PageList` (only the blocks near the window are built).
- **Storage** (`#lib/storage.ts`): synchronous `getItem`, `setItem` and `removeItem` over the UI state file, in place of `localStorage`.
- **Theme** (`#lib/theme.ts`, `#lib/appearance.svelte.ts`): `colors`, `radii`, `fontSizes` and the shared transitions. `appearance` holds the accent and the secondary text colours, which follow the cover of the playing track. The old layout's theme had a 14 px root font size, so Tailwind's spacing numbers it had no token for were 3.5 px wide: a `h-14` row was 49 px, `size-58` 203 px and `text-6xl` 52 px. Sizes taken from the old design are written as those pixel values.
- **`#lib/...` imports** (defined in `package.json` `imports`) **with the file extension**: `#lib/format.ts`, `#lib/components/TrackTableRow.svelte`. Components never import `#lib/backend` directly; go through `#lib/api/` so the transport stays swappable.
- **Runes only.** State with logic goes in `.svelte.ts` classes (see `#lib/search/songSearch.svelte.ts`).
- **Text fields** go through `#lib/layout/TextInput.svelte` or `TextArea.svelte`, which tell `textFocus` that someone is typing so the Space shortcut does not play and pause.
- **Images** use `Cover`: it crops to its box, except circles, which round the image itself (a cropping `Image` is not clipped to its own box or its radius).

### Design system

Music-specific components live in `frontend/src/lib/components`, built on `Label` (the type scale and tones), `IconAction`, `Cover` and the svelte-gpui primitives; use those and svelte-gpui's kit before writing new ones. Generic primitives belong in svelte-gpui. `@neoworks-dev/config` (the ESLint config) comes from npm; to work on it alongside Drift, `bun link` it from `../neoworks.dev/packages/` and don't commit the link.

## Code Style

When editing or generating code, prioritize readability and maintainability over cleverness.

Rules:

- Preserve descriptive names. Do not shorten identifiers.
  - Good: `recordId`, `customerAccount`, `paymentMethod`
  - Bad: `rid`, `acct`, `pm`

- Use `camelCase` for variables, functions, parameters, and object fields unless the language, framework, or existing codebase requires another convention.
- Prefer explicit control flow over shorthand.
- Avoid `??`, ternary `?:`, and compact conditional expressions unless they clearly prevent a large amount of repetitive code without reducing readability.
- Do not deeply nest logic.
  - More than 2 indentation levels is too much.
  - Use guard clauses, early returns, helper functions, or extracted validation steps instead.

- Keep functions short and focused.
  - Split large functions into smaller functions instead of writing one huge function.
  - Each function should have one clear responsibility.

- Add comments only when the code is not immediately readable when skimming.
- Comments must be technical, concise, and useful.
  - Good: `// Normalize external IDs before database lookup.`
  - Bad: `// Now we loop through the items and do the thing.`

- Do not add obvious comments that restate the code.
- Prefer clearly named helper functions over long inline logic with comments.
- Do not change behavior, public APIs, data shapes, validation rules, or side effects unless explicitly asked.
- Match the surrounding code style when it conflicts with these rules.

## Tests

Go tests live next to the code (`*_test.go`). InnerTube parsers are tested against trimmed real responses in `testdata/`; when YouTube changes a response shape, capture a fresh one, trim it to the fields the parser reads, and add a test before fixing the parser.

Use Read/Write/Edit instead of sed/awk/python
