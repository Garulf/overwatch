#!/usr/bin/env bats
load helpers

SHIP="$BATS_TEST_DIRNAME/../ship.sh"

setup() {
  setup_fakes
  make_repo
  export OVERWATCH_SSH="$BATS_TEST_DIRNAME/fakes/remote"
  export OVERWATCH_TVS_FILE="$BATS_TEST_TMPDIR/tvs"
  export FAKE_MERGE
  FAKE_MERGE="$(git -C "$REPO" rev-parse HEAD)"
  printf 'den\nbedroom\n' >"$OVERWATCH_TVS_FILE"
}

@test "an open PR, unrelated tip or public repository never reaches the builder" {
  FAKE_PR_STATE=OPEN run "$SHIP" 7 0.19.0
  [ "$status" -eq 1 ]
  FAKE_VISIBILITY=PUBLIC run "$SHIP" 7 0.19.0
  [ "$status" -eq 1 ]
  commit_in_repo "fix: unrelated"
  run "$SHIP" 7 0.19.0
  [ "$status" -eq 1 ]
  refute_call '^builder |release create|^adb '
}

@test "a busy builder pauses before bumping the version" {
  FAKE_CHECK_EXIT=75 run "$SHIP" 7 0.19.0
  [ "$status" -eq 75 ]
  [ "$(gradle_field versionName)" = 0.18.0 ]
  refute_call 'release create|^adb |--build'
}

@test "dry run builds the reviewed tree and signs locally without publishing or installing" {
  run "$SHIP" 7 0.19.0 --dry-run
  [ "$status" -eq 0 ]
  grep -q '0.18.0' "$FAKE_STATE/version"
  grep -q 'apksigner sign --ks ' "$FAKE_LOG"
  grep -q 'apksigner verify' "$FAKE_LOG"
  [ -f "$FAKE_STATE/cleaned" ]
  [ "$(git -C "$REPO" rev-parse HEAD)" = "$FAKE_MERGE" ]
  refute_call 'release create|^adb |^gradlew '
}

@test "corrupt builder output cannot be signed, released or installed" {
  FAKE_CORRUPT=1 run "$SHIP" 7 0.19.0
  [ "$status" -ne 0 ]
  [ -f "$FAKE_STATE/cleaned" ]
  refute_call 'apksigner sign|release create|^adb '
}

@test "publish the bumped build before downloading the same tag for every TV" {
  FAKE_TOP=com.garulf.overwatch run "$SHIP" 7 v0.19.0 --wait-for-home 5
  [ "$status" -eq 0 ]
  grep -q '0.19.0' "$FAKE_STATE/version"
  grep -q 'gh release create v0.19.0 ' "$FAKE_LOG"
  grep -q 'gh release download v0.19.0 ' "$FAKE_LOG"
  [ "$(grep -c install-multiple "$FAKE_LOG")" -eq 2 ]
  [ "$(git -C "$ORIGIN" rev-parse 'v0.19.0^{}')" = "$(git -C "$REPO" rev-parse HEAD)" ]
}

@test "upload failures stop deployment and retry on the same release commit" {
  FAKE_GH_CREATE_EXIT=1 run "$SHIP" 7 v0.19.0
  [ "$status" -eq 1 ]
  refute_call '^adb '
  mv "$FAKE_STATE/remote" "$FAKE_STATE/previous"
  run "$SHIP" 7 v0.19.0
  [ "$status" -eq 0 ]
  [ "$(gradle_field versionCode)" = 22 ]
  [ "$(grep -c install-multiple "$FAKE_LOG")" -eq 2 ]
}
