<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="branding/feature-graphic-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="branding/feature-graphic.png">
  <img src="branding/feature-graphic.png" width="680" alt="Hephaestus: your ML training runs, anywhere">
</picture>

<h3>Check on your training runs from your phone.</h3>

<p>
  <a href="https://github.com/GiulioRomualdi/hephaestus/releases/latest"><img src="https://img.shields.io/github/v/release/GiulioRomualdi/hephaestus?label=download&style=for-the-badge&color=3DDC84" alt="Download the latest release"></a>
</p>
<p>
  <a href="https://github.com/GiulioRomualdi/hephaestus/actions/workflows/ci.yml"><img src="https://github.com/GiulioRomualdi/hephaestus/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue" alt="MIT License"></a>
</p>

<a href="#get-the-app">Get the app</a> ·
<a href="#try-it-in-one-minute">Try it</a> ·
<a href="#what-you-can-do">Features</a> ·
<a href="#privacy">Privacy</a> ·
<a href="#contributing">Contributing</a>

</div>

<br>

You started a training job, left your desk, and now you wonder: is the loss still going down? Did
that run crash? **Hephaestus** is an Android app for [Weights & Biases](https://wandb.ai) that answers
those questions in a few taps. It shows your W&B workspace the way you know it, made for a small
screen.

<table align="center">
  <tr>
    <td align="center" valign="top">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="branding/demo-dark.gif">
        <source media="(prefers-color-scheme: light)" srcset="branding/demo-light.gif">
        <img src="branding/demo-light.gif" width="245" alt="A tour of Hephaestus">
      </picture><br>
      <sub>Interactive tour (<a href="branding/demo-light.mp4">light</a> · <a href="branding/demo-dark.mp4">dark</a> MP4)</sub>
    </td>
    <td align="center" valign="top">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/3-workspace.png">
        <source media="(prefers-color-scheme: light)" srcset="branding/screenshots-light/3-workspace.png">
        <img src="branding/screenshots-light/3-workspace.png" width="245" alt="Workspace with charts">
      </picture><br>
      <sub>Your metrics as charts</sub>
    </td>
    <td align="center" valign="top">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/4-runs.png">
        <source media="(prefers-color-scheme: light)" srcset="branding/screenshots-light/4-runs.png">
        <img src="branding/screenshots-light/4-runs.png" width="245" alt="Runs list">
      </picture><br>
      <sub>All your runs at a glance</sub>
    </td>
  </tr>
</table>

## Get the app

Download the APK from the [latest release](https://github.com/GiulioRomualdi/hephaestus/releases/latest)
on your phone and open it. It works on Android 8.0 and later.

> [!TIP]
> New versions install over the old one. To get updates automatically, add this repository to
> [Obtainium](https://github.com/ImranR98/Obtainium).

## Try it in one minute

No account needed:

1. Tap <kbd>Explore the demo</kbd> and open **image-classifier**.
2. Drag your finger across a chart to read the values. Pinch to zoom, double-tap to reset.
3. Swipe to <kbd>Runs</kbd> to see which runs are running, finished or crashed.
4. Tap a run to read its overview, its logs and its files.

When you are ready for your own projects, open the menu and choose <kbd>Leave demo</kbd>, then
<kbd>Sign in with W&B</kbd>. Your browser opens the page with your W&B API key: copy it and come
back. Hephaestus picks the key up for you, signs you in and clears it from the clipboard.

## What you can do

<table>
  <tr>
    <td width="50%" valign="top">
      <h4>📈 Follow your metrics</h4>
      Every metric you log becomes a chart, grouped by name just like in W&B. Overlay several
      runs, smooth noisy curves, use a log scale, pin the charts you care about.
    </td>
    <td width="50%" valign="top">
      <h4>🔍 Read the details</h4>
      Touch a chart to see exact values, pinch to zoom into the part that matters, open any
      chart full screen.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h4>🗂️ Keep busy sections tidy</h4>
      Show one, two, three or more charts at a time and swipe through the rest.
    </td>
    <td valign="top">
      <h4>🏃 Find runs fast</h4>
      Search by name, filter by state, tag or group, sort by any metric, and compare the
      settings of several runs side by side.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h4>📜 Look inside a run</h4>
      Notes, tags, the exact command it ran, console logs, files with previews, and artifacts.
    </td>
    <td valign="top">
      <h4>🎬 Watch media</h4>
      Videos, images and tables logged during training, with a slider to move through the steps.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h4>🔄 Stay up to date</h4>
      Pull down to refresh, or let running runs refresh by themselves.
    </td>
    <td valign="top">
      <h4>⭐ Jump straight in</h4>
      Star your favorite projects, reopen recent ones, or paste any W&B link.
    </td>
  </tr>
</table>

<details>
<summary><b>More screenshots</b></summary>
<br>
<table align="center">
  <tr>
    <td align="center" valign="top">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/2-projects.png">
        <source media="(prefers-color-scheme: light)" srcset="branding/screenshots-light/2-projects.png">
        <img src="branding/screenshots-light/2-projects.png" width="180" alt="Projects">
      </picture><br>
      <sub>Projects &amp; favorites</sub>
    </td>
    <td align="center" valign="top">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/5-compare.png">
        <source media="(prefers-color-scheme: light)" srcset="branding/screenshots-light/5-compare.png">
        <img src="branding/screenshots-light/5-compare.png" width="180" alt="Compare runs">
      </picture><br>
      <sub>Compare configs</sub>
    </td>
    <td align="center" valign="top">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/6-run-overview.png">
        <source media="(prefers-color-scheme: light)" srcset="branding/screenshots-light/6-run-overview.png">
        <img src="branding/screenshots-light/6-run-overview.png" width="180" alt="Run overview">
      </picture><br>
      <sub>Run overview</sub>
    </td>
    <td align="center" valign="top">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/7-run-logs.png">
        <source media="(prefers-color-scheme: light)" srcset="branding/screenshots-light/7-run-logs.png">
        <img src="branding/screenshots-light/7-run-logs.png" width="180" alt="Run logs">
      </picture><br>
      <sub>Console logs</sub>
    </td>
  </tr>
</table>
</details>

## Your own W&B server

Hephaestus works with the W&B cloud out of the box. If your team runs W&B on its own servers, tap
<kbd>Advanced</kbd> on the sign-in screen and enter the two addresses your administrator gives
you: one for the API and one for the web app.

## Privacy

> [!NOTE]
> Hephaestus talks only to your W&B server. No ads, no analytics, no tracking. If you ask it to
> remember you, your key is stored encrypted on the phone, and signing out deletes it.
> Read the full [privacy policy](PRIVACY.md).

## Contributing

Contributions are welcome. The app is written in Kotlin with Jetpack Compose, and the development
setup runs on Linux:

```bash
pixi install       # tools: Java 17 and friends (https://pixi.sh)
pixi run sdk       # Android SDK
pixi run test      # run the tests
pixi run install   # build and install on a connected phone or emulator
```

<details>
<summary><b>More for developers</b></summary>
<br>

| Command | What it does |
| --- | --- |
| `pixi run build` | Build a debug APK into `app/build/outputs/apk/debug/` |
| `pixi run emulator` | Start an Android emulator (about 2 GB to download the first time) |
| `pixi run screenshots-check` | Check that the demo screens still match `app/src/test/screenshots/` |
| `pixi run screenshots` | Update those screenshots after a deliberate UI change |
| `pixi run check-api` | Check the app's queries against a live W&B server |

**Without pixi.** Use Conda (`conda env create -f environment.yml`), or your own Java 17 and
Android SDK with `ANDROID_HOME` set.

**Corporate networks.** If Gradle fails with HTTP 503 or "File Transfer Blocked" while
downloading `.jar` files, your network blocks Java downloads. Ask your administrator to allow
`dl.google.com`, `repo.maven.apache.org` and `plugins.gradle.org`, or run the first build on
another network.

**Releases.** The version comes from git tags. Pushing a tag such as `v1.4.2` builds a signed APK
and publishes it as a GitHub release:

```bash
git tag v1.4.2 && git push origin v1.4.2
```

**Where things are.** The app code lives in `app/src/main/java/`, the W&B queries in
`app/src/main/resources/graphql/`, and the tests in `app/src/test/`. The
[technical notes](docs/ARCHITECTURE.md) explain how the app talks to W&B and why it is built the
way it is.

</details>

## About the name

Hephaestus is the Greek god of the forge. W&B is now part of
[CoreWeave Forge](https://www.coreweave.com/companies/weights-and-biases), and Hephaestus brings what
comes out of that forge to your pocket.

<br>

<div align="center">
<sub>Released under the <a href="LICENSE">MIT License</a> by Giulio Romualdi · Third-party libraries in <a href="NOTICE">NOTICE</a></sub>
<br>
<sub>Hephaestus is an independent project, not affiliated with or endorsed by Weights & Biases, Inc. or CoreWeave, Inc.
"Weights & Biases", "W&B", "wandb" and "CoreWeave Forge" are trademarks of their respective owners.</sub>
</div>
