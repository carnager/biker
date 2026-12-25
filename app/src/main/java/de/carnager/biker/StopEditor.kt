package de.carnager.biker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun StopEditor(stops: List<Place>, update: (List<Place>)->Unit, search: ()->Unit,
               pick: ()->Unit, close: ()->Unit) {
    AlertDialog(onDismissRequest=close,title={ Text("Zwischenziele") },text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            stops.forEachIndexed { i, stop ->
                Text("${i+1}. ${stop.name}")
                Row(verticalAlignment=Alignment.CenterVertically) {
                    if (i>0) TextButton(onClick={
                        update(stops.toMutableList().apply { add(i-1,removeAt(i)) })
                    }) { Text("↑ Hoch") }
                    TextButton(onClick={ update(stops.filterIndexed { j,_ -> i!=j }) }) { Text("Entfernen") }
                }
            }
            TextButton(onClick=search) { Text("+ Adresse oder gespeicherter Ort") }
            TextButton(onClick=pick) { Text("+ Auf der Karte wählen") }
        }
    },confirmButton={TextButton(onClick=close) { Text("Fertig") }})
}
