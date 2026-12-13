#!/usr/bin/env bash
# Cuts a GitHub release: bumps the version, builds the signed release APK and its
# baseline profile (.dm), pushes main and the tag, and uploads both with checksums.
# Safe to rerun after a failure: finished steps are detected and skipped.
set -euo pipefail

readonly GRADLE_FILE="app/build.gradle.kts"
readonly SOUNDS_DIR="app/src/main/assets/sfx"
readonly APK_OUT="app/build/outputs/apk/release/app-release.apk"
readonly DM_OUT="app/build/outputs/apk/release/baselineProfiles/0/app-release.dm"
# SHA-256 of the debug key that signed every build on the TVs. A build signed by
# any other key cannot update them without an uninstall that wipes their data.
readonly SIGNER_SHA256="${SIGNER_SHA256:-f23f6ac7284493f6ec58d709b98c2313327f37e8a73a6a9fa7ebf27c6b03cd2c}"

# shellcheck source=scripts/lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"

scripts="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

usage() {
  cat >&2 <<'EOF'
usage: scripts/release.sh <version> [--albedo] [--dry-run]

  <version>  the new version, e.g. 0.19.0 (a leading v is fine)
  --albedo   build on idle Albedo, then sign and verify on this machine
  --dry-run  run the checks and the build, then stop before committing,
             tagging, pushing or uploading
EOF
  exit 2
}

current_version() {
  sed -n 's/^ *versionName = "\([^"]*\)"$/\1/p' "$GRADLE_FILE"
}

current_version_code() {
  sed -n 's/^ *versionCode = \([0-9]*\)$/\1/p' "$GRADLE_FILE"
}

is_newer() {
  [[ "$1" != "$2" && "$(printf '%s\n%s\n' "$1" "$2" | sort -V | tail -n1)" == "$1" ]]
}

release_already_committed() {
  [[ "$(current_version)" == "$1" ]] &&
    git log -F --grep="chore(release): $1" --format=%s | grep -xF "chore(release): $1" >/dev/null
}

origin_tag_commit() {
  git ls-remote origin "refs/tags/v$1^{}" | cut -f1
}

# The debug keystore Gradle signs with: ANDROID_USER_HOME, then XDG_CONFIG_HOME/.android, then ~/.android.
keystore_path() {
  local xdg="${XDG_CONFIG_HOME:-$HOME/.config}/.android/debug.keystore"
  if [[ -n "${KEYSTORE:-}" ]]; then
    echo "$KEYSTORE"
  elif [[ -n "${ANDROID_USER_HOME:-}" ]]; then
    echo "$ANDROID_USER_HOME/debug.keystore"
  elif [[ -f "$xdg" ]]; then
    echo "$xdg"
  else
    echo "$HOME/.android/debug.keystore"
  fi
}

check_ready() {
  local version="$1" resuming="$2" tagged
  gh auth status >/dev/null 2>&1 || fail "gh is not signed in; run gh auth login"
  [[ -f "$(keystore_path)" ]] || fail "signing keystore $(keystore_path) is missing; restore it from backup"
  [[ "$(git branch --show-current)" == main ]] || fail "releases are cut from main"
  [[ -z "$(git status --porcelain)" ]] || fail "the working tree must be clean"

  git fetch -q origin
  if git rev-parse -q --verify origin/main >/dev/null; then
    git merge-base --is-ancestor origin/main HEAD || fail "main is behind origin/main; pull first"
  fi

  tagged="$(origin_tag_commit "$version")"
  if [[ -n "$tagged" ]] && [[ "$resuming" == 0 || "$tagged" != "$(git rev-parse HEAD)" ]]; then
    fail "v$version is already on origin"
  fi

  if [[ "$resuming" == 0 ]]; then
    is_newer "$version" "$(current_version)" ||
      fail "$version is not newer than the current $(current_version)"
  fi
}

bump_version() {
  local version="$1" code
  code="$(($(current_version_code) + 1))"
  sed -i -e "s/^\( *versionName = \)\"[^\"]*\"$/\1\"$version\"/" \
    -e "s/^\( *versionCode = \)[0-9]*$/\1$code/" "$GRADLE_FILE"
  [[ "$(current_version)" == "$version" && "$(current_version_code)" == "$code" ]] ||
    fail "could not set the version in $GRADLE_FILE"
  git add "$GRADLE_FILE"
  git commit -q -m "chore(release): $version"
}

ensure_sounds() {
  local sounds sound
  sounds="$(sed -n 's/^ *\(deck_ui_[a-z0-9_]*\)$/\1/p' scripts/fetch-steam-sounds.sh)"
  [[ -n "$sounds" ]] || fail "could not read the sound list from scripts/fetch-steam-sounds.sh"
  for sound in $sounds; do
    if [[ ! -f "$SOUNDS_DIR/$sound.ogg" ]]; then
      echo "Fetching Steam's UI sounds"
      scripts/fetch-steam-sounds.sh
      return
    fi
  done
}

