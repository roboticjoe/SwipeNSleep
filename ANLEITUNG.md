# SwipeNSleep 😴 – Anleitung

Eine kleine Android-App, die deine Bluetooth-Kamera-Fernbedienung umfunktioniert:

- **Swipe-Taste:** wischt in TikTok / YouTube Shorts zum nächsten Video
- **Wach-Taste:** Wird sie (oder die Swipe-Taste) länger als X Sekunden nicht gedrückt,
  wird die Medienlautstärke auf 0 gestellt, das Video pausiert und optional der
  Bildschirm gesperrt. Perfekt zum Einschlafen.

## 1. App bauen (einmalig, ca. 15 Minuten)

1. **Android Studio** installieren: https://developer.android.com/studio (kostenlos)
2. Android Studio öffnen → **"Open"** → diesen Ordner `SwipeNSleep` auswählen
3. Warten, bis Gradle alles heruntergeladen hat (unten rechts läuft ein Balken)
4. Am Handy **Entwickleroptionen + USB-Debugging** aktivieren:
   - Einstellungen → Über das Telefon → 7× auf "Build-Nummer" tippen
   - Einstellungen → Entwickleroptionen → "USB-Debugging" an
5. Handy per USB anschließen → in Android Studio oben dein Gerät auswählen → **▶ Run**
   - Die App wird direkt installiert.

(Alternativ: Build → Build APK, die APK aufs Handy kopieren und installieren.)

## 2. Einrichten (in der App, Reihenfolge der Buttons)

1. **Bedienungshilfen öffnen** → dort "SwipeNSleep Tastendienst" aktivieren.
   (Nötig, damit die App Tasten abfangen und Wischgesten ausführen darf.)
2. Fernbedienung per Bluetooth koppeln (wie gewohnt in den Bluetooth-Einstellungen).
3. **Swipe-Taste anlernen** drücken → dann die gewünschte Taste auf der
   Fernbedienung drücken. Fertig.
4. **Wach-Taste anlernen** → die andere Taste drücken.
5. Timeout einstellen (Standard 60 Sekunden), optional "Bildschirm sperren" anhaken.
6. **Einschlaf-Modus starten**, TikTok/YouTube öffnen, losswipen. 🎉

Hinweis: Das Drücken der Swipe-Taste setzt den Einschlaf-Timer ebenfalls zurück –
solange du swipst, bist du ja offensichtlich wach.

## Bekannte Eigenheiten

- **Fernbedienung schaltet sich ab:** Viele billige Modelle gehen nach ein paar
  Minuten ohne Tastendruck in den Schlafmodus und trennen die Verbindung.
  Da du aber ohnehin regelmäßig drückst, ist das meist kein Problem.
- **Beide Tasten senden denselben KeyCode:** Bei manchen Fernbedienungen senden
  iOS- und Android-Taste identische Codes. Dann funktioniert nur eine Taste –
  in dem Fall einfach dieselbe Taste für Swipe UND Wachbleiben anlernen
  (Swipen hält dich ja ohnehin "wach").
- **Swipe-Position:** Die Geste wischt mittig von 70 % nach 25 % Bildschirmhöhe.
  Falls TikTok mal nicht reagiert, kann man die Werte in
  `SwipeNSleepService.kt` → `performSwipeUp()` anpassen.
