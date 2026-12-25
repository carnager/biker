package de.carnager.biker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

// The parts every screen is made of, so that they all look and behave alike.

private val plainType=Typography().run {
    copy(titleMedium=titleMedium.copy(letterSpacing=0.sp),titleSmall=titleSmall.copy(letterSpacing=0.sp),
        bodyLarge=bodyLarge.copy(letterSpacing=0.sp),bodyMedium=bodyMedium.copy(letterSpacing=0.sp),
        bodySmall=bodySmall.copy(letterSpacing=0.sp),labelLarge=labelLarge.copy(letterSpacing=0.sp),
        labelMedium=labelMedium.copy(letterSpacing=0.sp),labelSmall=labelSmall.copy(letterSpacing=0.sp))
}

@Composable
internal fun BikerStyle(content:@Composable ()->Unit) =
    MaterialTheme(colorScheme=bikerColors,typography=plainType,content=content)

// A dialog window that also paints behind the system bars.
@Composable
internal fun FullWindow(back:()->Unit,dark:Boolean=darkUi,content:@Composable ()->Unit) {
    Dialog(back,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        val window=(LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.let { WindowCompat.getInsetsController(it,it.decorView).apply {
                isAppearanceLightStatusBars=!dark
                isAppearanceLightNavigationBars=!dark
            } }
        }
        content()
    }
}

@Composable
internal fun Page(title:String,close:()->Unit,back:()->Unit=close,content:@Composable ColumnScope.()->Unit) {
    FullWindow(back) {
        Surface(Modifier.fillMaxSize(),color=bikerColors.surface,contentColor=bikerColors.onSurface) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().heightIn(min=60.dp).padding(start=20.dp,end=8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(title,Modifier.weight(1f).semantics { heading() },style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                    IconAction(Symbol.Close,str(R.string.close),bikerColors.onSurface,click=close)
                }
                content()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Sheet(title:String,close:()->Unit,action:(@Composable ()->Unit)?=null,content:@Composable ColumnScope.()->Unit) {
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=bikerColors.surface,contentColor=bikerColors.onSurface) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal=20.dp).padding(bottom=16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(title,Modifier.weight(1f).semantics { heading() },style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                action?.invoke()
            }
            content()
        }
    }
}

// Short questions that need an answer. Everything longer is a sheet or a page.
@Composable
internal fun Prompt(title:String,dismiss:()->Unit,confirm:@Composable ()->Unit,cancel:(@Composable ()->Unit)?=null,
                    text:(@Composable ()->Unit)?=null) {
    AlertDialog(onDismissRequest=dismiss,confirmButton=confirm,dismissButton=cancel,text=text,
        title={Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)},
        containerColor=if(darkUi) bikerColors.surfaceContainer else bikerColors.surface,
        titleContentColor=bikerColors.onSurface,textContentColor=bikerColors.onSurface)
}

@Composable
internal fun Confirm(title:String,text:String?,action:String,dismiss:()->Unit,danger:Boolean=true,run:()->Unit) {
    Prompt(title,dismiss,confirm={
        Button(onClick=run,colors=if(danger) ButtonDefaults.buttonColors(containerColor=bikerColors.error,contentColor=bikerColors.onError)
            else ButtonDefaults.buttonColors()) { Text(action) }
    },cancel={TextButton(onClick=dismiss) { Text(str(R.string.cancel)) }},text=text?.let { { Text(it) } })
}

@Composable
internal fun IconAction(symbol:Symbol,label:String,tint:Color=accent,enabled:Boolean=true,click:()->Unit) {
    IconButton(onClick=click,enabled=enabled,modifier=Modifier.semantics { contentDescription=label }) {
        Glyph(symbol,21.dp,if(enabled) tint else tint.copy(alpha=.35f))
    }
}

@Composable
internal fun Badge(symbol:Symbol) {
    Box(Modifier.size(40.dp),contentAlignment=Alignment.Center) {
        Surface(Modifier.matchParentSize(),shape=CircleShape,color=bikerColors.secondaryContainer) {}
        Glyph(symbol,21.dp,accent)
    }
}

