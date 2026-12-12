# Kototoro code in Clio

Clio's Mihon extension host and its Cloudflare handling come from
[Kototoro](https://github.com/Kototoro-app/Kototoro) (Apache-2.0, `docs/licenses/Kototoro-Apache-2.0.txt`). Kototoro
code reaches Clio in two ways.

## Vendored modules

Modules listed in `modules.txt` are copied verbatim from Kototoro and built as Gradle modules of Clio:

| Kototoro module | Gradle project | Contents |
|---|---|---|
| `core-cloudflare` | `:kototoro-cloudflare` | Off-screen Cloudflare solve rules, host single flight and cooldown, page state detection |

Their sources keep Kototoro's package (`org.skepsun.kototoro.*`) and are never edited in place. Clio's changes are
patches in `patches/`, applied in order on every update:

| Patch | Why |
|---|---|
| `0001-solve-coordinator-non-cancellable-release.patch` | A cancelled waiter must release its place in the host gate, or a solve that nobody waits for keeps running |
| `0002-no-retry-of-one-shot-bodies.patch` | A request whose body can be sent only once is not retried after a solve |

`build.gradle` of a vendored module belongs to Clio and is kept by the update.

## Ported files

Kototoro files that depend on Kototoro's app classes are ported by hand into Clio's packages. `ported-files.txt`
lists them with the Kototoro commit each was last ported from or reviewed against. `PORT-STATUS.md` shows which of
them changed upstream since then.

Differences that are deliberate and stay:

- `MihonMangaRepository`: Clio keeps every scanlator group as its own branch (the details screen decides how groups
  are merged), so Kototoro's scanlator branch rule is not used. Kototoro's chapters-only refresh needs a repository API
  Clio does not have.
- `CloudFlareInterceptor` (parser and novel sources): those sources keep Futon's resolver with the hidden solver
  activity and report a challenge at once; an off-screen solve first kept their lists loading for up to 30 seconds.
  Kototoro's strategy setting (Mihon, browser transport, manual) is not offered; extension requests always use the
  Mihon strategy, as Mihon does.
- `WebViewClearanceSolver`: Clio gives up after 15 seconds instead of Kototoro's 30, and skips a site that is open in
  a browser screen of the app (`OpenWebViewHosts`).
- `KotoInjektBridge` and `MihonRequestContext`: Kototoro's source address override (a custom base URL for an
  extension) is not ported yet. It writes the extension's `baseUrl` field by reflection and rewrites request hosts,
  so it needs its own tests on devices first.

## Updating

```
scripts/sync-kototoro.sh            # latest Kototoro release (highest vX.Y.Z tag)
scripts/sync-kototoro.sh v2.7.0     # a given tag or commit
```

The script replaces the vendored sources, applies the patches, adds a provenance header to every file, writes
`UPSTREAM` and regenerates `PORT-STATUS.md`. If a patch no longer applies, it stops and changes nothing: update the
patch against the new upstream file (without the two header lines) and run it again. Then build, run
`./gradlew :kototoro-cloudflare:test testDebugUnitTest`, and port what `PORT-STATUS.md` lists.

The workflow `Kototoro sync` (GitHub Actions, run by hand) does the same on a runner and opens a pull request when
anything changed. The pull request is reviewed and merged like any other.

When to run it: before each feature release, and when an extension source behind Cloudflare stops working. The
vendored module changes rarely; Kototoro's Cloudflare and Mihon fixes mostly land in the ported files, so the useful
part of a run is usually `PORT-STATUS.md`, and porting what it lists is manual work.
