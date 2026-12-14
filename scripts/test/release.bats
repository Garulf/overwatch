#!/usr/bin/env bats

load helpers

RELEASE="$BATS_TEST_DIRNAME/../release.sh"

setup() {
  setup_fakes
  make_repo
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
  rm "$KEYSTORE"
  run "$RELEASE" 0.18.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"keystore"* ]]
  refute_call 'gradlew'
}

@test "finds the keystore under ANDROID_USER_HOME like Gradle does" {
  mkdir -p "$BATS_TEST_TMPDIR/android"
  mv "$KEYSTORE" "$BATS_TEST_TMPDIR/android/debug.keystore"
  KEYSTORE="" ANDROID_USER_HOME="$BATS_TEST_TMPDIR/android" run "$RELEASE" 0.18.0
  [ "$status" -eq 0 ]
}

@test "finds the keystore under XDG_CONFIG_HOME like Gradle does" {
  mkdir -p "$BATS_TEST_TMPDIR/config/.android"
  mv "$KEYSTORE" "$BATS_TEST_TMPDIR/config/.android/debug.keystore"
  KEYSTORE="" XDG_CONFIG_HOME="$BATS_TEST_TMPDIR/config" HOME="$BATS_TEST_TMPDIR/home" ANDROID_USER_HOME="" \
    run "$RELEASE" 0.18.0
  [ "$status" -eq 0 ]
}

@test "names the keystore it looked for" {
  KEYSTORE="" XDG_CONFIG_HOME="$BATS_TEST_TMPDIR/config" HOME="$BATS_TEST_TMPDIR/home" ANDROID_USER_HOME="" \
    run "$RELEASE" 0.18.0
  [ "$status" -eq 1 ]
  [[ "$output" == *"$BATS_TEST_TMPDIR/home/.android/debug.keystore"* ]]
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

@test "refuses a build without the .dm" {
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

@test "--upload attaches the assets to the version's release" {
  run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 0 ]
  upload="$(grep 'gh release upload' "$FAKE_LOG")"
  [[ "$upload" == "gh release upload v0.18.0 "* ]]
  [[ "$upload" == *"/overwatch-0.18.0.apk"* ]]
  [[ "$upload" == *"/overwatch-0.18.0.dm"* ]]
  [[ "$upload" == *"/SHA256SUMS"* ]]
  [[ "$upload" == *"--repo owner/overwatch --clobber"* ]]
}

@test "--upload refuses when gh is not signed in" {
  FAKE_GH_AUTH_EXIT=1 run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  [[ "$output" == *"gh auth login"* ]]
  refute_call 'gradlew'
}

@test "a failed upload says to rerun" {
  FAKE_GH_UPLOAD_EXIT=1 run "$RELEASE" 0.18.0 --upload
  [ "$status" -eq 1 ]
  [[ "$output" == *"rerun"* ]]
}

@test "--preview builds an rc and uploads it to the rolling pre-release" {
  run "$RELEASE" 0.18.0 --preview 7 --upload
  [ "$status" -eq 0 ]
  grep -q 'gradlew :app:assembleRelease -PpreviewNumber=7$' "$FAKE_LOG"
  (cd "$REPO/build/release/0.18.0-rc.7" && sha256sum --quiet -c SHA256SUMS)
  upload="$(grep 'gh release upload' "$FAKE_LOG")"
  [[ "$upload" == "gh release upload release-preview "* ]]
  [[ "$upload" == *"/overwatch-0.18.0-rc.7.apk"* ]]
}
