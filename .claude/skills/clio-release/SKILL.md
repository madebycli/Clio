---
name: clio-release
description: Use for anything about Clio versions and releases - choosing a version number, release notes, preview builds, publishing a GitHub release, tag and branch names, what counts as "latest", "release 11.x", "mach ein Release / eine Preview". Covers numbering, the release workflow, verification and the mistakes already made.
---

# Releasing Clio

## Rule zero: authorization

Merging a PR, pushing a `release/*` or `preview/*` branch and creating a tag publish things an agent cannot undo
(an agent session is not allowed to delete releases or tags, GitHub answers 403). Do each only when the user told you
to do exactly that, in this run. A standing instruction counts only as far as the user phrased it ("end the run with a
preview" covers a preview, not a stable release or a merge). Never infer permission from context.

## Policy

- Users get **full, numbered releases**. No random PRs into `devel`, no "just sync upstream". Every set of changes
  ships as a version the user chose. An upstream update is its own version (see the `clio-upstream` skill).
- A **preview** is a test build of the version in preparation, for the user to try on a phone. It is a pre-release and
  never "latest". Previews are the normal way to hand UI work to the user before the stable release.
- The user decides the version number. Propose one with the reason.

## Version numbers

- `gradle.properties` is authoritative: `versionName` is `MAJOR.MINOR` or `MAJOR.MINOR.PATCH`, and
  `versionCode = MAJOR*10000 + MINOR*100 + PATCH` (11.0 is 110000, 9.11.1 is 91101). The release workflow fails if
  either does not match the branch name.
- Observed practice (confirm with the user): patch for fixes only, minor for features, major for large restructurings
  or an upstream sync (10.0: ABI splits and no legacy APK, 11.0: AppFuton sync of December 2026 and the new main screen).
- Name: "Clio X.Y". Files: `Clio-X.Y-<abi>.apk` (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`, `universal`) plus
  `.sha256` and `BUILD-INFO.txt`.
- Never change the package id `io.github.madebycli.futon.mihonfix` or the signing key (certificate SHA256
  `12fe17245decb84c98985ddcc08884b874d10a78e4fb747a6ed3e2a42d77b625`). No new key, no Play Protect tricks.

## What a push does (`.github/workflows/release.yml`)

| Pushed branch | Tag | Notes file (required) | Result |
|---|---|---|---|
| `release/vX.Y` | `vX.Y` | `docs/releases/X.Y.md` | full release, becomes **latest** |
| `preview/vX.Y-N` | `vX.Y-previewN` | `docs/releases/X.Y-previewN.md` | **pre-release**, not latest |

The workflow runs the Mihon and upstream regression tests, builds the signed optimized APKs, verifies identity,
certificate and the Mihon ABI (`scripts/verify-release-apks.sh`) and publishes. A release branch is pushed from the
`devel` head after the merge: `git push origin origin/devel:refs/heads/release/vX.Y`. A preview is pushed from the
feature branch head.

## Procedure

1. Agree the number. Bump `versionName` and `versionCode` in `gradle.properties` on the work branch.
2. Write the notes in English, for users, in `docs/releases/`. Template: `docs/releases/11.0.md`. Sections Changed,
   Added, Fixed, Notes, Downloads table. Say what people notice, where a new setting lives and its default, and why
   something is off by default. No class or module names. Fold the previews of a version into one changelog against the
   previous stable. Be exact about what was verified (emulator, rendered image, real device) and what was not.
3. Verify before anything is published (see `clio-work`): all PR checks green, the emulator renders looked at, the
   Mihon and Comix regression tests passing. They are a hard gate and are never weakened to get an APK.
4. UI work: ship a preview first and let the user test it. A fix after testing is the next preview number.
5. Merge the PR only on the user's word, with a merge commit.
6. Push the release branch. Wait for the "Release Build" run, then check: run succeeded, release is not a pre-release,
   `releases/latest` is the new tag, five APKs with checksums and `BUILD-INFO.txt` are attached, the source commit in
   `BUILD-INFO.txt` is the `devel` head, the certificate SHA256 is unchanged.
7. Report with the direct links to the arm64 APK (recommended), the universal APK and the release page.

## Mistakes already made, do not repeat

- **A published version cannot be repaired by pushing its branch again.** The workflow re-uploads the assets, but the
  tag stays on the first commit (preview 5 after a late fix). You cannot delete the release or tag. So finish the
  verification first. If something is wrong afterwards, ship the next number and tell the user what differs.
- Pushing a branch cancels runs that are still going (concurrency). Wait for the run you need, or rerun it with
  `gh api -X POST repos/madebycli/Clio/actions/runs/<id>/rerun-failed-jobs`.
- "The hosted runner lost communication with the server" is infrastructure, not a failing test. Rerun the job and say so.
- Release lint is diagnostic (about 20 errors and 450 warnings of old debt). The hard gates are the regression tests.
- A preview never sets "latest". Do not touch the `make_latest` logic.
