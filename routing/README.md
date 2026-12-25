# Biker lokal testen

Im Projektverzeichnis mit Python ab 3.11, Java (getestet mit OpenJDK 27) und curl ausführen.

```sh
python3 routing/check.py
python3 -m unittest discover -s routing -v
```

Beim ersten Lauf lädt der Streckentest rund 190 MB in `.cache/`. Folgeläufe verwenden diese Dateien offline. Das Skript prüft die SHA-256 des BRouter-Archivs und entpackt daraus nur die Engine, das Originalprofil und die Attributtabelle. Die Prüfsumme der regionalen Datei steht in der Ausgabe. Der Downloadserver aktualisiert das Segment regelmäßig. Für identische Wiederholungen die Datei mit dem in [results.md](results.md) genannten Hash aufbewahren. Um neuere Daten zu testen, die bisherige Datei vorher aus `.cache/segments/` verschieben.

Pro Fahrt entstehen unter `output/` ein GPX-Track und ein GeoJSON-Feature mit BRouter-Wegattributen. Der Prozess endet bei Abweichungen mit Fehlerstatus. Die Unit-Tests verwenden ausschließlich synthetische Fehlfahrten und benötigen keine Downloads.

## Testverfahren

In [cases/wuppertal.json](cases/wuppertal.json) stehen alle Koordinaten als Längengrad und Breitengrad. Nur Start und Ziel gehen an BRouter. Die Kontrollstellen sind aus dem ersten plausiblen Lauf abgeleitet und dienen der Regression. Sie belegen keine optimale Ausfahrt.

Der Test prüft die Zuordnung von Start und Ziel im Umkreis von 30 m und die Reihenfolge der Kontrollstellen mit 12 m Toleranz. Alle vier Meter oder häufiger vergleicht er den Verlauf mit der unabhängigen OSM-Geometrie der Trasse. Zwischen den Kontrollstellen darf der Abstand höchstens 3 m betragen. Außerhalb darf die Fahrt die Trasse nicht wieder berühren. Direkt an den Anschlüssen gilt ein Puffer von 12 m. Die Trassenlänge ist eine lokale Näherung. Nahezu deckungsgleiche Wege und übereinanderliegende Ebenen kann der geometrische Test nicht unterscheiden.

D prüft zusätzlich die Wegattribute und schließt die Geometrie des gesperrten Fußwegs bis auf 8 m um seine Endpunkte aus. Die erwartete Umfahrung verläuft hier vollständig über Wohnstraßen. Das ist eine Erwartung für diesen einzelnen Testfall.

## Datenherkunft

- [BRouter 1.7.11](https://github.com/abrensch/brouter/releases/tag/v1.7.11) mit `profiles2/trekking.brf` und `profiles2/lookups.dat` aus demselben Archiv.
- [Routingsegment E5_N50](https://brouter.de/brouter/segments4/E5_N50.rd5) für den Testbereich.
- [cases/ways.json](cases/ways.json) enthält die Koordinaten der Wege aus [Relation 2969577](https://www.openstreetmap.org/relation/2969577/history/78) mit mindestens einem Knoten zwischen 7,103° und 7,2° Ost sowie [Weg 165264610](https://www.openstreetmap.org/way/165264610/history/7). Quelle sind die OSM-API und die dort am 24.12.2026 verfügbaren Knotengeometrien.
- Kartendaten und daraus abgeleitete Geometrien © [OpenStreetMap-Mitwirkende](https://www.openstreetmap.org/copyright), [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). BRouter und die regionale Datei werden separat heruntergeladen.

## Biker 0.8

Nach der Vorbereitung führt `python3 routing/check_profiles.py` die vier unabhängigen Geometrieprüfungen für jedes der vier generierten Profile aus. Bei D wird zusätzlich die Einbahnrichtung geprüft. Die Kotlin-Tests prüfen die eingebettete Engine mit Profilwechsel, Vermeidungsoptionen, persönlichen Punkten und Höhen- und Belagsdaten.

## Routenvergleich über viele Fahrten

```sh
python3 routing/benchmark.py          # mit dem gespeicherten Stand vergleichen
python3 routing/benchmark.py --save   # neuen Stand übernehmen
```

Berechnet 96 feste Fahrten aus [cases/trips.json](cases/trips.json) mit allen vier Profilen, etwa zehn Sekunden lang. Es sind Verbindungen zwischen Orten und Stadtteilen sowie zufällige Punkte in zwölf Städten zwischen Wuppertal, Dortmund und Lüdenscheid. Eigene Strecken lassen sich dort mit Name, Start und Ziel ergänzen. Danach den Stand einmal neu speichern, bevor sich am Profil etwas ändert.

Nach jeder Änderung an `scripts/direct.py` zuerst das Skript und dann den Vergleich ausführen. Neben den Summen stehen die Fahrten mit den größten Umwegen, denn Durchschnitte verdecken einzelne schlechte Strecken.

- **Hauptstraße:** trunk, primary und secondary ohne getrennten Radweg.
- **Viel Verkehr:** Verkehrsschätzung ab Klasse 5 ohne getrennten Radweg oder Radfahrstreifen.
- **Autofrei:** Wege ohne Autos, getrennte Radwege und Fahrradstraßen.

Der Verkehr ist eine Schätzung aus den BRouter-Daten. Das Profil und der Vergleich nutzen dieselbe Schätzung. Die Zahlen zeigen also, ob eine Änderung wirkt, und nicht, wie sich die Strecke fährt. Dafür braucht es bekannte Strecken und den Vergleich mit Cyclers.
