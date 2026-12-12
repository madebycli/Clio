# Changelog

All notable changes to this project are documented in this file.

The format is based on "Keep a Changelog" and follows semantic versioning where possible.

## 12.0
Date: 2026-12-12

Based on AppFuton/Futon 10.0, together with the features of the 11.1 previews.

### From Futon 10.0
- Sync is end-to-end encrypted: a master password that never leaves the device, a recovery key and kit to export,
  vault snapshots to upload and restore, a master password change, a choice when another device changed the data
  first, and an optional lock-screen or biometric confirmation for these actions. The old account-based sync is
  removed, so sync needs a new sign-in.
- Smart resume: "Wait for chapter updates" is replaced by "Chapter update timeout" (Settings > Reader, 15 seconds by
  default, 1 to 120). When the check for new chapters takes longer, the reader continues with the chapters it knows
  and says so.
- The setup popup of the first start is now the last page of the onboarding.
- History views no longer redraw when their content did not change.
- Home screen shortcuts update less often and no longer cancel each other.
- The novel reader no longer crashes when its text settings come back from a backup in another format.
- Built-in sources use the updated Kotatsu parsers library.
- Updated translations. The smart resume settings are also in German now.

### Statistics
- New statistics screen (Settings > Services > Reading statistics, or the History menu): total reading time, active
  days, sessions, titles and the current streak for all time (the default), three months, a month, a week or a day,
  for all content, manga or novels, and for chosen categories. Cards for the daily activity, the reading times by
  hour, the time by content type, the genres and the most read titles.
- All reading time recorded since statistics were turned on is used. Overlapping sessions count once, and time is
  split into the local days and hours it was spent in.
- Reading record of a title (details menu > Reading record): total time, sessions, reading days, progress, time per
  session, the activity of the last 90 days and the last 30 sessions.

### Main screen
- History tab: a statistics card with the reading of the last 7 days above the list (Settings > Appearance > History >
  Statistics card, with a preview). Shown only while reading statistics are on. Background: blurred cover (default),
  theme colour or no tile; size: Normal (default) or Bar. The shelf and wheel views show it as a bar.
- New navigation bar style "Compact" (Settings > Appearance > Navigation bar): Futon 10.0's Beside look, a slim bar
  over the full width with icons only, a pill behind the selected icon and a round Continue button as tall as the bar
  beside it. Its Continue button has its own settings: on the right instead of the left, the cover of the last manga,
  and the read icon of the Floating style instead of the play icon (all off by default). Floating stays the default.
- "Show Continue" (Settings > Appearance > Navigation bar > Continue): on History only or on every main screen, for
  every style. With History only, Continue leaves on the other tabs and the bar takes its room. Until now the cover in
  the Continue button also showed it on every screen; whoever had the cover on keeps Continue on every screen.
- A tab of the large preview in the navigation bar settings can be tapped, to see where Continue shows.
- "Compact category tabs" (Settings > Appearance > Main screen, off by default): the category tabs of Favorites sit
  right under the search bar, without the search bar's margin between them.

### Novels
- The novel reader and the PDF reader record reading time for the statistics. The PDF reader records time only, no
  pages.

### Sources
- "Sources & extensions": one screen with the tabs Sources, Mihon and Kotatsu replaces the source manager, the
  extension manager and the source catalog. It opens from the Catalog / Manage button of the Explore tab (Sources tab)
  and from Settings > Manga sources.
- Sources tab: drag to sort, pin, move to the top, shortcut, settings and disable. The sources of a multi-language
  Mihon extension are one row that opens. Filters for language, type and origin.
- While manga and novel sources are both enabled, the Sources tab lists them in two sections, Manga and Novel, each
  sorted on its own, as each app mode shows only its own sources.
- Kotatsu tab: the built-in manga and novel sources that are not enabled yet, by language, with filters for language,
  type and new sources. Source presets are edited here.
- The menu of a source's list has "Clear cookies" for that source: it signs out of the site and renews its Cloudflare
  check, then loads the list again.
