# AppFuton-Sync Dezember 2026: Unterschiede und Plan

Stand: 2026-12-02. Vergleich `origin/devel` (134722e, Clio 10.6) mit `upstream/devel` (AppFuton/Futon 4671fc9).
Letzter gemeinsamer Stand (Merge-Base): 127c51d (7. Nov. 2026, bereits in Clio).

Upstream hat seitdem 6 Commits, davon 5 inhaltliche Änderungen (9a588af ist nur der Merge von 586e4eb).
Clio hat seitdem 186 eigene Commits.

## Übersicht

| # | Upstream-Commit | Inhalt | Umfang | Status im Branch |
|---|---|---|---|---|
| 1 | aa46248 (#154) | Novel-Reader: Lesefortschritt und Scrollposition | 3 Dateien | **übernommen** |
| 2 | 4671fc9 (#155) | 6 neue Novel-Quellen, Cloudflare-Erkennung, Parser-Robustheit | 24 Dateien | **übernommen**, Cloudflare-Teil auf Futon-/Novel-Quellen begrenzt |
| 3 | 586e4eb (#146) | Smart Resume wartet immer auf Kapitel-Updates (mit Timeout) | 13 Dateien | **offen**, Entscheidung nötig |
| 4 | ca1de3e (#150) | Manga/Novel-Modus: Reset nach Update, Umschalter abschaltbar | 14 Dateien | **offen**, UI-Entscheidung |
| 5 | a75167d (#142) | UI-Umbau: Verlauf-Tab, Updates-Map, Navigations-Dock | 96 Dateien, +6884 Zeilen | **offen**, UI-Planung |

## 1. Novel-Reader-Fortschritt (aa46248), übernommen

- Detailseite zeigt bei Novels den Gesamtfortschritt statt der Scrollposition im Kapitel (vorher z. B. 85 % bei Kapitel 1 von 1000).
- Kapitelwechsel überschreibt die gespeicherte Scrollposition nicht mehr mit 0.
- Beim Wiederöffnen springt der Reader an die gespeicherte Position im Kapitel.
- `ProgressUpdateUseCase` spart bei Novels den `getPages()`-Netzwerkaufruf.

Clio-Anpassung: Konflikt in `ProgressUpdateUseCase` gelöst. Clios Kapitelgruppen-Index (`indexOfChapter`) bleibt,
die Novel-Berechnung kommt von Upstream.

## 2. Novel-Quellen und Cloudflare (4671fc9), übernommen

Neue Novel-Quellen: NovelRoll, Light Novel World, NovelNuku, LuNovel, ScrollersPub, KatNovels (mit Unit-Tests).
Verbessert: LNCrawler, Ranobes, ScribbleHub (kleine Korrektur).

Cloudflare-Änderungen von Upstream:

- `CloudFlareInterceptor`: erkennt zusätzlich bei HTTP 403/503
  - DDoS-Guard (`server: ddos-guard`),
  - Challenge-Seiten anhand des Inhalts: "Just a moment", `cf-challenge`, `__cf_chl`, `challenge-platform`,
    `turnstile`, `browser_check`, `vb_challenge`, `custom_captcha`,
  - Sperrseiten (`blocked_why_headline`, `cf-error-details`).
- `CloudFlareActivity`: passt den User-Agent der WebView auch für Novel-Quellen an und merkt ihn sich.
- `CommonHeadersInterceptor`: setzt den gemerkten User-Agent und den Referer auch für Novel-Quellen.

Clio-Anpassungen:

- Kototoro-Replay-Kontext im `CloudFlareInterceptor` (Methode, Body, Content-Type) bleibt erhalten.
- User-Agent-Anpassung und -Fallback sind auf Futon-Parser- und Novel-Quellen begrenzt. Upstream hätte das für
  alle Quellen aktiviert, also auch für Mihon/Comix. Ohne die Begrenzung würde Clio bei Mihon-Quellen nach einer
  Challenge den User-Agent der Extension überschreiben. Das wäre eine ungetestete Verhaltensänderung am
  Mihon-Pfad.

### Hilft das bei Mihon/Comix?

Direkt nicht. Der Mihon-Client von Clio nutzt den `CloudFlareInterceptor` bewusst **nicht**
(`MihonNetworkHelper.isCompatibleInterceptor`), sondern einen eigenen Pfad mit Off-Screen-Solver und
User-Agent-Gedächtnis (`MihonNetworkHelper`, `mihon/parsers/network/CloudFlareHelper.kt`).

Was man portieren könnte (Option C1, noch nicht umgesetzt):

- DDoS-Guard-Erkennung. Der Mihon-`CloudFlareHelper` prüft zuerst auf `cf-ray`/`server: cloudflare` und
  erkennt DDoS-Guard deshalb nie.
- Zusätzliche Inhaltsmarker (`turnstile`, `__cf_chl`, `challenge-platform`) bei 403/503.

Ob das ein konkretes Problem löst, ist offen. Dafür bräuchte ich die betroffene Quelle und das Fehlerbild
(Meldung, HTTP-Status). Risiko: falsch-positive Erkennung, dann öffnet sich der Solver bei normalen 403-Fehlern.

## 3. Smart Resume (586e4eb), offen

Upstream-Fehler: Öffnet man den Reader, bevor die Detailseite fertig aktualisiert hat, springt Smart Resume nicht
ins neue Kapitel, sondern bleibt dauerhaft im fertig gelesenen.

Upstream-Lösung:

- Die Einstellung "Auf Kapitel-Updates warten" entfällt. Gewartet wird immer, aber nur wenn ein Weiterspringen
  möglich ist (gespeichertes Kapitel fertig, war das letzte, kein bekannter Nachfolger).
- Neue Einstellung "Timeout für Kapitel-Updates" (1 bis 120 s, Standard 15 s), danach Fallback und Hinweis.
- Kapitel wird auch nach Umnummerierung durch die Quelle wiedergefunden.

Warum nicht sofort übernommen: `ReaderViewModel.loadImpl` ist in Clio stark umgebaut (zusammengeführte
Kapitelgruppen, `firstChapterReady`, `chapterListForBranch`, Weiterlesen während Details laden). Der Konflikt
umfasst rund 300 Zeilen Kernlogik. Das ist ein manueller Port, kein Cherry-Pick.

Entscheidung nötig:

- **A (Empfehlung):** Port mit Upstream-Verhalten (Setting weg, Timeout neu), angepasst an zusammengeführte
  Kapitelgruppen, plus Tests aus Upstream.
- **B:** Nur den Bugfix portieren, Clios Schalter "Auf Kapitel-Updates warten" behalten.
- **C:** Weglassen.

## 4. Manga/Novel-Modus (ca1de3e), offen

- Nach einem App-Update wird einmalig auf Manga-Modus zurückgesetzt (Migrations-Flag).
- Spotlight-Overlay schaltet beim Schließen nicht mehr automatisch den Modus um.
- Neue Einstellung unter Darstellung: Modus-Umschalter ausblenden und festen Standardmodus wählen.
- Suchleisten-Hinweise und leere Zustände in Favoriten und Verlauf zeigen Novel-spezifische Texte.

Technisch fast konfliktfrei (nur `strings.xml`). Es ist aber eine sichtbare UI- und Verhaltensänderung.
Empfehlung: übernehmen, Texte auf "Clio" anpassen. Zu klären: Soll der einmalige Reset auf Manga-Modus auch in
Clio passieren?

## 5. UI-Umbau (a75167d, PR #142), offen

Inhalt:

- **Verlauf-Tab:** fünf neue Ansichten (Liste, Kalender, Regal mit Buchrücken, Zuletzt, Click-Wheel),
  Auswahl in den Verlaufseinstellungen. Neue Views: `HistoryCalendarView`, `HistoryShelfView`, `SpineArcView`,
  `HistoryWheelView`, `ClickWheelView`, `HistoryRecentView`, `SparkBarsView`.
- **Updates-Tab:** neue "Updates-Map" und Regalansicht (`UpdatesMapView`, `ObserveUpdatesMapUseCase`,
  Querformat-Layout).
- **Navigations-Dock:** neue Dock-Stile für die untere Navigation (`DockStyle`, `DockBackgroundDrawable`, eigene
  Einstellungsseite `NavBarSettingsFragment` mit Vorschau), "Neu"-Markierungen in Einstellungen.
- Statistik-DAO und `TrackWorker` kleine Erweiterungen.

Konflikte mit Clio: `SlidingBottomNavigationView`, `MainActivity`, `AppearanceSettingsFragment`, `FeedFragment`,
`pref_appearance.xml`, `strings.xml`, `ids.xml`.

Kernproblem: Clio hat eine eigene schwebende Navigationsleiste und Top-Bar nach Kototoro gebaut (u. a. 170297c,
262cff4, cc4bfae, 23e3cbb). Upstreams Dock baut dieselbe Komponente anders um. Beides gleichzeitig geht nicht
ohne Neuentwurf.

Vorschlag, in Schritten:

1. **Verlauf-Ansichten** (geringes Risiko): eigenständige Views, nur wenige Berührungspunkte. Übernehmbar ohne
   Dock. Zu klären: alle fünf Ansichten oder Auswahl?
2. **Updates-Map** (mittleres Risiko): eigenständig, berührt `FeedFragment` und `TrackWorker`.
3. **Navigations-Dock** (hohes Risiko): entweder weglassen und Clios Leiste behalten, oder einzelne Dock-Stile
   in Clios Leiste nachbauen. Empfehlung: Clios Leiste behalten, Dock nicht übernehmen.

Hinweis: Mit "Widgets" sind hier UI-Views gemeint. Homescreen-Widgets ändert Upstream in diesem Zeitraum nicht.

## Folgen für spätere Syncs

Die übernommenen Commits sind Cherry-Picks (mit `cherry picked from`-Vermerk). Ein späterer Voll-Merge von
`upstream/devel` erkennt sie nicht automatisch als erledigt. Gleiche Änderungen lösen sich meist von selbst,
an den angepassten Stellen (Cloudflare, `ProgressUpdateUseCase`, `MangaRepository`) gibt es erneut Konflikte.

## Prüfung

Siehe PR-Beschreibung. Nicht geprüft: Gerätetest, Release-Build, Live-Abruf der neuen Novel-Quellen.
