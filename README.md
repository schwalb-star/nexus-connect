# NEXUS CONNECT

**NEXUS CONNECT** ist ein Android- und Webprojekt zur kontrollierten Verwaltung und Verbindung eigener Geräte mit einem selbst betriebenen Backend.

Copyright: Sven Schwalbach

## Projektbestandteile

| Bestandteil | Technologie | Aufgabe |
|---|---|---|
| Android-App | Kotlin, Jetpack Compose | Geräteverbindung, Dateiverwaltung, Einstellungen |
| Backend | Python, FastAPI, SQLite | API, Authentifizierung, Datenverwaltung |
| Web-Dashboard | HTML, CSS, JavaScript | Administrationsoberfläche |

## Funktionen

- Geräte-Kopplung über zeitlich begrenzte Pairing-Codes
- Geräteauthentifizierung mit individuellen Tokens
- Datei- und Medienübertragung
- Dateiübersicht sowie Download und Löschung
- Geräteinformationen
- Administrations-Dashboard
- Verwaltung von Geräten und Sitzungen
- Systemübersicht und Speicheranzeige
- Manuelle, einmalige und ausdrücklich bestätigte Standortübermittlung
- Dashboard mit mehreren Darstellungsvarianten

Standortdaten werden nur nach einer bewussten Aktion des Nutzers und dessen Bestätigung übermittelt. Die Android-App benötigt dafür keine Hintergrund-Standortberechtigung.

## Architektur

```text
+-----------------------+
| Android-App           |
| Kotlin / Compose      |
+-----------+-----------+
            |
            | HTTPS
            v
+-----------------------+
| FastAPI-Backend       |
| Authentifizierung     |
| Datei- und Geräte-API |
+-----------+-----------+
            |
       +----+----+
       |         |
       v         v
+-----------+  +----------------+
| SQLite    |  | Dateispeicher  |
+-----------+  +----------------+

+-----------------------+
| Web-Dashboard         |
| HTML / CSS / JS       |
+-----------+-----------+
            |
            | HTTPS
            v
       FastAPI-Backend
```

## Voraussetzungen

### Backend

- Python 3.11 oder neuer
- pip
- Linux- oder vergleichbare Python-Umgebung

### Android

- JDK 21
- Android SDK 36
- Gradle Wrapper aus dem Repository
- Android-Gerät oder Emulator ab API 26

## Backend einrichten

Im Projektverzeichnis:

```bash
cd backend

python3 -m venv .venv
source .venv/bin/activate

python -m pip install --upgrade pip
pip install -r requirements.txt
```

Das Backend benötigt eine sichere Administratorkonfiguration außerhalb des Repositorys.

Die produktive Konfigurationsdatei wird außerhalb des Repositorys an einem geschützten Speicherort abgelegt.

Eine unverbindliche Vorlage befindet sich in `backend/admin.env.example`. Sie wird nicht automatisch geladen.

Die Konfigurationsdatei benötigt folgende Einträge:

- `NEXUS_ADMIN_PASSWORD_HASH`: Argon2id-Hash des Administratorkennworts
- `NEXUS_ADMIN_SECRET`: zufälliger JWT-Signaturschlüssel mit mindestens 48 Zeichen

Der Backend-Code prüft die Dateirechte. Geeignet sind beispielsweise `600` oder `640`; die Datei muss für den Backend-Prozess lesbar sein.

Der optionale Datenbankpfad `NEXUS_DATABASE_PATH` wird als Umgebungsvariable des Backend-Prozesses gesetzt. Ohne diese Variable wird standardmäßig `/opt/nexus-connect/database/nexus.db` verwendet.

Echte Zugangsdaten, Hashes, Tokens und Produktionsdaten gehören niemals in das Repository oder in Git-Commits.

Das Backend kann beispielsweise mit folgendem Befehl gestartet werden:

```bash
uvicorn app.main:app --host 127.0.0.1 --port 8765
```

Der Start erfolgt aus dem Verzeichnis `backend` mit aktivierter virtueller Umgebung.

## Android-App bauen

Die Serveradresse wird beim Build als Gradle-Property übergeben.

Beispiel:

```bash
cd android

./gradlew assembleDebug \
  -PnexusBaseUrl=https://your-server.example
```

Die Adresse muss HTTPS verwenden und darf keine Zugangsdaten, Pfade oder Query-Parameter enthalten.

Ohne `nexusBaseUrl` wird keine Serveradresse in die App eingebaut. Netzwerkfunktionen stehen dann nicht zur Verfügung.

Die Serveradresse ist eine Konfiguration und kein Geheimnis. Zugangstokens dürfen nicht in den Build-Parametern hinterlegt werden.

## Dashboard

Das Dashboard befindet sich unter:

```text
dashboard/public/
```

Die statischen Dateien werden vom FastAPI-Backend ausgeliefert. Der Einstieg erfolgt über:

```text
/dashboard/
```

## Sicherheit und Betrieb

- Backend standardmäßig nur an eine lokale Schnittstelle binden.
- Externen Zugriff ausschließlich über einen abgesicherten HTTPS-Zugang bereitstellen.
- Administratorkonfiguration außerhalb des Repositorys speichern.
- Datenbank, Uploads, Logs und Backups nicht veröffentlichen.
- Regelmäßige, geschützte Backups erstellen.
- Geräte-Tokens und Administratorsitzungen widerrufbar halten.
- Standortübermittlung ausschließlich manuell und nutzerbestätigt durchführen.

## Projektstatus

NEXUS CONNECT befindet sich in aktiver Entwicklung.

Die Android-App und das Dashboard wurden in der Entwicklungsumgebung gebaut und manuell getestet. Eine vollständige automatisierte Test-Suite ist derzeit noch nicht Bestandteil dieses Repositorys.

## Lizenz

NEXUS CONNECT wird unter der MIT-Lizenz veröffentlicht.

Copyright (c) 2026 Sven Schwalbach.

Die vollständigen Lizenzbedingungen stehen in der Datei `LICENSE`.
