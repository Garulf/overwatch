# From a request to a TV update

## Review

1. Start from current `origin/main` on a feature branch. Keep the request, any release instructions and the affected TVs together in the handoff. Make one Conventional Commit per tested change.
2. Run the relevant checks in [AGENTS.md](../AGENTS.md). Leave the checkout unchanged while Git hooks run. For this workflow the release script owns the version bump after merge. Choose a patch for fixes or a minor version for new features.
3. Push the feature branch and open a PR against `main`. Describe the behavior, verification, risks and any live checks still needed. Keep credentials, household addresses and signing material out of the PR.

```sh
branch=$(git branch --show-current)
git push -u origin "$branch"
gh pr create --base main --head "$branch" --title "$title" --body-file "$body_file"
```

Give the owner the PR URL and wait for them to merge. Use the thread's PR watch when available. Resolve feedback on the feature branch and push updates through the same hooks. An approval or passing checks alone leave the merge with the owner.

If the owner explicitly asks you to merge, check the current reviews, checks, conflicts and head SHA with `gh pr view`. Merge only the reviewed head.

```sh
gh pr view "$pr" --json state,headRefOid,mergeStateStatus,reviewDecision,statusCheckRollup
gh pr merge "$pr" --merge --match-head-commit "$reviewed_sha"
```

A closed, unmerged PR ends the workflow. When the PR is merged, continue from a clean main checkout. For a tooling or documentation change with no requested release, stop after merge. Never tag or deploy an unmerged feature branch.

## Build and publish

Run the release stage for a requested rollout. Use the machine holding the original TV signing key, authenticated `gh`, Android build tools, Git hooks, adb and SSH access to the builder. Set `pr` and `version` to the merged PR number and the next version. The private release includes the UI sounds.

```sh
git switch main
git pull --ff-only origin main
scripts/albedo-build.sh --check
scripts/ship.sh "$pr" "$version" --dry-run
scripts/ship.sh "$pr" "$version" --wait-for-home 3600
```

The dry run builds and verifies the current version. It makes no commit, tag, upload or TV install. The real command verifies the private repository, merged PR, local and remote main revisions, and TV inventory. It stops if another change reached main after the PR. Review that newer change before choosing a release target.

`scripts/release.sh --albedo` checks availability before bumping the version and again under a build lock. Game Mode on, running or queued ComfyUI jobs, or an active Moonshine session mean Albedo is busy. An ordinary desktop session and idle services are fine. Exit 75 means retry later, including when a required status cannot be read. Leave games, services and streams alone.

The builder uses the `albedo` SSH alias, configurable with `OVERWATCH_BUILDER`. It needs Bash, tar, flock, jq, curl, the host's game-mode and systemd commands, JDK 21 and the Android SDK under `ANDROID_HOME` or `~/overwatch-build/android-sdk`. The offline Gradle cache must be populated. `OVERWATCH_SSH` can point to a runner accepting a host and remote command. Only the committed tree and the listed UI sounds go to a temporary build directory. The return archive contains the APK, baseline profile and checksums.

The signing machine verifies the transfer, signs locally, checks the pinned certificate, pushes the release commit and tag, and publishes the assets on GitHub. The keystore stays on that machine. Check `build/release-<version>.log` if the build fails. Retry the same command and version after a failed build or upload. After publication retry only deployment.

## Deploy every TV

Keep the inventory at `$XDG_CONFIG_HOME/overwatch/tvs`, defaulting to `~/.config/overwatch/tvs`. Override it with `OVERWATCH_TVS_FILE`. Use one host or host:port per line, with comments on their own lines. The default port is 5555. Include every TV, even if one is often asleep.

```text
# Example inventory
bedroom-tv
living-room-tv:5555
```

`ship.sh` passes the exact new tag and every listed TV to `scripts/deploy.sh`. To retry a published release use the appropriate command below.

```sh
scripts/deploy.sh --release "$version" --all
scripts/deploy.sh --release "$version" --all --wait-for-home 3600
scripts/deploy.sh --release "$version" --wait-for-home 3600 "$pending_tv"
```

- Default mode can install while another app plays and refuses to close a visible Overwatch.
- Select `--wait-for-home` when the owner wants to wait for the TVs to return to Overwatch. This explicitly allows the visible launcher to restart once it is in front and playback has stopped. The script checks pending TVs every 30 seconds up to the shared wait limit. Ready TVs go first. Sleeping TVs update without being woken in either mode.
- An unreachable TV or timeout requires a follow-up for that TV. Report any pending device. Never wake a TV, inject input, launch Home, change roles or add `--force` to resolve a wait. Stop on a signature mismatch and tell the owner.
- Confirm the printed version for each TV. Report the PR, release URL, version, installed TVs and any remaining failures. Keep the project ledger current.
