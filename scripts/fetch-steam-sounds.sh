#!/usr/bin/env bash
# Fetches Steam's Big Picture UI sounds from Valve's update CDN into
# app/src/main/assets/sfx/ as mono OGG. The files are Valve's and stay out of git.
set -euo pipefail

readonly CDN="https://client-update.steamstatic.com"
readonly PINNED_FILE="steamui_websrc_sounds_all.zip.74727ca40ef88c5012bb631488fd285418dce825"
readonly PINNED_SHA256="c823bd39d234e7d9a5fdb5ec6605eae3f175e52bb847725e8826ff526a61641c"
readonly PACKAGE="steamui_websrc_sounds_all"
readonly MANIFEST_URL="${MANIFEST_URL:-https://raw.githubusercontent.com/SteamDatabase/SteamTracking/master/ClientManifest/steam_client_steamrt64}"

readonly SOUNDS=(
  deck_ui_misc_10
  deck_ui_bumper_end_02
  deck_ui_default_activation
  deck_ui_launch_game
  deck_ui_into_game_detail
  deck_ui_out_of_game_detail
  deck_ui_side_menu_fly_in
  deck_ui_side_menu_fly_out
  deck_ui_tab_transition_01
  deck_ui_show_modal
  deck_ui_hide_modal
  deck_ui_switch_toggle_on
  deck_ui_switch_toggle_off
  deck_ui_toast
)

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
out_dir="${SOUNDS_OUT_DIR:-$repo_root/app/src/main/assets/sfx}"
package_url="${SOUNDS_URL:-$CDN/$PINNED_FILE}"
package_sha256="${SOUNDS_SHA256:-$PINNED_SHA256}"

die() {
  echo "fetch-steam-sounds: $*" >&2
  exit 1
}

require() {
  command -v "$1" >/dev/null || die "$1 is required"
}

manifest_value() {
  local manifest="$1" key="$2"
  awk -v pkg="\"$PACKAGE\"" -v key="\"$key\"" '
    $1 == pkg { inside = 1; next }
    inside && $1 == "}" { exit }
    inside && $1 == key { gsub(/"/, "", $2); print $2; exit }
  ' "$manifest"
}

download_from_manifest() {
  local archive="$1" manifest="$work/manifest.vdf" file
  echo "Pinned package is gone, reading the current one from SteamTracking" >&2
  curl -fsSL -o "$manifest" "$MANIFEST_URL" || die "could not read $MANIFEST_URL"
  file="$(manifest_value "$manifest" file)"
  package_sha256="$(manifest_value "$manifest" sha2)"
  [[ -n "$file" && -n "$package_sha256" ]] || die "$PACKAGE not found in the manifest"
  curl -fsSL -o "$archive" "$CDN/$file" || die "could not download $CDN/$file"
}

verify_sha256() {
  local archive="$1" actual
  actual="$(sha256sum "$archive" | cut -d' ' -f1)"
  [[ "$actual" == "$package_sha256" ]] ||
    die "sha256 mismatch: expected $package_sha256, got $actual"
}

convert() {
  local wav="$1" ogg="$2"
  ffmpeg -nostdin -hide_banner -loglevel error -y -i "$wav" \
    -ac 1 -ar 44100 -c:a libvorbis -q:a 4 "$ogg"
}

main() {
  require curl
  require sha256sum
  require unzip
  require ffmpeg

  work="$(mktemp -d "${TMPDIR:-/var/tmp}/steam-sounds.XXXXXX")"
  trap 'rm -rf "$work"' EXIT
  local archive="$work/package.zip"
  mkdir "$work/wav" "$work/ogg"

  if ! curl -fsSL -o "$archive" "$package_url"; then
    [[ -z "${SOUNDS_URL:-}" ]] || die "could not download $package_url"
    download_from_manifest "$archive"
  fi
  verify_sha256 "$archive"

  local name
  for name in "${SOUNDS[@]}"; do
    unzip -qq -j -o "$archive" "steamui/sounds/$name.wav" -d "$work/wav" ||
      die "steamui/sounds/$name.wav is missing from the package"
    convert "$work/wav/$name.wav" "$work/ogg/$name.ogg"
  done

  mkdir -p "$out_dir"
  cp "$work"/ogg/*.ogg "$out_dir/"
  echo "Wrote ${#SOUNDS[@]} sounds to $out_dir"
}

main "$@"
