#!/usr/bin/env bats

load helpers

RELEASE="$BATS_TEST_DIRNAME/../release.sh"

setup() {
  setup_fakes
  make_repo
}

refute_released() {
  [ "$(git -C "$REPO" log -1 --format=%s)" != "chore(release): 0.19.0" ]
  [ -z "$(git -C "$ORIGIN" tag)" ]
  refute_call 'gh release create'
}

@test "refuses off main" {
  git -C "$REPO" switch -q -c feat/x
  run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"main"* ]]
  refute_released
}

@test "refuses on a dirty tree" {
  echo junk >"$REPO/untracked.txt"
  run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"clean"* ]]
  refute_released
}

@test "refuses when main is behind origin" {
  git clone -q "$ORIGIN" "$BATS_TEST_TMPDIR/other"
  git -C "$BATS_TEST_TMPDIR/other" commit -q --allow-empty -m "fix: elsewhere"
  git -C "$BATS_TEST_TMPDIR/other" push -q origin main
  run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"behind"* ]]
  refute_released
}

@test "refuses a version that is not newer" {
  run "$RELEASE" 0.18.0
  [ "$status" -eq 1 ]
  run "$RELEASE" 0.17.9
  [ "$status" -eq 1 ]
  [[ "$output" == *"0.18.0"* ]]
  refute_call 'gradlew'
}

@test "refuses a malformed version" {
  run "$RELEASE" 0.19
  [ "$status" -eq 2 ]
  run "$RELEASE"
  [ "$status" -eq 2 ]
}

@test "refuses when the tag is already on origin for another commit" {
  git -C "$REPO" tag -a v0.19.0 -m x
  git -C "$REPO" push -q origin v0.19.0
  git -C "$REPO" tag -d v0.19.0 >/dev/null
  run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"v0.19.0"* ]]
  refute_call 'gradlew'
}

@test "refuses without the signing key" {
  rm "$KEYSTORE"
  run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"keystore"* ]]
  refute_released
}

@test "finds the keystore under XDG_CONFIG_HOME like Gradle does" {
  mkdir -p "$BATS_TEST_TMPDIR/config/.android"
  mv "$KEYSTORE" "$BATS_TEST_TMPDIR/config/.android/debug.keystore"
  KEYSTORE="" XDG_CONFIG_HOME="$BATS_TEST_TMPDIR/config" HOME="$BATS_TEST_TMPDIR/home" ANDROID_USER_HOME="" \
    run "$RELEASE" 0.19.0 --dry-run
  [ "$status" -eq 0 ]
}

@test "names the keystore it looked for" {
  KEYSTORE="" XDG_CONFIG_HOME="$BATS_TEST_TMPDIR/config" HOME="$BATS_TEST_TMPDIR/home" ANDROID_USER_HOME="" \
    run "$RELEASE" 0.19.0 --dry-run
  [ "$status" -eq 1 ]
  [[ "$output" == *"$BATS_TEST_TMPDIR/home/.android/debug.keystore"* ]]
}

@test "pins the key that signed the builds on the TVs" {
  run grep -c 'f23f6ac7284493f6ec58d709b98c2313327f37e8a73a6a9fa7ebf27c6b03cd2c' "$RELEASE"
  [ "$output" -ge 1 ]
}

@test "refuses when gh is not signed in" {
  FAKE_GH_AUTH_EXIT=1 run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"gh auth login"* ]]
  refute_released
}

@test "bumps both fields and commits" {
  run "$RELEASE" 0.19.0
  [ "$status" -eq 0 ]
  [ "$(gradle_field versionName)" = "0.19.0" ]
  [ "$(gradle_field versionCode)" = "22" ]
  [ "$(git -C "$REPO" log -1 --format=%s)" = "chore(release): 0.19.0" ]
  [ -z "$(git -C "$REPO" status --porcelain)" ]
}

@test "accepts a leading v" {
  run "$RELEASE" v0.19.0
  [ "$status" -eq 0 ]
  [ "$(gradle_field versionName)" = "0.19.0" ]
}

@test "rerun after a failed build does not bump twice" {
  FAKE_BUILD_EXIT=1 run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"BUILD FAILED"* ]]
  run "$RELEASE" 0.19.0
  [ "$status" -eq 0 ]
  [ "$(gradle_field versionCode)" = "22" ]
  [ "$(git -C "$REPO" log --format=%s | grep -c 'chore(release): 0.19.0')" -eq 1 ]
}

