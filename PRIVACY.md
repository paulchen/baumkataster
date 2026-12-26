# Baumkataster · Datenschutzerklärung

Stand 26. Dezember 2026 · [English](#privacy-policy)

Verantwortlich für die Android-App Baumkataster und den Baumdienst ist
Paul Staroch, [android@rueckgr.at](mailto:android@rueckgr.at).
Du kannst die Karte ohne Konto und ohne Standortfreigabe nutzen. Die App
enthält keine Werbung und keine Analyse- oder Absturzmelde-SDKs.

## Standort und Kartenanfragen

Mit deiner Zustimmung ermittelt die App im Vordergrund deinen ungefähren
oder genauen Standort und zentriert damit die Karte. Das passiert jeweils
einmal beim ersten Start, beim Öffnen nach mindestens sechs Stunden Pause
oder beim Antippen der Standorttaste. Du kannst die Freigabe überspringen
oder jederzeit in den Android-Einstellungen unter Apps → Baumkataster →
Berechtigungen widerrufen. Die App verfolgt dich nicht im Hintergrund.

Auch wenn du die Karte von Hand verschiebst, lädt die App Daten über HTTPS.
Die App und MapLibre können den Verbindungsstatus von Netzwerk und WLAN prüfen.

- Der Baumdienst unter `android.rueckgr.at` erhält die IP-Adresse, technische
  Verbindungsdaten, den sichtbaren Kartenausschnitt mit Koordinaten und je
  nach Auswahl die Kennung eines Baumes oder einer Gemeinde.
- Je nach Kartenstil lädt dein Gerät Kartenkacheln direkt von der
  [OpenStreetMap Foundation](https://osmfoundation.org/wiki/Privacy_Policy)
  oder von [basemap.at](https://basemap.at/) über die Stadt Wien.
  Die Anbieter erhalten unter anderem IP-Adresse, Zeitpunkt, Kachelkoordinaten,
  Zoomstufe und App-Version. Für ihre Dienste gelten ihre eigenen
  Datenschutzhinweise. OpenStreetMap kann Anfragen weltweit verarbeiten.

Die App sendet keine gesonderte GPS-Meldung. Nach dem Zentrieren können
die Kartenanfragen deinen Standort trotzdem sehr genau erkennen lassen.
Die Standortfunktion ist freiwillig und beruht auf deiner Einwilligung.
Die technischen Anfragen dienen der Anzeige der Karte und dem sicheren
Betrieb des Dienstes. Daran besteht ein berechtigtes Interesse.

## Speicherung und Kontakt

Auf dem Gerät merkt sich die App die letzte Kartenmitte mit Zoomstufe,
den Kartenstil, den Zeitpunkt der letzten Nutzung und ob sie schon nach
der Standortfreigabe gefragt hat.
Die Ansicht kann deinem Standort entsprechen. Die App führt keinen
Standortverlauf. Wähle **Gemeinde wählen → Gespeicherte Ansicht löschen**,
um die Ansicht zurückzusetzen. Die Karteneinstellungen sind von der
Android-Sicherung ausgenommen. Kartenkacheln und Antworten werden lokal
zwischengespeichert und können frühere Ausschnitte erkennen lassen.
Lösche den App-Speicher in Android oder deinstalliere die App, um auch
diese Daten und den gespeicherten Abfragestatus zu entfernen.

Die Baumdatenbank speichert öffentliche Baumdaten und Importprotokolle.
Die App legt dort keine Benutzerprofile an.

Paul Staroch betreibt den Baumdienst auf einem Root-Server bei Hetzner
(`rueckgr.at`). Der Webserver Apache speichert Zugriffsprotokolle zur
Fehlersuche und zur Absicherung des Betriebs **ein Jahr** auf diesem
Server. Die Protokolle werden nicht an andere Dienste weitergeleitet.
Sie enthalten die IP-Adresse bzw. den Hostnamen, Zeitpunkt, die vollständige
Anfragezeile **einschließlich der Koordinaten des Kartenausschnitts und
angefragter IDs**, Antwortstatus und übertragene Datenmenge. Falls vorhanden,
werden auch Benutzerkennung, verweisende Seite und Client-Kennung (User-Agent)
erfasst. Durch das Zurücksetzen der App werden Serverprotokolle nicht gelöscht.

Für allgemeine Hilfe gibt es [öffentliche GitHub Issues](https://github.com/paulchen/baumkataster/issues).
Veröffentliche dort keine persönlichen Daten oder privaten Standorte.
Bei externen Links gelten die Hinweise der jeweiligen Anbieter, etwa
[GitHubs Datenschutzerklärung](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).
Private Anfragen per E-Mail werden zur Bearbeitung und für nötige Rückfragen verwendet.

Wende dich für Auskunft, Berichtigung, Löschung, Einschränkung,
Datenübertragbarkeit oder Widerspruch an Paul Staroch. Diese Rechte gelten
im jeweiligen gesetzlichen Umfang. Du kannst eine Einwilligung mit Wirkung
für die Zukunft widerrufen und dich bei der
[österreichischen Datenschutzbehörde](https://dsb.gv.at/) beschweren.

## Privacy policy

Updated 26 December 2026. Paul Staroch is responsible for the Baumkataster
Android app and registry service. Contact [android@rueckgr.at](mailto:android@rueckgr.at).
You can browse without an account or location permission. The app contains
no advertising, analytics or crash reporting SDKs.

### Location and network requests

With your consent the app requests one approximate or precise location fix
in the foreground on first launch, when you return after at least six hours
away, or each time you tap the location button.
It uses this fix to centre the map. You can skip the request or revoke
permission in Android under Apps → Baumkataster → Permissions at any time.
The app does not track you in the background.

Even when you navigate manually, the app requests data over HTTPS. The app
and MapLibre can check network and Wi-Fi connection status.

- The registry at `android.rueckgr.at` receives your IP address, connection
  information, visible map bounds including coordinates, and IDs of trees
  or municipalities you request.
- Depending on the style, your device requests tiles directly from the
  [OpenStreetMap Foundation](https://osmfoundation.org/wiki/Privacy_Policy)
  or [basemap.at](https://basemap.at/) through the City of Vienna. These
  providers receive your IP address, request time, tile coordinates,
  zoom level and app version. Their own privacy terms apply. OpenStreetMap
  may process tile requests worldwide.

The app sends no separate GPS report. Map requests after centring may still
reveal your precise location. The optional location function relies on your
consent. Technical requests serve the legitimate interests of displaying
the requested map and operating the service securely.

### Storage, support and your rights

On your device the app remembers the last map centre, zoom, style,
the time you last used the app and whether it has asked about location.
The saved view may correspond to your location. The app keeps no location
history. Use **Choose a municipality
→ Clear saved view** to reset the view. Map preferences are excluded from
Android backups. Cached tiles and registry responses may reveal previous
views. Clear app storage in Android or uninstall the app to remove these
files and the prompt flag as well.

The registry database stores public tree data and import records.
The app creates no user profiles there.

Paul Staroch operates the registry on a dedicated server hosted by Hetzner
(`rueckgr.at`). Apache keeps access logs on this server for **one year**
for troubleshooting and service security. These logs are not forwarded
to other services. Entries include the IP address or hostname, timestamp,
full request line **including map bounds and requested IDs**, response
status and bytes sent. They also include any supplied user identity,
referring page and client identifier (User-Agent). Clearing app storage
does not delete server logs.

For general support use [public GitHub Issues](https://github.com/paulchen/baumkataster/issues).
Keep personal details and private locations out of public reports.
External services have their own policies, including
[GitHub’s privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).
Private email is used to handle your enquiry and necessary follow-up.

Contact Paul Staroch to request access, correction, erasure, restriction or
portability, or to object to processing where applicable. You may withdraw
consent for future processing and lodge a complaint with the
[Austrian Data Protection Authority](https://dsb.gv.at/).
