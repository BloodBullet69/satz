# Lucide Icons

- Quelle: [lucide.dev](https://lucide.dev/icons/), npm-Paket `lucide-static`, **Version 1.66.0**
- Lizenz: **ISC** (einige ältere Icons zusätzlich MIT/Feather) – siehe `LICENSE`.
  Erlaubt kommerzielle Nutzung, Änderung und Weitergabe; der Lizenztext muss mitgeliefert werden
  (z. B. auf einer „Open-Source-Lizenzen“-Seite der App).

| Ordner | Inhalt |
|---|---|
| `svg/` | 77 kuratierte Original-SVGs (unverändert) |
| `android-drawable/` | dieselben Icons als Android-VectorDrawable (`ic_lucide_<name>.xml`, 24 dp, weiße Striche, Tint beim Verwenden) |

## Verwendung

```kotlin
Icon(painterResource(R.drawable.ic_lucide_brain), contentDescription = null, tint = SatzTheme.colors.accent)
```
```xml
<ImageView android:src="@drawable/ic_lucide_brain" app:tint="@color/satz_accent" … />
```

Nur die tatsächlich benötigten Drawables ins App-Modul kopieren.

## Weitere Icons hinzufügen

```bash
# 1. SVG laden (gleiche Version pinnen)
curl -o assets/lucide/svg/<name>.svg https://cdn.jsdelivr.net/npm/lucide-static@1.66.0/icons/<name>.svg
# 2. Konvertieren (Python 3, nur Standardbibliothek)
# im Ordner docs/design ausführen; danach benötigte Dateien nach app/res/drawable/ kopieren
python tools/lucide_to_vector.py assets/lucide/svg assets/lucide/android-drawable
```

Der Konverter wandelt `circle`, `rect` (inkl. `rx`), `line`, `polyline`, `polygon`, `ellipse` in
Pfade um und schreibt Pfaddaten mit expliziten Trennzeichen, weil kompakte SVG-Arc-Flags
(`a4 4 0 01-3-4`) von manchen Android-`PathParser`-Versionen falsch gelesen werden.
Optionen: `--stroke 1.75` (dünnere Variante), `--prefix ic_`.
Namensübersicht aller Icons: https://lucide.dev/icons/
