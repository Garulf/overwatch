#!/usr/bin/env bats

WORKER="$BATS_TEST_DIRNAME/../albedo-worker.sh"

setup() {
  export HOME="$BATS_TEST_TMPDIR" ANDROID_HOME="$BATS_TEST_TMPDIR/sdk" JAVA_HOME="$BATS_TEST_TMPDIR/jdk"
  mkdir -p "$HOME/overwatch-build" "$ANDROID_HOME/build-tools" "$JAVA_HOME/bin" "$HOME/bin"
  export PATH="$HOME/bin:$PATH"
  touch "$JAVA_HOME/bin/java"
  cat >"$HOME/bin/game-mode" <<'FAKE'
#!/usr/bin/env bash
echo "${FAKE_MODE:-off}"
FAKE
  cat >"$HOME/bin/systemctl" <<'FAKE'
#!/usr/bin/env bash
echo "${FAKE_SERVICE:-active}"
FAKE
  cat >"$HOME/bin/curl" <<'FAKE'
#!/usr/bin/env bash
case "${!#}" in
  */prompt) printf '{"exec_info":{"queue_remaining":%s}}' "${FAKE_QUEUE:-0}" ;;
  */serverinfo) echo "<state>MOONSHINE_SERVER_${FAKE_STREAM:-FREE}</state><currentgame>${FAKE_GAME:-0}</currentgame>" ;;
  *) exit 1 ;;
esac
FAKE
  chmod +x "$HOME"/bin/* "$JAVA_HOME/bin/java"
}

@test "idle services and an ordinary desktop are free" {
  run "$WORKER" check
  [ "$status" -eq 0 ]
  FAKE_SERVICE=inactive run "$WORKER" check
  [ "$status" -eq 0 ]
}

@test "game mode, ComfyUI work and Moonshine each block the builder" {
  FAKE_MODE=on run "$WORKER" check
  [ "$status" -eq 75 ]
  [[ "$output" == *"Game Mode"* ]]
  FAKE_QUEUE=1 run "$WORKER" check
  [ "$status" -eq 75 ]
  [[ "$output" == *"ComfyUI"* ]]
  FAKE_STREAM=BUSY run "$WORKER" check
  [ "$status" -eq 75 ]
  [[ "$output" == *"Moonshine"* ]]
  FAKE_GAME=7 run "$WORKER" check
  [ "$status" -eq 75 ]
}

@test "unknown state and another build are not treated as idle" {
  FAKE_QUEUE=null run "$WORKER" check
  [ "$status" -eq 75 ]
  FAKE_SERVICE=activating run "$WORKER" check
  [ "$status" -eq 75 ]
  run flock "$HOME/overwatch-build/.overwatch-release.lock" "$WORKER" check
  [ "$status" -eq 75 ]
  [[ "$output" == *"lock"* ]]
}
