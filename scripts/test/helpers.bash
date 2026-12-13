# A pre-push hook in a git worktree exports GIT_DIR, which would point every git call
# in a fixture at the repository being pushed.
isolate_from_outer_repo() {
  unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_PREFIX GIT_COMMON_DIR GIT_OBJECT_DIRECTORY
}

setup_fakes() {
  isolate_from_outer_repo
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

make_repo() {
  local real_root="$BATS_TEST_DIRNAME/../.."
  REPO="$BATS_TEST_TMPDIR/repo"
  ORIGIN="$BATS_TEST_TMPDIR/origin.git"
  git init -q --bare -b main "$ORIGIN"
  git init -q -b main "$REPO"
  mkdir -p "$REPO/app" "$REPO/scripts" "$REPO/app/src/main/assets/sfx"
  cp "$real_root/app/build.gradle.kts" "$REPO/app/"
  # The tests expect 0.18.0 (code 21) whatever version the real file is at after a release.
  sed -i -e 's/^\( *versionCode = \).*/\121/' -e 's/^\( *versionName = \).*/\1"0.18.0"/' "$REPO/app/build.gradle.kts"
  {
    echo '#!/usr/bin/env bash'
    sed -n '/^readonly SOUNDS=(/,/^)/p' "$real_root/scripts/fetch-steam-sounds.sh"
    # shellcheck disable=SC2016
    echo 'echo "fetch-sounds" >>"$FAKE_LOG"'
    # shellcheck disable=SC2016
    echo 'for s in "${SOUNDS[@]}"; do touch "$OVERWATCH_ROOT/app/src/main/assets/sfx/$s.ogg"; done'
  } >"$REPO/scripts/fetch-steam-sounds.sh"
  chmod +x "$REPO/scripts/fetch-steam-sounds.sh"
  sed -n 's/^ *\(deck_ui_[a-z0-9_]*\)$/\1/p' "$REPO/scripts/fetch-steam-sounds.sh" |
    while IFS= read -r sound; do touch "$REPO/app/src/main/assets/sfx/$sound.ogg"; done
  printf 'build/\napp/build/\napp/src/main/assets/sfx/\n' >"$REPO/.gitignore"
  git -C "$REPO" add -A
  git -C "$REPO" commit -q -m "feat: first"
  git -C "$REPO" remote add origin "$ORIGIN"
  git -C "$REPO" push -q origin main
  touch "$BATS_TEST_TMPDIR/debug.keystore"
  export OVERWATCH_ROOT="$REPO"
  export KEYSTORE="$BATS_TEST_TMPDIR/debug.keystore"
  export GRADLEW="$BATS_TEST_DIRNAME/fakes/gradlew"
  export APKSIGNER="$BATS_TEST_DIRNAME/fakes/apksigner"
}

commit_in_repo() {
  echo "$1" >>"$REPO/changes.txt"
  git -C "$REPO" add changes.txt
  git -C "$REPO" commit -q -m "$1"
}

gradle_field() {
  sed -n "s/^ *$1 = \"\{0,1\}\([^\"]*\)\"\{0,1\}$/\1/p" "$REPO/app/build.gradle.kts"
}