- "Solve Cloudflare checks automatically" (Settings > Manga sources > Network, before under Storage and network, off
  by default): when the background check needs a person, for example a checkbox, the check opens by itself after
  about 8 seconds instead of after 20 seconds and more.
- The in-app browser has "Refresh" and "Clear cookies of this site" in its menu.
- "Solve" opens the Cloudflare check in the in-app browser, as Kototoro does: the rejected verification cookie is
  removed first, and the browser closes as soon as the site issues a new one.
- Every page of the in-app browser uses the user agent the app sends (the source's, the custom one from the
  settings, or the default). Pages opened without a source, such as "Open in browser" from an error, used the
  WebView's own agent: Cloudflare bound the check passed there to that agent, so the source kept asking for the check
  while the browser showed the site without one.
- Pages in the in-app browser and the Cloudflare check no longer wait for the main thread on every request they make
  while the ad blocker is off.

### Extensions
- Mihon tab: updates, installed, failed and available extensions by language; install, update, uninstall, and a switch
  for each source of an extension. "Update all" opens one system installer after the other.
- Repositories are added after a confirmation with name, link and signing key, also from repository links.
- The Mihon tab shows the number of updates right after its title. Install, update and add are icon buttons; the
  repositories open from the menu, and the list names them only while one of them cannot be reached.
- Filters with many choices (languages) have a search field.
- Names and section headers in right-to-left scripts start at the same edge as all other rows.
- Cloudflare verifications of extension sources renew: the old verification cookie is removed under every domain it
  can be stored for, so a new verification no longer runs against the rejected one. Clearing the cookies of a source
  removes them the same way.
- When the automatic verification cannot pass, for example a checkbox that needs a person, the source offers "Solve"
  every time instead of reporting it as blocked from the second attempt on.
- "Solve Cloudflare/Captcha in WebView" in the menu of an extension source is now "Open in WebView". It opens the
  site with the user agent the extension sends, so the check solved there lets the extension in (Cloudflare binds it
  to the agent).
- The automatic verification follows Kototoro 2.6.5: laid out at screen size, it watches the challenge page, stops
  early on a block or a checkbox, follows the proxy settings and "Ignore SSL errors", and recognises Cloudflare
  challenge pages in more cases. It gives up after 15 seconds instead of 30, so "Solve" appears sooner, and it does
  not run while the same site is open in the in-app browser or the Cloudflare check.
- Explore: the update button of the list view is an icon. In the grid view the tiles no longer name their origin; a
  source with an update shows a tint with the update icon, and a tap asks whether to update, open it without updating
  or be reminded later (the question then stays away for 6 hours).

### Settings
- "Enable all manga sources" is now "Enable all built-in sources": it applies to the built-in sources only.
- Settings > Manga sources > Network: "Default user agent" for sources that do not set their own (System WebView by
  default, Chrome or Firefox for Android, Chrome for Windows, Firefox for Linux, or custom, which starts from the
  agent in use to be edited) and "Clear cookies" for all sources.
- The gap slider of the modern chapter dock no longer leaves a large empty space in the Appearance settings.

## 11.0
Date: 2026-12-04

### Main screen
- One navigation dock with four styles: Floating, Cushion, Merged and Classic, under Settings > Appearance >
  Navigation bar, with a live preview. Each style keeps its own size, corners, gaps, opacity, highlight, accent colour
  and Continue button options. The former Beside style is the Floating style across the full width.
- The Floating style is the former floating bar: centred with the Continue button, a sliding highlight, drag to
  select, and the label beside the icon on a capsule that does not change the bar's size.
- New "Press effect" switch for the Floating style.
- History views: Recent, Calendar, Shelf and Wheel (Settings > Appearance > History).
- The Updates screen can show new chapters as a map of tiles, grouped by source or genre.
- Manga / novel mode: the switcher can be hidden, and novel mode has its own empty texts and search hints.

### Details
- Modern chapter dock (Settings > Appearance > Details, off by default): two floating pills replace the tabs and the
  read button. Pulling them up opens the chapter list as a card; the gap is adjustable from 0 to 32 dp.
