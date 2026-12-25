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
internal fun Departure(library: Library, search: (String)->Unit, shortcut: (Shortcut)->Unit,
                       places: ()->Unit, destination: (Place)->Unit) {
    Surface(onClick={ search("Ziel") }, shape=RoundedCornerShape(18.dp),
        color=bikerColors.surfaceVariant, contentColor=forest) {
        Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(horizontal=16.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Glyph(Symbol.Search,23.dp,bikerColors.primary)
            Text("Ort, Adresse oder POI suchen",fontSize=17.sp)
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
        tile(Symbol.Home,"Zuhause") { shortcut(Shortcut.HOME) }
        tile(Symbol.Work,"Arbeit") { shortcut(Shortcut.WORK) }
        tile(Symbol.Bookmark,"Favoriten",places)
    }
    Row(Modifier.fillMaxWidth().clickable { search("Start") }.heightIn(min=46.dp).padding(horizontal=5.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        Glyph(Symbol.Start,17.dp,bikerColors.primary)
        Text("Von meinem Standort",Modifier.weight(1f),fontSize=14.sp,color=bikerColors.onSurfaceVariant)
        Text("Start ändern",fontWeight=FontWeight.SemiBold,color=bikerColors.primary,fontSize=14.sp)
    }
    if(library.enabled) {
        val recent=library.history.filter { place -> library.shortcuts.values.none { it.position==place.position } }.take(2)
        if(recent.isNotEmpty()) {
            HorizontalDivider()
            Text("Letzte Ziele",Modifier.padding(start=5.dp,top=6.dp),fontWeight=FontWeight.Bold,
                color=forest,fontSize=14.sp)
        }
        for(place in recent) Row(Modifier.fillMaxWidth().clickable { destination(place) }
            .heightIn(min=44.dp).padding(horizontal=5.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(11.dp)) {
            Glyph(Symbol.Clock,19.dp,bikerColors.onSurfaceVariant)
            Text(if(place.name=="Kartenpunkt") place.position.coordinates() else place.name,
                Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
            Glyph(Symbol.Pin,17.dp,bikerColors.primary)
        }
    }
}

@Composable
internal fun AlternativeCard(profile:Profile, route:Route, alternative:Profile, candidate:Route, select:()->Unit) {
    Surface(onClick=select,shape=RoundedCornerShape(15.dp),color=Color(0xfffff3e8)) {
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=9.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Glyph(Symbol.Route,20.dp,Color(0xffae5208))
            Column(Modifier.weight(1f)) {
                Text("${alternative.title} statt ${profile.title}",color=Color(0xff873f08),
                    style=MaterialTheme.typography.labelLarge)
                Text(candidate.changesFrom(route,alternative,profile).replace(" m ","\u00a0m ").replace(" km ","\u00a0km "),fontSize=13.sp,lineHeight=17.sp,color=forest)
            }
            Text("Wählen",fontSize=13.sp,fontWeight=FontWeight.Bold,color=Color(0xff873f08))
        }
    }
}
