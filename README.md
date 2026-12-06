# TECH RADAR

منصة استخبارات تقنية لأندرويد: تجمع الأخبار والمشاريع والثغرات والعروض من مصادر رسمية
ومجتمعية وبحثية (217 مصدراً و38 تصنيفاً أولياً)، تصنّفها وتزيل تكرارها وتترجمها، وتعمل دون اتصال.

A technology intelligence app for Android: it collects news, repositories, CVEs and
free offers from official, community and research sources, classifies, de-duplicates and
translates them, and keeps everything readable offline.

## Build

```bash
./gradlew :app:assembleDebug      # APK
./gradlew :core:test              # engine tests (pure JVM, always run)
./gradlew :app:testDebugUnitTest  # app JVM tests
./gradlew :app:connectedDebugAndroidTest  # DB/pipeline suite (needs a device)
# In Termux the SDK's adb wrapper is unusable from Gradle; run the suite directly:
adb shell am instrument -w -e class com.techradar.app.CollectorIntegrationTest \
  com.techradar.app.test/androidx.test.runner.AndroidJUnitRunner
./gradlew :app:assembleRelease    # minified release build
```

- Kotlin 2.4.21, AGP 9.5.3, compileSdk 37.1, minSdk 26
- Compose BOM 2026.12.00 (Material 3 1.5.0 with `MaterialExpressiveTheme`)
- Room 2.8.5, WorkManager 2.12.0, OkHttp 5.5.1, kotlinx.serialization 1.12.0, DataStore 1.3.0

## Signing and releases

Release builds use a single fixed key so updates install over previous versions. The key
never enters the repository: CI restores it from repository secrets and verifies the
signature with `apksigner`, while local builds read a git-ignored `keystore.properties`.
With neither present, `:app:assembleRelease` still emits an unsigned APK, so forks build
without secrets. Pushing a `v*` tag builds the signed APK and AAB and publishes a GitHub
release.

See [docs/SIGNING.md](docs/SIGNING.md) for the secrets, local setup, verification and
rotation rules.

## Modules

| Module | Contents |
| --- | --- |
| `:core` | Pure Kotlin engine: models, seed taxonomy/sources, source-URL validation, classifier, deduplicator/event clusterer, importance scorer, RSS/Atom + HN/GitHub/GitLab/NVD/KEV parsers, translation engine with failover, offer lifecycle and date hints, emerging-topic discovery, scheduling/notification/retention policies |
| `:app` | Android layer: Room storage, DataStore settings, OkHttp fetcher (per-host throttling + retries), collection pipeline, translation service, WorkManager jobs, notifications, Compose UI |

`:core` has no Android dependency, so every engine rule is unit-tested on the JVM
(118 tests; 5 more in `:app`).

## Data flow

```
RSS/Atom + HN + GitHub + GitLab + NVD + CISA KEV
        │  Connectors (normalise to RawEntry)
        ▼
Classifier (multi-label over the topic table) ──► Deduplicator (URL/title, then event cluster)
        │                                          │
        │                                          └─ corroboration count on the kept item
        ▼
Room (items, sources, topics, companies, offers, translations, sync log)
        │
        ├─► Company index (brand tags become company rows with mention counts)
        │
        ├─► TranslationService (MyMemory → Mozhi/Google, DuckDuckGo, Yandex → optional Lingva/LibreTranslate, cache, shared circuit breaker)
        ├─► TopicDiscovery (terms repeated across independent sources become proposed topics)
        └─► Notifier (quiet hours, hourly budget, de-duplicated)
```

Collection runs as `CollectWorker` (periodic or manual). It enqueues `TranslateWorker`,
which enqueues `NotifyWorker`; the three stages never overlap by accident.

## Sources

