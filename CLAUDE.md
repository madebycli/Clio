# Clio

Clio is an Android manga and light novel reader. It is a fork of AppFuton/Futon (Kotatsu lineage) that adds Mihon
extension compatibility and its own UI work: the navigation dock in four styles, history views, the updates map and
the modern chapter dock. Only the display name is Clio. These identifiers stay as they are:

- Application id `io.github.madebycli.futon.mihonfix`, Kotlin package `io.github.landwarderer.futon`.
- Release signing certificate SHA-256 `12fe17245decb84c98985ddcc08884b874d10a78e4fb747a6ed3e2a42d77b625`
  (`docs/release-signing.md`). A different key or id would force every user to uninstall.
- GitHub `madebycli/Clio` (the old name `madebycli/Futon-MihonFIx` redirects and is still used in
  `res/values/constants.xml`). Default branch `devel`.

## Rules

- Everything that goes to GitHub is English: code, comments, commits, PRs, release notes, changelog, issues.
- The repository is public. Write plans, notes and PR texts technically ("Plan: auto-scrolling of the chapter list").
  Conversations, personal context, device owners and user stories stay out of it.
- Ask before you merge a pull request, publish a stable release, push to `devel` or a `release/*` branch, or change the
  signing setup or the application id. Preview releases need no approval.
- Fix the cause. When only a workaround is possible, explain why and ask first.
- UI is verified by looking at it: emulator renders from CI, screenshots, the preview on a phone. A passing test or a
  reading of the code is not evidence that a screen looks right.
- Report what was tested and how. Something not tested is simply not mentioned as tested; no "pending" placeholders in
  files, release notes or build info.
- Upstream changes come in only as a whole stable upstream release (skill `clio-upstream`).
- Kototoro (`Kototoro-app/Kototoro`) is copied only when a task asks for it. Otherwise the Clio design rules apply
  (skill `clio-design`).

## Skills

| Skill | Use it for |
|---|---|
| `clio-work` | Implementing a feature or a fix: branch, PR, verification, previews, cleanup after merge |
| `clio-release` | Version numbers, release notes, CHANGELOG.md, preview and stable releases |
| `clio-upstream` | Taking a new stable AppFuton/Futon release |
| `clio-design` | Anything visible: layout, dock, settings screens, animation |
| `clio-ci` | Workflows, emulator renders, reading CI results, `gh` usage |
| `clio-rules` | Changing or improving these rules, skills and CLAUDE.md |

Kotlin conventions are in `.claude/rules/kotlin.md` and load with Kotlin files. When a rule here turns out wrong or
the user changes how we work, update it through `clio-rules`.

## Build

- JDK 17 or 21, Android SDK with platform 37 and build-tools 36. `compileSdk 37`, `targetSdk 36`, `minSdk 26`.
  `minSdk` must stay 26: below it D8 desugars interfaces and breaks serializers that extension APKs load.
- `gradle/gradle-daemon-jvm.properties` asks for a downloaded Java 21 daemon. Without network to foojay, build in a
  copy without that file and pass `-Dorg.gradle.java.home="$JAVA_HOME"` (what CI does).
- Commands:
  - `./gradlew assembleDebug`
  - `./gradlew testDebugUnitTest` (all unit tests), `--tests "io.github.landwarderer.futon.mihon.*"` for a package;
    `./gradlew :kototoro-cloudflare:test` for the vendored Kototoro module
  - `./gradlew compileDebugAndroidTestKotlin` (instrumented tests compile)
  - `./gradlew assembleRelease -Pstandalone=true -PabiSplits=true` (signed, needs the `KEYSTORE_*` variables)
- A local build is fast feedback. CI is the reference (skill `clio-ci`).

## Where things are

| Area | Path (under `app/src/main/kotlin/io/github/landwarderer/futon/`) |
|---|---|
| Mihon extension host: loader, class loading, network, repository | `mihon/` |
| Navigation dock: view, drawing, appearance, styles | `core/ui/widgets/SlidingBottomNavigationView.kt`, `core/ui/widgets/Dock*.kt`, `core/prefs/DockStyle.kt` |
| Navigation bar settings and preview | `settings/nav/` |
| Main screen | `main/ui/` |
| Details screen, modern chapter dock | `details/ui/`, `details/ui/pager/DetailsPillDock.kt` |
| Novels | `novel/` |
| Settings keys | `core/prefs/AppSettings.kt` |

- Tests: `app/src/test/` (JVM), `app/src/androidTest/` (device; Room tests in `core/db/`, cookie jar tests in
  `core/network/cookies/`, dock tests in `core/ui/widgets/` and `main/ui/`).
- `CHANGELOG.md` is shown in the app: it is fetched from `devel` (`core/github/AppUpdateRepository.kt`). Keep it
  accurate.
- `docs/releases/<version>.md` are the GitHub release notes. `docs/licenses/` holds third-party licenses.
- `DESIGN.md` is upstream's design token reference.
- `scripts/verify-release-apks.sh` checks every release APK (identity, certificate, native libraries, Mihon ABI).
- `.github/ci/dock-render.sh` seeds a library on an emulator and records the dock screenshots.
- `third_party/kototoro/`: Kototoro code vendored verbatim (Gradle project `:kototoro-cloudflare`), updated only by
  `scripts/sync-kototoro.sh`; Clio's changes to it are patches there. `PORT-STATUS.md` lists upstream changes to the
  hand-ported files (skill `clio-upstream`).

## Pitfalls

- The Mihon client has its own network path: `mihon/compat/MihonNetworkHelper.kt` drops Clio's shared
  `CloudFlareInterceptor` and installs Mihon's `CloudflareInterceptor`. Mihon extensions keep that handling.
- Extensions call host classes that R8 cannot see. A class or method that extensions use needs a keep rule, and
  `scripts/verify-release-apks.sh` must list it.
- Copied Kototoro code keeps its Apache-2.0 header with the source path and commit
  (`docs/licenses/Kototoro-Apache-2.0.txt`). Vendored files under `third_party/kototoro/` are never edited in place.
- Cloudflare binds `cf_clearance` to the user agent and stores it for the site's domain. Cookies are removed through
  `AndroidCookieJar.removeCookies`, which expires every domain identity; a copy written for the host alone leaves the
  original in place.
- `versionName` and `versionCode` in `gradle.properties` win over the fallbacks in `app/build.gradle`; keep both equal.
