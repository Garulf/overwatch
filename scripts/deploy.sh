#!/usr/bin/env bash
# Installs an Overwatch release on one or more TVs over adb without disturbing
# whoever is watching: it only reads the TV's state and installs, never wakes it,
# sends keys, starts activities or changes the Home app.
set -euo pipefail

readonly PACKAGE="com.garulf.overwatch"
readonly DEFAULT_PORT=5555

repo_root="${OVERWATCH_ROOT:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"

usage() {
  cat >&2 <<'EOF'
usage: scripts/deploy.sh [--release <tag> | --local] [--force] <tv>[:port]...

  (default)        install the latest GitHub release
  --release <tag>  install that release, e.g. v0.19.0 or 0.19.0
  --local          install app/build/outputs/apk/release from this checkout
  --force          install even if Overwatch is on screen
EOF
  exit 2
}

fail() {
  echo "deploy: $*" >&2
  exit 1
}

gh_repo() {
  if [[ -n "${OVERWATCH_GH_REPO:-}" ]]; then
    echo "$OVERWATCH_GH_REPO"
    return
  fi
  local url
  url="$(git -C "$repo_root" remote get-url origin 2>/dev/null)" ||
    fail "no origin remote in $repo_root; set OVERWATCH_GH_REPO=owner/name"
  url="${url%.git}"
  echo "${url#*github.com[:/]}"
}

fetch_release() {
  local tag="$1" dir="$2"
  local args=(release download)
  [[ -z "$tag" ]] || args+=("v${tag#v}")
  gh "${args[@]}" --repo "$(gh_repo)" --dir "$dir" \
    --pattern 'overwatch-*.apk' --pattern 'overwatch-*.dm' --pattern SHA256SUMS ||
    fail "could not download ${tag:-the latest release}"
  (cd "$dir" && sha256sum --quiet -c SHA256SUMS) ||
    fail "checksum mismatch in the downloaded release"
  apk="$(echo "$dir"/overwatch-*.apk)"
  dm="$(echo "$dir"/overwatch-*.dm)"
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

install_on() {
  local tv old wake top out
  tv="$(with_port "$1")"
  if ! connect "$tv"; then
    echo "deploy: $tv: could not connect; is network debugging on?" >&2
    return 1
  fi

  wake="$(wakefulness "$tv")"
  top="$(resumed_package "$tv")"
  old="$(installed_version "$tv")"

  if [[ "$wake" == Awake && "$top" == "$PACKAGE" && "$force" != 1 ]]; then
    echo "deploy: $tv: Overwatch is on screen, so installing would close it under someone; not installing (--force overrides)" >&2
    return 1
  fi
  if [[ -n "$top" && "$top" != "$PACKAGE" ]] && is_playing "$tv"; then
    echo "$tv: $top is playing; installing anyway, it is left alone"
  fi

  if ! out="$(adb -s "$tv" install-multiple -r "$apk" "$dm" 2>&1)"; then
    echo "deploy: $tv: install failed:" >&2
    local line
    while IFS= read -r line; do echo "  $line" >&2; done <<<"$out"
    explain_install_failure "$out"
    return 1
  fi
  echo "$tv: Overwatch ${old:-not installed} -> $(installed_version "$tv")"
}

main() {
  local source=latest tag="" force=0
  local tvs=()
  while (($#)); do
    case "$1" in
      --release)
        [[ $# -ge 2 && "$source" == latest ]] || usage
        source=release tag="$2"
        shift 2
        ;;
      --local)
        [[ "$source" == latest ]] || usage
        source=local
        shift
        ;;
      --force) force=1; shift ;;
      -h | --help | -*) usage ;;
      *) tvs+=("$1"); shift ;;
    esac
  done
  ((${#tvs[@]})) || usage

  apk="" dm=""
  if [[ "$source" == local ]]; then
    use_local_build
  else
    work="$(mktemp -d "${TMPDIR:-/tmp}/overwatch-deploy.XXXXXX")"
    trap 'rm -rf "$work"' EXIT
    fetch_release "$tag" "$work"
  fi

  local status=0 tv
  for tv in "${tvs[@]}"; do
    install_on "$tv" || status=1
  done
  return "$status"
}

main "$@"
