package de.carnager.biker

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun Departure(library: Library, search: (Field)->Unit, shortcut: (Shortcut)->Unit,
                       places: ()->Unit, loop: ()->Unit, destination: (Place)->Unit) {
    Surface(onClick={ search(Field.END) }, shape=RoundedCornerShape(18.dp),
        color=bikerColors.surfaceVariant, contentColor=accent) {
        Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(horizontal=16.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Glyph(Symbol.Search,23.dp,bikerColors.primary)
            Text(str(R.string.search_places),fontSize=17.sp)
        }
    }
    Row(Modifier.fillMaxWidth().padding(top=5.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        @Composable fun RowScope.tile(icon:Symbol,title:String,action:()->Unit) {
            Surface(onClick=action,modifier=Modifier.weight(1f),shape=RoundedCornerShape(16.dp),
                color=bikerColors.secondaryContainer,contentColor=bikerColors.primary) {
                Column(Modifier.padding(vertical=9.dp),horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Glyph(icon,22.dp)
                    Text(title,fontWeight=FontWeight.SemiBold,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
        tile(Symbol.Home,Shortcut.HOME.title) { shortcut(Shortcut.HOME) }
        tile(Symbol.Work,Shortcut.WORK.title) { shortcut(Shortcut.WORK) }
        tile(Symbol.Bookmark,str(R.string.places),places)
        tile(Symbol.Loop,str(R.string.round_trip),loop)
    }
    Row(Modifier.fillMaxWidth().clickable { search(Field.START) }.heightIn(min=46.dp).padding(horizontal=5.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        Glyph(Symbol.Start,17.dp,bikerColors.primary)
        Text(str(R.string.from_here),Modifier.weight(1f),fontSize=14.sp,color=bikerColors.onSurfaceVariant)
        Text(str(R.string.change_start),fontWeight=FontWeight.SemiBold,color=bikerColors.primary,fontSize=14.sp)
    }
    if(library.enabled) {
        val recent=library.history.filter { place -> library.shortcuts.values.none { it.position==place.position } }.take(2)
        if(recent.isNotEmpty()) {
            HorizontalDivider()
            Text(str(R.string.recent),Modifier.padding(start=5.dp,top=6.dp),fontWeight=FontWeight.Bold,
                color=accent,fontSize=14.sp)
        }
        for(place in recent) Row(Modifier.fillMaxWidth().clickable { destination(place) }
            .heightIn(min=44.dp).padding(horizontal=5.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(11.dp)) {
            Glyph(Symbol.Clock,19.dp,bikerColors.onSurfaceVariant)
            Text(if(place.name==MAP_POINT) place.position.coordinates() else place.title,
                Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
            Glyph(Symbol.Pin,17.dp,bikerColors.primary)
        }
    }
}
