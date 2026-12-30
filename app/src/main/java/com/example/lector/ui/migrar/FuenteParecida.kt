package com.example.lector.ui.migrar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.lector.Almacen
import com.example.lector.ModoContenido
import com.example.lector.ext.ExtManager
import com.example.lector.ext.Fase
import com.example.lector.ext.FuenteUI
import com.example.lector.ext.MangaFuente
import com.example.lector.ext.Parecidas
import com.example.lector.ext.nombreIdioma
import com.example.lector.ui.EstadoBusqueda
import com.example.lector.ui.FilaResultados
import com.example.lector.ui.FuentesOmitidas
import com.example.lector.ui.IconoExt
import com.example.lector.ui.IndicadorCarga
import com.example.lector.ui.LText
import com.example.lector.ui.LectorColors
import com.example.lector.ui.LectorType
import com.example.lector.ui.PillButton
import com.example.lector.ui.SuaveShape
import com.example.lector.ui.rememberResultadosGlobales
import com.example.lector.ui.tituloComparable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Cuántas parecidas se prueban solas, de una en una, antes de dejarlo. */
private const val PRUEBAS = 3

/**
 * La fuente de un manga ya no existe: qué otra, instalada o de tus listados, se le parece más por el nombre, y si está
 * instalada, el manga buscado en ella. «No es» la descarta para todos los mangas de esa fuente y pasa a la siguiente.
 *
 * Comparar nombres son milisegundos, en segundo plano y sin internet. Buscar es una sola petición a una sola fuente, con la
 * pantalla delante; solo si el manga no está se prueba la siguiente, hasta [PRUEBAS]. No se instala ni se migra nada solo.
 */
@Composable
fun FuenteParecida(ext: ExtManager, almacen: Almacen, fuenteId: Long, titulo: String, alElegir: (FuenteUI, MangaFuente) -> Unit) {
    val vieja = ext.nombres.de(fuenteId) ?: return
    val ctx = LocalContext.current
    remember { FuentesOmitidas.iniciar(ctx.applicationContext) }
    val version = ext.sustitutasVersion
    val instaladas = ext.fuentes
    val disponibles = ext.disponibles
    val candidatas by produceState<List<Parecidas.Candidata>?>(null, fuenteId, version, instaladas, disponibles, ext.idiomas, ext.mostrarNsfw) {
        value = withContext(Dispatchers.Default) {
            // Una fuente que cerró la app al buscar en ella no se prueba sola.
            val omitidas = FuentesOmitidas.omitidas
            Parecidas.buscar(
                vieja.nombre, vieja.lang, instaladas.filter { it.id !in omitidas && ext.activa(it.id) }, disponibles,
                ext.noSonSustitutas(fuenteId), ext.sustitutaDe(fuenteId), PRUEBAS,
            ) { lang, nsfw -> (lang == vieja.lang || ext.idiomaActivo(lang)) && ModoContenido.verNsfw(nsfw, ext.mostrarNsfw) }
        }
    }
    val lista = candidatas ?: return
    // Va con la lista: al cambiar (elegiste una, descartaste otra, se instaló) se empieza por la primera; lo ya buscado está en memoria.
    var turno by remember(lista) { mutableIntStateOf(0) }
    val c = lista.getOrNull(turno)
    val hayDescartadas = remember(version) { ext.noSonSustitutas(fuenteId).isNotEmpty() }

    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(SuaveShape(16.dp)).background(LectorColors.Card)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (c == null) {
                LText(
                    if (lista.isEmpty()) "Ninguna otra fuente se parece a «${vieja.nombre}»" else "No está en las que se parecen a «${vieja.nombre}»",
                    LectorType.Body, maxLines = 3,
                )
                LText(
                    (if (lista.isEmpty()) "" else "Se buscó en ${lista.joinToString { it.nombre }}. ") + "Con el botón de abajo puedes buscarlo en tus demás fuentes.",
                    LectorType.Label, Modifier.padding(top = 2.dp), color = LectorColors.Muted, maxLines = 4,
                )
                if (hayDescartadas) {
                    Spacer(Modifier.height(10.dp))
                    PillButton("Volver a sugerir", Icons.Rounded.Refresh, { ext.olvidarDescartadas(fuenteId) })
                }
                return@Column
            }
            val elegida = ext.sustitutaDe(fuenteId) == c.id
            LText(
                when {
                    elegida -> "Elegiste esta en lugar de «${vieja.nombre}»"
                    c.parecido >= Parecidas.CASI_IGUAL -> "Parece la misma que «${vieja.nombre}»"
                    else -> "La que más se parece a «${vieja.nombre}»"
                },
                LectorType.Label, color = LectorColors.Muted, maxLines = 2,
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconoExt(c.pkg, c.disponible?.iconoUrl, Modifier.size(40.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    LText("${c.nombre} (${nombreIdioma(c.lang)})", LectorType.Body, maxLines = 2)
                    LText(
                        c.disponible?.let { "No instalada · está en tu listado @${it.repoSigla}" } ?: "Instalada",
                        LectorType.Label, Modifier.padding(top = 2.dp), color = LectorColors.Muted, maxLines = 2,
                    )
                }
            }
            val pr = ext.progreso[c.pkg]
            if (pr?.fase == Fase.ERROR) LText(pr.error ?: "No se pudo instalar", LectorType.Label, Modifier.padding(top = 6.dp), color = LectorColors.Error, maxLines = 3)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val d = c.disponible
                val puesta = d?.let { x -> ext.instaladas.firstOrNull { it.pkg == x.pkg } }
                when {
                    pr != null && pr.fase != Fase.ERROR -> IndicadorCarga(Modifier.size(22.dp), strokeWidth = 2.dp, estado = null)
                    puesta != null && !puesta.confiable -> PillButton("Confiar", Icons.Rounded.Check, { ext.confiar(puesta) })
                    d != null && puesta == null -> PillButton("Instalar y buscar", Icons.Rounded.Add, { ext.instalar(d) })
                    d == null && !elegida -> PillButton("Sí, es esta", Icons.Rounded.Check, { ext.elegirSustituta(fuenteId, c.id) })
                }
                PillButton("No es", Icons.Rounded.Close, { ext.descartarSustituta(fuenteId, c.pkg, c.id) })
            }
        }
        val f = c?.instalada
        if (f != null && titulo.isNotBlank()) {
            val sola = remember(f) { listOf(f) }
            val e = rememberResultadosGlobales(sola, titulo)[f.id] ?: EstadoBusqueda.Cargando
            LaunchedEffect(f.id, e) {
                // No está (o la web no contesta): se prueba la siguiente. Si la siguiente no está instalada, se queda ofreciéndola.
                if (e !is EstadoBusqueda.Cargando && !(e is EstadoBusqueda.Hecho && estaEntre(titulo, e.mangas))) turno++
            }
            val claves = remember(almacen.version) { almacen.clavesEnLinea() }
            Spacer(Modifier.height(10.dp))
            FilaResultados(f, e, claves, destacar = titulo, onManga = { m -> alElegir(f, m) }, onLargo = {})
        }
    }
}

/** ¿Alguno de [mangas] es, por el título, el que se busca? */
internal fun estaEntre(titulo: String, mangas: List<MangaFuente>): Boolean {
    val t = tituloComparable(titulo)
    return mangas.any { m ->
        val o = tituloComparable(m.titulo)
        o == t || Parecidas.similitud(t, o) >= 0.75f || (minOf(t.length, o.length) >= 6 && (o.startsWith(t) || t.startsWith(o)))
    }
}