- The dock shrinks to the open tab and the Continue icon while the details scroll down.

### Novels
- Six new novel sources: NovelRoll, Light Novel World, NovelNuku, LuNovel, ScrollersPub and KatNovels.
- The novel reader keeps its position within a chapter and shows the correct overall progress.

### Sources
- Cloudflare and DDoS-Guard challenges of built-in and novel sources are recognised in more cases.

### Notes
- The settings "Full width" and "Raised bar" of the former floating bar are replaced by the dock styles.
- Fixes the start-up crash of the 10.7 preview. Going back to 10.6 requires an uninstall.

## 10.6
Date: 2026-11-29

### Extensions
- Extensions that run JavaScript through the runtime Mihon provides work again; before, their lists failed with
  "Failed resolution of: Lapp/cash/quickjs/QuickJs;". Clio now ships that runtime alongside its own.

## 10.5
Date: 2026-11-25

### Details and reader
- Scrolling into the next chapter no longer waits for the details to finish updating. Some extensions take minutes
  for a long chapter list; the next chapter loads right away, and "Loading" only shows while a chapter loads.
- Switching chapters no longer cancels the update of the details, and an update no longer moves the reader back to
  the position it was opened at.

### Downloads
- A downloaded copy of a chapter is the one listed and read when several groups have the same chapter. It keeps its
  download mark and opens from the device, instead of a newer upload from another group being loaded from the source.

### Explore
- Extension updates stay visible in Explore after the app restarts, and the source list is built again once the
  extensions are loaded.

## 10.4
Date: 2026-11-21

### Details
- The download button is back in the top bar. The update indicator sits right next to it instead of taking its
  place.

### Downloads
- The download dialog uses the chapters shown on the details screen, so all options (a branch, the first chapters,
  the next unread chapters) are available right away while the details update.
- "Whole manga" with "start now" begins at once, even before any chapters are known.

## 10.3
Date: 2026-11-21

### Details
- The description and chapters you already know stay on screen while they are updated from the source; the new
  data replaces them seamlessly. With extensions, the description and info show up before a long chapter list has
  finished loading.
- While the details update in the background, a small spinner in the top bar next to the download button shows it.
  The pull-to-refresh circle only appears when you pull, and the large spinner in the chapter list only when no
  chapters are known yet.

### Downloads
- The download dialog opens with the chapters already known instead of waiting for the source; when the update
  arrives, the list is refreshed and your choices are kept.
- Downloads no longer reload the details when the chapters are already known.

## 10.2
Date: 2026-11-20

### Extensions
- Fixed a crash when an extension's background work was cancelled, for example when you opened a manga while the
  check for new chapters was running. Newer extensions use a newer version of a shared library than Clio did; Clio
  now ships a version that works with both older and newer extensions.

## 10.1
Date: 2026-11-20

### Extensions
- A manga you open loads right away, also while the check for new chapters runs in the background. Before, extensions
  that read chapter lists through a built-in web page (one title at a time) could keep the details screen on its
  loading indicator for minutes, without description or chapters, while the check worked through other titles.
- The check for new chapters goes through the titles of each extension one at a time, as Mihon does; built-in sources
  are unchanged.

## 10.0
Date: 2026-11-20

### Main screen
- Tabs stay loaded: switching between History, Favourites, Explore and the other sections shows the content at once,
  with the scroll position kept, instead of loading it again.
- Switching tabs fades the old page out before the new one fades in, without overlap.
- New floating navigation bar (optional): a rounded bar above the content with a shadow, fixed tab widths and a short
  selection animation. Labels: none, all, only the selected section, or beside the selected icon.
- Round continue button with the cover of the last read manga, next to the bar (optional).
- New floating top bar (optional): lists scroll behind the search bar and the Favourites category tabs, which float
  as rounded bars with a shadow. The category tabs stop below the status bar.
- The search bar never stays halfway: once you let go, a partly shown bar opens fully, and the content stays in place
  while it does. It behaves the same on every tab.
- The last item of a list can always be scrolled above the navigation bar.

