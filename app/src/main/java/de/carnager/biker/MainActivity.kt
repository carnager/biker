package de.carnager.biker

import android.os.Bundle
import androidx.core.content.edit
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import org.maplibre.android.camera.CameraPosition
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

private val green get() = bikerColors.primary
private val ink = Color(0xff132f2a)
private fun Position.point() = Point.fromLngLat(lon, lat)
private fun Position.latLng() = LatLng(lat, lon)

// Overview layers end at zoom 11. Keep them visible until the detail map exists.
private fun Position.availableZoom(requested:Double) =
    if(covered) requested else minOf(requested,10.6)

class MainActivity : ComponentActivity() {
    private val legacy by lazy { LegacyMap(noBackupFilesDir) }
    private val tiles by lazy { TileStore(noBackupFilesDir) }
    private var towns by mutableStateOf<Towns?>(null)
    private var addresses by mutableStateOf(addressIndex())
    private fun addressIndex() = lazy {
        val index = towns
        Addresses(if(legacy.installed()) legacy.addresses.inputStream() else null,
            maps=MapIndexes(tiles.files,index,Coverage.current.tiles))
    }
    private lateinit var view: MapView
    private var visibleMap by mutableStateOf(false)
    private val simulator by viewModels<SimulationState>()
    private var touches by mutableIntStateOf(0)
    override fun dispatchTouchEvent(event:android.view.MotionEvent):Boolean {
        if (event.actionMasked==android.view.MotionEvent.ACTION_DOWN) touches++
        return super.dispatchTouchEvent(event)
    }
    private var readyMap by mutableStateOf<MapLibreMap?>(null)
    private var select: (Position) -> Unit = {}
    private var incoming by mutableStateOf<Incoming?>(null)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.incoming()?.let { incoming=it }
    }

    private val viewport by lazy { getSharedPreferences("viewport",MODE_PRIVATE) }
    private var nightMap = false
    private var styleRevision = 0
    private var loadedStyle by mutableIntStateOf(0)
    private fun reload(map: MapLibreMap) {
        readyMap = null
        Coverage.current = tiles.read()
        addresses = addressIndex()
        var style = mapLanguage(assets.open("map.json").bufferedReader().use { it.readText() })
            // MapLibre otherwise reuses empty tiles from before the download.
            .replace("\"world\"", "\"world-${++styleRevision}\"")
            .replace("TILE_DIR", tiles.files.absolutePath)
        if (nightMap) style = nightStyle(style)
        map.setStyle(Style.Builder().fromJson(style)) { loaded ->
            loaded.addImage("forward",directionIcon(nightMap))
            val regions = Coverage.current.tiles.map { it.bounds() }.toMutableList()
            if(Coverage.current.legacy) {
                regions.add(LegacyMap.bounds)
                loaded.getSourceAs<GeoJsonSource>("osm")?.setUri("file://${legacy.geometry.absolutePath}")
            }
            val outlines = regions.map { (west,south,east,north) ->
                val ring = listOf(Point.fromLngLat(west,south), Point.fromLngLat(east,south),
                    Point.fromLngLat(east,north), Point.fromLngLat(west,north), Point.fromLngLat(west,south))
                Feature.fromGeometry(org.maplibre.geojson.Polygon.fromLngLats(listOf(ring)))
            }
            if(Coverage.current.legacy) loaded.getSourceAs<GeoJsonSource>("cover")?.setGeoJson(outlines.last())
            loaded.getSourceAs<GeoJsonSource>("installed")?.setGeoJson(FeatureCollection.fromFeatures(outlines))
            readyMap = map
            loadedStyle++
        }
    }

    override fun attachBaseContext(base:android.content.Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Lang.use(this)
        Power.adaptiveDisplay.value=getSharedPreferences("navigation",MODE_PRIVATE).getBoolean("adaptiveDisplay",false)
        Power.keepOn.value=getSharedPreferences("navigation",MODE_PRIVATE).getBoolean("keepOn",true)
        if(savedInstanceState==null) incoming=intent.incoming()
        Power.saver.value=getSharedPreferences("navigation",MODE_PRIVATE).getBoolean("power",false)
        Coverage.current = tiles.read()
        enableEdgeToEdge()
        MapLibre.getInstance(this)
        view = MapView(this, org.maplibre.android.maps.MapLibreMapOptions.createFromAttributes(this).textureMode(true))
        view.onCreate(savedInstanceState)
        view.getMapAsync { map ->
            map.uiSettings.apply {
                isCompassEnabled=false
                isLogoEnabled = false
                isAttributionEnabled = false
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
            }
            map.setMinZoomPreference(3.0)
            map.setMaxZoomPreference(18.0)
            val lat=viewport.getFloat("lat",49f).toDouble()
            val lon=viewport.getFloat("lon",10f).toDouble()
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat,lon),Position(lon,lat).availableZoom(viewport.getFloat("zoom",4f).toDouble())))
            map.addOnMapLongClickListener {
                select(Position(it.longitude, it.latitude))
                true
            }
            view.addOnGlyphsErrorListener { f,a,b -> Log.e("Biker", "Error ${f.toList()} $a $b") }
            reload(map)
        }
        setContent { BikerStyle { Planner() } }
    }

    @Suppress("DEPRECATION")
    private fun dataDirectory(): File {
        val version = packageManager.getPackageInfo(packageName, 0).lastUpdateTime
        val directory = File(noBackupFilesDir, "routing")
        val stamp = File(directory, "version")
        val names = listOf("lookups.dat", "everyday.brf", "direct.brf", "relaxed.brf", "sport.brf")
        if (stamp.exists() && stamp.readText() == version.toString() &&
            names.all { File(directory, it).length() > 0 }) return directory
        directory.mkdirs()
        for (name in names) {
            val tmp = File(directory, "$name.part")
            assets.open(name).use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (!tmp.renameTo(File(directory, name))) throw IOException(name)
        }
        stamp.writeText(version.toString())
        return directory
    }

    @Composable
    private fun Planner() {
        LaunchedEffect(Unit) {
            towns = withContext(Dispatchers.IO) { Towns(assets.open("cities.tsv")) }
            addresses = addressIndex()
        }
        var start by rememberSaveable { mutableStateOf<Position?>(null) }
        var end by rememberSaveable { mutableStateOf<Position?>(null) }
        var startLabel by rememberSaveable { mutableStateOf<String?>(null) }
        var endLabel by rememberSaveable { mutableStateOf<String?>(null) }
        var search by rememberSaveable { mutableStateOf<Field?>(null) }
        val places = remember { Places(this) }
        val library = remember { Library(this) }
        var showLibrary by rememberSaveable { mutableStateOf(false) }
        var showRegions by rememberSaveable { mutableStateOf(false) }
        var welcome by rememberSaveable { mutableStateOf(!viewport.contains("opened") && RideService.active.value==null &&
            Coverage.current.tiles.isEmpty() && !Coverage.current.legacy && incoming==null) }
        var searchText by remember { mutableStateOf("") }
        var showSettings by rememberSaveable { mutableStateOf(false) }
        var loopPlan by rememberSaveable { mutableStateOf(LoopPlan()) }
        var showLoop by rememberSaveable { mutableStateOf(false) }
        var loopError by remember { mutableStateOf<String?>(null) }
        var looping by remember { mutableStateOf<Job?>(null) }
        val scope=rememberCoroutineScope()
        val downloadState by Downloads.state.collectAsState()
        val downloadRevision by Downloads.revision.collectAsState()
        val downloadResult by Downloads.result.collectAsState()
        var favorites by remember { mutableStateOf(places.load()) }
        var editing by rememberSaveable { mutableStateOf<Place?>(null) }
        var profile by rememberSaveable { mutableStateOf(library.defaultProfile) }
        val preferences = library.preferences
        LaunchedEffect(preferences.bike) { Pace.load(this@MainActivity,preferences.bike) }
        var showProfile by rememberSaveable { mutableStateOf(false) }
        var mark by rememberSaveable { mutableStateOf<Mark?>(null) }
        androidx.activity.compose.BackHandler(enabled = mark != null) { mark=null }
        var stops by rememberSaveable { mutableStateOf<List<Place>>(arrayListOf()) }
        var editStops by rememberSaveable { mutableStateOf(false) }
        var pickStop by rememberSaveable { mutableStateOf(false) }
        androidx.activity.compose.BackHandler(enabled=pickStop) { pickStop=false }
        var options by remember(start,end,preferences,stops) { mutableStateOf<Map<Profile,Route>>(emptyMap()) }
        var comparing by remember { mutableStateOf(false) }
        // Other ways per profile, calculated last.
        var variants by remember(start,end,preferences,stops) { mutableStateOf<Map<Profile,List<Route>>>(emptyMap()) }
        var variant by remember(start,end,preferences,stops,profile) { mutableStateOf<Route?>(null) }
        val route = variant ?: options[profile]
        var previousChoice by remember(start,end,preferences,stops) { mutableStateOf<Profile?>(null) }
        val other = remember(options,profile,comparing,previousChoice,variants,variant) {
            if (comparing || route==null) null
            else if (variant!=null) Pick(profile)
            else (previousChoice?.takeIf { options[it]?.differsFrom(route)==true } ?: options.bestAlternative(profile))?.let { Pick(it) }
                ?: variants[profile]?.firstOrNull()?.let { Pick(profile,it) }
        }
        val alternative = other?.let { it.variant ?: options[it.profile] }
        var colorBy by remember { mutableStateOf(RouteColors.TRAFFIC) }
        val strands = remember(route,colorBy) { route?.strands(colorBy).orEmpty() }
        val learning=remember { Learning(this) }
        var editor by remember(route) { mutableStateOf<Editor?>(null) }
        var review by remember { mutableStateOf<Review?>(null) }
        androidx.activity.compose.BackHandler(enabled=editor!=null || review!=null) { editor=null;review=null }
        if (showProfile) RoutingPanel(profile,preferences,options,comparing,{ showProfile=false },
            learning,{ showProfile=false;review=it }) { choice,prefs,mode ->
            showProfile = false
            previousChoice=null
            profile = choice
            library.configure(choice,prefs)
            mark = mode
        }
        var error by remember { mutableStateOf<String?>(null) }
        var offer by remember { mutableStateOf<Area?>(null) }
        var resume by remember { mutableStateOf<(() -> Unit)?>(null) }
        var downloading by remember { mutableStateOf(false) }
        var dismissed by rememberSaveable { mutableStateOf<String?>(null) }
        var autoOrigin by rememberSaveable(end) { mutableStateOf(true) }
        var located by remember { mutableStateOf<Position?>(null) }
        LaunchedEffect(located) { if(located!=null) { kotlinx.coroutines.delay(60_000);located=null } }
        var center by remember { mutableStateOf<Position?>(null) }
        var busy by remember { mutableStateOf(false) }
        val map = readyMap.takeIf { visibleMap }
        val liveRide by RideService.active.collectAsState()
        val sim=simulator.session.takeIf { liveRide==null }
        val ride by rememberUpdatedState(liveRide ?: sim?.ride)
        var interrupted by remember { mutableStateOf<Ride?>(null) }
        var resumeError by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            if(RideService.active.value==null && sim==null) {
                val stored=Recovery.load(noBackupFilesDir)
                if(RideService.active.value==null && simulator.session==null) interrupted=stored
            }
        }
        var following by remember { mutableStateOf(true) }
        var overview by remember { mutableStateOf(false) }
        var computer by rememberSaveable(ride!=null) { mutableStateOf(false) }
        fun toggleComputer() { computer=!computer }
        var pin by remember { mutableStateOf<Place?>(null) }
        var overlay by rememberSaveable { mutableStateOf<String?>(null) }
        fun showCategory(type:String?) {
            overlay=type
            pin=null
            val target=map?.cameraPosition?.target ?: return
            if(type!=null && map.cameraPosition.zoom<12 && Position(target.longitude,target.latitude).covered)
                map.easeCamera(CameraUpdateFactory.newLatLngZoom(target,14.0))
        }
        fun showPlace(place:Place) {
            following=false
            pin=place
            map?.easeCamera(CameraUpdateFactory.newLatLngZoom(place.position.latLng(),16.0))
        }
        var hub by rememberSaveable { mutableStateOf(false) }
        var hubPage by rememberSaveable { mutableIntStateOf(0) }
        var blocked by remember { mutableStateOf(false) }
        LaunchedEffect(blocked) { if(blocked) { kotlinx.coroutines.delay(15_000);blocked=false } }
        var preview by remember { mutableStateOf<Tour?>(null) }
        val recording by Recorder.active.collectAsState()
        val saving by Power.saver.collectAsState()
        androidx.activity.compose.BackHandler(enabled=preview!=null && ride==null) { preview=null }
        var rideMenu by remember { mutableStateOf(false) }
        var ridePoint by remember { mutableStateOf<Position?>(null) }
        val adaptive by Power.adaptiveDisplay.collectAsState()
        LaunchedEffect(touches,following,overview,ride!=null,ride?.paused,hub,rideMenu,ridePoint,search,visibleMap) {
            if(following || overview || ride==null || ride?.paused==true || hub || rideMenu ||
                ridePoint!=null || search!=null || !visibleMap) return@LaunchedEffect
            val seconds=getSharedPreferences("navigation",0).getInt("recenter",15)
            if(seconds>0) {
                kotlinx.coroutines.delay(seconds*1000L)
                following=true
            }
        }
        val keepOn by Power.keepOn.collectAsState()
        val awake=visibleMap && liveRide!=null && liveRide?.paused==false && liveRide?.guidance?.arrived==false
        AdaptiveDisplay(window,awake && keepOn,awake && adaptive,
            following && !hub && !rideMenu && search==null && ridePoint==null && offer==null &&
                liveRide?.let(Power::canDim)==true,touches)
        fun finishSimulation() {
            simulator.session=null
            following=true
        }
        fun startSimulation(trip:Ride) {
            following=true
            pin=null
            offer=null
            resume=null
            overview=false
            simulator.session=Simulation(trip)
        }
        if(sim!=null) {
            androidx.activity.compose.BackHandler(enabled=!sim.menu) { finishSimulation() }
            RunSimulation(sim,visibleMap) { state ->
                val fix=checkNotNull(state.fix)
                Router.plan(File(noBackupFilesDir,"routing"),fix.position,state.destination,
                    state.profile,state.preferences,state.remainingStops(),course=fix.bearing)
            }
        }
        val display = remember { getSharedPreferences("navigation",MODE_PRIVATE) }
        var north by remember { mutableStateOf(display.getBoolean("north",false)) }
        var lighting by remember { mutableStateOf(Lighting.valueOf(display.getString("light","AUTO")!!)) }
        var automatic by remember { mutableStateOf(false) }
        val system = androidx.compose.foundation.isSystemInDarkTheme()
        val night = lighting==Lighting.NIGHT || lighting==Lighting.AUTO && (if(ride!=null) automatic else system)
        SideEffect { darkUi=night }
        LaunchedEffect(ride!=null,lighting) {
            while (ride!=null && lighting==Lighting.AUTO) {
                val point = ride?.fix?.position ?: ride?.route?.points?.firstOrNull() ?: break
                automatic = isNight(point,java.time.Instant.now())
                kotlinx.coroutines.delay(60_000)
            }
        }
        LaunchedEffect(map,night) {
            if (map!=null && nightMap!=night) {
                nightMap=night
                reload(map)
            }
        }
        fun toggleNorth() {
            north=!north
            following=true
            display.edit { putBoolean("north",north) }
        }
        fun rideChange(action: String, place: Place?=null) {
            if (RideService.active.value==null) return
            startService(Intent(this,RideService::class.java).setAction(action).apply {
                place?.let {
                    putExtra("lon",it.position.lon)
                    putExtra("lat",it.position.lat)
                    putExtra("name",it.name)
                }
            })
            following=true
        }
        fun addStop(place: Place) {
            if (ride!=null) rideChange(RideService.ADD,place)
            else if (place.position==start || place.position==end || stops.any { it.position==place.position })
                error=str(R.string.already_in_route)
            else stops=ArrayList(stops+place)
        }
        fun requireMap(point: Position, use: () -> Unit) {
            val area = Coverage.current.missing(point)
            if (area == null) {
                if (!downloading) { offer = null; resume = null }
                use()
            } else if (Downloads.state.value!=null) {
                android.widget.Toast.makeText(this,str(R.string.maps_loading),android.widget.Toast.LENGTH_LONG).show()
            } else if (!downloading) {
                showLibrary = false
                resume = use
                offer = area
                map?.easeCamera(CameraUpdateFactory.newLatLngZoom(point.latLng(),point.availableZoom(12.5)))
            }
        }
        DisposableEffect(map) {
            val idle = MapLibreMap.OnCameraIdleListener {
                map?.cameraPosition?.target?.let {
                    val point = Position(it.longitude, it.latitude)
                    if(ride==null && preview==null) viewport.edit {
                        putFloat("lon",point.lon.toFloat())
                        putFloat("lat",point.lat.toFloat())
                        putFloat("zoom",map.cameraPosition.zoom.toFloat())
                    }
                    center = point.takeIf { map.cameraPosition.zoom >= 10.5 }
                    if (!downloading && ride == null && offer?.id != center?.let { Coverage.current.missing(it)?.id }) {
                        offer = null
                        resume = null
                    }
                }
            }
            map?.addOnCameraIdleListener(idle)
            onDispose { map?.removeOnCameraIdleListener(idle) }
        }
        val missing = center?.takeIf { ride==null && review==null && downloadState==null && !welcome }?.let { Coverage.current.missing(it) }
        LaunchedEffect(missing, downloading, ride != null, following) {
            if (downloading || resume != null) return@LaunchedEffect
            if (missing == null) {
                offer = null
                dismissed = null
            } else if (missing.id != dismissed) {
                kotlinx.coroutines.delay(if (ride == null || !following) 450 else 2000)
                if (resume == null) offer = missing
            } else offer = null
        }
        if (editStops && ride==null) StopEditor(stops,{ stops=ArrayList(it) },
            { editStops=false; search=Field.STOP },{ editStops=false; pickStop=true },{ editStops=false })
        liveRide?.let { active ->
            if (rideMenu) RideMenu(active,
                add={ rideMenu=false; search=Field.STOP },
                nearby={ rideMenu=false; hubPage=1; hub=true },
                skip={ rideMenu=false; rideChange(RideService.SKIP) },
                undo={ rideMenu=false; blocked=false; rideChange(RideService.UNDO) },
                tours={ rideMenu=false; hubPage=0; hub=true },
                settings={ rideMenu=false; showSettings=true },
                voice={ rideMenu=false; openVoiceSettings() },
                stop={ rideMenu=false;startService(Intent(this,RideService::class.java).setAction(RideService.STOP)) },
                close={ rideMenu=false })
            ridePoint?.let { point ->
                Sheet(str(R.string.what_is_here),{ridePoint=null}) {
                    Entry(str(R.string.stop_here),str(R.string.stop_here_hint),Symbol.Pin,Modifier.heightIn(min=76.dp),inset=0.dp,click={
                        ridePoint=null
                        requireMap(point) { rideChange(RideService.ADD,Place(point,MAP_POINT)) }
                    })
                    Entry(str(R.string.avoid_spot),str(R.string.avoid_spot_hint),Symbol.Barricade,Modifier.heightIn(min=76.dp),inset=0.dp,click={
                        ridePoint=null
                        blocked=true
                        rideChange(RideService.AVOID,Place(point,DETOUR))
                    })
                }
            }
        }
        LaunchedEffect(ride!=null) {
            if (ride==null) { ridePoint=null; rideMenu=false }
        }
        fun command(action: String) {
            startService(Intent(this, RideService::class.java).setAction(action))
        }
        fun launchRide() {
            val saved=interrupted
            fun problem(message:String) {
                if(saved==null) error=message else resumeError=message
            }
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                problem(str(R.string.need_precise))
                return
            }
            if (!getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                problem(str(R.string.need_gps))
                return
            }
            val trip = saved?.route ?: preview?.track() ?: route ?: return
            pin=null
            offer=null
            resume=null
            following = true
            error = null
            overview=false
            val launching=saved ?: Ride(trip, if(trip.trackOnly) trip.points.last() else end ?: return,
                profile,preferences,destinationName=if(trip.trackOnly) preview?.title else endLabel)
            RideService.active.value=launching.copy(sessionId=launching.sessionId.ifEmpty { java.util.UUID.randomUUID().toString() })
            try {
                startForegroundService(Intent(this, RideService::class.java))
                interrupted=null
                resumeError=null
            } catch (e: RuntimeException) {
                RideService.active.value = null
                problem(str(R.string.nav_failed))
            }
        }
        val permission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()) { launchRide() }
        fun requestRide() {
            val permissions = mutableListOf(Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            permission.launch(permissions.toTypedArray())
        }
        interrupted?.takeIf { ride==null }?.let { saved ->
            Prompt(str(R.string.resume_title),{},
                confirm={Button(onClick={requestRide()}) { Text(str(R.string.continue_ride)) }},
                cancel={TextButton(onClick={
                    Recovery.clear(noBackupFilesDir)
                    interrupted=null
                    resumeError=null
                }) { Text(str(R.string.discard)) }}) {
                Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    val name=saved.destinationName?.takeUnless { it==MAP_POINT || it==MY_LOCATION }
                    Text(name?.let(::shownName) ?: saved.destination.coordinates(),fontWeight=FontWeight.Bold,maxLines=2)
                    val kind=if(saved.route.trackOnly) str(R.string.gpx_track) else saved.profile.title
                    Text(str(R.string.still_to_go,kind,tourDistance(saved.route.meters*(1-saved.fraction))))
                    saved.remainingStops().firstOrNull()?.let { Text(str(R.string.next_stop,it.title)) }
                    Text(str(R.string.resume_hint),color=bikerColors.onSurfaceVariant)
                    resumeError?.let { Text(it,color=bikerColors.error) }
                }
            }
        }
        DisposableEffect(map) {
            val listener = MapLibreMap.OnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    following=false
                    overview=false
                }
            }
            map?.addOnCameraMoveStartedListener(listener)
            onDispose { map?.removeOnCameraMoveStartedListener(listener) }
        }
        fun change(a: Position?, b: Position?, from: String? = null, to: String? = null,
                   via: List<Place> = if (a==null && b==null) emptyList() else stops) {
            if (stops != via) stops=ArrayList(via)

            startLabel = if (a == null) null else from ?: MAP_POINT
            endLabel = if (b == null) null else to ?: MAP_POINT
            pin=null
            if (start == a && end == b && options.isNotEmpty()) {
                error = null
                return
            }
            error = null
            start = a
            end = b
        }
        fun destination(place: Place) {
            requireMap(place.position) {
                change(start, place.position, startLabel, place.name)
                if (start != place.position) library.rememberDestination(place)
            }
        }
        fun usePoint(place: Place, stop: Boolean) {
            hub=false
            pin=null
            preview=null
            requireMap(place.position) {
                if(stop && (end!=null || ride!=null)) addStop(place) else destination(place)
            }
        }
        // Without a map or a fix there is no place to search around yet.
        if(hub && (map!=null || ride?.fix!=null)) {
            val target = map?.cameraPosition?.target
            val origin = ride?.fix?.position ?: target?.let { Position(it.longitude,it.latitude) } ?: Position(10.0,49.0)
            TourHub(ride?.route ?: route,ride,origin,addresses,{ type,nearest ->
                hub=false
                pin=null
                overlay=type
                map?.easeCamera(CameraUpdateFactory.newLatLngZoom(nearest.latLng(),15.0))
            },{hub=false},
                preview={ tour -> hub=false; pin=null; preview=tour; error=null },
                canStop=end!=null || ride!=null,
                locate={ place -> hub=false;showPlace(place) }, start=hubPage,
                select=::usePoint)
        }
        fun findLoop(plan:LoopPlan) {
            val from=start ?: return
            loopPlan=plan
            loopError=null
            looping?.cancel()
            looping=scope.launch {
                try {
                    val found=withContext(Dispatchers.Default) {
                        Loops.find(dataDirectory(),from,plan.kilometers*1000,profile,preferences,plan.heading,plan.seed) { ensureActive() }
                    }
                    if(found==null) { loopError=str(R.string.loop_none); showLoop=true }
                    else { showLoop=false; change(from,from,startLabel,ROUND_TRIP,found.via) }
                } finally { looping=null }
            }
        }
        if(showLoop) LoopDialog(loopPlan,start?.let { shownName(startLabel ?: MAP_POINT) },looping!=null,loopError,
            locate={ p -> if(!p.covered) showLoop=false; requireMap(p) { change(p,null,MY_LOCATION,null); showLoop=true } },
            change={ loopPlan=it;loopError=null },
            dismiss={ looping?.cancel(); showLoop=false }) { findLoop(loopPlan.copy(seed=0)) }
        if(showSettings) SettingsScreen(library,lighting,{ mode ->
            lighting=mode
            display.edit { putString("light",mode.name) }
        },north,::toggleNorth,ride!=null,restored={ showSettings=false; recreate() }) { showSettings=false }
        LaunchedEffect(incoming,map!=null,towns!=null) {
            val item=incoming ?: return@LaunchedEffect
            if(map==null || towns==null) return@LaunchedEffect
            incoming=null
            showLibrary=false; showRegions=false; hub=false; showSettings=false; welcome=false
            when(item) {
                is Incoming.Point -> if(ride!=null) showPlace(item.place) else { preview=null; destination(item.place) }
                is Incoming.Search -> { searchText=item.text; search=if(ride!=null) Field.STOP else Field.END }
                // Reading takes longer than this effect, which restarts once the request is cleared.
                is Incoming.Track -> scope.launch {
                    val tour=withContext(Dispatchers.IO) { runCatching {
                        Gpx.read(checkNotNull(contentResolver.openInputStream(item.uri))).also { TourStore(noBackupFilesDir).save(it) }
                    }.onFailure { Log.w("Biker","GPX nicht lesbar",it) }.getOrNull() }
                    if(tour==null) android.widget.Toast.makeText(this@MainActivity,str(R.string.gpx_unreadable),android.widget.Toast.LENGTH_LONG).show()
                    else if(ride!=null) android.widget.Toast.makeText(this@MainActivity,str(R.string.gpx_in_tours),android.widget.Toast.LENGTH_LONG).show()
                    else { pin=null; error=null; preview=tour }
                }
            }
        }
        fun shortcut(slot: Shortcut) {
            val place = library.shortcuts[slot]
            if (place == null) search = if(slot==Shortcut.HOME) Field.HOME else Field.WORK
            else if (place.position == start && end != null) {
                change(end, start, endLabel, startLabel, stops.reversed())
                library.rememberDestination(place)
            } else destination(place)
        }
        var catalogDirty by remember { mutableStateOf(false) }
        var pendingMap by remember { mutableStateOf<Position?>(null) }
        LaunchedEffect(map,pendingMap) {
            val point=pendingMap ?: return@LaunchedEffect
            if(map!=null) {
                pendingMap=null
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(point.latLng(),point.availableZoom(12.5)))
                center=point
                dismissed=null
                offer=if(Downloads.state.value==null) Coverage.current.missing(point) else null
            }
        }
        // Show new areas as soon as they are ready, wherever the download was started.
        LaunchedEffect(downloadRevision) { if(downloadRevision>0) map?.let { reload(it) } }
        LaunchedEffect(downloadResult) {
            val outcome=downloadResult ?: return@LaunchedEffect
            if(outcome.failed.isNotEmpty()) android.widget.Toast.makeText(this@MainActivity,
                count(R.plurals.areas_missing,outcome.failed.size),android.widget.Toast.LENGTH_LONG).show()
            val zoom=readyMap?.cameraPosition?.zoom ?: viewport.getFloat("zoom",4f).toDouble()
            if(ride==null && start==null && end==null && zoom<9.0) outcome.loaded.firstOrNull()?.let { pendingMap=it.position }
        }
        if(welcome && map!=null) Welcome(towns,load={ place ->
            viewport.edit { putBoolean("opened",true) }
            welcome=false
            pendingMap=place.position
            Downloads.start(this,Coverage.current.catalogPlan(place.surroundings()).map { it.first })
        },browse={ showRegions=true }) {
            viewport.edit { putBoolean("opened",true) }
            welcome=false
        }
        fun closeCatalog() {
            if(Downloads.state.value!=null || Coverage.current.tiles.isNotEmpty()) welcome=false
            viewport.edit { putBoolean("opened",true) }
            showRegions=false
            if(catalogDirty) {
                catalogDirty=false
                offer=null
                resume=null
                map?.let { reload(it) }
                if(start?.covered==false || end?.covered==false || stops.any { !it.position.covered }) change(null,null)
            }
        }
        fun updateCatalog() {
            Coverage.current=tiles.read()
            catalogDirty=true
        }
        if (showLibrary) LibraryScreen(library, favorites, towns, dismiss = { showLibrary = false },
            select = { showLibrary = false; destination(it) },
            edit = { editing = it },
            configure = { search = if(it==Shortcut.HOME) Field.HOME else Field.WORK },
            restore = { journey ->
                showLibrary = false
                val path = listOf(journey.start)+journey.stops+journey.end
                fun restore(index: Int) {
                    if (index<path.size) requireMap(path[index].position) { restore(index+1) }
                    else {
                        profile = journey.profile
                        change(journey.start.position,journey.end.position,journey.start.name,journey.end.name,journey.stops)
                        library.rememberDestination(journey.end)
                    }
                }
                restore(0)
            },
            add = { search = Field.BOOKMARK })
        editing?.let { place ->
            EditPlace(place, favorites.any { it.position == place.position }, { editing = null }) { name ->
                places.save(place.position, name)
                favorites = places.load()
                if (start == place.position) startLabel = name ?: MAP_POINT
                if (end == place.position) endLabel = name ?: MAP_POINT
                editing = null
            }
        }
        search?.let { field ->
            val slot = field.slot
            val candidates = if (slot != null) listOfNotNull(
                start?.let { Place(it, startLabel ?: str(R.string.start)) },
                end?.let { Place(it, endLabel ?: str(R.string.destination)) }) + favorites else favorites
            AddressSearch(field, searchText, addresses, towns, candidates.distinctBy { it.position }, library,
                near=map?.cameraPosition?.target?.let { Position(it.longitude,it.latitude) },
                preview = if(field==Field.END && ride==null) { place -> search=null; showPlace(place) } else null,
                extend = { showRegions=true },
                dismiss = { search = null; searchText="" }) { address ->
                search = null
                searchText=""
                requireMap(address.position) {
                    when {
                    slot != null -> {
                        library.assign(slot, address)
                        if (!showLibrary) destination(address)
                    }
                    field == Field.STOP -> addStop(address)
                    field == Field.BOOKMARK -> editing = address
                    field == Field.START -> change(address.position, end, address.name, endLabel)
                    else -> destination(address)
                    }
                }
            }
        }
        if(showRegions) MapCatalog(towns,::closeCatalog,
            searchOrigin=if(search!=null) map?.cameraPosition?.target?.let { Position(it.longitude,it.latitude) } else null,
            open={ point -> closeCatalog(); if(search==null) pendingMap=point },
            remove={ tile ->
                if(tile!=null) tiles.remove(tile) else legacy.folder.deleteRecursively()
                updateCatalog()
            })
        SideEffect {
            select = { point ->
                if (editor!=null || review!=null || simulator.session!=null || preview!=null || ride?.route?.trackOnly==true) Unit
                else if (ride!=null) {
                    if (ride?.fix!=null && ride?.updating==false && ride?.guidance?.arrived==false) ridePoint=point
                    else android.widget.Toast.makeText(this,str(R.string.wait_for_route),android.widget.Toast.LENGTH_SHORT).show()
                } else if (pickStop) {
                    pickStop=false
                    requireMap(point) { addStop(Place(point,MAP_POINT)) }
                } else requireMap(point) {
                    when (mark) {
                        Mark.PREFER -> library.configure(profile,preferences.copy(preferred=(preferences.preferred + point).distinct()))
                        Mark.AVOID -> library.configure(profile,preferences.copy(avoided=(preferences.avoided + point).distinct()))
                        null -> if (start == null) change(point, end, null, endLabel)
                            else destination(Place(point, MAP_POINT))
                    }
                    mark = null
                }
            }
        }
        var retry by remember { mutableIntStateOf(0) }
        var batchOpen by remember(start,end,profile) { mutableStateOf(false) }
        var trackGaps by remember(preview,addresses) { mutableStateOf<List<Area>>(emptyList()) }
        LaunchedEffect(preview,addresses) {
            val tour=preview ?: return@LaunchedEffect
            if (tour.segments.size==1 && tour.distance<5_000_000)
                trackGaps=withContext(Dispatchers.Default) { Coverage.current.routeMaps(tour.points,false) }
        }
        val gaps = if (preview!=null) trackGaps else remember(route,start,end,stops,addresses,busy,error) {
            when {
                route != null -> Coverage.current.routeMaps(route.points,false).let { own ->
                    own+Coverage.current.hiddenGaps(listOf(start!!)+stops.map { it.position }+end!!,route.meters)
                        .filter { gap -> own.none { it.square==gap.square } }
                }
                !busy && error != null && start != null && end != null ->
                    Coverage.current.routeMaps(listOf(start!!)+stops.map { it.position }+end!!,true)
                else -> emptyList()
            }
        }
        // A square without data may hide a shorter way, which only a new calculation finds.
        val hidden = remember(gaps,route) { route!=null && gaps.any { gap -> gap.needsRoads && route.points.none { Square.at(it)==gap.square } } }
        if (batchOpen && gaps.isNotEmpty()) {
            fun finishBatch() {
                batchOpen = false
                downloading = false
                readyMap?.let { reload(it) }
                if(hidden) { options=emptyMap(); variants=emptyMap(); variant=null }
                if (route == null || hidden) retry++
            }
            RouteDownload(gaps, route == null && preview==null, towns, { finishBatch() }) { areas, progress ->
                downloading = true
                try {
                    tiles.install(areas, progress)
                    finishBatch()
                } finally { downloading = false }
            }
        }
        LaunchedEffect(start, end, retry, preferences, stops, profile, ride!=null, visibleMap, preview!=null) {
            val a=start
            val b=end
            val chosen=profile
            val via=stops
            busy=false
            comparing=false
            if (a==null || b==null || ride!=null || !visibleMap || preview!=null) return@LaunchedEffect
            error=null
            if (a==b && via.isEmpty()) {
                error=str(R.string.same_place)
                return@LaunchedEffect
            }
            busy=chosen !in options
            comparing=options.size<Profile.entries.size
            for (choice in planOrder(chosen)) {
                if (choice in options) continue
                val everyday=options[Profile.EVERYDAY]
                try {
                    val result=withContext(Dispatchers.IO) {
                        synchronized(Router) {
                            ensureActive()
                            Router.preview(dataDirectory(),a,b,choice,preferences,via,everyday)
                        }
                    }
                    options=options+(choice to result)
                    if(choice==chosen) {
                        busy=false
                        // Give the selected route a frame before starting comparisons.
                        kotlinx.coroutines.delay(100)
                    }
                } catch (e:kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e:Exception) {
                    Log.e("Biker","Planung fehlgeschlagen: $choice",e)
                    if(choice==chosen) {
                        error=if(e is IOException) str(R.string.check_storage)
                            else str(R.string.no_route)
                        break
                    }
                }
            }
            busy=false
            comparing=false
            val base=options[chosen]
            if(base==null || via.isNotEmpty() || a==b || chosen in variants) return@LaunchedEffect
            val found=mutableListOf<Route>()
            for(index in 1..2) withContext(Dispatchers.IO) {
                synchronized(Router) {
                    ensureActive()
                    Router.variant(dataDirectory(),a,b,chosen,preferences,index,base,options.values+found)
                }
            }?.let { found+=it }
            variants=variants+(chosen to found)
        }
        val current = ride
        val edit=editor
        val checking=review
        val selected=remember(edit,edit?.first,edit?.second) { edit?.selected() }
        val completed by RideService.completed.collectAsState()
        LaunchedEffect(liveRide!=null) {
            if(liveRide==null && learning.enabled && completed==null && interrupted==null) {
                val idea=learning.read().firstOrNull { !it.dismissed && it.count>=4 }
                if(idea!=null && review==null && !showRegions && preview==null && sim==null)
                    review=Review(idea.section,idea)
            }
        }
        completed?.takeIf { current==null }?.let { arrival ->
            fun closeSummary() {
                RideService.completed.value=null
                val idea=learning.read().firstOrNull { !it.dismissed && it.count>=4 }
                if(idea!=null && learning.enabled) review=Review(idea.section,idea)
            }
            Arrival(arrival,recording!=null,
                finishRecording={startService(Intent(this,Recorder::class.java).setAction(Recorder.END))},
                close=::closeSummary,back={
                    RideService.completed.value=null
                    preview=null
                    val from=arrival.fix?.position ?: arrival.destination
                    requireMap(from) {
                        requireMap(arrival.origin) { change(from,arrival.origin,MY_LOCATION,ORIGIN,emptyList()) }
                    }
                })
        }
        fun swapRoute() {
            when {
                other==null -> {}
                other.profile==profile -> variant=other.variant
                else -> { previousChoice=profile; profile=other.profile }
            }
        }
        DisposableEffect(map,alternative,route,current!=null,edit,checking,preview,mark,pickStop,pin,other,profile) {
            if(map==null || current!=null || route==null || alternative==null || edit!=null || checking!=null ||
                mark!=null || pickStop || preview!=null || pin!=null) return@DisposableEffect onDispose {}
            val radius=resources.displayMetrics.density*18
            val listener=MapLibreMap.OnMapClickListener { location ->
                val p=Position(location.longitude,location.latitude)
                val tolerance=map.projection.getMetersPerPixelAtLatitude(p.lat)*radius
                val gap=PathMeasure(alternative.points).nearest(p).gap
                if(gap<=tolerance && gap<PathMeasure(route.points).nearest(p).gap) {
                    swapRoute()
                    true
                } else false
            }
            map.addOnMapClickListener(listener)
            onDispose { map.removeOnMapClickListener(listener) }
        }
        LaunchedEffect(map,checking,edit) {
            if(map!=null && checking!=null) {
                kotlinx.coroutines.delay(100)
                fitPoints(map,checking.section.points)
            }
        }
        val displayed = current?.route ?: route.takeIf { preview==null }
        LaunchedEffect(map,preview,current!=null) {
            if (current==null && map!=null) preview?.let { tour -> fitPoints(map,tour.points) }
        }
        // Reloading the style after a download must preserve the user's viewport.
        // Variants arrive late. Do not move the map under the user's finger.
        var framed by remember(start,end,route,alternative.takeIf { other?.variant==null },preview,current!=null,checking) { mutableStateOf(false) }
        LaunchedEffect(map, loadedStyle, preferences, stops, preview, pin, current?.visited, current?.preferences, displayed, strands, alternative, start, end, current != null, checking, edit, edit?.first, selected, edit?.details) {
            if (map == null) return@LaunchedEffect
            val features = mutableListOf<Feature>()
            fun add(key: String, geometry: org.maplibre.geojson.Geometry) {
                features += Feature.fromGeometry(geometry).apply { addStringProperty("k", key) }
            }
            pin?.let { add("poi",it.position.point()) }
            if (preview!=null && current==null) {
                preview!!.segments.filter { it.size>=2 }.forEach { segment ->
                    add("route",LineString.fromLngLats(segment.map { it.p.point() }))
                }
                add("start",preview!!.points.first().point())
                add("end",preview!!.points.last().point())
                map.style?.getSourceAs<GeoJsonSource>("trip")?.setGeoJson(FeatureCollection.fromFeatures(features))
                return@LaunchedEffect
            }
            if (current == null) {
                for(section in preferences.sections) {
                    add(if(section.avoid) "avoid-way" else "prefer-way",LineString.fromLngLats(section.points.map(Position::point)))
                }
                checking?.let {
                    add("highlight",LineString.fromLngLats(it.section.points.map(Position::point)))
                }
                edit?.first?.let { add("preferred",it.point.point()) }
                if(selected!=null) {
                    add("highlight",LineString.fromLngLats(selected.map(Position::point)))
                    add("preferred",selected.last().point())
                }
                if(edit?.details==true) for(band in edit.route.terrain?.details().orEmpty()) {
                    val path=edit.route.points.subList(band.from,band.to+1)
                    add(band.kind,LineString.fromLngLats(path.map(Position::point)))
                    val label=PathMeasure(path).let { it.point(it.total/2) }
                    features+=Feature.fromGeometry(label.point()).apply {
                        addStringProperty("k","detail-label")
                        addStringProperty("caption",band.label)
                    }
                }
                preferences.preferred.forEach { add("preferred",it.point()) }
                preferences.avoided.forEach { add("avoided",it.point()) }
            }
            if(current==null && edit==null) for(strand in strands) features+=Feature.fromGeometry(
                LineString.fromLngLats(route!!.points.subList(strand.from,strand.to+1).map(Position::point))).apply {
                addStringProperty("k","feel")
                addStringProperty("color",strand.color)
            }
            if (current == null) alternative?.let {
                add("alternative", LineString.fromLngLats(it.points.map(Position::point)))
            }
            displayed?.let { add("route", LineString.fromLngLats(it.points.map(Position::point))) }
            if (current == null) start?.let { add("start", it.point()) }
            current?.preferences?.blocked?.forEach { add("avoided",it.point()) }
            (current?.remainingStops() ?: stops).filter { it.name!=ROUTE_POINT }.forEachIndexed { i, place ->
                features += Feature.fromGeometry(place.position.point()).apply {
                    addStringProperty("k","stop")
                    addStringProperty("n",(i+1).toString())
                }
            }
            (current?.destination ?: end)?.let { add("end", it.point()) }
            map.style?.getSourceAs<GeoJsonSource>("trip")?.setGeoJson(FeatureCollection.fromFeatures(features))
            if (current != null || framed || mark != null || checking!=null) return@LaunchedEffect
            framed = true
            resetCamera(map)
            route?.let { fit(map, it, alternative) }
            if ((start == null) != (end == null)) {
                val point = start ?: end ?: return@LaunchedEffect
                map.easeCamera(CameraUpdateFactory.newLatLngZoom(point.latLng(), 15.0))
            }
        }
        val livePoint=if(current!=null) current.fix?.position ?: current.lastPosition
            else recording?.takeUnless { it.paused }?.position ?: located
        val detailMissing=current?.fix?.position?.let { Coverage.current.missing(it)?.needsMap }==true
        var heading:Double? by rememberSaveable(current!=null) { mutableStateOf(null) }
        var anchor by remember(current!=null,following,north,map) { mutableStateOf<Position?>(null) }
        LaunchedEffect(map,loadedStyle,current?.fraction,night,current!=null) {
            map?.fadeTravelled(current?.fraction ?: 0.0,night)
        }
        LaunchedEffect(map, current?.fix, current?.route, following, north, saving,computer) {
            if(computer) return@LaunchedEffect
            if (current==null) return@LaunchedEffect
            val fix=current.fix
            if (fix==null) {
                if (following && north) map?.resetNorth()
                return@LaunchedEffect
            }
            if (fix.bearing!=null) heading=fix.bearing
            if(map!=null && following) {
                val last=anchor
                val still=fix.speed?.let { it<1.2 } ?: (fix.bearing==null)
                if(last!=null && still && last.distance(fix.position)<maxOf(6.0,fix.accuracy)) return@LaunchedEffect
                anchor=fix.position
                val camera=CameraPosition.Builder(map.cameraPosition)
                    .target(fix.position.latLng()).zoom(rideZoom(current.guidance.distance))
                    .padding(0.0,if(north) 0.0 else view.height*.33,0.0,0.0)
                    .bearing(if (north) 0.0 else heading ?: 0.0)
                val update = CameraUpdateFactory.newCameraPosition(camera.build())
                if (saving || last==null || (sim?.rate ?: 1)>1) map.moveCamera(update) else map.easeCamera(update,450)
            }
        }
        SideEffect {
            androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply {
                isAppearanceLightStatusBars=!night
                isAppearanceLightNavigationBars=!night
            }
        }
        val screen=androidx.compose.ui.platform.LocalConfiguration.current
        val wide=screen.screenWidthDp>=560 && screen.screenWidthDp>screen.screenHeightDp
        val mapArea:@Composable (Modifier)->Unit = { area ->
            BoxWithConstraints(area.clipToBounds()) {
                AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
                if(map!=null && edit!=null && current==null) EditOverlay(map,edit) { target,index ->
                    if(target==start || target==end || stops.any { it.position==target }) edit.hint=str(R.string.already_chosen)
                    else requireMap(target) {
                        stops=ArrayList(stops).apply { add(index.coerceAtMost(size),Place(target,ROUTE_POINT)) }
                        editor=null
                    }
                }
                val liveLabel=recording?.takeIf { sim==null }?.let { if(it.paused) str(R.string.paused_badge) else "● ${tourDistance(it.meters)}" }
                if(map!=null && livePoint!=null) Rider(map,livePoint,current?.fix?.bearing,
                    stale=current!=null && current.fix==null,
                    stationary=sim==null && (current==null || (current.fix?.speed ?: 0.0)<1.2))
                if(current!=null && map!=null) {
                    NorthButton(map,north,night,Modifier.align(Alignment.TopEnd).padding(12.dp),::toggleNorth)
                    if(detailMissing && liveLabel==null && !current.guidance.needsRoads) Surface(
                        Modifier.align(Alignment.TopCenter).padding(top=14.dp),shape=RoundedCornerShape(15.dp),
                        color=if(night) ink else Color.White,contentColor=if(night) Color.White else ink) {
                        Text(str(R.string.detail_missing),Modifier.padding(horizontal=12.dp,vertical=6.dp),fontSize=13.sp)
                    }
                }
                if(map!=null && current==null && edit==null && checking==null && mark==null && !pickStop && preview==null)
                    PoiOverlay(map,addresses,overlay,offer==null && pin==null && maxHeight>230.dp,::showCategory) {
                        if(offer==null) pin=it
                    }
                if(current==null && edit==null && checking==null) MapTools({ if(!downloading) showRegions=true },{showLibrary=true},{hubPage=0;hub=true},{showSettings=true},
                    mark==null && !pickStop && preview==null, liveLabel)
                else if(liveLabel!=null) Button(onClick={hub=true},modifier=Modifier.padding(12.dp),
                    colors=ButtonDefaults.buttonColors(containerColor=Color(0xff982e39))) { Text(liveLabel) }
                if (map != null && offer==null && pin==null) {
                    MapScale(map,night,Modifier.align(Alignment.BottomStart).padding(start=12.dp,bottom=62.dp))
                    val compact=current!=null && maxHeight<230.dp
                    if (!compact || maxHeight>=165.dp) Surface(Modifier.align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = if(compact) 44.dp else 62.dp),
                        shape = RoundedCornerShape(18.dp), color = if(night) Color(0xff223543) else Color.White, shadowElevation = 4.dp) {
                        @Composable fun zoomButtons() {
                            if(current==null) {
                                CurrentPosition(iconOnly=true) { point ->
                                    located=point
                                    dismissed=null
                                    val zoom=point.availableZoom(15.0)
                                    map.easeCamera(CameraUpdateFactory.newLatLngZoom(point.latLng(),zoom))
                                }
                                HorizontalDivider(Modifier.width(48.dp).padding(horizontal=10.dp))
                            }
                            for (zoomIn in listOf(true, false)) {
                                if(!zoomIn && !compact) HorizontalDivider(Modifier.width(48.dp).padding(horizontal=10.dp))
                                IconButton(
                                    onClick = {
                                        following = false
                                        overview=false
                                        map.easeCamera(if (zoomIn) CameraUpdateFactory.zoomIn()
                                                       else CameraUpdateFactory.zoomOut())
                                    },
                                    modifier = Modifier.semantics {
                                        contentDescription = if (zoomIn) str(R.string.zoom_in) else str(R.string.zoom_out)
                                    }
                                ) { Glyph(if(zoomIn) Symbol.Plus else Symbol.Minus,23.dp,if(night) Color.White else ink) }
                            }
                        }
                        if(compact) Row { zoomButtons() } else Column { zoomButtons() }
                    }
                }
                pin?.let { place ->
                    Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal=14.dp,vertical=42.dp),
                        shape=RoundedCornerShape(18.dp),color=if(night) ink else Color.White,
                        contentColor=if(night) Color.White else ink, shadowElevation=6.dp) {
                        Column(Modifier.padding(start=16.dp,end=6.dp,top=4.dp,bottom=10.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Text(place.title,Modifier.weight(1f),fontSize=17.sp,lineHeight=22.sp,fontWeight=FontWeight.Bold,maxLines=2,
                                    overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                IconAction(Symbol.Close,str(R.string.close),LocalContentColor.current) { pin=null }
                            }
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                if(current==null) Button(onClick={usePoint(place,false)}) {
                                    Glyph(Symbol.Nav,17.dp); Spacer(Modifier.width(7.dp)); Text(str(R.string.as_destination))
                                }
                                if((current!=null || end!=null) && current?.route?.trackOnly!=true)
                                    FilledTonalButton(onClick={usePoint(place,true)},
                                        enabled=current==null || current.fix!=null && !current.updating && !current.guidance.arrived) {
                                        Glyph(Symbol.Plus,17.dp); Spacer(Modifier.width(7.dp)); Text(str(R.string.as_stop))
                                    }
                            }
                        }
                    }
                }
                offer?.takeIf { !batchOpen }?.let { area ->
                    key(area.id) {
                        TilePrompt(area, towns, Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 44.dp),
                            dismiss = {
                                if(downloading) Downloads.cancel(this@MainActivity)
                                dismissed = area.id
                                offer = null
                                resume = null
                                downloading = false
                            }) { progress ->
                            downloading = true
                            try {
                                Downloads.fetch(this@MainActivity,Place((center ?: area.tile.center).takeIf { Coverage.current.missing(it)?.id==area.id }
                                    ?: area.tile.center,towns?.label(area.tile).orEmpty().ifBlank { area.title }),progress)
                                readyMap?.let { reload(it) }
                                val action = resume
                                if(action==null && current==null && located?.let { center?.distance(it) }?.let { it<10 }==true) {
                                    pendingMap=located
                                }
                                offer = null
                                resume = null
                                dismissed = null
                                action?.invoke()
                            } finally { downloading = false }
                        }
                    }
                }
                Surface(Modifier.align(Alignment.BottomStart).padding(bottom=20.dp), color = if(night) Color(0xff10212a) else Color.White.copy(alpha = .9f), contentColor=if(night) Color.LightGray else ink) {
                    Text("© OpenStreetMap · ODbL · OpenFreeMap · © OpenMapTiles · GeoNames", fontSize = 10.sp,
                        lineHeight = 14.sp, modifier = Modifier.padding(horizontal = 5.dp))
                }
                if(current!=null && computer) {
                    Computer(current,night,::toggleComputer)
                } else if(current!=null && !current.guidance.arrived) {
                    Column(Modifier.align(Alignment.TopStart).padding(start=12.dp,top=if(liveLabel==null) 12.dp else 66.dp),
                        verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        @Composable fun button(symbol:Symbol,label:String,action:()->Unit) {
                            Surface(onClick=action,shape=RoundedCornerShape(24.dp),
                                color=if(night) Color(0xff223543) else Color.White,shadowElevation=4.dp) {
                                Box(Modifier.size(48.dp).semantics { contentDescription=label },contentAlignment=Alignment.Center) {
                                    Glyph(symbol,23.dp,if(night) lime else forest)
                                }
                            }
                        }
                        button(Symbol.Meter,str(R.string.computer),::toggleComputer)
                        if(sim==null && current.fix!=null && !current.route.trackOnly && !current.updating) {
                            button(Symbol.Barricade,str(R.string.road_closed)) {
                                val block=current.route.blockAhead(current.fix,current.fraction)
                                if(block==null) android.widget.Toast.makeText(this@MainActivity,
                                    str(R.string.road_closed_none),android.widget.Toast.LENGTH_LONG).show()
                                else { blocked=true; rideChange(RideService.AVOID,Place(block,CLOSURE)) }
                            }
                        }
                    }
                    if(blocked && current.preferences.blocked.isNotEmpty()) Surface(Modifier.align(Alignment.BottomCenter).padding(bottom=48.dp),
                        shape=RoundedCornerShape(18.dp),color=bikerColors.inverseSurface,contentColor=bikerColors.inverseOnSurface,shadowElevation=6.dp) {
                        Row(Modifier.padding(start=16.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text(str(R.string.spot_blocked),fontSize=16.sp)
                            TextButton(onClick={ blocked=false; rideChange(RideService.UNDO) },enabled=!current.updating) {
                                Text(str(R.string.undo),fontSize=16.sp,color=bikerColors.inversePrimary)
                            }
                        }
                    }
                }
                downloadState?.takeIf { current==null }?.let { state ->
                    Surface(onClick={showRegions=true},modifier=Modifier.align(Alignment.TopCenter).padding(top=72.dp),
                        shape=RoundedCornerShape(18.dp),color=bikerColors.surface,contentColor=bikerColors.onSurface,shadowElevation=5.dp) {
                        Row(Modifier.padding(horizontal=14.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                            CircularProgressIndicator({ (state.done+.3f)/state.total },Modifier.size(18.dp),strokeWidth=3.dp)
                            Text(str(R.string.maps_progress,state.done+1,state.total),fontSize=14.sp)
                        }
                    }
                }
            }
        }
        val sheet:@Composable (Modifier)->Unit = { area ->
            Surface(shape=if(wide) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart=26.dp,topEnd=26.dp),
                modifier=if(current!=null) area.switchDisplay(::toggleComputer) else area,color = if(night) Color(0xff10212a) else Color.White,
                contentColor = if(night) Color(0xffedf6ff) else ink, shadowElevation = 10.dp) {
                if (current != null) {
                    fun recenter() {
                        if (following && map!=null) {
                            overview=true
                            following=false
                            resetCamera(map)
                            fit(map,current.route)
                        } else following=true
                    }
                    if(sim!=null) SimulationPanel(sim,following,::recenter,
                        restart={startSimulation(sim.original)},stop=::finishSimulation)
                    else GuidancePanel(current,night,following,
                        mute={command(RideService.MUTE)},pause={ command(RideService.PAUSE) },menu={rideMenu=true},center=::recenter)
                }
                else if (preview!=null) {
                    val tour=preview!!
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(tour.title,style=MaterialTheme.typography.titleLarge,maxLines=1)
                        Text(tour.stats())
                        if(tour.segments.size>1) Text(count(R.plurals.track_sections,tour.segments.size),fontSize=13.sp)
                        else Text(str(R.string.track_original),fontSize=13.sp)
                        if (tour.segments.size>1) androidx.compose.foundation.lazy.LazyRow {
                            items(tour.segments.size) { i ->
                                val part=tour.segments[i]
                                if(part.size>1) TextButton(onClick={preview=Tour("${tour.title} · ${i+1}",listOf(part))}) {
                                    Text(str(R.string.section_number,i+1))
                                }
                            }
                        }
                        if (trackGaps.isNotEmpty()) TextButton(onClick={batchOpen=true},enabled=!downloading) {
                            Text(str(R.string.track_maps,trackGaps.size))
                        }
                        error?.let { Text(it,fontSize=13.sp) }
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            if(tour.segments.size==1 && tour.distance>0)
                                Button(onClick={requestRide()}) { Text(str(R.string.start_track)) }
                            TextButton(onClick={preview=null; hub=true}) { Text(str(R.string.tours)) }
                            TextButton(onClick={preview=null}) { Text(str(R.string.close)) }
                        }
                    }
                }
                else if(checking!=null) ReviewControls(checking,apply={ choice ->
                    val old=checking.section
                    checking.suggestion?.let { learning.dismiss(it) }
                    val result=preferences.sections.filterNot { it.points==old.points }+listOfNotNull(choice)
                    library.configure(library.defaultProfile,preferences.copy(sections=result))
                    review=null
                },cancel={review=null})
                else if(edit!=null) EditControls(edit,save={ section ->
                    val result=preferences.sections.filterNot { it.points==section.points }+section
                    library.configure(library.defaultProfile,preferences.copy(sections=result))
                    editor=null
                },exit={editor=null})
                else if (mark != null || pickStop) {
                    Row(Modifier.fillMaxWidth().heightIn(min=145.dp).padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
                        Badge(Symbol.Pin)
                        Column(Modifier.weight(1f).padding(horizontal=14.dp)) {
                            Text(mark?.title ?: str(R.string.stop),fontWeight=FontWeight.Bold,fontSize=17.sp)
                            Text(str(R.string.hold_place),fontSize=14.sp,color=bikerColors.onSurfaceVariant)
                        }
                        TextButton(onClick={ mark=null; pickStop=false }) { Text(str(R.string.cancel)) }
                    }
                }
                else Column(Modifier.fillMaxWidth().heightIn(max = (screen.screenHeightDp * (if(wide) 1f else 0.62f)).dp)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom=10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val trip = route
                    var collapsed by remember(start,end,trip!=null,error) { mutableStateOf(false) }
                    val heading = when {
                        trip != null -> "${routeLength(trip.meters)} · ${durationText(trip.minutes)}"
                        busy -> str(R.string.calculating)
                        error != null -> str(R.string.check_route)
                        start==null && end==null -> str(R.string.where_to)
                        else -> str(R.string.plan_route)
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min=56.dp)
                        .clickable(onClickLabel=if(collapsed) str(R.string.open_planner) else str(R.string.close_planner)) { collapsed=!collapsed }
                        .pointerInput(Unit) {
                            var dy=0f
                            detectVerticalDragGestures(onDragStart={dy=0f},onDragEnd={
                                if(kotlin.math.abs(dy)>18.dp.toPx()) collapsed=dy>0
                            }) { change,delta -> change.consume(); dy+=delta }
                        },verticalAlignment=Alignment.CenterVertically) {
                        Glyph(if(collapsed) Symbol.Up else Symbol.Down,20.dp,green)
                        Spacer(Modifier.width(7.dp))
                        Text(heading, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        if (trip != null) Button(onClick = { requestRide() },
                            contentPadding = PaddingValues(horizontal = 13.dp)) {
                            Glyph(Symbol.Nav,17.dp)
                            Text(" "+str(R.string.start_ride))
                        } else if(!collapsed) ProfileButton(profile,preferences.bike,null) { showProfile=true }
                    }
                    if(trip!=null && gaps.isNotEmpty()) {
                        TextButton(onClick={batchOpen=true},enabled=!downloading,modifier=Modifier.fillMaxWidth()) {
                            Glyph(Symbol.Import,18.dp)
                            Text(if(hidden) ("  "+str(R.string.maybe_shorter,gaps.size)) else ("  "+str(R.string.fill_gaps,gaps.size)))
                        }
                    }
                    if(collapsed) return@Column
                    if(start==null && end==null) {
                        Departure(library,{ search=it },::shortcut,{ showLibrary=true },{ loopError=null;showLoop=true },::destination)
                        return@Column
                    }
                    if(trip!=null) {
                        ProfileCards(profile,options,comparing,variants[profile].orEmpty(),variant) { pick ->
                            if(pick.profile!=profile) { previousChoice=profile; profile=pick.profile } else variant=pick.variant
                        }
                        RouteBar(trip,strands,colorBy) { colorBy=it }
                        ProfileButton(profile,preferences.bike,trip) { showProfile=true }
                    }
                    if(start==null && end!=null && search==null && offer==null && !showRegions && !showLibrary) key(end) {
                        LaunchedEffect(Unit) { autoOrigin=false }
                        CurrentPosition(automatic=autoOrigin) { p -> requireMap(p) { change(p,end,MY_LOCATION,endLabel) } }
                    }
                    val from = favorites.find { it.position == start }
                    val to = favorites.find { it.position == end }
                    Surface(shape=RoundedCornerShape(18.dp),color=bikerColors.surfaceContainer) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                AddressField(Field.START, startLabel, green, from != null,
                                    { start?.let { editing = from ?: Place(it, startLabel.orEmpty()) } }) { search = Field.START }
                                HorizontalDivider(Modifier.padding(start=44.dp,end=12.dp))
                                AddressField(Field.END, endLabel, if(night) Color(0xffff8f80) else Color(0xffba382b), to != null,
                                    { end?.let { editing = to ?: Place(it, endLabel.orEmpty()) } }) { search = Field.END }
                            }
                            if(start!=null && end!=null) IconButton(
                                modifier=Modifier.semantics { contentDescription=str(R.string.swap) },
                                onClick={change(end,start,endLabel,startLabel,stops.reversed())}) { Glyph(Symbol.Swap) }
                        }
                    }
                    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        if(end!=null) {
                            val named=stops.filter { it.name!=ROUTE_POINT }
                            ActionPill(if(stops.isEmpty()) Symbol.Plus else Symbol.Pin,when {
                                stops.isEmpty() -> str(R.string.stop)
                                named.isEmpty() -> count(R.plurals.shaping_points,stops.size)
                                named.size==1 -> named[0].title.let { if(it.length>24) it.take(23)+"…" else it }
                                else -> count(R.plurals.stops,named.size)
                            },stops.isNotEmpty()) { editStops=true }
                        }
                        if(start!=null && start==end) {
                            ActionPill(Symbol.Loop,if(looping!=null) str(R.string.searching) else str(R.string.another_loop)) {
                                if(looping==null) findLoop(loopPlan.copy(seed=loopPlan.seed+1))
                            }
                            ActionPill(Symbol.Settings,str(R.string.length_direction)) { loopError=null;showLoop=true }
                        } else if(start!=null && end==null) ActionPill(Symbol.Loop,str(R.string.loop_from_here)) { loopError=null;showLoop=true }
                        if (trip==null) for (slot in Shortcut.entries) {
                            ActionPill(if(slot==Shortcut.HOME) Symbol.Home else Symbol.Work,slot.title,slot in library.shortcuts) { shortcut(slot) }
                        }
                        if (trip != null && start != null && end != null) {
                            // Both keep only the ends and the profile, which leads back to the main route.
                            val own=variant==null
                            val journey = Journey(Place(start!!, startLabel.orEmpty()), Place(end!!, endLabel.orEmpty()), profile,stops)
                            val saved = library.routes.any { it.sameAs(journey) }
                            if(own) ActionPill(if(saved) Symbol.Check else Symbol.Bookmark,if(saved) str(R.string.remembered) else str(R.string.remember),saved) { library.toggleRoute(journey) }
                            if(map!=null) {
                                if(own) ActionPill(Symbol.Edit,str(R.string.edit)) { if(!downloading) editor=Editor(trip) }
                                ActionPill(Symbol.Fit,str(R.string.overview)) { fit(map,trip,alternative) }
                            }
                            ActionPill(Symbol.Play,str(R.string.simulate)) {
                                if(!downloading) startSimulation(Ride(trip,end ?: trip.points.last(),profile,preferences))
                            }
                        }
                        ActionPill(Symbol.Reset,str(R.string.start_over)) { change(null,null) }
                    }
                    val access = trip?.accessHint(start ?: trip.points.first(),end ?: trip.points.last())
                    val hint = when {
                        error != null -> error.orEmpty()
                        busy -> str(R.string.profile_calculating,profile.title)
                        comparing -> str(R.string.comparing)
                        start == null -> str(R.string.hint_start)
                        end == null -> str(R.string.hint_destination)
                        access!=null -> access
                        options.size==Profile.entries.size && other==null &&
                            options.values.all { it.points==trip?.points } ->
                            str(R.string.same_everywhere)
                        else -> null
                    }
                    if (gaps.isNotEmpty() && trip==null) {
                        OutlinedButton(onClick = { batchOpen = true }, enabled = !downloading,
                            modifier = Modifier.fillMaxWidth()) {
                            Text(str(R.string.get_routing,gaps.size))
                        }
                    } else if(hint==null && other!=null && trip!=null && alternative!=null) {
                        val ways=variants[profile].orEmpty()
                        val title=other.variant?.let { variantTitle(ways.indexOf(it),ways.size) } ?: other.profile.title
                        Text("$title: ${alternative.changesFrom(trip)}",fontSize=13.sp,lineHeight=18.sp,
                            color=bikerColors.onSurfaceVariant)
                    } else if(hint!=null) Text(hint,fontSize=13.sp,lineHeight=18.sp,
                        color=if(error!=null) bikerColors.error else bikerColors.onSurfaceVariant)
                }
            }
        }
        val frame=Modifier.fillMaxSize().background(bikerColors.surface).systemBarsPadding().clipToBounds()
        if(wide) Row(frame) {
            Column(Modifier.width(if(screen.screenWidthDp>=720) 360.dp else 300.dp).fillMaxHeight()) {
                if(current!=null) {
                    Box(Modifier.switchDisplay(::toggleComputer)) { Maneuver(current,night) }
                    Spacer(Modifier.weight(1f))
                }
                sheet(Modifier.fillMaxWidth())
            }
            mapArea(Modifier.weight(1f).fillMaxHeight())
        } else Column(frame,verticalArrangement=Arrangement.spacedBy((-20).dp)) {
            if(current!=null) Box(Modifier.padding(bottom=20.dp).switchDisplay(::toggleComputer)) { Maneuver(current,night) }
            mapArea(Modifier.weight(1f).fillMaxWidth())
            sheet(Modifier.fillMaxWidth())
        }
    }

    private fun resetCamera(map:MapLibreMap) {
        map.moveCamera(CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder(map.cameraPosition).padding(0.0,0.0,0.0,0.0).bearing(0.0).build()))
    }

    private fun fit(map: MapLibreMap, trip: Route, alternative: Route? = null) {
        fitPoints(map,trip.points+alternative?.points.orEmpty())
    }

    private fun fitPoints(map: MapLibreMap, points: List<Position>) {
        if(points.size<2) return
        val bounds = LatLngBounds.Builder().includes(points.map(Position::latLng)).build()
        val margin = minOf((resources.displayMetrics.density * 34).roundToInt(), view.height / 5, view.width / 4)
        val right=minOf((resources.displayMetrics.density * 84).roundToInt(),view.width/3)
        map.easeCamera(CameraUpdateFactory.newLatLngBounds(bounds, margin, margin * 2, right, margin))
    }

    override fun onStart() { super.onStart(); view.onStart() }
    override fun onResume() { super.onResume(); view.onResume(); visibleMap=true }
    override fun onPause() { visibleMap=false; view.onPause(); super.onPause() }
    override fun onStop() { view.onStop(); super.onStop() }
    override fun onDestroy() { view.onDestroy(); super.onDestroy() }
    override fun onLowMemory() { super.onLowMemory(); view.onLowMemory() }
}
