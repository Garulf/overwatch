setup_fakes() {
  export PATH="$BATS_TEST_DIRNAME/fakes:$PATH"
  export FAKE_LOG="$BATS_TEST_TMPDIR/calls.log"
  export FAKE_STATE="$BATS_TEST_TMPDIR/state"
  export OVERWATCH_GH_REPO="owner/overwatch"
  mkdir -p "$FAKE_STATE"
  : >"$FAKE_LOG"
}

calls() {
  cat "$FAKE_LOG"
}

refute_call() {
  if grep -Eq -- "$1" "$FAKE_LOG"; then
    echo "unexpected call matching: $1" >&2
    grep -E -- "$1" "$FAKE_LOG" >&2
    return 1
  fi
}