### Settings
- Appearance → Main screen: label mode, highlight of the selected section, accent color, opacity, floating bar with
  full width, height, corner radius and distance from the edge, height of the docked bar, raised docked bar, round
  continue button and floating top bar. Options that do not apply to the current design are hidden.
- The previous "Show labels" setting is migrated automatically; backups include all new settings.
- Changing a bar setting rebuilds the main screen cleanly instead of restyling it in place.

### Downloads
- Release APKs per ABI (arm64-v8a, armeabi-v7a, x86_64, x86) and a universal APK. The separate legacy update APK is
  no longer published.

## 9.11.1
Date: 2026-11-19

### Mihon extensions
- A source of an extension that was restored before the extension scan finished is no longer shown as "not supported" in its settings, and its icon is the extension's icon instead of a white square. Filter chips of Mihon sources show the source name.
- Chapters of extensions that read the list through a WebView (Comix) load more reliably: opening the same manga again joins the running load instead of failing, and a list the extension stopped reading early is read again.

### Explore
- The sources are a list by default (an existing choice of the grid is kept).
- In the list, a source whose Mihon extension has an update shows an update button at the right edge of its row.

## 9.11.0
Date: 2026-11-18

### Sources
- Sources you disabled stay disabled after a restart, a rescan or an extension update. Default sources are only
  chosen on a fresh install. This was a behaviour of the Futon upstream, now fixed here.
- Source management shows loading, empty and error states with a retry or catalogue action instead of a blank screen.
- Source lists mark each source as "Built-in" or "Mihon extension".

### Chapters
- Group headings use the theme accent; chapters without a group name no longer produce empty headings.
- Complementary Mihon groups stay selectable when "Merge chapter groups" is off and merge into one reading order when it is on.
- The Pages, Chapters and Bookmarks tabs stay visible after menu changes and searches.
- German translations for the merge controls.

### Mihon extensions
- Startup check for updates of installed extensions (throttled to every 12 hours). Optional notification, offered in
  the onboarding and in the extension manager menu. Updates are never installed automatically.

### Clio
- The welcome screen and the Android 12+ splash use the Clio mark; About reads "formerly Futon MihonFix".

## 9.10.0
Date: 2026-11-17

### Clio
- The app is now called **Clio** (formerly Futon MihonFix), with a new launcher icon, About page entry and README.
- Technical identity is unchanged: both package IDs, the release certificate, sync accounts and the update path.

### Chapters
- Chapter groups are shown as one list exactly like Kototoro: headers only where the volume or group changes,
  repeated chapters appear once, with a "Merge chapter groups" switch in the chapters menu and in the settings (on by default).
- The former Comix-only rule is removed.

### Descriptions
- Source descriptions (Mihon/Keiyoushi extensions) render Markdown: bold, italic, lists, quotes and links; only http(s) links are clickable.
- The description no longer scrolls or jumps by itself when it is expanded or collapsed.

### Mihon extensions and Cloudflare
- Updated to the current Kototoro: shared Cloudflare solve-and-retry per host, safer diagnostics logging,
  race-safe extension runtime, correct page indexes for chapters that repeat the first image.

### AppFuton upstream
- Merge of AppFuton/Futon 127c51d (45 commits): double-page reader rework, JPEG XL, E-Ink flash, source presets,
  library pinning and filters, source replacement and alternatives, tracker and download fixes, custom themes.
- Database migration 30 to 31: after the update the app cannot go back to 9.9.0 without losing data.

## 9.9.0
Date: 2026-10-24

### Installation
- Add a separately installable Futon MihonFix APK with its own package, sync providers and account type.
- Keep the legacy package APK for in-place updates of existing repository-key installations.
- Both APKs use the existing repository release certificate.

### AppFuton upstream 9.9
- Integrate both upstream commits through 9162c49a380029365cc53283daa766c1f78b6e5d.
- Light Novel reading mode, online novel sources, local EPUB/PDF import and PDF reader.
- Home screen mode indicator, fonts and onboarding walkthrough.
- Update built-in parsers to dc223c3d80 and retain downstream Mihon/Comix compatibility.

