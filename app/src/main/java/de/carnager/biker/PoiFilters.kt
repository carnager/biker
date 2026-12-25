package de.carnager.biker

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategoryPicker(selected:String?, dismiss:()->Unit, choose:(String?)->Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Sheet("Was suchst du?",dismiss,action={
        if(selected!=null) TextButton(onClick={choose(null)}) { Text("Auswahl aufheben") }
    }) {
        SearchField(query,{query=it},"Café, Werkstatt, Bahnhof …",Modifier.padding(vertical=4.dp))
        // The sheet keeps its height while typing.
        Column(Modifier.fillMaxWidth().fillMaxHeight(.8f).verticalScroll(rememberScrollState())) {
            @Composable fun chips(entries:List<String>,icons:Boolean) = FlowRow(horizontalArrangement=Arrangement.spacedBy(7.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                for(type in entries) Choice(type,type==selected,if(icons) symbolFor(type) else null) { choose(type) }
            }
            if(query.isNotBlank()) {
                val found=remember(query) { findCategories(query) }
                Spacer(Modifier.height(8.dp))
                if(found.isEmpty()) Text("Dafür gibt es keine Kategorie. Namen wie „Alnatura“ findest du über die Suche.",
                    Modifier.padding(vertical=12.dp),color=bikerColors.onSurfaceVariant)
                chips(found,true)
                return@Column
            }
            for(row in bikeCategories.chunked(2)) Row(Modifier.padding(top=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for(type in row) {
                    val on=type==selected
                    Surface(selected=on,onClick={choose(type)},modifier=Modifier.weight(1f),shape=RoundedCornerShape(18.dp),
                        color=if(on) bikerColors.primary else bikerColors.secondaryContainer,
                        contentColor=if(on) bikerColors.onPrimary else accent) {
                        Column(Modifier.padding(horizontal=14.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                            Glyph(symbolFor(type),24.dp)
                            Text(type,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis,
                                autoSize=TextAutoSize.StepBased(10.sp,15.sp))
                        }
                    }
                }
            }
            for(group in poiGroups) {
                val entries=group.entries-bikeCategories.toSet()
                if(entries.size==group.entries.size) Row(Modifier.padding(top=16.dp,bottom=2.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Glyph(group.symbol,18.dp,accent)
                    Heading(group.title)
                }
                else Spacer(Modifier.height(6.dp))
                chips(entries,entries.size<group.entries.size)
            }
        }
    }
}

@Composable
internal fun PoiFilters(selected:String?, onChange:(String?)->Unit) {
    var picker by rememberSaveable { mutableStateOf(false) }
    key(selected) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=20.dp),
            horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            if(selected!=null) Choice(selected,true,symbolFor(selected),remove=true) { onChange(null) }
            Choice("Kategorien",false,Symbol.Grid) { picker=true }
            for(type in commonCategories-listOfNotNull(selected).toSet()) Choice(type,false,symbolFor(type)) { onChange(type) }
        }
    }
    if(picker) CategoryPicker(selected,{picker=false}) { picker=false; onChange(it) }
}

internal fun Address.asPlace()=Place(position,if(approximate && number.isNotEmpty()) "≈ $label" else label)
internal fun Address.poiDetail(anchor:Position?, reference:String=""):String = buildList {
    if (label!=category && !label.startsWith("$category · ")) add(detail)
    if (anchor!=null) {
        add(tourDistance(anchor.distance(position))+reference)
        add(anchor.directionTo(position))
    } else if (!label.endsWith(position.coordinates())) add(position.coordinates())
}.joinToString(" · ")
