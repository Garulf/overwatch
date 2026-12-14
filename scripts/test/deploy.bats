#!/usr/bin/env bats

load helpers

DEPLOY="$BATS_TEST_DIRNAME/../deploy.sh"

setup() {
  setup_fakes
  export OVERWATCH_TVS_FILE="$BATS_TEST_TMPDIR/tvs"
  export FAKE_VERSION="0.18.0"
}

refute_touches_the_tv() {
  refute_call 'input|keyevent|am start|cmd role|svc power|wakeup'
}

@test "refuses when Overwatch is in front and the screen is on" {
  FAKE_WAKE=Awake FAKE_TOP=com.garulf.overwatch run "$DEPLOY" tv
  [ "$status" -eq 1 ]
  [[ "$output" == *"Overwatch is on screen"* ]]
  refute_call install-multiple
  refute_touches_the_tv
}

@test "installs when another app is in front and playing" {
  FAKE_TOP=com.google.android.youtube.tv FAKE_PLAYING=1 run "$DEPLOY" tv
  [ "$status" -eq 0 ]
  grep -q 'adb -s tv:5555 install-multiple -r .*overwatch-0.19.0.apk .*overwatch-0.19.0.dm' "$FAKE_LOG"
  [[ "$output" == *"com.google.android.youtube.tv is playing"* ]]
  refute_touches_the_tv
}

@test "installs over Overwatch with --force" {
  FAKE_TOP=com.garulf.overwatch run "$DEPLOY" --force tv
  [ "$status" -eq 0 ]
  grep -q install-multiple "$FAKE_LOG"
  refute_touches_the_tv
}

@test "installs while asleep even if Overwatch was last in front" {
  FAKE_WAKE=Asleep FAKE_TOP=com.garulf.overwatch run "$DEPLOY" tv
  [ "$status" -eq 0 ]
  grep -q install-multiple "$FAKE_LOG"
  refute_touches_the_tv
}

@test "continues past an unreachable TV and fails at the end" {
  FAKE_UNREACHABLE="den:5555" run "$DEPLOY" den bedroom
  [ "$status" -eq 1 ]
  [[ "$output" == *"den:5555"*"could not connect"* ]]
  grep -q 'adb -s bedroom:5555 install-multiple' "$FAKE_LOG"
  refute_call 'adb -s den:5555 install-multiple'
}

@test "keeps an explicit port" {
  run "$DEPLOY" tv:5556 other
  [ "$status" -eq 0 ]
  grep -qx 'adb connect tv:5556' "$FAKE_LOG"
  grep -qx 'adb connect other:5555' "$FAKE_LOG"
}

@test "rejects a bad checksum" {
  FAKE_BAD_SUM=1 run "$DEPLOY" tv
  [ "$status" -eq 1 ]
  [[ "$output" == *"checksum"* ]]
  refute_call install-multiple
}

@test "downloads a tag given with or without v" {
  export FAKE_NEW_VERSION=0.20.0
  run "$DEPLOY" --release 0.20.0 tv
  [ "$status" -eq 0 ]
  run "$DEPLOY" --release v0.20.0 tv
  [ "$status" -eq 0 ]
  [ "$(grep -c 'gh release download v0.20.0 ' "$FAKE_LOG")" -eq 2 ]
  grep -q 'overwatch-0.20.0.apk' "$FAKE_LOG"
}

@test "--preview downloads the release-preview pre-release" {
  FAKE_NEW_VERSION=0.20.0-rc.3 run "$DEPLOY" --preview tv
  [ "$status" -eq 0 ]
  grep -q 'gh release download release-preview ' "$FAKE_LOG"
  grep -q 'overwatch-0.20.0-rc.3.apk' "$FAKE_LOG"
}

@test "downloads the latest release by default" {
  run "$DEPLOY" tv
  [ "$status" -eq 0 ]
  grep -q 'gh release download --repo owner/overwatch' "$FAKE_LOG"
}

@test "--local uses the build outputs" {
  root="$BATS_TEST_TMPDIR/repo"
  out="$root/app/build/outputs/apk/release"
  mkdir -p "$out/baselineProfiles/0"
  echo apk >"$out/app-release.apk"
  echo dm >"$out/baselineProfiles/0/app-release.dm"
  OVERWATCH_ROOT="$root" run "$DEPLOY" --local tv
  [ "$status" -eq 0 ]
  refute_call '^gh '
  grep -q "install-multiple -r $out/app-release.apk $out/baselineProfiles/0/app-release.dm" "$FAKE_LOG"
}

@test "--local without a build says how to make one" {
  mkdir -p "$BATS_TEST_TMPDIR/empty"
  OVERWATCH_ROOT="$BATS_TEST_TMPDIR/empty" run "$DEPLOY" --local tv
  [ "$status" -eq 1 ]
  [[ "$output" == *"assembleRelease"* ]]
}

@test "prints old and new versions" {
  run "$DEPLOY" tv
  [[ "$output" == *"tv:5555: Overwatch 0.18.0 -> 0.19.0"* ]]
}

@test "reports a first install" {
  FAKE_VERSION="" run "$DEPLOY" tv
  [[ "$output" == *"not installed -> 0.19.0"* ]]
}

@test "explains a signature mismatch" {
  FAKE_INSTALL_FAIL=INSTALL_FAILED_UPDATE_INCOMPATIBLE run "$DEPLOY" tv
  [ "$status" -eq 1 ]
  [[ "$output" == *"different key"* ]]
  [[ "$output" == *"backup"* ]]
}

@test "explains a downgrade" {
  FAKE_INSTALL_FAIL=INSTALL_FAILED_VERSION_DOWNGRADE run "$DEPLOY" tv
  [ "$status" -eq 1 ]
  [[ "$output" == *"older"* ]]
}

