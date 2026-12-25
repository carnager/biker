package de.carnager.biker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The same colour as the numbered markers on the map.
private val stopColor=Color(0xff8c43bb)

@Composable
fun StopEditor(stops: List<Place>, update: (List<Place>)->Unit, search: ()->Unit,
               pick: ()->Unit, close: ()->Unit) {
    Sheet(str(R.string.stops_title),close,action={ if(stops.isNotEmpty()) TextButton(onClick=close) { Text(str(R.string.done)) } }) {
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            var number=0
            stops.forEachIndexed { i, stop ->
                val shape=stop.name==ROUTE_POINT
                Row(Modifier.fillMaxWidth().heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp).background(if(shape) bikerColors.surfaceContainerHighest else stopColor,CircleShape),
                        contentAlignment=Alignment.Center) {
                        if(!shape) Text("${++number}",color=Color.White,fontSize=14.sp,fontWeight=FontWeight.Bold)
                    }
                    Text(stop.title,Modifier.weight(1f).padding(start=12.dp),
                        maxLines=2,overflow=TextOverflow.Ellipsis)
                    fun move(to:Int)=update(stops.toMutableList().apply { add(to,removeAt(i)) })
                    if(stops.size>1) {
                        IconAction(Symbol.Up,str(R.string.move_up),enabled=i>0) { move(i-1) }
                        IconAction(Symbol.Down,str(R.string.move_down),enabled=i<stops.lastIndex) { move(i+1) }
                    }
                    IconAction(Symbol.Trash,str(R.string.remove),bikerColors.onSurfaceVariant) { update(stops.filterIndexed { j,_ -> i!=j }) }
                }
            }
            if(stops.isEmpty()) Text(str(R.string.stops_hint),color=bikerColors.onSurfaceVariant)
            @Composable fun add(symbol:Symbol,title:String,action:()->Unit) = FilledTonalButton(onClick=action,
                modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) {
                Glyph(symbol,20.dp)
                Text(title,Modifier.weight(1f).padding(start=12.dp))
            }
            add(Symbol.Search,str(R.string.stops_search),search)
            add(Symbol.Pin,str(R.string.pick_on_map),pick)
        }
    }
}
