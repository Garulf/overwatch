# shellcheck shell=bash
# Shared by release.sh and deploy.sh.

repo_root="${OVERWATCH_ROOT:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"

fail() {
  echo "$(basename "$0" .sh): $*" >&2
  exit 1
}

gh_repo() {
  if [[ -n "${OVERWATCH_GH_REPO:-}" ]]; then
    echo "$OVERWATCH_GH_REPO"
    return
  fi
  local url
  url="$(git -C "$repo_root" remote get-url origin 2>/dev/null)" ||
    fail "no origin remote in $repo_root; set OVERWATCH_GH_REPO=owner/name"
  url="${url%.git}"
  echo "${url#*github.com[:/]}"
}
