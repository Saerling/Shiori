package com.example.lector

import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import org.json.JSONArray
import org.json.JSONObject

/*
 * Ajustes guardados en SharedPreferences que además son "estado de Compose": al cambiarlos, las pantallas que los
 * leen se repintan solas. Se usan como `var algo by prefBool(prefs, "clave", false)`.
 * Sustituyen al patrón repetido `var x by mutableStateOf(...); fun elegirX(v) { x = v; prefs.edit()... }`.
 */

private class PrefDelegado<T>(
    private val leer: () -> T,
    private val guardar: (T) -> Unit,
) : ReadWriteProperty<Any?, T> {
    private val estado = mutableStateOf(leer())
    override fun getValue(thisRef: Any?, property: KProperty<*>): T = estado.value
    override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        if (estado.value == value) return
        estado.value = value
        guardar(value)
    }
    fun releer() { estado.value = leer() }
}

/** Los ajustes vivos de cada archivo de preferencias, para volver a leerlos cuando se escriben por fuera (restaurar una copia). */
object AjustesVivos {
    private val porArchivo = HashMap<SharedPreferences, MutableList<() -> Unit>>()
    internal fun apuntar(p: SharedPreferences, releer: () -> Unit) { synchronized(porArchivo) { porArchivo.getOrPut(p) { ArrayList() }.add(releer) } }
    fun releer(p: SharedPreferences) { synchronized(porArchivo) { porArchivo[p]?.toList() }?.forEach { it() } }
}

private fun <T> delegado(p: SharedPreferences, leer: () -> T, guardar: (T) -> Unit): ReadWriteProperty<Any?, T> =
    PrefDelegado(leer, guardar).also { d -> AjustesVivos.apuntar(p) { d.releer() } }

fun prefBool(p: SharedPreferences, clave: String, defecto: Boolean): ReadWriteProperty<Any?, Boolean> =
    delegado(p, { p.getBoolean(clave, defecto) }) { p.edit().putBoolean(clave, it).apply() }

fun prefInt(p: SharedPreferences, clave: String, defecto: Int): ReadWriteProperty<Any?, Int> =
    delegado(p, { p.getInt(clave, defecto) }) { p.edit().putInt(clave, it).apply() }

fun prefLong(p: SharedPreferences, clave: String, defecto: Long): ReadWriteProperty<Any?, Long> =
    delegado(p, { p.getLong(clave, defecto) }) { p.edit().putLong(clave, it).apply() }

fun prefFloat(p: SharedPreferences, clave: String, defecto: Float): ReadWriteProperty<Any?, Float> =
    delegado(p, { p.getFloat(clave, defecto) }) { p.edit().putFloat(clave, it).apply() }

fun prefString(p: SharedPreferences, clave: String, defecto: String): ReadWriteProperty<Any?, String> =
    delegado(p, { p.getString(clave, defecto) ?: defecto }) { p.edit().putString(clave, it).apply() }

inline fun <reified T : Enum<T>> prefEnum(p: SharedPreferences, clave: String, defecto: T): ReadWriteProperty<Any?, T> {
    val valores = enumValues<T>()
    return prefEnumCon(p, { p.getString(clave, null)?.let { n -> valores.firstOrNull { it.name == n } } ?: defecto }) { p.edit().putString(clave, it.name).apply() }
}

fun <T> prefEnumCon(p: SharedPreferences, leer: () -> T, guardar: (T) -> Unit): ReadWriteProperty<Any?, T> = delegado(p, leer, guardar)

// ---- Preferencias dentro de una copia de seguridad: cada valor con su tipo ({"t":"b","v":true}) ----

/** null si el valor no se puede guardar. */
internal fun valorAJson(v: Any?): JSONObject? = when (v) {
    is Boolean -> JSONObject().put("t", "b").put("v", v)
    is Int -> JSONObject().put("t", "i").put("v", v)
    is Long -> JSONObject().put("t", "l").put("v", v)
    is Float -> if (v.isFinite()) JSONObject().put("t", "f").put("v", v.toDouble()) else null
    is String -> JSONObject().put("t", "s").put("v", v)
    is Set<*> -> JSONObject().put("t", "c").put("v", JSONArray(v.toList()))
    else -> null
}

internal fun SharedPreferences.aJson(vale: (String) -> Boolean): JSONObject = JSONObject().also { o ->
    all.forEach { (k, v) -> if (vale(k)) valorAJson(v)?.let { o.put(k, it) } }
}

/** Lo contrario de [aJson]: solo escribe las claves que [vale] acepta (una copia ajena no puede meter otras). */
internal fun SharedPreferences.desdeJson(o: JSONObject, vale: (String) -> Boolean) {
    val e = edit()
    for (k in o.keys()) {
        if (!vale(k)) continue
        val x = o.optJSONObject(k) ?: continue
        if (!x.has("v")) continue
        when (x.optString("t")) {
            "b" -> e.putBoolean(k, x.optBoolean("v"))
            "i" -> e.putInt(k, x.optInt("v"))
            "l" -> e.putLong(k, x.optLong("v"))
            "f" -> e.putFloat(k, x.optDouble("v").toFloat())
            "s" -> e.putString(k, x.optString("v"))
            "c" -> x.optJSONArray("v")?.let { a -> e.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
        }
    }
    e.apply()
}

/** Estado de tres valores de los filtros (como las casillas de Komikku): ignorar, incluir o excluir. */
enum class Tri { IGNORAR, INCLUIR, EXCLUIR;
    fun siguiente(): Tri = when (this) { IGNORAR -> INCLUIR; INCLUIR -> EXCLUIR; EXCLUIR -> IGNORAR }
    /** ¿Pasa el filtro un elemento que cumple (o no) la condición? */
    fun deja(cumple: Boolean): Boolean = when (this) { IGNORAR -> true; INCLUIR -> cumple; EXCLUIR -> !cumple }
}
