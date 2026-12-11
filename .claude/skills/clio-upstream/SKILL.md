---
name: clio-upstream
description: Use when a task involves the parent project AppFuton/Futon - checking for a new upstream release, an upstream update or fork sync, merging or porting upstream commits, resolving upstream conflicts. Also when Kototoro code is to be ported.
---

# Upstream updates

Clio follows AppFuton/Futon (`https://github.com/AppFuton/Futon`, branch `devel`) release by release. It takes a
whole stable upstream release at once, never single commits from upstream `devel` and never unreleased work. This
keeps every Clio version based on a tested upstream state and makes it clear which upstream version Clio contains.

## What counts as a stable upstream release

- A tag `vX.Y` (or `vX.Y.Z`) on AppFuton/Futon that is published as a normal release, not a pre-release.
- Not stable: `nightly-*` tags, pre-releases, branches, commits after the newest stable tag.

Upstream tags have the same names as Clio's own tags (both have a `v10.0`). Fetch them into their own namespace so
they cannot overwrite Clio's tags:

```bash
git remote add upstream https://github.com/AppFuton/Futon.git
git fetch upstream devel '+refs/tags/*:refs/upstream-tags/*' --no-tags
git for-each-ref refs/upstream-tags --sort=-creatordate --format='%(refname:short) %(objectname:short) %(creatordate:short)'
```

If the repository is attached to the session, `gh api repos/AppFuton/Futon/releases` shows which tags are pre-releases.

## Checking for an update

When asked whether there is something new upstream:

1. Find the newest stable upstream tag and whether Clio already contains it:
   `git merge-base --is-ancestor refs/upstream-tags/vX.Y origin/devel`.
2. If not, list what it brings: `git log --oneline --no-merges origin/devel..refs/upstream-tags/vX.Y`, grouped by area
   (UI, sources, novels, reader, build). Note what touches Clio's own work: the Mihon layer (`mihon/`), the dock and
   main screen, details and chapter dock, settings keys, the build files.
3. Report: the upstream version, number of commits, the main changes, the expected conflicts and the Clio version it
   would become (a stable upstream release is a new Clio major version). The user decides whether to take it.

## Taking an update

1. Branch `upstream/vX.Y` from `origin/devel`.
2. `git merge refs/upstream-tags/vX.Y` (a merge, not a rebase or cherry-picks, so the history shows which upstream
   release is in Clio).
3. Resolve conflicts so that both sides work:
   - Clio's features win where they replace an upstream feature (the dock options, the modern chapter dock, the Mihon
     network path). Upstream's fixes inside those files are kept.
   - Files Clio deleted on purpose stay deleted: `AGENTS.md`, `CI.md`, `.github/copilot-instructions.md`, and the
     upstream workflows Clio replaced (`debug.yml`, `nightly.yml`, `trigger-site-deploy.yml.dontuse`).
   - The application id, version and signing setup stay Clio's.
   - `CHANGELOG.md`: keep Clio's entries; the upstream changes are described in the next Clio entry.
4. Build and run the full unit suite; fix what the merge broke at its cause.
5. Open the PR, let CI and the renders run, then follow `clio-release`: version `X+1.0`, previews for testing, stable
   release on the user's OK. The release notes name the upstream version ("Based on AppFuton/Futon 10.0").

## Kototoro

`Kototoro-app/Kototoro` shares the lineage and is the model for some of Clio's UI and its Mihon layer. Code is copied
from it only when a task asks for that, in one of two ways (details in `third_party/kototoro/README.md`).

Vendored modules (`third_party/kototoro/modules.txt`, today `core-cloudflare` as Gradle project `:kototoro-cloudflare`)
are copied verbatim with their package and tests:

- Update them only with `scripts/sync-kototoro.sh [tag]`, locally or through the workflow "Kototoro sync" (by hand),
  which opens a PR.
- Never edit their sources. A Clio change is a patch in `third_party/kototoro/patches/`, made against the upstream file
  without the two header lines, and listed with its reason in the README.
- Their `build.gradle` belongs to Clio and is kept by the script.

Ported files depend on Kototoro's app classes and are adapted by hand into Clio's packages:

- Read the source at a fixed commit and copy values, formulas and animations as they are; adapt only names, imports,
  dependency injection, and Compose to Views where needed.
- Port its tests along with the code.
- Keep Kototoro's Apache-2.0 notice in a header of each copied or adapted file: the source path, the commit, and that
  it was modified (license text in `docs/licenses/Kototoro-Apache-2.0.txt`).
- A ported file of the Mihon host or its network path belongs in `third_party/kototoro/ported-files.txt` with the
  commit it was ported from or reviewed against. After porting or reviewing it, update that commit and run the sync
  script, so `PORT-STATUS.md` shows what is still open. Deliberate differences go in the README.

Run the sync before each feature release (X.Y) and when an extension source behind Cloudflare breaks. The vendored
module rarely changes; the fixes that matter usually show up as ported files in `PORT-STATUS.md`. Port those that
change behaviour (Cloudflare solving, cookies, user agent, Mihon loading) and tell the user what was taken and why;
skip refactors, and list what was left out on purpose in the README.
