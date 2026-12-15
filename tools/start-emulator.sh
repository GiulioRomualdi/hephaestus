#!/usr/bin/env bash
# Start an Android 16 emulator (Pixel 8, Google Play image) for trying Hephaestus on Linux x86_64.
# Extra arguments are passed to the emulator, for example `-no-snapshot` or `-wipe-data`.
set -euo pipefail

source "$(dirname -- "${BASH_SOURCE[0]}")/android-env.sh"

image="system-images;android-36;google_apis_playstore;x86_64"
avd="hephaestus-pixel-8"
tools="$ANDROID_HOME/cmdline-tools/latest/bin"
emulator="$ANDROID_HOME/emulator/emulator"
# Keep the virtual device next to the project's SDK instead of in ~/.android.
export ANDROID_AVD_HOME="$ANDROID_HOME/avd"
mkdir -p -- "$ANDROID_AVD_HOME"

if [[ ! -x "$emulator" || ! -f "$ANDROID_HOME/system-images/android-36/google_apis_playstore/x86_64/system.img" ]]; then
    "$tools/sdkmanager" --sdk_root="$ANDROID_HOME" --install emulator "$image"
fi

if [[ ! -r /dev/kvm || ! -w /dev/kvm ]]; then
    printf '%s\n' 'Warning: /dev/kvm is not accessible, so the emulator will be very slow.' \
        'Enable virtualization in the BIOS and add yourself to the kvm group.' >&2
fi

if ! "$emulator" -list-avds | grep -qx "$avd"; then
    echo no | "$tools/avdmanager" create avd --name "$avd" --package "$image" --device pixel_8
fi

printf 'Starting %s. When it has booted, run `pixi run install`.\n' "$avd"
exec "$emulator" -avd "$avd" -netdelay none -netspeed full "$@"