build() {
  local version="$1" log="build/release-$1.log"
  mkdir -p build
  echo "Building $version (log: $log)"
  if ((albedo)); then
    local signer
    signer="$(apksigner_path)"
    [[ -n "$signer" ]] || fail "apksigner not found"
    "$scripts/albedo-build.sh" --build >"$log" 2>&1 || {
      local code=$?
      tail -n 30 "$log" >&2
      exit "$code"
    }
    "$signer" sign --ks "$(keystore_path)" --ks-key-alias androiddebugkey \
      --ks-pass pass:android --key-pass pass:android "$APK_OUT"
  elif ! "${GRADLEW:-./gradlew}" :app:assembleRelease >"$log" 2>&1; then
    tail -n 30 "$log" >&2
    fail "the build failed; full log in $log"
  fi
  [[ -f "$APK_OUT" ]] || fail "the build left no APK at $APK_OUT"
  [[ -f "$DM_OUT" ]] || fail "the build left no baseline profile .dm at $DM_OUT"
}

apksigner_path() {
  if [[ -n "${APKSIGNER:-}" ]]; then
    echo "$APKSIGNER"
    return
  fi
  local sdk
  sdk="$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null)"
  sdk="${sdk:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}}"
  find "$sdk/build-tools" -name apksigner -type f 2>/dev/null | sort -V | tail -n1
}

verify_signer() {
  local signer digest
  signer="$(apksigner_path)"
  [[ -n "$signer" ]] || fail "apksigner not found; set APKSIGNER or ANDROID_HOME"
  digest="$("$signer" verify --print-certs "$APK_OUT" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')"
  [[ "${digest,,}" == "$SIGNER_SHA256" ]] ||
    fail "the APK is signed by ${digest:-an unknown key}, not the key on the TVs ($SIGNER_SHA256)"
}

stage_assets() {
  local version="$1" dir="build/release/$1"
  rm -rf "$dir"
  mkdir -p "$dir"
  cp "$APK_OUT" "$dir/overwatch-$version.apk"
  cp "$DM_OUT" "$dir/overwatch-$version.dm"
  (cd "$dir" && sha256sum "overwatch-$version.apk" "overwatch-$version.dm" >SHA256SUMS)
}

release_notes() {
  local previous subjects
  if ! previous="$(git describe --tags --abbrev=0 --match 'v*' HEAD^ 2>/dev/null)"; then
    echo "First tagged release."
    return
  fi
  subjects="$(git log --no-merges --format=%s "$previous..HEAD" | grep -v '^chore(release): ' || true)"
  notes_section "Features" "$(grep -E '^feat(\(.*\))?!?: ' <<<"$subjects" | sed -E 's/^[a-z]+(\([^)]*\))?!?: //' || true)"
  notes_section "Fixes" "$(grep -E '^fix(\(.*\))?!?: ' <<<"$subjects" | sed -E 's/^[a-z]+(\([^)]*\))?!?: //' || true)"
  notes_section "Other" "$(grep -Ev '^(feat|fix)(\(.*\))?!?: ' <<<"$subjects" || true)"
}

notes_section() {
  [[ -n "$2" ]] || return 0
  local line
  printf '## %s\n\n' "$1"
  while IFS= read -r line; do echo "- $line"; done <<<"$2"
  echo
}

publish() {
  local version="$1" tag="v$1" dir="build/release/$1"
  git push -q origin HEAD:main
  if [[ -z "$(origin_tag_commit "$version")" ]]; then
    git rev-parse -q --verify "refs/tags/$tag" >/dev/null || git tag -a "$tag" -m "Overwatch $version"
    git push -q origin "$tag"
  fi
  release_notes >"$dir/notes.md"
  gh release create "$tag" "$dir/overwatch-$version.apk" "$dir/overwatch-$version.dm" "$dir/SHA256SUMS" \
    --repo "$(gh_repo)" --title "Overwatch $version" --notes-file "$dir/notes.md" --verify-tag ||
    fail "uploading the release failed; rerun to retry"
  echo "Released $tag"
}

main() {
  local version="" dry_run=0 resuming=0 albedo=0
  while (($#)); do
    case "$1" in
      --dry-run) dry_run=1 ;;
      --albedo) albedo=1 ;;
      -*) usage ;;
      *) [[ -z "$version" ]] || usage; version="${1#v}" ;;
    esac
    shift
  done
  [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || usage

  cd "$repo_root"
  if release_already_committed "$version"; then resuming=1; fi
  check_ready "$version" "$resuming"

  if ((albedo)); then "$scripts/albedo-build.sh" --check; fi
  if [[ "$dry_run" == 0 && "$resuming" == 0 ]]; then bump_version "$version"; fi
  ensure_sounds
  build "$version"
  verify_signer

  if [[ "$dry_run" == 1 ]]; then
    echo "Dry run: built $(current_version) and checked its signing key."
    echo "A real run would commit chore(release): $version, push main and v$version, and upload the release."
    return
  fi
  stage_assets "$version"
  publish "$version"
}

main "$@"
