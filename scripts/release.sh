#!/usr/bin/env bash
# The Release workflow stages previews and publishes stable builds.
set -euo pipefail

readonly GRADLE_FILE="app/build.gradle.kts"
readonly LEGACY_SOUNDS_DIR="app/src/main/assets/sfx"
readonly APK_OUT="app/build/outputs/apk/release/app-release.apk"
readonly DM_OUT="app/build/outputs/apk/release/baselineProfiles/0/app-release.dm"
readonly PREVIEW_TAG="release-preview"
# SHA-256 of the debug key that signed every build on the TVs. A build signed by
# any other key cannot update them without an uninstall that wipes their data.
readonly SIGNER_SHA256="f23f6ac7284493f6ec58d709b98c2313327f37e8a73a6a9fa7ebf27c6b03cd2c"

fail() {
  echo "release: $*" >&2
  exit 1
}

usage() {
  cat >&2 <<'EOF'
usage: scripts/release.sh <version> [--preview <n>] [--upload]

  <version>      the version in app/build.gradle.kts, e.g. 0.23.0 (a leading v is fine)
  --preview <n>  build <version>-rc.<n>, which installs over the last stable release
                 and under <version> itself (n from 1 to 999)
  --upload       attach the APK, .dm and SHA256SUMS to the GitHub release v<version>,
                 or to the release-preview pre-release with --preview, replacing any
                 earlier upload. Publish a stable draft after verifying all three files.
EOF
  exit 2
}

current_version() {
  sed -n 's/^ *versionName = "\([^"]*\)".*/\1/p' "$GRADLE_FILE"
}

check_ready() {
  local version="$1" upload="$2"
  [[ "$(current_version)" == "$version" ]] ||
    fail "expected version $version in the checkout, found $(current_version)"
  [[ -n "${ANDROID_USER_HOME:-}" && -f "$ANDROID_USER_HOME/debug.keystore" ]] ||
    fail "the signed-build action did not provide a signing keystore"
  [[ ! -e "$LEGACY_SOUNDS_DIR" ]] ||
    fail "delete $LEGACY_SOUNDS_DIR first: Valve's UI sounds must not ship in a release, the TVs download them"
  if ((upload)); then
    gh auth status >/dev/null 2>&1 || fail "check the workflow's GH_TOKEN"
  fi
}

build() {
  local name="$1" preview="$2" log="build/release-$1.log"
  local args=(:app:assembleRelease)
  [[ -z "$preview" ]] || args+=("-PpreviewNumber=$preview")
  mkdir -p build
  echo "Building $name (log: $log)"
  if ! ./gradlew "${args[@]}" >"$log" 2>&1; then
    tail -n 30 "$log" >&2
    fail "the build failed; full log in $log"
  fi
  [[ -s "$APK_OUT" ]] || fail "the build left no APK at $APK_OUT"
  [[ -s "$DM_OUT" ]] || fail "the build left no baseline profile .dm at $DM_OUT"
}

verify_signer() {
  local signer digest
  signer="$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -n1)"
  [[ -x "$signer" ]] || fail "apksigner not found in $ANDROID_HOME/build-tools"
  # Build Tools 37 labels a single signer by scheme. Keep every match so multiple signers fail the pin.
  digest="$("$signer" verify --print-certs "$APK_OUT" |
    sed -nE 's/^(Signer #[0-9]+|V(1|2|3\.0) Signer:) certificate SHA-256 digest: //p')" ||
    fail "apksigner could not verify the APK"
  [[ -n "$digest" ]] || fail "apksigner reported no recognizable APK signer fingerprint"
  [[ "${digest,,}" == "$SIGNER_SHA256" ]] ||
    fail "expected one APK signer ($SIGNER_SHA256), got $digest"
}

stage_assets() {
  local version="$1" dir="build/release/$1"
  rm -rf "$dir"
  mkdir -p "$dir"
  cp "$APK_OUT" "$dir/overwatch-$version.apk"
  cp "$DM_OUT" "$dir/overwatch-$version.dm"
  (cd "$dir" && sha256sum "overwatch-$version.apk" "overwatch-$version.dm" >SHA256SUMS)
  echo "Staged $dir"
}

publish_draft() {
  local tag="$1" release file checksum
  shift
  release="$(gh release view "$tag" --repo "$GITHUB_REPOSITORY" --json isDraft,assets)" ||
    fail "could not check the uploads for $tag"
  jq -se 'length == 1 and (.[0].isDraft | type == "boolean")' <<<"$release" >/dev/null ||
    fail "invalid release data for $tag"
  for file in "$@"; do
    checksum="$(sha256sum "$file")"
    jq -e --arg name "${file##*/}" --arg digest "sha256:${checksum%% *}" \
      'any(.assets[]; .name == $name and .state == "uploaded" and .digest == $digest)' \
      <<<"$release" >/dev/null || fail "could not verify ${file##*/} on $tag"
  done
  if jq -e '.isDraft' <<<"$release" >/dev/null; then
    gh release edit "$tag" --repo "$GITHUB_REPOSITORY" --draft=false ||
      fail "publishing $tag failed; rerun to retry"
  fi
}

upload() {
  local name="$1" tag="$2" dir="build/release/$1"
  local assets=("$dir/overwatch-$name.apk" "$dir/overwatch-$name.dm" "$dir/SHA256SUMS")
  gh release upload "$tag" "${assets[@]}" \
    --repo "$GITHUB_REPOSITORY" --clobber || fail "uploading to release $tag failed; rerun to retry"
  echo "Uploaded to $tag"
  if [[ "$tag" != "$PREVIEW_TAG" ]]; then
    publish_draft "$tag" "${assets[@]}"
  fi
}

main() {
  [[ "${GITHUB_ACTIONS:-}" == true ]] || fail "release builds run only in GitHub Actions"
  local version="" upload=0 preview="" name tag
  while (($#)); do
    case "$1" in
      --upload) upload=1 ;;
      --preview)
        (($# >= 2)) || usage
        preview="$2"
        shift ;;
      -*) usage ;;
      *) [[ -z "$version" ]] || usage; version="${1#v}" ;;
    esac
    shift
  done
  [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || usage
  [[ -z "$preview" || "$preview" =~ ^[1-9][0-9]{0,2}$ ]] || usage
  if [[ -n "$preview" ]]; then
    name="$version-rc.$preview" tag="$PREVIEW_TAG"
  else
    name="$version" tag="v$version"
  fi

  cd "$GITHUB_WORKSPACE"
  check_ready "$version" "$upload"
  build "$name" "$preview"
  verify_signer
  stage_assets "$name"
  if ((upload)); then upload "$name" "$tag"; fi
}

main "$@"
