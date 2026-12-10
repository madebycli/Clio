---
name: clio-work
description: Use at the start of any Clio coding, review or CI task - how we work on this repo - language and status reporting, branches and PRs, what needs explicit approval, how a change counts as verified (CI, emulator renders), gh and CI quirks, where documentation lives.
---

# Working on Clio

## With the user

- Answer in **German**. Say **how many percent are done** in every status message. Code, commits, PR text and release
  notes are English.
- Work autonomously inside the task and report outcomes honestly: failing checks with the reason, skipped steps as
  skipped, finished and verified work plainly.
- Ask before: merging a PR, publishing a release or preview that was not requested, closing or deleting PRs and
  branches, changing the signing setup. Leave PRs and branches that do not belong to the task alone (for example an
  old Mihon PR when the task is an update). "Clean up" means the user named what to clean.

## Branches, commits, PRs

- Work on a branch from `devel` (`feat/...`, `fix/...`, `docs/...`; a cloud session may name its own). Never commit to
  `devel` directly. A PR targets `devel` and starts as a draft. Do not open a PR unless asked.
- Conventional commits (`feat(scope):`, `fix(scope):`, `docs:`, `ci:`), English, with the attribution trailer the
  session requires.
- When the user hands UI work over: copy the reference (Kototoro) 1:1 first, adapt second, and look at the result.

## What counts as verified

- A green unit test never overrules a real device or emulator failure. Seeing is verifying: open the screenshots.
- CI is the authority. The checks on a PR: **Full PR review gates** (full unit suite, debug build, instrumented
  compilation), **Debug Build (PR)**, **Mihon Fix Signed Test Build** (Mihon and Comix regressions, a hard gate),
  **Main screen Android regression**.
- The main-screen workflow starts an emulator (Android 14 and 16), seeds a library with
  `.github/ci/dock-render.sh`, takes screenshots and videos of the main screen and the details dock, and pushes them to
  the branch `test/dock-render-<sha7>`. The reference of Clio 10.6 is `test/dock-render-v106`. Fetch that branch, read the
  PNGs, compare with the reference, and only then say the UI is right. If the seed data cannot show a state (for example
  scrolling needs long details), extend the seed in the script instead of reporting "probably fine".
- A local compile is optional and fast feedback only (`./gradlew :app:compileDebugKotlin` with the Android SDK). It does
  not replace CI.

## `gh` and CI quirks

- GraphQL is refused. `gh pr ...` and `gh release list` fail. Use `gh api` with REST paths
  (`repos/madebycli/Clio/...`). Draft to ready: `gh api -X POST repos/madebycli/Clio/pulls/<n>/ccr/ready_for_review`.
  Merge: `gh api -X PUT repos/madebycli/Clio/pulls/<n>/merge -f merge_method=merge -f sha=<head>`.
- Checks of a commit: `gh api repos/madebycli/Clio/commits/<sha>/check-runs`. Waiting: a background loop that polls
  until `completed`, not chained `sleep` calls.
- A new push cancels the runs still going. Rerun failed jobs after infrastructure failures, investigate real ones.
- The repository was renamed (Futon-MihonFIx to Clio); the old URL redirects. Package ids, Kotlin packages, the signing
  key and release file names stay as they are.

## Documentation

- `docs/releases/` release notes (English). `docs/upstream-comix/` upstream comparisons and validation (German).
  `docs/pr-reviews/` reviews of ported PRs. `.ai/context/STATE.md` and `graph.yaml` are the handoff state for the Mihon
  compatibility work, update them after a release or an upstream sync. `.ai/CONTEXT.md` routes to the central
  `madebycli/master-context` repository.
- Keep `AGENTS.md` truthful: it is the first thing a new session reads. Release status belongs in one short block at the
  top, not in a growing history.
- Skills and `CLAUDE.md` describe how we work. When a rule changes (the user says "from now on ..."), change the skill in
  the same run.
