#!/usr/bin/env bash
# Source this file in a Bash shell. Pixi sources it when activating the environment.
hephaestus_project_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$hephaestus_project_root/.android-sdk}}"
case "$PATH" in
    "$ANDROID_HOME/platform-tools"|"$ANDROID_HOME/platform-tools:"*) ;;
    *) export PATH="$ANDROID_HOME/platform-tools:$PATH" ;;
esac
# Behind TLS-inspecting proxies the proxy CA is in the system trust store, not in the bundled JDK's.
if [[ -z "${JAVA_TOOL_OPTIONS:-}" && -f /etc/ssl/certs/java/cacerts ]]; then
    export JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts -Djavax.net.ssl.trustStorePassword=changeit"
fi
unset hephaestus_project_root
