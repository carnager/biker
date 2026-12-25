package de.carnager.biker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private data class Window(val origin:Position,val corners:List<Position>,val zoom:Double)

@Composable
internal fun PoiOverlay(map:MapLibreMap,index:Lazy<Addresses>,category:String?,controls:Boolean,
                        onChange:(String?)->Unit, onPoint:(Place)->Unit) {
    var picker by remember { mutableStateOf(false) }
    var window by remember(map) { mutableStateOf<Window?>(null) }
    var points by remember(category,map,index) { mutableStateOf(emptyList<Address>()) }
    var status by remember(category,map) { mutableStateOf("") }
    val tap by rememberUpdatedState(onPoint)
    val hitPixels=with(LocalDensity.current) { 20.dp.toPx() }
    if(category!=null) {
        fun render(values:List<Address>) {
            val features=values.map { value ->
                Feature.fromGeometry(Point.fromLngLat(value.position.lon,value.position.lat)).apply {
                    addStringProperty("title",value.label.removePrefix("${categoryTitle(category)} · "))
                }
            }
            map.style?.getSourceAs<GeoJsonSource>("places")?.setGeoJson(FeatureCollection.fromFeatures(features))
        }
        DisposableEffect(map,category,index) {
            val idle=MapLibreMap.OnCameraIdleListener {
                val camera=map.cameraPosition
                val center=camera.target ?: return@OnCameraIdleListener
                val region=map.projection.visibleRegion
                val corners=listOfNotNull(region.farLeft,region.farRight,region.nearLeft,region.nearRight)
                    .map { Position(it.longitude,it.latitude) }
                if(corners.isEmpty()) return@OnCameraIdleListener
                window=Window(Position(center.longitude,center.latitude),corners,camera.zoom)
            }
            val listener=MapLibreMap.OnMapClickListener { location ->
                val p=Position(location.longitude,location.latitude)
                val tolerance=map.projection.getMetersPerPixelAtLatitude(p.lat)*hitPixels
                val nearest=points.minByOrNull { it.position.distance(p) }
                if(nearest!=null && nearest.position.distance(p)<=tolerance) {
                    tap(nearest.asPlace())
                    true
                } else false
            }
            idle.onCameraIdle()
            map.addOnCameraIdleListener(idle)
            map.addOnMapClickListener(listener)
            onDispose {
                map.removeOnCameraIdleListener(idle)
                map.removeOnMapClickListener(listener)
                render(emptyList())
            }
        }
        LaunchedEffect(map,window,category,index) {
            val view=window ?: return@LaunchedEffect
            if(view.zoom<12) {
                status=str(R.string.zoom_closer)
                points=emptyList()
            } else {
                status=str(R.string.searching)
                delay(160)
                val box=view.corners
                val south=box.minOf { it.lat }
                val north=box.maxOf { it.lat }
                val west=box.minOf { it.lon }
                val east=box.maxOf { it.lon }
                val radius=box.maxOf(view.origin::distance)
                try {
                    val result=withContext(Dispatchers.IO) {
                        checkNotNull(index.value.maps).around(view.origin,radius,category=category,limit=120) {
                            it.lat in south..north && it.lon in west..east
                        }
                    }
                    points=result.others
                    status=when {
                        result.incomplete -> str(R.string.incomplete)
                        points.isEmpty() -> str(R.string.no_hits)
                        points.size>=120 -> str(R.string.many_hits)
                        else -> points.size.toString()
                    }
                } catch(e:CancellationException) { throw e }
                catch(_:Exception) { points=emptyList(); status=str(R.string.load_error) }
            }
            render(points)
        }
    }
    if(controls) {
        Surface(Modifier.padding(start=12.dp,top=68.dp),shape=CircleShape,
            color=if(category==null) bikerColors.surface else forest,
            contentColor=if(category==null) accent else Color.White,shadowElevation=4.dp) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={picker=true},contentPadding=PaddingValues(horizontal=12.dp),
                    colors=ButtonDefaults.textButtonColors(contentColor=LocalContentColor.current)) {
                    Glyph(if(category==null) Symbol.Pin else symbolFor(category),18.dp)
                    Spacer(Modifier.width(7.dp))
                    Column {
                        Text(category?.let(::categoryTitle) ?: "POIs",maxLines=1,fontSize=14.sp)
                        if(category!=null && status.isNotEmpty()) Text(status,fontSize=11.sp,lineHeight=13.sp)
                    }
                }
                if(category!=null) IconButton(onClick={onChange(null)},
                    modifier=Modifier.semantics { contentDescription=str(R.string.hide_pois) }) { Glyph(Symbol.Close,18.dp) }
            }
        }
        if(picker) CategoryPicker(category,{picker=false}) { picker=false;onChange(it) }
    }
}
