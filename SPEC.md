# Biker – Fahrradnavigation für den Alltag

Stand 24.12.2026 · [Streckenvergleich](routing/results.md) für den Ersatzfall abgeschlossen. [Android-Prototyp](HANDBUCH.md) aus Phase 2 im Emulator getestet. Die Standorttests E und F bestehen. Für 0.3 sind die Fahrt auf echter Hardware und der Hörtest noch offen. Die persönliche Strecke bleibt offen.

## Ausgangspunkt

Der Nutzer fährt im Alltag mit Organic Maps. Die App ignoriert eine stadtweite Fahrradtrasse und fordert ihn sogar dann wiederholt zum Verlassen auf, wenn er bereits darauf fährt. Biker soll auf Android eine Fahrradnavigation im Stil von Cyclers bieten. Entscheidend ist, ob der Nutzer der vorgeschlagenen Strecke im Alltag tatsächlich folgen möchte.

Stadt, Trassenname und konkrete Fahrten sind noch unbekannt. Die Ursache des beobachteten Verhaltens ist offen. Die folgenden Produkt- und Technikentscheidungen sind Vorschläge für den ersten Entwicklungszyklus.

## Was eine gute Route ausmacht

Wer auf einer durchgängigen, legal befahrbaren Trasse in Richtung Ziel fährt, soll dort bleiben können, auch wenn eine parallele Straße etwas kürzer ist. Biker soll rechtzeitig die passende Ausfahrt ankündigen. Führt die Trasse vom Ziel weg oder ist sie gesperrt, muss Biker einen sinnvollen Ausstieg finden.

Drei Situationen getrennt prüfen.

1. **Planung** – Vom Start außerhalb der Trasse einen sinnvollen Einstieg und Ausstieg finden.
2. **Standortzuordnung** – Bei paralleler Fahrbahn und ungenauem GPS erkennen, auf welchem Weg sich das Rad wahrscheinlich bewegt.
3. **Neuberechnung** – Wer bewusst auf die Trasse wechselt, bekommt ab dort eine neue Route zum Ziel. Ein ausgelassener Abbiegehinweis darf keine endlose Folge von Wendeaufforderungen auslösen.

## Vorgehen für den Streckenvergleich

Mit einem reproduzierbaren Routingversuch beginnen. Die App-Oberfläche folgt nach dem ersten Streckenvergleich.

1. Den Nutzer nach Stadt, Trassenname und einer typischen Fahrt mit Start und Ziel fragen. Öffentliche Kreuzungen oder Kartenpunkte reichen. Besonders hilfreich ist die Stelle, an der Organic Maps zum Abfahren auffordert. Ohne Antwort mit einem klar gekennzeichneten Ersatzfall weiterarbeiten.
2. Die Strecke in OpenStreetMap prüfen. Zufahrten, Verbindungen an Kreuzungen, Fahrradzugang, Fahrtrichtung, Oberfläche, eventuelle Sperren und Zugehörigkeit zu Radrouten ansehen. Prüfen, welche Angaben in den verwendeten BRouter-Daten tatsächlich verfügbar sind.
3. BRouter lokal mit festgehaltener Version, regionalen Routingdaten und einem unveränderten Alltagsprofil als Referenz ausführen. Profilname, Datenstand, Prüfsummen und Bezugsquellen dokumentieren. Vor Weitergabe Lizenzbedingungen prüfen. Große regionale Daten lokal außerhalb der Versionsverwaltung halten.
4. Eine Fahrt von außerhalb und eine zweite ab einem Punkt auf der Trasse jeweils ohne erzwungenen Zwischenpunkt berechnen. Ergebnisse als GPX sichern. Wenn das Standardprofil beide Fälle bereits löst, dieses zunächst übernehmen. Andernfalls den ersten problematischen Abzweig untersuchen und gezielt die Gewichtung anpassen.
5. Mindestens einen Gegenfall testen, bei dem ein früher Ausstieg sinnvoll ist. Keine Sonderregel für einen bestimmten Trassennamen oder eine OSM-ID einbauen.

