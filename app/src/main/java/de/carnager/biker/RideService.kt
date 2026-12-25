package de.carnager.biker

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.location.*
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import kotlin.math.max

data class Ride(
    val route: Route,
    val destination: Position,
    val profile: Profile = Profile.EVERYDAY,
    val preferences: Preferences = Preferences(),
    val guidance: Guidance = Guidance(str(R.string.gps_wait)),
    val fix: Fix? = null,
    val visited: Int = 0,
    val updating: Boolean = false,
    val fraction:Double=0.0,
    val lastPosition:Position?=null,
    val muted: Boolean = false,
    val voice: Boolean = false,
    val destinationName:String? = null,
    val origin:Position=route.points.first(),
    val metrics:Metrics=Metrics(),
    val paused:Boolean=false,
    val sessionId:String="",
    val pace:Double=1.0,
    val voiceMissing:Boolean=false
)

// Confirmed guidance, or the last one while the position is being checked.
val Ride.steady get()=guidance.held ?: guidance
fun Ride.minutesLeft():Long? {
    val g=steady
    val seconds=g.seconds ?: g.remaining?.takeIf { route.meters>0 && !route.trackOnly }
        ?.let { (route.seconds.toDouble()*it/route.meters).toInt() } ?: return null
    return Math.round(seconds*pace/60).coerceAtLeast(1)
}

fun Ride.remainingStops() = route.stops.drop(visited).map { it.place }