## 9.8.5
Date: 2026-10-13

### Upstream integration
- Merged all six AppFuton/Futon commits through 5d2206a (upstream release 9.8.2).
- Preserve newer saved reading progress during metadata recalculation.
- Add opt-in smart resume and restore cross-chapter prefetch behavior.
- Update built-in parsers to b3c0000245 and Android SDK setup actions to v4.
- Keep the downstream Mihon/Keiyoushi ABI, snapshot, network and external Comix fixes.
- Adapt smart resume to the continuous external Comix chapter list.

## 9.8.4
Date: 2026-10-13

### Fixes
- External Comix chapters with unique chapter numbers now form one continuous list without scanlator tabs.
- Preserve group views for duplicate or uncertain chapter numbers; no upload is removed by Futon.
- Keep reader navigation, resume, download indicators and progress consistent with the combined list.
- Preserve extension-selected HTTP headers and unwrap nested Mihon interactive/Cloudflare errors.

### Validation
- Focused compatibility and Comix regression tests, debug build and optimized signed release gates.
- Real-device retest of 9.8.4 remains pending.

## 9.8.3
Date: 2026-09-01

### Highlights
- Reliable Mihon/Keiyoushi compatibility for the current 1.6 extension host API
- Durable Mihon manga and chapter metadata across repository recreation and app restarts
- Repository release-key signing for production GitHub releases

### Fixes
- Fixed Mihon default OkHttp interceptor ordering and host Brotli/Zstd runtime compatibility
- Fixed modern and legacy `Source` / `HttpSource` ABI compatibility, including combined manga updates and current chapter/page APIs
- Fixed dynamic serializer/default-method ABI failures by aligning the host baseline to Android API 26
- Fixed chapter snapshot loss between repository instances and after process restart
- Fixed restore ordering where modern model setters could overwrite independently persisted legacy values
- Improved extension repository failure isolation, metadata handling, preference compatibility and fallback version parsing

### Maintenance
- Added focused Mihon regression coverage, optimized R8 runtime ABI verification and release signature verification
- Hardened the tag release workflow to publish a named APK and SHA-256 checksum only after release gates pass

## 9.8.2
Date: 2026-10-03

### Highlights
* Fix saved reading progress reverting to an earlier page.
* Add opt-in smart resume for newly available chapters.
* Fix loading pauses between chapters when preloading is enabled.

### Maintenance
- Updated parsers and dependencies

## 9.8.1
Date: 2026-08-16

### Highlights
- New mihon source settings feature
- Support for multiple extension repo
- Support for .pb files in extension manager

### Fixes
- Fixed extension manager updates error

### Maintenance
- Updated parsers and dependencies

## 9.8
Date: 2026-07-18

### Highlights
- Tag blacklisting in search
- Download queue
- Smart Downloads
- Chapter deletion from downloads menu

### Fixes
- Fixed downloads from imported sources not working

### Maintenance
- Updated parsers and dependencies

---

## 9.7.1
Date: 2026-06-30

### Highlights
- Mihon sources usability improved
- Performance improvements
- added option to add bulk manga to favorites
- added merge option for backup restoration
- Added an Easter egg :O
### Fixes
- Fixed the bug where Mihon sources could not be unpinned or disabled and stayed permanently pinned. Now they work the same as any other source.
- Fixed a bug where downloaded manga won't be used instead manga is fetched all times. Now if local manga present, the local manga will be used.
- hide spinner on main-frame load errors in BrowserClient
- Fix app crashes on android 6

### Maintenance
- Updated parsers and dependencies

---

## 9.7
Date: 2026-04-27

### Highlights
- Added Tachiyomi keiyoushi extension compatibility!
- Updated adaptive icon with new monochrome layer and fixed transparency
- New Futon splash icon
- Recent manga can now be shown in the shelf widget
- Added extension downloader activity with search functionality
- Small UI changes (hide navigation bar labels by default, manga details panel background)

### Fixes
- Fixed adaptive icon and splash screen

### Maintenance
- Updated parsers

---
## v9.6.14
Date: 2026-03-23

