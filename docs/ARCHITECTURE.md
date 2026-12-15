# Hephaestus technical notes

## Goal

Check and compare training runs from a phone with the same mental model as the W&B web
workspace. Everything is read-only and goes directly from the phone to the user's W&B server:
there is no Hephaestus backend.

## Coverage compared to the W&B web app

| W&B area | In Hephaestus 1.0 | Possible extension |
| --- | --- | --- |
| Accounts, teams, projects | Native: **Sign in with W&B** (browser + copied API key) or a manual key, default entity and teams, any entity by name, paged projects with metadata, favorite and recent projects, W&B links (paste, share or tap, `wandb.ai` included). | Several accounts. |
| Runs table | Native: server-side regex search, state/user/tag/group filters, sort by creation, name, heartbeat or summary metric, visibility and colors. | Arbitrary filter builder (config values), grouping with mean/min/max bands. |
| Workspace line plots | Native: sections by key prefix, pinned panels per project, regex panel search, overlay of up to 20 runs, EMA smoothing, log scale, x axis by step, relative time, wall time or metric, drag inspection, two-finger zoom per axis on every chart, live refresh. | Saved workspace views synced with W&B, custom panel expressions, per-panel settings saved on the server. |
| Media | Native: videos, images, image lists, GIFs and W&B Tables with a step slider; other types open in the browser. | Audio, 3D objects, HTML panels rendered in-app. |
| System metrics | Native: `system.*` event stream vs relative time. | — |
| Run overview, config, summary | Native, flattened and searchable; command and git commit link. | Editing notes and tags. |
| Logs | Native: tail of the console (`logLines`), growing on demand, regex filter; falls back to `output.log`. | Streaming. |
| Files | Native: folders, previews (text, JSON, images, video, tables), downloads through Android's download manager. | — |
| Artifacts | Native list of artifacts logged and used by a run. | Lineage graph, registry, downloads. |
| Reports, sweeps, Weave, automations, admin | Web: the menu and the **Web** buttons open the W&B page in a Custom Tab. | Report reader; sweep overview; push notifications through a webhook receiver. |

## Architecture

* `RunRepository` is the only contract the UI sees. `GraphRepository` implements it over HTTPS and
  GraphQL; `DemoRepository` implements it with deterministic synthetic data for offline use and UI
  tests.
* GraphQL documents live in `app/src/main/resources/graphql/` and are also executed by
  `tools/check_api_contract.py`, so a server-side schema change is caught without a phone.
* `HephaestusViewModel` owns the session and a back stack of destinations. `ProjectSession` owns
  everything about one open project: the run query and pages, visible runs and their colors, and
  caches of keys, history, system metrics, media and details. A refresh marks cached entries stale
  and swaps in new data without clearing the screen.
* Compose screens are views over that state. Panels request their whole section in one call per
  run, so a section with 15 metrics for 5 runs costs 5 requests, and only once it scrolls into view.

## Chart gestures

Charts live inside scrolling lists, so gestures are split by finger count: one finger is the
page's (vertical scroll) or the chart's inspector (tap or horizontal drag); two fingers always
belong to the chart. The pinch direction picks the axis: the change of the fingers' horizontal
spread zooms x, the vertical spread zooms y, a diagonal pinch both, anchored under the fingers;
moving both fingers pans. Ranges are clamped to the data (`zoomAxis`), and a double tap or
**Reset zoom** returns to the full range. Three-finger gestures are avoided because many phones
reserve them for screenshots.

