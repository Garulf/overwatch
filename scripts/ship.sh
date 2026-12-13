#!/usr/bin/env bash
# Publish a merged PR from main, then install exactly that release on every TV.
set -euo pipefail
scripts="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/lib.sh
source "$scripts/lib.sh"
# shellcheck source=scripts/tvs.sh
source "$scripts/tvs.sh"

usage() {
  echo "usage: scripts/ship.sh <pr-number> <version> [--dry-run] [--wait-for-home <seconds>]" >&2
  exit 2
}

[[ $# -ge 2 && "$1" =~ ^[1-9][0-9]*$ && "$2" =~ ^v?[0-9]+\.[0-9]+\.[0-9]+$ ]] || usage
pr="$1" version="${2#v}"
shift 2
dry_run=0
wait_args=()
while (($#)); do
  case "$1" in
    --dry-run) dry_run=1; shift ;;
    --wait-for-home)
      [[ $# -ge 2 && "$2" =~ ^[1-9][0-9]{0,5}$ ]] || usage
      wait_args=(--wait-for-home "$2")
      shift 2 ;;
    *) usage ;;
  esac
done

cd "$repo_root"
repo="$(gh_repo)"
[[ "$(git branch --show-current)" == main && -z "$(git status --porcelain)" ]] || fail "start on a clean main"
[[ "$(gh repo view "$repo" --json visibility --jq .visibility)" == PRIVATE ]] || fail "releases require a private repository"
info="$(gh pr view "$pr" --repo "$repo" --json state,baseRefName,mergeCommit --jq '[.state,.baseRefName,.mergeCommit.oid] | @tsv')"
read -r state base merged <<<"$info"
[[ "$state" == MERGED && "$base" == main && "$merged" =~ ^[a-f0-9]{40}$ ]] || fail "PR #$pr must be merged into main first"
git fetch -q origin main
tip="$(git rev-parse HEAD)"
origin="$(git rev-parse origin/main)"
if [[ "$tip" == "$merged" ]]; then
  [[ "$origin" == "$merged" ]] || fail "origin/main changed since PR #$pr merged"
else
  [[ "$(git log -1 --format=%s)" == "chore(release): $version" &&
     "$(git rev-parse HEAD^)" == "$merged" && ( "$origin" == "$merged" || "$origin" == "$tip" ) ]] ||
    fail "main must be at the merge of PR #$pr or its release commit"
fi
load_tvs
echo "PR #$pr merged at $merged. Targets: ${tvs[*]}"
if ((dry_run)); then
  exec "$scripts/release.sh" "$version" --albedo --dry-run
fi
"$scripts/release.sh" "$version" --albedo
exec "$scripts/deploy.sh" --release "v$version" "${wait_args[@]}" "${tvs[@]}"
