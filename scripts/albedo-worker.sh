#!/usr/bin/env bash
# Runs over SSH. During a build stdout carries only the artifact archive.
set -euo pipefail
umask 077

busy() {
  echo "Albedo unavailable: $*" >&2
  exit 75
}

check_idle() {
  local mode queue server
  mode="$(game-mode status)" || busy "cannot check Game Mode"
  case "$mode" in
    off) ;;
    on) busy "Game Mode is on" ;;
    *) busy "unknown Game Mode status" ;;
  esac
  case "$(systemctl show --property=ActiveState --value comfyui.service)" in
    inactive) ;;
    active)
      queue="$(curl -fsS --max-time 5 http://127.0.0.1:8188/prompt | jq -er '.exec_info.queue_remaining | numbers')" ||
        busy "cannot read the ComfyUI queue"
      [[ "$queue" == 0 ]] || busy "ComfyUI has running or queued jobs"
      ;;
    *) busy "cannot verify ComfyUI state" ;;
  esac
  case "$(systemctl show --property=ActiveState --value moonshine@stream.service)" in
    inactive) ;;
    active)
      server="$(curl -fsS --max-time 5 http://127.0.0.1:47989/serverinfo)" ||
        busy "cannot read Moonshine session state"
      [[ "$server" == *'<state>MOONSHINE_SERVER_FREE</state>'* && "$server" == *'<currentgame>0</currentgame>'* ]] ||
        busy "Moonshine has a session or did not report free"
      ;;
    *) busy "cannot verify Moonshine state" ;;
  esac
}

root="$HOME/overwatch-build"
[[ -d "$root" ]] || busy "missing build directory"
exec 9>"$root/.overwatch-release.lock"
flock -n 9 || busy "another release build holds the lock"
check_idle
export ANDROID_HOME="${ANDROID_HOME:-$root/android-sdk}"
[[ -d "$ANDROID_HOME/build-tools" ]] || busy "missing Android SDK"
if [[ -z "${JAVA_HOME:-}" ]]; then
  for java in /nix/store/*-openjdk-21.*/bin/java; do
    if [[ -x "$java" ]]; then export JAVA_HOME="${java%/bin/java}"; break; fi
  done
fi
[[ -x "${JAVA_HOME:-}/bin/java" ]] || busy "missing JDK 21"
export PATH="$JAVA_HOME/bin:$PATH"
if [[ "$1" == check ]]; then
  echo "Albedo ready"
  exit 0
fi
[[ "$1" == build && "$2" =~ ^release\.[a-zA-Z0-9]{10}$ ]] || exit 2
cd "$root/$2"
./gradlew --offline --max-workers=6 :app:assembleRelease >&2
cd app/build/outputs/apk/release
cp baselineProfiles/0/app-release.dm .
sha256sum app-release.apk app-release.dm >SHA256SUMS
tar -cf - app-release.apk app-release.dm SHA256SUMS
