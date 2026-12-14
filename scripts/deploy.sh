#!/usr/bin/env bash
# Installs an Overwatch release on one or more TVs over adb without disturbing
# whoever is watching: it only reads the TV's state and installs, never wakes it,
# sends keys, starts activities or changes the Home app.
set -euo pipefail

readonly PACKAGE="com.garulf.overwatch"
readonly DEFAULT_PORT=5555

# shellcheck source=scripts/lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"

# shellcheck source=scripts/tvs.sh
source "$(dirname "${BASH_SOURCE[0]}")/tvs.sh"

usage() {
  cat >&2 <<'EOF'
usage: scripts/deploy.sh [--release <tag> | --preview | --local] [--force | --wait-for-home <seconds>] [--allow-updates] (--all | <tv>[:port]...)

  (default)        install the latest GitHub release
  --release <tag>  install that release, e.g. v0.19.0 or 0.19.0
  --preview        install the release-preview pre-release built from the open release PR
  --local          install app/build/outputs/apk/release from this checkout
  --all            read the TV list from the local Overwatch inventory
  --force          install even if Overwatch is on screen
  --wait-for-home <seconds>
                   install when asleep or when Overwatch is in front with no playback
                   (restarts the foreground launcher, incompatible with --force)
  --allow-updates  after a TV's install, let Overwatch install its own updates without asking
                   (grants the Install unknown apps app-op; works while the TV sleeps)
EOF
  exit 2
}

fetch_release() {
  local tag="$1" dir="$2"
  local args=(release download)
  if [[ "$tag" == release-preview ]]; then
    args+=("$tag")
  elif [[ -n "$tag" ]]; then
    args+=("v${tag#v}")
  fi
  gh "${args[@]}" --repo "$(gh_repo)" --dir "$dir" \
    --pattern 'overwatch-*.apk' --pattern 'overwatch-*.dm' --pattern SHA256SUMS ||
    fail "could not download ${tag:-the latest release}"
  (cd "$dir" && sha256sum --quiet -c SHA256SUMS) ||
    fail "checksum mismatch in the downloaded release"
  apk="$(echo "$dir"/overwatch-*.apk)"
  dm="$(echo "$dir"/overwatch-*.dm)"
  expected="$(basename "$apk" .apk)"
  expected="${expected#overwatch-}"
}

use_local_build() {
  local out="$repo_root/app/build/outputs/apk/release"
  apk="$out/app-release.apk"
  dm="$out/baselineProfiles/0/app-release.dm"
  [[ -f "$apk" && -f "$dm" ]] ||
    fail "no release build in $out; run ./gradlew :app:assembleRelease first"
}

with_port() {
  if [[ "$1" == *:* ]]; then echo "$1"; else echo "$1:$DEFAULT_PORT"; fi
}

tv_read() {
  adb -s "$1" shell "$2" 2>/dev/null || true
}

wakefulness() {
  tv_read "$1" "dumpsys power" | sed -n 's/.*mWakefulness=\([A-Za-z]*\).*/\1/p' | sed -n 1p
}

resumed_package() {
  tv_read "$1" "dumpsys activity activities" |
    sed -n 's/.*ResumedActivity[=:] *ActivityRecord{[^ ]* [^ ]* \([^/ ]*\)\/.*/\1/p' | sed -n 1p
}

installed_version() {
  tv_read "$1" "dumpsys package $PACKAGE" | sed -n 's/.*versionName=\([^ ]*\).*/\1/p' | sed -n 1p
}

is_playing() {
  tv_read "$1" "dumpsys media_session" | grep -Eq 'state=(PLAYING\(3\)|3[,)])'
}

connect() {
  local out
  out="$(adb connect "$1" 2>&1)" || true
  [[ "$out" == *"connected to"* && "$out" != *fail* && "$out" != *cannot* ]]
}

explain_install_failure() {
  case "$1" in
    *INSTALL_FAILED_UPDATE_INCOMPATIBLE*)
      echo "  The installed Overwatch is signed with a different key. Replacing it means uninstalling," >&2
      echo "  which wipes its data: export a backup in Overwatch first, then adb uninstall $PACKAGE." >&2
      ;;
    *INSTALL_FAILED_VERSION_DOWNGRADE*)
      echo "  This build is older than the one on the TV." >&2
      ;;
  esac
}

allow_updates_on() {
  adb -s "$1" shell "appops set --user 0 $PACKAGE REQUEST_INSTALL_PACKAGES allow" >/dev/null 2>&1 || {
    echo "deploy: $1: could not grant install access for updates" >&2
    return 1
  }
  echo "deploy: $1: updates can install without asking"
}

