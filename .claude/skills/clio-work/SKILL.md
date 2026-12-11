---
name: clio-work
description: Use for implementing a feature, a fix or a change in Clio - from understanding the task through branch, code, tests, pull request, preview build for testing, and cleanup after the merge. Also for reviewing a PR or investigating a bug report.
---

# Working on a feature or a fix

The goal is a change that solves the actual problem, is verified the way the user will experience it, and leaves the
repository tidy.

## 1. Understand the task

- Read the code involved before deciding anything. Reproduce a bug where possible: a failing unit test, an emulator
  test, or a render that shows it.
- Find the cause. A bug report describes a symptom; the fix belongs where the cause is. If only a workaround is
  possible (for example the cause is in an extension or in Android), explain why and ask before building it.
- For UI, look at the current state first (skill `clio-design`): the renders of the last PR, or a new render. Do not
  assume what a screen looks like from the layout code.
- When the task names a reference ("like Kototoro"), read the reference source at a fixed commit, not from memory.
- Ask when the task leaves a real decision open (behaviour, default value, scope). Do not ask about things the code or
  these rules answer.

## 2. Branch

- Branch from the current `origin/devel`: `feat/<topic>`, `fix/<topic>`, `docs/<topic>`, `ci/<topic>`. A cloud session
  may use the branch name it was given.
- One topic per branch. Unrelated findings become a note in the report, not part of the diff.

## 3. Implement

- Keep the change as small as the solution allows and follow the code around it (`.claude/rules/kotlin.md`).
- Upstream files stay recognisable: change what the feature needs, not formatting or names, so the next upstream
  update merges cleanly.
- New settings keep today's behaviour by default and are migrated when renamed.
- Add or adjust tests with the change: unit tests for logic, emulator tests for views and Room.
- User-visible strings go to `res/values/strings.xml` in English; translations come through Weblate.

## 4. Verify

- Locally where it is fast: compile, the affected unit tests.
- Push and let CI run (skill `clio-ci`). All checks green before the PR leaves draft.
- UI: open the render PNGs of the PR and compare them with the previous state. Every style and option the change
  touches must have been seen. If the render script cannot show the state, extend `.github/ci/dock-render.sh`.
- Do not weaken, skip or delete a test to get green. A failing test is either a real bug or a wrong test; decide
  which and say so.

## 5. Pull request

- Open a draft PR into `devel` when the work is pushed. Title in conventional style
  (`feat(details): ...`, `fix(mihon): ...`).
- Body: what changes for the user, the cause (for a fix), how it was verified (tests, renders, which emulator), and
  anything left open. Technical and neutral: no conversation details, no device owner, no personal context.
- Mark it ready when CI is green. Merging needs the user's OK; then merge with a merge commit.

## 6. Test on a phone through a preview

The user tests on a real phone with a preview release, published from the PR branch (skill `clio-release`). Previews
need no approval. After feedback, fix on the same branch and publish the next preview number. When the user is happy
("ist gut", "passt"), the PR can be merged on their OK and the stable release follows.

## 7. Clean up after the merge

- The merged branch and the PR's render branches `test/dock-render-pr-<n>` and `test/dock-tests-pr-<n>` are no
  longer needed. Cloud sessions cannot delete branches (the GitHub proxy refuses it), so list them in the report with
  a ready `git push origin --delete ...` command for the user.
- Keep: `devel`, `release/*`, branches of unfinished work, and `test/dock-render-v106` (the render reference).
- Preview branches (`preview/*`) can go once the stable version is out; the tags keep the code.

## Report

End with a short report to the user: what changed, how it was verified (with links to the PR, the run and the
renders), what is open, and what needs their decision.
