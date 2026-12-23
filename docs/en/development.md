**English** · [Deutsch](../de/development.md)

# Development

## Repository structure

```
android/   Android app (Kotlin, Jetpack Compose, Room, WorkManager)
server/    Server (Python, FastAPI, SQLite, Docker)
docs/      Documentation (de, en), images, brand assets
.github/   Workflows for tests, releases and the server image
```

## Building the app

Requirements: Android Studio (Ladybug or newer) or JDK 17+ with the Android SDK (platform 37.2).

```bash
cd android
./gradlew assembleFossDebug    # APK: app/build/outputs/apk/foss/debug/app-foss-debug.apk
./gradlew testFossDebugUnitTest    # unit, database and UI tests (Robolectric)
```

The Nextcloud tests run against a real Nextcloud and are skipped if none is reachable:

```bash
docker run -d --name nc -p 80:80 -e SQLITE_DATABASE=nc -e NEXTCLOUD_ADMIN_USER=admin \
  -e NEXTCLOUD_ADMIN_PASSWORD=admin-pass-123 -e NEXTCLOUD_TRUSTED_DOMAINS=localhost nextcloud:30-apache
NC_URL=http://localhost NC_USER=admin NC_PASSWORD=admin-pass-123 ./gradlew testFossDebugUnitTest
```

The TMetric tests only run with `TMETRIC_TOKEN` (the token of a **test account**, never a real account). They
create finished entries in a fixed week in November 2025 and clean up afterwards. `TIKR_SKIP_LIVE_TIMERS=1`
skips the tests that start real running timers in TMetric.

Installing on a phone: `adb install app/build/outputs/apk/foss/debug/app-foss-debug.apk`, or copy the APK to the device and
open it (allow installation from unknown sources).

Minimum version: Android 8.0 (API 26).

## Build variants and premium

There are two variants with the same package ID `app.tikr`:

| Variant | For | Difference |
|---|---|---|
| `foss` (default) | GitHub, F-Droid | Ko-fi and GitHub Sponsors under “About tikr”, support hint; premium always unlocked |
| `play` | Google Play | no links to other payment methods; premium only after purchase (purchase comes later) |

Tests run against `foss` (`testFossDebugUnitTest`); CI also compiles `play`. `./gradlew bundlePlayRelease` builds an
app bundle for Google Play.

**Premium lock:** add premium features to `app.tikr.premium.PremiumFeature`, wrap them in the UI with
`PremiumLock { … }` and check them in logic with `container.premium.has(feature)`. The premium status stays on the
device and is not part of the backup. Setting up the Play Store listing: [Google Play](../de/play-store.md) (German).

**Reading crash reports:** release builds are shrunk with R8. Each release has the matching mapping attached
(`tikr-<version>-mapping.txt.gz` for the APK, `…-mapping-play.txt.gz` for Google Play). Unpack it and use `retrace`
from the Android SDK: `$ANDROID_HOME/cmdline-tools/latest/bin/retrace mapping.txt stacktrace.txt`.

## Developing the server

```bash
cd server
python -m venv .venv && . .venv/bin/activate
pip install -r requirements-dev.txt
pytest
ZE_API_TOKEN=secret uvicorn app.main:app --reload --port 8000
```

The web interface lives in `server/app/web/` (HTML, CSS, JavaScript without a build step).

## App structure

```
ui/           Compose screens (Today, Entries, Reports, Projects, Options, Nextcloud)
data/         Room database, TimeRepository (all changes + outbox in one transaction)
integration/  Event format, templates, webhook/broadcast connectors, delivery, command receiver
export/       CSV, JSON, iCal, PDF timesheet
domain/       Analyses, statutory breaks, timesheets
timer/        Notification, home screen widget, quick settings tile
nextcloud/    Login flow, CalDAV/WebDAV client, calendar integration, event suggestions, backup & sync
tmetric/      TMetric client, sending, timer and entry import
overview/     Project overview: load the list, send times
calendars/    Events from device and CalDAV calendars
backup/       Local backup as a file
health/       Notices about connection problems
update/       Check for new versions (foss only)
premium/      Premium lock
sync/         Data state (snapshot) and merging across devices
i18n/         Language selection and translation helpers
```

