package de.carnager.biker

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

// A readable file the rider stores wherever they like. Tours are exported as GPX instead.
internal object Backup {
    private val stores=listOf("places","library","navigation","pace","route-learning")

    fun write(context:Context):String {
        val root=JSONObject().put("biker",1)
        for(name in stores) {
            val values=JSONObject()
            for((key,value) in context.getSharedPreferences(name,0).all) if(value!=null)
                values.put(key,JSONArray().put(type(value)).put(if(value is Float) value.toDouble() else value))
            root.put(name,values)
        }
        return root.toString(1)
    }

    private fun type(value:Any)=when(value) {
        is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; else -> "s"
    }

    // Validate everything before touching a single stored value.
    internal fun parse(text:String):Map<String,Map<String,Any>> {
        val root=JSONObject(text)
        require(root.getInt("biker")==1)
        return stores.filter(root::has).associateWith { name ->
            val values=root.getJSONObject(name)
            values.keys().asSequence().associateWith { key ->
                val row=values.getJSONArray(key)
                when(row.getString(0)) {
                    "b" -> row.getBoolean(1); "i" -> row.getInt(1); "l" -> row.getLong(1)
                    "f" -> row.getDouble(1).toFloat(); "s" -> row.getString(1)
                    else -> throw IllegalArgumentException(key)
                }
            }
        }
    }

    // Merge places. For everything else the backup wins.
    fun restore(context:Context,text:String) {
        val data=parse(text)
        for((name,values) in data) context.getSharedPreferences(name,0).edit(commit=true) {
            if(name!="places") clear()
            for((key,value) in values) when(value) {
                is Boolean -> putBoolean(key,value); is Int -> putInt(key,value); is Long -> putLong(key,value)
                is Float -> putFloat(key,value); is String -> putString(key,value)
            }
        }
    }
}
