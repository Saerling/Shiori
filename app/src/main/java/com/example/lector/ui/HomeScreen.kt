package com.example.lector.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.ui.home.CarruselInicio
import com.example.lector.ui.home.DialogoCategoriasInicio
import com.example.lector.ui.home.DialogoEditarInicio
import com.example.lector.ui.home.DialogoEliminarInicio
import com.example.lector.ui.home.HojaMasInicio
import com.example.lector.ui.home.MarcaSeleccion
import com.example.lector.ui.home.OpcionInicio
import com.example.lector.ui.home.rememberAccionesInicio
import com.example.lector.ui.home.rememberOcultosInicio
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DropdownMenuItem

/*
 * Inicio: la portada (luz, signo y un dato) y, justo debajo, lo último que lees a sangre y las filas de siempre:
 * seguir leyendo / leídos recientemente / en curso / sin leer.
 */

/** a Home row that fades and slides up the first time it scrolls into view */
private fun LazyListScope.homeItem(
    key: String,
    revealSeen: VistosAparicion,
    contentType: String,
    content: @Composable () -> Unit,
) {
    item(key = key, contentType = contentType) {
        val ambito = this
        Box(modifier = Modifier.animarItem(ambito).aparecer(key, revealSeen, cascade = true)) {
            content()
        }
    }
}

private data class Destacado(val comic: Comic, val reason: String)

