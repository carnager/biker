package de.carnager.biker

import kotlin.math.roundToInt

internal val bikeCategories = listOf("Trinkwasser","Reparaturstation","Fahrradladen","Fahrradparkplatz")
internal val commonCategories=bikeCategories+listOf("Bushaltestelle","Café","Bäckerei","Supermarkt","Apotheke","Toilette")
internal val allCategories=commonCategories+(poiCategories.values.distinct()-commonCategories.toSet()).sorted()

internal fun Position.directionTo(point: Position): String {
    if (distance(point)<1) return "Hier"
    val directions=listOf("Nord","Nordost","Ost","Südost","Süd","Südwest","West","Nordwest")
    return directions[(bearingTo(point)/45).roundToInt()%8]
}
