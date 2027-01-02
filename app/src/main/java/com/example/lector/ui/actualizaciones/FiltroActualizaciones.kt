// y app/src/main/java/eu/kanade/tachiyomi/ui/updates/UpdatesScreenModel.kt (applyFilters), adaptado a Shiori.
package com.example.lector.ui.actualizaciones

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.lector.ActualizacionCap
import com.example.lector.Almacen
import com.example.lector.Tri
import com.example.lector.ext.ExtManager
import com.example.lector.ui.FilaSwitch
import com.example.lector.ui.HojaLector
import com.example.lector.ui.LText
import com.example.lector.ui.LectorType
import com.example.lector.ui.ListaFilas

/**
 * Filtros de la pestaña Actualizaciones (como UpdatesPreferences de Komikku): descargados, no leídos, empezados y
 * marcados en tres estados, más fuentes ocultas y agrupar por manga. Se guardan en preferencias.
 */
object FiltrosActualizaciones {
    private var prefs: android.content.SharedPreferences? = null

    var descargados by mutableStateOf(Tri.IGNORAR); private set
    var noLeidos by mutableStateOf(Tri.IGNORAR); private set
    var empezados by mutableStateOf(Tri.IGNORAR); private set
    var marcados by mutableStateOf(Tri.IGNORAR); private set
    var fuentesOcultas by mutableStateOf(emptySet<Long>()); private set
    var agrupar by mutableStateOf(true); private set

    fun iniciar(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("actualizaciones_ui", Context.MODE_PRIVATE)
        prefs = p
        fun tri(k: String) = runCatching { Tri.valueOf(p.getString(k, null) ?: "IGNORAR") }.getOrDefault(Tri.IGNORAR)
        descargados = tri("descargados"); noLeidos = tri("no_leidos"); empezados = tri("empezados"); marcados = tri("marcados")
        fuentesOcultas = p.getStringSet("fuentes_ocultas", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        agrupar = p.getBoolean("agrupar", true)
    }

    /** Vuelve a leer lo guardado (tras restaurar una copia). */
    fun recargar(ctx: Context) { prefs = null; iniciar(ctx) }

    val hayFiltros: Boolean
        get() = descargados != Tri.IGNORAR || noLeidos != Tri.IGNORAR || empezados != Tri.IGNORAR ||
            marcados != Tri.IGNORAR || fuentesOcultas.isNotEmpty()

    fun fijarDescargados(t: Tri) { descargados = t; prefs?.edit()?.putString("descargados", t.name)?.apply() }
    fun fijarNoLeidos(t: Tri) { noLeidos = t; prefs?.edit()?.putString("no_leidos", t.name)?.apply() }
    fun fijarEmpezados(t: Tri) { empezados = t; prefs?.edit()?.putString("empezados", t.name)?.apply() }
    fun fijarMarcados(t: Tri) { marcados = t; prefs?.edit()?.putString("marcados", t.name)?.apply() }
    fun fijarAgrupar(v: Boolean) { agrupar = v; prefs?.edit()?.putBoolean("agrupar", v)?.apply() }
    fun alternarFuente(id: Long) {
        fuentesOcultas = if (id in fuentesOcultas) fuentesOcultas - id else fuentesOcultas + id
        prefs?.edit()?.putStringSet("fuentes_ocultas", fuentesOcultas.map { it.toString() }.toSet())?.apply()
    }

    fun limpiar() {
        fijarDescargados(Tri.IGNORAR); fijarNoLeidos(Tri.IGNORAR); fijarEmpezados(Tri.IGNORAR); fijarMarcados(Tri.IGNORAR)
        fuentesOcultas = emptySet(); prefs?.edit()?.remove("fuentes_ocultas")?.apply()
    }

    /** Como `applyFilters` de UpdatesScreenModel: cada filtro deja pasar según su estado de tres valores. */
    fun aplicar(lista: List<ActualizacionCap>, almacen: Almacen, ext: ExtManager): List<ActualizacionCap> {
        if (!hayFiltros) return lista
        return lista.filter { a ->
            a.fuenteId !in fuentesOcultas &&
                noLeidos.deja(!ext.esLeido(a.fuenteId, a.urlManga, a.capUrl)) &&
                marcados.deja(ext.esMarcado(a.fuenteId, a.urlManga, a.capUrl)) &&
                empezados.deja(!ext.esLeido(a.fuenteId, a.urlManga, a.capUrl) && ext.paginaDe(a.fuenteId, a.urlManga, a.capUrl) > 0) &&
                (descargados == Tri.IGNORAR || descargados.deja(almacen.estaDescargado(a.fuenteId, a.urlManga, a.capUrl)))
        }
    }
}

/** De qué fuentes se ven las novedades. Lo demás se filtra en el menú. */
@Composable
fun HojaFuentesNovedades(lista: List<ActualizacionCap>, ext: ExtManager, onCerrar: () -> Unit) {
    val f = FiltrosActualizaciones
    val fuentes = remember(lista, f.fuentesOcultas) { (lista.map { it.fuenteId }.distinct() + f.fuentesOcultas).distinct() }
    val nombres = remember(fuentes, ext.fuentes, ext.nombres.version) { fuentes.associateWith { id -> ext.nombreDe(id) } }
    HojaLector(onCerrar) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            LText("Fuentes", LectorType.Hero, Modifier.padding(start = 24.dp, bottom = 10.dp))
            ListaFilas { fuentes.forEach { id -> FilaSwitch(nombres[id].orEmpty(), null, id !in f.fuentesOcultas) { f.alternarFuente(id) } } }
        }
    }
}
