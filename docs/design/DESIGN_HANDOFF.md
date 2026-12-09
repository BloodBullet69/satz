# Satz Design-Kit – Handoff (Design-Meilensteine 1–3)

Stand: 2026-11-26 · Basis: `main` 8a310c5 (Satz 0.6.0) · Branch `design/redesign-0.6.0`

> Seit 29.11.2026 liegen Design und Entwicklung in einer Hand. Wo unten „Engine-Seite“ steht, beschreibt das die damalige Aufgabenteilung zwischen Engine und Design. Die Aufgaben in §5 (Issues #1–#6) sind erledigt. Bedienung des Kits und Datenverträge gelten weiter.

Diese Notiz richtet sich an alle, die an der App-Oberfläche arbeiten. Sie beschreibt das native
**Java-Design-Kit**, mit dem Satz-Oberflächen ab jetzt gebaut werden. Neue Basis-UI ist damit
automatisch im Satz-Look.

Verbindliche Gestaltungsgrundlage ist das **Satz-Designpaket** (`DESIGN_SYSTEM.md`,
`DESIGN_TOKENS.json`, `THEMES_AND_MATRIX.md`, `references/`). Satz ist reines Java mit programmatischen Views (kein Gradle, kein AndroidX); das Paket liegt
unter `docs/design/`, die Umsetzung in `Style.java`, `Kit.java`, `Charts.java` und `Insights.java`.

---

## 1. Was sich geändert hat

| Datei | Änderung |
|---|---|
| `app/src/ink/satz/Style.java` | **Ergänzt** um die Tokens: `Theme` (Farbrollen `satz` / `matrix`), Abstände, Radien, Größen, Viz-Werte, Motion, Typo-Rollen (`Type`), JetBrains Mono aus `assets/fonts`, `type()`, `text()`, `pressable()`, `pressScale()`, `reducedMotion()`. Die alte Tastatur-Palette (`KEY`, `INK`, `ACCENT` …) und `Style.Icon` sind **unverändert**, weil Board, Toolbar und Diktat sie weiter nutzen. |
| `app/src/ink/satz/Kit.java` | **Neu.** Komponenten-Kit mit Factory-Methoden (Abschnitt 3). |
| `app/src/ink/satz/Charts.java` | **Neu.** Native Chart-Views: `KeyOffsetMap`, `TouchHeatmap`, `AreaChart`, `Sparkline`, `Waveform`, `StepMarks`, `LegendDot`. |
| `app/src/ink/satz/Settings.java` | Alle Seiten auf das Kit umgestellt. **Logik unverändert:** Seitennamen, Pref-Keys und Defaults, Intents, Setup-Schritte, Vault-Aufrufe, Dialogabläufe. Neu: Wertanzeigen in Zeilen (aus vorhandenen Prefs abgeleitet), Key-Offset-Karte auf „Touch accuracy“, Kennzahl-Kacheln auf „Prediction and learning“, App-Kopfkarte auf „About“, Lizenzzeilen für Lucide und JetBrains Mono. |
| `app/src/ink/satz/Vault.java` | **Nur Lesezugriff ergänzt:** `TouchKey` + `touchKeys()`. Keine Verhaltensänderung, kein neues Speichern. |
| `app/res/drawable/ic_lucide_*.xml` | 31 Lucide-Icons als VectorDrawable (ISC). Weitere Icons: Tool `lucide_to_vector.py` im Designpaket. |
| `app/res/values/ids.xml` | `R.id.kit_role` (interne Abstandslogik des Kits). |
| `app/res/values{,-de}/settings.xml` | Neue Strings (Block „Design milestone 1“), DE und EN. Bestehende Strings unverändert. |
| `app/assets/fonts/jetbrains_mono_{regular,medium,bold}.ttf` | Display-Schrift (OFL 1.1). |
| `app/assets/fonts/inter_{regular,medium,semibold,bold}.ttf` | Text-Schrift Inter 4.1 (OFL 1.1), seit 2026-11-29 statt System-Sans. |
| `app/assets/LUCIDE-LICENSE.txt`, `app/assets/JETBRAINS-MONO-OFL.txt`, `app/assets/INTER-OFL.txt` | Lizenztexte, in „About & licenses“ verlinkt. |
| `app/qa/SettingsChecks.java` | Ein Klick-Label angepasst: `click("Layout  ·")` → `click("Layout")` (Titel und Wert stehen jetzt getrennt). |
| `app/qa/DesignFixtures.java` + Eintrag in `app/qa/manifest/AndroidManifest.xml` | Neu, nur für Design-QA: legt **synthetische** Touch-Kalibrierung an und entfernt sie wieder, damit befüllte Zustände geprüft werden können. Nur auf einem dedizierten Emulator verwenden. |

**Meilenstein 2 (alle Elemente bauen, auch ohne Daten):**

| Datei | Änderung |
|---|---|
| `app/src/ink/satz/Insights.java` | **Neu.** Datenverträge zwischen Engine und Design (Abschnitt 4) mit einem `Stub`, der heute „keine Daten“ liefert. Dazu `Insights.modules()`: Modulstatus, ehrlich aus Prefs und Mikrofonrecht abgeleitet. |
| `app/src/ink/satz/Charts.java` | Key-Offset-Karte nach der neuen Spezifikation (Marker, gestrichelte Linie zum Mittelpunkt-Ring, kalibrierende Tasten in `textTertiary`, Tastenfüllung nach Anzahl, kein Glow). `TouchHeatmap` liest jetzt das Histogramm-Format. Neu: `KeyAnalysis` (Ref. 09), `SystemMap` (Ref. 05), `Swatch`, `DayBars`. |
| `app/src/ink/satz/Settings.java` | Neue Seiten: **Intelligence** (Hub, Ref. 05), **Learning activity** (Ref. 03, echte Zähler und Tagesdiagramm), **Diagnostics** (Ref. 10). Touch-Seite um Heatmap und Einzeltasten-Analyse ergänzt. Die Diktatseite zeigt statt der synthetischen Wellenvorschau den ruhigen Leerlauf (flache Balken, „Ready“). Akzentfarbe als Farbpunkt. Zurück führt von den Intelligence-Unterseiten zum Hub. |
| `app/res/values{,-de}/settings.xml` | Block „Design milestone 2“ (80 Strings). |
| `app/res/drawable/` | `ic_lucide_calendar_days`, `ic_lucide_zap`, `ic_lucide_circle_check`. |
| `app/qa/DesignFixtures.java` | Neue Modi: `design-theme-matrix` / `design-theme-satz` und `design-insights` (synthetische `Insights.Source` nur im Testprozess, siehe Abschnitt 6). |

**Meilenstein 3 (2026-11-30, Basis `main` 0873ce1, Satz 0.7.1): Personal Engine als Tippbild, Bewegung, Navigation:**

| Datei | Änderung |
|---|---|
| `app/src/ink/satz/Style.java` | Ergänzt: Typo-Rollen `BAR_TITLE`, `METRIC_HERO`; Bewegung `STAGGER_MAX`, `BACK_OFFSET`, `enter()`, `move()`, `tick()`; Größen `TOP_BAR`, `BAR_FADE`; Anzeigeschwelle `MIN_EFFECT_WORDS`. Tastatur-Palette unverändert. |
| `app/src/ink/satz/Kit.java` | Screen-Gerüst mit mitlaufender Kopfleiste (`screen`, `topBar`), `enter`, `count`, `restoreScroll`. Neue Komponenten: `clickableHero`, `visualHeader`, `statusStrip`, `linkRow`, `miniCount`, `trendRow`, `destructiveRow`, `step`, `proof`. Schalterzeilen geben einen Tick. |
| `app/src/ink/satz/Charts.java` | Neu: `TypingPortrait`, `EffectBar`; `Sparkline` mit Farbe und Endpunkt. Entfernt: `SystemMap`, `StepMarks`. |
| `app/src/ink/satz/Insights.java` | Neu: `EngineStats`, `Effect`, `Source.engine(ctx)` (nur lesend aus `WordMemory`, Abschnitt 4). |
| `app/src/ink/satz/Settings.java` | Start, Einrichtung, Intelligenz, Lernaktivität, Diagnose, Vorschläge und Lernen, Tasten, Datenschutz, Toolbar und Über neu aufgebaut; Touch-Seite neu geordnet. Zurück folgt dem Weg (`trail`, `go`, `back`, `parent`). **Unverändert:** Seitennamen, Pref-Keys und Defaults, Vault-Aufrufe, Dialogabläufe, `entries()`, `practiceHistory()`, `edit()`. |
| `app/res/values{,-de}/settings.xml` | Block „Design milestone 3“ am Dateiende; zuvor fest verdrahtete englische Texte (Tasten, Toolbar, Touch-Optionen, Über) als Ressourcen mit demselben englischen Wortlaut, dazu deutsch. 13 nicht mehr verwendete Strings entfernt. |
| `app/qa/SettingsChecks.java` | Ein zusätzlicher Zurück-Klick nach der Toolbar-Prüfung (Toolbar → Tasten → Start). |
| `app/qa/DesignFixtures.java` | `Synthetic.engine()` für befüllte Screenshots. |
| `app/qa/render/` | Neu: Desktop-Render der echten Screens ohne Emulator (Abschnitt 7). Nicht Teil der App, nicht Teil des Test-APK. |

**Meilenstein 3, zweiter Teil (2026-12-01, nach Review und Emulatorprüfung von 65e54c5): Tippübung, Zustände, große Schrift:**

| Datei | Änderung |
|---|---|
| `app/src/ink/satz/PracticeActivity.java` | Oberfläche auf dem Kit neu gebaut (Schreibblatt, Schrittleiste, nächster Satz an Ort und Stelle). **Unverändert:** `inspect`, `check`, `recordTap`, alle Vault-Aufrufe, Prefs `practiceIndex`/`practiceLimit`, `privateImeOptions`. Die alte Palette wird hier nicht mehr verwendet. |
| `app/src/ink/satz/Kit.java` | Neu: `sheet` (6.24), `arm`, `disable` (6.3). Kopfleiste nimmt Berührungen erst ab halber Deckkraft; Titelgröße wird beim Messen gewählt; `visualHeader`, `metricRow` und `grid` (Kacheln) stapeln bei großer Schrift, sobald ein Wort nicht mehr in seine Spalte passt; Privacy-Footer wieder zentriert; `count` hält die Breite. |
| `app/src/ink/satz/Charts.java` | Neu: `StepRail`. `TypingPortrait`: Tinte je Taste nach Kontrast, Kappe wärmt unter 30 Berührungen auf. |
| `app/src/ink/satz/Insights.java` | `Source.engine` liest in einem eigenen Thread und meldet neue Summen über `Insights.engineListeners` (Abschnitt 4); `EngineStats.failed`. |
| `app/src/ink/satz/Settings.java` | Seiten bauen sich für neue Daten nur mit Fensterfokus neu auf (`redrawInFront`, sonst beim nächsten Fokus). Wirkungszeilen je Stufe ab 100 Wörtern. Zeile „Abstand nach unten“ zeigt wieder den Optionsnamen. |
| `app/src/ink/satz/Style.java` | Ergänzt: `Type.SENTENCE`, `DISABLED_ALPHA`, `BAR_ACTIVE`, `STATUS_STRIP`, `STEP_MARK`, `TREND_W`, `TREND_H`, `SHARE_W`, `TITLE_STEPS`, `PORTRAIT_WARM`. |
| `app/res/values{,-de}/settings.xml` | `practice_*` (englischer Wortlaut wie bisher, dazu deutsch), `effect_caption_range`, `step_done`; erste Option von „Abstand nach unten“ heißt „Automatic“ / „Automatisch“. |
| `app/qa/render/` | Rendert auch die Tippübung (vier Momente), den Stand `few` (die ersten drei Sätze) und große Schrift (`-Drender.font`). |

**Meilenstein 3, dritter Teil (2026-12-01): Listen-Seiten (Gelernte Wörter, Gelernte Korrekturen, Persönliches Wörterbuch, Textkürzel):**

| Datei | Änderung |
|---|---|
| `app/src/ink/satz/Settings.java` | `wordsPage` und `fillWords` (Gruppen nach `days >= 3` und `Vault.knownMistake`, Suche über Wörter und Einträge, „n weitere anzeigen“, gemerkte Einträge mit Icon der Art, Zurücksetzen immer erreichbar), `wordsChanged` (bei Fokus im Suchfeld folgen nur die Gruppen), `practiceHistory` (Aktiv und Noch nicht aktiv nach `Vault.practiced`), `forgetPair` (entfernt ein Paar nach Inhalt statt nach Index), `ownList` (Wörterbuch und Kürzel nach Alphabet, Anlegen als erste Zeile), `paused` und `pausedNotice`. **Unverändert:** `edit`, `field`, alle Vault-Aufrufe, Dialogtexte, Seitennamen. Die Akzent-Zeile unter „Tasten und Aussehen“ ist mit `valueRow(…, View, …)` neu zusammengesetzt, sie sieht gleich aus. |
| `app/src/ink/satz/Kit.java` | Neu: `sectionLabel(parent,text,count)`, `actionRow`, `typedRow`, `pairRow`, `searchField`, `valueRow(group,icon,title,View value,onClick)`, `Kit.value(row)`. `valueRow` stellt den Wert unter den Titel, wenn beides nicht nebeneinander passt (vorher: Wert gekürzt). Dieselbe Anordnung (`Beside`) trägt den `visualHeader`. |
| `app/src/ink/satz/Style.java` | Ergänzt: `Type.WORD`. |
| `app/res/values{,-de}/settings.xml` | Neu: `words_*`, `corr_*`, `dict_*`, `short_*`, `list_*`, `search_clear`, `entries_unused`. Entfallen: `pred_words_detail`, `pred_corrections_detail`, `pred_corrections_tap`, `pred_no_entries`. Getestete Beschriftungen („Personal dictionary“, „Add word“) sind unverändert. |
| `app/res/drawable/` | Lucide: `plus`, `search`, `x`, `mail`, `user`, `map_pin`, `globe`. |
| `app/qa/render/` | Füllstand mit Wörtern beider Gruppen, zwei als Tippfehler bekannten Schreibweisen (samt kleinem Ersatz-Lexikon, weil der Render `lex.pack` nicht lädt), einem zurückgenommenen Paar und gemerkten Einträgen; `-Drender.type` (Text ins erste Eingabefeld der Seite), `-Drender.many` (lange Liste). |

`VoiceTrace.preview()` wurde nicht mehr verwendet und ist mit der neuen Aufnahmeanzeige (2026-12-01, `DECISIONS.md`) entfernt.

**Umbau-Umfang je Engine-Datei (wichtig für den Rebase):**

| Datei | Umfang | Konfliktrisiko beim Rebase |
|---|---|---|
| `Settings.java` | **Weitgehend neu geschrieben.** Alle Seiten im Kit, dazu die neuen Seiten Intelligence, Learning activity und Diagnostics sowie die Home-Karte „Personal Engine“. Erhalten geblieben sind Klassengerüst, Lebenszyklus, Seitennamen, `setupStep`/`setup`-Logik, alle Pref-Keys und Defaults, Intents und Vault-Aufrufe. | **Hoch.** Künftige Änderungen an `Settings.java`: Logik ändert die Engine-Seite, Darstellung läuft über das Kit; bei parallelen Branches früh `main` einmergen. |
| `Style.java` | Nur **ergänzt** (Token-Block oben). Alte Konstanten und `Style.Icon` unverändert. | Niedrig |
| `Vault.java` | Nur **ergänzt:** `TouchKey` + `touchKeys()`, rein lesend. | Niedrig |
| `res/values{,-de}/settings.xml` | Nur **angehängt** (Blöcke „Design milestone 1/2“ und Nachträge). | Niedrig bis mittel (Dateiende) |
| `qa/SettingsChecks.java` | Eine Zeile: `click("Layout  ·")` → `click("Layout")`. | Niedrig |
| `qa/manifest/AndroidManifest.xml` | Eine Zeile: Instrumentation `DesignFixtures`. | Niedrig |
| `Kit.java`, `Charts.java`, `Insights.java`, `qa/DesignFixtures.java`, `res/drawable/ic_lucide_*`, `res/values/ids.xml`, `assets/fonts/*`, `assets/*LICENSE*`/`*OFL*`, `docs/design/*` | **Neu** | Keins |

**Meilenstein 3, vierter Teil (2026-12-01): Dialog-Karten, Lizenz-Leseseiten, „Über Satz“:**

| Datei | Änderung |
|---|---|
| `app/src/ink/satz/Kit.java` | Neu: `Ask` (Dialog-Karte), `ask`, `confirm`, `choice` mit optionalem Vorspann je Option, `onScroll`. Entfallen: `dialog()`, `show()`, `style()` und jede Verwendung von `AlertDialog`. |
| `app/src/ink/satz/Settings.java` | `pick`, `confirm`, `edit`, `editProfile`, Touch-Zurücksetzen und „Autofill beenden“ auf der Karte. Neu: `noticePage`, `moreNotice`, `reflow`, `pieceEnd`; Seitenname `Notice:<Datei>` (nur Dateien aus `NOTICE_FILES`, Elternseite „About“). `about()` gruppiert. Entfallen: `showNotice`. |
| `app/src/ink/satz/Style.java` | Ergänzt: `DIALOG_W`, `DIALOG_ROW`. |
| `app/res/values/styles.xml`, `app/res/anim/rise_*.xml` | Neu: Fensteranimation der Karte. Erste Style- und Animationsressourcen der App. |
| `app/res/values{,-de}/settings.xml` | Neu: `pred_learned_word`, `pred_edit_word`, `pred_edit_shortcut`, `pred_shortcut`, `pred_contexts`, `about_group_*`, `about_notice_details`, `about_notice_missing`, `profile_service_stop_detail` (aus `profile_service_stop` herausgelöst). Entfallen: `about_licenses`, `about_close`, `about_next`, `about_previous`. „Hinweise zum Sprachmodell“ heißt deutsch „Hinweise zum Diktatmodell“. |
| `app/qa/SettingsChecks.java` | `dialog(text)` tippt erst, wenn die Beschriftung vier Runden an derselben Stelle steht (die Karte steigt ein). Beschriftungen unverändert. |
| `app/qa/render/` | `-Drender.tap=<Beschriftung>[>Beschriftung]` tippt eine Zeile an und zeigt Seite und offene Karte als ein Bild; Texte bis 5 MB werden mitgepackt. |
| `app/AndroidManifest.xml` | `Settings` behandelt Drehen, Größe, Tastatur und Systemdesign selbst (`configChanges`): kein Neuaufbau, offene Karten und Eingaben bleiben. Wer eine Seite baut, die von der Bildschirmbreite abhängt, rechnet in `onMeasure`/`onLayout`, nicht beim Aufbau. |

Nach Emulatorlauf und Review von 761b04a: `Kit.closeCards(context)` schließt offene Karten in `onDestroy`; gestapelte
Buttons tragen ihre Lesereihenfolge; `refusal()` in `Settings` ist die Fehlerzeile eines Formularfelds (neu:
`pred_expansion_error`). Leseseiten: ein offener Reader je Seite (`noticeReader`, `closeNotice`), ein Text je Absatz,
`pieceEnd(CharSequence)` endet vor der letzten Leerzeile; `draw()` lässt eine gebaute Leseseite stehen. `Style`:
`BUTTON_PAD_H`, `BUTTON_PAD_V`.

**Meilenstein 3, fünfter Teil (2026-12-01): Seiten „Toolbar“ und „Diktat“:**

| Datei | Änderung |
|---|---|
| `app/src/ink/satz/Settings.java` | `toolbar()` mit Abbild der Leiste (`stripIcon`, `toolIcon`), Gruppen „In der Leiste“ und „Ausgeblendet“, je Werkzeug Zeichen und eine Zeile (`toolDetail`). Gespeichert wird wie bisher nur `tools`; der Pfeil trägt weiter `toolbar_move` als Beschreibung, der Zeilentitel den Namen des Werkzeugs. Die Zeichen im Abbild und vor den Zeilen haben keine `contentDescription`, damit `SettingsChecks.click("Clipboard")` weiter den Zeilentitel trifft. |
| `app/src/ink/satz/Settings.java` | `voicePage()` neu gegliedert (Rezept 06 in `DESIGN_SYSTEM.md` §12). Das Probefeld (`ink.satz.voicePreview`) und „Textfeld leeren“ (`voice_clear`, getestet) sind unverändert. |
| `app/src/ink/satz/Kit.java`, `Style.java` | Neu: `Kit.lead(row,view)` mit `Style.LEAD_GAP`. Spiegel der Werte, mit denen `Board` Leiste und Diktattaste zeichnet: `Style.STRIP_H`, `STRIP_FILL`, `STRIP_CELL`, `VOICE_INK`, `VOICE_FILL`, `VOICE_EDGE`, `R_VOICE`, `VOICE_INSET_H/V` und `Style.voiceKey(context)`; ändert sich die Tastatur dort, ziehen diese Werte nach. `Kit.cardHeader` stellt ein Statuswort (`TextView` als `trailing`) unter die Zeilen, wenn es daneben nicht passt. `Kit.syncBar` blendet die Teile der großen Titelzeile im selben Maß aus, wie die kompakte Leiste einblendet. `Kit.searchField` nimmt einen kurzen Hinweis für große Schrift (`search_short`). |
| `app/res/values{,-de}/settings.xml` | Neu: `toolbar_preview`, `toolbar_preview_description`, `toolbar_none`, `toolbar_private`, `toolbar_private_detail`, `toolbar_shown`, `toolbar_hidden`, `tool_*_detail`. `toolbar_intro` neu gefasst. Diktat: neu `voice_try_lead`, `voice_ways`, `voice_tap`, `voice_hold`, `voice_slide` (je mit `_detail`; seit 0.7.10 statt Halten und Schieben `voice_stop`, `voice_cancel`), `voice_device`; `voice_recovery` und `voice_recovery_detail` neu gefasst; entfallen `voice_try_detail`, `voice_idle`. Neu `search_short`. |

**Nachträge nach dem Review zu Meilenstein 1:** Switch in Material-Proportionen (Track 52×32, Thumb 24/16 dp,
aus mit 2-dp-Rand). Dialog-Aktionen in Satzschreibung. Auswahldialoge markieren den aktuellen Wert mit
`check` in accent (`Kit.choice`). Titel stufen sich automatisch ab (30 → 26 → 24 sp). Die
Bereitschaftszeile zeigt `circle-alert` bzw. `circle-check`. Die Fußzeile der Key-Offset-Karte ist
zweiteilig. Unter den Prediction-Kacheln steht eine Caption, solange alle Zähler 0 sind. Die Lizenzen
haben lesbare Titel, der Dateiname steht als Untertitel. Home hat die Hero-Karte „Personal Engine“ mit
drei echten Kennzahlen.

**Tastatur-UI ist bewusst nicht Teil des Design-Tracks (Entscheidung des Nutzers, 2026-11-26):** Board, Tastenflächen,
Sondertasten, Vorschlagsleiste und Tastatur-Palette bleiben, wie sie sind. Die Toolbar ändert sich höchstens
später, punktuell und nur nach Absprache. Der Design-Track betrifft ausschließlich App und Einstellungen.

**Nicht angefasst:** Tastatur (`Board`, `AlternateKeys`, Toolbar), `Dictation`/`VoiceTrace`,
`PracticeActivity`, `SatzIME`, Engine, Korrektur, Vorhersage, Vault-Logik. Die Tastaturoberfläche bleibt
bewusst unverändert (siehe oben).

**Verifikation (emulator-5590, eigenes AVD, API 35, 1080×2400):** Build ok und mit demselben
Zertifikat signiert. `VERIFY.ps1 -Checks settings` besteht mit **17/17**. Screenshots aller
Settings-Seiten, leer und mit synthetischen Touch-Daten. Nach Meilenstein 2 weiterhin 17/17. Tipp-Regressionstest siehe Abschnitt 7.

---

## 2. Regeln

Verbindlich für jede App-Oberfläche:

- Neue Seiten entstehen mit `Kit` und `Charts` nach den Screen-Rezepten in `DESIGN_SYSTEM.md` §12.
- Außerhalb von `Style.java` gibt es keine Hex-Farben, dp-Zahlen oder Schriftnamen, sondern Farbrollen
  (`ui.t.textSecondary`), Größenkonstanten und Typo-Rollen (`Type.ROW_TITLE`).
- Fehlt eine Komponente, wird die einfachste passende vorhandene genommen und die Stelle mit
  `// DESIGN-TODO: <was fehlt und warum>` markiert. `Style`, `Kit` und `Charts` werden nicht nebenbei umgestylt.
- Angezeigt werden nur echte, lokal erfasste Daten über `Insights.Source`; fehlt eine Quelle, zeigt `Kit.emptyState`
  einen ehrlichen Leerzustand. Keine Demo- oder Platzhalterwerte, keine künstlichen Fortschrittsanimationen.
- Icons stammen nur von Lucide (`app/res/drawable/ic_lucide_*.xml`, erzeugt mit `tools/lucide_to_vector.py`).
- Klickbare Zeilen behalten ihren sichtbaren Titel als Text, denn die Instrumentation-Tests klicken über Beschriftungen.
- Die Tastatur selbst (`Board`, Tasten, Vorschlagsleiste, `AlternateKeys`, Tastatur-Palette in `Style`) ist nicht
  Teil des Designsystems und ändert sich nur nach eigener Entscheidung des Maintainers.

Designentscheidungen werden in [`DECISIONS.md`](DECISIONS.md) festgehalten.

---

## 3. Kit benutzen

```java
Kit ui=new Kit(this);                    // Activity oder Context; liest das aktive Theme
LinearLayout body=ui.screen(this);       // schwarzer, randloser Screen mit mitlaufender Kopfleiste
ui.topBar(body,getString(R.string.touch_title),getString(R.string.home_back_description),this::back,0,null,null);
ui.subtitle(body,getString(R.string.touch_subtitle));

ui.sectionLabel(body,"TOOLS");           // Overline; Abstände regelt das Kit
LinearLayout g=ui.settingsGroup(body);   // Karte mit Zeilen und Trennlinien
ui.navRow(g,R.drawable.ic_lucide_keyboard,"Keyboard","Layout and input",()->open());
ui.valueRow(g,0,"Key height","46 dp",()->pick());
Switch s=ui.switchRow(g,0,"Number row",null,checked,on->save(on));

LinearLayout grid=ui.grid(body);         // 2er-Raster für Kacheln
ui.statTile(grid,R.drawable.ic_lucide_move,ui.t.accent,"18 / 26","Applied keys",true,false);
ui.privacyFooter(body,"Touch patterns stay on this device.");
```

Jede Factory mit `parent` hängt das neue Element mit dem korrekten Abstand an (gridGap 10
zwischen Karten, 24 vor Section-Labels, 16 nach dem Titel) und gibt es zurück.

### 3.1 Komponenten (Namen wie in DESIGN_SYSTEM.md, Abschnitt 6)

| Kit-Methode | DESIGN_SYSTEM | Zweck |
|---|---|---|
| `screen(activity)` | 4 Screen-Aufbau | Scrollender Screen, Insets, Systemleisten schwarz |
| `topBar(...)`, `screenTitle(...)`, `subtitle(...)`, `eyebrow(...)` | 4, 6.18 | Titelzeile mit optionalem Zurück und Aktion; speist auch die kompakte Leiste |
| `enter(body,forward)`, `count(textView,value)`, `restoreScroll(y)`, Feld `entering` | 8, 6.18 | Eintritt nach einer Navigation, einmaliges Hochzählen, Scrollposition |
| `card`, `heroCard`, `clickableCard`, `clickableHero` | 6.1 | Karten (heroCard = die eine `surfaceAccent`-Karte) |
| `visualHeader`, `linkRow`, `miniCount`, `metricRow` | 6.20 | Kopf einer Karte mit Visualisierung, Verweiszeile mit Anzahl, Kleinzahlen (stapeln bei großer Schrift) |
| `sheet(parent,hint)` → `Kit.Sheet` (`model`, `line`, `model(text)`, `proof(n,from,to)`), `arm(button,primary)` | 6.24 | Schreibblatt der Tippübung; Button, der primär wird, sobald er der nächste Schritt ist |
| `sectionLabel(parent,text,count)`, `actionRow(group,icon,title,onClick)`, `valueRow(group,icon,title,value,onClick)` | 6.3 | Overline mit Anzahl; Zeile, die anlegt oder mehr zeigt; Wert rechts, bei Platzmangel unter dem Titel. `Kit.value(row)` gibt den Wert einer `valueRow` zurück |
| `typedRow(group,typed,subtitle,trailing,onClick)`, `pairRow(group,typed,target,fact,second,description,onClick)`, `searchField(parent,hint,clearDescription,initial,onQuery)` | 6.25 | Listen eigener Daten: Kürzel in Mono, Korrekturpaar als Buchstabenvergleich, Suche über der Liste (gibt das `EditText` zurück) |
| `disable(rowOrPart)` | 6.3 | Zeile bleibt stehen und tritt zurück; nach dem Aufbau der Zeile aufrufen, z. B. `ui.disable(ui.switchRow(...))`. Verwendet für „Persönliche Angaben lernen“ (`Settings.predictionPage`) |
| `statusStrip` | 6.19 | Einzeiliger Zustand, der keine Entscheidung braucht |
| `step(card,number,state,title,body)` | 6.21 | Schritt einer echten Abfolge; gibt die Spalte für die Buttons zurück |
| `proof(card,typedLabel,typed,targetLabel,target)` | 6.22 | Buchstabenvergleich getippt gegen Kandidat |
| `trendRow(card,label,sum,daily,color)` | 6.23 | Summe und Sparkline mit eigener Skala |
| `iconTile(icon,hero,color)` | 6.2 | 40/48-dp-Kachel |
| `cardHeader(card,icon,title,status,dotColor,trailing)` | 6.4 | Kartenkopf, gibt den Status-TextView zurück; `Kit.setStatus()` aktualisiert Text und Punkt |
| `settingsGroup`, `navRow`, `bareRow`, `valueRow`, `statusRow`, `switchRow`, `row` | 6.3 | Listen und Zeilen (Kachel = Hauptlisten, `bareRow` = sekundär) |
| `sectionLabel`, `paragraph`, `caption`, `divider` | 3, 6.1 | Overline, Fließtext, Fußzeile von Visualisierungen |
| `statusDot`, `statusLine`, `pill`, `statusWord` | 6.7, 6.8 | Status (Puls nur bei echter Aktivität) |
| `grid`, `statTile`, `metricHeader` | 6.5, 6.6 | Kennzahlen; `value=null` zeigt „—“ |
| `scoreBar`, `rankingRow`, `distributionRow` | 6.9 | Balken und Ranglisten |
| `signalRow`, `factRow` | 6.10 | Key-Value-Zeilen, „Not available“ zeigen statt verstecken |
| `inlineNotice`, `insightCard`, `emptyState`, `privacyFooter` | 6.11–6.13, 6.16 | Hinweise, Erkenntnisse, Leerzustände, Datenschutz |
| `appHeaderCard`, `featureTile` | 6.15 | App-Kopf, Feature-Kacheln |
| `primaryButton`, `tonalButton`, `destructiveButton`, `destructiveRow`, `textButton`, `field`, `satzSwitch` | 6.14 | Steuerelemente |
| `ask(title,message)` → `Ask` (`body`, `inset()`, `pad(row)`, `option`, `action`, `typing`, `secure`, `show`), `confirm(...)`, `choice(...)` | 6.26 | Dialog-Karte am unteren Rand: Formular, Rückfrage, Auswahl. Ersetzt `dialog()`/`show()`/`style()` |
| `disclosure(group,drawable,title,subtitle,open,onToggle)` → innere Gruppe | 6.28 | Aufklappzeile in einer Listen-Gruppe; die Zeilen darunter mit `row(inner,…)` anlegen |
| `icon(drawable,sizeDp,color)`, `tintLead(row,color)` | 5 | Lucide-Icon mit Rollen-Tint |

### 3.2 Charts (`Charts.java`, DESIGN_SYSTEM 7)

| View | Daten | Stand |
|---|---|---|
| `KeyOffsetMap(ctx, Layout, List<Vault.TouchKey>)` | Gelernter horizontaler Versatz je Taste (Vault) | **im Einsatz** auf „Touch accuracy“ |
| `TouchHeatmap(ctx, Layout, Insights.TouchStats)` | Histogramm je Taste (Vertrag `TouchStats`); `setKeyListener` macht leuchtende Tasten auswählbar (Akzent-Umriss) | eingebaut, echte Daten seit P1 |
| `KeyAnalysis(ctx, String[3], Insights.KeyStats)` | Mittelwert x/y und Histogramm einer Taste, Fokus per Tipp auf die Heatmap | eingebaut, echte Daten seit P1 |
| `TypingPortrait(ctx, Layout, Insights.TouchStats, onAccent, animate)` | Zählfelder je Taste (9 × 7), je belegtem Feld ein Glow ∝ √Wert | **im Einsatz** unter Intelligenz (auf Start seit 2026-12-01 nicht mehr, Entscheidung des Maintainers) |
| `EffectBar(ctx, without, with, surface, animate)` | Zwei Anteile 0..1 auf fester Skala | **im Einsatz** in „Was das Gelernte bringt“ |
| `AreaChart(ctx, float[], String[])` | Zeitreihe (monotone Kurve, einmaliges Einzeichnen) | eingebaut auf „Learning activity“, Leerzustand bis zur ersten gezählten Eingabe |
| `DayBars(ctx, int[], String[])` | Tageswerte als Balken (keine Linie) | bereit |
| `Sparkline(ctx, float[], color)` | Kurze Zeitreihe mit Endpunkt | **im Einsatz** in den Trendzeilen der Lernaktivität |
| `Waveform(ctx, float[], signature)` + `setLevels()` | Echte Pegel | bereit; Toolbar nutzt weiter `VoiceTrace` |
| `StepRail(ctx, total, done)` + `set(value, animate)` | Position in einer festen, kurzen Folge | **im Einsatz** in der Tippübung |
| `LegendDot`, `Swatch` | Legenden | im Einsatz |

`Charts.Layout.of(german,dedicatedUmlauts)` spiegelt die Reihen und Einrückungen aus
`Board.letters()`. Wenn sich die Tastaturgeometrie ändert, bitte dort mitziehen.

### 3.3 Tests und Klick-Labels

`SettingsChecks` findet Bedienelemente über `TextView.getText().startsWith(label)` oder eine exakt
gleiche `contentDescription`. Kit-Zeilen leiten einen programmatischen Klick auf den Titel an die
Zeile weiter (`performClick` → Zeile). Touch und Accessibility laufen weiter über die Zeile. Ein
Schalter in einer Zeile wird von TalkBack als Switch angesagt. Zurück-Buttons tragen
`home_back_description` als contentDescription.

Zurück führt auf die Seite, von der man kam. Ein Test, der über mehrere Ebenen navigiert, klickt
deshalb je Ebene einmal zurück. `TypingTest.inspectDecision` sucht über den Accessibility-Baum die
exakten Texte „Personal Engine“ (Start), „Correction“ (Intelligenz) und auf der Diagnose das Urteil
sowie getipptes Wort und Kandidat als eigene Textknoten; diese Texte bleiben eigene `TextView`s.
Die Tests laufen englisch; englische Beschriftungen, die ein Test klickt, ändern sich nur zusammen mit
dem Test.

`PracticeChecks` hält die Tippübung an diesen Punkten fest: Das erste `EditText` im Baum ist die eigene
Zeile. „Check sentence“ ist ein `TextView` mit genau diesem Text. Nach einem falschen Wort ist genau
dieses Wort markiert (Selektion). Nach zehn Sätzen gibt es kein `EditText` mehr, dafür „Daily goal
complete“ und „Keep practicing“ als `TextView`. Die Vorlage ist ein `TextView`, dessen Text dem Satz aus
`PracticeSet.prompt(day, index)` gleicht. Auf 60d0bd8 ist `PracticeChecks` im Emulator grün gelaufen (E).

Auf den Listen-Seiten klickt `SettingsChecks` nur den Weg durch das Wörterbuch: „Personal dictionary“, „Add word“,
im Dialog `SAVE`, dann das neue Wort als Zeile und im Dialog `REMOVE`. Seit dem vierten Teil sind das die Dialog-Karte
(6.26), ihr Button „Save“ und ihre Zeile „Remove“; `dialog()` vergleicht ohne Groß- und Kleinschreibung. „Add word“ ist im Leerzustand ein Button und
sonst die erste Zeile der Liste (`actionRow`); beide sind `TextView`s mit genau diesem Anfang, und kein anderer Text
der Seite beginnt so. Das neue Wort steht als Titel einer Zeile, die den Klick weiterleitet. Am Code gelesen (T),
der Emulatorlauf für die Listen-Seiten steht aus.

---

## 4. Datenverträge (`Insights.java`)

Die Views lesen ausschließlich diese Objekte. Die Engine-Seite implementiert `Insights.Source` und setzt
`Insights.source = new …` (z. B. in `SatzIME.onCreate` und `Settings.onCreate` oder lazy). UI-Code
muss dafür nicht angefasst werden. Gibt eine Methode `null` zurück, bedeutet das „nicht erfasst“, und
die View zeigt ihren Leerzustand. Eine produktive `Source` liefert nie Demo- oder Platzhalterwerte.

| Vertrag | Feld | Einheit / Bedeutung | Befüllt von |
|---|---|---|---|
| `TouchStats` | `profile` | Profilschlüssel wie in `SatzIME.resolveTap`, z. B. `DE/46/1/10` | Engine-Seite (P1) |
| | `keys` | Buchstabe (klein, wie auf der Taste) → `KeyStats` | |
| `KeyStats` | `n` | Anzahl zugeordneter Touches (gedeckelt oder verfallend) | Engine-Seite (P1) |
| | `meanX`, `meanY` | Mittelwert relativ zur Tastenmitte; x in Tastenbreiten (+ = rechts), y in Tastenhöhen (+ = unten) | |
| | `varX`, `varY` | Varianz in denselben Einheiten | |
| | `bins` | 2D-Histogramm `COLS=9 × ROWS=7`, deckt x,y ∈ [−0,75, +0,75] ab (Taste plus Rand), zeilenweise `bins[row*9+col]`, Werte ≥ 0 | |
| `Source.touchProfiles` | — | Profile mit Statistik, die meisten Samples zuerst | Engine-Seite (P1) |
| `LearningDailyLog` | `firstDay` | Epoch-Tag (`LocalDate.toEpochDay`) von Index 0 | Engine-Seite (P3) |
| | `acceptedSuggestions[]` | angetippte Vorschläge pro Tag | |
| | `appliedCorrections[]` | bei Space angewendete und nicht sofort rückgängig gemachte Korrekturen | |
| | `undoneCorrections[]` | sofort rückgängig gemachte Korrekturen | |
| | `learnedWords[]` | an diesem Tag als gelernt freigeschaltete Wörter | |
| | `touchSamples[]` | an diesem Tag erfasste Touch-Samples | |
| `CorrectionDecision` | `input` | bewertete Eingabe | Engine-Seite (P2) |
| | `candidates` | bis zu 3 × (`word`, `score` 0..1, interner Wert, keine Wahrscheinlichkeit) | |
| | `applied`, `reason` | angewendet? Grund: `below-threshold`, `literal-kept`, `undone`, `applied` (weitere Werte werden wörtlich angezeigt) | |
| | `millis` | Bewertungszeit in ms | |
| | `signals` | Name → Zustand: `fuzzy`, `touch`, `personal-errors`, `context` → `evaluated` · `available` · `not-available` | |
| | `at` | Zeitpunkt (`System.currentTimeMillis`) | |
| `Insights.modules()` | — | Touch, Korrektur, Vorhersage, Diktat → ACTIVE · LIMITED · OFF | Design (heute aus Prefs) · Engine-Seite kann verfeinern (P4) |
| `EngineStats` (`Source.engine`) | `observations` | fertige Wörter, die das Zählgedächtnis seit Beginn gezählt hat (`WordMemory.total()`) | `VaultTouchSource`, nur lesend |
| | `words`, `pairs` | verschiedene Wörter und Wortpaare, die es gerade hält | |
| | `firstDay`, `shadow[][]` | Schattenzähler je Tag, ältester zuerst, `SHADOW_DAYS` Zeilen: je 0, 1, 2 getippten Buchstaben (`k*4 + Ergebnis`), ob das fertige Wort mit und ohne Gelerntes in der Leiste stand (`BOTH`, `GENERAL`, `PERSONAL`, `NEITHER`). Nur gezählt mit `activityCounts` | |
| `Effect` (`EngineStats.effect(days)`) | `n[k]`, `with[k]`, `without[k]` | Wörter im Zeitraum und Anteil, bei dem das Wort in der Leiste stand: mit Gelerntem = (BOTH + PERSONAL) / n, ohne = (BOTH + GENERAL) / n | abgeleitet |

`Source.engine` blockiert nicht: Es gibt den zuletzt gelesenen Stand zurück (`null`, solange noch keiner
vorliegt) und liest in einem eigenen Thread neu. Weicht der neue Stand ab, laufen auf dem Main-Thread die
`Insights.engineListeners`; `Settings` zeichnet daraufhin Intelligenz neu, wenn das Fenster vorn
ist. `EngineStats.failed` heißt, dass das Gedächtnis nicht lesbar ist: Die Karten zeigen dann „nicht
verfügbar“ statt „wird geöffnet“ und keinen Fortschritt. Anteile nach Herkunft (getippt, gewählt, korrigiert) sind noch nicht darstellbar, weil
`WordMemory` die Summen je Herkunft nicht nach außen gibt (`// DESIGN-TODO` in `Settings.memoryCard`).

Die Diagnose-Seite unterscheidet „noch nicht verfügbar“ (heute: `source` ist der `Stub`) von „noch
keine Entscheidung“ (echte `Source` liefert `null`).

---

## 5. Aufgaben für die Engine-Seite (nach Priorität, als GitHub Issues #1–#6 angelegt)

Für alle Aufgaben gilt: lokal, abschaltbar, gesperrt in privaten, Passwort- und ausgeschlossenen
Feldern, vom Nutzer löschbar, keine Rohkoordinaten, keine Zeitstempel einzelner Ereignisse. Die
technischen Vorschläge sind Denkanstöße. Die Engine-Seite entscheidet die Umsetzung, solange der Vertrag
erfüllt ist.

### P0 · Redesign-PR prüfen und übernehmen (Voraussetzung)
- **Ziel:** Branch `design/redesign-0.6.0` (Pull Request auf GitHub) nach Prüfung und Freigabe des Nutzers nach `main` mergen.
- **Prüfen:** Logikgleichheit von `Settings.java` (Pref-Keys, Defaults, Intents, Setup, Vault-Aufrufe), `Vault.touchKeys()` nur lesend,
  Build mit dem bestehenden Signierschlüssel, `VERIFY.ps1 -Checks settings` (Design-QA: 17/17), Sichtprüfung auf dem Gerät.
  Die Tastatur ist pixelgleich zu 0.6.0 (Design-QA hat den Tastaturbereich per Pixel-Hash verglichen).

### P1 · Touch-Statistik für die echte Heatmap (höchste Priorität des Nutzers) — Issue #1 (erledigt)
- **Ziel:** `Charts.TouchHeatmap` und `KeyAnalysis` zeigen echte Dichte statt des Leerzustands.
- **Vorschlag:** Pro Profil und Taste ein aggregiertes 2D-Histogramm (9 × 7) der Touch-Position
  relativ zur Taste, dazu Mittelwert x/y, Varianz x/y und n, gedeckelt bzw. mit langsamem Verfall,
  verschlüsselt im Vault (Gruppe `touch` oder eigene Gruppe). Erfasst wird beim normalen Tippen, wenn
  `touchPersonal` aktiv ist, und weiterhin in der Daily Practice. Zugeordnet wird zur
  **beabsichtigten** Taste, also nach angenommener bzw. nicht rückgängig gemachter Korrektur.
  Einzelpunkte werden nicht gespeichert.
- **Bereich:** `SatzIME.resolveTap` / `Board.tapKey` (Touch-Position, Tastenmaße), Bestätigungspfad
  bei Commit, Undo und Korrektur, `Vault`.
- **Schnittstelle:** `Insights.Source.touchStats(ctx, profile)` und `touchProfiles(ctx)`.
  „Reset touch pattern“ (`vault.clear("touch")`) löscht auch die Statistik.
- **Prüfen:** Nach etwa 100 Taps je Taste mit aktivem `touchPersonal` zeigt „Touch accuracy“ →
  „Touch distribution“ Glows. Private Eingabe, Passwortfelder und `touchPersonal = aus` erfassen
  nichts. Nach dem Reset kehrt der Leerzustand zurück.
- **Stand seit PR #42:** Im Alltag erfasst der Schalter `touchEverydayStats` (standardmäßig an),
  unabhängig von `touchPersonal`. Aus denselben Zählfeldern lernt der Touch-Decoder die persönlichen
  Tastenmitten (`TouchModel`). Regel dazu: [docs/PRIVACY.md](../PRIVACY.md).

### P2 · Letzte Autokorrektur-Entscheidung (Diagnose-Screen, vom Nutzer ausdrücklich gewünscht) — Issue #2 (erledigt)
- **Ziel:** Die Seite „Diagnostics“ (Ref. 10) zeigt Eingabe, Kandidaten, Entscheidung, Grund,
  Laufzeit und Signale.
- **Vorschlag:** Ein flüchtiger Datensatz nur im Prozessspeicher, nie persistiert, überschrieben bei
  jeder Bewertung. In privaten und gesperrten Feldern wird er nicht gesetzt bzw. geleert. Er wird nur
  gelesen, wenn der Nutzer die Seite aktiv öffnet.
- **Bereich:** `SpaceCorrection` (best/second-Scores), `SatzIME` (Space-Entscheidung, Undo),
  `Predictor` (Kandidaten).
- **Schnittstelle:** `Insights.Source.lastDecision()` → `CorrectionDecision`.
- **Prüfen:** Nach „isz“ + Space zeigt die Seite „isz → ist“, „Correction applied“ und die
  Laufzeit. Im Passwortfeld erscheint keine Entscheidung. Nach einem Prozessneustart ist der
  Datensatz leer.

**Datenvertrag für die Anzeige:** Ein Kandidat aus einer festen Regel oder einer geübten Korrektur hat keinen numerischen Score (Float.NaN). Die Oberfläche kennzeichnet ihn entsprechend. Numerische Werte sind interne Rangscores; Balken vergleichen Kandidaten innerhalb derselben Entscheidung. Die Laufzeit umfasst Bewertung und den Ersetzungsversuch im Editor. Nach wirksamem Undo bleibt die ursprüngliche Bewertung mit aktualisiertem Grund sichtbar. Prozessende, Deaktivierung und ein sensibler Editor verwerfen die letzte Entscheidung.

### P3 · Lokales Tagesprotokoll — Issue #3 (erledigt)
- **Ziel:** „Learning activity“ zeigt Diagramm, Wochenwert und Lernquellen.
- **Vorschlag:** Aggregierte Tageszähler, 30–90 Tage rollierend, nur Zahlen, verschlüsselt im Vault.
  Gelöscht werden sie mit den bestehenden Reset-Aktionen oder einer eigenen Aktion.
- **Schnittstelle:** `Insights.Source.dailyLog(ctx, days)` → `LearningDailyLog` (fehlende Tage = 0).
- **Prüfen:** Ein angenommener Vorschlag erhöht den heutigen Wert. Private Eingabe zählt nicht.
  Nach einem Tageswechsel rückt die Reihe weiter.

Die produktive Vault-Quelle liefert maximal 30 lokale Tage, auch für kleinere angeforderte Fenster. Nur ein Fenster mit Beobachtungen liefert Daten. Das Zählen beginnt nach ausdrücklichem Einschalten in „Lernaktivität“. Ausschalten pausiert, Löschen entfernt die Tageswerte. Die Korrektursumme schließt sofortige Rücknahmen aus. Ein Touch-Sample entspricht einem bestätigten, für das Histogramm erfassten Tap.

### P4 · Modulstatus verfeinern (klein) — Issue #4 (erledigt)
- **Ziel:** Systemkarte und Kacheln im Hub zeigen auch interne Einschränkungen, z. B. den
  lexikalischen Fallback der Vorhersage oder ein nicht geladenes Diktatmodell.
- **Schnittstelle:** `Insights.modules(ctx)` erweitern (gleiche Klasse, `detail`-Text).
- **Prüfen:** Ist die Vorhersage im Fallback, meldet „prediction“ LIMITED.

Die IME meldet den lexikalischen Rückfall nach Laden oder Ausführen des neuronalen Modells, ein fehlendes Wörterbuch und Fehler beim Aufruf des Erkenners. Systemkarte und Kacheln verwenden denselben Status. Der letzte Erkennungsfehler verfällt beim nächsten erfolgreichen Segment oder beim Ende der IME. Ein absichtlich ruhender Sprachdienst ist einsatzbereit, sofern die Mikrofonfreigabe vorliegt. Die Diagnose ist flüchtig und enthält weder Eingaben noch Audiodaten.

### P5 · Tastengeometrie als Daten (klein) — Issue #5 (erledigt)
- **Ziel:** Visualisierungen bleiben automatisch synchron mit `Board`.
- **Schnittstelle:** Reihen und Einrückungen aus `Board` bereitstellen. Danach ersetzt Design die
  Spiegelung in `Charts.Layout.of()`.
- **Prüfen:** Alle drei Layouts stimmen mit der Tastatur überein.

Board verwendet jetzt `LetterGeometry.of(german, dedicatedUmlauts)`. Jede der drei Zeilen liefert Buchstabenfolge, beidseitiges Randgewicht und Gesamtgewicht. Für die Visualisierung die Breite je Zeile durch ihr eigenes Gesamtgewicht teilen. Die untere Reihe hat in allen Profilen 9,9 Gewichtseinheiten (1,45 + 7 + 1,45). `Charts.Layout.of()` liest seitdem `LetterGeometry` (Reihenbreite je eigenem Gesamtgewicht), die Spiegelung entfällt.

### P6 · Tipp-Test unabhängig vom Emulatorzustand (klein) — Issue #6 (erledigt)
- **Ziel:** `VERIFY -Checks typing` besteht auch auf einem frischen AVD.
- **Bereich:** `app/qa/TypingTest.java`. Der dritte Check erwartet „See you tomorrow“.
- **Prüfen:** `typing` besteht auf einem neu angelegten AVD.

---

## 6. Bekannte offene Punkte (Design)

- Tastatur, Toolbar, `VoiceTrace` und `AlternateKeys` behalten bewusst ihre Palette (siehe oben).
- Pref `accent` (Sage, Ice, Apricot, Lavender) färbt nur die Tastatur. Die Einstellungen bleiben
  immer Satz-Lavendel, und die Zeile zeigt die gewählte Tastaturfarbe als Punkt (Designentscheidung).
- Das Matrix-Theme ist in `Style.Theme` vorhanden (interne Pref `uiTheme`), aber es gibt noch keinen
  Schalter in der Oberfläche.
- Lange Seitentitel stufen sich automatisch auf 26/24 sp ab (die Größe wird beim Messen gewählt).
- Seit Meilenstein 3 liegen alle sichtbaren Texte der Seiten in Ressourcen. Englisch sind noch die
  `contentDescription`s der älteren Charts (`TouchHeatmap`, `KeyAnalysis`, `KeyOffsetMap`) und die
  Dateinamen der Lizenztexte.
- Die Listen-Seiten sind im dritten Teil umgebaut (6.25), ihre Dialoge im vierten (6.26). Die lange Erklärung unter
  „Gemerkte Einträge“ (`entries_detail`) steht wörtlich wie aus PR #64.
- Große Schrift ist bei 130 % auf dem Emulator geprüft (65e54c5 und 60d0bd8), bei 200 % nur Start, Intelligenz, Lernaktivität und Touch im Render.

---

## 7. QA-Hinweise

- **Eigener Emulator:** Design-QA nutzt ein separates AVD (`SatzDesign35`, emulator-5590) und einen eigenen Build-Cache,
  nie den Emulator der Engine-Seite (`KeyboardLab35`, emulator-5576) oder deren Arbeitskopie.
- **Emulator-Absturz:** Mit `-no-audio` stürzt der Emulator-Host (qemu, 0xc0000005) beim
  Systemklickton ab, sobald die Diktatseite geöffnet wird. Mit dem unveränderten 0.6.0-APK ist das
  reproduzierbar, Satz ist also nicht die Ursache. Abhilfe:
  `adb shell settings put system sound_effects_enabled 0`.
- **Screens ohne Emulator rendern (Stufe R):** `app/qa/render/setup.sh` einmalig, dann
  `app/qa/render/render.sh filled all <ordner>` (`empty`, `few`, `-Drender.locale=en`, `-Drender.font=1.3`). Rendert die echten
  Seiten mit Robolectric und nativer Grafik; Einzelheiten und Grenzen in `app/qa/render/README.md`.
  Ersetzt keine Emulatorprüfung: keine Systemleisten, keine Insets, keine Gesten.
- **Theme wechseln (QA):** `-e mode design-theme-matrix` bzw. `design-theme-satz`.
- **Alle Insights-Views mit synthetischen Daten ansehen:** ohne `-w` starten,
  `adb shell am instrument -e mode design-insights -e hold 90 ink.satz.test/ink.satz.DesignFixtures`.
  Die synthetische `Source` lebt nur im Testprozess. In der App erscheinen nie Demo-Daten.
- **Befüllte Touch-Zustände prüfen:**
  `adb shell am instrument -w -e mode design-touch-seed ink.satz.test/ink.satz.DesignFixtures`
  (synthetisch), danach `-e mode design-touch-clean`.
- **Tipp-Regressionstest** (`VERIFY.ps1 -Checks typing`) auf dem frischen Design-AVD: Die ersten zwei
  Prüfungen bestehen. Die dritte scheitert mit „Missing Suggest See you tomorrow“. Das **unveränderte
  0.6.0-APK scheitert auf demselben AVD identisch**. Der Test setzt also Zustand voraus, den
  `emulator-5576` hat (vermutlich ein vorher angelegtes Textkürzel). Ein Regress durch das Design ist
  das nicht. Die Tastatur-Klassen sind unverändert.