New integration types (e.g. a direct connection to a specific tool) implement the interface
`Connector` (`integration/ConnectorApi.kt`) and are registered in `ConnectorFactory`.

## Translations

- **App:** `android/app/src/main/res/values/` is English and serves as the fallback, `values-de/` is German, plus
  `values-es`, `-fr`, `-it`, `-nl`, `-pl`, `-pt`, `-tr`, `-uk`, `-b+zh+Hans` and `-b+zh+Hant`. To add a language:
  create a folder `values-xx/` with all `strings*.xml` files and add the language to `Lang.SUPPORTED`
  (`app/tikr/i18n/Lang.kt`), `res/xml/locales_config.xml` and the list of names in `SettingsScreen.kt`.
  `LanguagesTest` checks that every language has its own texts.
- **Server web interface:** the `I18N` dictionary in `server/app/web/app.js` and the selection list in `index.html`.
- **Documentation:** one folder per language under `docs/` with the same file names, plus `README.<language>.md` in
  the root folder. At the top of each page there are links to the other languages.

## Screenshots for the docs

The images in `docs/images/<language>/` are generated by tests with sample data:

```bash
cd android
./gradlew testFossDebugUnitTest -PappVersion=0.6.0 --tests 'app.tikr.docs.*'
cd .. && python3 docs/tools/update-screenshots.py   # needs Pillow
```

The web interface images (`web.png`, `web-report.png`, 1200 px wide) are taken by hand and placed in
`android/app/build/docs-screenshots/<language>/` before running the script.

## Repositories: development and publishing

tikr is developed in the private repository `schrodt/tikr-dev`. The public repository `schrodt/tikr` receives
the code only with each version, but then with the complete commit history. Releases, APKs and the server image
are created only in the public repository.

| | `schrodt/tikr-dev` (private) | `schrodt/tikr` (public) |
|---|---|---|
| Contents | all branches, work in progress | `main` at the state of the latest version |
| Workflows | tests, “Veröffentlichen” (publish) | tests, release (APK), server image |
| Secrets | `PUBLIC_REPO_TOKEN` | signing key (`TIKR_KEYSTORE_…`) |
| Issues, pull requests | – | yes |

**Pull requests in the public repository** are merged there and brought into the development repository
before the next version:

```bash
git remote add public https://github.com/schrodt/tikr.git   # once
git pull public main && git push origin main
```

Without this step, “Veröffentlichen” stops instead of overwriting public commits.

**Setting up `PUBLIC_REPO_TOKEN` (once):** On GitHub, under *Settings → Developer settings → Personal access
tokens → Fine-grained tokens*, create a token: resource owner `schrodt`, only repository `schrodt/tikr`,
permissions **Contents: Read and write** and **Workflows: Read and write** (needed because workflow files are
pushed along with the code). Save it in `schrodt/tikr-dev` under *Settings → Secrets and variables → Actions*
as `PUBLIC_REPO_TOKEN`. When the token expires, “Veröffentlichen” fails with a message.

## Branches and pull requests

`main` in `tikr-dev` is what the next release publishes, so it should be releasable at any time.

- **Larger features and refactorings** are built on their own branch, e.g. `feature/<topic>`, and reach `main` through a pull request. Tests run on every pull request that changes the app or the server (not for docs or store changes only); it is merged only once they pass and the change has been approved.
- **Small fixes** (typos, docs, CI) may go straight to `main`.
- **Pull requests always target `main`**, never another feature branch. If one depends on another, the
  description says so; once the first is merged, GitHub shows only the second one's own changes. (Stacked pull
  requests otherwise end up in their predecessor's branch instead of `main`.)

