#!/usr/bin/env bash
set -euo pipefail

source "$(dirname -- "${BASH_SOURCE[0]}")/android-env.sh"

sdk_is_ready() {
    [[ -f "$ANDROID_HOME/platforms/android-37.2/android.jar" &&
       -x "$ANDROID_HOME/build-tools/36.0.0/aapt2" &&
       -x "$ANDROID_HOME/build-tools/36.0.0/d8" &&
       -x "$ANDROID_HOME/platform-tools/adb" ]]
}

if sdk_is_ready; then
    printf 'Android SDK ready in %s\n' "$ANDROID_HOME"
    exit 0
fi

if [[ "$(uname -s)" != Linux || "$(uname -m)" != x86_64 ]]; then
    printf '%s\n' 'The bootstrap supports Linux x86_64. Set ANDROID_HOME to an SDK installed for your system.' >&2
    exit 1
fi

sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$sdkmanager" ]]; then
    mkdir -p -- "$ANDROID_HOME/cmdline-tools"
    work_dir="$(mktemp -d -- "$ANDROID_HOME/.hephaestus-sdk.XXXXXXXX")"
    trap 'rm -rf -- "$work_dir"' EXIT
    archive="$work_dir/command-line-tools.zip"
    # Google Command-line Tools 19.0 works with the JDK 17 in this environment.
    curl --fail --silent --show-error --location --retry 2 \
        https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip \
        --output "$archive"
    printf '%s  %s\n' '7ec965280a073311c339e571cd5de778b9975026cfcbe79f2b1cdcb1e15317ee' "$archive" | sha256sum --check
    unzip -q "$archive" -d "$work_dir"
    mv --no-clobber --no-target-directory -- "$work_dir/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
    if [[ ! -x "$sdkmanager" ]]; then
        printf 'Incomplete installation in %s/cmdline-tools/latest. Fix the SDK path and retry.\n' "$ANDROID_HOME" >&2
        exit 1
    fi
fi

"$sdkmanager" --sdk_root="$ANDROID_HOME" --install \
    "platform-tools" "platforms;android-37.2" "build-tools;36.0.0"

if ! sdk_is_ready; then
    printf '%s\n' 'Setup incomplete. Answer the sdkmanager prompts (license acceptance) and retry.' >&2
    exit 1
fi
printf 'Android SDK ready in %s\n' "$ANDROID_HOME"
