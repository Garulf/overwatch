#!/usr/bin/env bats

# A pre-push hook in a git worktree inherits GIT_DIR; the suite must never touch that repository.

load helpers

setup() {
  isolate_from_outer_repo
}

@test "the suite leaves the repository named by GIT_DIR alone" {
  outer="$BATS_TEST_TMPDIR/outer"
  git init -q -b main "$outer"
  echo keep >"$outer/realfile.txt"
  git -C "$outer" add realfile.txt
  git -C "$outer" commit -q -m "feat: real"
  before="$(git -C "$outer" rev-parse HEAD)"
  run env GIT_DIR="$outer/.git" GIT_WORK_TREE="$outer" \
    bats "$BATS_TEST_DIRNAME/release.bats" -f 'stages three assets'
  [ "$status" -eq 0 ]
  [ "$(git -C "$outer" rev-parse HEAD)" = "$before" ]
}
