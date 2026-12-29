package com.example.lector.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList

/**
 * Panel de filtros de búsqueda de una fuente. Port de SourceFilterDialog de Komikku: cada filtro de la
 * extensión (Header, Separator, CheckBox, TriState, Text, Select, Sort, Group) se edita EN SITIO cambiando su
 * `state`, y la misma lista editada es la que se manda a la búsqueda. Lo que no se porta: las búsquedas guardadas.
 */
@Composable
fun PanelFiltros(filtros: FilterList, onReset: () -> Unit, onFiltrar: () -> Unit, onCerrar: () -> Unit, onMasReciente: (() -> Unit)? = null) {
    // Los filtros no son estado de Compose: este contador obliga a repintar las filas tras cada cambio.
    var tick by remember { mutableIntStateOf(0) }
    // Se editan los mismos objetos con los que se está buscando: al cancelar vuelven a como estaban al abrir, también si por el
    // camino se tocó «Restablecer», que trae una lista nueva.
    val original = remember { filtros }
    val antes = remember { FiltrosTexto.guardar(filtros) }
    val cancelar = {
        FiltrosTexto.aplicar(original, antes)
        if (filtros !== original) FiltrosTexto.aplicar(filtros, antes)
        onCerrar()
    }
    Dialog(onDismissRequest = cancelar, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().fondoPantalla().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onReset(); tick++ }) { Text("Restablecer") }
                if (onMasReciente != null) TextButton(onClick = onMasReciente) { Text("Más reciente") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = cancelar) { Text("Cancelar") }
                Spacer(Modifier.width(4.dp))
                Button(onClick = { onFiltrar(); onCerrar() }) { Text("Filtrar") }
            }
            Divisor()
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(filtros.toList(), key = { i, _ -> i }) { _, filtro -> FilaFiltro(filtro, tick) { tick++ } }
            }
        }
    }
}

