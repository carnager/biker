package de.carnager.biker

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.location.*
import android.os.*
import android.widget.Toast
import java.io.*
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

data class Recording(val file: File, val paused: Boolean=false,val meters: Double=0.0,
                     val seconds: Long=0,val position: Position?=null)

object Power {
    val saver = MutableStateFlow(false)
    val adaptiveDisplay = MutableStateFlow(false)
    val keepOn = MutableStateFlow(true)

    fun guidanceInterval(saving:Boolean,ride:Ride):Long {
        val fix=ride.fix ?: return 1000L
        val g=ride.guidance
        if (!saving || ride.updating || g.arrived || g.reroute || fix.accuracy !in 0.0..15.0) return 1000L
        val distance=g.distance ?: (if (ride.route.trackOnly) g.remaining else null) ?: return 1000L
        val speed=fix.speed?.coerceIn(0.0,25.0) ?: 8.0
        val near=maxOf(200.0,speed*25)
        return when {
            distance<=near -> 1000L
            distance<=near*2 || speed>10 -> 2000L
            else -> 4000L
        }
    }

    fun canDim(ride:Ride):Boolean = !ride.route.trackOnly && guidanceInterval(true,ride)==4000L &&
        (ride.fix?.speed ?: 0.0)>=1.2 && (ride.guidance.distance ?: 0)>500
    fun interval(saving: Boolean, near: Boolean) = if (saving && !near) 4000L else 1000L
}

class Recorder : Service(), LocationListener {
    companion object {
        val active=MutableStateFlow<Recording?>(null)
        const val START="record"
        const val TOGGLE="pause"
        const val END="finish"
        private const val CHANNEL="recordings"
        private const val ID=2
    }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val locations by lazy { getSystemService(LocationManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var writer: BufferedWriter?=null
    private var log: TrackLog?=null
    override fun onBind(intent: Intent?) = null

    private fun notification(state: Recording): Notification {
        val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        fun action(command: String) = PendingIntent.getService(this,ID,Intent(this,Recorder::class.java).setAction(command),flags)
        val open=Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(if(state.paused) "Biker · Aufnahme pausiert" else "Biker · Tour wird aufgezeichnet")
            .setContentText(if(state.position==null) "Warte auf GPS" else String.format(Locale.GERMANY,
                "%.2f km · %d min",state.meters/1000,state.seconds/60))
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this,ID,open,flags))
            .addAction(Notification.Action.Builder(null,if(state.paused) "Weiter" else "Pause",action(TOGGLE)).build())
            .addAction(Notification.Action.Builder(null,"Beenden",action(END)).build()).build()
    }

    @SuppressLint("MissingPermission")
    private fun listen() {
        locations.removeUpdates(this)
        if (active.value?.paused==false && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER,Power.interval(Power.saver.value,false),0f,this)
    }

    @SuppressLint("MissingPermission")
    private fun update(state: Recording) {
        active.value=state
        notifications.notify(ID,notification(state))
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val state=active.value
        when {
            intent?.action==END || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED -> stopSelf()
            intent?.action==START && state==null -> try {
                val new=Recording(TourStore(noBackupFilesDir).create())
                notifications.createNotificationChannel(NotificationChannel(CHANNEL,"Tourenaufzeichnung",NotificationManager.IMPORTANCE_LOW))
                startForeground(ID,notification(new))
                active.value=new
                writer=new.file.bufferedWriterAppend()
                log=TrackLog(writer!!)
                scope.launch { Power.saver.collect { listen() } }
            } catch (_: IOException) { failed() }
            state==null -> stopSelf()
            intent?.action==TOGGLE -> {
                log?.breakSegment()
                update(state.copy(paused=!state.paused))
                listen()
            }
        }
        return START_NOT_STICKY
    }

    private fun failed() {
        Toast.makeText(this,"Aufnahme beendet. Speicher prüfen.",Toast.LENGTH_LONG).show()
        stopSelf()
    }
    override fun onLocationChanged(location: Location) {
        val state=active.value ?: return
        val track=log ?: return
        if(state.paused || !location.hasAccuracy() ||
            SystemClock.elapsedRealtime()-location.elapsedRealtimeNanos/1_000_000>10000) return
        val sample=Sample(Position(location.longitude,location.latitude),location.time,
            location.altitude.takeIf { location.hasAltitude() })
        try {
            if(track.accept(sample,location.accuracy.toDouble()))
                update(state.copy(meters=track.meters,seconds=track.durationMs/1000,position=sample.p))
        } catch (_: IOException) { failed() }
    }
    override fun onProviderDisabled(provider: String) { log?.breakSegment() }
    override fun onProviderEnabled(provider: String) {}
    @Deprecated("Legacy GPS status")
    override fun onStatusChanged(provider: String?,status: Int,extras: Bundle?) {}
    override fun onDestroy() {
        scope.cancel()
        locations.removeUpdates(this)
        runCatching { writer?.close() }
        if (log?.count==0) active.value?.file?.delete()
        active.value=null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
