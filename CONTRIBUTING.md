# Mitwirken an NEXUS CONNECT

Vielen Dank für dein Interesse an NEXUS CONNECT.

Dieses Dokument beschreibt, wie Änderungen vorbereitet und eingereicht werden.

## 1. Grundregeln

- Änderungen müssen nachvollziehbar und technisch begründet sein.
- Bestehende Funktionen dürfen nicht unbeabsichtigt beschädigt werden.
- Sicherheits- und Datenschutzanforderungen haben Vorrang.
- Zugangsdaten, Tokens und persönliche Nutzerdaten dürfen niemals eingecheckt werden.
- Größere Architekturänderungen müssen vor der Umsetzung abgestimmt werden.

## 2. Entwicklungsumgebung

### Android
- JDK 21
- Android SDK 36
- Gradle Wrapper des Projekts verwenden

### Backend
- Python 3.11 oder neuer
- Abhängigkeiten aus `backend/requirements.txt`

## 3. Branch-Konvention

Der Hauptbranch `main` enthält den geprüften Projektstand.

Für Änderungen werden eigene Branches verwendet:

- `feature/kurze-beschreibung` – neue Funktionen
- `fix/kurze-beschreibung` – Fehlerbehebungen
- `docs/kurze-beschreibung` – Dokumentation
- `refactor/kurze-beschreibung` – interne Verbesserungen

Direkte Änderungen an `main` sollen vermieden werden.

## 4. Änderungen einreichen

1. Repository forken oder einen eigenen Branch erstellen.
2. Änderungen in kleinen, nachvollziehbaren Schritten umsetzen.
3. Betroffene Funktionen lokal prüfen.
4. Änderungen committen.
5. Einen Pull Request gegen `main` erstellen.
6. Beschreibung, Motivation und Testergebnisse angeben.

## 5. Commit-Nachrichten

Commit-Nachrichten sollen kurz und eindeutig sein.

Beispiele:

- `feat: add device settings`
- `fix: validate upload size`
- `docs: update installation guide`
- `refactor: simplify API client`

## 6. Qualitätsprüfung

Vor einem Pull Request:

- Android-Projekt erfolgreich kompilieren.
- Backend auf Python-Syntaxfehler prüfen.
- Betroffene API-Funktionen testen.
- Dashboard auf JavaScript- und Darstellungsfehler prüfen.
- `git diff --check` ausführen.
- Keine unbeabsichtigten Dateien oder lokalen Konfigurationen einreichen.

## 7. Sicherheit und Datenschutz

Nicht einreichen:

- Passwörter, API-Schlüssel oder JWT-Secrets
- Geräte- und Sitzungstokens
- Produktionsdatenbanken oder Nutzerdateien
- private Serveradressen oder Infrastrukturdetails
- APKs mit privaten Serverkonfigurationen

Standortfunktionen müssen transparent, freiwillig und ausdrücklich durch den Gerätebenutzer ausgelöst werden. Verdeckte Überwachung oder heimliche Datenerfassung ist nicht zulässig.

Sicherheitslücken bitte gemäß `SECURITY.md` behandeln. Ungepatchte Schwachstellen nicht öffentlich beschreiben.

## 8. Pull-Request-Beschreibung

Jeder Pull Request sollte enthalten:

- Was wurde geändert?
- Warum ist die Änderung notwendig?
- Welche Dateien oder Komponenten sind betroffen?
- Welche Prüfungen wurden durchgeführt?
- Gibt es bekannte Einschränkungen?

## 9. Review und Zusammenführung

Pull Requests werden vor der Zusammenführung geprüft.

Maintainer können Änderungen anfordern oder Pull Requests ablehnen, wenn Qualitäts-, Sicherheits- oder Datenschutzanforderungen nicht erfüllt sind.

Die Zusammenführung nach `main` erfolgt erst nach erfolgreicher Prüfung.
