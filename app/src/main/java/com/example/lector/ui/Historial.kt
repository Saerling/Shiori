package com.example.lector.ui

import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.example.lector.progresoDe
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import com.example.lector.ui.ListaPiezas as LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.EntradaHistorial
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

// Una fila del historial: un cómic local o un manga leído online.
private sealed class ItemHistorial {
    abstract val tiempo: Long
    abstract val clave: String
    abstract val titulo: String

    class Local(val comic: Comic) : ItemHistorial() {
        override val tiempo get() = comic.leido
        override val clave get() = "c_${comic.id}"
        override val titulo get() = comic.titulo
    }

    class EnLinea(val entrada: EntradaHistorial, val comic: Comic?) : ItemHistorial() {
        override val tiempo get() = entrada.leido
        override val clave get() = "o_${entrada.fuenteId}_${entrada.urlManga}"
        override val titulo get() = comic?.titulo ?: entrada.titulo
    }
}

private fun inicioDelDiaH(ms: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ms
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

/**
 * Historial (como el de Komikku): lo último que has leído, por día; un manga ocupa una fila con el capítulo y la
 * página por los que vas. Tocar = seguir leyendo; el botón de la papelera (o mantener pulsado) lo quita del historial.
 * Hay buscador y aviso del modo incógnito.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistorialScreen(
    comics: List<Comic>,
    almacen: Almacen,
    alAbrir: (Comic) -> Unit,
    alAbrirOnline: (EntradaHistorial) -> Unit,
    modifier: Modifier = Modifier,
    alAbrirManga: (EntradaHistorial) -> Unit = {},
) {
    abrirMangaHist = alAbrirManga
    var consulta by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var buscando by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var quitar by remember { mutableStateOf<ItemHistorial?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var confirmarTodo by remember { mutableStateOf(false) }

    val idsVisibles = remember(comics) { comics.map { it.id }.toSet() }
    val porClave = remember(almacen.version) { almacen.cargar().filter { it.enLinea }.associateBy { "${it.fuenteId}|${it.urlManga}" } }
    val todas = remember(comics, almacen.historialLinea, porClave, com.example.lector.ModoContenido.modo) {
        val locales = comics.filter { it.leido > 0 && !it.enLinea }.map { ItemHistorial.Local(it) }
        // Un manga de una categoría oculta tampoco sale aquí.
        val enLinea = almacen.historialLinea.mapNotNull { e ->
            val c = porClave["${e.fuenteId}|${e.urlManga}"]
            if (c != null && c.id !in idsVisibles) null
            else if (!com.example.lector.ModoContenido.permite(e.fuenteId, c?.generos)) null
            else ItemHistorial.EnLinea(e, c)
        }
        (locales + enLinea).sortedByDescending { it.tiempo }
    }
    val entradas = remember(todas, consulta) {
        val q = consulta.trim()
        if (q.isEmpty()) todas else todas.filter { it.titulo.contains(q, ignoreCase = true) }
    }
    var diaFx by remember { mutableStateOf<Int?>(null) }
    val gruposTodos = remember(entradas) { entradas.groupBy { inicioDelDiaH(it.tiempo) } }
    val grupos = gruposTodos
    val formatoHora = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    val acento = MaterialTheme.colorScheme.primary
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = MargenLateral, end = 16.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BloqueTitulo("Historial", null, Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val estiloSub = EstiloFilaSub.copy(fontSize = 12.sp)
                    Odometro("${entradas.size}", estiloSub, color = Tonos.Secundario)
                    LText(if (entradas.size == 1) " lectura" else " lecturas", estiloSub, color = Tonos.Secundario, maxLines = 1)
                }
            }
            PastillaCabecera {
            BotonCabecera(if (buscando) Icons.Rounded.Close else Icons.Rounded.Search, "Buscar", buscando) {
                buscando = !buscando; if (!buscando) consulta = ""
            }
            if (entradas.isNotEmpty()) {
                Box {
                    BotonCabecera(Icons.Rounded.Delete, "Borrar el historial", false) { confirmarTodo = true }
                    // Tu progreso de lectura no se borra: solo la lista.
                    MenuShiori(confirmarTodo, { confirmarTodo = false }) {
                        LText("Tu progreso de lectura no se borra", LectorType.Label.copy(fontSize = 13.sp), Modifier.padding(horizontal = 12.dp, vertical = 9.dp), color = LectorColors.Muted)
                        OpcionMenu({ Text("No, dejarlo") }, { confirmarTodo = false })
                        OpcionMenu({ Text("Sí, borrar todo") }, { confirmarTodo = false; almacen.limpiarHistorial(); Avisos.mostrar("Historial borrado") }, icono = Trazos.Papelera, mal = true)
                    }
                }
            }
            }
        }
        if (almacen.incognito) {
            Row(
                Modifier.padding(horizontal = MargenLateral, vertical = 6.dp).clip(CircleShape)
                    .background(acento).pressable { almacen.incognito = false }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                LText("Modo incógnito: no se anota nada. Toca para salir", LectorType.Label, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
        AnimatedVisibility(
            visible = buscando,
            enter = if (Mov.reducido) fadeIn() else expandVertically(Muelles.espacial()) + fadeIn(Muelles.efectos()),
            exit = if (Mov.reducido) fadeOut() else shrinkVertically(Muelles.espacialRapido()) + fadeOut(Muelles.efectos()),
        ) {
            Box(Modifier.padding(horizontal = MargenLateral - 8.dp, vertical = 6.dp)) { CampoBusqueda(consulta, { consulta = it }, "Buscar en el historial") }
        }

        if (entradas.isEmpty()) {
            if (consulta.isBlank()) VacioHistorial("Aún no has leído nada", "Lo que leas aparecerá aquí, ordenado por día, para retomarlo con un toque.")
            else VacioHistorial("Sin resultados", "Nada coincide con «$consulta».")
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 190.dp)) {
                // Mapa de lectura: las últimas semanas, cada día según los capítulos leídos.
                if (consulta.isBlank()) item(key = "datos") { TarjetasLectura(almacen, comics, Modifier.entrada(0)) }
                if (consulta.isBlank()) item(key = "mapa") { MapaLectura(almacen, comics, semanas = 18) }
                var base = 0
                grupos.forEach { (dia, lista) ->
                    val inicio = base
                    base += lista.size + 1
                    stickyHeader(key = "dia_$dia", contentType = 0) {
                        CabeceraGrupo(etiquetaDia(dia), Modifier.entrada(inicio, enLista = true), count = "${lista.size}")
                    }
                    itemsIndexedAnimados(lista, key = { _, it -> it.clave }, contentType = { _, _ -> 1 }) { i, item ->
                        FilaHistorial(item, almacen, formatoHora.format(Date(item.tiempo)),
                            alAbrir = {
                                when (item) {
                                    is ItemHistorial.Local -> alAbrir(item.comic)
                                    is ItemHistorial.EnLinea -> alAbrirOnline(item.entrada)
                                }
                            },
                            alQuitar = { quitar = item },
                            modifier = Modifier.entrada(inicio + 1 + i, enLista = true),
                        )
                    }
                }
            }
        }
    }

    quitar?.let { item ->
        DialogoAlerta(
            onDismissRequest = { quitar = null },
            title = { Text("Quitar del historial") },
            text = { Text("«${item.titulo}» dejará de aparecer aquí. Tu progreso de lectura no se borra.") },
            confirmButton = {
                TextButton(onClick = {
                    when (item) {
                        is ItemHistorial.Local -> almacen.quitarDelHistorial(item.comic.id)
                        is ItemHistorial.EnLinea -> almacen.quitarHistorialLinea(item.entrada.fuenteId, item.entrada.urlManga)
                    }
                    quitar = null
                }) { Text("Quitar") }
            },
            dismissButton = { TextButton(onClick = { quitar = null }) { Text("Cancelar") } },
        )
    }
}

private var abrirMangaHist: (EntradaHistorial) -> Unit = {}

/** Solo la primera pantalla aparece escalonada; lo que llega luego al hacer scroll aparece sin retraso. */
/** Vacio . */
@Composable
private fun VacioHistorial(titulo: String, texto: String) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Vacio(Modifier.entrada(0).padding(top = 24.dp, bottom = 160.dp), texto, titulo)
    }
}

