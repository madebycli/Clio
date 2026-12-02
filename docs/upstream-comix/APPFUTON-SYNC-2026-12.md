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
| 4 | ca1de3e (#150) | Manga/Novel-Modus: Reset nach Update, Umschalter abschaltbar | 14 Dateien | **übernommen** (Freigabe 2026-12-02) |
| 5 | a75167d (#142) | UI-Umbau: Verlauf-Tab, Updates-Map, Navigations-Dock | 96 Dateien, +6884 Zeilen | **übernommen und angepasst** (Freigabe 2026-12-02) |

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

## 4. Manga/Novel-Modus (ca1de3e), übernommen

- Nach einem App-Update wird einmalig auf Manga-Modus zurückgesetzt (Migrations-Flag).
- Spotlight-Overlay schaltet beim Schließen nicht mehr automatisch den Modus um.
- Neue Einstellung unter Darstellung: Modus-Umschalter ausblenden und festen Standardmodus wählen.
- Suchleisten-Hinweise und leere Zustände in Favoriten und Verlauf zeigen Novel-spezifische Texte.

Clio-Anpassung: nur der `strings.xml`-Konflikt, die neun Texte sind ergänzt.

## 5. UI-Umbau (a75167d, PR #142), übernommen und angepasst

Entscheidung (2026-12-02): Futons UI-Umbau vollständig übernehmen. Futons Dock ist die Basis, Clios Leisten-Optionen
werden nativ in diesen einen Dock eingebaut (kein zweiter Code-Pfad). Öffnen, Schließen und Animationen wie Futon.
Clios Shell bleibt: schwebende Top-Bar, offen gehaltene Tabs.

Übernommen wie Upstream:

- **Verlauf-Tab:** Ansichten Zuletzt, Kalender, Regal, Rad und Liste, Auswahl unter Einstellungen > Darstellung >
  Verlauf.
- **Updates und Feed:** Updates-Karte (Kacheln nach Quelle oder Genre, Fläche nach Anzahl neuer Kapitel, mit Zoom)
  und Regal der zuletzt aktualisierten Titel; Umschalter Karte/Liste oben im Tab.
- **Dock-Stile:** Kissen, Daneben, Verbunden, Klassisch; kompakte Leiste; Weiterlesen-Knopf rechts.
- **Einstellungsseite "Navigationsleiste"** mit Live-Vorschau und Stil-Karten.

Clio-Anpassungen:

- **Ein Dock:** `SlidingBottomNavigationView` von Futon ist die einzige Leiste. Clios frühere schwebende Leiste
  (`FloatingNavRow`, `FloatingNavLayoutSpec`, `FloatingNavBarController`, `RoundResumeButton`) ist entfernt.
  `DockAppearance` beschreibt alle Einstellungen; Hauptbildschirm und Vorschau wenden sie gleich an.
- **Clio-Optionen im Dock:** Beschriftungsmodus (keine, alle, nur ausgewählt, ausgewählt neben dem Symbol), Höhe
  (48 bis 96 dp), Eckenradius, Abstand zum unteren Rand, Deckkraft, Hervorhebung der Auswahl, Akzentfarbe,
  Weiterlesen mit Cover (runde Stile, auf jedem Hauptbildschirm).
- **Einstellungen:** alle Leisten-Optionen auf der Seite "Navigationsleiste". In "Darstellung" bleibt Clios
  schwebende Top-Bar.
- **Öffnen/Schließen:** wie Futon, die Leiste rastet nach dem Scrollen ganz ein oder aus. Clios Korrektur bleibt,
  dass nur echtes Scrollen die Leiste bewegt (kein Ziehen an nicht scrollbaren Listen).
- **Abstände:** Listen und neue Ansichten nutzen die echte Dock-Höhe (`BottomOverlay`) und die schwebende Top-Bar
  (`TopOverlay`) statt Futons fester Dock-Freihaltung (`DockClearance` entfernt).
- **Offen gehaltene Tabs:** `MainNavigationDelegate` unverändert.
- **Flackern behoben:** Die neuen Ansichten luden Cover immer wieder neu. Ursache: Jede Datenbank-Schreiboperation
  auf die gelesenen Tabellen löste ein komplettes Neuzeichnen aus, die Adapter hatten keine stabilen IDs, und
  fehlgeschlagene Cover werden bei jedem Binden erneut angefordert. Jetzt: Daten werden nur bei echter Änderung
  weitergereicht (`distinctUntilChanged`), Adapter mit stabilen IDs, Regal/Rad/Karte überspringen unveränderte
  Listen.
- **Deutsche Texte** für die neuen Einstellungen und Ansichten ergänzt.

Entfernte Einstellungen: `nav_floating`, `nav_full_width`, `nav_floating_height`, `nav_layered_surface`. Wer bisher
Clios schwebende Leiste nutzte, bekommt den Standardstil "Daneben"; der Eckenradius ist jetzt standardmäßig rund,
der Abstand unten 8 dp (Futon).

### Überarbeitung 11.1 (PR #43)

Das Dock wurde zum ersten Mal gerendert (Robolectric mit echter Grafik in der Sandbox, Android-14-Emulator in der
CI, Clio 10.6 als Referenz) und dabei überarbeitet:

- **Vier Stile:** Schwebend (Clios Leiste), Kissen, Verbunden, Klassisch. Futons „Daneben“ ist jetzt Schwebend mit
  der Option „Leiste über die ganze Breite“; wer „Daneben“ nutzte, behält den Look (Migration).
- **Clio-Optionen nur bei Schwebend:** Beschriftung neben dem Symbol, Cover im Weiterlesen-Knopf, Seite des Knopfs,
  volle Breite, Mindesthöhe, Rundung, Abstand unten und seitlich, Deckkraft, Hervorhebung, Akzentfarbe. Werte werden
  pro Stil gespeichert (`<key>_<stil>`). Futons Stile behalten Futons Aussehen.
- **Beschriftung neben dem Symbol** zeichnet das Dock selbst (Kapsel, die aus dem Icon wächst, Animation beim
  Wechsel). Materials horizontale Items schnitten das Label ab und machten die Leiste höher.
- **Schwebend** misst seine Breite wie die alte Leiste (48-dp-Ziele, Abstände nach verfügbarer Breite), zentriert
  Leiste und Knopf gemeinsam, zeichnet die alte Auswahl-Kapsel über das ganze Item und kennt wieder das Wischen über
  die Leiste. Die Leistenlänge bleibt beim Tab-Wechsel gleich.
- **Einstellungen:** Slider bewegten sich gegenseitig (wiederverwendete Zeilen behielten den alten Listener),
  behoben. Vorschau als Handy-Ausschnitt mit echtem Abstand und Cover.
- **Feed-Tab:** wieder die Liste von 10.6; die Updates-Karte im Feed ist nicht freigegeben (Code markiert).

## Folgen für spätere Syncs

Die übernommenen Commits sind Cherry-Picks (mit `cherry picked from`-Vermerk). Ein späterer Voll-Merge von
`upstream/devel` erkennt sie nicht automatisch als erledigt. Gleiche Änderungen lösen sich meist von selbst,
an den angepassten Stellen (Cloudflare, `ProgressUpdateUseCase`, `MangaRepository`) gibt es erneut Konflikte.

## Prüfung

Siehe PR-Beschreibung. Nicht geprüft: Gerätetest (keine Emulator-Beschleunigung in der Build-Sandbox),
Release-Build, Live-Abruf der neuen Novel-Quellen.
