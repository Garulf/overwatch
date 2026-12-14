# From a request to a TV update

## Review

1. Start from current `origin/main` on a feature branch. Keep the request, any release instructions and the affected TVs together in the handoff. Make one Conventional Commit per tested change.
2. Run the relevant checks in [AGENTS.md](../AGENTS.md). Leave the checkout unchanged while Git hooks run. release-please owns the version: `fix:` makes a patch release, `feat:` a minor one. Never edit `versionName`, `version.txt` or `CHANGELOG.md` by hand.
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

## Release

The owner asks for a release by merging the open release-please PR, `chore(release): <version>`. Never merge it on their behalf unless asked. The merge tags `v<version>`, creates the GitHub release and starts the Release workflow, which builds, signs, checks the pinned certificate and attaches the APK, `.dm` and `SHA256SUMS`. Follow it with `gh run watch` and confirm the three assets with `gh release view "v$version"`. If the build or upload fails, fix the cause on `main` or rerun the job. A failed job never needs a new version.

Before the merge, the `release-preview` pre-release holds the same version as `<version>-rc.<n>`. When the owner wants to try it first, put it on the TV they name with `scripts/deploy.sh --preview <tv>`.

## Deploy every TV

TVs with install access update themselves within 6 hours of a release, so a rollout is only needed sooner than that. `scripts/deploy.sh` stays for first installs, recovery and TVs that don't have install access yet. Add `--allow-updates` to grant that access when deploying to a TV.

Keep the inventory at `$XDG_CONFIG_HOME/overwatch/tvs`, defaulting to `~/.config/overwatch/tvs`. Override it with `OVERWATCH_TVS_FILE`. Use one host or host:port per line, with comments on their own lines. The default port is 5555. Include every TV, even if one is often asleep.

```text
# Example inventory
bedroom-tv
living-room-tv:5555
```

After the Release workflow has attached the assets, deploy the exact version to every listed TV with the appropriate command below.

```sh
scripts/deploy.sh --release "$version" --all
scripts/deploy.sh --release "$version" --all --wait-for-home 3600
scripts/deploy.sh --release "$version" --wait-for-home 3600 "$pending_tv"
```

- Default mode can install while another app plays and refuses to close a visible Overwatch.
- Select `--wait-for-home` when the owner wants to wait for the TVs to return to Overwatch. This explicitly allows the visible launcher to restart once it is in front and playback has stopped. The script checks pending TVs every 30 seconds up to the shared wait limit. Ready TVs go first. Sleeping TVs update without being woken in either mode.
- An unreachable TV or timeout requires a follow-up for that TV. Report any pending device. Never wake a TV, inject input, launch Home, change roles or add `--force` to resolve a wait. Stop on a signature mismatch and tell the owner.
- Confirm the printed version for each TV. Report the PR, release URL, version, installed TVs and any remaining failures. Keep the project ledger current.
