# Working on Overwatch

Overwatch is a personal Android TV launcher in the style of SteamOS Big Picture, written in Kotlin with Compose for TV (package `com.garulf.overwatch`, modules `:app`, `:baselineprofile` and `:ownertrial`). It runs on the owner's onn 4K Google TV sticks. Source lives in `app/src/main/java/com/garulf/overwatch/`.

## Request, review and rollout

Follow [the release workflow](docs/release-workflow.md). Work on a feature branch, test, commit, push and open a PR with `gh`. Wait for the owner to merge. Merge on their behalf only when explicitly requested, checking the reviewed head SHA. Keep the checkout unchanged while push hooks run.

GitHub Actions runs the unit tests, script tests and pre-commit on every PR. release-please keeps a release PR open on `main`. Merging it is how the owner asks for a release: CI then builds, signs and publishes the APK, and you deploy that tag to the whole TV inventory from the home network with `scripts/deploy.sh --release <version> --all --wait-for-home 3600`.

## Build and test

```sh
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease       # what goes on the TVs
./gradlew :app:testDebugUnitTest     # focused: --tests '*Name*'
bats scripts/test                    # release and deploy script tests
pre-commit run --all-files
```

Gradle builds can take several minutes. Run them in the background with output to a log.

`README.md` is generated. Edit `README.md.j2` and run `readwright render`.

## Putting a build on a TV

Use `scripts/deploy.sh` and nothing else to install on a TV:

```sh
scripts/deploy.sh <tv-ip>                 # the latest GitHub release
scripts/deploy.sh --local <tv-ip>         # this checkout's release build
scripts/deploy.sh --release <tag> --all  # all TVs in the local inventory
scripts/deploy.sh --release <tag> --all --wait-for-home 3600
```

The script reads the TV's state with `dumpsys`, normally refuses when Overwatch is on screen, and installs the APK together with its baseline profile. The optional `--wait-for-home <seconds>` mode permits a launcher restart when the TV returns to Overwatch without playback, or installs when asleep. Don't pass `--force` unless the owner asked for it. If it reports a signature mismatch, stop and tell the owner: the fix is an uninstall that wipes the app's data.

The TVs are real TVs in use by a family:

- Never wake a TV or send `KEYCODE_POWER`. If a TV is asleep, install and leave it asleep.
- Never launch Overwatch or send key events while another app is in front or media is playing.
- Never change the HOME role, uninstall or disable other apps, or touch accessibility, network or `dpm` settings unless the owner asks.
- After any check that brought Overwatch to the front, return the TV to its Home app:
  `adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME`

## Releases

Only the owner cuts a release, by merging the release-please PR. Never bump `versionName`, `version.txt` or `CHANGELOG.md` by hand; the commit type decides the next version. While that PR is open, the `release-preview` pre-release has its build, and `scripts/deploy.sh --preview <tv>` installs it. The README's Release and Signing key sections describe the steps.

## Conventions

- Conventional Commits on a feature branch. Never `--no-verify`.
- pre-commit runs gitleaks, hygiene hooks and shellcheck on commit, and the unit tests, script tests and `readwright check` on push.
- Add dependencies through `gradle/libs.versions.toml` only.
