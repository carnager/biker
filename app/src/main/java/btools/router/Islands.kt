package btools.router

import btools.mapaccess.OsmNodePairSet

// A point beside an isolated path matches that path first. BRouter 1.7.11 then
// excludes it and matches again, but gives up after five such paths. Parks and
// industrial sites have more. Reporting a low count keeps it searching.
private class PatientIslands(private val attempts:Int) : OsmNodePairSet(500) {
    override fun getFreezeCount() = if(super.getFreezeCount()<attempts) 0 else super.getFreezeCount()
}

// Fifty attempts connect nearly every point in the test area. More did not help.
fun RoutingEngine.searchPastIslands(attempts:Int=50) {
    // Private in the engine. proguard-rules.pro keeps the name.
    RoutingEngine::class.java.getDeclaredField("islandNodePairs").apply { isAccessible=true }
        .set(this,PatientIslands(attempts))
}
