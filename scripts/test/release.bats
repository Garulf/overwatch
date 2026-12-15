#!/usr/bin/env bats

RELEASE="$BATS_TEST_DIRNAME/../release.sh"

setup() {
  local fakes="$BATS_TEST_DIRNAME/fakes"
  REPO="$BATS_TEST_TMPDIR/repo"
  export PATH="$fakes:$PATH"
  export FAKE_LOG="$BATS_TEST_TMPDIR/calls.log"
  export GITHUB_ACTIONS=true GITHUB_WORKSPACE="$REPO" GITHUB_REPOSITORY=owner/overwatch
  export ANDROID_USER_HOME="$BATS_TEST_TMPDIR/android" ANDROID_HOME="$BATS_TEST_TMPDIR/sdk"
  mkdir -p "$REPO/app" "$ANDROID_USER_HOME" "$ANDROID_HOME/build-tools/37.0.0"
  touch "$FAKE_LOG" "$ANDROID_USER_HOME/debug.keystore"
  cp "$fakes/gradlew" "$REPO/gradlew"
  cp "$fakes/apksigner" "$ANDROID_HOME/build-tools/37.0.0/"
  sed 's/^\( *versionName = \)"[^"]*"/\1"0.18.0"/' "$BATS_TEST_DIRNAME/../../app/build.gradle.kts" >"$REPO/app/build.gradle.kts"
}

refute_call() {
  if grep -E -- "$1" "$FAKE_LOG"; then
    echo "unexpected call matching: $1" >&2
    return 1
  fi
}

@test "refuses to build or upload outside GitHub Actions" {
  unset GITHUB_ACTIONS
  run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  [[ "$output" == *"GitHub Actions"* ]]
  [ ! -s "$FAKE_LOG" ]
}

@test "refuses a malformed version or preview number" {
  run "$RELEASE" 0.18
  [ "$status" -eq 2 ]
  run "$RELEASE"
  [ "$status" -eq 2 ]
  run "$RELEASE" 0.18.0 --preview 0
  [ "$status" -eq 2 ]
  run "$RELEASE" 0.18.0 --preview 1000
  [ "$status" -eq 2 ]
  run "$RELEASE" 0.18.0 --preview
  [ "$status" -eq 2 ]
}

@test "refuses a version other than the checkout's" {
  run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"0.18.0"* ]]
  refute_call 'gradlew'
}

@test "accepts a leading v" {
  run "$RELEASE" v0.18.0
  [ "$status" -eq 0 ]
}

@test "refuses without the signing key" {
  rm "$ANDROID_USER_HOME/debug.keystore"
  run "$RELEASE" 0.18.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"keystore"* ]]
  refute_call 'gradlew'
}

@test "requires the signed-build action's Android user home" {
  unset ANDROID_USER_HOME
  run "$RELEASE" 0.18.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"signed-build"* ]]
  refute_call 'gradlew'
}

@test "pins the key that signed the builds on the TVs" {
  run grep -c 'f23f6ac7284493f6ec58d709b98c2313327f37e8a73a6a9fa7ebf27c6b03cd2c' "$RELEASE"
  [ "$output" -ge 1 ]
}

@test "refuses to build while Valve's sounds sit in the assets" {
  mkdir -p "$REPO/app/src/main/assets/sfx"
  touch "$REPO/app/src/main/assets/sfx/deck_ui_toast.ogg"
  run "$RELEASE" 0.18.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"app/src/main/assets/sfx"* ]]
  refute_call 'gradlew'
}

@test "shows the end of the log when the build fails" {
  FAKE_BUILD_EXIT=1 run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  [[ "$output" == *"BUILD FAILED"* ]]
  refute_call 'gh release upload'
}

@test "refuses a build signed by another key" {
  FAKE_SIGNER=deadbeef run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  [[ "$output" == *"deadbeef"* ]]
  refute_call 'gh release upload'
}

@test "recognizes the pinned certificate with old and scheme-specific signer labels" {
  for label in 'Signer #1' 'V1 Signer:' 'V2 Signer:' 'V3.0 Signer:'; do
    FAKE_SIGNER_LABEL="$label" run "$RELEASE" 0.18.0
    [ "$status" -eq 0 ]
  done
}

@test "a source stamp cannot stand in for the APK signer" {
  FAKE_SIGNER_LABEL="Source Stamp Signer:" run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  refute_call 'gh release upload'
}

@test "refuses multiple signers even if the first is pinned" {
  FAKE_SIGNER_LABEL="Signer #1" FAKE_SECOND_SIGNER=deadbeef run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  refute_call 'gh release upload'
}

@test "refuses a failed signature verification even if the fingerprint matches" {
  FAKE_VERIFY_EXIT=1 run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  refute_call 'gh release upload'
}

