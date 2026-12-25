package de.carnager.biker

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun CategoryPicker(selected:String?, dismiss:()->Unit, choose:(String?)->Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val choices=remember(query) { allCategories.filter { normalize(it).contains(normalize(query)) } }
    AlertDialog(onDismissRequest=dismiss,title={ Text("POI-Kategorie") },text={
        Column {
            OutlinedTextField(query,{query=it},singleLine=true,label={Text("Kategorie suchen")},
                leadingIcon={Glyph(Symbol.Search)},modifier=Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f,fill=false)) {
                if(choices.isEmpty()) item { Text("Keine passende Kategorie",Modifier.padding(12.dp)) }
                items(choices) { type ->
                    ListItem(headlineContent={ Text(type) },trailingContent={ if(selected==type) Text("✓") },
                        modifier=Modifier.clickable { choose(type) })
                }
            }
        }
    },confirmButton={TextButton(onClick=dismiss) { Text("Schließen") }},
        dismissButton={if(selected!=null) TextButton(onClick={choose(null)}) { Text("Filter löschen") }})
}

@Composable
internal fun PoiFilters(selected:String?, onChange:(String?)->Unit) {
    var picker by rememberSaveable { mutableStateOf(false) }
    val types=if(selected==null) commonCategories else listOf(selected)+(commonCategories-selected)
    key(selected) {
        LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            item { FilterChip(selected==null,{onChange(null)},label={Text("Alle")}) }
            item { AssistChip(onClick={picker=true},label={Text("Kategorien")},trailingIcon={Glyph(Symbol.More,16.dp)}) }
            items(types) { type ->
                FilterChip(selected==type,{onChange(if(type==selected) null else type)},label={Text(type)})
            }
        }
    }
    if(picker) CategoryPicker(selected,{picker=false}) { picker=false; onChange(it) }
}

internal fun Address.asPlace()=Place(position,if(approximate && number.isNotEmpty()) "≈ $label" else label)
internal fun Address.poiDetail(anchor:Position?, reference:String=""):String = buildList {
    if (!label.startsWith("$category · ")) add(detail)
    if (anchor!=null) {
        add(tourDistance(anchor.distance(position))+reference)
        add(anchor.directionTo(position))
    } else if (!label.endsWith(position.coordinates())) add(position.coordinates())
}.joinToString(" · ")
