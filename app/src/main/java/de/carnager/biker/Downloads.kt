package de.carnager.biker

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.content.edit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import java.io.File

internal data class DownloadState(val total:Int,val done:Int,val current:String,val detail:String="")
internal data class DownloadResult(val failed:List<Place>,val loaded:List<Place>)

// Typical sizes measured on dense German tiles. The hard limits stay in TileStore.
internal fun List<Area>.typicalMegabytes()=count { it.needsMap }*8+count { it.needsRoads }*22

// Downloads outlive the catalog, a rotation and the screen being off.
internal object Downloads {
    val state=MutableStateFlow<DownloadState?>(null)
    val result=MutableStateFlow<DownloadResult?>(null)
    // Increases after every finished area so that open maps can refresh.
    val revision=MutableStateFlow(0)
    private var queue:List<Place> = emptyList()

    fun start(context:Context,places:List<Place>) {
        if(state.value!=null || places.isEmpty()) return
        queue=places
        result.value=null
        state.value=DownloadState(places.size,0,places.first().name)
        try { context.startForegroundService(Intent(context,DownloadService::class.java)) }
        catch(_:RuntimeException) { state.value=null; result.value=DownloadResult(places,emptyList()) }
    }
    // Single areas requested from the map wait here for the same service.
    suspend fun fetch(context:Context,place:Place,progress:(String)->Unit) {
        check(state.value==null)
        start(context,listOf(place))
        state.first { s -> s?.let { progress(it.detail.ifEmpty { str(R.string.download_running) }) }; s==null }
        check(result.value?.failed?.isEmpty()==true)
    }
    fun cancel(context:Context) { context.stopService(Intent(context,DownloadService::class.java)) }

    suspend fun run(context:Context) {
        val store=TileStore(context.noBackupFilesDir)
        val centers=context.getSharedPreferences("map_centers",Context.MODE_PRIVATE)
        val failed=mutableListOf<Place>()
        val loaded=mutableListOf<Place>()
        for((i,place) in queue.withIndex()) {
            val area=Coverage.current.missing(place.position)
            if(area==null) { loaded+=place; continue }
            state.value=DownloadState(queue.size,i,place.name)
            try {
                store.install(listOf(area)) { text -> state.value=DownloadState(queue.size,i,place.name,text) }
                if(area.needsMap) centers.edit {
                    putString(area.tile.id,"${place.position.lon}\t${place.position.lat}\t${place.name}")
                }
                if(area.needsMap) withContext(Dispatchers.IO) {
                    // Search still works without this, the first query is just slower.
                    runCatching { MapIndexes(store.files,null,setOf(area.tile)).prepare() }
                }
                loaded+=place
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                android.util.Log.w("Biker","Kartendownload fehlgeschlagen",e)
                failed+=place
            }
            Coverage.current=withContext(Dispatchers.IO) { store.read() }
            revision.value++
        }
        result.value=DownloadResult(failed,loaded)
    }
}

class DownloadService : Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var running=false
    override fun onBind(intent:Intent?)=null
    private fun notification(state:DownloadState?):Notification {
        val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open=Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val stop=Intent(this,DownloadService::class.java).setAction("stop")
        return Notification.Builder(this,"downloads").setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(str(R.string.download_title))
            .setContentText(state?.let { "${it.done+1}/${it.total} · ${it.current}" } ?: str(R.string.download_short))
            .setProgress(state?.total ?: 0,state?.done ?: 0,state==null)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this,3,open,flags))
            .addAction(Notification.Action.Builder(null,str(R.string.cancel),PendingIntent.getService(this,3,stop,flags)).build())
            .build()
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("downloads",str(R.string.download_channel),NotificationManager.IMPORTANCE_LOW))
        val first=notification(Downloads.state.value)
        if(Build.VERSION.SDK_INT>=29) startForeground(3,first,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(3,first)
        if(intent?.action=="stop" || Downloads.state.value==null) { stopSelf(); return START_NOT_STICKY }
        if(!running) {
            running=true
            scope.launch {
                var shown=-1
                Downloads.state.collect { s -> if(s!=null && s.done!=shown) { shown=s.done; manager.notify(3,notification(s)) } }
            }
            scope.launch { try { Downloads.run(this@DownloadService) } finally { stopSelf() } }
        }
        return START_NOT_STICKY
    }
    override fun onTimeout(startId:Int,type:Int) { stopSelf() }
    override fun onDestroy() {
        scope.cancel()
        Downloads.state.value=null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