@test "refuses a missing or empty .dm" {
  FAKE_NO_DM=1 run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  [[ "$output" == *".dm"* ]]
  touch "$REPO/app/build/outputs/apk/release/baselineProfiles/0/app-release.dm"
  FAKE_NO_DM=1 run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  [[ "$output" == *".dm"* ]]
  refute_call 'gh release upload'
}

@test "stages three assets and uploads nothing by default" {
  run "$RELEASE" 0.18.0
  [ "$status" -eq 0 ]
  grep -q 'gradlew :app:assembleRelease$' "$FAKE_LOG"
  grep -q 'apksigner verify --print-certs' "$FAKE_LOG"
  [ "$(find "$REPO/build/release/0.18.0" -type f -printf '%f\n' | sort | tr '\n' ' ')" = "SHA256SUMS overwatch-0.18.0.apk overwatch-0.18.0.dm " ]
  (cd "$REPO/build/release/0.18.0" && sha256sum --quiet -c SHA256SUMS)
  refute_call 'gh release'
}

@test "release-please creates the build tag while the release is still a draft" {
  jq -e '.draft == true and ."force-tag-creation" == true' "$BATS_TEST_DIRNAME/../../release-please-config.json"
}

@test "--upload verifies all three files before publishing a stable draft" {
  run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 0 ]
  upload="$(grep 'gh release upload' "$FAKE_LOG")"
  [[ "$upload" == "gh release upload v0.18.0 "* ]]
  [[ "$upload" == *"/overwatch-0.18.0.apk"* ]]
  [[ "$upload" == *"/overwatch-0.18.0.dm"* ]]
  [[ "$upload" == *"/SHA256SUMS"* ]]
  [[ "$upload" == *"--repo owner/overwatch --clobber"* ]]
  [ "$(awk '/^gh release / {print $3}' "$FAKE_LOG" | paste -sd ' ')" = "upload view edit" ]
  grep -q '^gh release edit v0.18.0 --repo owner/overwatch --draft=false$' "$FAKE_LOG"
}

@test "a missing, unfinished or mismatched upload leaves the release in draft" {
  for filter in 'del(.assets[0])' '.assets[1].state = "starter"' '.assets[2].digest = "sha256:bad"'; do
    FAKE_GH_VIEW_FILTER="$filter" run "$RELEASE" 0.18.0 --upload
    [ "$status" -eq 1 ]
    [[ "$output" == *"could not verify"* ]]
    refute_call 'gh release edit'
  done
}

@test "an empty or failed release lookup leaves the release in draft" {
  for filter in 'empty' 'error("unavailable")'; do
    FAKE_GH_VIEW_FILTER="$filter" run "$RELEASE" 0.18.0 --upload
    [ "$status" -eq 1 ]
    refute_call 'gh release edit'
  done
}

@test "repairing an already published version skips publication" {
  FAKE_GH_DRAFT=false run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 0 ]
  grep -q 'gh release upload v0.18.0' "$FAKE_LOG"
  refute_call 'gh release edit'
}

@test "a failed publish fails the release job" {
  FAKE_GH_EDIT_EXIT=1 run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  [[ "$output" == *"publishing v0.18.0 failed"* ]]
}

@test "--upload refuses an invalid workflow token" {
  FAKE_GH_AUTH_EXIT=1 run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  [[ "$output" == *"GH_TOKEN"* ]]
  refute_call 'gradlew'
}

@test "a failed upload says to rerun" {
  FAKE_GH_UPLOAD_EXIT=1 run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  [[ "$output" == *"rerun"* ]]
  refute_call 'gh release edit'
}

@test "--preview stages the files for the workflow's separate publication step" {
  run "$RELEASE" 0.18.0 --preview 7
  [ "$status" -eq 0 ]
  grep -q 'gradlew :app:assembleRelease -PpreviewNumber=7$' "$FAKE_LOG"
  dir="$REPO/build/release/0.18.0-rc.7"
  [ -f "$dir/overwatch-0.18.0-rc.7.apk" ]
  [ -f "$dir/overwatch-0.18.0-rc.7.dm" ]
  (cd "$dir" && sha256sum --quiet -c SHA256SUMS)
  refute_call 'gh release'
}

@test "--preview with --upload targets the rolling pre-release" {
  run "$RELEASE" 0.18.0 --preview 7 --upload
  [ "$status" -eq 0 ]
  upload="$(grep 'gh release upload' "$FAKE_LOG")"
  [[ "$upload" == "gh release upload release-preview "* ]]
  [[ "$upload" == *"/overwatch-0.18.0-rc.7.apk"* ]]
  refute_call 'gh release edit'
}
