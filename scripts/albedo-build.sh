#!/usr/bin/env bash
# Build an exact commit in a private scratch directory. The signing key stays here.
set -euo pipefail
# shellcheck source=scripts/lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
scripts="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
host="${OVERWATCH_BUILDER:-albedo}"

remote() {
  local runner="${OVERWATCH_SSH:-$HOME/.agents/skills/ssh-config/scripts/ssh-run.sh}"
  if [[ -x "$runner" ]]; then
    "$runner" "$host" "$@"
  else
    ssh -o BatchMode=yes -o ConnectTimeout=10 "$host" "$@"
  fi
}

cleanup() {
  if [[ "${run:-}" =~ ^release\.[a-zA-Z0-9]{10}$ ]]; then
    remote "rm -rf -- ~/overwatch-build/$run" || echo "Clean up $host:~/overwatch-build/$run" >&2
  fi
  rm -rf -- "$work"
}

case "${1:-}" in
  --check) remote 'bash -s -- check' <"$scripts/albedo-worker.sh"; exit ;;
  --build) ;;
  *) fail "use --check or run scripts/release.sh with --albedo" ;;
esac
cd "$repo_root"
[[ -z "$(git status --porcelain)" ]] || fail "commit changes before building"
work="$(mktemp -d)"
trap cleanup EXIT
mkdir "$work/src"
git archive HEAD | tar -xf - -C "$work/src"
sounds=app/src/main/assets/sfx
mkdir -p "$work/src/$sounds"
while read -r sound; do
  cp "$sounds/$sound.ogg" "$work/src/$sounds/"
done < <(sed -n 's/^ *\(deck_ui_[a-z0-9_]*\)$/\1/p' scripts/fetch-steam-sounds.sh)
run="$(remote 'cd ~/overwatch-build && mktemp -d release.XXXXXXXXXX')"
[[ "$run" =~ ^release\.[a-zA-Z0-9]{10}$ ]] || fail "unexpected scratch directory"
tar -cf - -C "$work/src" . | remote "cd ~/overwatch-build/$run && tar -xf -"
remote "bash -s -- build $run" <"$scripts/albedo-worker.sh" >"$work/artifacts.tar"
tar -xf "$work/artifacts.tar" -C "$work" app-release.apk app-release.dm SHA256SUMS
(cd "$work" && sha256sum -c SHA256SUMS)
out=app/build/outputs/apk/release
mkdir -p "$out/baselineProfiles/0"
cp "$work/app-release.apk" "$out/app-release.apk"
cp "$work/app-release.dm" "$out/baselineProfiles/0/app-release.dm"