Sideways swipes follow the same rule: on a plot a one-finger horizontal drag reads values, so it
never turns a page. Anywhere else (a panel's title or legend, a page bar, a list) it turns the
page of a paged section or, at the last page or outside sections, the tab: the innermost pager
takes the swipe and passes it outwards at its edge. Pulling a list down refreshes it. Changing tab
clears focus, which closes the keyboard and lets the old page be disposed. On the emulator, two-finger gestures can be injected through the
emulator console (`event send` with `ABS_MT_*` events and a non-zero `ABS_MT_PRESSURE`).

## W&B API surface

The queries follow the GraphQL protocol used by the W&B Python SDK. W&B documents the Python
Public API rather than GraphQL, so a server release may require adapter updates, especially for
self-hosted installations; run the contract check against your server after upgrades.

| Operation | Purpose and notes |
| --- | --- |
| `Viewer` | Username, default entity and teams. |
| `Projects`, `Project` | `models(entityName)` paged by 50 with description, run count, last activity and access. |
| `Runs` | `project.runs(filters, order)` paged by 50. `filters` is the MongoDB-style JSON the web app uses (`display_name` `$regex`, `state` `$in`, `username`, `tags` `$in`, `group`, combined with `$and`). `summaryMetrics(keys:)` returns only `_runtime` and the sort metric to keep pages small. |
| `Run`, `RunDetail` | One run; the detail adds config, full summary, `historyKeys`, host, git and `runInfo`. Config values are unwrapped from `{value, desc}` and nested objects are flattened to dotted keys. |
| `RunKeys` | `historyKeys` only: numeric keys become line plots, keys whose type is a media type (`video-file`, `image-file`, `images/separated`, `table-file`, …) become media panels, and `system/*` keys are left to the system stream. |
| `History` | `sampledHistory(specs)` with one spec per metric (`keys: [_step, x, metric]`, `samples` from settings), up to 24 specs per request. Rows without a finite numeric value are dropped; duplicates on the x axis keep the last value. |
| `SystemMetrics` | `events(samples)`, the system metrics stream, plotted against `_runtime`. |
| `RunFiles`, `FileUrls` | Paged file metadata; short-lived signed `directUrl`s requested only when a file is opened (cached for 40 minutes). |
| `Logs` | `logLines(last: N)`; the server returns windows whose cursors are relative, so the app grows N instead of paging. |
| `Artifacts` | `outputArtifacts` and `inputArtifacts` of a run. |

### Reading comparisons

The x value of every sample is the chosen axis key in that row. With **Step**, two runs logging
at different steps keep their own abscissas; the legend shows the closest sample of each run.
`_step` counts logging calls, so runs logging at a different rate, or with different batch
sizes, are not aligned on it: log a counter such as samples seen and pick it as a **metric x
axis** to compare data efficiency, or use **Wall time** to compare throughput. `sampledHistory` returns a representative subset; increase
**Points per line** in the workspace settings to see short spikes.

## Signing in

W&B offers no OAuth or "Sign in with W&B" for third-party applications; its SSO and identity
federation authenticate users *to* W&B. Every external client, the official SDK included, uses an
API key. **Sign in with W&B** therefore opens `<web base>/authorize` in a Custom Tab, where the
browser's existing W&B session (password, Google, GitHub or SSO) is reused and the user copies a
key. Only after returning from that page does the app read the clipboard, recognise a key with the
SDK's format rules (`extractApiKey`), and offer a one-tap sign-in; the key is then removed from the
clipboard. Credentials other than the API key never pass through the app.

## Security and privacy

* The API key authenticates GraphQL requests with HTTP Basic auth, only towards the configured
  API host. Redirects are not followed for authenticated requests. File downloads add the
  credential only when the file URL is on the API host; signed storage URLs are fetched without it.
* URLs must be HTTPS without embedded credentials. Cleartext traffic is disabled.
* With **Remember on this device**, the API key and URLs are encrypted with AES-GCM using a key held
  by the Android Keystore, in a no-backup file. Backups and device transfers exclude all app data.
* No analytics, crash reporting, ads or third-party services. See [PRIVACY.md](../PRIVACY.md).

## Tests

* `RepositoryTest`: MockWebServer tests of authentication, cursors, filters, batching, parsing of
  history, media and system events, config flattening, error mapping, redirect safety, credential
  scoping of downloads and link parsing.
* `FormatTest`: smoothing, ticks, number/time formatting, chart lookup, panel search, commit links.
* `DemoFlowTest`: Robolectric UI flows through the demo (workspace, filters, compare, run page,
  logs, file folders) and the clipboard step of browser sign-in.
* `LiveApiTest` (opt-in): every repository call against a real project, enabled with
  `WANDB_API_KEY=... HEPHAESTUS_LIVE_PROJECT=entity/project ./gradlew testDebugUnitTest --tests '*LiveApiTest'`.
* `ScreenshotTest`: renders the demo screens at 1080×1920 with a pinned clock and compares them
  with `app/src/test/screenshots/` through Roborazzi (`pixi run screenshots-check`, run locally);
  re-record them with `pixi run screenshots`.
* `tools/check_api_contract.py`: live check of every GraphQL document.
