// tikr-Server – Weboberfläche (nur Ansicht). Spricht dieselbe API wie alle anderen Clients,
// das Token bleibt im Browser (sessionStorage bzw. bei „Angemeldet bleiben“ localStorage).
"use strict";

const KEY = "tikr-token";
const NAME_KEY = "tikr-report-name";
const LANG_KEY = "tikr-lang";
const $ = (id) => document.getElementById(id);
const state = { token: null, from: null, to: null, range: "this-week" };

// ------------------------------------------------------------------ Sprache

const I18N = {
  "de": {
    "title": "tikr-Server",
    "language": "Sprache",
    "logout": "Abmelden",
    "login.title": "Anmelden",
    "login.hint1": "Gib das Token ein, das du beim Einrichten des Servers als",
    "login.hint2": "festgelegt hast.",
    "login.token": "Token",
    "login.remember": "Angemeldet bleiben (in diesem Browser speichern)",
    "login.submit": "Anmelden",
    "login.wrong": "Das Token stimmt nicht.",
    "login.unreachable": "Server nicht erreichbar: {0}",
    "login.again": "Bitte erneut anmelden.",
    "tokenInvalid": "Token ungültig",
    "range": "Zeitraum",
    "range.this-week": "Diese Woche",
    "range.last-week": "Letzte Woche",
    "range.this-month": "Dieser Monat",
    "range.last-month": "Letzter Monat",
    "from": "von",
    "to": "bis",
    "refresh": "Aktualisieren",
    "csv": "CSV herunterladen",
    "client": "Kunde",
    "project": "Projekt",
    "all": "alle",
    "billableOnly": "nur abrechenbar",
    "report": "Bericht",
    "stat.total": "Arbeitszeit",
    "stat.count": "Einträge",
    "stat.amount": "Abrechenbar",
    "stat.last": "Zuletzt empfangen",
    "stat.nothing": "noch nichts",
    "totals": "Summen",
    "groupBy": "Gruppieren nach",
    "group.project": "nach Projekt",
    "group.client": "nach Kunde",
    "group.day": "nach Tag",
    "group.tag": "nach Schlagwort",
    "group.noProject": "(ohne Projekt)",
    "group.noClient": "(ohne Kunde)",
    "group.noTag": "(ohne Tag)",
    "group.empty": "Keine abgeschlossenen Einträge im Zeitraum.",
    "runningHint": "Laufende Timer zählen erst mit, wenn sie gestoppt sind.",
    "entries": "Einträge",
    "entries.empty": "Keine Einträge im Zeitraum.",
    "col.date": "Datum",
    "col.time": "Zeit",
    "col.break": "Pause",
    "col.duration": "Dauer",
    "col.project": "Projekt",
    "col.note": "Notiz",
    "col.tags": "Tags",
    "col.received": "Empfangen",
    "col.event": "Ereignis",
    "col.entry": "Eintrag",
    "col.device": "Gerät",
    "paused": " Pause",
    "running": " läuft",
    "noProject": "ohne Projekt",
    "total": "Summe",
    "events": "Zuletzt empfangene Ereignisse",
    "events.empty": "Noch keine Ereignisse empfangen. Richte in der App unter Optionen → Erweitert einen Webhook auf diesen Server ein und tippe auf „Test senden“.",
    "health.ok": "Server läuft",
    "health.bad": "Server antwortet nicht",
    "version.dev": "(Entwicklung)",
    "version.title": "Server-Version {0}",
    "error.load": "Fehler beim Laden: {0}",
    "error.report": "Bericht konnte nicht geladen werden: {0}",
    "error.csv": "CSV-Export fehlgeschlagen: {0}",
    "r.name": "Name auf dem Bericht",
    "r.namePlaceholder": "z. B. Max Mustermann",
    "r.days": "Tagesübersicht",
    "r.entries": "Einzelne Einträge",
    "r.sign": "Unterschriftszeilen",
    "r.back": "Zurück",
    "r.print": "Drucken / als PDF",
    "r.hint": "Zum Speichern als PDF im Druckdialog „Als PDF speichern“ wählen. Laufende Timer sind nicht enthalten.",
    "r.title": "Stundennachweis",
    "r.period": "Zeitraum",
    "r.personName": "Name",
    "r.selection": "Auswahl",
    "r.billableOnly": "nur abrechenbare Einträge",
    "r.empty": "Im gewählten Zeitraum gibt es keine abgeschlossenen Einträge für diese Auswahl.",
    "r.workTime": "Arbeitszeit",
    "r.decimal": "Dezimal",
    "r.workDays": "Arbeitstage",
    "r.entryCount": "Einträge",
    "r.amount": "Betrag",
    "r.projects": "Projekte",
    "r.hours": "Stunden",
    "r.rate": "Satz",
    "r.dailyOverview": "Tagesübersicht",
    "r.start": "Beginn",
    "r.end": "Ende",
    "r.entriesTitle": "Einträge",
    "r.signSelf": "Datum, Unterschrift",
    "r.signClient": "Datum, Unterschrift Auftraggeber/in",
    "r.footer": "Erstellt am {0} mit tikr",
    "footer": "Nur Ansicht – Einträge bearbeitest du in der tikr-App.",
  },
  "en": {
    "title": "tikr server",
    "language": "Language",
    "logout": "Sign out",
    "login.title": "Sign in",
    "login.hint1": "Enter the token you set as",
    "login.hint2": "when setting up the server.",
    "login.token": "Token",
    "login.remember": "Stay signed in (save in this browser)",
    "login.submit": "Sign in",
    "login.wrong": "The token is not correct.",
    "login.unreachable": "Server not reachable: {0}",
    "login.again": "Please sign in again.",
    "tokenInvalid": "Invalid token",
    "range": "Period",
    "range.this-week": "This week",
    "range.last-week": "Last week",
    "range.this-month": "This month",
    "range.last-month": "Last month",
    "from": "from",
    "to": "to",
    "refresh": "Refresh",
    "csv": "Download CSV",
    "client": "Client",
    "project": "Project",
    "all": "all",
    "billableOnly": "billable only",
    "report": "Report",
    "stat.total": "Working time",
    "stat.count": "Entries",
    "stat.amount": "Billable",
    "stat.last": "Last received",
    "stat.nothing": "nothing yet",
    "totals": "Totals",
    "groupBy": "Group by",
    "group.project": "by project",
    "group.client": "by client",
    "group.day": "by day",
    "group.tag": "by tag",
    "group.noProject": "(no project)",
    "group.noClient": "(no client)",
    "group.noTag": "(no tag)",
    "group.empty": "No completed entries in this period.",
    "runningHint": "Running timers are only counted once they are stopped.",
    "entries": "Entries",
    "entries.empty": "No entries in this period.",
    "col.date": "Date",
    "col.time": "Time",
    "col.break": "Break",
    "col.duration": "Duration",
    "col.project": "Project",
    "col.note": "Note",
    "col.tags": "Tags",
    "col.received": "Received",
    "col.event": "Event",
    "col.entry": "Entry",
    "col.device": "Device",
    "paused": " paused",
    "running": " running",
    "noProject": "no project",
    "total": "Total",
    "events": "Recently received events",
    "events.empty": "No events received yet. In the app, set up a webhook to this server under Options → Advanced and tap “Send test”.",
    "health.ok": "Server running",
    "health.bad": "Server not responding",
    "version.dev": "(development)",
    "version.title": "Server version {0}",
    "error.load": "Error while loading: {0}",
    "error.report": "Could not load the report: {0}",
    "error.csv": "CSV export failed: {0}",
    "r.name": "Name on the report",
    "r.namePlaceholder": "e.g. Jane Doe",
    "r.days": "Daily overview",
    "r.entries": "Individual entries",
    "r.sign": "Signature lines",
    "r.back": "Back",
    "r.print": "Print / save as PDF",
    "r.hint": "To save as PDF, choose “Save as PDF” in the print dialog. Running timers are not included.",
    "r.title": "Timesheet",
    "r.period": "Period",
    "r.personName": "Name",
    "r.selection": "Selection",
    "r.billableOnly": "billable entries only",
    "r.empty": "There are no completed entries for this selection in the chosen period.",
    "r.workTime": "Working time",
    "r.decimal": "Decimal",
    "r.workDays": "Working days",
    "r.entryCount": "Entries",
    "r.amount": "Amount",
    "r.projects": "Projects",
    "r.hours": "Hours",
    "r.rate": "Rate",
    "r.dailyOverview": "Daily overview",
    "r.start": "Start",
    "r.end": "End",
    "r.entriesTitle": "Entries",
    "r.signSelf": "Date, signature",
    "r.signClient": "Date, client signature",
    "r.footer": "Created on {0} with tikr",
    "footer": "View only – you edit entries in the tikr app.",
  },
  "es": {
    "title": "Servidor tikr",
    "language": "Idioma",
    "logout": "Cerrar sesión",
    "login.title": "Iniciar sesión",
    "login.hint1": "Introduce el token que definiste como",
    "login.hint2": "al configurar el servidor.",
    "login.token": "Token",
    "login.remember": "Mantener la sesión (guardar en este navegador)",
    "login.submit": "Iniciar sesión",
    "login.wrong": "El token no es correcto.",
    "login.unreachable": "Servidor no accesible: {0}",
    "login.again": "Vuelve a iniciar sesión.",
    "tokenInvalid": "Token no válido",
    "range": "Periodo",
    "range.this-week": "Esta semana",
    "range.last-week": "Semana pasada",
    "range.this-month": "Este mes",
    "range.last-month": "Mes pasado",
    "from": "desde",
    "to": "hasta",
    "refresh": "Actualizar",
    "csv": "Descargar CSV",
    "client": "Cliente",
    "project": "Proyecto",
    "all": "todos",
    "billableOnly": "solo facturable",
    "report": "Informe",
    "stat.total": "Horas trabajadas",
    "stat.count": "Registros",
    "stat.amount": "Facturable",
    "stat.last": "Último recibido",
    "stat.nothing": "nada todavía",
    "totals": "Totales",
    "groupBy": "Agrupar",
    "group.project": "por proyecto",
    "group.client": "por cliente",
    "group.day": "por día",
    "group.tag": "por etiqueta",
    "group.noProject": "(sin proyecto)",
    "group.noClient": "(sin cliente)",
    "group.noTag": "(sin etiqueta)",
    "group.empty": "No hay registros finalizados en este periodo.",
    "runningHint": "Los temporizadores en curso solo se cuentan cuando se detienen.",
    "entries": "Registros",
    "entries.empty": "No hay registros en este periodo.",
    "col.date": "Fecha",
    "col.time": "Hora",
    "col.break": "Pausa",
    "col.duration": "Duración",
    "col.project": "Proyecto",
    "col.note": "Nota",
    "col.tags": "Etiquetas",
    "col.received": "Recibido",
    "col.event": "Evento",
    "col.entry": "Registro",
    "col.device": "Dispositivo",
    "paused": " en pausa",
    "running": " en curso",
    "noProject": "sin proyecto",
    "total": "Total",
    "events": "Eventos recibidos recientemente",
    "events.empty": "Aún no se han recibido eventos. En la app, configura un webhook a este servidor en Opciones → Avanzado y toca “Enviar prueba”.",
    "health.ok": "Servidor en funcionamiento",
    "health.bad": "El servidor no responde",
    "version.dev": "(desarrollo)",
    "version.title": "Versión del servidor {0}",
    "error.load": "Error al cargar: {0}",
    "error.report": "No se pudo cargar el informe: {0}",
    "error.csv": "Error al exportar CSV: {0}",
    "r.name": "Nombre en el informe",
    "r.namePlaceholder": "p. ej. Ana García",
    "r.days": "Resumen diario",
    "r.entries": "Registros individuales",
    "r.sign": "Líneas de firma",
    "r.back": "Atrás",
    "r.print": "Imprimir / guardar como PDF",
    "r.hint": "Para guardar como PDF, elige “Guardar como PDF” en el diálogo de impresión. Los temporizadores en curso no se incluyen.",
    "r.title": "Hoja de horas",
    "r.period": "Periodo",
    "r.personName": "Nombre",
    "r.selection": "Selección",
    "r.billableOnly": "solo registros facturables",
    "r.empty": "No hay registros finalizados para esta selección en el periodo elegido.",
    "r.workTime": "Horas trabajadas",
    "r.decimal": "Decimal",
    "r.workDays": "Días trabajados",
    "r.entryCount": "Registros",
    "r.amount": "Importe",
    "r.projects": "Proyectos",
    "r.hours": "Horas",
    "r.rate": "Tarifa",
    "r.dailyOverview": "Resumen diario",
    "r.start": "Inicio",
    "r.end": "Fin",
    "r.entriesTitle": "Registros",
    "r.signSelf": "Fecha, firma",
    "r.signClient": "Fecha, firma del cliente",
    "r.footer": "Creado el {0} con tikr",
    "footer": "Solo lectura: los registros se editan en la app tikr.",
  },
  "fr": {
    "title": "Serveur tikr",
    "language": "Langue",
    "logout": "Se déconnecter",
    "login.title": "Connexion",
    "login.hint1": "Saisissez le jeton que vous avez défini comme",
    "login.hint2": "lors de la configuration du serveur.",
    "login.token": "Jeton",
    "login.remember": "Rester connecté (enregistrer dans ce navigateur)",
    "login.submit": "Se connecter",
    "login.wrong": "Le jeton est incorrect.",
    "login.unreachable": "Serveur injoignable : {0}",
    "login.again": "Veuillez vous reconnecter.",
    "tokenInvalid": "Jeton invalide",
    "range": "Période",
    "range.this-week": "Cette semaine",
    "range.last-week": "Semaine dernière",
    "range.this-month": "Ce mois-ci",
    "range.last-month": "Mois dernier",
    "from": "du",
    "to": "au",
    "refresh": "Actualiser",
    "csv": "Télécharger le CSV",
    "client": "Client",
    "project": "Projet",
    "all": "tous",
    "billableOnly": "facturable uniquement",
    "report": "Rapport",
    "stat.total": "Temps de travail",
    "stat.count": "Saisies",
    "stat.amount": "Facturable",
    "stat.last": "Dernière réception",
    "stat.nothing": "rien pour l'instant",
    "totals": "Totaux",
    "groupBy": "Regrouper",
    "group.project": "par projet",
    "group.client": "par client",
    "group.day": "par jour",
    "group.tag": "par tag",
    "group.noProject": "(sans projet)",
    "group.noClient": "(sans client)",
    "group.noTag": "(sans tag)",
    "group.empty": "Aucune saisie terminée sur cette période.",
    "runningHint": "Les minuteurs en cours ne sont comptés qu'une fois arrêtés.",
    "entries": "Saisies",
    "entries.empty": "Aucune saisie sur cette période.",
    "col.date": "Date",
    "col.time": "Heure",
    "col.break": "Pause",
    "col.duration": "Durée",
    "col.project": "Projet",
    "col.note": "Note",
    "col.tags": "Tags",
    "col.received": "Reçu",
    "col.event": "Événement",
    "col.entry": "Saisie",
    "col.device": "Appareil",
    "paused": " en pause",
    "running": " en cours",
    "noProject": "sans projet",
    "total": "Total",
    "events": "Événements reçus récemment",
    "events.empty": "Aucun événement reçu pour l'instant. Dans l'application, configurez un webhook vers ce serveur sous Options → Avancé et appuyez sur « Envoyer un test ».",
    "health.ok": "Serveur en marche",
    "health.bad": "Le serveur ne répond pas",
    "version.dev": "(développement)",
    "version.title": "Version du serveur {0}",
    "error.load": "Erreur de chargement : {0}",
    "error.report": "Impossible de charger le rapport : {0}",
    "error.csv": "Échec de l'export CSV : {0}",
    "r.name": "Nom sur le rapport",
    "r.namePlaceholder": "p. ex. Marie Dupont",
    "r.days": "Vue par jour",
    "r.entries": "Saisies détaillées",
    "r.sign": "Lignes de signature",
    "r.back": "Retour",
    "r.print": "Imprimer / enregistrer en PDF",
    "r.hint": "Pour enregistrer en PDF, choisissez « Enregistrer au format PDF » dans la boîte de dialogue d'impression. Les minuteurs en cours ne sont pas inclus.",
    "r.title": "Feuille de temps",
    "r.period": "Période",
    "r.personName": "Nom",
    "r.selection": "Sélection",
    "r.billableOnly": "saisies facturables uniquement",
    "r.empty": "Aucune saisie terminée pour cette sélection sur la période choisie.",
    "r.workTime": "Temps de travail",
    "r.decimal": "Décimal",
    "r.workDays": "Jours travaillés",
    "r.entryCount": "Saisies",
    "r.amount": "Montant",
    "r.projects": "Projets",
    "r.hours": "Heures",
    "r.rate": "Taux",
    "r.dailyOverview": "Vue par jour",
    "r.start": "Début",
    "r.end": "Fin",
    "r.entriesTitle": "Saisies",
    "r.signSelf": "Date, signature",
    "r.signClient": "Date, signature du client",
    "r.footer": "Créé le {0} avec tikr",
    "footer": "Lecture seule – les saisies se modifient dans l'application tikr.",
  },
  "it": {
    "title": "tikr server",
    "language": "Lingua",
    "logout": "Esci",
    "login.title": "Accedi",
    "login.hint1": "Inserisci il token che hai impostato come",
    "login.hint2": "durante la configurazione del server.",
    "login.token": "Token",
    "login.remember": "Resta connesso (salva in questo browser)",
    "login.submit": "Accedi",
    "login.wrong": "Il token non è corretto.",
    "login.unreachable": "Server non raggiungibile: {0}",
    "login.again": "Accedi di nuovo.",
    "tokenInvalid": "Token non valido",
    "range": "Periodo",
    "range.this-week": "Questa settimana",
    "range.last-week": "Settimana scorsa",
    "range.this-month": "Questo mese",
    "range.last-month": "Mese scorso",
    "from": "da",
    "to": "a",
    "refresh": "Aggiorna",
    "csv": "Scarica CSV",
    "client": "Cliente",
    "project": "Progetto",
    "all": "tutti",
    "billableOnly": "solo fatturabili",
    "report": "Report",
    "stat.total": "Ore di lavoro",
    "stat.count": "Voci",
    "stat.amount": "Fatturabile",
    "stat.last": "Ultima ricezione",
    "stat.nothing": "ancora nulla",
    "totals": "Totali",
    "groupBy": "Raggruppa",
    "group.project": "per progetto",
    "group.client": "per cliente",
    "group.day": "per giorno",
    "group.tag": "per tag",
    "group.noProject": "(nessun progetto)",
    "group.noClient": "(nessun cliente)",
    "group.noTag": "(nessun tag)",
    "group.empty": "Nessuna voce conclusa in questo periodo.",
    "runningHint": "I timer in corso vengono conteggiati solo quando sono fermati.",
    "entries": "Voci",
    "entries.empty": "Nessuna voce in questo periodo.",
    "col.date": "Data",
    "col.time": "Ora",
    "col.break": "Pausa",
    "col.duration": "Durata",
    "col.project": "Progetto",
    "col.note": "Nota",
    "col.tags": "Tag",
    "col.received": "Ricevuto",
    "col.event": "Evento",
    "col.entry": "Voce",
    "col.device": "Dispositivo",
    "paused": " in pausa",
    "running": " in corso",
    "noProject": "nessun progetto",
    "total": "Totale",
    "events": "Eventi ricevuti di recente",
    "events.empty": "Ancora nessun evento ricevuto. Nell'app, configura un webhook verso questo server in Opzioni → Avanzate e tocca «Invia prova».",
    "health.ok": "Server attivo",
    "health.bad": "Il server non risponde",
    "version.dev": "(sviluppo)",
    "version.title": "Versione server {0}",
    "error.load": "Errore durante il caricamento: {0}",
    "error.report": "Impossibile caricare il report: {0}",
    "error.csv": "Esportazione CSV non riuscita: {0}",
    "r.name": "Nome sul report",
    "r.namePlaceholder": "es. Mario Rossi",
    "r.days": "Riepilogo giornaliero",
    "r.entries": "Singole voci",
    "r.sign": "Righe per la firma",
    "r.back": "Indietro",
    "r.print": "Stampa / salva come PDF",
    "r.hint": "Per salvare come PDF, scegli «Salva come PDF» nella finestra di stampa. I timer in corso non sono inclusi.",
    "r.title": "Foglio ore",
    "r.period": "Periodo",
    "r.personName": "Nome",
    "r.selection": "Selezione",
    "r.billableOnly": "solo voci fatturabili",
    "r.empty": "Nel periodo scelto non ci sono voci concluse per questa selezione.",
    "r.workTime": "Ore di lavoro",
    "r.decimal": "Decimale",
    "r.workDays": "Giorni lavorativi",
    "r.entryCount": "Voci",
    "r.amount": "Importo",
    "r.projects": "Progetti",
    "r.hours": "Ore",
    "r.rate": "Tariffa",
    "r.dailyOverview": "Riepilogo giornaliero",
    "r.start": "Inizio",
    "r.end": "Fine",
    "r.entriesTitle": "Voci",
    "r.signSelf": "Data, firma",
    "r.signClient": "Data, firma del cliente",
    "r.footer": "Creato il {0} con tikr",
    "footer": "Sola lettura – le voci si modificano nell'app tikr.",
  },
  "nl": {
    "title": "tikr-server",
    "language": "Taal",
    "logout": "Uitloggen",
    "login.title": "Inloggen",
    "login.hint1": "Voer de token in die je hebt ingesteld als",
    "login.hint2": "bij het inrichten van de server.",
    "login.token": "Token",
    "login.remember": "Ingelogd blijven (opslaan in deze browser)",
    "login.submit": "Inloggen",
    "login.wrong": "De token is niet juist.",
    "login.unreachable": "Server niet bereikbaar: {0}",
    "login.again": "Log opnieuw in.",
    "tokenInvalid": "Ongeldige token",
    "range": "Periode",
    "range.this-week": "Deze week",
    "range.last-week": "Vorige week",
    "range.this-month": "Deze maand",
    "range.last-month": "Vorige maand",
    "from": "van",
    "to": "tot",
    "refresh": "Vernieuwen",
    "csv": "CSV downloaden",
    "client": "Klant",
    "project": "Project",
    "all": "alle",
    "billableOnly": "alleen declarabel",
    "report": "Rapport",
    "stat.total": "Werktijd",
    "stat.count": "Registraties",
    "stat.amount": "Declarabel",
    "stat.last": "Laatst ontvangen",
    "stat.nothing": "nog niets",
    "totals": "Totalen",
    "groupBy": "Groeperen",
    "group.project": "per project",
    "group.client": "per klant",
    "group.day": "per dag",
    "group.tag": "per tag",
    "group.noProject": "(geen project)",
    "group.noClient": "(geen klant)",
    "group.noTag": "(geen tag)",
    "group.empty": "Geen afgeronde registraties in deze periode.",
    "runningHint": "Lopende timers tellen pas mee als ze gestopt zijn.",
    "entries": "Registraties",
    "entries.empty": "Geen registraties in deze periode.",
    "col.date": "Datum",
    "col.time": "Tijd",
    "col.break": "Pauze",
    "col.duration": "Duur",
    "col.project": "Project",
    "col.note": "Notitie",
    "col.tags": "Tags",
    "col.received": "Ontvangen",
    "col.event": "Gebeurtenis",
    "col.entry": "Registratie",
    "col.device": "Apparaat",
    "paused": " gepauzeerd",
    "running": " loopt",
    "noProject": "geen project",
    "total": "Totaal",
    "events": "Recent ontvangen gebeurtenissen",
    "events.empty": "Nog geen gebeurtenissen ontvangen. Stel in de app onder Opties → Geavanceerd een webhook naar deze server in en tik op “Test verzenden”.",
    "health.ok": "Server actief",
    "health.bad": "Server reageert niet",
    "version.dev": "(ontwikkeling)",
    "version.title": "Serverversie {0}",
    "error.load": "Fout bij laden: {0}",
    "error.report": "Rapport kon niet worden geladen: {0}",
    "error.csv": "CSV-export mislukt: {0}",
    "r.name": "Naam op het rapport",
    "r.namePlaceholder": "bijv. Jan Jansen",
    "r.days": "Dagoverzicht",
    "r.entries": "Afzonderlijke registraties",
    "r.sign": "Handtekeningregels",
    "r.back": "Terug",
    "r.print": "Afdrukken / opslaan als PDF",
    "r.hint": "Kies in het afdrukvenster “Opslaan als PDF” om een PDF te bewaren. Lopende timers worden niet meegenomen.",
    "r.title": "Urenstaat",
    "r.period": "Periode",
    "r.personName": "Naam",
    "r.selection": "Selectie",
    "r.billableOnly": "alleen declarabele registraties",
    "r.empty": "Er zijn geen afgeronde registraties voor deze selectie in de gekozen periode.",
    "r.workTime": "Werktijd",
    "r.decimal": "Decimaal",
    "r.workDays": "Werkdagen",
    "r.entryCount": "Registraties",
    "r.amount": "Bedrag",
    "r.projects": "Projecten",
    "r.hours": "Uren",
    "r.rate": "Tarief",
    "r.dailyOverview": "Dagoverzicht",
    "r.start": "Start",
    "r.end": "Einde",
    "r.entriesTitle": "Registraties",
    "r.signSelf": "Datum, handtekening",
    "r.signClient": "Datum, handtekening klant",
    "r.footer": "Gemaakt op {0} met tikr",
    "footer": "Alleen weergave – registraties bewerk je in de tikr-app.",
  },
  "pl": {
    "title": "Serwer tikr",
    "language": "Język",
    "logout": "Wyloguj",
    "login.title": "Logowanie",
    "login.hint1": "Wpisz token ustawiony jako",
    "login.hint2": "podczas konfiguracji serwera.",
    "login.token": "Token",
    "login.remember": "Nie wylogowuj (zapisz w tej przeglądarce)",
    "login.submit": "Zaloguj",
    "login.wrong": "Token jest nieprawidłowy.",
    "login.unreachable": "Serwer nieosiągalny: {0}",
    "login.again": "Zaloguj się ponownie.",
    "tokenInvalid": "Nieprawidłowy token",
    "range": "Okres",
    "range.this-week": "Ten tydzień",
    "range.last-week": "Poprzedni tydzień",
    "range.this-month": "Ten miesiąc",
    "range.last-month": "Poprzedni miesiąc",
    "from": "od",
    "to": "do",
    "refresh": "Odśwież",
    "csv": "Pobierz CSV",
    "client": "Klient",
    "project": "Projekt",
    "all": "wszystkie",
    "billableOnly": "tylko rozliczalne",
    "report": "Raport",
    "stat.total": "Czas pracy",
    "stat.count": "Wpisy",
    "stat.amount": "Do rozliczenia",
    "stat.last": "Ostatnio odebrano",
    "stat.nothing": "jeszcze nic",
    "totals": "Sumy",
    "groupBy": "Grupuj",
    "group.project": "wg projektu",
    "group.client": "wg klienta",
    "group.day": "wg dnia",
    "group.tag": "wg tagu",
    "group.noProject": "(bez projektu)",
    "group.noClient": "(bez klienta)",
    "group.noTag": "(bez tagu)",
    "group.empty": "Brak zakończonych wpisów w tym okresie.",
    "runningHint": "Działające timery są liczone dopiero po zatrzymaniu.",
    "entries": "Wpisy",
    "entries.empty": "Brak wpisów w tym okresie.",
    "col.date": "Data",
    "col.time": "Godzina",
    "col.break": "Przerwa",
    "col.duration": "Czas trwania",
    "col.project": "Projekt",
    "col.note": "Notatka",
    "col.tags": "Tagi",
    "col.received": "Odebrano",
    "col.event": "Zdarzenie",
    "col.entry": "Wpis",
    "col.device": "Urządzenie",
    "paused": " przerwa",
    "running": " trwa",
    "noProject": "bez projektu",
    "total": "Razem",
    "events": "Ostatnio odebrane zdarzenia",
    "events.empty": "Nie odebrano jeszcze żadnych zdarzeń. W aplikacji skonfiguruj webhook do tego serwera w Opcje → Zaawansowane i dotknij „Wyślij test”.",
    "health.ok": "Serwer działa",
    "health.bad": "Serwer nie odpowiada",
    "version.dev": "(wersja rozwojowa)",
    "version.title": "Wersja serwera {0}",
    "error.load": "Błąd podczas wczytywania: {0}",
    "error.report": "Nie udało się wczytać raportu: {0}",
    "error.csv": "Eksport CSV nie powiódł się: {0}",
    "r.name": "Nazwisko w raporcie",
    "r.namePlaceholder": "np. Jan Kowalski",
    "r.days": "Przegląd dzienny",
    "r.entries": "Pojedyncze wpisy",
    "r.sign": "Miejsca na podpis",
    "r.back": "Wstecz",
    "r.print": "Drukuj / zapisz jako PDF",
    "r.hint": "Aby zapisać jako PDF, wybierz w oknie drukowania „Zapisz jako PDF”. Działające timery nie są uwzględniane.",
    "r.title": "Karta czasu pracy",
    "r.period": "Okres",
    "r.personName": "Imię i nazwisko",
    "r.selection": "Wybór",
    "r.billableOnly": "tylko wpisy rozliczalne",
    "r.empty": "Brak zakończonych wpisów dla tego wyboru w wybranym okresie.",
    "r.workTime": "Czas pracy",
    "r.decimal": "Dziesiętnie",
    "r.workDays": "Dni robocze",
    "r.entryCount": "Wpisy",
    "r.amount": "Kwota",
    "r.projects": "Projekty",
    "r.hours": "Godziny",
    "r.rate": "Stawka",
    "r.dailyOverview": "Przegląd dzienny",
    "r.start": "Początek",
    "r.end": "Koniec",
    "r.entriesTitle": "Wpisy",
    "r.signSelf": "Data, podpis",
    "r.signClient": "Data, podpis klienta",
    "r.footer": "Utworzono {0} w tikr",
    "footer": "Tylko podgląd – wpisy edytujesz w aplikacji tikr.",
  },
  "pt": {
    "title": "Servidor tikr",
    "language": "Idioma",
    "logout": "Sair",
    "login.title": "Entrar",
    "login.hint1": "Insira o token que você definiu como",
    "login.hint2": "ao configurar o servidor.",
    "login.token": "Token",
    "login.remember": "Manter conectado (salvar neste navegador)",
    "login.submit": "Entrar",
    "login.wrong": "O token não está correto.",
    "login.unreachable": "Servidor inacessível: {0}",
    "login.again": "Entre novamente.",
    "tokenInvalid": "Token inválido",
    "range": "Período",
    "range.this-week": "Esta semana",
    "range.last-week": "Semana passada",
    "range.this-month": "Este mês",
    "range.last-month": "Mês passado",
    "from": "de",
    "to": "até",
    "refresh": "Atualizar",
    "csv": "Baixar CSV",
    "client": "Cliente",
    "project": "Projeto",
    "all": "todos",
    "billableOnly": "só faturáveis",
    "report": "Relatório",
    "stat.total": "Tempo de trabalho",
    "stat.count": "Registros",
    "stat.amount": "Faturável",
    "stat.last": "Último recebido",
    "stat.nothing": "nada ainda",
    "totals": "Totais",
    "groupBy": "Agrupar",
    "group.project": "por projeto",
    "group.client": "por cliente",
    "group.day": "por dia",
    "group.tag": "por tag",
    "group.noProject": "(sem projeto)",
    "group.noClient": "(sem cliente)",
    "group.noTag": "(sem tag)",
    "group.empty": "Nenhum registro concluído neste período.",
    "runningHint": "Timers em andamento só são contados depois de parados.",
    "entries": "Registros",
    "entries.empty": "Nenhum registro neste período.",
    "col.date": "Data",
    "col.time": "Horário",
    "col.break": "Pausa",
    "col.duration": "Duração",
    "col.project": "Projeto",
    "col.note": "Nota",
    "col.tags": "Tags",
    "col.received": "Recebido",
    "col.event": "Evento",
    "col.entry": "Registro",
    "col.device": "Dispositivo",
    "paused": " em pausa",
    "running": " em andamento",
    "noProject": "sem projeto",
    "total": "Total",
    "events": "Eventos recebidos recentemente",
    "events.empty": "Nenhum evento recebido ainda. No app, configure um webhook para este servidor em Opções → Avançado e toque em “Enviar teste”.",
    "health.ok": "Servidor em execução",
    "health.bad": "O servidor não responde",
    "version.dev": "(desenvolvimento)",
    "version.title": "Versão do servidor {0}",
    "error.load": "Erro ao carregar: {0}",
    "error.report": "Não foi possível carregar o relatório: {0}",
    "error.csv": "Falha na exportação CSV: {0}",
    "r.name": "Nome no relatório",
    "r.namePlaceholder": "ex.: Maria Silva",
    "r.days": "Visão diária",
    "r.entries": "Registros individuais",
    "r.sign": "Linhas de assinatura",
    "r.back": "Voltar",
    "r.print": "Imprimir / salvar como PDF",
    "r.hint": "Para salvar como PDF, escolha “Salvar como PDF” na caixa de diálogo de impressão. Timers em andamento não são incluídos.",
    "r.title": "Folha de ponto",
    "r.period": "Período",
    "r.personName": "Nome",
    "r.selection": "Seleção",
    "r.billableOnly": "só registros faturáveis",
    "r.empty": "Não há registros concluídos para esta seleção no período escolhido.",
    "r.workTime": "Tempo de trabalho",
    "r.decimal": "Decimal",
    "r.workDays": "Dias trabalhados",
    "r.entryCount": "Registros",
    "r.amount": "Valor",
    "r.projects": "Projetos",
    "r.hours": "Horas",
    "r.rate": "Valor/hora",
    "r.dailyOverview": "Visão diária",
    "r.start": "Início",
    "r.end": "Fim",
    "r.entriesTitle": "Registros",
    "r.signSelf": "Data, assinatura",
    "r.signClient": "Data, assinatura do cliente",
    "r.footer": "Criado em {0} com o tikr",
    "footer": "Somente leitura – os registros são editados no app tikr.",
  },
  "tr": {
    "title": "tikr sunucusu",
    "language": "Dil",
    "logout": "Oturumu kapat",
    "login.title": "Oturum aç",
    "login.hint1": "Sunucuyu kurarken",
    "login.hint2": "olarak belirlediğin token'ı gir.",
    "login.token": "Token",
    "login.remember": "Oturum açık kalsın (bu tarayıcıda kaydet)",
    "login.submit": "Oturum aç",
    "login.wrong": "Token doğru değil.",
    "login.unreachable": "Sunucuya ulaşılamıyor: {0}",
    "login.again": "Lütfen yeniden oturum aç.",
    "tokenInvalid": "Geçersiz token",
    "range": "Dönem",
    "range.this-week": "Bu hafta",
    "range.last-week": "Geçen hafta",
    "range.this-month": "Bu ay",
    "range.last-month": "Geçen ay",
    "from": "başlangıç",
    "to": "bitiş",
    "refresh": "Yenile",
    "csv": "CSV indir",
    "client": "Müşteri",
    "project": "Proje",
    "all": "tümü",
    "billableOnly": "yalnızca faturalandırılabilir",
    "report": "Rapor",
    "stat.total": "Çalışma süresi",
    "stat.count": "Kayıtlar",
    "stat.amount": "Faturalandırılabilir",
    "stat.last": "Son alınan",
    "stat.nothing": "henüz yok",
    "totals": "Toplamlar",
    "groupBy": "Gruplandır",
    "group.project": "projeye göre",
    "group.client": "müşteriye göre",
    "group.day": "güne göre",
    "group.tag": "etikete göre",
    "group.noProject": "(proje yok)",
    "group.noClient": "(müşteri yok)",
    "group.noTag": "(etiket yok)",
    "group.empty": "Bu dönemde tamamlanmış kayıt yok.",
    "runningHint": "Çalışan zamanlayıcılar ancak durdurulduktan sonra sayılır.",
    "entries": "Kayıtlar",
    "entries.empty": "Bu dönemde kayıt yok.",
    "col.date": "Tarih",
    "col.time": "Saat",
    "col.break": "Mola",
    "col.duration": "Süre",
    "col.project": "Proje",
    "col.note": "Not",
    "col.tags": "Etiketler",
    "col.received": "Alınma",
    "col.event": "Olay",
    "col.entry": "Kayıt",
    "col.device": "Cihaz",
    "paused": " molada",
    "running": " devam ediyor",
    "noProject": "proje yok",
    "total": "Toplam",
    "events": "Son alınan olaylar",
    "events.empty": "Henüz olay alınmadı. Uygulamada Seçenekler → Gelişmiş altından bu sunucuya bir webhook kur ve “Test gönder”e dokun.",
    "health.ok": "Sunucu çalışıyor",
    "health.bad": "Sunucu yanıt vermiyor",
    "version.dev": "(geliştirme)",
    "version.title": "Sunucu sürümü {0}",
    "error.load": "Yükleme hatası: {0}",
    "error.report": "Rapor yüklenemedi: {0}",
    "error.csv": "CSV dışa aktarma başarısız: {0}",
    "r.name": "Rapordaki ad",
    "r.namePlaceholder": "örn. Ayşe Yılmaz",
    "r.days": "Günlük genel bakış",
    "r.entries": "Tek tek kayıtlar",
    "r.sign": "İmza satırları",
    "r.back": "Geri",
    "r.print": "Yazdır / PDF olarak kaydet",
    "r.hint": "PDF olarak kaydetmek için yazdırma penceresinde “PDF olarak kaydet”i seç. Çalışan zamanlayıcılar dahil edilmez.",
    "r.title": "Zaman çizelgesi",
    "r.period": "Dönem",
    "r.personName": "Ad",
    "r.selection": "Seçim",
    "r.billableOnly": "yalnızca faturalandırılabilir kayıtlar",
    "r.empty": "Seçilen dönemde bu seçim için tamamlanmış kayıt yok.",
    "r.workTime": "Çalışma süresi",
    "r.decimal": "Ondalık",
    "r.workDays": "İş günleri",
    "r.entryCount": "Kayıtlar",
    "r.amount": "Tutar",
    "r.projects": "Projeler",
    "r.hours": "Saat",
    "r.rate": "Ücret",
    "r.dailyOverview": "Günlük genel bakış",
    "r.start": "Başlangıç",
    "r.end": "Bitiş",
    "r.entriesTitle": "Kayıtlar",
    "r.signSelf": "Tarih, imza",
    "r.signClient": "Tarih, müşteri imzası",
    "r.footer": "{0} tarihinde tikr ile oluşturuldu",
    "footer": "Yalnızca görüntüleme – kayıtları tikr uygulamasında düzenlersin.",
  },
  "uk": {
    "title": "Сервер tikr",
    "language": "Мова",
    "logout": "Вийти",
    "login.title": "Вхід",
    "login.hint1": "Введи токен, який ти задав як",
    "login.hint2": "під час налаштування сервера.",
    "login.token": "Токен",
    "login.remember": "Не виходити (зберегти в цьому браузері)",
    "login.submit": "Увійти",
    "login.wrong": "Токен неправильний.",
    "login.unreachable": "Сервер недоступний: {0}",
    "login.again": "Увійди ще раз.",
    "tokenInvalid": "Недійсний токен",
    "range": "Період",
    "range.this-week": "Цей тиждень",
    "range.last-week": "Минулий тиждень",
    "range.this-month": "Цей місяць",
    "range.last-month": "Минулий місяць",
    "from": "з",
    "to": "по",
    "refresh": "Оновити",
    "csv": "Завантажити CSV",
    "client": "Клієнт",
    "project": "Проєкт",
    "all": "усі",
    "billableOnly": "лише оплачувані",
    "report": "Звіт",
    "stat.total": "Робочий час",
    "stat.count": "Записи",
    "stat.amount": "До оплати",
    "stat.last": "Останнє отримання",
    "stat.nothing": "ще нічого",
    "totals": "Підсумки",
    "groupBy": "Групувати",
    "group.project": "за проєктами",
    "group.client": "за клієнтами",
    "group.day": "за днями",
    "group.tag": "за тегами",
    "group.noProject": "(без проєкту)",
    "group.noClient": "(без клієнта)",
    "group.noTag": "(без тегу)",
    "group.empty": "За цей період немає завершених записів.",
    "runningHint": "Активні таймери враховуються лише після зупинки.",
    "entries": "Записи",
    "entries.empty": "За цей період записів немає.",
    "col.date": "Дата",
    "col.time": "Час",
    "col.break": "Перерва",
    "col.duration": "Тривалість",
    "col.project": "Проєкт",
    "col.note": "Нотатка",
    "col.tags": "Теги",
    "col.received": "Отримано",
    "col.event": "Подія",
    "col.entry": "Запис",
    "col.device": "Пристрій",
    "paused": " на паузі",
    "running": " триває",
    "noProject": "без проєкту",
    "total": "Разом",
    "events": "Нещодавно отримані події",
    "events.empty": "Ще не отримано жодної події. У застосунку налаштуй Webhook на цей сервер у розділі Опції → Додатково й натисни «Надіслати тест».",
    "health.ok": "Сервер працює",
    "health.bad": "Сервер не відповідає",
    "version.dev": "(розробка)",
    "version.title": "Версія сервера {0}",
    "error.load": "Помилка завантаження: {0}",
    "error.report": "Не вдалося завантажити звіт: {0}",
    "error.csv": "Помилка експорту CSV: {0}",
    "r.name": "Ім’я у звіті",
    "r.namePlaceholder": "напр. Олена Коваль",
    "r.days": "Огляд за днями",
    "r.entries": "Окремі записи",
    "r.sign": "Рядки для підпису",
    "r.back": "Назад",
    "r.print": "Друк / зберегти як PDF",
    "r.hint": "Щоб зберегти як PDF, вибери «Зберегти як PDF» у діалозі друку. Активні таймери не враховуються.",
    "r.title": "Табель",
    "r.period": "Період",
    "r.personName": "Ім’я",
    "r.selection": "Вибірка",
    "r.billableOnly": "лише оплачувані записи",
    "r.empty": "За вибраний період немає завершених записів для цієї вибірки.",
    "r.workTime": "Робочий час",
    "r.decimal": "Десятковий",
    "r.workDays": "Робочі дні",
    "r.entryCount": "Записи",
    "r.amount": "Сума",
    "r.projects": "Проєкти",
    "r.hours": "Години",
    "r.rate": "Ставка",
    "r.dailyOverview": "Огляд за днями",
    "r.start": "Початок",
    "r.end": "Кінець",
    "r.entriesTitle": "Записи",
    "r.signSelf": "Дата, підпис",
    "r.signClient": "Дата, підпис клієнта",
    "r.footer": "Створено {0} у tikr",
    "footer": "Лише перегляд – записи редагуються в застосунку tikr.",
  },
  "zh-Hans": {
    "title": "tikr 服务器",
    "language": "语言",
    "logout": "退出登录",
    "login.title": "登录",
    "login.hint1": "请输入设置服务器时设为",
    "login.hint2": "的令牌。",
    "login.token": "令牌",
    "login.remember": "保持登录（保存在此浏览器中）",
    "login.submit": "登录",
    "login.wrong": "令牌不正确。",
    "login.unreachable": "无法连接服务器：{0}",
    "login.again": "请重新登录。",
    "tokenInvalid": "令牌无效",
    "range": "期间",
    "range.this-week": "本周",
    "range.last-week": "上周",
    "range.this-month": "本月",
    "range.last-month": "上月",
    "from": "从",
    "to": "至",
    "refresh": "刷新",
    "csv": "下载 CSV",
    "client": "客户",
    "project": "项目",
    "all": "全部",
    "billableOnly": "仅可计费",
    "report": "报表",
    "stat.total": "工作时间",
    "stat.count": "记录",
    "stat.amount": "可计费",
    "stat.last": "最近接收",
    "stat.nothing": "暂无",
    "totals": "合计",
    "groupBy": "分组方式",
    "group.project": "按项目",
    "group.client": "按客户",
    "group.day": "按日期",
    "group.tag": "按标签",
    "group.noProject": "（无项目）",
    "group.noClient": "（无客户）",
    "group.noTag": "（无标签）",
    "group.empty": "此期间没有已完成的记录。",
    "runningHint": "正在运行的计时器停止后才会计入。",
    "entries": "记录",
    "entries.empty": "此期间没有记录。",
    "col.date": "日期",
    "col.time": "时间",
    "col.break": "休息",
    "col.duration": "时长",
    "col.project": "项目",
    "col.note": "备注",
    "col.tags": "标签",
    "col.received": "接收时间",
    "col.event": "事件",
    "col.entry": "记录",
    "col.device": "设备",
    "paused": "（休息中）",
    "running": "（进行中）",
    "noProject": "无项目",
    "total": "合计",
    "events": "最近接收的事件",
    "events.empty": "尚未接收到任何事件。请在应用的“选项 → 高级”中设置指向此服务器的 Webhook，然后点按“发送测试”。",
    "health.ok": "服务器运行中",
    "health.bad": "服务器无响应",
    "version.dev": "（开发版）",
    "version.title": "服务器版本 {0}",
    "error.load": "加载时出错：{0}",
    "error.report": "无法加载报表：{0}",
    "error.csv": "CSV 导出失败：{0}",
    "r.name": "报表上的姓名",
    "r.namePlaceholder": "例如 张三",
    "r.days": "每日概览",
    "r.entries": "单条记录",
    "r.sign": "签名栏",
    "r.back": "返回",
    "r.print": "打印 / 另存为 PDF",
    "r.hint": "如需保存为 PDF，请在打印对话框中选择“另存为 PDF”。正在运行的计时器不包含在内。",
    "r.title": "工时表",
    "r.period": "期间",
    "r.personName": "姓名",
    "r.selection": "筛选",
    "r.billableOnly": "仅可计费记录",
    "r.empty": "所选期间内没有符合此筛选条件的已完成记录。",
    "r.workTime": "工作时间",
    "r.decimal": "小数",
    "r.workDays": "工作日数",
    "r.entryCount": "记录数",
    "r.amount": "金额",
    "r.projects": "项目",
    "r.hours": "小时",
    "r.rate": "费率",
    "r.dailyOverview": "每日概览",
    "r.start": "开始",
    "r.end": "结束",
    "r.entriesTitle": "记录",
    "r.signSelf": "日期、签名",
    "r.signClient": "日期、客户签名",
    "r.footer": "由 tikr 创建于 {0}",
    "footer": "仅供查看 – 请在 tikr 应用中编辑记录。",
  },
  "zh-Hant": {
    "title": "tikr 伺服器",
    "language": "語言",
    "logout": "登出",
    "login.title": "登入",
    "login.hint1": "請輸入架設伺服器時設定為",
    "login.hint2": "的權杖。",
    "login.token": "權杖",
    "login.remember": "保持登入（儲存在此瀏覽器）",
    "login.submit": "登入",
    "login.wrong": "權杖不正確。",
    "login.unreachable": "無法連線至伺服器：{0}",
    "login.again": "請重新登入。",
    "tokenInvalid": "權杖無效",
    "range": "期間",
    "range.this-week": "本週",
    "range.last-week": "上週",
    "range.this-month": "本月",
    "range.last-month": "上月",
    "from": "從",
    "to": "至",
    "refresh": "重新整理",
    "csv": "下載 CSV",
    "client": "客戶",
    "project": "專案",
    "all": "全部",
    "billableOnly": "僅可計費",
    "report": "報表",
    "stat.total": "工作時間",
    "stat.count": "紀錄",
    "stat.amount": "可計費",
    "stat.last": "最後接收",
    "stat.nothing": "尚無資料",
    "totals": "合計",
    "groupBy": "分組依據",
    "group.project": "依專案",
    "group.client": "依客戶",
    "group.day": "依日期",
    "group.tag": "依標籤",
    "group.noProject": "（無專案）",
    "group.noClient": "（無客戶）",
    "group.noTag": "（無標籤）",
    "group.empty": "此期間沒有已完成的紀錄。",
    "runningHint": "進行中的計時器要停止後才會計入。",
    "entries": "紀錄",
    "entries.empty": "此期間沒有紀錄。",
    "col.date": "日期",
    "col.time": "時間",
    "col.break": "休息",
    "col.duration": "時長",
    "col.project": "專案",
    "col.note": "備註",
    "col.tags": "標籤",
    "col.received": "接收時間",
    "col.event": "事件",
    "col.entry": "紀錄",
    "col.device": "裝置",
    "paused": " 休息中",
    "running": " 進行中",
    "noProject": "無專案",
    "total": "總計",
    "events": "最近接收的事件",
    "events.empty": "尚未接收任何事件。請在應用程式的「選項 → 進階」中設定指向此伺服器的 Webhook，然後輕觸「傳送測試」。",
    "health.ok": "伺服器運作中",
    "health.bad": "伺服器沒有回應",
    "version.dev": "（開發版）",
    "version.title": "伺服器版本 {0}",
    "error.load": "載入時發生錯誤：{0}",
    "error.report": "無法載入報表：{0}",
    "error.csv": "CSV 匯出失敗：{0}",
    "r.name": "報表上的姓名",
    "r.namePlaceholder": "例如：王小明",
    "r.days": "每日概覽",
    "r.entries": "個別紀錄",
    "r.sign": "簽名欄",
    "r.back": "返回",
    "r.print": "列印／儲存為 PDF",
    "r.hint": "若要儲存為 PDF，請在列印對話框中選擇「儲存為 PDF」。進行中的計時器不會列入。",
    "r.title": "工時表",
    "r.period": "期間",
    "r.personName": "姓名",
    "r.selection": "篩選條件",
    "r.billableOnly": "僅限可計費紀錄",
    "r.empty": "所選期間內沒有符合此篩選條件的已完成紀錄。",
    "r.workTime": "工作時間",
    "r.decimal": "十進位",
    "r.workDays": "工作日數",
    "r.entryCount": "紀錄",
    "r.amount": "金額",
    "r.projects": "專案",
    "r.hours": "時數",
    "r.rate": "費率",
    "r.dailyOverview": "每日概覽",
    "r.start": "開始",
    "r.end": "結束",
    "r.entriesTitle": "紀錄",
    "r.signSelf": "日期、簽名",
    "r.signClient": "日期、客戶簽名",
    "r.footer": "於 {0} 由 tikr 建立",
    "footer": "僅供檢視：請在 tikr 應用程式中編輯紀錄。",
  },
};
const LOCALES = { de: "de-DE", en: "en-GB", es: "es-ES", fr: "fr-FR", it: "it-IT", nl: "nl-NL", pl: "pl-PL", pt: "pt-BR", tr: "tr-TR", uk: "uk-UA", "zh-Hans": "zh-CN", "zh-Hant": "zh-TW" };

