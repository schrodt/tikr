[← Übersicht](README.md)

# Google Play: Einrichtung und Veröffentlichung

Checkliste für die Play-Version von tikr. Was hier steht, beruht auf dem Stand von Ende 2026 und ist **beim
Einrichten in der Play Console zu prüfen**: Google ändert Anforderungen und Bezeichnungen regelmäßig.

## Was im Repository vorbereitet ist

| Was | Wo |
|---|---|
| Build-Variante `play` (gleiche Paket-ID `app.tikr`, ohne Ko-fi/Sponsors) | `android/app/build.gradle.kts` |
| App Bundle (`.aab`) bei jedem Release, signiert mit dem Release-Schlüssel (= Upload-Schlüssel) | Artefakt `tikr-<version>-play` des Release-Laufs im öffentlichen Repository |
| Store-Texte Deutsch und Englisch | `fastlane/metadata/android/<sprache>/` (`title.txt`, `short_description.txt`, `full_description.txt`) |
| Screenshots (Smartphone 1080 × 1920, Tablets 1350 × 2400 und 2560 × 1440), Feature-Grafik 1024 × 500, Icon 512 × 512 | `fastlane/metadata/android/<sprache>/images/` |
| Datenschutzerklärung | [`docs/de/privacy.md`](privacy.md), [`docs/en/privacy.md`](../en/privacy.md) |
| Premium-Sperre (noch ohne Kauf) | `app.tikr.premium`, siehe [Entwicklung](development.md#build-varianten-und-premium) |

Bilder neu erzeugen: siehe `docs/tools/update-store-screenshots.py` und `docs/tools/make-feature-graphic.js`.

## 1. Vor dem Start

- [ ] **Datenschutzerklärung ausfüllen:** Name, Anschrift und E-Mail unter „Verantwortlich“ in
      `docs/de/privacy.md` und `docs/en/privacy.md` eintragen und veröffentlichen (Release). Die Adresse für die
      Play Console ist dann `https://github.com/schrodt/tikr/blob/main/docs/de/privacy.md`.
- [ ] **Entwicklerkonto** (privat) anlegen: einmalige Gebühr, Identitätsprüfung mit Ausweis.
- [ ] **Händlerstatus:** Wer später In-App-Käufe anbietet, gilt als Händler; dann zeigt Google Name, Anschrift,
      E-Mail und Telefon öffentlich. Dafür die geschäftlichen Freelancer-Kontaktdaten verwenden.
- [ ] **Testpflicht für neue private Konten:** Vor der Veröffentlichung ist ein geschlossener Test nötig, zuletzt
      mit mindestens 12 Testern über 14 Tage. Tester früh suchen.
- [ ] **Ziel-SDK prüfen:** Google verlangt für neue Apps und Updates ein aktuelles `targetSdk`. tikr nutzt 36;
      ob das noch reicht, steht in der Play Console unter „Richtlinienstatus“ bzw. in der Google-Hilfe „Target API level
      requirements“.

## 2. App anlegen

- [ ] Name: **tikr – Zeiterfassung**, Standardsprache **Deutsch (de-DE)**, App, **kostenlos**.
- [ ] Kategorie: **Produktivität**; Tags z. B. Zeiterfassung, Stundenzettel.
- [ ] Kontakt-E-Mail für den Store-Eintrag (öffentlich sichtbar).

## 3. App-Signatur

Google Play signiert Apps selbst („Play App Signing“). Dabei gibt es zwei Schlüssel:

- **App-Signaturschlüssel:** damit sind die bei Nutzern installierten APKs signiert. **Google erzeugt ihn
  (entschieden).** Er ist damit ein anderer als der Schlüssel der GitHub-APKs.
- **Upload-Schlüssel:** damit lädst du das App Bundle hoch. Das ist der vorhandene Release-Schlüssel, mit dem der
  Release-Lauf signiert. Geht er verloren oder in fremde Hände, lässt er sich bei Google zurücksetzen.

In der Play Console beim ersten Hochladen die Voreinstellung **„Von Google generierter Schlüssel“** beibehalten und
keinen eigenen Schlüssel hochladen. Die Wahl lässt sich nachträglich nicht ändern.

**Folge für Nutzer:** GitHub-/F-Droid-Version und Play-Version haben dieselbe Paket-ID, aber verschiedene
Signaturen. Android installiert die eine nicht über die andere. Wechseln geht so: in tikr ein lokales Backup
erstellen, tikr deinstallieren, die andere Version installieren, Backup einspielen.

Gründe für getrennte Schlüssel: Der Play Store ersetzt keine von GitHub installierte Version durch die
Play-Version, und ein abhandengekommener GitHub-Schlüssel betrifft die Play-Version nicht.

## 4. Erste Version hochladen

1. Release in `tikr-dev` anlegen wie gewohnt.
2. Im öffentlichen Repository den Lauf **Release** öffnen, Artefakt **tikr-<version>-play** herunterladen und
   entpacken.
3. Play Console → **Testen → Interner Test** → neuen Release erstellen → `tikr-<version>-play.aab` hochladen.
4. Versionshinweise aus den Release Notes kürzen (höchstens 500 Zeichen je Sprache).
5. Danach **Geschlossener Test** mit den Testern, nach der Testphase **Produktion**.

**Versionscodes:** Jede Version braucht einen höheren Code als die vorige. tikr berechnet ihn aus der
Versionsnummer, Vorabversionen liegen davor (0.8.0-rc1 → 80051, 0.8.0 → 80099). Eine einmal hochgeladene Version
lässt sich nicht erneut hochladen.

## 5. Store-Eintrag

Unter **Wachsen → Store-Präsenz → Haupteintrag im Play Store** aus `fastlane/metadata/android/` übernehmen:

- [ ] App-Name, Kurzbeschreibung (höchstens 80 Zeichen), Beschreibung (höchstens 4000 Zeichen)
- [ ] App-Symbol `images/icon.png`, Feature-Grafik `images/featureGraphic.png`
- [ ] Smartphone-Screenshots `images/phoneScreenshots/` (8 Stück)
- [ ] Tablet-Screenshots `images/sevenInchScreenshots/` und `images/tenInchScreenshots/` (je 5 Stück)
- [ ] Übersetzung **Englisch (en-US)** mit den Texten und Bildern aus `en-US/` hinzufügen

## 6. App-Inhalte (Richtlinien)

Vorschläge für die Formulare unter **Richtlinien → App-Inhalte**. Beim Ausfüllen mit der Google-Hilfe abgleichen.

| Formular | Antwort |
|---|---|
| Datenschutzerklärung | Adresse aus Schritt 1 |
| Werbung | Keine Werbung |
| App-Zugriff | Alle Funktionen ohne Anmeldung nutzbar. Hinweis: Verbindungen (Nextcloud, TMetric, Webhooks) brauchen eigene Konten der Nutzer und sind optional |
| Altersfreigabe (IARC) | Kategorie „Dienstprogramme, Produktivität, Kommunikation oder Sonstiges“; alle Fragen zu Gewalt, Sexualität, Sprache, Drogen, Glücksspiel: Nein; Nutzer interagieren nicht miteinander, keine Standortweitergabe, keine digitalen Käufe (bis Premium kommt) |
| Zielgruppe | 18 Jahre und älter; App spricht Kinder nicht an |
| Nachrichten-App, Behörden-App, Finanzfunktionen, Gesundheit | Nein |
| Datensicherheit | siehe unten |

### Datensicherheit (Vorschlag)

Google wertet Daten als „erhoben“, sobald die App sie vom Gerät überträgt, auch an Dienste, die Nutzer selbst
einrichten. Vorsichtige Angaben:

- **Werden Daten erhoben oder geteilt?** Ja (erhoben), nicht geteilt. Übertragungen an Nextcloud, TMetric,
  Webhooks und eigene Server geschehen nur auf Einrichtung durch den Nutzer.
- **Datentypen**, jeweils *optional* und *für App-Funktionen*:
  - *Kalender → Kalendertermine* (Vorschläge aus gewählten Kalendern)
  - *App-Aktivität → Sonstige nutzergenerierte Inhalte* (Zeiteinträge, Notizen, Projekte)
  - *Geräte- oder andere IDs* (zufällige Geräte-ID in Webhooks und Abgleich)
- **Verschlüsselung bei der Übertragung:** Nein, weil Nutzer für eigene Server auch `http://` eintragen können.
  Wird das später verboten, hier „Ja“ wählen.
- **Löschung:** Daten liegen auf dem Gerät und lassen sich in der App löschen oder durch Deinstallation entfernen;
  es gibt kein Konto beim Entwickler.

## 7. Berechtigungen

- **Kalender lesen** (`READ_CALENDAR`): keine eingeschränkte Berechtigung; die Begründung steht in der
  Datenschutzerklärung. Falls Google nachfragt: „Termine aus vom Nutzer gewählten Kalendern als Arbeitszeit
  vorschlagen; nur lesend.“
- Vibration, Benachrichtigungen, Internet: keine Angaben nötig.

## 8. Später

- **Premium-Kauf** über Google Play Billing (Unterstützer-Stufen) mit Premium-Seite und „Käufe wiederherstellen“.
- Store-Texte in weiteren Sprachen (Texte der App gibt es in 12 Sprachen).
