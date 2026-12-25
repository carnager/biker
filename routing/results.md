# Streckenvergleich vom 24.12.2026

Die Wuppertaler Nordbahntrasse ist ein Ersatzfall. Alle vier Fahrten wurden mit unverändertem BRouter-Profil „Trekking“ ohne Zwischenziele lokal berechnet.

| Fall | Gesamt | Fahrzeit laut BRouter | Auf der Trasse | Ergebnis |
| --- | ---: | ---: | ---: | --- |
| A · Anfahrt von außerhalb | 7.634 m | 24 min 06 s | ca. 6.546 m | Einstieg am westlichen Kontrollpunkt, durchgehend bis zur östlichen Ausfahrt |
| B · Start auf der Trasse | 6.048 m | 20 min 26 s | ca. 5.600 m | Gleiche Ausfahrt wie A |
| C · Ziel südlich der Trasse | 2.971 m | 7 min 08 s | ca. 1.876 m | Früher Ausstieg bei Mirke |
| D · Fußweg mit Fahrradverbot | 144 m | 32 s | – | Umfahrung über Wohnstraßen |

Bei A bis C erkannte der Test keine ungeplanten Aus- oder Wiedereinstiege. Die OSM-Relation ist als lokale Radroute und Radschnellweg erfasst. BRouter meldet auf langen Abschnitten asphaltierte Wege mit ausgewiesener Fuß- und Radnutzung und Zugehörigkeit zu Radnetzen. Eine pauschale Bevorzugung aller Wege mit dem Merkmal „path“ wäre hier unnötig.

**Entscheidung** – Trekking als Ausgangspunkt für die Android-Integration behalten. Der Test zeigt, dass die statische Planung im Ersatzfall funktioniert. Eine GPS-Fahrt, die persönliche Strecke und das Verhalten von Organic Maps wurden nicht geprüft. Für die spätere Neuberechnung bleiben die Tests E und F aus der Spezifikation offen.

## SHA-256 der verwendeten Dateien

- BRouter 1.7.11 ZIP · `d90c0849020d93bec4e0c194f5904b65b768db7a1af72cac3390d9cde7b2693e`
- trekking.brf · `468a5c4d3b93c15e99353566072c18a4af837d8677fd8d92a77c58065fc54b35`
- E5_N50.rd5 vom 24.12.2026, 01:03 UTC · `3fa442a2dfbb24ff9a3f3e4f48880499dfb84137b55068df10c5f9fb864d06ae`

## Vergleich mit Biker 0.8

Alle 16 Kombinationen aus den vier Profilen und A bis D bestehen die Geometrieprüfung mit demselben Segment. A nutzt 6.546 m der Trasse, B 5.600 m und C 1.876 m. Bei B führen Alltag und Schnell über 6.048 m mit 173 m Pflaster. Entspannt und Sportlich kommen auf 6.131 m mit 15 m Pflaster. Die Angaben zum Belag stammen aus der eingebetteten Engine.

Bei D verliefen 28 m des ursprünglichen 144-m-Vorschlags entgegen der erfassten Einbahnrichtung ohne ausgewiesene Fahrradfreigabe. Mit dem höheren Zuschlag für solche Abschnitte nehmen alle vier Profile die 399 m lange östliche Umfahrung in Fahrtrichtung. Der gesperrte Fußweg wird weiterhin gemieden.

## Verkehrsschätzung im Profil, 25.12.2026

Bis Version 2.2 ließen die Profile die Verkehrsschätzung ungenutzt. BRouter gibt ungenutzte Merkmale nicht aus, deshalb fehlte sie auch in der Kartenfarbe **Verkehr**. Summen über 96 Fahrten aus `benchmark.py` mit demselben Segment:

| Profil | Länge | Hauptstraße | Viel Verkehr | Autofrei |
| --- | ---: | ---: | ---: | ---: |
| Alltag | 684,9 → 693,6 km | 8,0 → 6,3 % | 7,0 → 4,2 % | 45,1 → 47,7 % |
| Schnell | unverändert | 25,3 % | 18,0 % | 30,4 % |
| Entspannt | 705,7 → 710,1 km | 2,4 → 2,7 % | 5,1 → 2,4 % | 51,3 → 53,6 % |
| Sportlich | 672,9 → 680,5 km | 6,1 → 5,6 % | 7,1 → 4,3 % | 39,6 → 42,3 % |

Je Profil außer Schnell wird eine von 96 Fahrten mehr als 20 % länger. Ein höheres Gewicht für Klasse 4 brachte Entspannt einen Umweg von 64 % ohne weniger Verkehr und wurde verworfen.

Sportlich rechnete bisher mit der 1,65-fachen Leistung und zeigte dadurch auf gleicher Strecke rund 25 % weniger Zeit. Jetzt gilt für alle Profile die Leistung des Rads.
