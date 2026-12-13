# Sicherheitsrichtlinie – NEXUS CONNECT

Copyright: Sven Schwalbach

## Unterstützte Versionen

NEXUS CONNECT befindet sich derzeit in aktiver Entwicklung.

Sicherheitskorrekturen werden zunächst für den aktuellen Entwicklungsstand vorgenommen.

## Sicherheitslücken melden

Ein vertraulicher Meldeweg wird mit der Einrichtung des GitHub-Repositories festgelegt.

Sobald verfügbar, soll bevorzugt GitHub Private Vulnerability Reporting verwendet werden.

Bis dahin veröffentliche bitte keine Details zu einer noch nicht behobenen Schwachstelle in öffentlichen Issues oder Diskussionen.

Eine Meldung sollte enthalten:

- Betroffene Komponente und Version
- Sachliche Beschreibung des Problems
- Auswirkungen und mögliche Voraussetzungen
- Reproduzierbare, nicht destruktive Nachweise
- Kontaktmöglichkeit für Rückfragen

Keine fremden Geräte, Konten oder Systeme ohne ausdrückliche Berechtigung untersuchen oder testen.

## Sicherheitsgrundsätze

- Administratorschlüssel und Passwort-Hashes gehören nicht ins Repository.
- Geräte-Tokens dürfen nicht protokolliert oder veröffentlicht werden.
- Administratorsitzungen müssen widerrufbar sein.
- Dateioperationen müssen authentifiziert und autorisiert werden.
- Uploads müssen Größen- und Formatbeschränkungen beachten.
- Externe Verbindungen müssen HTTPS verwenden.
- Standortdaten dürfen nur nach bewusster Nutzeraktion und Bestätigung übertragen werden.
- Standortdaten dürfen nicht heimlich oder dauerhaft im Hintergrund erfasst werden.

## Nicht veröffentlichen

Folgende Daten gehören nicht in öffentliche oder private Git-Commits:

- `.env`-Dateien mit echten Werten
- Administratorschlüssel und Passwort-Hashes
- Geräte-Tokens und Pairing-Codes
- Produktivdatenbanken
- Hochgeladene Dateien und persönliche Daten
- Private Serveradressen und interne Infrastrukturdetails
- APKs mit eingebetteten privaten Serverkonfigurationen

## Reaktion auf Sicherheitsmeldungen

Meldungen werden geprüft, hinsichtlich ihrer Auswirkungen bewertet und bei bestätigten Problemen durch geeignete Korrekturen behandelt.

Eine öffentliche Beschreibung sollte erst nach einer verfügbaren Korrektur erfolgen.
