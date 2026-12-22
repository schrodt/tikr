[English](../en/troubleshooting.md) · **Deutsch**

# Häufige Fragen

## App

**Ein kurzer Eintrag ist verschwunden.**
Timer-Einträge unter der Mindestdauer (Standard 1 Minute) werden beim Stoppen oder Projektwechsel verworfen. Die
Dauer stellst du unter *Optionen → Arbeitszeit* ein; 0 schaltet das ab.

**Das Update lässt sich nicht installieren („App nicht installiert“).**
- Von 0.4.1 oder älter: Diese Versionen hatten eine andere Paket-ID. Neue Versionen werden daneben installiert,
  siehe [Erste Schritte](getting-started.md#updates).
- Selbst gebaute APKs sind mit einem anderen Schlüssel signiert als die Release-APKs. Android lehnt dann ein Update
  ab. Entweder die selbst gebaute App deinstallieren (Daten vorher über ein [lokales Backup](app.md#lokales-backup) oder das Nextcloud-Backup sichern) oder bei einer
  Variante bleiben.

**Die App ist abgestürzt.**
Unter *Optionen* steht oben eine Karte mit dem Fehlerbericht. Über „Bericht teilen“ kannst du ihn verschicken, z. B.
als Issue im Repository.

**Fehler „CLEARTEXT communication … not permitted“.**
Ältere Versionen erlaubten keine Verbindungen ohne HTTPS. Ab 0.5.1 funktionieren `http://`-Adressen; aktualisiere die
App.

**Nach dem Umzug auf ein neues Handy übertragen die Verbindungen nichts mehr.**
Zugangsdaten sind aus Sicherheitsgründen nicht im Android-Backup und im lokalen Backup nur, wenn du sie
[verschlüsselt mitgesichert](app.md#verbindungen-im-backup) hast. Trage sonst Token, HMAC-Geheimnis und eigene Header der
Verbindungen neu ein und melde dich bei Nextcloud neu an.

**Nach dem Wechsel auf ein neues Handy lehnt tikr Befehle von Tasker ab.**
Das Token für Befehle ist nicht im Android-Backup. Damit danach nicht jede App Befehle senden kann, lehnt tikr sie ab, bis
du unter *Optionen → Verbindungen → Steuerung durch andere Apps* wieder ein Token einträgst oder „Ohne Token erlauben“
wählst.

**Ein Webhook meldet eine Weiterleitung.**
Die Adresse leitet weiter, und dabei würden die Zeiten verloren gehen. Trage die neue Adresse aus der Meldung ein, oft
fehlt nur `https://`, und sende die fehlgeschlagenen Übertragungen erneut.

**Zeiten eines Projekts kommen bei einer Verbindung nicht an.**
Prüfe im Projekt die Haken unter [Übertragen an](app.md#übertragen-an). Private Projekte gehen nie an TMetric und an
andere Verbindungen nur, wenn du es einschaltest.

## Nextcloud

**Es kommen keine Vorschläge aus dem Kalender.**
- Ist unter *Termine als Arbeitszeit* ein Kalender gewählt?
- Vorgeschlagen werden nur **vergangene** Termine im eingestellten Zeitraum (Standard 14 Tage).
- Ganztägige, abgesagte, abgelehnte, als „frei“ markierte Termine und Termine mit Ausschluss-Stichwort werden
  übersprungen.
- Verworfene Vorschläge kommen nicht wieder.
- Android kann den Abruf im Hintergrund verzögern. Beim Öffnen der App und über „Abrufen“ wird sofort abgerufen.

**Ein Kalender fehlt in der Auswahl.**
tikr zeigt alle Kalender, die dein Nextcloud-Konto sehen kann, auch geteilte. Fehlt einer, prüfe in der Nextcloud,
ob er für dein Konto freigegeben ist, und trenne und verbinde Nextcloud in tikr neu.

## TMetric

**Ein Eintrag in TMetric wurde gekürzt oder ist verschwunden.**
TMetric erlaubt keine Überschneidungen. Hat tikr eine Zeit übertragen, die sich mit einem bestehenden Eintrag
überschneidet, kürzt oder ersetzt TMetric diesen. Erfasse eine Zeitspanne nur an einer Stelle.

**In TMetric läuft kein Timer, obwohl er in tikr läuft.**
- Ist das Projekt von der Übertragung ausgenommen oder hat es kein Gegenstück in TMetric?
- War das Handy beim Start offline? tikr startet den Timer in TMetric nur, wenn das Startereignis höchstens 15
  Minuten alt ist. Der fertige Eintrag wird nach dem Stoppen trotzdem übertragen.

**Ein in TMetric gestarteter Timer erscheint nicht in tikr.**
Der Schalter „Timer aus TMetric übernehmen“ muss eingeschaltet sein. Bei geschlossener App fragt tikr nur etwa alle
15 Minuten nach.

## Server

**Unter `http://<server>:8000/` steht „Not Found“.**
Es läuft ein Image älter als 0.5.3. Siehe [Updates](server.md#updates).

**TrueNAS zeigt immer Version 1.0.0.**
Diese Nummer vergibt TrueNAS für eigene Apps. Die tatsächliche Version zeigen `/health` und die Weboberfläche.

**Mit `latest` kommt keine neue Version.**
`latest` zeigt nur auf fertige Versionen, nicht auf Vorabversionen. Außerdem lädt Docker ein vorhandenes Image nicht neu. Eine feste Version eintragen oder `pull_policy: always` setzen, siehe
[Updates](server.md#updates).

**Das Image lässt sich nicht herunterladen („denied“ oder „unauthorized“).**
Das Paket auf ghcr.io ist privat. Im GitHub-Repository unter *Packages → tikr-server → Package settings* die
Sichtbarkeit auf „Public“ stellen oder Zugangsdaten für `ghcr.io` hinterlegen.

**Die App meldet beim Senden an den Server einen Fehler.**
- `401`: Token in der App und `ZE_API_TOKEN` stimmen nicht überein.
- Keine Verbindung: Ist der Server vom Handy aus erreichbar (gleiches Netz, VPN)? Im Browser des Handys
  `http://<server>:8000/health` öffnen.
- Unter *Optionen → Verbindungen* stehen zu jeder Schnittstelle der letzte Fehler und die Zahl offener oder
  fehlgeschlagener Übertragungen.