// One line in a list: picture, title, detail and what else can be done with it.
@Composable
internal fun Entry(title:String,detail:String?=null,symbol:Symbol?=null,modifier:Modifier=Modifier,lead:(@Composable ()->Unit)?=null,
                   enabled:Boolean=true,inset:Dp=20.dp,click:(()->Unit)?=null,trailing:@Composable RowScope.()->Unit={}) {
    Row(modifier.fillMaxWidth().then(if(click!=null) Modifier.clickable(enabled=enabled,onClick=click) else Modifier)
        .heightIn(min=64.dp).padding(start=inset,end=8.dp,top=6.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically) {
        if(lead!=null || symbol!=null) {
            if(lead!=null) lead() else Badge(symbol!!)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title,fontSize=16.sp,lineHeight=21.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
            if(!detail.isNullOrBlank()) Text(detail,fontSize=13.sp,lineHeight=17.sp,color=bikerColors.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
internal fun Heading(text:String,modifier:Modifier=Modifier) =
    Text(text,modifier.semantics { heading() },color=accent,fontSize=14.sp,fontWeight=FontWeight.Bold)

@Composable
internal fun Choice(title:String,selected:Boolean,symbol:Symbol?=null,enabled:Boolean=true,remove:Boolean=false,click:()->Unit) {
    Surface(selected=selected,onClick=click,enabled=enabled,shape=CircleShape,
        color=if(selected) bikerColors.primary else bikerColors.surfaceContainerLow,
        contentColor=(if(selected) bikerColors.onPrimary else bikerColors.onSurface).copy(alpha=if(enabled) 1f else .5f),
        border=if(selected) null else BorderStroke(1.dp,bikerColors.outlineVariant)) {
        Row(Modifier.heightIn(min=36.dp).padding(horizontal=13.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            if(symbol!=null) Glyph(symbol,17.dp,if(selected) LocalContentColor.current else accent)
            Text(title,fontSize=14.sp,fontWeight=FontWeight.Medium,maxLines=1)
            if(remove) Glyph(Symbol.Close,14.dp)
        }
    }
}

@Composable
internal fun SearchField(value:String,change:(String)->Unit,hint:String,modifier:Modifier=Modifier,clear:()->Unit={change("")}) {
    val keyboard=LocalSoftwareKeyboardController.current
    TextField(value,change,modifier.fillMaxWidth(),singleLine=true,shape=RoundedCornerShape(18.dp),
        placeholder={Text(hint,maxLines=1,overflow=TextOverflow.Ellipsis)},leadingIcon={Glyph(Symbol.Search,21.dp,accent)},
        trailingIcon=if(value.isEmpty()) null else { { IconAction(Symbol.Close,str(R.string.clear_search),bikerColors.onSurfaceVariant,click=clear) } },
        colors=TextFieldDefaults.colors(focusedContainerColor=bikerColors.surfaceContainer,unfocusedContainerColor=bikerColors.surfaceContainer,
            focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent,
            focusedTextColor=bikerColors.onSurface,unfocusedTextColor=bikerColors.onSurface),
        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={keyboard?.hide()}))
}

@Composable
internal fun Empty(symbol:Symbol,title:String,text:String,action:(@Composable ()->Unit)?=null) {
    Column(Modifier.fillMaxWidth().padding(horizontal=36.dp,vertical=44.dp),horizontalAlignment=Alignment.CenterHorizontally,
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Badge(symbol)
        Text(title,fontSize=17.sp,fontWeight=FontWeight.Bold)
        Text(text,fontSize=14.sp,lineHeight=20.sp,color=bikerColors.onSurfaceVariant,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        action?.invoke()
    }
}

// Coordinates help nobody recognise a place. Only fall back to them.
internal fun Towns?.describe(place:Place):String {
    val town=this?.near(place.position).orEmpty()
    return when {
        town.isBlank() -> place.position.coordinates()
        place.name==MAP_POINT || place.name==town -> "$town · ${place.position.coordinates()}"
        else -> town
    }
}
