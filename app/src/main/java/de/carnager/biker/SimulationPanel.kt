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
    if(sim.menu) AlertDialog(onDismissRequest={sim.menu=false},title={Text("Simulation testen")},
        text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("18 km/h · Ohne GPS und Aufzeichnung. Das Tempo ändert nur die Wiedergabe.")
                val turn=sim.nextTurn()
                if(turn==null) Text("Keine Abbiegung vor dem nächsten Stopp oder Ziel.",fontSize=14.sp)
                TextButton(onClick={sim.menu=false;sim.approach(false)},enabled=sim.canTest && turn!=null) {
                    Text("Zur nächsten Abbiegung")
                }
                TextButton(onClick={sim.menu=false;sim.approach(true)},enabled=sim.canTest && turn!=null) {
                    Text("Abbiegung verpassen")
                }
                TextButton(onClick={sim.menu=false;sim.drift()},enabled=sim.canTest) { Text("GPS-Versatz testen") }
                TextButton(onClick=restart) { Text("Von vorn beginnen") }
            }
        },confirmButton={TextButton(onClick={sim.menu=false}) { Text("Schließen") }})
}