217 entries: 194 RSS/Atom feeds, 18 Google News queries for vendors and brands that publish
no feed (Anthropic, Mistral, xAI, DeepSeek, Qwen, Meta, Intel, AMD, Qualcomm, Samsung,
TSMC/ASML, Arm/RISC-V, printer vendors, Valve…), and 5 engine sources (Hacker News,
GitHub, GitLab, NVD, CISA KEV). Coverage is worldwide and multilingual: Arabic
(عرب هاردوير، صدى التقنية، أنليميتد تك، البوابة، عالم التقنية), German (heise, Golem, ComputerBase,
Hardwareluxx, t3n, Caschys Blog), Spanish (Xataka, Xataka Móvil, Hipertextual, El Androide
Libre), French (Numerama, Journal du Geek, 01net), Italian (Hardware Upgrade, HDBlog),
Portuguese (TecMundo, Olhar Digital, Canaltech), Russian (iXBT, 3DNews, Habr), Chinese
(IT之家, cnBeta), Japanese (Impress Watch, GIGAZINE, ITmedia), Korean (ETNews, ZDNet Korea),
Turkish (Webrazzi, ShiftDelete), and English desks across the US, UK, India and Africa
(Engadget, WIRED, CNET, ZDNET, IGN, GameSpot, Polygon, Space.com, Nature, SecurityWeek,
Dark Reading, Samsung Newsroom, Raspberry Pi, Arduino…). Every endpoint was probed live
before shipping and is re-checked by the live smoke test; dead feeds are recorded as `FAIL`
in the source manager instead of being silently trusted.

Pasting a site homepage instead of a feed is supported: the app fetches that page once and
reads the feed it advertises (`FeedAutodiscovery`), so a newly noticed site becomes a real
source rather than a guessed URL.

Custom feeds pass the same bar as the seed catalogue (`SourceValidation`): HTTPS only, no
embedded credentials, no loopback/LAN targets, and the path must look like a feed (or a
discovered feed). The catalogue is re-seeded on every launch with `INSERT IGNORE`, so
updates add new sources without resurrecting sources a user disabled.

## Companies

`Brands` is a data catalogue of 143 vendors and labs. The classifier tags any of them it
finds in a headline, and the collector turns those tags into `companies` rows with mention
counts, first/last seen and a stable id — so the company list grows with coverage instead of being a fixed vendor list. They drive notifications and remain queryable by tag
(`',' || tags || ',' LIKE '%,id,%'`). Nothing is seeded as a company row, so an entity only
exists because an item actually mentioned it.
The schema moved to version 2 with a real `Migration(1, 2)`, so upgrading keeps items and
favourites.

GitLab projects come from its public API. Codeberg's search refuses unauthenticated
clients ("high influx of requests"), so it is deliberately not polled or scraped.

| Domain | Catalogue coverage |
| --- | --- |
| AI models & providers | OpenAI, Google AI/DeepMind, Hugging Face, Anthropic, Mistral, xAI, DeepSeek, Qwen, Meta AI, Cohere, Perplexity, The Decoder, Simon Willison, Import-free AI offers query |
| Hardware | Tom's Hardware, TechPowerUp, SemiAnalysis, CNX Software, Liliputing, ServeTheHome, Blocks & Files, GSMArena, SamMobile, PhoneArena, Prusa, Bambu Lab, printer-vendor query |
| Cybersecurity | MSRC, Google Security, Talos, SANS ISC, Ubuntu Security, CISA advisories, NVD, KEV, The Record, Trail of Bits, BleepingComputer, Krebs, Project Zero, The Hacker News |
| OS & kernel | kernel.org, LWN, Phoronix, OSNews, 9to5Linux, DistroWatch, Arch, Ubuntu, Fedora, Windows, Android Developers, Apple |
| Open source | GitHub, GitLab, GitHub Blog/Changelog, Changelog, CNCF, Godot, Hacker News |
| Apps & software | Chrome Releases, Firefox/Mozilla, Edge Dev, Opera, Vivaldi, Google Workspace, Microsoft 365, Windows Insider, JetBrains, Spotify, YouTube, Signal, Discord, Notion, Slack, Dropbox, VS Code, Blender, OBS, VLC, Telegram Desktop, Bitwarden, PowerToys, Windows Terminal, Nextcloud, Jellyfin, Immich, Krita, GIMP, KeePassXC, RustDesk, LocalSend |
| Gaming | Eurogamer, PC Gamer, RPS, PlayStation, Xbox Wire, Godot |
| Cloud & protocols | AWS, Azure, Google Cloud, Cloudflare, Kubernetes, Docker, CNCF, APNIC, Cisco |
| Science | Quanta, IEEE Spectrum, Nature, Phys.org, ScienceDaily, MIT Technology Review |
| Offers | AI free-tier/credits query and official vendor announcements; only official sources are marked verified |