/** FilaCapitulo / FilaPortada : portada de 54dp, dos líneas y la papelera como botón «more». */
@Composable
private fun FilaHistorial(item: ItemHistorial, almacen: Almacen, hora: String, alAbrir: () -> Unit, alQuitar: () -> Unit, modifier: Modifier = Modifier) {
    val acento = MaterialTheme.colorScheme.primary
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val formaPortada = SuaveShape(RadioPortadaFila)
    val (principal, progreso) = when (item) {
        is ItemHistorial.Local -> item.comic.etiquetaProgreso() to progresoDe(item.comic)
        is ItemHistorial.EnLinea -> {
            val e = item.entrada
            val cap = e.capNombre.trim().trimEnd(':').trim().ifBlank { "Capítulo" }
            val pag = if (e.total > 0) ", pág. ${e.pagina + 1}/${e.total}" else ""
            "$cap$pag" to (if (e.total > 0) (e.pagina + 1).toFloat() / e.total else 0f)
        }
    }
    val e = (item as? ItemHistorial.EnLinea)?.entrada
    if (e == null) FilaHistorialBase(item, almacen, hora, principal, progreso, acento, haptic, formaPortada, alAbrir, alQuitar, modifier)
    else {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val ext = remember { com.example.lector.ext.ExtManager.obtener(ctx) }
        val leido = ext.leidos.let { ext.esLeido(e.fuenteId, e.urlManga, e.capUrl) }
        val descargado = com.example.lector.Descargas.version.value >= 0 && almacen.estaDescargado(e.fuenteId, e.urlManga, e.capUrl)
        DeslizarCapitulo(
            estado = EstadoGesto(leido, ext.esMarcado(e.fuenteId, e.urlManga, e.capUrl), descargado),
            onAction = { acc ->
                when (acc) {
                    AccionGesto.LEIDO -> com.example.lector.AccionesCapitulos.marcar(
                        ctx, listOf(com.example.lector.CapitulosDe(e.fuenteId, e.urlManga, listOf(e.capUrl))), !leido, if (leido) "Marcado como no leído" else "Marcado como leído",
                    )
                    AccionGesto.ANTERIORES -> com.example.lector.AccionesCapitulos.marcarAnteriores(ctx, e.fuenteId, e.urlManga, e.capUrl)
                    AccionGesto.MARCA -> ext.alternarMarcado(e.fuenteId, e.urlManga, e.capUrl)
                    AccionGesto.DESCARGA -> {
                        val f = ext.fuente(e.fuenteId)
                        when {
                            descargado -> { almacen.borrarDescarga(e.fuenteId, e.urlManga, e.capUrl); com.example.lector.Descargas.version.value++ }
                            f == null -> Avisos.mostrar("Esa fuente no está disponible ahora")
                            else -> com.example.lector.Descargas.encolar(ctx, f, e.urlManga, e.titulo, listOf(com.example.lector.CacheFichas.conMemo(e.fuenteId, e.urlManga, com.example.lector.ext.CapituloFuente(e.capUrl, e.capNombre, 0L, null, -1f))))
                        }
                    }
                    else -> Unit
                }
            },
        ) {
            FilaHistorialBase(
                item, almacen, hora, if (leido) principal.substringBeforeLast(", pág. ") + ", leído" else principal, if (leido) 0f else progreso,
                acento, haptic, formaPortada, alAbrir, alQuitar, modifier,
            )
        }
    }
}