/** Ordnet eine Browsersprache ("de-AT", "zh-TW") einer vorhandenen Übersetzung zu. */
function matchLang(tag) {
  const t = String(tag || "").toLowerCase();
  if (t.startsWith("zh")) return /hant|-tw|-hk|-mo/.test(t) ? "zh-Hant" : "zh-Hans";
  const base = t.split("-")[0];
  return I18N[base] ? base : null;
}
// Platzhalter-Schlüssel der Summen-API (bleiben deutsch) – übersetzt wird nur die Anzeige.
const GROUP_PLACEHOLDERS = { "(ohne Projekt)": "group.noProject", "(ohne Kunde)": "group.noClient", "(ohne Tag)": "group.noTag" };

function detectLang() {
  let saved = null;
  try { saved = localStorage.getItem(LANG_KEY); } catch (e) { /* Speicher gesperrt */ }
  if (saved && I18N[saved]) return saved;
  const prefs = navigator.languages && navigator.languages.length ? navigator.languages : [navigator.language || ""];
  for (const p of prefs) { const m = matchLang(p); if (m) return m; }
  return "en";
}
let lang = detectLang();
let locale = LOCALES[lang];

function t(key, ...args) {
  const s = (I18N[lang] && I18N[lang][key]) ?? I18N.de[key] ?? key;
  return s.replace(/\{(\d+)\}/g, (m, i) => (args[i] !== undefined ? String(args[i]) : m));
}
const groupKey = (k) => (GROUP_PLACEHOLDERS[k] ? t(GROUP_PLACEHOLDERS[k]) : k);