**Lieferumfang für diesen Schritt** – Ein dokumentierter lokaler Testbefehl, versionierte Testfälle, verwendetes Profil und ein kurzer Ergebnisbericht. Vorgeschlagene Ablage unter `routing/` mit `README.md`, `profiles/`, `cases/` und `results.md`. Private Wohnadressen und persönliche GPS-Aufzeichnungen aus dem Repository heraushalten.

**Entscheidung danach** – Reicht das Standardprofil, liegt der nächste Schwerpunkt auf Standortzuordnung und Neuberechnung. Bei fehlenden Verbindungen oder widersprüchlichen Kartendaten die konkrete Stelle dokumentieren. Änderungen an OpenStreetMap erfordern eine unabhängige Prüfung vor Ort oder anhand geeigneter Quellen. Ein BRouter-Vergleich allein erklärt das Verhalten von Organic Maps nicht.

## Bewertungsmaßstab für die Testfahrten

Für jeden Fall Start, Ziel, Fahrtrichtung, erwarteten Einstieg, erwarteten Ausstieg und relevante Kontrollstellen festhalten. Kontrollstellen dienen nur der Auswertung. Bei parallelen Wegen anhand der tatsächlich benutzten Wege oder eindeutig unterscheidbarer Abschnitte prüfen. Reine GPS-Nähe zur Trasse reicht als Nachweis nicht aus.

| Fall | Erwartetes Ergebnis |
| --- | --- |
| A · Anfahrt | Die Route erreicht die Trasse über einen legalen Zugang und folgt ihr bis zur erwarteten Ausfahrt. |
| B · Bereits auf der Trasse | Die Route bleibt bis zur sinnvollen Ausfahrt auf der Trasse. Kein kurzer Umweg über die Parallelstraße. |
| C · Ziel abseits | Die Route verlässt die Trasse am passenden Anschluss und führt ohne unnötige Schleife zum Ziel. |
| D · Gesperrter Abschnitt | Die Route umfährt eine in den Testdaten erfasste Fahrradsperre, auch bei höchster Radwegpräferenz. |
| E · GPS driftet kurz ab | Eine simulierte Fahrt auf der Trasse mit einzelnen Messpunkten auf der Parallelstraße löst keine Wendeansage aus. |
| F · Bewusster Wechsel | Nach eindeutigem Wechsel von der Straße auf die Trasse folgt die neue Route der Trasse, sofern sie zum Ziel führt. |

A bis C bilden den ersten Vergleich. D vor Übernahme eines angepassten Profils prüfen. E und F benötigen eine wiederholbar abspielbare Standortfolge und gehören zur aktiven Navigation.

Pro Variante Distanz, geschätzte Fahrzeit, genutzten Trassenabschnitt, unnötige Aus- und Wiedereinstiege sowie den ersten abweichenden Abzweig berichten. Fehlende Angaben als unbekannt kennzeichnen. Ergebnisse mit identischen Start- und Zielpunkten und demselben Datenstand vergleichen.

## Produktumfang der ersten alltagstauglichen Version

### Fahrt planen

- Karte öffnet am aktuellen Standort oder im zuletzt betrachteten Gebiet. Ohne Standortfreigabe bleibt manuelle Planung möglich.
- Ziel durch langes Drücken setzen oder aus lokalen Favoriten wählen. Start ist standardmäßig der aktuelle Standort und lässt sich verschieben.
- Vier Profile anbieten. **Alltag** bevorzugt durchgängige Radverbindungen, **Schnell** kurze Fahrzeiten, **Entspannt** ruhige Wege und **Sportlich** glatte Beläge.
- Unterschiedliche Routen auf der Karte zeigen. Eine Karte am unteren Rand zeigt Fahrzeit, Strecke und, soweit belastbar, Radweganteil. Bei gleichem Verlauf nur eine Linie anzeigen.
- „Navigation starten“ übernimmt die ausgewählte Strecke und das Profil. Eine Neuberechnung behält Ziel und Profil bei.

