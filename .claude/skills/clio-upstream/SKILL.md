---
name: clio-upstream
description: Use when a task touches upstream or reference repositories - AppFuton/Futon (the parent of this fork), Kototoro, "upstream sync", "Fork-Update", merging or porting upstream commits, or checking whether a new upstream update is worth taking. Defines how Clio takes upstream changes (only as deliberate, versioned updates).
---

# Upstream and fork updates

## Policy

- **No random or automatic upstream syncs and no standalone sync PRs.** Clio takes upstream changes only as a
  deliberate, specific update that ships as its own numbered version (11.0 is the December 2026 sync). Being "behind"
  on GitHub is not a reason to merge anything.
- **Looking is always allowed, merging is not.** On request, or when the user asks "is there something new upstream",
  fetch and report: which commits are new, what each does, how large it is, what it touches in Clio, risk, and a
  recommendation. The user decides what is taken and when.
- Clio is a fork with large downstream work: Mihon and Comix compatibility, chapter groups, the navigation dock in four
  styles, history views, the updates map, the modern chapter dock. Upstream code never overwrites that. Where upstream
  would change the Mihon or Comix path, limit or skip it.

## The repositories

- **Parent / "upstream":** `AppFuton/Futon`, branch `devel`. The last sync is recorded in the newest
  `docs/upstream-comix/APPFUTON-SYNC-<YYYY-MM>.md` (December 2026: merge-base `127c51d`, took `aa46248`, `4671fc9`,
  `ca1de3e`, `a75167d`; `586e4eb` Smart Resume was left open). Always recompute the merge-base, do not trust old notes.
- **Reference implementation:** `Kototoro-app/Kototoro`. Same lineage, broader Mihon layer, and the model for UI. When
  the user says "copy Kototoro", copy values, formulas and animations 1:1 and adapt only names, imports and DI. Port
  tests with it. Record the Kototoro source path and exact commit SHA in `.ai/context/STATE.md`. Kototoro is Apache-2.0,
  Clio GPL-3.0: keep the notices and mark modified copied files (details in `.ai/context/README.md`).

## Procedure for an update

1. `git remote add upstream https://github.com/AppFuton/Futon.git` if missing, fetch, `git merge-base origin/devel
   upstream/devel`, list the upstream commits since then.
2. Write `docs/upstream-comix/APPFUTON-SYNC-<YYYY-MM>.md` (German, like the December 2026 file): a table with number,
   upstream commit, content, size, status (übernommen / offen / abgelehnt), then one section per item with the
   Clio adjustments and risks.
3. Let the user decide per item or group. Write the decision and its date into the document.
4. Implement on one integration branch from `devel`, never on `devel` directly. Resolve conflicts so every downstream
   feature survives. Keep the Mihon client on its own path (`MihonNetworkHelper` does not use the shared
   `CloudFlareInterceptor` on purpose).
5. Verify as in `clio-work`, give the user a preview, then ship it through `clio-release` as the next version.
6. Update the sync document and `.ai/context/STATE.md` with the new merge-base and what is still open.
7. Never rebase or force-push `devel`. No new signing key.
