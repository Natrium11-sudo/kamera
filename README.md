# Kamera

Android-Kamera-App für Jonte. Vollbild-Sucher, wenig Bedienelemente, viele Funktionen.

## Funktionen

- **Foto, Retro, Pro, Moment, Video** – Modi am unteren Rand wischen
- **Retro**: CCD-Look wie alte Digitalkameras aus den 2000ern – warme Farben, harter Kontrast, Körnung, Vignette, harter Blitz
- **Pro**: ISO, Verschlusszeit und manueller Fokus als Leiste von rechts, dazu Live-Histogramm und Fokus-Peaking
- **Film-Looks**: Standard, Fuji, Warm, Schwarzweiß, CCD – live im Sucher (Farbfilter ab Android 12) und fest im gespeicherten Foto
- **Moment**: ca. 3 Sekunden durchgehend aufnehmen, dann durch die Bilder wischen und eins behalten
- **Fokus**: Tippen setzt den Fokus, nochmal tippen sperrt ihn (AF-LOCK), tippen im gesperrten Zustand fokussiert neu. Zwei Finger = Zoom
- **RAW (DNG)** zusätzlich zum JPEG, wenn das Gerät es kann (Foto & Pro)
- **Galerie** mit den eigenen Bildern, Einstellungen (RAW, Auflösung, Speicherort, Raster) oben rechts
- Alles, was Kamera-Hardware braucht (RAW, manuelle Belichtung, manueller Fokus, Blitz), wird vorher geprüft. Kann das Gerät es nicht, bleibt der Regler aus oder zeigt „n/v“ und die App läuft weiter.

## Aufbau

```
app/src/main/java/de/jonte/kamera/
  MainActivity.kt            Einstieg, Compose, ViewModel-Factory
  CameraViewModel.kt         gesamter UI-Zustand + Logik (testbar ohne Gerät)
  core/                      reine Kotlin-Logik: FilmLook, Histogram, FocusPeaking,
                             FocusControl (Tippen/Sperren), ManualControls (ISO/Zeit/Fokus),
                             MomentBurst, Settings, Capabilities
  camera/                    CameraController (Schnittstelle) + CameraXController
                             (CameraX 1.5, Camera2-Interop für ISO/Zeit/Fokus/RAW),
                             LookProcessor (Farbe + Korn + Vignette für gespeicherte Fotos)
  data/                      AndroidImageStore (MediaStore), PrefsSettingsStore
  ui/                        CameraScreen, GalleryScreen, Components, Theme
app/src/test/                Unit-Tests für core-Logik und CameraViewModel (mit Fake-Controller)
.github/workflows/           ci.yml (Build-Check bei Push/PR), release.yml (Tag → Release mit APK)
```

Der ViewModel spricht nur über die Schnittstelle `CameraController` mit der Kamera. Im Test steht dafür ein Fake dahinter, deshalb laufen alle Zustands- und Bedienlogik-Tests ohne Handy.

## Release

Ein Tag wie `v1.0.0` starten lassen:

```
git tag v1.0.0
git push origin v1.0.0
```

GitHub Actions baut dann die Debug-APK (mit Debug-Key signiert), benennt sie in `Kamera-1.0.0.apk` um und hängt sie an das Release unter „Releases“ an. Der Tag enthält nur Zahlen (`v1.0.0`), die Version der App ist `1.0.0`.

## Selbst bauen

```
gradle testDebugUnitTest assembleDebug
```

APK danach: `app/build/outputs/apk/debug/app-debug.apk`

Voraussetzungen: JDK 17, Gradle 8.9, Android SDK Platform 35, Build-Tools 34. In GitHub Actions übernimmt `gradle/actions/setup-gradle` das Gradle 8.9.
