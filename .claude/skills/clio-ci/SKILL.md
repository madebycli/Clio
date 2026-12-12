---
name: clio-ci
description: Use for Clio's GitHub Actions and GitHub API work - which workflows run on a PR, waiting for and reading check results, emulator tests and dock renders, rerunning failed jobs, changing workflows, and the gh REST commands that work in this environment.
---

# CI and GitHub

CI is the reference for whether a change works: it builds on clean runners with the release key and runs emulators.
Local builds are fast feedback only.

## Workflows

| Workflow | Runs on | Does |
|---|---|---|
| `pr-checks.yml` "PR checks" | Every PR into `devel` | Full unit suite with `:kototoro-cloudflare:test`, debug build, instrumented tests compile; signed optimized APKs verified by `scripts/verify-release-apks.sh` |
| `main-screen-android.yml` | PRs touching the dock, main screen, details or settings UI | Android 16 emulator tests of the dock and main screen; Android 14 renders of every dock style and option, the settings page, history views and the modern chapter dock |
| `database-android.yml` | PRs touching Room code, the cookie jar or their tests | Room and cookie jar tests on an Android 16 emulator |
| `release.yml` | Push of `release/*` or `preview/*` | Regression tests, signed APKs, verification, GitHub release (skill `clio-release`) |
| `kototoro-sync.yml` "Kototoro sync" | By hand | Runs `scripts/sync-kototoro.sh`, builds, opens a PR into `devel` and starts PR checks on it (a PR opened by the workflow token starts none itself) |
| `discord_notifications.yml`, `issue_moderator.yml` | Upstream workflows | Notifications and issue moderation |

All of them can be started by hand with `workflow_dispatch` except the release and upstream ones.

Several workflows build in a copy of the repository without `gradle/gradle-daemon-jvm.properties` and pass
`-Dorg.gradle.java.home`, so Gradle uses the runner's JDK. Builds retry when Maven Central answers 429.

## Renders

The `dock-render` job of `main-screen-android.yml` runs `.github/ci/dock-render.sh` on an emulator: it seeds a library,
sets the preferences for each configuration and stores screenshots, screen recordings and contact sheets. The results
are pushed to the branch `test/dock-render-pr-<PR number>` (replaced on every run), the emulator test results to
`test/dock-tests-pr-<PR number>`. `test/dock-render-v106` holds the reference renders of Clio 10.6 and is kept.

To look at them:

```bash
git fetch origin test/dock-render-pr-<n>
git worktree add /tmp/render FETCH_HEAD
```

Then open the PNGs (the contact sheets first) with the Read tool. Compare with the reference and with the previous
run. A new screen or state that should be checked visually goes into `dock-render.sh`.

## Reading results

```bash
gh api repos/madebycli/Clio/commits/<sha>/check-runs --jq '.check_runs[] | [.name, .status, .conclusion] | @tsv'
gh api repos/madebycli/Clio/actions/runs/<run>/jobs --jq '.jobs[] | [.name, .conclusion, .id] | @tsv'
gh api repos/madebycli/Clio/actions/jobs/<job>/logs | tail -200
```

- Wait for runs with a background loop that polls until the run is `completed`; do not chain sleeps.
- A failed test: read the JUnit summary in the job summary or the uploaded results, reproduce locally if possible.
- "The hosted runner lost communication with the server" and similar runner failures are infrastructure. Rerun:
  `gh api -X POST repos/madebycli/Clio/actions/runs/<run>/rerun-failed-jobs`, and mention it in the report.
- A new push to the branch cancels runs still in progress (concurrency groups). Push, then wait for the new run.

## gh in this environment

GraphQL is refused, so `gh pr ...`, `gh release list` and other porcelain commands fail. Use REST through `gh api`:

| Action | Command |
|---|---|
| Create a PR | `gh api repos/madebycli/Clio/pulls -f title=... -f head=<branch> -f base=devel -F draft=true -f body=...` |
| Draft to ready | `gh api -X POST repos/madebycli/Clio/pulls/<n>/ccr/ready_for_review` |
| Merge (on the user's OK) | `gh api -X PUT repos/madebycli/Clio/pulls/<n>/merge -f merge_method=merge -f sha=<head sha>` |
| Latest release | `gh api repos/madebycli/Clio/releases/latest --jq .tag_name` |

Deleting branches, and deleting or editing releases and tags, is not permitted for a cloud session (403).

## Changing workflows

- Keep one workflow per purpose. Extend an existing workflow before adding a new one.
- Workflow text and step names are English and describe what the step does now, not its history.
- A workflow change is verified by its run on the PR. Check that every job ran (not skipped by a `paths` filter) and
  did what it should.
