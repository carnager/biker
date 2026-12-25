package de.carnager.biker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

val forest = Color(0xff103d34)
val lime = Color(0xffc7f782)
// Follows the system while planning and the sun while riding.
var darkUi by mutableStateOf(false)
val bikerColors get() = if(darkUi) darkBiker else lightBiker
// Brand colour that stays readable on the current background.
val accent get() = if(darkUi) Color(0xff81e6ca) else forest
private val darkBiker = darkColorScheme(
    primary=Color(0xff81e6ca), onPrimary=Color(0xff00382a), primaryContainer=Color(0xff0f5a48),
    onPrimaryContainer=Color(0xffc5f4dd), secondary=Color(0xffa9cfc2), secondaryContainer=Color(0xff1d4a3f),
    onSecondaryContainer=lime, surface=Color(0xff10212a), onSurface=Color(0xffedf6ff),
    surfaceVariant=Color(0xff223543), onSurfaceVariant=Color(0xffb3c5cc),
    surfaceContainerLowest=Color(0xff0b1820), surfaceContainerLow=Color(0xff182b36),
    surfaceContainer=Color(0xff1c313d), surfaceContainerHigh=Color(0xff223543),
    surfaceContainerHighest=Color(0xff2a4050), outline=Color(0xff7f959d),
    outlineVariant=Color(0xff33495a), background=Color(0xff10212a), onBackground=Color(0xffedf6ff),
    inverseSurface=Color(0xffe1f3eb), inverseOnSurface=forest, inversePrimary=Color(0xff00684f)
)
private val lightBiker = lightColorScheme(
    primary=Color(0xff00684f), onPrimary=Color.White, primaryContainer=Color(0xffc5f4dd),
    onPrimaryContainer=forest, secondary=Color(0xff41665c), secondaryContainer=Color(0xffe1f3eb),
    onSecondaryContainer=forest, surface=Color.White, onSurface=Color(0xff132f2a),
    surfaceVariant=Color(0xffedf4f1), onSurfaceVariant=Color(0xff50665e),
    surfaceContainerLowest=Color.White, surfaceContainerLow=Color(0xfff3f7f5),
    surfaceContainer=Color(0xffedf4f1), surfaceContainerHigh=Color(0xffe5efea),
    surfaceContainerHighest=Color(0xffdce9e3), outline=Color(0xff718880),
    outlineVariant=Color(0xffd6e4de), background=Color.White, onBackground=forest,
    inverseSurface=forest, inverseOnSurface=Color.White, inversePrimary=lime
)

enum class Symbol(val data:String) {
    Play("M6 4L20 12L6 20Z"),Pause("M7 5V19M17 5V19"),
    Meter("M3 17A10 10 0 1 1 21 17M12 14L18 8M9 19H15"),
    Barricade("M3 7H21V15H3ZM7 7L3 13M14 7L8 15M21 7L15 15M6 15V20M18 15V20"),
    Settings("M4 7H13M19 7H20M16 4a3 3 0 1 0 .01 0M4 17H5M11 17H20M8 14a3 3 0 1 0 .01 0"),
    Loop("M19 12a7 7 0 1 1 -3 -5.7M16.5 2V6.7H11.8"),
    More("M5 11a1 1 0 1 0 .01 0M12 11a1 1 0 1 0 .01 0M19 11a1 1 0 1 0 .01 0"),
    Sound("M3 9H7L12 4V20L7 15H3ZM16 8Q20 12 16 16M19 5Q26 12 19 19"),
    Silent("M3 9H7L12 4V20L7 15H3ZM16 9L22 15M22 9L16 15"),
    Bike("M5 12a4 4 0 1 0 .01 0 M19 12a4 4 0 1 0 .01 0 M5 16L9 8H16L11 16H5M11 16L8 5H6M7 5H10M19 16L15 4H19L20 6"),
    Map("M3 5L9 3L15 5L21 3V19L15 21L9 19L3 21ZM9 3V19M15 5V21"),
    Bookmark("M6 4Q6 3 8 3H16Q18 3 18 5V21L12 17L6 21Z"),
    Route("M5 15a3 3 0 1 0 .01 0M19 3a3 3 0 1 0 .01 0M8 18H17a3 3 0 0 0 0 -6H7a3 3 0 0 1 0 -6H16"),
    Home("M3 10L12 3L21 10V21H15V14H9V21H3Z"),
    Work("M3 7H21V20H3ZM8 7V4H16V7M3 11Q12 16 21 11M12 12V15"),
    Pin("M12 22Q4 14 4 9a8 8 0 0 1 16 0Q20 14 12 22ZM12 6a3 3 0 1 0 .01 0"),
    Locate("M12 5a7 7 0 1 0 .01 0M12 2V5M12 19V22M2 12H5M19 12H22M12 10a2 2 0 1 0 .01 0"),
    Start("M12 4a8 8 0 1 0 .01 0M12 10a2 2 0 1 0 .01 0"),
    Down("M6 9L12 15L18 9"), Up("M6 15L12 9L18 15"),
    Plus("M5 12H19M12 5V19"), Minus("M5 12H19"),
    Nav("M3 11L21 3L13 21L11 13Z"),
    Swap("M7 20V4L3 8M7 4L11 8M17 4V20L13 16M17 20L21 16"),
    Fit("M3 9V3H9M15 3H21V9M21 15V21H15M9 21H3V15"),
    Reset("M4 10A8.5 8.5 0 1 1 5 17M4 4V10H10"),
    Search("M10 3a7 7 0 1 0 .01 0M15 15L21 21"),
    Clock("M12 3a9 9 0 1 0 .01 0M12 7V12L16 14"),
    Close("M6 6L18 18M6 18L18 6"),
    Import("M12 3V15M7 10L12 15L17 10M4 16V21H20V16")
}