@Composable
private fun FilaHistorialBase(
    item: ItemHistorial, almacen: Almacen, hora: String, principal: String, progreso: Float, acento: androidx.compose.ui.graphics.Color,
    haptic: androidx.compose.ui.hapticfeedback.HapticFeedback, formaPortada: androidx.compose.ui.graphics.Shape,
    alAbrir: () -> Unit, alQuitar: () -> Unit, modifier: Modifier,
) {
    FilaPortada(
        title = item.titulo,
        subtitle = "$principal, $hora",
        subtitleColor = acento,
        onClick = alAbrir,
        onLongClick = { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); alQuitar() },
        modifier = modifier.fillMaxWidth().padding(horizontal = MargenLateral),
        cover = {
            val factor = when (item) {
                is ItemHistorial.Local -> Aspecto.factorAncho("c:" + item.comic.id)
                is ItemHistorial.EnLinea -> Aspecto.factorAncho(item.comic?.let { "c:" + it.id }, item.comic?.portadaUrl, item.entrada.portadaUrl)
            }
            Box(Modifier.size(TamPortadaFila * factor, TamPortadaFila).origenTransicion().clip(formaPortada).background(Tonos.FilaAlta)) {
                val portada = Modifier.fillMaxSize()
                when (item) {
                    is ItemHistorial.Local -> ComicCover(item.comic, almacen, portada, formaPortada)
                    is ItemHistorial.EnLinea -> {
                        // Tocar la portada abre el manga (su ficha), no el capítulo.
                        val p = portada.clickable { abrirMangaHist(item.entrada) }
                        if (item.comic != null) ComicCover(item.comic, almacen, p, formaPortada)
                        else ImagenRemota(item.entrada.portadaUrl, p, rememberCabeceras(item.entrada.fuenteId), fuenteId = item.entrada.fuenteId)
                    }
                }
                if (progreso > 0f && progreso < 1f) {
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(androidx.compose.ui.graphics.Color(0x66000000))) {
                        Box(Modifier.fillMaxWidth(progreso.coerceIn(0f, 1f)).fillMaxHeight().background(acento))
                    }
                }
            }
        },
        trailing = { GlifoCampo(Trazos.Papelera, "Quitar del historial", alQuitar, Modifier.size(42.dp), tint = LectorColors.Text) },
    )
}