class RideService : Service(), LocationListener {
    companion object {
        val active = MutableStateFlow<Ride?>(null)
        val completed=MutableStateFlow<Ride?>(null)
        const val PAUSE="pause"
        const val STOP = "stop"
        const val MUTE = "mute"
        const val ADD = "addStop"
        const val SKIP = "skipStop"
        const val AVOID = "avoid"
        const val UNDO = "undo"
        private const val CHANNEL = "ride"
        private const val ID = 1
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val locations by lazy { getSystemService(LocationManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val archive by lazy { RideArchive(noBackupFilesDir) }
    private var savedRoute:Route?=null
    private var savedVisited=-1
    private var savedMuted=false
    private var savedAt=0L
    private fun save(ride:Ride) {
        if (ride.guidance.arrived) {
            Recovery.write { archive.clear() }
            return
        }
        val now=SystemClock.elapsedRealtime()
        val changed=savedRoute!==ride.route
        if (!changed && savedVisited==ride.visited && savedMuted==ride.muted && now-savedAt<30_000) return
        savedRoute=ride.route
        savedVisited=ride.visited
        savedMuted=ride.muted
        savedAt=now
        Recovery.write { if(changed) archive.save(ride) else archive.checkpoint(ride) }
    }

    private var course=CourseTracker()
    private var meter=Meter(Metrics())
    private var pace=PaceMeter()
    private var naming:Job?=null
    private var retries=0
    private val streets by lazy { StreetNames(File(noBackupFilesDir,"tiles")) }
    private val learning by lazy { Learning(this) }
    private val deviation=Deviation()
    private val vibrator by lazy {
        if (Build.VERSION.SDK_INT>=31) getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
    }
    private var navigator: Navigator? = null
    private var tts: TextToSpeech? = null
    private var lastFix = -1L
    private var attempt = -30000L
    private var routing: Job? = null
    private var lastMessage = ""
    private var manual = false
    private var interval = 0L
    @SuppressLint("MissingPermission")
    private fun refreshGps(ride: Ride) {
        if (ride.guidance.arrived || ride.paused || navigator==null) return
        val next = Power.guidanceInterval(Power.saver.value,ride)
        if (next != interval && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED) {
            interval=next
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER,next,0f,this)
        }
    }

    override fun onBind(intent: Intent?) = null

    // Names arrive shortly after the route. Guidance never waits for them.
    private fun nameTurns(target:Navigator,route:Route) {
        naming?.cancel()
        naming=scope.launch {
            target.names=withContext(Dispatchers.IO) { runCatching { streets.forTurns(route) }.getOrDefault(emptyMap()) }
        }
    }

    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val speechStyle=AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    // Lower music and podcasts for the length of a cue, then give them back.
    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(speechStyle).build()
    }
    private var utterance=0
    private fun silence() {
        tts?.stop()
        audio.abandonAudioFocusRequest(focus)
    }
    private fun say(text:String) {
        val engine=tts ?: return
        // The rider may have changed the language since the last cue.
        if(voiceTag!=Lang.tag && !pickVoice(engine)) {
            active.value?.let { active.value=it.copy(voice=false,voiceMissing=true) }
            return
        }
        audio.requestAudioFocus(focus)
        if(engine.speak(text,TextToSpeech.QUEUE_FLUSH,null,"cue-${++utterance}")!=TextToSpeech.SUCCESS)
            audio.abandonAudioFocusRequest(focus)
    }

    private fun notification(message: String): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val stop = Intent(this, RideService::class.java).setAction(STOP)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(str(R.string.nav_title))
            .setContentText(message)
            .setCategory(if (Build.VERSION.SDK_INT >= 28) Notification.CATEGORY_NAVIGATION else Notification.CATEGORY_SERVICE)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, flags))
            .addAction(Notification.Action.Builder(null, str(R.string.stop_action),
                PendingIntent.getService(this, 1, stop, flags)).build())
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun publish(ride: Ride) {
        val updated=ride.copy(metrics=meter.value,fraction=navigator?.fraction ?: ride.fraction,
            lastPosition=ride.fix?.position ?: ride.lastPosition)
        active.value=updated
        save(updated)
        if (updated.guidance.arrived) completed.value=updated
        if(learning.enabled) {
            val pair=deviation.match(updated)
            if(pair.isNotEmpty()) learning.record(pair,ride.sessionId)
        } else deviation.reset()
        refreshGps(ride)
        val g = ride.guidance
        val shown = onto(g.text,g.street.takeIf { g.distance!=null })
        val message = (g.distance?.let {
            val unit=when { it>1000 -> 100; it>200 -> 25; it>40 -> 10; else -> 1 }
            "${(it+unit/2)/unit*unit} m · "
        } ?: "") + shown
        if (message != lastMessage) {
            notifications.notify(ID, notification(message))
            lastMessage = message
        }
        // A single uncertain fix must not cut a sentence short.
        if (ride.muted || ride.paused) silence()
        if (!ride.paused && getSharedPreferences("navigation",0).getBoolean("vibrate",false)) {
            pulse(g)?.let { pattern ->
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern,-1),AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).build())
            }
        }
        if (ride.voice && !ride.muted && g.announcement != null) {
            say(g.announcement)
        }
    }

    private var voiceTag=""
    // Installed voices only. The one chosen in Android comes first, then the rider's region.
    private fun pickVoice(engine:TextToSpeech):Boolean {
        val local=engine.voices.orEmpty().filter {
            it.locale.language==Lang.tag && !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty()
        }.sortedBy { it.name }.minByOrNull {
            when { it.name==engine.defaultVoice?.name -> 0; it.locale.country==Lang.locale.country -> 1; else -> 2 }
        } ?: return false
        if(engine.setVoice(local)!=TextToSpeech.SUCCESS) return false
        voiceTag=Lang.tag
        return true
    }

    private fun initVoice() {
        tts = TextToSpeech(this) { result ->
            scope.launch {
                val engine = tts ?: return@launch
                fun missing() { active.value?.let { active.value=it.copy(voiceMissing=true) } }
                if (result != TextToSpeech.SUCCESS) { missing(); return@launch }
                if (!pickVoice(engine)) { missing(); return@launch }
                run {
                    engine.setAudioAttributes(speechStyle)
                    engine.setOnUtteranceProgressListener(object:UtteranceProgressListener() {
                        // A newer cue may already be speaking. Only the latest one releases focus.
                        private fun release(id:String?) { if(id=="cue-$utterance") audio.abandonAudioFocusRequest(focus) }
                        override fun onStart(id:String?) {}
                        override fun onDone(id:String?)=release(id)
                        @Deprecated("Replaced by the variant with an error code") override fun onError(id:String?)=release(id)
                        override fun onError(id:String?,code:Int)=release(id)
                    })
                    active.value?.let { active.value = it.copy(voice = true) }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ride = active.value
        if (intent?.action==STOP) {
            routing?.cancel()
            locations.removeUpdates(this)
            Recovery.clear(noBackupFilesDir)
        }
        if (ride == null || intent?.action == STOP ||
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action==PAUSE && navigator!=null && !ride.guidance.arrived) {
            routing?.cancel()
            manual=false
            locations.removeUpdates(this)
            interval=0
            lastFix=-1
            course=CourseTracker()
            meter.reset()
            deviation.reset()
            pace.reset()
            savedAt=-30000L
            val guide=navigator!!.lost()
            publish(ride.copy(paused=!ride.paused,fix=null,updating=false,
                guidance=if(ride.paused) guide else Guidance(str(R.string.nav_paused))))
        } else if (intent?.action in listOf(ADD,SKIP,AVOID,UNDO)) {
            if (ride.route.trackOnly) return START_NOT_STICKY
            val fix = ride.fix ?: return START_NOT_STICKY
            if (ride.guidance.arrived || ride.updating || SystemClock.elapsedRealtime()-fix.time>10000)
                return START_NOT_STICKY
            val point = Position(intent!!.getDoubleExtra("lon",0.0),intent.getDoubleExtra("lat",0.0))
            val stops = ride.remainingStops()
            val next = when (intent.action) {
                // Shaping points lead to the next real stop, so they go with it.
                SKIP -> stops.dropWhile { it.name==ROUTE_POINT }.drop(1)
                ADD -> listOf(Place(point,intent.getStringExtra("name") ?: MAP_POINT)) + stops
                else -> stops
            }
            val prefs = when (intent.action) {
                AVOID -> ride.preferences.copy(blocked=ride.preferences.blocked+point)
                UNDO -> ride.preferences.copy(blocked=ride.preferences.blocked.dropLast(1))
                else -> ride.preferences
            }
            recalculate(ride,fix,next,prefs,true)
        } else if (intent?.action == MUTE) {
            silence()
            active.value = ride.copy(muted = !ride.muted).also(::save)
        } else if (navigator == null) {
            notifications.createNotificationChannel(NotificationChannel(
                CHANNEL, str(R.string.nav_channel), NotificationManager.IMPORTANCE_LOW))
            startForeground(ID, notification(str(R.string.gps_wait)))
            completed.value=null
            meter=Meter(ride.metrics)
            navigator = Navigator(ride.route,destination=ride.destination).apply {
                if (ride.visited>0 || ride.fraction>0) restore(ride.visited,ride.fraction)
            }
            nameTurns(navigator!!,ride.route)
            Pace.load(this,ride.preferences.bike)
            pace=PaceMeter()
            active.value=ride.copy(pace=Pace.factor)
            save(ride)
            if (!ride.route.trackOnly) initVoice()
            scope.launch { Power.saver.collect { active.value?.let(::refreshGps) } }
            scope.launch {
                while (isActive) {
                    delay(2000)
                    val current = active.value ?: break
                    if (current.guidance.arrived) break
                    if (lastFix >= 0 && SystemClock.elapsedRealtime()-lastFix > 10000) unavailable()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun unavailable() {
        if(active.value?.paused==true || active.value?.guidance?.arrived==true) return
        routing?.cancel()
        lastFix = -1L
        manual = false
        active.value?.let { publish(it.copy(guidance = navigator!!.lost(), fix = null, updating=false)) }
    }

    override fun onProviderDisabled(provider: String) = unavailable()
    override fun onProviderEnabled(provider: String) {}
    @Deprecated("Legacy GPS status")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onLocationChanged(location: Location) {
        if(active.value?.paused!=false || active.value?.guidance?.arrived==true) return
        val time = location.elapsedRealtimeNanos / 1_000_000
        if (time <= lastFix || SystemClock.elapsedRealtime()-time > 10000) return
        lastFix = time
        val fix = Fix(Position(location.longitude, location.latitude),
            if (location.hasAccuracy()) location.accuracy.toDouble() else 100.0,
            time, location.bearing.toDouble().takeIf { location.hasBearing() },
            location.speed.toDouble().takeIf { location.hasSpeed() && it.isFinite() && it>=0 },
            location.bearingAccuracyDegrees.toDouble().takeIf { location.hasBearingAccuracy() },
            location.altitude.takeIf { location.hasAltitude() && it.isFinite() &&
                location.hasVerticalAccuracy() && location.verticalAccuracyMeters<=10 })
        meter.update(fix)
        follow(fix.copy(bearing=course.update(fix)))
    }

    private fun follow(fix: Fix) {
        val ride = active.value ?: return
        if (ride.guidance.arrived) return
        if (manual && routing?.isActive == true && fix.accuracy <= 25) {
            active.value = ride.copy(fix=fix)
            return
        }
        val g = navigator?.update(fix) ?: return
        if (!g.reroute) {
            routing?.cancel()
            manual = false
        }
        pace.update(g,fix.time)
        if (g.arrived) {
            Pace.learn(this,ride.preferences.bike,pace)
            locations.removeUpdates(this)
            scope.launch { delay(3500); stopSelf() }
        }
        val position = fix.takeIf { it.accuracy <= 25 }
        if (!g.reroute || fix.time - attempt < 12000 && routing?.isActive != true) {
            if(!g.reroute) retries=0
            publish(ride.copy(fix = position, guidance = g, visited = navigator!!.visited, updating=false,pace=pace.live(Pace.factor)))
            return
        }
        if (routing?.isActive == true) {
            active.value = ride.copy(fix=fix)
            return
        }
        recalculate(ride,fix,ride.remainingStops(),ride.preferences,false)
    }

    private fun recalculate(ride: Ride, fix: Fix, stops: List<Place>, prefs: Preferences, requested: Boolean) {
        attempt = fix.time
        manual = requested
        val stops = if(requested) stops else stops.withoutPassed(fix.position,ride.destination)
        publish(ride.copy(fix=fix, guidance=Guidance(str(R.string.rerouting),held=ride.steady.takeIf { it.distance!=null }),updating=true))
        routing = scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { Router.plan(File(noBackupFilesDir,"routing"),fix.position,ride.destination,
                    ride.profile,prefs,stops,course=fix.bearing) }
            }
            manual = false
            val current = active.value ?: return@launch
            val latest = current.fix ?: return@launch
            val route = result.getOrNull()
            // A slow calculation still helps if the rider is on its path by now.
            val outrun = route != null && latest.position.distance(fix.position)>50 &&
                PathMeasure(route.points).nearest(latest.position).gap>max(25.0,latest.accuracy*1.6)
            if (outrun && retries<3) {
                retries++
                recalculate(current,latest,stops,prefs,requested)
                return@launch
            }
            if (route == null || outrun) {
                retries=0
                val text = if (requested) str(R.string.change_failed) else
                    str(R.string.reroute_failed)
                if (requested) android.widget.Toast.makeText(this@RideService,text,android.widget.Toast.LENGTH_LONG).show()
                publish(current.copy(guidance=Guidance(text),updating=false))
                return@launch
            }
            if(!requested && learning.enabled && prefs.blocked.isEmpty()) deviation.start(ride,route)
            val nav = Navigator(route,fix.position,ride.destination)
            navigator = nav
            retries=0
            pace.reset()
            nameTurns(nav,route)
            val guide=nav.update(latest)
            publish(current.copy(route=route,preferences=prefs,visited=nav.visited,updating=false,
                guidance=guide.copy(act=false,announcement=listOfNotNull(str(R.string.new_route),guide.announcement).joinToString(". "))))
        }
    }

    override fun onDestroy() {
        scope.cancel()
        locations.removeUpdates(this)
        silence()
        tts?.shutdown()
        active.value = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