## One-screen reader

The app opens on a single news screen; there is no tab bar and no separate Discover or Saved
screen. The top bar carries search, the saved toggle and settings:

- **Search** opens an inline field in the app bar and works offline through the same SQL
  query as the feed. Every word must match across the headline, summary, tags, source name
  and the translated title/summary; exact, prefix and title-term coverage rank first, and
  the strip shows the result count. Punctuation around a term is ignored (`.NET`, `C++` and
  `GPT-4` keep their distinctive characters).
- **Saved** is the bookmark icon next to settings: it narrows the same feed to favourites
(`favorite = 1`) instead of opening another screen.
- **Source icons** load the outlet's own icon (`favicon.ico`, then its Apple touch icon), are
  cached on disk, and are **fitted** inside the 40dp mark instead of cropped, so wordmarks
  and non-square logos stay whole; aggregator redirects (Google News, Hacker News) keep the
  initial.
- **Images** from the feed are shown as a 76dp thumbnail on the card and as a hero image on
  the story screen, decoded to the size the surface needs and cached on disk. Inside a story,
  every inline image is extracted in document order (including `data-src`, `srcset` and
  `figure` sources) and rendered between the paragraphs at its original position; when the
  body is translated, the images keep the same relative placement instead of disappearing.
  Tapping the hero or any inline image opens a full-screen viewer with pinch/double-tap
  zoom and drag; saving downloads the original bytes into `Pictures/TechRadar` on Android
  10+, while Android 8–9 uses the system document picker so no storage permission is needed.
- **Full text** is fetched when a story is opened: the page is cleaned of menus, share bars,
  newsletters and related links, and the article body plus its ordered blocks are cached in
  Room for two weeks (schema v5, additive migration). The extractor handles paragraphs inside
  noisy wrappers, release-note lists, JSON-LD bodies and multi-article layouts; a GitHub
  release that only links to its notes follows that one link. The summary remains the instant
  fallback when a page is paywalled or unreadable.
- **Sync interval** is a 15-minute stepper from 15 minutes to 12 hours: the thumb, the value
  label and the `−`/`+` buttons share one slider state, so they can never disagree.
- **Feed order** opens on Latest (newest first); the Smart relevance order remains one tap
  away for readers who want the ranked view.
- **Sync progress** is a determinate bar fed by the collector: it counts each source as its
  fetch settles (`done/total`) and switches to an indeterminate "classifying and saving"
  phase while the batch is being stored, rather than a text-only "syncing…".
- **Automatic translation** starts on the visible page: when a card is not yet translated and
  its language differs from the target, the view model translates a few cards at a time
  (the background worker keeps draining the rest), so the open feed switches to the chosen
  language without waiting for the next scheduled run.
- **New topics** show up the way X lists what is rising: a compact card a few stories into
  the timeline, with each discovered term, how many stories already cover it and when it
  was first seen. Tapping a row filters the feed to that topic, adds it to the chip strip
  as the selected filter and returns the list to the top. Only trends with stories behind
  them are listed, so a row never opens an empty feed; the collector files recent matching
  stories under a newly proposed term, and discovery ignores terms that also appear in
  lower case (sentence-case headlines) or only ever at the start of a headline, so verbs
  such as "Releases" or "Introducing" no longer become trends.

