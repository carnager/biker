package de.carnager.biker

import java.io.File

// Compatibility with the optional expansion downloaded by older installations.
// No region is included or fetched by default.
class LegacyMap(root:File) {
    val folder=File(root,"wuppertal-220dd7eb")
    val geometry=File(folder,"wuppertal.json")
    val addresses=File(folder,"addresses.tsv")
    fun installed()=geometry.length()>0 && addresses.length()>0
    companion object {
        val bounds=listOf(7.01,51.215,7.29,51.303)
        fun contains(p:Position)=p.lon in bounds[0]..bounds[2] && p.lat in bounds[1]..bounds[3]
    }
}