@test "needs at least one TV" {
  run "$DEPLOY"
  [ "$status" -eq 2 ]
  [[ "$output" == *"usage"* ]]
}

@test "rejects --local with --release" {
  run "$DEPLOY" --local --release v1.0.0 tv
  [ "$status" -eq 2 ]
}

@test "refuses when the TV's state cannot be read" {
  FAKE_SHELL_FAIL=1 run "$DEPLOY" tv
  [ "$status" -eq 1 ]
  [[ "$output" == *"could not read"* ]]
  refute_call install-multiple
}

@test "refuses when the TV is awake but the app in front is unknown" {
  FAKE_TOP="" run "$DEPLOY" tv
  [ "$status" -eq 1 ]
  [[ "$output" == *"could not read"* ]]
  refute_call install-multiple
}

@test "--force installs even when the state cannot be read" {
  FAKE_SHELL_FAIL=1 run "$DEPLOY" --force tv
  [ "$status" -eq 0 ]
  grep -q install-multiple "$FAKE_LOG"
}

@test "all TVs get the pinned version and ready TVs go before a busy one" {
  printf '# TVs\nden\nbedroom:5556\n' >"$OVERWATCH_TVS_FILE"
  touch "$FAKE_STATE/away-den:5555"
  mkdir "$BATS_TEST_TMPDIR/bin"
  printf '#!/bin/sh\nexit 0\n' >"$BATS_TEST_TMPDIR/bin/sleep"
  chmod +x "$BATS_TEST_TMPDIR/bin/sleep"
  FAKE_TOP=com.garulf.overwatch PATH="$BATS_TEST_TMPDIR/bin:$PATH" run "$DEPLOY" --release v0.19.0 --all --wait-for-home 60
  [ "$status" -eq 0 ]
  [ "$(grep -c install-multiple "$FAKE_LOG")" -eq 2 ]
  [[ "$(grep install-multiple "$FAKE_LOG" | head -1)" == 'adb -s bedroom:5556 '* ]]
  [ "$(grep -c 'gh release download' "$FAKE_LOG")" -eq 1 ]
  refute_touches_the_tv
}

@test "wait mode leaves playback and unreadable media alone even at Home" {
  FAKE_TOP=com.garulf.overwatch FAKE_PLAYING=1 run "$DEPLOY" --wait-for-home 1 den
  [ "$status" -eq 1 ]
  [[ "$output" == *"timed out"* ]]
  FAKE_TOP=com.garulf.overwatch FAKE_NO_MEDIA=1 run "$DEPLOY" --wait-for-home 1 den
  [ "$status" -eq 1 ]
  refute_call install-multiple
  refute_touches_the_tv
}

@test "waiting allows sleep immediately and never forces a TV" {
  FAKE_WAKE=Asleep run "$DEPLOY" --wait-for-home 1 den
  [ "$status" -eq 0 ]
  grep -q install-multiple "$FAKE_LOG"
  run "$DEPLOY" --wait-for-home 1 --force den
  [ "$status" -eq 2 ]
  refute_touches_the_tv
}

@test "all requires a valid, nonempty, unambiguous inventory" {
  for contents in '' 'den bedroom' 'den\nden:5555'; do
    printf '%b\n' "$contents" >"$OVERWATCH_TVS_FILE"
    run "$DEPLOY" --all
    [ "$status" -eq 1 ]
  done
  run "$DEPLOY" --all den
  [ "$status" -eq 2 ]
  refute_call '^adb |^gh '
}

@test "a pinned install must report the requested version" {
  run "$DEPLOY" --release 0.22.0 den
  [ "$status" -eq 1 ]
  [[ "$output" == *"could not verify"* ]]
}

@test "a signing conflict stops the rollout before touching another TV" {
  FAKE_INSTALL_FAIL=INSTALL_FAILED_UPDATE_INCOMPATIBLE run "$DEPLOY" den bedroom
  [ "$status" -eq 1 ]
  refute_call 'adb connect bedroom'
}

@test "allow-updates grants the app-op after install" {
  run "$DEPLOY" --allow-updates tv
  [ "$status" -eq 0 ]
  grep -qx 'adb -s tv:5555 shell appops set --user 0 com.garulf.overwatch REQUEST_INSTALL_PACKAGES allow' "$FAKE_LOG"
  [[ "$output" == *"deploy: tv:5555: updates can install without asking"* ]]
  refute_touches_the_tv
}

@test "allow-updates is not run when the install failed" {
  FAKE_INSTALL_FAIL=INSTALL_FAILED_INTERNAL_ERROR run "$DEPLOY" --allow-updates tv
  [ "$status" -eq 1 ]
  refute_call appops
}

@test "allow-updates is not run when Overwatch was on screen" {
  FAKE_TOP=com.garulf.overwatch run "$DEPLOY" --allow-updates tv
  [ "$status" -eq 1 ]
  refute_call appops
}

@test "allow-updates works with --all and while asleep" {
  printf 'den\nbedroom\n' >"$OVERWATCH_TVS_FILE"
  FAKE_WAKE=Asleep run "$DEPLOY" --allow-updates --all
  [ "$status" -eq 0 ]
  grep -q 'adb -s den:5555 shell appops set' "$FAKE_LOG"
  grep -q 'adb -s bedroom:5555 shell appops set' "$FAKE_LOG"
  refute_call 'wakeup|keyevent'
}

@test "deploy does not grant install access without --allow-updates" {
  run "$DEPLOY" tv
  [ "$status" -eq 0 ]
  refute_call appops
}

@test "usage lists --allow-updates" {
  run "$DEPLOY"
  [ "$status" -eq 2 ]
  [[ "$output" == *"--allow-updates"* ]]
}