### Unterwegs

- Große nächste Abbiegung mit Entfernung, gut lesbare Karte in Fahrtrichtung, Reststrecke und Ankunftszeit. Schneller Zugriff auf Zentrieren, Stummschalten und Beenden.
- Sprachhinweise über die Android-Sprachausgabe. Bei fehlender lokaler Stimme bleibt visuelle Führung verfügbar. Navigation bei gesperrtem Bildschirm auf einem echten Gerät prüfen.
- Bei ungenauer Position die letzte plausible Route beibehalten, unsichere Hinweise zurückhalten und den Zustand anzeigen. Bei fehlendem GPS keine erfundene Bewegung.
- Für die Wegzuordnung mehrere Messungen, Genauigkeit, Bewegungsrichtung und erreichbare Anschlüsse berücksichtigen. Im Stand die GPS-Richtung gering gewichten. Erst bei bestätigter Abweichung neu berechnen. Veraltete Berechnungsergebnisse verwerfen.
- Bei einer Sackgasse bleibt Wenden möglich. Auf einer legalen, brauchbaren Weiterfahrt die Kosten einer Umkehr berücksichtigen.
- Beim Beenden Standortverfolgung und laufende Ansagen stoppen.

### Offline und Datenschutz

Eine Pilotregion gezielt herunterladen. Karten- und Routingdaten getrennt verwalten, Speicherbedarf und Stand anzeigen. Abgebrochene Aktualisierungen dürfen bestehende Daten nicht beschädigen. Außerhalb der Abdeckung klar anzeigen, was fehlt. Nach dem Download müssen Planung, Kartenanzeige und Neuberechnung im Flugmodus funktionieren.

Kein Konto, keine Telemetrie, keine dauerhafte Aufzeichnung von Fahrten im Normalbetrieb. Standortfreigabe erst für standortabhängige Funktionen anfordern. Für die spätere Diagnose nur bewusst gestartete lokale Aufzeichnungen verwenden.

## Routingregeln als erste Hypothesen

- Fahrradzugang, Fahrtrichtung und anwendbare Beschränkungen haben Vorrang. Unbekannte Eigenschaften von nachgewiesenen Verboten unterscheiden.
- Durchgängige getrennte Radwege, Fahrradstraßen und ruhige asphaltierte Verbindungen bevorzugen. Eine ausgeschilderte Radroute allein belegt weder bauliche Trennung noch Oberflächenqualität.
- Je nach Datenlage starken Verkehr, schlechte Oberflächen, Steigungen, häufiges Abbiegen und aufwendige Querungen abwerten. Doppelte Gewichtung bereits im Ausgangsprofil enthaltener Faktoren vermeiden.
- Für die ersten Testfälle darf eine komfortable Verbindung ungefähr 20 % länger als die direkte Vergleichsroute sein. Das ist ein Startwert zur Bewertung der Distanz. Lokale Weggewichte garantieren keine feste Umweggrenze. Größere Umwege im Bericht begründen und mit dem Nutzer abstimmen.
- Geschätzte Fahrzeit und interne Bewertung getrennt halten. Ein bevorzugter Radweg macht die angezeigte Fahrzeit nicht automatisch kürzer.

## Technischer Ausgangspunkt

| Bereich | Vorschlag |
| --- | --- |
| Android | Kotlin, Jetpack Compose, eine App mit klar getrennten Komponenten |
| Karte | MapLibre Native mit lokal nutzbaren Vektorkarten, Stil, Schriften und Symbolen |
| Routing | BRouter zunächst lokal als Vergleichswerkzeug, anschließend Einbettung in die App erproben |
| Navigation | Eigene Logik für Standortzuordnung, Fortschritt, Manöver und Neuberechnung |
| Standort und Sprache | Android-Standortdienste, Vordergrunddienst während der Fahrt, Android TextToSpeech |
| Speicherung | Dateien für regionale Daten, lokale Einstellungen und bei Bedarf Room für Favoriten |

