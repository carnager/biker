package de.carnager.biker

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.ArrayRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.core.content.edit
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// Everything the rider reads or hears comes from res/values*/strings.xml.
// A new language is a new values-xx folder; the build finds it by itself.
internal interface Texts {
    fun text(id:Int):String
    fun amount(id:Int,n:Int):String
    fun list(id:Int):List<String>
}

private class AppTexts(private val resources:Resources):Texts {
    override fun text(id:Int)=resources.getString(id)
    override fun amount(id:Int,n:Int)=resources.getQuantityText(id,n).toString()
    override fun list(id:Int)=resources.getStringArray(id).toList()
}

internal object Lang {
    private class State(val texts:Texts,region:Locale?) {
        val tag=texts.text(R.string.language)
        // Keep the regional format, such as en-GB, only if it fits the texts.
        val locale:Locale=region?.takeIf { it.language==tag } ?: Locale.forLanguageTag(tag)
    }
    @Volatile private var state:State?=null
    @Volatile var hours24=true
        private set
    private val current get()=checkNotNull(state) { "Lang.use is missing" }
    val texts get()=current.texts
    val tag get()=current.tag
    val locale get()=current.locale

    fun use(texts:Texts,region:Locale?=null) { state=State(texts,region) }

    fun use(context:Context) {
        val local=wrap(context)
        use(AppTexts(local.resources),local.resources.configuration.locales[0])
        hours24=android.text.format.DateFormat.is24HourFormat(local)
    }

    // Android 13 stores the choice and shows it in its own settings, too.
    private fun Context.store()=getSharedPreferences("navigation",Context.MODE_PRIVATE)
    fun chosen(context:Context):String = if(Build.VERSION.SDK_INT>=33)
        context.getSystemService(LocaleManager::class.java).applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language.orEmpty()
        else context.store().getString("language","").orEmpty()

    // An empty tag follows the phone. Returns whether the caller must restart its screen.
    fun choose(context:Context,tag:String):Boolean {
        if(Build.VERSION.SDK_INT>=33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales=LocaleList.forLanguageTags(tag)
            return false
        }
        context.store().edit { putString("language",tag) }
        use(context.applicationContext)
        return true
    }

    fun wrap(base:Context):Context {
        if(Build.VERSION.SDK_INT>=33) return base
        val tag=chosen(base).ifEmpty { return base }
        return base.createConfigurationContext(Configuration(base.resources.configuration).apply {
            setLocales(LocaleList.forLanguageTags(tag))
        })
    }

    val available get()=BuildConfig.LANGUAGES.split(',')
    fun nameOf(tag:String):String = Locale.forLanguageTag(tag).let { own -> own.getDisplayLanguage(own).replaceFirstChar { it.titlecase(own) } }
}

internal fun str(@StringRes id:Int,vararg args:Any?):String {
    val text=Lang.texts.text(id)
    return if(args.isEmpty()) text else String.format(Lang.locale,text,*args)
}
// The amount picks the form and is the first argument.
internal fun count(@PluralsRes id:Int,n:Int,vararg args:Any?):String =
    String.format(Lang.locale,Lang.texts.amount(id,n),n,*args)
internal fun words(@ArrayRes id:Int):List<String> = Lang.texts.list(id)

internal fun decimal(value:Double,digits:Int=1)=String.format(Lang.locale,"%.${digits}f",value)
internal fun clock(time:LocalTime):String =
    time.format(DateTimeFormatter.ofPattern(if(Lang.hours24) "HH:mm" else "h:mm a",Lang.locale))

// Map tiles carry place names in many languages. The style asks for German ones.
private val germanName=Regex("""\[\s*"get",\s*"name:de"\s*]""")
internal fun mapLanguage(style:String,tag:String=Lang.tag)=if(tag=="de") style else
    germanName.replace(style) { listOf(tag,"en").distinct().joinToString(",") { "[\"get\",\"name:$it\"]" } }

// Texts must be ready before any service starts, with or without a screen.
class BikerApp:Application() {
    override fun onCreate() {
        super.onCreate()
        Lang.use(this)
    }
    override fun onConfigurationChanged(newConfig:Configuration) {
        super.onConfigurationChanged(newConfig)
        Lang.use(this)
    }
}

// Names of places that have none of their own. They are saved with bookmarks and
// routes, so these keys never change. Only what the rider sees is translated.
internal const val MAP_POINT="Kartenpunkt"
internal const val MY_LOCATION="Mein Standort"
internal const val ROUND_TRIP="Rundtour"
internal const val ORIGIN="Ausgangspunkt"
internal const val CLOSURE="Sperre"
internal const val DETOUR="Umleitung"

internal fun shownName(name:String)=when(name) {
    MAP_POINT -> str(R.string.map_point)
    MY_LOCATION -> str(R.string.my_location)
    ROUND_TRIP -> str(R.string.round_trip)
    ORIGIN -> str(R.string.starting_point)
    ROUTE_POINT -> str(R.string.shaping_point)
    CLOSURE -> str(R.string.closure)
    DETOUR -> str(R.string.detour)
    else -> name
}
internal val Place.title get()=shownName(name)

// What the address search was opened for.
enum class Field(@param:StringRes private val heading:Int) {
    START(R.string.choose_start), END(R.string.choose_destination), STOP(R.string.choose_stop),
    BOOKMARK(R.string.choose_bookmark), HOME(R.string.choose_home), WORK(R.string.choose_work);
    val title get()=str(heading)
    val slot get()=when(this) { HOME -> Shortcut.HOME; WORK -> Shortcut.WORK; else -> null }
}
