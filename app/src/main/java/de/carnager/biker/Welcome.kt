package de.carnager.biker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// First launch: from nothing to a usable map in two taps.
@Composable
internal fun Welcome(towns:Towns?,load:(Place)->Unit,browse:()->Unit,skip:()->Unit) {
    var home by remember { mutableStateOf<Place?>(null) }
    FullWindow(skip,dark=true) {
        Surface(Modifier.fillMaxSize(),color=forest,contentColor=Color.White) {
            Box(Modifier.safeDrawingPadding()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.fillMaxWidth().height(120.dp)) { Hills(); Glyph(Symbol.Bike,64.dp,lime) }
                    Text(str(R.string.welcome),fontSize=30.sp,lineHeight=36.sp,fontWeight=FontWeight.Black)
                    Text(str(R.string.welcome_about),fontSize=18.sp,lineHeight=25.sp)
                    Text(str(R.string.welcome_map),fontSize=16.sp,lineHeight=22.sp)
                    Surface(shape=RoundedCornerShape(22.dp),color=bikerColors.surface,contentColor=bikerColors.onSurface) {
                        Column(Modifier.fillMaxWidth().padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp),
                            horizontalAlignment=Alignment.CenterHorizontally) {
                            val place=home
                            if(place==null) {
                                CurrentPosition { p -> home=Place(p,towns?.near(p).orEmpty().ifBlank { MY_LOCATION }) }
                                OutlinedButton(onClick=browse,modifier=Modifier.fillMaxWidth()) { Text(str(R.string.find_place)) }
                            } else {
                                val size=remember(place) { Coverage.current.catalogPlan(place.surroundings()).map { it.second }.typicalMegabytes() }
                                Text(str(R.string.and_surroundings,place.title),fontWeight=FontWeight.Bold,fontSize=18.sp)
                                Text(str(R.string.welcome_size,size),fontSize=14.sp)
                                Button(onClick={load(place)},modifier=Modifier.fillMaxWidth()) { Text(str(R.string.load_map)) }
                                TextButton(onClick={home=null}) { Text(str(R.string.other_place)) }
                            }
                        }
                    }
                    TextButton(onClick=skip,modifier=Modifier.align(Alignment.CenterHorizontally),
                        colors=ButtonDefaults.textButtonColors(contentColor=lime)) { Text(str(R.string.later)) }
                }
            }
        }
    }
}