Vor Festlegung der Android-Architektur einen kleinen Integrationstest durchführen. BRouter muss eine regionale Route im Flugmodus berechnen, die Geometrie muss auf der Offline-Karte erscheinen und Abbiegeinformationen müssen für die Navigation ausreichen. Speicherverbrauch und Dauer auf einem echten Gerät messen. Lizenzkompatibilität, Quellenangaben und Verteilung der Karten- und Routingdaten vor Veröffentlichung klären. Der Anbieter der Offline-Karten ist noch offen.

Routing und Navigation unabhängig von der Oberfläche testen. Der Router erhält Start, Ziel und Profil und liefert Geometrie, Manöver, Distanz und Zeit oder einen verständlichen Fehler. Die Navigation verarbeitet dieselben Standortdaten aus GPS oder einer Testaufzeichnung. Dadurch lassen sich E und F ohne erneute Fahrt prüfen.

## Reihenfolge und Abnahme

1. **Streckenvergleich** – A bis C dokumentiert und reproduzierbar. Bei einem Ersatzfall bleibt die echte Trasse als offene Abnahme bestehen.
2. **Android-Prototyp** – In einer Pilotregion zwei Kartenpunkte wählen, eine Offline-Route berechnen und anzeigen. D bestanden. Zu Beginn dürfen die Daten manuell auf das Gerät kopiert werden.
3. **Navigation** – E und F automatisiert prüfen. Dann eine reale Fahrt mit Abbiegehinweisen, absichtlicher Abweichung und gesperrtem Bildschirm durchführen.
4. **Alltagsversion** – Regionsdownload, Favoriten und Profilvergleich ergänzen. Im Flugmodus nach App-Neustart eine Fahrt planen, starten, neu berechnen und beenden. Auch fehlende Region und verweigerte Standortfreigabe testen.

Die Offline-Adresssuche für Start und Ziel ist seit 0.2 im Pilotgebiet verfügbar. Version 0.4 ergänzt die einmalige Standortauswahl, Favoriten und den Profilvergleich. Version 0.5 ergänzt den optionalen Download für den erweiterten Wuppertaler Ausschnitt, Zuhause, Arbeit, gespeicherte Strecken und den lokalen Zielverlauf. Seit 0.6 bietet Biker nach dem Verschieben der Karte und bei fehlender GPS-Abdeckung im Kartenbestand den Download des betreffenden Ausschnitts samt fehlender Routingdaten an. 0.7 ergänzt die weltweite Ortsübersicht, Offline-Suche in heruntergeladenen Karten und gebündelte Streckendownloads. Außerhalb des Wuppertaler Adresspakets sind Straßenbezüge von Hausnummern geschätzt und als Näherung markiert. 0.8 ergänzt den Profilvergleich mit Höhenverlauf, Belägen, persönlichen Wunschpunkten und zu meidenden Bereichen. 0.9 ergänzt automatischen Zoom, geglättete Fahrtrichtung, Nachtmodus, geordnete Zwischenziele und temporäre Umleitungen. 1.0 ergänzt GPX-Import und -Export, das Folgen eines Originaltracks, optionale lokale GPS-Aufzeichnung mit Statistiken, Fahrrad-POIs und Akkusparmodus. Später denkbar sind dauerhafte Sperren und lernende Präferenzen. Diese Funktionen sind für den ersten Streckentest entbehrlich.

## Einstiegspunkte

- [BRouter – Quellcode, Profile und Dokumentation](https://github.com/abrensch/brouter)
- [BRouter Web – manuelle Streckenvergleiche mit öffentlichen Punkten](https://brouter.de/brouter-web/)
- [OpenStreetMap – Wege und Relationen prüfen](https://www.openstreetmap.org/)
- [MapLibre Native](https://maplibre.org/maplibre-native/docs/book/)
