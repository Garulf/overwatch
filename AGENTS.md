# Working on Overwatch

Overwatch is a personal Android TV launcher in the style of SteamOS Big Picture, written in Kotlin with Compose for TV (package `com.garulf.overwatch`, modules `:app`, `:baselineprofile` and `:ownertrial`). It runs on the owner's onn 4K Google TV sticks. Source lives in `app/src/main/java/com/garulf/overwatch/`.

## Review

Start from current `origin/main` on a feature branch. Run the local checks, commit, push and open a PR against `main` with `gh`. Keep the checkout unchanged while push hooks run. Wait for the owner to merge. Only merge on their behalf when explicitly requested, after checking reviews, CI and the reviewed head SHA.

## Checks

Run Gradle builds and Android unit tests only in GitHub Actions. The [CI workflow](.github/workflows/ci.yml) runs the `:app` and `:ownertrial` unit tests, Bats and both hook stages on pull requests and pushes to `main`. A ruleset on `main` blocks merging until its `checks`, `scripts` and `unit-tests` jobs pass. Check the results on the PR.

Use `pre-commit run --all-files` for local checks. Commits run Gitleaks, file hygiene checks and ShellCheck. Pushes run `readwright check` when README inputs or output change.

`README.md` is generated. Edit `README.md.j2` and run `readwright render`.

## Releases

Only the owner cuts a release by merging the release-please PR. Conventional Commits determine the next version. Never edit `versionName`, `versionCode`, `.release-please-manifest.json` or `CHANGELOG.md` by hand.

The [Release workflow](.github/workflows/release.yml) builds, signs and publishes previews and stable releases. Check the workflow and the APK, `.dm` and `SHA256SUMS` assets when verifying a release. TVs fetch updates through [Software Updates](README.md#software-updates). Publishing a release requires no further action on the TVs.

## TV safety

Only interact with a family TV when the owner requests it. Stop on a signature mismatch and tell the owner. Uninstalling Overwatch wipes its data.

- Never wake a TV or send `KEYCODE_POWER`.
- Never launch Overwatch or send key events while another app is in front or media is playing.
- Never change the HOME role, uninstall or disable other apps, or touch accessibility, network or `dpm` settings unless the owner asks.
- After any check that brought Overwatch to the front, return the TV to its Home app with
  `adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME`

## Conventions

- Conventional Commits on a feature branch. Never `--no-verify`.
- Add dependencies through `gradle/libs.versions.toml` only.
