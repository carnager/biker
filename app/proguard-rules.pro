# The full protobuf runtime resolves vector tile accessors by their generated names.
-keepclassmembers class com.wdtinc.mapbox_vector_tile.VectorTile$* {
    public *** get*(...);
    public *** has*(...);
    public *** set*(...);
    public *** add*(...);
    public *** clear*(...);
    public *** newBuilder(...);
}

# OsmTrack reads its package version in the static initializer. Android returns
# null for Class.getPackage() when R8 moves the class to the default package.
-keepnames class btools.router.OsmTrack

# Islands.kt replaces this field by name.
-keepclassmembers class btools.router.RoutingEngine {
    btools.mapaccess.OsmNodePairSet islandNodePairs;
}
