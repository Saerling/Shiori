package com.example.lector.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import com.example.lector.ui.ListaPiezas as LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import com.example.lector.ui.Icons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.ui.home.DialogoCategoriasInicio
import com.example.lector.ui.home.DialogoEditarInicio
import com.example.lector.ui.home.DialogoEliminarInicio
import com.example.lector.ui.home.HojaMasInicio
import com.example.lector.ui.home.MarcaSeleccion
import com.example.lector.ui.home.OpcionInicio
import com.example.lector.ui.home.rememberAccionesInicio
import com.example.lector.ui.home.rememberOcultosInicio
import androidx.activity.compose.BackHandler
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.lector.ui.OpcionMenu as DropdownMenuItem

/*
 * Inicio: lo último que lees, a sangre hasta el borde de arriba; «Seguir leyendo» y, debajo, «Mostrar»: en curso, sin leer, leídos
 * o recientes, en la misma cuadrícula de la Biblioteca. La luz de la apertura (ui/Hojear.kt) se encoge hasta esa primera portada.
 */

/** Lo que enseña «Mostrar». */
private enum class Muestra(val nombre: String) { EN_CURSO("En curso"), SIN_LEER("Sin leer"), LEIDO("Leído"), RECIENTES("Recientes") }

@Composable
fun HomeScreen(
    comics: List<Comic>,
    almacen: Almacen,
    onOpen: (Comic) -> Unit,
    onRead: (Comic) -> Unit,
    onAdd: () -> Unit,
    onAddFolder: () -> Unit = {},
    modifier: Modifier = Modifier,
    ext: com.example.lector.ext.ExtManager? = null,
    onEliminar: ((Comic) -> Unit)? = null,
    onNovedades: () -> Unit = {},
    onBiblioteca: () -> Unit = {},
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
    val recientes = remember(comics) { comics.filter { it.leido > 0 }.sortedByDescending { it.leido } }
    val enCurso = remember(comics) { comics.filter { it.enCurso() }.sortedByDescending { it.leido } }
    val sinLeer = remember(comics) { comics.filter { it.leido == 0L } }
    val leidos = remember(comics) { comics.filter { it.terminado() }.sortedByDescending { it.leido } }
    // «Seguir leyendo»: lo que vas leyendo y lo último que abriste (o, si no hay, lo que tienes por empezar), sin repetir la de arriba.
    val seguir = remember(comics, featured) {
        val base = (enCurso + recientes).distinctBy { it.id }.filter { it.id != featured.id }
        base.ifEmpty { sinLeer.filter { it.id != featured.id } }.take(8)
    }

    // Al abrir se escoge la primera que tenga algo; lo que toques se recuerda.
    val conAlgo = Muestra.entries.filter { m -> when (m) { Muestra.EN_CURSO -> enCurso; Muestra.SIN_LEER -> sinLeer; Muestra.LEIDO -> leidos; Muestra.RECIENTES -> recientes }.isNotEmpty() }
    var elegida by rememberSaveable { mutableStateOf<Muestra?>(null) }
    val muestra = elegida?.takeIf { it in conAlgo } ?: conAlgo.first()
    val mostrados = when (muestra) { Muestra.EN_CURSO -> enCurso; Muestra.SIN_LEER -> sinLeer; Muestra.LEIDO -> leidos; Muestra.RECIENTES -> recientes }
    // Al escoger otra, sus portadas entran una tras otra.
    val relojes = remember { androidx.compose.runtime.mutableStateMapOf<Muestra, Entrada>() }
    val ambito = rememberCoroutineScope()
    // «Ver todo»: la cuadrícula se despliega en su sitio
    var verTodo by rememberSaveable { mutableStateOf(false) }

    val lazylistState = rememberLazyListState()
    // ---- Lo que dirá la apertura: dónde quedaste o lo que llegó ----
    val vistaAntes = remember { Aspecto.portadaVistaAntes() }
    val reposo = remember(comics, almacen.historialLinea, almacen.ultimoAbierto) { datoEnReposo(comics, almacen) }
    val novedad = remember(comics, almacen.actualizaciones, almacen.version, ext?.versionLeidos) { datoNovedad(comics, almacen, ext, vistaAntes) }
    val dato = novedad ?: reposo
    val descargas = remember(almacen.version, com.example.lector.Descargas.version.value) { almacen.conteoDescargas() }
    val fuentes = ext?.fuentes.orEmpty()
    val idiomaDe = remember(fuentes) { fuentes.associate { it.id to it.lang } }
    // ---- Mantener pulsada una portada abre su menú; «Escoger varias» pasa a la selección múltiple ----
    var seleccion by remember { mutableStateOf(emptySet<String>()) }
    var hojaMas by remember { mutableStateOf(false) }
    var menuDe by remember { mutableStateOf<Pair<Comic, androidx.compose.ui.geometry.Rect?>?>(null) }
    val haptic = LocalHapticFeedback.current
    var categoriasDe by remember { mutableStateOf<List<String>?>(null) }
    var editar by remember { mutableStateOf<Comic?>(null) }
    var eliminar by remember { mutableStateOf<List<Comic>?>(null) }
    var menuDescarga by remember { mutableStateOf(false) }
    val enSeleccion = seleccion.isNotEmpty()
    LaunchedEffect(comics) { seleccion = seleccion.filterTo(HashSet()) { id -> comics.any { it.id == id } } }
    LaunchedEffect(enSeleccion) { if (!enSeleccion) hojaMas = false }
    BackHandler(enabled = enSeleccion && !GestoAtras.hayEncima) { seleccion = emptySet() }
    // Tocar «Inicio» estando aquí: vuelve arriba.
    val subirAntes = remember { intArrayOf(EnInicio.subir) }
    LaunchedEffect(EnInicio.subir) {
        if (EnInicio.subir != subirAntes[0]) { subirAntes[0] = EnInicio.subir; lazylistState.animateScrollToItem(0); BarraCompacta.activa = false }
    }
    // El mini lector (LectorApp) cede su hueco a la barra de acciones mientras se selecciona.
    SideEffect { com.example.lector.ui.home.SeleccionInicio.activa = enSeleccion }
    DisposableEffect(Unit) { onDispose { com.example.lector.ui.home.SeleccionInicio.activa = false } }
    val seleccionados = remember(seleccion, comics) { comics.filter { it.id in seleccion } }
    fun alternar(c: Comic) { seleccion = if (c.id in seleccion) seleccion - c.id else seleccion + c.id }
    val toque: (Comic) -> Unit = { c -> if (enSeleccion) alternar(c) else onOpen(c) }
    val pulsacionLarga: (Comic) -> Unit = { c ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (enSeleccion) alternar(c) else menuDe = c to OrigenToque.rect.also { OrigenToque.rect = null }
    }
    val leerOSel: (Comic) -> Unit = { c -> if (enSeleccion) alternar(c) else onRead(c) }

    BoxWithConstraints(modifier.fillMaxSize().fondoPestana()) {
        val alto = maxHeight
        // En pantallas anchas una portada de 2:3 a sangre se recorta demasiado: ahí van todas en tarjetas.
        val aSangre = maxWidth < 600.dp
        val columnas = if (aSangre) 3 else (maxWidth / 150.dp).toInt().coerceIn(4, 8)
        SideEffect { Hojeo.debajo = DebajoDeHojear(dato, alto) }
        DisposableEffect(Unit) { onDispose { Hojeo.debajo = null; Hojeo.destino = null } }
        HoraSobrePortada(lazylistState, aSangre && !enSeleccion)
        val enTarjetas = remember(aSangre, featured, seguir) { if (aSangre) seguir else listOf(featured) + seguir }
        val filas = remember(mostrados, verTodo, columnas) { (if (verTodo) mostrados else mostrados.take(columnas * 2)).chunked(columnas) }
        LazyColumn(state = lazylistState, desde = 0, contentPadding = PaddingValues(bottom = 190.dp)) {
            item(key = "cabecera", contentType = "cabecera") {
                val cabecera = @Composable { CabeceraInicio(novedad?.nuevos ?: 0, aSangre, onNovedades, onAdd, onAddFolder) }
                if (aSangre) HeroeSangre(
                    featured, almacen, (alto * 0.58f).coerceIn(400.dp, 560.dp), featured.id in seleccion,
                    onOpen = { toque(featured) }, onRead = { leerOSel(featured) }, onLong = { pulsacionLarga(featured) }, cabecera = cabecera,
                ) else Box(Modifier.entraConHojear(0)) { cabecera() }
            }
            if (enTarjetas.isNotEmpty()) item(key = "seguir_t", contentType = "title") {
                Box(Modifier.entraConHojear(1)) { TituloSeccionS("Seguir leyendo", showChevron = false, trailing = { EnlaceSeccion("Ver todo", onBiblioteca) }) }
            }
            if (enTarjetas.isNotEmpty()) item(key = "seguir", contentType = "seguir") {
                LazyRow(contentPadding = PaddingValues(horizontal = MargenLateral), horizontalArrangement = Arrangement.spacedBy(HuecoTarjetas)) {
                    items(enTarjetas, key = { "s_" + it.id }) { c ->
                        TarjetaSeguir(
                            c, almacen, onOpen = { toque(c) }, onRead = { leerOSel(c) }, onLong = { pulsacionLarga(c) }, elegido = c.id in seleccion,
                            modifier = (if (!aSangre && c.id == featured.id) Modifier.caeLaLuz(22.dp) else Modifier).entraConHojear(2),
                        )
                    }
                }
            }

            item(key = "mostrar_t", contentType = "title") {
                Box(Modifier.entraConHojear(3)) {
                    TituloSeccionS("Mostrar", showChevron = false, trailing = {
                        if (mostrados.size > columnas * 2) EnlaceSeccion(if (verTodo) "Ver menos" else "Ver ${mostrados.size}") { verTodo = !verTodo }
                    })
                }
            }
            item(key = "mostrar", contentType = "chips") {
                LibraryTabChips(conAlgo.map { it.nombre }, null, conAlgo.indexOf(muestra), modifier = Modifier.entraConHojear(4).padding(bottom = 14.dp), onSelect = {
                    if (conAlgo[it] != muestra && Fx.activas) Entrada.cambio().let { e -> relojes.clear(); relojes[conAlgo[it]] = e; ambito.launch { e.correr() } }
                    elegida = conAlgo[it]
                })
            }
            items(filas.size, key = { "m_" + filas[it].first().id }, contentType = { "cuadricula" }) { i ->
                val llega = relojes[muestra]
                Row(
                    Modifier.animarItem(this).entraConHojear(5).padding(horizontal = MargenLateral).padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(HuecoTarjetas),
                ) {
                    filas[i].forEach { c ->
                        Box(Modifier.weight(1f).pieza(i * columnas + filas[i].indexOf(c), llega)) {
                            CeldaBiblioteca(
                                c, almacen, com.example.lector.Vista.CUADRICULA_COMODA, c.id in seleccion, if (c.enLinea) descargas["${c.fuenteId}|${c.urlManga}"] ?: 0 else 0,
                                if (c.enLinea) idiomaDe[c.fuenteId] else null, onClick = { toque(c) }, onLargo = { pulsacionLarga(c) }, onContinuar = { leerOSel(c) },
                            )
                        }
                    }
                    repeat(columnas - filas[i].size) { Spacer(Modifier.weight(1f)) }
                }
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

        // Sobre la portada no hace falta: solo cuando el contenido empieza a pasar bajo la hora.
        val sobra = with(LocalDensity.current) { if (aSangre) 90.dp.toPx() else 0f }
        VeloEstado({ if (lazylistState.firstVisibleItemIndex == 0) lazylistState.firstVisibleItemScrollOffset - sobra else Float.MAX_VALUE }, Modifier.align(Alignment.TopCenter))

        // Al irse sigue diciendo cuántos había.
        val cuantos = remember { intArrayOf(1) }
        if (enSeleccion) cuantos[0] = seleccion.size
        androidx.compose.animation.AnimatedVisibility(
            enSeleccion, Modifier.align(Alignment.TopCenter),
            enter = if (Mov.reducido) fadeIn(Mov.entrada()) else fadeIn(Mov.entrada(220)) + slideInVertically(Mov.entrada()) { -it },
            exit = if (Mov.reducido) fadeOut(Mov.salida()) else fadeOut(Mov.salida(180)) + slideOutVertically(Mov.salida()) { -it },
        ) {
            Box(Modifier.fillMaxWidth().fondoCabecera().bajoLaHora()) {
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
                DropdownMenuItem(icono = Iconos.Descargar, text = { Text("Siguiente capítulo sin leer") }, onClick = {
                    menuDescarga = false; val l = seleccionados; seleccion = emptySet(); acciones.descargar(l, 1)
                })
                DropdownMenuItem(icono = Iconos.Descargar, text = { Text("Siguientes 5 sin leer") }, onClick = {
                    menuDescarga = false; val l = seleccionados; seleccion = emptySet(); acciones.descargar(l, 5)
                })
                DropdownMenuItem(icono = Iconos.Descargar, text = { Text("Todos los no leídos") }, onClick = {
                    menuDescarga = false; val l = seleccionados; seleccion = emptySet(); acciones.descargar(l, null)
                })
            }
        }
    }

    val cambiarPortada = rememberElegirPortada(almacen)
    MenuPortada(menuDe, { menuDe = null }) { c ->
        val uno = listOf(c)
        AccionesPortada(
            ver = { onOpen(c) }, compartir = { acciones.compartir(c) }, marcar = { acciones.marcar(uno, it) }, descargar = { acciones.descargar(uno, it) },
            categorias = { categoriasDe = listOf(c.id) }, editar = { editar = c }, portada = { cambiarPortada(c) }, escogerVarias = { seleccion = setOf(c.id) },
            quitar = if (onEliminar != null) ({ eliminar = uno }) else null,
            quitarDeInicio = { acciones.quitarDeInicio(uno) }, quitarDelHistorial = { acciones.quitarDelHistorial(uno) },
        )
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

/** Enlace pequeño al final del título de una sección. */
@Composable
private fun EnlaceSeccion(texto: String, onClick: () -> Unit) {
    LText(
        texto, EstiloDatos.copy(fontSize = 13.5.sp), Modifier.clip(CircleShape).clickable(role = androidx.compose.ui.semantics.Role.Button) { Tacto.tic(); onClick() }.padding(horizontal = 8.dp, vertical = 12.dp),
        color = MaterialTheme.colorScheme.primary, maxLines = 1,
    )
}

/** Dice dónde cae la luz de la apertura: el sitio de esta portada en la pantalla. */
private fun Modifier.caeLaLuz(radio: androidx.compose.ui.unit.Dp): Modifier = onGloballyPositioned { if (Hojeo.activo || Hojeo.destino == null) Hojeo.destino = it.boundsInRoot() to radio }

/** La hora va clara mientras tiene debajo la portada (solo cambia al cruzar). */
@Composable
private fun HoraSobrePortada(estado: androidx.compose.foundation.lazy.LazyListState, aSangre: Boolean) {
    val limite = with(LocalDensity.current) { 100.dp.toPx() }
    val encima by remember(estado, aSangre) { derivedStateOf { aSangre && estado.firstVisibleItemIndex == 0 && estado.firstVisibleItemScrollOffset < limite } }
    val vista = androidx.compose.ui.platform.LocalView.current
    val oscuro = TemaActual.oscuro; val tapada = EnInicio.tapada
    LaunchedEffect(encima, oscuro, tapada) { HoraClara.portada = encima; HoraClara.aplicar(vista) }
    DisposableEffect(Unit) { onDispose { HoraClara.portada = false; HoraClara.aplicar(vista) } }
}

/** La fecha, «Inicio» y el botón de añadir. Si llegaron capítulos, lo dice junto a la fecha y lleva a Novedades. */
@Composable
private fun CabeceraInicio(nuevos: Int, sobrePortada: Boolean, onNovedades: () -> Unit, onAdd: () -> Unit, onAddFolder: () -> Unit) {
    val hoy = remember { java.text.SimpleDateFormat("EEEE, d MMM", java.util.Locale("es")).format(java.util.Date()).replaceFirstChar { it.titlecase() }.trimEnd('.') }
    val tinta = if (sobrePortada) Color.White else LectorColors.Text
    Row(Modifier.fillMaxWidth().bajoLaHora().padding(start = MargenLateral, end = MargenLateral, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LText(hoy, EstiloDatos.copy(fontSize = 13.sp), color = if (sobrePortada) tinta.copy(alpha = 0.94f) else LectorColors.Muted, maxLines = 1)
                if (nuevos > 0) LText(
                    ", " + (if (nuevos == 1) "1 nuevo" else "$nuevos nuevos"), EstiloDatos.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    Modifier.clickable(interactionSource = null, indication = null, onClickLabel = "Ver novedades", role = androidx.compose.ui.semantics.Role.Button) { Tacto.tic(); onNovedades() }.heightIn(min = 40.dp).wrapContentHeight(),
                    color = tinta, maxLines = 1,
                )
            }
            TituloLetras("Inicio", LectorType.Display, color = tinta)
        }
        var menu by remember { mutableStateOf(false) }
        Box {
            if (sobrePortada) BotonCirculo(Icons.Rounded.Add, "Añadir", { menu = true }, tam = 42.dp, tinte = Color(0xFF17181A), relleno = Color.White.copy(alpha = 0.88f))
            else BotonCirculo(Icons.Rounded.Add, "Añadir", { menu = true }, tam = 42.dp)
            MenuShiori(menu, { menu = false }) {
                DropdownMenuItem({ Text("Añadir cómic") }, { menu = false; onAdd() }, icono = Trazos.Mas, detalle = ".cbz, .pdf")
                DropdownMenuItem({ Text("Añadir carpeta") }, { menu = false; onAddFolder() }, icono = Trazos.CarpetaMas)
            }
        }
    }
}

/** Lo último que lees: la portada de lado a lado, que se funde con el fondo de la app. En ella cae la luz de la apertura. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HeroeSangre(
    c: Comic, almacen: Almacen, alto: androidx.compose.ui.unit.Dp, elegido: Boolean,
    onOpen: () -> Unit, onRead: () -> Unit, onLong: () -> Unit, cabecera: @Composable () -> Unit,
) {
    val fondo = LectorColors.Bg
    // La portada sigue por debajo de «Seguir leyendo», ya casi fondo: el bloque mide menos que ella.
    Box(Modifier.fillMaxWidth().height(alto - 74.dp)) {
        Box(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).fillMaxWidth().height(alto).caeLaLuz(0.dp).origenTransicion().combinedClickable(onClickLabel = "Ver ficha", onLongClickLabel = "Más opciones", onLongClick = onLong, onClick = onOpen)) {
            ComicCover(c, almacen, Modifier.fillMaxSize(), androidx.compose.ui.graphics.RectangleShape, grande = true)
            // Dos velos quietos, sin capa aparte: oscuro bajo la hora y el fondo de la app abajo.
            Box(Modifier.matchParentSize().drawWithCache {
                // Se leen la fecha y el título aunque la portada sea blanca.
                val velo = 170.dp.toPx()
                val arriba = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.66f), 0.42f to Color.Black.copy(alpha = 0.56f), 0.62f to Color.Black.copy(alpha = 0.42f), 1f to Color.Transparent, startY = 0f, endY = velo)
                val abajo = Brush.verticalGradient(0.34f to fondo.copy(alpha = 0f), 0.62f to fondo.copy(alpha = 0.6f), 0.78f to fondo.copy(alpha = 0.9f), 0.96f to fondo, 1f to fondo)
                onDrawBehind { drawRect(arriba, size = androidx.compose.ui.geometry.Size(size.width, velo)); drawRect(abajo) }
            })
        }
        cabecera()
        Column(Modifier.align(Alignment.BottomStart).entraConHojear(0).padding(horizontal = MargenLateral + 3.dp)) {
            LText((if (c.leido > 0) "Seguir leyendo, " else "Para empezar, ") + c.textoPagina().replaceFirstChar { it.lowercase() }, EstiloDatos.copy(fontSize = 13.5.sp), color = LectorColors.Text, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            LText(c.titulo, LectorType.Display.copy(fontSize = 31.sp, lineHeight = 34.sp, letterSpacing = (-0.04).em), maxLines = 2)
            Spacer(Modifier.height(13.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonLeer(if (c.leido > 0) "Continuar" else "Empezar", onRead)
                val f = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                Box(
                    Modifier.height(46.dp).respuestaFlexible(f, 0.95f).esfera(CircleShape, LectorColors.Card)
                        .clickable(f, null, role = androidx.compose.ui.semantics.Role.Button) { Tacto.tic(); onOpen() }.padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) { LText("Ver ficha", EstiloPildora, maxLines = 1) }
            }
        }
        if (elegido) MarcaSeleccion(true, Modifier.align(Alignment.CenterEnd).padding(end = MargenLateral))
    }
}

/** Sin nada aún: el signo, con el botón para añadir. */
@Composable
private fun InicioVacio(onAdd: () -> Unit, modifier: Modifier) {
    val dato = remember { DatoPortada("Hola", "añade un cómic o busca uno en Explorar") }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val alto = maxHeight
        SideEffect { Hojeo.debajo = DebajoDeHojear(dato, alto) }
        DisposableEffect(Unit) { onDispose { Hojeo.debajo = null } }
        Portada(dato, alto, boton = Triple("Añadir cómic", Icons.Rounded.Add, onAdd))
    }
}