@Composable
private fun FilaFiltro(filtro: Filter<*>, tick: Int, alCambiar: () -> Unit) {
    when (filtro) {
        is Filter.Header -> TituloSeccion(filtro.name)
        is Filter.Separator -> Divisor()
        is Filter.CheckBox -> FilaCasilla(filtro.name, if (filtro.state) ToggleableState.On else ToggleableState.Off) {
            filtro.state = !filtro.state
            alCambiar()
        }
        is Filter.TriState -> FilaCasilla(
            filtro.name,
            when (filtro.state) {
                Filter.TriState.STATE_INCLUDE -> ToggleableState.On
                Filter.TriState.STATE_EXCLUDE -> ToggleableState.Indeterminate
                else -> ToggleableState.Off
            },
        ) {
            // Ignorar → incluir → excluir → ignorar (como en Komikku).
            filtro.state = when (filtro.state) {
                Filter.TriState.STATE_IGNORE -> Filter.TriState.STATE_INCLUDE
                Filter.TriState.STATE_INCLUDE -> Filter.TriState.STATE_EXCLUDE
                else -> Filter.TriState.STATE_IGNORE
            }
            alCambiar()
        }
        is Filter.Text -> {
            var texto by remember(filtro) { mutableStateOf(filtro.state) }
            CampoTextoShiori(
                value = texto,
                onValueChange = { texto = it; filtro.state = it },
                label = { Text(filtro.name) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
            )
        }
        is Filter.Select<*> -> FilaSeleccion(filtro, alCambiar)
        is Filter.Sort -> Plegable(
            filtro.name,
            filtro.state?.let { st -> filtro.values.getOrNull(st.index)?.let { "$it · " + if (st.ascending) "ascendente" else "descendente" } },
        ) {
            filtro.values.forEachIndexed { i, nombre ->
                val actual = filtro.state?.takeIf { it.index == i }
                Row(
                    Modifier.fillMaxWidth().clickable {
                        val ascendente = if (actual != null) !actual.ascending else (filtro.state?.ascending ?: true)
                        filtro.state = Filter.Sort.Selection(i, ascendente)
                        alCambiar()
                    }.padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LText(
                        nombre, LectorType.Body, Modifier.weight(1f),
                        color = if (actual != null) MaterialTheme.colorScheme.primary else LectorColors.Text,
                    )
                    if (actual != null) androidx.compose.material3.Icon(
                        if (actual.ascending) Iconos.Arriba
                        else Iconos.Abajo,
                        if (actual.ascending) "Ascendente" else "Descendente", tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        is Filter.Group<*> -> {
            val hijos = filtro.state.filterIsInstance<Filter<*>>()
            val incl = hijos.count { (it is Filter.CheckBox && it.state) || (it is Filter.TriState && it.state == Filter.TriState.STATE_INCLUDE) }
            val excl = hijos.count { it is Filter.TriState && it.state == Filter.TriState.STATE_EXCLUDE }
            val resumen = listOfNotNull(incl.takeIf { it > 0 }?.let { plural(it, "incluido", "incluidos") }, excl.takeIf { it > 0 }?.let { plural(it, "excluido", "excluidos") })
                .joinToString(" · ").ifBlank { null }
            Plegable(filtro.name, resumen) {
                // Géneros y etiquetas como fichas (tocar: incluir → excluir → nada), mucho más fácil de recorrer
                // que una lista larga de casillas. Si el grupo mezcla otros tipos, se pinta como lista.
                if (hijos.isNotEmpty() && hijos.all { it is Filter.CheckBox || it is Filter.TriState }) FichasFiltro(hijos, tick, alCambiar)
                else Column { hijos.forEach { hijo -> FilaFiltro(hijo, tick, alCambiar) } }
            }
        }
        // Etiquetas con autocompletado (solo extensiones de TachiyomiSY): se escriben separadas por comas.
        is Filter.AutoComplete -> {
            var texto by remember(filtro) { mutableStateOf(filtro.state.joinToString(", ")) }
            CampoTextoShiori(
                value = texto,
                onValueChange = { nuevo ->
                    texto = nuevo
                    filtro.state = nuevo.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                },
                label = { Text(filtro.name) },
                placeholder = { Text(filtro.hint) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun FilaCasilla(etiqueta: String, estado: ToggleableState, alPulsar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TriStateCheckbox(state = estado, onClick = null)
        Spacer(Modifier.width(12.dp))
        LText(etiqueta, LectorType.Body)
    }
}

@Composable
private fun FilaSeleccion(filtro: Filter.Select<*>, alCambiar: () -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    val opciones = filtro.values.map { it.toString() }
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        LText(filtro.name, LectorType.Body, Modifier.weight(1f))
        Box {
            TextButton(onClick = { abierto = true }) { Text(opciones.getOrElse(filtro.state) { "" } + " ▾") }
            MenuShiori(expanded = abierto, onDismissRequest = { abierto = false }) {
                opciones.forEachIndexed { i, opcion ->
                    DropdownMenuItem(
                        text = { Text(opcion) },
                        onClick = { filtro.state = i; abierto = false; alCambiar() },
                    )
                }
            }
        }
    }
}

/**
 * Grupo que se abre y se cierra pulsando su título (como CollapsibleBox de Komikku, cerrado al empezar).
 * Debajo del título, lo elegido dentro ([resumen]), para no tener que abrirlo para saberlo.
 */
@Composable
private fun Plegable(titulo: String, resumen: String? = null, contenido: @Composable () -> Unit) {
    var abierto by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) } // sigue abierto al salir de la pantalla y volver
    val giro by androidx.compose.animation.core.animateFloatAsState(if (abierto) 180f else 0f, label = "chevron")
    Row(
        Modifier.fillMaxWidth().clickable { abierto = !abierto }.padding(start = 24.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            LText(titulo, LectorType.Body.copy(fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium))
            if (resumen != null) LText(resumen, LectorType.Label, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        }
        androidx.compose.material3.Icon(
            Iconos.Abajo, if (abierto) "Cerrar" else "Abrir",
            Modifier.graphicsLayer { rotationZ = giro }, tint = LectorColors.Muted,
        )
    }
    androidx.compose.animation.AnimatedVisibility(abierto) { Column { contenido() } }
}

/** Casillas y triestados de un grupo como fichas que se reparten en varias filas. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FichasFiltro(hijos: List<Filter<*>>, tick: Int, alCambiar: () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        hijos.forEach { h ->
            // tick: obliga a repintar tras «Restablecer» (los filtros no son estado de Compose).
            var v by remember(h, tick) {
                mutableIntStateOf(
                    when (h) {
                        is Filter.CheckBox -> if (h.state) 1 else 0
                        is Filter.TriState -> when (h.state) { Filter.TriState.STATE_INCLUDE -> 1; Filter.TriState.STATE_EXCLUDE -> 2; else -> 0 }
                        else -> 0
                    },
                )
            }
            val acento = MaterialTheme.colorScheme.primary
            val forma = SuaveShape(12.dp)
            val fondo = when (v) { 1 -> acento; 2 -> LectorColors.CardHigh; else -> androidx.compose.ui.graphics.Color.Transparent }
            val tinta = when (v) { 1 -> textoSobre(acento); 2 -> LectorColors.Muted; else -> LectorColors.Text }
            Row(
                Modifier.clip(forma).background(fondo)
                    .then(if (v == 0) Modifier.border(1.dp, LectorColors.Linea, forma) else Modifier)
                    .clickable {
                        when (h) {
                            is Filter.CheckBox -> { h.state = !h.state; v = if (h.state) 1 else 0 }
                            is Filter.TriState -> {
                                h.state = when (h.state) {
                                    Filter.TriState.STATE_IGNORE -> Filter.TriState.STATE_INCLUDE
                                    Filter.TriState.STATE_INCLUDE -> Filter.TriState.STATE_EXCLUDE
                                    else -> Filter.TriState.STATE_IGNORE
                                }
                                v = when (h.state) { Filter.TriState.STATE_INCLUDE -> 1; Filter.TriState.STATE_EXCLUDE -> 2; else -> 0 }
                            }
                            else -> {}
                        }
                        alCambiar()
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (v == 2) LText("–", LectorType.Label, color = tinta)
                if (v == 2) Spacer(Modifier.width(4.dp))
                LText(
                    h.name, LectorType.Label.copy(
                        fontSize = 13.sp,
                        textDecoration = if (v == 2) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    ),
                    color = tinta, maxLines = 1,
                )
            }
        }
    }
}

private fun textoSobre(c: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color =
    if (c.luminance() > 0.4f) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White

/**
 * Filtros de una fuente ↔ texto (para las búsquedas guardadas, como Komikku): se guarda el estado de cada filtro por
 * su posición y se vuelve a poner sobre una lista nueva de la misma fuente (si cambió, lo que no encaje se ignora).
 */
object FiltrosTexto {
    fun guardar(l: FilterList): String = org.json.JSONArray().also { a -> l.forEach { a.put(estado(it)) } }.toString()

    private fun estado(f: Filter<*>): Any = when (f) {
        is Filter.Select<*> -> f.state
        is Filter.Text -> f.state
        is Filter.CheckBox -> f.state
        is Filter.TriState -> f.state
        is Filter.Sort -> f.state?.let { org.json.JSONArray().put(it.index).put(it.ascending) } ?: org.json.JSONObject.NULL
        is Filter.AutoComplete -> org.json.JSONArray(f.state)
        is Filter.Group<*> -> org.json.JSONArray().also { a -> f.state.forEach { h -> a.put((h as? Filter<*>)?.let { estado(it) } ?: org.json.JSONObject.NULL) } }
        else -> org.json.JSONObject.NULL
    }

    fun aplicar(l: FilterList, texto: String): FilterList {
        val a = runCatching { org.json.JSONArray(texto) }.getOrNull() ?: return l
        l.forEachIndexed { i, f -> if (i < a.length()) poner(f, a.opt(i)) }
        return l
    }

    @Suppress("UNCHECKED_CAST")
    private fun poner(f: Filter<*>, v: Any?) {
        runCatching {
            when (f) {
                is Filter.Select<*> -> (v as? Int)?.takeIf { it in f.values.indices }?.let { f.state = it }
                is Filter.Text -> (v as? String)?.let { f.state = it }
                is Filter.CheckBox -> (v as? Boolean)?.let { f.state = it }
                is Filter.TriState -> (v as? Int)?.let { f.state = it }
                is Filter.Sort -> v.also {
                    if (v === org.json.JSONObject.NULL) f.state = null
                    else (v as? org.json.JSONArray)?.let { f.state = Filter.Sort.Selection(it.getInt(0), it.getBoolean(1)) }
                }
                is Filter.AutoComplete -> (v as? org.json.JSONArray)?.let { a -> f.state = (0 until a.length()).map { a.getString(it) } }
                is Filter.Group<*> -> (v as? org.json.JSONArray)?.let { a ->
                    f.state.forEachIndexed { i, h -> if (i < a.length()) (h as? Filter<*>)?.let { poner(it, a.opt(i)) } }
                }
                else -> Unit
            }
        }
    }

    /**
     * «Más reciente»: pone el orden de la fuente en su opción de fecha/actualización (descendente). false si la
     * fuente no tiene un orden así (entonces se usa su sección de recientes).
     */
    fun ponerMasReciente(l: FilterList): Boolean {
        val clave = Regex("(?i)recien|reciente|latest|update|actualiz|new|nuev|fecha|date|añadid|added|last")
        for (f in l) {
            if (f is Filter.Sort) {
                val i = f.values.indexOfFirst { clave.containsMatchIn(it) }
                if (i >= 0) { f.state = Filter.Sort.Selection(i, false); return true }
            }
            if (f is Filter.Select<*> && Regex("(?i)orden|sort|order").containsMatchIn(f.name)) {
                val i = f.values.indexOfFirst { clave.containsMatchIn(it.toString()) }
                if (i >= 0) { f.state = i; return true }
            }
        }
        return false
    }
}