@Composable
fun HomeScreen(
    comics: List<Comic>,
    almacen: Almacen,
    onOpen: (Comic) -> Unit,
    onRead: (Comic) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    ext: com.example.lector.ext.ExtManager? = null,
    onEliminar: ((Comic) -> Unit)? = null,
    onNovedades: () -> Unit = {},
    onSeguir: (com.example.lector.EntradaHistorial) -> Unit = {},
) {
    if (comics.isEmpty()) {
        InicioVacio(onAdd, modifier)
        return
    }
    // «Quitar de Inicio» (persistente; vuelven al leerlos otra vez) y las acciones del menú / selección
    val ocultos = rememberOcultosInicio()
    val acciones = rememberAccionesInicio(almacen, ext, ocultos)
    val todos = comics
    val comics = remember(todos, ocultos.mapa) { ocultos.filtrar(todos).ifEmpty { todos } }
    val cuantosOcultos = todos.size - comics.size

    val featured = remember(comics) {
        comics.firstOrNull { it.id == almacen.ultimoAbierto } ?: comics.maxByOrNull { it.leido } ?: comics.first()
    }
    val recientesTodos = remember(comics) { comics.filter { it.leido > 0 }.sortedByDescending { it.leido } }
    val recientes = remember(recientesTodos) { recientesTodos.take(12) }
    val enCursoTodos = remember(comics) { comics.filter { it.enCurso() }.sortedByDescending { it.leido } }
    val enCurso = remember(enCursoTodos) { enCursoTodos.take(3) }
    val sinLeer = remember(comics) { comics.filter { it.leido == 0L } }
    // Carrusel héroe: el destacado primero y luego lo que estás leyendo (o, si no hay, lo que tienes por empezar).
    val heroe = remember(comics, featured) {
        val base = (listOf(featured) + enCursoTodos + recientes).distinctBy { it.id }
        (if (base.size >= 2) base else (base + sinLeer).distinctBy { it.id }).take(6)
            .map { c ->
                Destacado(
                    c,
                    when {
                        c.id == featured.id && c.leido > 0 -> "Seguir leyendo"
                        c.enCurso() -> "En curso"
                        c.leido > 0 -> "Leído hace poco"
                        else -> "Para empezar"
                    },
                )
            }
    }

    // «Ver todo»: la sección se despliega en su sitio, en filas
    var verRecientes by rememberSaveable { mutableStateOf(false) }
    var verEnCurso by rememberSaveable { mutableStateOf(false) }
    var verSinLeer by rememberSaveable { mutableStateOf(false) }

    val lazylistState = rememberLazyListState()
    // ---- La portada: luz, signo y un dato. Debajo empieza Inicio ----
    val vistaAntes = remember { Aspecto.portadaVistaAntes() }
    val reposo = remember(comics, almacen.historialLinea, almacen.ultimoAbierto) { datoEnReposo(comics, almacen) }
    val novedad = remember(comics, almacen.actualizaciones, almacen.version, ext?.versionLeidos) { datoNovedad(comics, almacen, ext, vistaAntes) }
    val dato = novedad ?: reposo
    val bajado: () -> Float = remember(lazylistState) { { if (lazylistState.firstVisibleItemIndex == 0) lazylistState.firstVisibleItemScrollOffset.toFloat() else Float.MAX_VALUE } }
    val ambitoPortada = rememberCoroutineScope()
    val densidadPortada = LocalDensity.current
    fun irA(contenido: Boolean) { ambitoPortada.launch { lazylistState.animateScrollToItem(if (contenido) 1 else 0); BarraCompacta.activa = false } }
    val revealSeen = rememberVistos()
    // ---- Selección múltiple (Komikku): mantener pulsado selecciona; «⋮» abre el resto de acciones ----
    var seleccion by remember { mutableStateOf(emptySet<String>()) }
    var hojaMas by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    var categoriasDe by remember { mutableStateOf<List<String>?>(null) }
    var editar by remember { mutableStateOf<Comic?>(null) }
    var eliminar by remember { mutableStateOf<List<Comic>?>(null) }
    var menuDescarga by remember { mutableStateOf(false) }
    val enSeleccion = seleccion.isNotEmpty()
    LaunchedEffect(comics) { seleccion = seleccion.filterTo(HashSet()) { id -> comics.any { it.id == id } } }
    LaunchedEffect(enSeleccion) { if (!enSeleccion) hojaMas = false }
    BackHandler(enabled = enSeleccion && !GestoAtras.hayEncima) { seleccion = emptySet() }
    // Tocar «Inicio» estando aquí: va de la portada al contenido y vuelve.
    val alternarAntes = remember { intArrayOf(SobreLuz.alternar) }
    LaunchedEffect(SobreLuz.alternar) {
        if (SobreLuz.alternar != alternarAntes[0]) { alternarAntes[0] = SobreLuz.alternar; irA(lazylistState.firstVisibleItemIndex == 0) }
    }
    // El mini lector (LectorApp) cede su hueco a la barra de acciones mientras se selecciona.
    SideEffect { com.example.lector.ui.home.SeleccionInicio.activa = enSeleccion }
    DisposableEffect(Unit) { onDispose { com.example.lector.ui.home.SeleccionInicio.activa = false } }
    val seleccionados = remember(seleccion, comics) { comics.filter { it.id in seleccion } }
    fun alternar(c: Comic) { seleccion = if (c.id in seleccion) seleccion - c.id else seleccion + c.id }
    val toque: (Comic) -> Unit = { c -> if (enSeleccion) alternar(c) else onOpen(c) }
    val pulsacionLarga: (Comic) -> Unit = { c ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (enSeleccion) alternar(c) else seleccion = setOf(c.id)
    }
    val leerOSel: (Comic) -> Unit = { c -> if (enSeleccion) alternar(c) else onRead(c) }

    BoxWithConstraints(modifier.fillMaxSize().fondoPestana()) {
        val alto = maxHeight
        val altoPx = with(densidadPortada) { alto.toPx() }
        // En pantallas anchas una portada de 2:3 a sangre se recorta demasiado: ahí van todas en tarjetas.
        val aSangre = maxWidth < 600.dp
        val enTarjetas = if (aSangre) heroe.drop(1) else heroe
        LuzDebajo(lazylistState)
        // La portada no se queda a medias: al soltar, vuelve o deja paso al contenido.
        LaunchedEffect(lazylistState, altoPx) {
            snapshotFlow { lazylistState.isScrollInProgress }.collect { moviendo ->
                if (!moviendo && lazylistState.firstVisibleItemIndex == 0) {
                    val y = lazylistState.firstVisibleItemScrollOffset
                    // Cada sentido con su umbral: con un gesto corto hacia arriba o hacia abajo basta.
                    val contenido = if (lazylistState.lastScrolledBackward) y > altoPx * 0.85f else y > altoPx * 0.2f
                    // Con pocos títulos no hay más que bajar: se queda donde está (pedirlo otra vez no acababa nunca).
                    if (y > 0 && (!contenido || lazylistState.canScrollForward)) irA(contenido)
                }
            }
        }
        LazyColumn(state = lazylistState, contentPadding = PaddingValues(bottom = 190.dp)) {
            item(key = "portada", contentType = "portada") {
                Portada(
                    dato, alto, bajado, onBajar = { irA(true) },
                    onDato = { val l = dato.linea; val c = dato.comic; if (dato.aviso) onNovedades() else if (l != null) onSeguir(l) else if (c != null) onOpen(c) else irA(true) },
                )
            }
            item(key = "cabecera", contentType = "cabecera") {
                val hoy = remember { java.text.SimpleDateFormat("EEEE d MMM", java.util.Locale("es")).format(java.util.Date()).replaceFirstChar { it.titlecase() } }
                val cabecera = @Composable {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = MargenLateral, end = 16.dp, top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            LText(hoy, EstiloDatos, color = if (aSangre) LectorColors.Text.copy(alpha = 0.72f) else LectorColors.Muted)
                            TituloLetras("Inicio", LectorType.Display)
                        }
                        BotonCabecera(Icons.Rounded.Add, "Añadir") { onAdd() }
                    }
                }
                if (aSangre) heroe.first().let { h ->
                    HeroeSangre(
                        h, almacen, (alto * 0.62f).coerceIn(380.dp, 580.dp), h.comic.id in seleccion,
                        onOpen = { toque(h.comic) }, onRead = { leerOSel(h.comic) }, onLong = { pulsacionLarga(h.comic) }, cabecera = cabecera,
                    )
                } else cabecera()
            }
            if (enTarjetas.isNotEmpty()) item(key = "seguir_t", contentType = "title") { TituloSilencio("Seguir leyendo", brillo = true) }
            if (enTarjetas.isNotEmpty()) item(key = "seguir", contentType = "seguir") {
                LazyRow(contentPadding = PaddingValues(horizontal = MargenLateral), horizontalArrangement = Arrangement.spacedBy(HuecoTarjetas)) {
                    items(enTarjetas, key = { "s_" + it.comic.id }) { h ->
                        TarjetaSeguir(h.comic, almacen, h.reason, onOpen = { toque(h.comic) }, onRead = { leerOSel(h.comic) }, onLong = { pulsacionLarga(h.comic) })
                    }
                }
            }

            if (recientes.isNotEmpty()) {
                homeItem("recientes_title", revealSeen, "title") {
                    TituloSilencioSec(
                        title = "Leídos recientemente",
                        label = "${recientesTodos.size}",
                        expanded = verRecientes,
                        onClick = { verRecientes = !verRecientes },
                    )
                }
                if (verRecientes) seccionEnFilas("rec", recientesTodos, almacen, toque, leerOSel, seleccion, pulsacionLarga)
                else homeItem("recientes_list", revealSeen, "cardRow") {
                    CarruselInicio("rec", recientes, almacen, revealSeen, seleccion, toque, pulsacionLarga)
                }
                espacioSeccion("recientes")
            }

            if (enCurso.isNotEmpty()) {
                homeItem("enCurso_title", revealSeen, "title") {
                    TituloSilencioSec(
                        title = "En curso",
                        label = "${enCursoTodos.size}",
                        expanded = verEnCurso,
                        onClick = if (enCursoTodos.size > enCurso.size) ({ verEnCurso = !verEnCurso }) else null,
                    )
                }
                seccionEnFilas("ec", if (verEnCurso) enCursoTodos else enCurso, almacen, toque, leerOSel, seleccion, pulsacionLarga, progreso = true)
                espacioSeccion("enCurso")
            }

            if (sinLeer.isNotEmpty()) {
                homeItem("sinLeer_title", revealSeen, "title") {
                    TituloSilencioSec(
                        title = "Sin leer",
                        label = "${sinLeer.size}",
                        expanded = verSinLeer,
                        onClick = { verSinLeer = !verSinLeer },
                    )
                }
                if (verSinLeer) seccionEnFilas("sl", sinLeer, almacen, toque, leerOSel, seleccion, pulsacionLarga)
                else homeItem("sinLeer_list", revealSeen, "cardRow") {
                    CarruselInicio("sl", sinLeer, almacen, revealSeen, seleccion, toque, pulsacionLarga)
                }
                espacioSeccion("sinLeer")
            }

            if (cuantosOcultos > 0) item(key = "ocultos", contentType = "ocultos") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = MargenLateral, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LText(
                        if (cuantosOcultos == 1) "1 quitado de Inicio" else "$cuantosOcultos quitados de Inicio",
                        LectorType.Label, Modifier.weight(1f), color = LectorColors.Muted,
                    )
                    ChipSel("Mostrar", false) { ocultos.mostrarTodos() }
                }
            }

            item(key = "bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(30.dp)) }
        }

        // En la portada no hace falta: solo cuando el contenido empieza a pasar bajo la hora.
        VeloEstado({ when (lazylistState.firstVisibleItemIndex) { 0 -> 0f; 1 -> lazylistState.firstVisibleItemScrollOffset.toFloat(); else -> Float.MAX_VALUE } }, Modifier.align(Alignment.TopCenter))

        // Al irse sigue diciendo cuántos había.
        val cuantos = remember { intArrayOf(1) }
        if (enSeleccion) cuantos[0] = seleccion.size
        androidx.compose.animation.AnimatedVisibility(
            enSeleccion, Modifier.align(Alignment.TopCenter),
            enter = if (Mov.reducido) fadeIn(Mov.entrada()) else fadeIn(Mov.entrada(220)) + slideInVertically(Mov.entrada()) { -it },
            exit = if (Mov.reducido) fadeOut(Mov.salida()) else fadeOut(Mov.salida(180)) + slideOutVertically(Mov.salida()) { -it },
        ) {
            Box(Modifier.fillMaxWidth().fondoCabecera().statusBarsPadding()) {
                CabeceraSeleccion(
                    cantidad = cuantos[0],
                    onCerrar = { seleccion = emptySet() },
                    onTodo = { seleccion = comics.mapTo(HashSet()) { it.id } },
                    onInvertir = { seleccion = comics.mapTo(HashSet()) { it.id } - seleccion },
                )
            }
        }

        // En el hueco del mini lector, justo encima de la barra flotante (64 dp + 8 de margen + 8 de separación;
        // BarraAcciones ya suma las barras del sistema y 10 dp propios).
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 70.dp, start = 12.dp, end = 12.dp)) {
            BarraAcciones(
                visible = enSeleccion,
                acciones = buildList {
                    fun fin(f: (List<Comic>) -> Unit) { val l = seleccionados; seleccion = emptySet(); f(l) }
                    add(AccionBarra(Iconos.OjoTachado, "Quitar de Inicio") { fin(acciones::quitarDeInicio) })
                    add(AccionBarra(Icons.Rounded.Done, "Leído") { fin { acciones.marcar(it, true) } })
                    if (seleccionados.any { it.enLinea }) add(AccionBarra(Iconos.Descargar, "Descargar") { menuDescarga = true })
                    add(AccionBarra(Icons.Rounded.Menu, "Categorías") { categoriasDe = seleccionados.map { it.id } })
                    add(AccionBarra(Icons.Rounded.MoreVert, "Más") { hojaMas = true })
                },
            )
            MenuShiori(expanded = menuDescarga, onDismissRequest = { menuDescarga = false }) {
                DropdownMenuItem(text = { Text("Siguiente capítulo sin leer") }, onClick = {
                    menuDescarga = false; val l = seleccionados; seleccion = emptySet(); acciones.descargar(l, 1)
                })
                DropdownMenuItem(text = { Text("Siguientes 5 sin leer") }, onClick = {
                    menuDescarga = false; val l = seleccionados; seleccion = emptySet(); acciones.descargar(l, 5)
                })
                DropdownMenuItem(text = { Text("Todos los no leídos") }, onClick = {
                    menuDescarga = false; val l = seleccionados; seleccion = emptySet(); acciones.descargar(l, null)
                })
            }
        }
    }

    if (hojaMas && seleccionados.isNotEmpty()) {
        HojaMasInicio(seleccionados, almacen, puedeEliminar = onEliminar != null, onCerrar = { hojaMas = false }, onElegir = { o ->
            hojaMas = false
            val l = seleccionados
            val uno = l.first()
            fun fin(f: () -> Unit) { seleccion = emptySet(); f() }
            when (o) {
                OpcionInicio.NO_LEIDO -> fin { acciones.marcar(l, false) }
                OpcionInicio.QUITAR_HISTORIAL -> fin { acciones.quitarDelHistorial(l.filter { it.leido > 0 }) }
                OpcionInicio.DESCARGAR_5 -> fin { acciones.descargar(l, 5) }
                OpcionInicio.FICHA -> fin { onOpen(uno) }
                OpcionInicio.EDITAR -> fin { editar = uno }
                OpcionInicio.COMPARTIR -> fin { acciones.compartir(uno) }
                OpcionInicio.ELIMINAR -> eliminar = l
            }
        })
    }
    categoriasDe?.let { ids -> DialogoCategoriasInicio(ids, almacen) { categoriasDe = null; seleccion = emptySet() } }
    editar?.let { c -> DialogoEditarInicio(c, almacen) { editar = null } }
    eliminar?.let { l ->
        DialogoEliminarInicio(l, onConfirmar = { seleccion = emptySet(); acciones.eliminar(l) }, onCerrar = { eliminar = null })
    }
}

