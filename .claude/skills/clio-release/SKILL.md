---
name: clio-release
description: Use for Clio versions and releases - choosing a version number, writing release notes and the changelog, publishing a preview build for testing, publishing a stable release, tag and branch names, what becomes "latest", BUILD-INFO and release verification.
---

# Releasing Clio

## The release model

- Work reaches users only as numbered releases. Each release is built by `.github/workflows/release.yml` when a
  `release/*` or `preview/*` branch is pushed.
- A preview is a test build for the user's phone. It is a GitHub pre-release, never "latest", and can be published
  without asking. It is the normal way to test anything visible.
- A stable release needs the user's OK. It is built from `devel` after the PR is merged (the merge also needs the OK).

## Version numbers

| Change | Version | Example |
|---|---|---|
| A new stable upstream release, or a large restructuring | Major | 11.0 → 12.0 |
| New features | Minor | 11.0 → 11.1 → 11.2 |
| Fixes only | Patch | 11.1 → 11.1.1 |

- When several changes ship together, the largest one decides. Pick the number yourself and give the reason in the
  report.
- `gradle.properties`: `versionName=X.Y` or `X.Y.Z`, `versionCode = MAJOR*10000 + MINOR*100 + PATCH` (11.0 = 110000,
  11.1.1 = 110101). Set the same values as fallbacks in `app/build.gradle`. The workflow fails on a mismatch with the
  branch name.
- Previews of a version carry that version's number; the preview number is only in the tag.

## What a push does

| Branch pushed | Tag | Notes file (must exist) | Published as |
|---|---|---|---|
| `preview/vX.Y-N` | `vX.Y-previewN` | `docs/releases/X.Y-previewN.md` | Pre-release "Clio X.Y preview N" |
| `release/vX.Y` | `vX.Y` | `docs/releases/X.Y.md` | Release "Clio X.Y", latest |

The workflow runs the regression tests, builds the signed optimized APKs (`Clio-X.Y-<abi>.apk` for universal,
arm64-v8a, armeabi-v7a, x86_64, x86, with `.sha256`), verifies them with `scripts/verify-release-apks.sh` and attaches
`BUILD-INFO.txt`.

A published tag cannot be moved, and a session cannot delete releases or tags. Pushing the same branch again replaces
the APKs but leaves the tag on the old commit. So verify before pushing; a mistake afterwards is fixed with the next
preview number or version.

## Release notes and changelog

Two texts per stable release, both English:

- `docs/releases/X.Y.md`: the GitHub release page. Template: `docs/releases/11.0.md`. Sections: a one-paragraph
  summary, Changed, Added, Fixed, Notes, Downloads table.
- `CHANGELOG.md`: a new `## X.Y` block with `Date: YYYY-MM-DD` and short sections (Main screen, Details, Reader,
  Novels, Sources, Extensions, Notes). The app shows this file from `devel`, so it is part of every release PR.

Style:

- Describe what users notice and where: the setting path, its default, why something is off by default.
- Neutral and technical. Describe the class of problem, not a named third-party extension or source: "Extensions
  that use the JavaScript runtime load their lists again", not "Extension X works again".
- No class or module names, no PR numbers, no conversation details or device owners.
- A stable release lists the changes since the last stable release; previews are folded in.
- Mention verification only for what was done (for example "emulator tests of every dock style"). Do not list tests
  that did not happen.
- Preview notes (`X.Y-previewN.md`): a section "New in preview N" on top with what changed and what to test,
  followed by the sections of the earlier previews of that version (template: `docs/releases/11.0-preview5.md`).

## Procedure: preview

1. On the PR branch: version in `gradle.properties` and `app/build.gradle` if not done yet, notes file
   `docs/releases/X.Y-previewN.md`. Commit and push the branch.
2. Wait until the PR checks are green and the renders look right.
3. `git push origin HEAD:refs/heads/preview/vX.Y-N`
4. Watch the "Release Build" run. Check the release: pre-release, five APKs with checksums, `BUILD-INFO.txt` with the
   right source commit.
5. Send the user the link to the arm64-v8a APK and the release page, and say what to test.

## Procedure: stable

0. For a feature release (X.Y): the Kototoro check of skill `clio-upstream` is done, and what it brought is in the PR.
1. The user said the version is good. The PR contains the version, `docs/releases/X.Y.md` and the `CHANGELOG.md`
   entry.
2. Merge the PR on the user's OK (merge commit).
3. `git fetch origin devel && git push origin origin/devel:refs/heads/release/vX.Y`
4. Check: run succeeded, the release is not a pre-release, `gh api repos/madebycli/Clio/releases/latest` shows the new
   tag, five APKs, checksums and `BUILD-INFO.txt` with the `devel` head as source, certificate unchanged.
5. Clean up (skill `clio-work`, step 7) and report with links.

## Fixed values

- Application id `io.github.madebycli.futon.mihonfix` and the signing key never change (`docs/release-signing.md`).
- The workflow decides prerelease and latest from the branch name; do not change that logic.