### Highlights
- Moved to Kotatsu-Redo parsers thanks to the Kotatsu-Redo dev.
- Fixed SSL errors.
- New website landing page.
- Fixed update checker.

### Fixes
- Fixed Reproducible builds issue.

---
## v9.6.13
Date: 2026-03-17

### Highlights
- Made Crash Analytics opt-in only, disabled by default.

### Fixes
- Fixed Build Fail due to missing Sentry auth token.

---

## v9.6.12
Date: 2026-03-12

### Highlights
- Added opt-in crash analytics (Sentry) — disabled by default, can be enabled in Settings.

### Maintenance
- Parser upgrades and dependency/maintenance updates.

---

## v9.6.11
Date: 2026-02-27

### Highlights
- Added 'Reading' quick filter (#30).
- Disabled empty sources in search results by default.

### Fixes
- Resolved chapter progress display issue (#28).
- Refactored coroutine jobs to use IO dispatchers instead of Default.
- Various internal bug fixes and performance tweaks.

### Maintenance
- Parser upgrades and dependency/maintenance updates.
- Documentation updates / refactoring.

---

## v9.6.10
Date: 2026-01-02

### Highlights
- Resource cleanup and translation fixes.

### Fixes
- Removed noisy resource tags and warnings that appeared during builds.
- Updated a number of translation summaries to improve localization clarity.

### Maintenance
- Small dependency and resource tidy-ups.

---

## v9.6.9
Date: 2025-12-31

### Highlights
- Parser upgrade and stability improvements.

### Fixes
- Bumped futon-parsers to a newer revision to address multiple source parsing issues.
- Small compatibility fixes and stability improvements related to the parser upgrade.

---

## v9.6.8
Date: 2025-12-30

### Highlights
- Packaging and version alignment.

### Fixes
- Updated AndroidManifest versionName and versionCode to align with build tooling.
- Minor packaging fixes to ensure release artifacts are consistent across CI.

---

## v9.6.7
Date: 2025-12-29

### Highlights
- Stability fixes and minor packaging updates.

### Fixes
- Integrated several small bugfix PRs and packaging tweaks.

---

## v9.6.6
Date: 2025-12-27

### Highlights
- Build and tooling maintenance.

### Fixes
- Small build system and tooling fixes to improve CI and local builds.

---

## v9.6.5
Date: 2025-12-27

### Highlights
- Build file updates and minor fixes.

### Fixes
- Corrected build-time issues affecting release generation.

---

## v9.6.4
Date: 2025-12-24

### Highlights
- Hotfix: build/syntax correction.

### Fixes
- Emergency fix to resolve a build-syntax error that blocked releases.

---

## v9.6.3
Date: 2025-12-23

### Highlights
- Downloads UX and wording updates.

### Fixes
- Added/clarified downloads disclaimer and related wording shown to users.
- Small UX improvements around downloads and offline content handling.

---

## v9.6.2
Date: 2025-12-22

### Highlights
- EventFlow reliability improvements.

### Fixes
- Replaced generic event handling with observeEvent for EventFlow to prevent missed or duplicate events.

---

## v9.6.1
Date: 2025-12-22

### Highlights
- Rebrand to Futon; packaging and translation updates.

### Fixes
- Rebranded app resources and package names (Kotatsu → Futon); updated icons and assets.
- Fixed IzzyOnDroid / F-Droid packaging issues; applied release workflow permission fixes.
- Parser and dependency updates, and a large set of translations from Weblate.
- Multiple crash fixes, UI tweaks, and reader improvements.

---

## v9.6
Date: 2025-12-21

### Highlights
- Major 9.6 milestone: UI, downloads, and CI improvements.

### Fixes
- Introduced Downloads UI and multiple usability improvements across the reader and settings.
- Significant CI and build workflow enhancements to stabilize releases.

---

## v9.5
Date: 2025-12-11

### Highlights
- Added Downloads viewer and UX improvements.

### Fixes
- New Downloads button and viewer to manage downloaded manga.
- Various UI and behavior fixes; parser maintenance and translation updates.