private fun LazyListScope.espacioSeccion(id: String) {
    item(key = "section_spacer_$id", contentType = "spacer") { Spacer(Modifier.animarItem(this).height(34.dp)) }
}

/** Una sección desplegada (o «En curso»): filas , una por cómic, como items de la lista (6000+ sin problema). */
private fun LazyListScope.seccionEnFilas(
    prefijo: String, lista: List<Comic>, almacen: Almacen,
    onOpen: (Comic) -> Unit, onRead: (Comic) -> Unit,
    seleccion: Set<String>, onLong: (Comic) -> Unit, progreso: Boolean = false,
) {
    itemsAnimados(lista, key = { prefijo + it.id }, contentType = { "row" }) { c ->
        val enSel = seleccion.isNotEmpty()
        val sel = c.id in seleccion
        Box(
            Modifier.fillMaxWidth()
                .background(if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
        ) {
            FilaPortada(
                comic = c,
                almacen = almacen,
                onClick = { onOpen(c) },
                onLongClick = { onLong(c) },
                onMoreClick = if (enSel) null else ({ onRead(c) }),
                showProgress = progreso,
                modifier = Modifier.fillMaxWidth(),
            )
            if (enSel) MarcaSeleccion(sel, Modifier.align(Alignment.CenterEnd).padding(end = MargenLateral))
        }
    }
}

/** Le dice a la barra y al mini lector si tienen la portada debajo (solo cambia al cruzar). */
@Composable
private fun LuzDebajo(estado: androidx.compose.foundation.lazy.LazyListState) {
    val margen = with(LocalDensity.current) { 40.dp.toPx() }
    val abajo by remember(estado) { derivedStateOf { estado.firstVisibleItemIndex == 0 && estado.firstVisibleItemScrollOffset < margen } }
    // Se lee aquí, no dentro del efecto: es lo que hace que esto se repita al cruzar.
    val b = abajo
    SideEffect { SobreLuz.abajo = b }
    DisposableEffect(Unit) { onDispose { SobreLuz.abajo = false } }
}

/** Lo último que lees, a sangre: la portada de lado a lado, que sale del final de la luz y se funde con la lista. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HeroeSangre(
    h: Destacado, almacen: Almacen, alto: androidx.compose.ui.unit.Dp, elegido: Boolean,
    onOpen: () -> Unit, onRead: () -> Unit, onLong: () -> Unit, cabecera: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(alto)) {
        Box(Modifier.matchParentSize().origenTransicion().combinedClickable(onClickLabel = "Ver ficha", onLongClick = onLong, onClick = onOpen)) {
            ComicCover(
                h.comic, almacen, Modifier.fillMaxSize().fundir(0f to 1f, 0.16f to 0.62f, 0.36f to 0f, 0.42f to 0f, 0.78f to 0.82f, 1f to 1f),
                androidx.compose.ui.graphics.RectangleShape,
            )
        }
        cabecera()
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = MargenLateral).padding(bottom = 10.dp)) {
            LText(h.reason + " · " + h.comic.textoPagina(), EstiloDatos.copy(fontSize = 13.sp), color = LectorColors.Text, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            LText(h.comic.titulo, LectorType.Display.copy(fontSize = 27.sp, lineHeight = 31.sp), maxLines = 2)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonLeer(if (h.comic.leido > 0) "Continuar" else "Empezar", onRead)
                val f = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                Box(
                    Modifier.height(50.dp).respuestaFlexible(f, 0.95f).clip(CircleShape).background(LectorColors.Text.copy(alpha = 0.16f))
                        .clickable(f, null) { Tacto.tic(); onOpen() }.padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center,
                ) { LText("Ver ficha", EstiloPildora, maxLines = 1) }
            }
        }
        if (elegido) MarcaSeleccion(true, Modifier.align(Alignment.CenterEnd).padding(end = MargenLateral))
    }
}

/** Sin nada aún: la portada entera, con el botón para añadir. */
@Composable
private fun InicioVacio(onAdd: () -> Unit, modifier: Modifier) {
    DisposableEffect(Unit) {
        SobreLuz.abajo = true
        onDispose { SobreLuz.abajo = false }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        Portada(
            DatoPortada("Hola", "añade un cómic o busca uno en Explorar"), maxHeight, { 0f }, onDato = null, onBajar = null,
            boton = Triple("Añadir cómic", Icons.Rounded.Add, onAdd),
        )
    }
}
