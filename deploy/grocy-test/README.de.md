# Ein Grocy zum Testen des Imports

[English](README.md) | Deutsch

Eine Wegwerf-Installation von [Grocy](https://grocy.info) mit einem erfundenen Haushalt. Der Import aus Grocy (FM-IMP)
wird gegen die Antworten ihrer API gebaut und getestet; ein echtes Grocy ist dafür nicht nötig. Sie ist kein Teil von
GrocMan und nichts für einen eigenen Haushalt: Ihre Zugangsdaten kennt jeder, und alle Daten sind weg, wenn sie endet.

Nötig sind Docker mit Compose und `curl`; das Skript läuft unter Linux und in Git Bash unter Windows, aus jedem Ordner.

```sh
sh deploy/grocy-test/grocy.sh up       # startet Grocy und wartet, bis es antwortet
sh deploy/grocy-test/grocy.sh seed     # füllt es: Produkte, Bestand und ein Journal mit jeder Buchungsart
sh deploy/grocy-test/grocy.sh record   # schreibt seine Antworten nach backend/src/test/resources/importing/grocy
sh deploy/grocy-test/grocy.sh compare  # zeichnet hier in einen eigenen Ordner neu auf und vergleicht mit den Aufzeichnungen dort
sh deploy/grocy-test/grocy.sh down     # entfernt alles samt Daten
```

- Adresse: http://127.0.0.1:18177, nur auf diesem Rechner. Anmeldung als `admin` / `admin`. Der Schlüssel der API steht
  in `grocy.sh`; weitere legt Grocy unter „API-Schlüssel verwalten“ an.
- Grocy hat keinen Weg ins Internet: Sein Netz ist `internal`, und nur das Gateway daneben veröffentlicht den Port.
- Projekt `grocman-grocy`, Container `grocman-grocy` und `grocman-grocy-gateway`: Es läuft neben den anderen Stacks.

## Aufzeichnungen

`index.tsv` nennt jede Anfrage mit Status, Medientyp und Datei ihrer Antwort. Die Dateien sind, was Grocy geschickt hat,
Byte für Byte, mit einer Ausnahme: `os` in `system-info.json` nennt den Kernel des aufzeichnenden Rechners, und `record`
schreibt stattdessen `Linux`. Zwei Aufzeichnungen frischer Instanzen unterscheiden sich in dem, was Grocy neu erzeugt:
Zeitpunkte, vom Tag des Laufs aus gerechnete Daten und die Kennungen von Bestandssätzen und Buchungen (`stock_id`,
`transaction_id`, `correlation_id`). `compare` ersetzt sie (`normalise.php`) und meldet jeden anderen Unterschied.

Nach einer Änderung von `seed.php`: `down`, `up`, `seed`, `record`. Am Ende anfügen, nicht einfügen: Die Reihenfolge der
Anfragen bestimmt die Nummern der Datensätze. Was die Antworten bedeuten, steht in `Planung/Recherche/Grocy-API.md`.