## Translation without API keys

- `MyMemory` works with no account (verified from this environment).
- `Mozhi` is shipped with verified public instances for three engines: **Google**,
  **DuckDuckGo** (Bing-backed) and **Yandex**. Each engine/instance is a separate provider,
  so a rate limit on Google does not disable the others.
- `LibreTranslate` and `Lingva` remain supported through instance URLs the user adds; every
  public instance probed in December 2026 was down, paused, Cloudflare-gated or required a
  key, so none is shipped as a default and no fake success is claimed.
- `Apertium` is wired as another key-less provider for its installed pairs
  (English↔Spanish/French and others). It has no English↔Arabic pair, so Arabic simply
  falls through to the next provider; it is not claimed as an Arabic engine.
- Official Google Translate requires a paid API key, so it is not wired up. No
  undocumented/unauthorised endpoint is used. SimplyTranslate was probed and not shipped:
  its public endpoint returned empty translations.
- The provider chain is built once per settings shape and reused, so the circuit breaker
  actually remembers a failing service between stories instead of retrying it for each one.
- Opening a story translates it automatically into the content language: title and
  summary through the list translation path, and the full extracted body through the same
  provider chain and persistent cache. Paragraph boundaries survive translation, and a
  blank, unchanged or implausibly short provider answer is retried on the next provider
  instead of being cached as a complete article. Progress is visible, and a failure keeps
  the original text with a retry control instead of claiming success.
- On failure the original text is kept and the item is retried on the next sync; a failing
  provider is skipped for 10 minutes, or 6 hours after a quota error.

## Verified

- `:core:test` — 124 tests, 0 failures, 8 live-gated checks skipped: classification
  (including hint fallback), URL/title dedupe and event clustering, RSS/Atom and
  HN/GitHub/GitLab/NVD/KEV parsing, article extraction (noisy wrappers, release notes,
  JSON-LD and GitHub note links), translation failover with paragraph preservation and
  truncation rejection, quota cooldown, cache, chunking, offer lifecycle, date hints, topic
  discovery, importance scoring, quiet hours/notification budget/retention, source-URL
  hardening and seed-catalogue invariants, company-tag extraction and feed autodiscovery.
- `:app:testDebugUnitTest` — 5 mapper tests, including polymorphic payload JSON round-trip.
- Live article probe (December 2026): 31/34 representative pages extracted, including
  Discord, The Verge, Wired, YouTube, JetBrains, GSMArena, Signal, Firefox and GitHub
  release notes. The three misses were GitHub release pages with no release body at all.
- Live translation probe (December 2026): a two-paragraph article translated through
  Mozhi Google into 308 Arabic characters with both paragraph breaks preserved; the
  provider answer passed the completeness check.
- 4 instrumented tests on the device cover ingestion, clustering, offers, failing-source
  isolation, translation join, favourites, paging, feed search and the sync-progress flow.
- `TECHRADAR_LIVE=1 ./gradlew :core:test --tests '*LiveNetworkSmokeTest*'` — 8 live checks:
  16/16 sampled seed feeds and 37/38 expanded catalogue feeds parsed (one transient Ubuntu
  timeout), GitHub and GitLab project search, Hacker News, NVD, CISA KEV, a real MyMemory
  translation and a full two-paragraph article translation.
- `:app:assembleDebug` (23 MB), `:app:assembleRelease` (2.2 MB, R8 + `lintRelease`),
  `checkDebugAarMetadata`. `lintDebug` and `lintRelease` both report **0 errors, 0
  warnings**, and Kotlin compilation reports zero warnings.
- Termux's Android 16 `aapt2` prints `No package ID 7f found for resource ID ...` while
  linking an API 37 app. This is a known log-only diagnostic from the Termux aapt2
  workaround, not a failed resource link; both debug and release builds exit successfully.
