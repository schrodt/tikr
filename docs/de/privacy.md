[English](../en/privacy.md) · **Deutsch**

# Datenschutzerklärung für tikr

Stand: 22.12.2026

tikr ist eine Zeiterfassungs-App für Android. Diese Erklärung gilt für die App aus Google Play, von GitHub und aus
F-Droid. Der optionale tikr-Server wird von dir selbst betrieben und ist nicht Teil dieser Erklärung.

## Verantwortlich

Alexander Schrodt
Universitätsplatz 12, 34130 Kassel, Deutschland
E-Mail: tikr@alexschrodt.de

## Kurz gesagt

- tikr braucht **kein Konto** und enthält **keine Werbung, kein Tracking und keine Analyse-Dienste**.
- Alle Daten liegen **auf deinem Gerät**. Der Entwickler erhält keine Daten aus der App.
- Daten verlassen dein Gerät nur an Dienste, die **du selbst einrichtest**, und nur dorthin.

## Welche Daten tikr verarbeitet

Auf deinem Gerät speichert tikr:

- **Zeiteinträge:** Beginn, Ende, Pausen, Projekt, Notiz, Tags, „abrechenbar“
- **Projekte, Kunden und Tags**, z. B. Namen, Farben, Stundensätze
- **Einstellungen**, z. B. Tagessoll, Design, Sprache
- **Zugangsdaten der Verbindungen**, die du einrichtest, z. B. Nextcloud-App-Passwort, TMetric-Token,
  Webhook-Adressen und -Schlüssel
- **Eine zufällige Geräte-ID**, die beim ersten Start erzeugt wird. Sie dient nur dazu, Einträge mehrerer Geräte
  beim Abgleich auseinanderzuhalten, und lässt keinen Rückschluss auf dich oder dein Gerät zu.

## Weitergabe an Dienste, die du einrichtest

Nur wenn du eine Verbindung einrichtest, sendet tikr Daten direkt an diesen Dienst:

| Verbindung | Was gesendet wird | Empfänger |
|---|---|---|
| Nextcloud | Zeiteinträge als Kalendertermine, Berichte als Dateien, Backup und Abgleichsdaten; Abruf der gewählten Kalender | deine Nextcloud |
| Kalender (CalDAV) | nur Abruf der gewählten Kalender | dein CalDAV-Anbieter |
| Projektübersicht | Zeiteinträge geteilter Projekte mit Notiz und Personenkennung; Abruf der Projektliste | die von dir eingetragene Adresse |
| TMetric | Zeiteinträge und laufende Timer; Abruf von Projekten, Einträgen und Timern | TMetric (Devart) |
| Webhooks und eigener Server | Ereignisse zu Zeiteinträgen samt Projekt, Notiz, Tags und Geräte-ID | die von dir eingetragene Adresse |

Für die Verarbeitung bei diesen Diensten gelten deren eigene Datenschutzbestimmungen. tikr überträgt
verschlüsselt (HTTPS), außer du trägst selbst eine unverschlüsselte Adresse (http://) ein, z. B. für einen Server
im Heimnetz.

## Suche nach neuen Versionen (nur GitHub-APK)

Die APK von GitHub fragt einmal täglich die öffentliche Release-Liste bei GitHub ab (`api.github.com`). Dabei
erfährt GitHub deine IP-Adresse und dass die Anfrage von tikr kommt; Daten aus der App werden nicht gesendet. Die
Suche lässt sich unter **Optionen → Über tikr** abschalten. Die Version aus Google Play sucht nicht selbst.

## Fehlerberichte

tikr sendet keine Fehlerberichte von selbst. Unter *Optionen → Über tikr → Fehler melden* oder nach einem Absturz
kannst du eine E-Mail an tikr@alexschrodt.de öffnen. Vor dem Senden siehst du den Inhalt und kannst ihn ändern.
Der Diagnosebericht enthält App-, Android- und Geräteangaben, Einstellungen zur Darstellung, Anzahlen, Art und Zustand
der Verbindungen und Widget-Größen, aber keine Zeiten, Namen, Notizen, Adressen oder Zugangsdaten. Ein
Absturzbericht enthält die technische Fehlermeldung; darin können in Einzelfällen Angaben aus deinen Daten stehen.
Deine E-Mail-Adresse und den Inhalt verwenden wir nur, um den Fehler zu bearbeiten, und löschen sie, wenn er erledigt
ist. Du kannst die Löschung auch früher verlangen.

## Berechtigungen

- **Internet und Netzwerkstatus:** für die Verbindungen oben.
- **Benachrichtigungen:** laufender Timer und, falls eingeschaltet, Hinweise zu Verbindungsproblemen und
  Erinnerungen ans Ein- und Ausstempeln.
- **Beim Systemstart ausführen:** um eingeschaltete Erinnerungen nach einem Neustart wieder zu planen.
- **Kalender lesen:** nur wenn du Gerätekalender für Arbeitszeit-Vorschläge auswählst. tikr liest nur die gewählten
  Kalender und verändert sie nicht.
- **Vibration:** nur wenn du sie unter Barrierefreiheit einschaltest.

## Dateien, Export und Backup

PDF, CSV, JSON, iCal und Backups erstellt tikr nur auf deine Anweisung und speichert oder teilt sie dort, wo du es
im Android-Dialog auswählst. Backups enthalten Zugangsdaten nur, wenn du das ausdrücklich auswählst, und dann mit
deinem Passwort verschlüsselt.

Ist das Android-Backup eingeschaltet, sichert Android die Daten von tikr in deinem Google-Konto. Passwörter, Tokens,
HMAC-Geheimnisse und eigene Header sind davon ausgenommen; nach einer Wiederherstellung trägst du sie neu ein.
Adressen von Webhooks sind enthalten, auch wenn darin ein Schlüssel steht.

## Links zu anderen Seiten

Unter „Über tikr“ führen Links zu GitHub (Lizenz, Quellcode) und in der Version von GitHub und F-Droid zu Ko-fi und
GitHub Sponsors. Sie werden erst beim Antippen im Browser geöffnet; dann gelten die Bestimmungen dieser Seiten.

## Speicherdauer und Löschen

Die Daten bleiben auf deinem Gerät, bis du sie in der App löschst oder tikr deinstallierst. Daten, die bereits an
einen von dir eingerichteten Dienst übertragen wurden, löschst du dort.

## Deine Rechte

Da der Entwickler keine Daten aus der App erhält, liegen alle Daten unter deiner Kontrolle. Bei Fragen zum
Datenschutz erreichst du den Verantwortlichen über die oben genannte Adresse. Du hast außerdem das Recht, dich bei
einer Datenschutz-Aufsichtsbehörde zu beschweren.

## Änderungen

Ändert sich, wie tikr mit Daten umgeht, wird diese Erklärung angepasst. Die aktuelle Fassung steht immer unter
https://github.com/schrodt/tikr/blob/main/docs/de/privacy.md.