function applyStatic() {
  document.documentElement.lang = lang;
  document.title = t("title");
  for (const n of document.querySelectorAll("[data-i18n]")) n.textContent = t(n.dataset.i18n);
  for (const n of document.querySelectorAll("[data-i18n-placeholder]")) n.placeholder = t(n.dataset.i18nPlaceholder);
  for (const n of document.querySelectorAll("[data-i18n-aria-label]")) n.setAttribute("aria-label", t(n.dataset.i18nAriaLabel));
  $("lang").value = lang;
  for (const id of ["f-client", "f-project"]) { const o = $(id).options[0]; if (o && o.value === "") o.textContent = t("all"); }
}

function setLang(next) {
  if (!I18N[next] || next === lang) return;
  lang = next; locale = LOCALES[lang];
  try { localStorage.setItem(LANG_KEY, lang); } catch (e) { /* Speicher gesperrt */ }
  applyStatic();
  if (!state.token) return;
  if (!$("report").hidden) renderReport();
  load();
}

// ------------------------------------------------------------------ Hilfen

function el(tag, cls, text) {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (text !== undefined && text !== null) e.textContent = String(text);
  return e;
}
const pad = (n) => String(n).padStart(2, "0");
const iso = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
function hm(seconds) {
  const m = Math.round((seconds || 0) / 60);
  return `${Math.floor(m / 60)}:${pad(m % 60)} h`;
}
const money = (v) => (v || 0).toLocaleString(locale, { style: "currency", currency: "EUR" });
const time = (s) => new Date(s).toLocaleTimeString(locale, { hour: "2-digit", minute: "2-digit" });
const dayLabel = (s) => new Date(s + "T12:00:00").toLocaleDateString(locale, { weekday: "short", day: "2-digit", month: "2-digit" });
const stamp = (s) => new Date(s).toLocaleString(locale, { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit" });
const COLOR = /^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$/;

function rangeDates(name) {
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const monday = new Date(today);
  monday.setDate(today.getDate() - ((today.getDay() + 6) % 7));
  const plus = (d, n) => { const x = new Date(d); x.setDate(x.getDate() + n); return x; };
  switch (name) {
    case "last-week": return [plus(monday, -7), plus(monday, -1)];
    case "this-month": return [new Date(today.getFullYear(), today.getMonth(), 1), new Date(today.getFullYear(), today.getMonth() + 1, 0)];
    case "last-month": return [new Date(today.getFullYear(), today.getMonth() - 1, 1), new Date(today.getFullYear(), today.getMonth(), 0)];
    default: return [monday, plus(monday, 6)];
  }
}

// ------------------------------------------------------------------ API

class AuthError extends Error {}

async function api(path, raw) {
  const res = await fetch(path, { headers: { Authorization: `Bearer ${state.token}` }, cache: "no-store" });
  if (res.status === 401) throw new AuthError(t("tokenInvalid"));
  if (!res.ok) throw new Error(`${path}: HTTP ${res.status}`);
  return raw ? res : res.json();
}
function q() {
  const p = new URLSearchParams({ from: state.from, to: state.to });
  if ($("f-project").value) p.set("project", $("f-project").value);
  if ($("f-client").value) p.set("client", $("f-client").value);
  if ($("f-billable").checked) p.set("billable", "true");
  return p.toString();
}

// ------------------------------------------------------------------ Anmeldung

function showLogin(message) {
  $("report").hidden = true;
  state.token = null;
  sessionStorage.removeItem(KEY);
  localStorage.removeItem(KEY);
  $("app").hidden = true;
  $("top-actions").hidden = true;
  $("login").hidden = false;
  $("login-error").hidden = !message;
  $("login-error").textContent = message || "";
  $("token").value = "";
  $("token").focus();
}

async function login(token, remember) {
  state.token = token;
  try {
    await api("/api/v1/events?limit=1");
  } catch (e) {
    showLogin(e instanceof AuthError ? t("login.wrong") : t("login.unreachable", e.message));
    return;
  }
  (remember ? localStorage : sessionStorage).setItem(KEY, token);
  $("login").hidden = true;
  $("app").hidden = false;
  $("top-actions").hidden = false;
  try { await loadMeta(); } catch (e) { return showLogin(t("login.again")); }
  load();
}

// ------------------------------------------------------------------ Filter

let meta = { projects: [], clients: [] };

function fillSelect(sel, items) {
  const keep = sel.value;
  sel.replaceChildren(el("option", null, t("all")));
  sel.firstChild.value = "";
  for (const [value, label] of items) { const o = el("option", null, label); o.value = value; sel.append(o); }
  sel.value = items.some(([v]) => v === keep) ? keep : "";
}

function fillProjects() {
  const c = $("f-client").value;
  const list = meta.projects.filter((p) => !c || p.client === c);
  fillSelect($("f-project"), list.map((p) => [p.id || p.name, p.client && !c ? `${p.name} (${p.client})` : p.name]));
}

async function loadMeta() {
  try { meta = await api("/api/v1/projects"); } catch (e) { if (e instanceof AuthError) throw e; meta = { projects: [], clients: [] }; }
  fillSelect($("f-client"), meta.clients.map((c) => [c, c]));
  fillProjects();
}

// ------------------------------------------------------------------ Laden & Anzeigen

async function load() {
  $("error").hidden = true;
  try {
    const [health, entries, summary, events] = await Promise.all([
      fetch("/health", { cache: "no-store" }).then((r) => r.json()).catch(() => null),
      api(`/api/v1/entries?${q()}`),
      api(`/api/v1/reports/summary?${q()}&group_by=${$("group").value}`),
      api("/api/v1/events?limit=25"),
    ]);
    renderHealth(health);
    renderStats(entries, summary, events);
    renderGroups(summary);
    renderEntries(entries);
    renderEvents(events);
  } catch (e) {
    if (e instanceof AuthError) return showLogin(t("login.again"));
    $("error").textContent = t("error.load", e.message);
    $("error").hidden = false;
  }
}

function renderHealth(h) {
  const p = $("health");
  p.className = h && h.status === "ok" ? "pill" : "pill bad";
  p.textContent = h && h.status === "ok" ? t("health.ok") : t("health.bad");
  $("version").textContent = h && h.version ? (h.version === "dev" ? t("version.dev") : h.version) : "";
  if (h && h.version) $("version").title = t("version.title", h.version);
}

function renderStats(entries, summary, events) {
  $("total").textContent = hm(summary.total_seconds);
  $("count").textContent = entries.length;
  $("amount").textContent = money(summary.total_amount);
  $("last").textContent = events.length ? `${stamp(events[0].received_at)} · ${events[0].event}` : t("stat.nothing");
}

function renderGroups(summary) {
  const box = $("groups");
  box.replaceChildren();
  if (!summary.groups.length) { box.append(el("p", "empty", t("group.empty"))); return; }
  const max = Math.max(...summary.groups.map((g) => g.seconds), 1);
  const byDay = summary.group_by === "day";
  for (const g of summary.groups) {
    const row = el("div", "group");
    row.append(el("div", null, byDay ? dayLabel(g.key) : groupKey(g.key)));
    const bar = el("div", "bar"), fill = el("div");
    fill.style.width = `${(g.seconds / max) * 100}%`;
    bar.append(fill);
    row.append(bar);
    row.append(el("div", "num", g.amount ? `${hm(g.seconds)} · ${money(g.amount)}` : hm(g.seconds)));
    box.append(row);
  }
}

function renderEntries(entries) {
  const body = $("entries");
  body.replaceChildren();
  if (!entries.length) {
    const tr = el("tr"), td = el("td", "empty", t("entries.empty"));
    td.colSpan = 8; tr.append(td); body.append(tr); return;
  }
  let total = 0;
  for (const e of entries) {
    const tr = el("tr");
    tr.append(el("td", "nowrap", dayLabel(e.local_date || e.start.slice(0, 10))));
    const span = el("td", "nowrap");
    if (e.end) span.textContent = `${time(e.start)}–${time(e.end)}`;
    else { span.textContent = `${time(e.start)}–`; span.append(el("span", "running", e.paused ? t("paused") : t("running"))); }
    tr.append(span);
    tr.append(el("td", "num", e.break_seconds ? `${Math.round(e.break_seconds / 60)} min` : ""));
    tr.append(el("td", "num", e.duration_seconds != null ? hm(e.duration_seconds) : ""));
    total += e.duration_seconds || 0;
    const proj = el("td");
    if (e.project) {
      const dot = el("span", "dot");
      if (e.project.color && COLOR.test(e.project.color)) dot.style.background = e.project.color.slice(0, 7);
      proj.append(dot, document.createTextNode(e.project.name));
      if (e.project.client) { proj.append(el("br"), el("span", "client", e.project.client.name)); }
    } else proj.append(el("span", "muted", t("noProject")));
    tr.append(proj);
    tr.append(el("td", null, e.note || ""));
    const tags = el("td");
    for (const t of e.tags || []) tags.append(el("span", "tag", t));
    tr.append(tags);
    tr.append(el("td", null, e.billable ? "✓" : ""));
    body.append(tr);
  }
  const tr = el("tr", "total");
  tr.append(el("td", null, t("total")), el("td"), el("td"), el("td", "num", hm(total)));
  const rest = el("td"); rest.colSpan = 4; tr.append(rest);
  body.append(tr);
}

function renderEvents(events) {
  const body = $("events");
  body.replaceChildren();
  if (!events.length) {
    const tr = el("tr"), td = el("td", "empty", t("events.empty"));
    td.colSpan = 4; tr.append(td); body.append(tr); return;
  }
  for (const e of events) {
    const tr = el("tr");
    tr.append(el("td", "nowrap", stamp(e.received_at)), el("td", null, e.event),
      el("td", "muted small", e.entry_id ? e.entry_id.slice(0, 8) : "–"), el("td", "muted small", e.device_id ? e.device_id.slice(0, 8) : "–"));
    body.append(tr);
  }
}

// ------------------------------------------------------------------ Bericht

let reportEntries = [];
const longDate = (s) => new Date(s + "T12:00:00").toLocaleDateString(locale, { day: "2-digit", month: "2-digit", year: "numeric" });
const dayLong = (s) => new Date(s + "T12:00:00").toLocaleDateString(locale, { weekday: "short", day: "2-digit", month: "2-digit", year: "numeric" });
const hours = (sec) => (sec / 3600).toLocaleString(locale, { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const amountOf = (e) => (e.billable && e.project && e.project.hourly_rate ? (e.duration_seconds / 3600) * e.project.hourly_rate : 0);

async function openReport() {
  $("error").hidden = true;
  try {
    reportEntries = (await api(`/api/v1/entries?${q()}`)).filter((e) => e.end && e.duration_seconds != null);
  } catch (e) {
    if (e instanceof AuthError) return showLogin(t("login.again"));
    $("error").textContent = t("error.report", e.message); $("error").hidden = false; return;
  }
  $("app").hidden = true;
  $("report").hidden = false;
  renderReport();
  window.scrollTo(0, 0);
}

function closeReport() { $("report").hidden = true; $("app").hidden = false; }

function table(headers, rows, numeric, totalRow) {
  const t = el("table"), thead = el("thead"), hr = el("tr");
  headers.forEach((h, i) => hr.append(el("th", numeric.includes(i) ? "num" : null, h)));
  thead.append(hr); t.append(thead);
  const body = el("tbody");
  for (const r of rows) {
    const tr = el("tr");
    r.forEach((c, i) => { const td = el("td", numeric.includes(i) ? "num" : null); if (c instanceof Node) td.append(c); else td.textContent = c ?? ""; tr.append(td); });
    body.append(tr);
  }
  if (totalRow) { const tr = el("tr", "total"); totalRow.forEach((c, i) => tr.append(el("td", numeric.includes(i) ? "num" : null, c ?? ""))); body.append(tr); }
  t.append(body);
  return t;
}

function renderReport() {
  const paper = $("paper");
  paper.replaceChildren();
  const list = reportEntries;
  const total = list.reduce((a, e) => a + e.duration_seconds, 0);
  const amount = list.reduce((a, e) => a + amountOf(e), 0);
  const days = [...new Set(list.map((e) => e.local_date || e.start.slice(0, 10)))].sort();

  // Kopf
  const head = el("div", "r-head"), left = el("div");
  left.append(el("h1", null, t("r.title")));
  const metaBox = el("div", "r-meta");
  const line = (label, value) => { if (!value) return; const d = el("div"); d.append(document.createTextNode(`${label}: `), el("strong", null, value)); metaBox.append(d); };
  line(t("r.period"), `${longDate(state.from)} – ${longDate(state.to)}`);
  line(t("r.personName"), $("r-name").value.trim());
  line(t("client"), $("f-client").value);
  const proj = $("f-project");
  line(t("project"), proj.value ? proj.options[proj.selectedIndex].textContent : "");
  if ($("f-billable").checked) line(t("r.selection"), t("r.billableOnly"));
  left.append(metaBox);
  const brand = el("div", "r-brand");
  brand.append(document.querySelector(".brand .mark").cloneNode(true), document.createTextNode("tikr"));
  head.append(left, brand);
  paper.append(head);

  if (!list.length) { paper.append(el("p", "empty", t("r.empty"))); return; }

  // Kennzahlen
  const kpis = el("div", "r-kpis");
  const kpi = (label, value) => { const d = el("div", null, label); d.append(el("b", null, value)); kpis.append(d); };
  kpi(t("r.workTime"), hm(total)); kpi(t("r.decimal"), `${hours(total)} h`); kpi(t("r.workDays"), days.length); kpi(t("r.entryCount"), list.length);
  if (amount > 0) kpi(t("r.amount"), money(amount));
  paper.append(kpis);

  // Projekte
  const byProject = new Map();
  for (const e of list) {
    const k = e.project ? e.project.id || e.project.name : "";
    const g = byProject.get(k) || { name: e.project ? e.project.name : t("noProject"), client: e.project && e.project.client ? e.project.client.name : "",
                                     rate: e.project ? e.project.hourly_rate : null, n: 0, sec: 0, amount: 0 };
    g.n++; g.sec += e.duration_seconds; g.amount += amountOf(e); byProject.set(k, g);
  }
  const groups = [...byProject.values()].sort((a, b) => b.sec - a.sec);
  paper.append(el("h2", null, t("r.projects")));
  if (amount > 0) {
    paper.append(table([t("project"), t("client"), t("r.entryCount"), t("col.time"), t("r.hours"), t("r.rate"), t("r.amount")],
      groups.map((g) => [g.name, g.client, g.n, hm(g.sec), hours(g.sec), g.rate ? money(g.rate) : "", g.amount ? money(g.amount) : ""]),
      [2, 3, 4, 5, 6], [t("total"), "", list.length, hm(total), hours(total), "", money(amount)]));
  } else {
    paper.append(table([t("project"), t("client"), t("r.entryCount"), t("col.time"), t("r.hours")],
      groups.map((g) => [g.name, g.client, g.n, hm(g.sec), hours(g.sec)]), [2, 3, 4], [t("total"), "", list.length, hm(total), hours(total)]));
  }

  // Tage
  if ($("r-days").checked) {
    paper.append(el("h2", null, t("r.dailyOverview")));
    const rows = days.map((d) => {
      const es = list.filter((e) => (e.local_date || e.start.slice(0, 10)) === d);
      const start = es.reduce((a, e) => (e.start < a ? e.start : a), es[0].start);
      const end = es.reduce((a, e) => (e.end > a ? e.end : a), es[0].end);
      const brk = es.reduce((a, e) => a + (e.break_seconds || 0), 0);
      const sec = es.reduce((a, e) => a + e.duration_seconds, 0);
      return [dayLong(d), time(start), time(end), brk ? `${Math.round(brk / 60)} min` : "", hm(sec)];
    });
    paper.append(table([t("col.date"), t("r.start"), t("r.end"), t("col.break"), t("r.workTime")], rows, [3, 4], [t("total"), "", "", "", hm(total)]));
  }

  // Einträge
  if ($("r-entries").checked) {
    paper.append(el("h2", null, t("r.entriesTitle")));
    const rows = list.map((e) => {
      const p = el("span");
      p.append(document.createTextNode(e.project ? e.project.name : "–"));
      if (e.project && e.project.client && !$("f-client").value) p.append(el("span", "client", ` · ${e.project.client.name}`));
      const note = el("span", "r-note", [e.note, (e.tags || []).map((t) => `#${t}`).join(" ")].filter(Boolean).join("  "));
      return [dayLabel(e.local_date || e.start.slice(0, 10)), `${time(e.start)}–${time(e.end)}`,
              e.break_seconds ? `${Math.round(e.break_seconds / 60)} min` : "", hm(e.duration_seconds), p, note];
    });
    paper.append(table([t("col.date"), t("col.time"), t("col.break"), t("col.duration"), t("project"), t("col.note")], rows, [2, 3], [t("total"), "", "", hm(total), "", ""]));
  }

  if ($("r-sign").checked) {
    const s = el("div", "r-sign");
    s.append(el("div", null, t("r.signSelf")), el("div", null, t("r.signClient")));
    paper.append(s);
  }
  paper.append(el("div", "r-foot", t("r.footer", new Date().toLocaleString(locale, { dateStyle: "medium", timeStyle: "short" }))));
}

// ------------------------------------------------------------------ Bedienung

function setRange(name) {
  state.range = name;
  const [a, b] = rangeDates(name);
  state.from = iso(a); state.to = iso(b);
  $("from").value = state.from; $("to").value = state.to;
  for (const btn of document.querySelectorAll("#ranges button")) btn.classList.toggle("active", btn.dataset.range === name);
}

function customRange() {
  if (!$("from").value || !$("to").value) return;
  state.from = $("from").value; state.to = $("to").value; state.range = null;
  for (const btn of document.querySelectorAll("#ranges button")) btn.classList.remove("active");
  load();
}

async function downloadCsv() {
  const btn = $("csv");
  btn.disabled = true;
  try {
    const res = await api(`/api/v1/export.csv?${q()}&lang=${lang}`, true);
    const url = URL.createObjectURL(await res.blob());
    const a = el("a");
    a.href = url; a.download = `tikr_${state.from}_${state.to}.csv`;
    document.body.append(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch (e) {
    if (e instanceof AuthError) return showLogin(t("login.again"));
    $("error").textContent = t("error.csv", e.message); $("error").hidden = false;
  } finally { btn.disabled = false; }
}

document.addEventListener("DOMContentLoaded", () => {
  applyStatic();
  $("lang").addEventListener("change", (ev) => setLang(ev.target.value));
  $("login-form").addEventListener("submit", (ev) => { ev.preventDefault(); login($("token").value.trim(), $("remember").checked); });
  $("logout").addEventListener("click", () => showLogin());
  $("ranges").addEventListener("click", (ev) => { const r = ev.target.dataset && ev.target.dataset.range; if (r) { setRange(r); load(); } });
  $("from").addEventListener("change", customRange);
  $("to").addEventListener("change", customRange);
  $("group").addEventListener("change", load);
  $("refresh").addEventListener("click", async () => { await loadMeta().catch(() => {}); load(); });
  $("csv").addEventListener("click", downloadCsv);
  $("f-client").addEventListener("change", () => { fillProjects(); load(); });
  $("f-project").addEventListener("change", load);
  $("f-billable").addEventListener("change", load);
  $("open-report").addEventListener("click", openReport);
  $("r-back").addEventListener("click", closeReport);
  $("r-print").addEventListener("click", () => window.print());
  $("r-name").value = localStorage.getItem(NAME_KEY) || "";
  $("r-name").addEventListener("input", () => { localStorage.setItem(NAME_KEY, $("r-name").value); renderReport(); });
  for (const id of ["r-days", "r-entries", "r-sign"]) $(id).addEventListener("change", renderReport);
  // Läuft die Seite offen, jede Minute neu laden (nur sichtbar und angemeldet).
  setInterval(() => { if (state.token && !document.hidden && !$("app").hidden) load(); }, 60_000);

  setRange("this-week");
  const saved = sessionStorage.getItem(KEY) || localStorage.getItem(KEY);
  if (saved) login(saved, !!localStorage.getItem(KEY)); else showLogin();
});
