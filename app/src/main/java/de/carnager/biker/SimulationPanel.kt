package de.carnager.biker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

@Composable
internal fun RunSimulation(sim:Simulation,visible:Boolean,plan:(Ride)->Route) {
    val context=androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(sim,sim.ride.route) {
        val route=sim.ride.route
        sim.names=withContext(Dispatchers.IO) {
            runCatching { StreetNames(java.io.File(context.noBackupFilesDir,"tiles")).forTurns(route) }.getOrDefault(emptyMap())
        }
    }
    LaunchedEffect(sim,visible,sim.paused,sim.rate,sim.menu) {
        if (!visible || sim.paused || sim.menu) return@LaunchedEffect
        while(isActive && !sim.paused && !sim.ride.guidance.arrived) {
            if(sim.needsRoute) {
                val current=sim.ride
                val result=withContext(Dispatchers.IO) {
                    try { plan(current) } catch (e:CancellationException) { throw e }
                    catch (_:Exception) { null }
                }
                sim.rerouted(result)
            } else {
                delay(1000L/sim.rate)
                sim.advance()
            }
        }
    }
}

@Composable
internal fun SimulationPanel(sim:Simulation,following:Boolean,center:()->Unit,
                            restart:()->Unit,stop:()->Unit) {
    val ride=sim.ride
    Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("Simulation",fontWeight=FontWeight.Bold,fontSize=16.sp)
            Spacer(Modifier.weight(1f))
            Text(ride.guidance.remaining?.let { tourDistance(it.toDouble()) }.orEmpty(),fontSize=14.sp)
            TextButton(onClick=stop) { Text("Beenden") }
        }
        if(sim.status.isNotEmpty()) Text(sim.status,fontSize=14.sp)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
            verticalAlignment=Alignment.CenterVertically) {
            FilledTonalButton(onClick={
                when {
                    ride.guidance.arrived -> restart()
                    sim.blocked -> sim.continueOnRoute()
                    else -> sim.paused=!sim.paused
                }
            },contentPadding=PaddingValues(horizontal=12.dp)) {
                Text(when {
                    ride.guidance.arrived -> "Neustart"
                    sim.blocked -> "Zur Strecke"
                    sim.paused -> "Weiter"
                    else -> "Pause"
                })
            }
            TextButton(onClick={ sim.rate=when(sim.rate) { 1->4; 4->12; else->1 } }) { Text("${sim.rate}×") }
            TextButton(onClick={sim.menu=true}) { Text("Tests") }
            IconButton(onClick=center,modifier=Modifier.semantics {
                contentDescription=if(following) "Übersicht" else "Zentrieren"
            }) { Glyph(if(following) Symbol.Fit else Symbol.Locate) }
        }
    }
    if(sim.menu) Sheet("Simulation testen",{sim.menu=false}) {
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            val turn=sim.nextTurn()
            Text(if(turn==null) "Keine Abbiegung vor dem nächsten Stopp oder Ziel."
                else "18 km/h, ohne GPS und Aufzeichnung. Das Tempo ändert nur die Wiedergabe.",fontSize=14.sp,color=bikerColors.onSurfaceVariant)
            @Composable fun test(symbol:Symbol,title:String,on:Boolean,run:()->Unit) = FilledTonalButton(onClick=run,enabled=on,
                modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) {
                Glyph(symbol,20.dp)
                Text(title,Modifier.weight(1f).padding(start=12.dp))
            }
            test(Symbol.Nav,"Zur nächsten Abbiegung",sim.canTest && turn!=null) { sim.menu=false;sim.approach(false) }
            test(Symbol.Route,"Abbiegung verpassen",sim.canTest && turn!=null) { sim.menu=false;sim.approach(true) }
            test(Symbol.Locate,"GPS-Versatz testen",sim.canTest) { sim.menu=false;sim.drift() }
            test(Symbol.Reset,"Von vorn beginnen",true,restart)
        }
    }
}