- **Installed and run on a Poco F5 (Android 17 / API 37) over adb**: the launcher opens,
  no crash, and a real sync from every enabled source produced ~1,150 items (106/106
  sources OK), 85 discovered companies, notifications and Arabic translations through
  MyMemory. A warm sync now takes **30 s** for 1,409 headlines (190 new, 0 errors) where
  the same run measured **207–309 s** before the speed work below; 4/4 instrumented
  DB/pipeline tests pass on the device. The single-screen layout, inline search, saved
  toggle and the two-phase progress bar were checked on the device.
- Room compiles every query against the schema (KSP processor).
- `app/src/androidTest/.../CollectorIntegrationTest` — end-to-end ingest/merge/offer/
  translation-join/favourite run against in-memory Room; executes with
  `connectedDebugAndroidTest` on a device or emulator.

## Performance

Collection was measured from the app's own `sync_log` on the device: 1,409 headlines took
207–309 s, of which only ~40 s was network. The rest was CPU and per-row commits, so the
work went there:

- **Dedupe memoisation.** Every candidate was compared against ~400 recent items and each
  comparison re-canonicalised URLs and re-tokenised titles. Those are pure functions, so
  they are now computed once per distinct string in a bounded memo inside `Deduplicator`.
- **Regex-free keyword matching.** `Classifier` used to compile a `Regex` for every brand
  and every encountered keyword, per item. `WordScan` does the same boundary and phrase
  rules with `indexOf` (single tokens need word boundaries, phrases match as substrings so
  "context window" still counts for "context windows").
- **One transaction per source.** Items, offers and the health row are written together,
  and company mentions are aggregated for the whole run instead of one `UPDATE` per
  mention.
- **Wider fetch window.** Twelve sources in flight instead of six (the fetcher still spaces
  calls per host); Hacker News story details are fetched four at a time instead of one by
  one with a fixed delay.
- **Conditional GET.** Each source's `ETag` / `Last-Modified` is stored and replayed on the
  next sync; a `304 Not Modified` skips the download and the parse entirely, so a warm run
  over the whole catalogue only pays for feeds that actually changed.
- **Bounded HTTP.** Responses are capped at 8 MB, HTTP/2 with a shared connection pool and a
  40-request dispatcher is used for the whole batch, and transient failures retry with
  jitter so a wave of failing hosts does not retry in lock-step.
- **Indexed feed order.** `items.importance` is indexed (schema v3) so the smart feed does
  not sort the whole table on every emission.
- **Reader side.** Search is debounced (180 ms), visible stories translate three at a time,
  source icons are downloaded once and cached on disk at 96 px, cards reuse one content
  type, tags are compact surfaces instead of disabled chips, and the first frame is a
  story-shaped placeholder rather than a spinner.

Measured on the JVM for a full 1,400-headline run: classification 1.9 s → 0.23 s, dedupe
13.8 s → 0.82 s. On the device, end-to-end sync went from 207–309 s to 30 s with the same
work done (1,409 fetched, 190 inserted, 0 errors).

## Known limitations

- Verified on one device only (one OEM skin, Android 17); other API levels and OEMs are
  untested.
- No Compose UI tests yet (screens are wired but unrendered in this environment).
- The feed pages with a *Load more* button (60 → 300 cards). It re-queries Room with a
  larger window rather than paginating with offsets, so a changed item order can move a
  card between pages.
- Companies are discovered from brand mentions in headlines; aliases, logos and a
  per-company page are not modelled yet (a company is a tag plus a filtered feed).
- Offers are created only from vendor/deal sources; deadlines are shown only when the
  source text states one.
- Free translation quota on MyMemory is shared per IP: a busy session can translate only a
  handful of items before the circuit breaker pauses it, leaving the rest in the original
  language until the next runs.
- The local database is not encrypted (no personal data is stored, and favourites are the
  only user content).
- iOS/desktop/KMP ports are out of scope.