install_on() {
  local tv old wake top out media installed
  tv="$(with_port "$1")"
  if ! connect "$tv"; then
    echo "deploy: $tv: could not connect; is network debugging on?" >&2
    return 1
  fi

  wake="$(wakefulness "$tv")"
  top="$(resumed_package "$tv")"
  old="$(installed_version "$tv")"

  if ((wait_seconds)); then
    case "$wake" in
      Asleep) ;;
      Awake)
        if [[ "$top" != "$PACKAGE" ]]; then
          echo "$tv: waiting for Overwatch or sleep"
          return 75
        fi
        media="$(tv_read "$tv" "dumpsys media_session")"
        if [[ "${media,,}" != *"media session service"* && "$media" != *"PlaybackState"* ]] ||
          grep -Eq 'state=(PLAYING|BUFFERING|CONNECTING|[368][,)])' <<<"$media"; then
          echo "$tv: waiting for playback to stop or media state to become available"
          return 75
        fi
        ;;
      *) echo "$tv: waiting for a known power state"; return 75 ;;
    esac
  else
    if [[ "$force" != 1 ]] && [[ -z "$wake" || ("$wake" == Awake && -z "$top") ]]; then
      echo "deploy: $tv: could not read whether Overwatch is on screen; not installing (--force overrides)" >&2
      return 1
    fi
    if [[ "$wake" == Awake && "$top" == "$PACKAGE" && "$force" != 1 ]]; then
      echo "deploy: $tv: Overwatch is on screen, so installing would close it under someone; not installing (--force overrides)" >&2
      return 1
    fi
    if [[ -n "$top" && "$top" != "$PACKAGE" ]] && is_playing "$tv"; then
      echo "$tv: $top is playing; installing anyway, it is left alone"
    fi
  fi

  if ! out="$(adb -s "$tv" install-multiple -r "$apk" "$dm" 2>&1)"; then
    echo "deploy: $tv: install failed:" >&2
    local line
    while IFS= read -r line; do echo "  $line" >&2; done <<<"$out"
    explain_install_failure "$out"
    [[ "$out" != *INSTALL_FAILED_UPDATE_INCOMPATIBLE* ]] || return 65
    return 1
  fi
  installed="$(installed_version "$tv")"
  echo "$tv: Overwatch ${old:-not installed} -> ${installed:-unknown}"
  if [[ -n "$tag" && "$installed" != "$expected" ]]; then
    echo "$tv: could not verify installed version $expected" >&2
    return 1
  fi
  ((allow_updates == 0)) || allow_updates_on "$tv"
}

main() {
  local source=latest tag="" force=0 all=0 wait_seconds=0 allow_updates=0
  local tvs=()
  while (($#)); do
    case "$1" in
      --release)
        [[ $# -ge 2 && "$source" == latest ]] || usage
        source=release tag="$2"
        shift 2
        ;;
      --preview)
        [[ "$source" == latest ]] || usage
        source=release tag=release-preview
        shift
        ;;
      --local)
        [[ "$source" == latest ]] || usage
        source=local
        shift
        ;;
      --force) force=1; shift ;;
      --all) all=1; shift ;;
      --allow-updates) allow_updates=1; shift ;;
      --wait-for-home)
        [[ $# -ge 2 && "$2" =~ ^[1-9][0-9]{0,5}$ ]] || usage
        wait_seconds="$2"
        shift 2
        ;;
      -h | --help | -*) usage ;;
      *) tvs+=("$1"); shift ;;
    esac
  done
  ((force == 0 || wait_seconds == 0)) || usage
  if ((all)); then
    ((${#tvs[@]} == 0)) || usage
    load_tvs
  fi
  ((${#tvs[@]})) || usage

  apk="" dm="" expected=""
  if [[ "$source" == local ]]; then
    use_local_build
  else
    work="$(mktemp -d "${TMPDIR:-/tmp}/overwatch-deploy.XXXXXX")"
    trap 'rm -rf "$work"' EXIT
    fetch_release "$tag" "$work"
  fi

  local status=0 tv code remaining deadline=$((SECONDS + wait_seconds))
  local pending=()
  while :; do
    pending=()
    for tv in "${tvs[@]}"; do
      if install_on "$tv"; then continue; else code=$?; fi
      case "$code" in
        75) pending+=("$tv") ;;
        65) return 1 ;;
        *) status=1 ;;
      esac
    done
    ((${#pending[@]})) || break
    remaining=$((deadline - SECONDS))
    if ((remaining <= 0)); then
      echo "deploy: timed out waiting for ${pending[*]}" >&2
      return 1
    fi
    sleep "$((remaining < 30 ? remaining : 30))"
    tvs=("${pending[@]}")
  done
  return "$status"
}

main "$@"