@Composable
fun Glyph(icon:Symbol, side:Dp=20.dp, tint:Color=LocalContentColor.current, filled:Boolean=false) {
    val path=remember(icon) { PathParser().parsePathString(icon.data).toPath() }
    Canvas(Modifier.size(side)) {
        withTransform({ scale(size.width/24f,size.height/24f,Offset.Zero) }) {
            drawPath(path,tint,style=if(filled) Fill else Stroke(1.9f,cap=StrokeCap.Round,join=StrokeJoin.Round))
        }
    }
}

@Composable
fun ActionPill(icon:Symbol, label:String, active:Boolean=false, click:()->Unit) {
    Surface(onClick=click,shape=CircleShape,color=if(active) bikerColors.secondaryContainer else bikerColors.surfaceContainerLow,
        contentColor=if(active) bikerColors.primary else accent) {
        Row(Modifier.padding(horizontal=11.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Glyph(icon,17.dp)
            Text(label,fontWeight=FontWeight.SemiBold,fontSize=13.sp,maxLines=1)
        }
    }
}

@Composable
fun BoxScope.Hills() {
    Canvas(Modifier.matchParentSize()) {
        val w=size.width
        val h=size.height
        drawCircle(lime,w*.055f,Offset(w*.84f,h*.24f))
        for (i in 0..2) {
            val y=h*(.24f+i*.21f)
            val path=Path().apply {
                moveTo(w*.37f,h)
                cubicTo(w*.67f,h*.9f,w*.72f,y+h*.06f,w,y)
                lineTo(w,h)
                close()
            }
            drawPath(path,listOf(Color(0xff1a594b),Color(0xff237460),Color(0xff319273))[i])
        }
        drawPath(Path().apply {
            moveTo(w*.61f,h)
            cubicTo(w*.69f,h*.81f,w*.96f,h*.89f,w*.84f,h*.73f)
            cubicTo(w*.72f,h*.57f,w*.94f,h*.55f,w,h*.48f)
        },lime,style=Stroke(2.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),4.dp.toPx()))))
    }
}

@Composable
fun MapTools(cards:()->Unit, places:()->Unit, tours:()->Unit, settings:()->Unit, showPlaces:Boolean, live:String?) {
    val compact=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp <
        262 + 98 * androidx.compose.ui.platform.LocalDensity.current.fontScale
    Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.SpaceBetween,
        verticalAlignment=Alignment.CenterVertically) {
        Surface(onClick=cards,color=forest,contentColor=Color.White,shape=CircleShape,shadowElevation=5.dp) {
            Row(Modifier.heightIn(min=48.dp).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Glyph(Symbol.Bike,26.dp,lime)
                if(!compact) Text("Karten",fontSize=15.sp,fontWeight=FontWeight.Bold)
                else Box(Modifier.semantics { contentDescription="Offline-Karten" }) { Glyph(Symbol.Map,19.dp) }
            }
        }
        if(showPlaces || live!=null) Surface(shape=CircleShape,color=bikerColors.surface,contentColor=accent,shadowElevation=5.dp) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                if(showPlaces) {
                    TextButton(onClick=places,contentPadding=PaddingValues(horizontal=10.dp)) {
                        Glyph(Symbol.Bookmark,17.dp)
                        Text(" Orte")
                    }
                    VerticalDivider(Modifier.height(18.dp))
                }
                Surface(onClick=tours,color=if(live==null) bikerColors.surface else Color(0xff982e39),
                    contentColor=if(live==null) bikerColors.primary else Color.White) {
                    Row(Modifier.heightIn(min=48.dp).padding(horizontal=11.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(live==null) Glyph(Symbol.Route,18.dp)
                        Text(live ?: " Touren",style=MaterialTheme.typography.labelLarge,maxLines=1)
                    }
                }
                if(showPlaces) {
                    VerticalDivider(Modifier.height(18.dp))
                    IconButton(onClick=settings,modifier=Modifier.semantics { contentDescription="Einstellungen" }) {
                        Glyph(Symbol.Settings,19.dp)
                    }
                }
            }
        }
    }
}