@test "rerun after a fix committed on top of the release commit" {
  FAKE_BUILD_EXIT=1 run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  commit_in_repo "fix: the build"
  run "$RELEASE" 0.19.0
  [ "$status" -eq 0 ]
  [ "$(gradle_field versionCode)" = "22" ]
  [ "$(git -C "$REPO" log --format=%s | grep -c 'chore(release): 0.19.0')" -eq 1 ]
  [ "$(git -C "$ORIGIN" rev-parse 'v0.19.0^{commit}')" = "$(git -C "$REPO" rev-parse HEAD)" ]
}

@test "rerun after a failed upload finishes the release" {
  FAKE_GH_CREATE_EXIT=1 run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  run "$RELEASE" 0.19.0
  [ "$status" -eq 0 ]
  [ "$(grep -c 'gh release create' "$FAKE_LOG")" -eq 2 ]
  [ "$(gradle_field versionCode)" = "22" ]
}

@test "refuses a build signed by another key" {
  FAKE_SIGNER=deadbeef run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"deadbeef"* ]]
  [ -z "$(git -C "$ORIGIN" tag)" ]
  refute_call 'gh release create'
}

@test "refuses a build without the .dm" {
  FAKE_NO_DM=1 run "$RELEASE" 0.19.0
  [ "$status" -eq 1 ]
  [[ "$output" == *".dm"* ]]
  refute_call 'gh release create'
}

@test "pushes main and the tag, then uploads three assets" {
  run "$RELEASE" 0.19.0
  [ "$status" -eq 0 ]
  head="$(git -C "$REPO" rev-parse HEAD)"
  [ "$(git -C "$ORIGIN" rev-parse main)" = "$head" ]
  [ "$(git -C "$ORIGIN" rev-parse 'v0.19.0^{commit}')" = "$head" ]
  create="$(grep 'gh release create' "$FAKE_LOG")"
  [[ "$create" == *"v0.19.0 "* ]]
  [[ "$create" == *"/overwatch-0.19.0.apk"* ]]
  [[ "$create" == *"/overwatch-0.19.0.dm"* ]]
  [[ "$create" == *"/SHA256SUMS"* ]]
  [[ "$create" == *"--title Overwatch 0.19.0"* ]]
  [[ "$create" == *"--repo owner/overwatch"* ]]
  (cd "$REPO/build/release/0.19.0" && sha256sum --quiet -c SHA256SUMS)
}

@test "--dry-run builds and changes nothing" {
  run "$RELEASE" 0.19.0 --dry-run
  [ "$status" -eq 0 ]
  grep -q 'gradlew :app:assembleRelease' "$FAKE_LOG"
  grep -q 'apksigner verify --print-certs' "$FAKE_LOG"
  [ "$(gradle_field versionCode)" = "21" ]
  [ "$(git -C "$REPO" rev-parse HEAD)" = "$(git -C "$ORIGIN" rev-parse main)" ]
  refute_released
}

@test "release notes group commits since the last tag" {
  git -C "$REPO" tag -a v0.18.0 -m x
  commit_in_repo "feat(home): a shelf"
  commit_in_repo "fix: b crash"
  commit_in_repo "docs: c guide"
  run "$RELEASE" 0.19.0
  [ "$status" -eq 0 ]
  notes="$(cat "$FAKE_STATE/notes.md")"
  [[ "$notes" == *"## Features"*"- a shelf"*"## Fixes"*"- b crash"*"## Other"*"- docs: c guide"* ]]
  [[ "$notes" != *"chore(release)"* ]]
  [[ "$notes" != *"First tagged"* ]]
}

@test "the first release says so" {
  run "$RELEASE" 0.19.0
  [ "$status" -eq 0 ]
  [ "$(cat "$FAKE_STATE/notes.md")" = "First tagged release." ]
}

@test "refuses to build while Valve's sounds sit in the assets" {
  mkdir -p "$REPO/app/src/main/assets/sfx"
  touch "$REPO/app/src/main/assets/sfx/deck_ui_toast.ogg"
  run "$RELEASE" 0.19.0 --dry-run
  [ "$status" -eq 1 ]
  [[ "$output" == *"app/src/main/assets/sfx"* ]]
  refute_call '^gradlew '
}
