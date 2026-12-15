# AGENTS.md

Guidance for coding agents (and humans) working on **Hephaestus**, an unofficial, read-only Android
client for Weights & Biases (W&B). Read [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the full
technical notes; this file is the short operational version.

## Project at a glance

* Kotlin + Jetpack Compose (Material 3), single module `:app`, package `io.github.giulioromualdi.hephaestus`.
* `minSdk 26`, `targetSdk 36`, `compileSdk 37.2`, Java 17, AGP 9 (compiles Kotlin itself; the
  Compose compiler plugin version sets the Kotlin version).
* No backend: the phone talks only to the user's W&B server over HTTPS + GraphQL.
* The app name is **Hephaestus** everywhere (code, docs, assets, commit messages). The project was
  once called "Efesto": never reintroduce that name.

## Layout

| Path | Content |
| --- | --- |
| `app/src/main/java/.../hephaestus/` | `MainActivity`, `HephaestusViewModel` (session + back stack), `ProjectSession` (state and caches of one open project) |
| `.../hephaestus/data/` | `RunRepository` contract (`Models.kt`), `GraphRepository` (HTTPS/GraphQL), `DemoRepository` (deterministic synthetic data), parsing, `Prefs`, `SessionVault` (Keystore-encrypted credentials) |
| `.../hephaestus/ui/` | Compose screens: login, projects, workspace (panels, charts, dialogs), runs, compare, run pages (overview, logs, files), about, theme |
| `app/src/main/resources/graphql/` | GraphQL documents, also executed by `tools/check_api_contract.py` |
| `app/src/test/` | Unit, Robolectric and Roborazzi tests; reference screenshots in `app/src/test/screenshots/` |
| `branding/` | `make_logo.py` (single source of the logo), README banners, light screenshots, demo GIF/MP4 |
| `tools/` | SDK setup, emulator launcher, env script, API contract check |

## Commands

All tooling runs through [pixi](https://pixi.sh); `tools/android-env.sh` is sourced on activation
and sets `ANDROID_HOME` to the project-local `.android-sdk/`.

```bash
pixi install                  # Java 17 and tools
pixi run sdk                  # Android SDK into .android-sdk/
pixi run test                 # ./gradlew testDebugUnitTest (unit + Robolectric)
pixi run ./gradlew lintDebug  # Android lint
pixi run build                # debug APK
pixi run screenshots-check    # compare demo screens with app/src/test/screenshots/
pixi run screenshots          # re-record them after an intended UI change
pixi run emulator             # Pixel 8, Android 16 AVD "hephaestus-pixel-8"
pixi run install              # install and open the debug build on a device/emulator
pixi run check-api            # run every GraphQL document against a live server (needs WANDB_API_KEY)
```

* Plain `./gradlew` outside pixi fails with "SDK location not found": use `pixi run ./gradlew ...`.
* The first Gradle run downloads Gradle, the SDK platform and Robolectric runtimes and can take
  15+ minutes; later runs take seconds.
* CI (`.github/workflows/ci.yml`) runs `./gradlew testDebugUnitTest lintDebug assembleDebug`. It
  walks the screenshot screens but does **not** compare images: run `pixi run screenshots-check`
  locally before pushing UI changes.

## Architecture rules

* `RunRepository` is the only data contract the UI sees. Any new or changed method must be
  implemented in **both** `GraphRepository` and `DemoRepository`, and the demo data must stay
  deterministic (tests and screenshots depend on it).
* New GraphQL operations go in `app/src/main/resources/graphql/` as separate documents, so
  `tools/check_api_contract.py` covers them. Follow the protocol used by the W&B Python SDK.
* Keep request counts low: panels load a whole section per run in one call, only when visible;
  history requests batch up to 24 specs. Heavy parsing runs on `Dispatchers.Default`.
* Refreshes mark cache entries stale and swap data in place; never clear the screen while reloading.
* Chart gestures: one finger scrolls the page or inspects (tap/horizontal drag), two fingers always
  belong to the chart; never use three-finger gestures. See "Chart gestures" in the architecture notes.
* Relative times read `ui/Format.kt`'s `clock`; tests pin it, so never call `Instant.now()` directly
  in UI formatting code.

## Security and privacy invariants (do not break)

* Read-only: the app never writes to W&B.
* The API key is sent (HTTP Basic) only to the configured API host; authenticated requests do not
  follow redirects; signed storage URLs are fetched without credentials.
* HTTPS only, no credentials in URLs, cleartext traffic disabled.
* Remembered credentials are AES-GCM encrypted with an Android Keystore key in a no-backup file;
  app data is excluded from backups and device transfer.
* The clipboard is read only after the user returned from the W&B key page, and a used key is
  cleared from it. Never log keys or tokens.
* No analytics, crash reporting, ads or third-party services. Update [PRIVACY.md](PRIVACY.md) if data
  handling ever changes.
* Never commit `keystore.properties`, `*.jks`, `local.properties`, `.android-sdk/` or `.pixi/`
  (all git-ignored).

## Code style

* Kotlin official style (`kotlin.code.style=official`). Match the surrounding code: compact
  Compose functions, `internal` for module-private UI helpers, KDoc on non-obvious classes/functions.
* Comment only what needs clarification (why, not what). No license headers in Kotlin files.
* User-facing text is plain English, short, and avoids jargon; the same tone applies to README and docs.

## Tests

Add focused tests for new behaviour in the existing files:

* `RepositoryTest`: MockWebServer tests for requests, parsing, auth and error handling.
* `FormatTest`: pure formatting/math helpers.
* `DemoFlowTest`: Robolectric UI flows through the demo.
* `ScreenshotTest`: Roborazzi images (API 34, `w360dp-h640dp-night-xxhdpi`, pinned clock).
  Record and verify on the same machine; rendering can differ slightly between machines.
* `LiveApiTest` is opt-in: `WANDB_API_KEY=... HEPHAESTUS_LIVE_PROJECT=entity/project`.

## Branding and README media

* The logo is defined once in `branding/make_logo.py`. Run `python3 branding/make_logo.py` to
  regenerate the launcher icons, `drawable/ic_hephaestus_logo.xml`, its dark variant in
  `drawable-night/`, and `branding/feature-graphic{,-dark}.png` (needs `rsvg-convert` or
  ImageMagick). Never hand-edit the generated drawables.
* Palette (Material 3): surface `#F8F9FC`, blue `#4285F4`, yellow `#FBBC04`, red `#EA4335`,
  green `#34A853`, ink `#1B2A4A`; dark tile `#1C2336`, border `#2D3752`, ink `#E8EDF7`.
* The README is theme-adaptive: every image uses `<picture>` with a dark source
  (`app/src/test/screenshots/`, `branding/*-dark.*`) and a light source
  (`branding/screenshots-light/`, `branding/*-light.*`). Keep both variants in sync and all phone
  media at 9:16.
* Regenerating media on the emulator (headless:
  `bash tools/start-emulator.sh -no-window -no-audio -gpu swiftshader_indirect -no-boot-anim`):
  * Switch theme with `adb shell cmd uimode night yes|no`; enable touch dots for tours with
    `adb shell settings put system show_touches 1` (reset to `0` afterwards).
  * Light screenshots: `adb exec-out screencap -p`, then crop `1080x1920+0+144`.
  * Tours: `screenrecord --size 540x1200`, crop to `540:960:0:72`, H.264 MP4; GIF at 8 fps,
    300×534, 128-colour palette. Keep each GIF around 1.3 MB or less: larger GIFs fail to load
    on GitHub.

## Releases

* The version comes from the newest `vX.Y.Z` tag (`git describe`); minor and patch must stay below
  100 (`versionCode = X*10000 + Y*100 + Z`).
* Pushing a tag runs `.github/workflows/release.yml`: it builds `hephaestus-X.Y.Z.apk`, checks the
  signing certificate SHA-256 (`CERT_SHA256`) and publishes a GitHub release. It needs the
  `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and
  `SIGNING_KEY_PASSWORD` secrets. Every release must be signed with the same key, or users cannot
  update in place.
* Dependabot groups `org.jetbrains.kotlin*` together: Kotlin and the Compose compiler plugin must
  move in lockstep.

## Git and collaboration

* Small, logical commits with imperative messages ("Add …", "Fix …"). Do not add AI tools as
  co-authors (no `Co-authored-by: Copilot` trailers).
* This repository is public: never mention or link private repositories, internal hosts or
  personal paths in code, commits, issues or PRs.
* Hephaestus is not affiliated with Weights & Biases or CoreWeave; keep the disclaimers in the
  README and About screen.

## Environment gotchas

* Behind a TLS-inspecting proxy, `tools/android-env.sh` points the JDK at the system trust store;
  for git use `GIT_SSL_CAINFO=/etc/ssl/certs/ca-certificates.crt`.
* If Gradle gets HTTP 503 or "File Transfer Blocked" on `.jar` downloads, the network blocks
  `dl.google.com`, `repo.maven.apache.org` or `plugins.gradle.org`.
* Two-finger chart gestures can be injected on the emulator through the emulator console
  (`event send` with `ABS_MT_*` events and a non-zero `ABS_MT_PRESSURE`).