**Saving free minutes:** GitHub Actions uses up free minutes in private repositories. On `main` in `tikr-dev`, tests
therefore run only once a week and not after every merge. Before a release with several merged pull requests, a manual
run is worthwhile: *Actions → Tests → Run workflow*. When publishing, they run again in the public repository anyway
before the APK is built. Test reports are only kept for failures, for 3 days.

## Publishing a new version

0. "New in version …" notes for the app: add an array `whats_new_X_Y_Z` with a few short points to
   `app/src/main/res/values*/strings_whats_new.xml` (all languages) and register it in `WhatsNew.notes`
   (`ui/WhatsNew.kt`). After an update they appear once on first launch, not after a fresh install; they can be
   opened again under *Options → About tikr*. Without an entry nothing appears.
1. In the development repository `schrodt/tikr-dev`: *Releases → Draft a new release*, type the tag (e.g.
   `v0.7.0`, target `main`), paste the release notes, “Publish release”.
2. The workflow `.github/workflows/publish.yml` pushes the tag's commit as `main` to the public repository and
   creates the release there with the same description.
3. In the public repository, `.github/workflows/release.yml` builds the APK with this version number and attaches
   `tikr-0.7.0.apk` with its checksum and installation notes; `server-image.yml` publishes the server image.

Tags with a hyphen (`0.2.0-beta.1`, `v0.5.0-rc1`) are marked as pre-releases. You can publish a tag again under
*Actions → Veröffentlichen → Run workflow*, and rebuild an existing public tag in the public repository under
*Actions → Release → Run workflow*.

For updates to install over the previous version, every APK must be signed with the same key. Generate a key once
and store it under *Settings → Secrets and variables → Actions*:

```bash
keytool -genkeypair -keystore tikr.jks -alias tikr -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 tikr.jks   # output as secret TIKR_KEYSTORE_BASE64
```

More secrets: `TIKR_KEYSTORE_PASSWORD`, `TIKR_KEY_ALIAS` (here `tikr`), optionally `TIKR_KEY_PASSWORD`. Keep the
file `tikr.jks` and the password safe: if the key is lost, updates can no longer be installed. Without secrets,
the APK is signed with a throwaway key; the release then points this out.

Locally, the same works with environment variables (`TIKR_KEYSTORE_FILE` etc.) and `-PappVersion=0.2.0`.

## Gitea

The workflows under `.github/workflows` also run with Gitea Actions (Gitea reads this folder as long as there is
no `.gitea/workflows`). Server address and token come from the run's context; if the runner lacks the
Android SDK, it is installed. `.github/scripts/publish-release.sh` creates releases via the Gitea API.

**Mirroring (GitHub stays the main repository):** In Gitea, choose *New Migration → Git* or *GitHub*, address
`https://github.com/schrodt/tikr.git`, a GitHub token with read access, and check “This repository will be a mirror”.
The repository uses SHA-256; Gitea handles this itself when mirroring. Gitea does **not run Actions** in mirrored
repositories – during this phase, building and publishing still happens on GitHub.

**Switching to Gitea as the main repository:**
1. Convert the mirror into a regular repository (*Settings → Mirror Settings → Convert to Regular
   Repository*) or create an empty repository with object format **sha256** and run `git push --mirror`.
2. Enable Actions for the repository (*Settings → Units → Actions*).
3. Create secrets: `TIKR_KEYSTORE_BASE64`, `TIKR_KEYSTORE_PASSWORD`, `TIKR_KEY_ALIAS` (as on GitHub, the same
   key, otherwise updates cannot be installed). If the run's token is not allowed to create releases, also add
   `RELEASE_TOKEN` (a personal token with write access to the repository).
4. The runner needs Docker (for the Nextcloud test service), about 4 GB of RAM and access to github.com (Actions),
   dl.google.com (Android SDK) and the Maven/Gradle servers.
5. Create a release as usual: tag `v0.5.0` or similar → APK and checksum are attached to the release after the run.
