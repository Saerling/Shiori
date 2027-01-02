package com.example.lector.ui

import com.example.lector.Tri
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.floor
import kotlin.math.roundToInt
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import com.example.lector.ui.ListaPiezas as LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import com.example.lector.ui.RejillaPiezas as LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import com.example.lector.ui.Icons
import com.example.lector.ui.OpcionMenu as DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.AccionesCapitulos
import com.example.lector.Actualizador
import com.example.lector.Agrupar
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.ConsultaBiblioteca
import com.example.lector.Descargas
import com.example.lector.Orden
import com.example.lector.Vista
import com.example.lector.estadoPublicacion
import com.example.lector.ext.ExtManager
import com.example.lector.ext.bandera
import com.example.lector.nombreVista
import com.example.lector.progresoDe
import kotlinx.coroutines.launch

/** Una pestaña de la biblioteca: una categoría (o una fuente / un estado, según la agrupación). */
private class GrupoBiblioteca(
    val clave: String, val nombre: String, val comics: List<Comic>, val categoriaId: String?,
    /** Lo que se revisa al tirar hacia abajo en la pestaña (ver [Actualizador.iniciar]); null = todo. */
    val revision: String? = categoriaId,
)

private fun nombreOrden(o: Orden) = when (o) {
    Orden.TITULO -> "Alfabético"
    Orden.ULTIMO_LEIDO -> "Leído por última vez"
    Orden.PROGRESO -> "Progreso"
    Orden.ANADIDO -> "Fecha de añadido"
    Orden.SIN_LEER -> "Capítulos sin leer"
    Orden.TOTAL_CAPITULOS -> "Total de capítulos"
    Orden.ULTIMO_CAPITULO -> "Último capítulo"
    Orden.ULTIMA_REVISION -> "Última revisión"
    Orden.ALEATORIO -> "Aleatorio"
}

private fun nombreAgrupar(a: Agrupar) = when (a) {
    Agrupar.CATEGORIA -> "Categoría"
    Agrupar.FUENTE -> "Fuente"
    Agrupar.ESTADO -> "Estado"
    Agrupar.NINGUNO -> "Sin agrupar"
}

/** Orden de la biblioteca. Es estable: filtrar lo ordenado da lo mismo que ordenar lo filtrado. */
private fun ordenarBiblioteca(l: List<Comic>, orden: Orden, asc: Boolean, semilla: Long): List<Comic> {
    val r = when (orden) {
        Orden.TITULO -> {
            val claves = HashMap<String, String>(l.size)
            l.forEach { claves[it.id] = it.titulo.lowercase() }
            l.sortedWith { a, b -> com.example.lector.Cbz.compararNatural(claves.getValue(a.id), claves.getValue(b.id)) }
        }
        Orden.ULTIMO_LEIDO -> l.sortedBy { it.leido }
        Orden.PROGRESO -> l.sortedBy { progresoDe(it) }
        Orden.ANADIDO -> l.sortedBy { it.anadido }
        Orden.SIN_LEER -> l.sortedBy { it.sinLeer }
        Orden.TOTAL_CAPITULOS -> l.sortedBy { it.paginas }
        Orden.ULTIMO_CAPITULO -> l.sortedBy { it.ultimoCapitulo }
        Orden.ULTIMA_REVISION -> l.sortedBy { it.ultimaRevision }
        Orden.ALEATORIO -> l.shuffled(java.util.Random(semilla))
    }
    return if (asc) r else r.asReversed()
}

/**
 * Biblioteca (como la de Komikku/TachiyomiSY):
 *  - pestañas por categoría (o agrupada por fuente o por estado) con su número de entradas;
 *  - filtros de tres estados, orden y opciones de vista en una hoja (Filtro / Ordenar / Mostrar);
 *  - insignias de capítulos sin leer, descargados, idioma y «Local», y botón de continuar sobre la portada;
 *  - búsqueda con operadores ("frase", -excluir, fuente:, autor:, genero:);
 *  - mantener pulsado = selección múltiple: categorías, marcar leído / no leído, descargar, migrar, borrar;
 *  - deslizar hacia abajo busca capítulos nuevos de la pestaña.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun BibliotecaScreen(
    comics: List<Comic>,
    almacen: Almacen,
    ext: ExtManager,
    alAbrir: (Comic) -> Unit,
    alLeer: (Comic) -> Unit,
    alAnadir: () -> Unit,
    alAnadirCarpeta: () -> Unit,
    alEditarCategorias: () -> Unit,
    alVista: () -> Unit,
    alMigrar: (Comic) -> Unit,
    alEliminar: (Comic) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var consulta by rememberSaveable { mutableStateOf("") }
    var buscando by rememberSaveable { mutableStateOf(false) }
    var mostrarOcultas by remember { mutableStateOf(false) }
    var seleccion by remember { mutableStateOf(emptySet<String>()) }
    var filtros by remember { mutableStateOf(false) }
    var eligiendoGrupo by remember { mutableStateOf(false) }
    // «Escoger varias» del menú: se empieza sin ninguna.
    var escogiendo by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var dialogoCategorias by remember { mutableStateOf(false) }
    var confirmarBorrado by remember { mutableStateOf(false) }
    var menuDescarga by remember { mutableStateOf(false) }
    var seguimiento by remember { mutableStateOf<Comic?>(null) }

    val version = almacen.version
    val categorias = remember(version) { almacen.categorias() }
    val asignaciones = remember(version) { almacen.asignaciones() }
    val conSeguimiento = remember(version) { almacen.idsConSeguimiento() }
    val descargas = remember(version, Descargas.version.value) { almacen.conteoDescargas() }
    val fuentes = ext.fuentes
    // Idioma por fuente, calculado una vez (antes se buscaba en toda la lista por cada manga en cada repintado).
    val idiomaDe = remember(fuentes) { fuentes.associate { it.id to it.lang } }
    fun nombreFuente(c: Comic) = if (!c.enLinea) "Local" else ext.nombreDe(c.fuenteId)
    fun descargasDe(c: Comic) = if (!c.enLinea) 0 else descargas["${c.fuenteId}|${c.urlManga}"] ?: 0

    // ---- Qué se ve ----
    val ocultas = categorias.filter { it.oculta }.map { it.id }.toSet()
    val fusionadas = remember(ext.fusionVersion, version) { ext.fusionadas(almacen.clavesEnLinea()) }
    val visibles = remember(comics, asignaciones, ocultas, mostrarOcultas, fusionadas) {
        comics.filter { c -> (mostrarOcultas || asignaciones[c.id].orEmpty().none { it in ocultas }) && "${c.fuenteId}|${c.urlManga}" !in fusionadas }
    }
    // Se busca cuando dejas de teclear un instante, no en cada letra (borrar todo sí es al momento).
    val buscada by androidx.compose.runtime.produceState(consulta, consulta) { if (consulta.isNotBlank()) kotlinx.coroutines.delay(140); value = consulta }
    val q = remember(buscada) { ConsultaBiblioteca(buscada) }
    val orden = almacen.orden
    val asc = almacen.ordenAscendente
    var semilla by rememberSaveable { mutableStateOf(System.currentTimeMillis()) } // otra solo al volver a elegir «Aleatorio»
    // Se ordena una vez y se busca sobre lo ya ordenado: ordenar miles de títulos en cada letra era lo que trababa el teclado.
    val ordenados = remember(visibles, orden, asc, semilla) { ordenarBiblioteca(visibles, orden, asc, semilla) }
    val filtrados = remember(
        ordenados, q, version, descargas, almacen.fDescargados, almacen.fSinLeer, almacen.fEmpezados,
        almacen.fTerminados, almacen.fSeguimiento, almacen.fLocales, fuentes, ext.nombres.version,
    ) {
        ordenados.filter { c ->
            (q.vacia || q.coincide(c, nombreFuente(c))) &&
                almacen.fDescargados.deja(!c.enLinea || descargasDe(c) > 0) &&
                almacen.fSinLeer.deja(c.sinLeer > 0) &&
                almacen.fEmpezados.deja(c.ultimaPagina > 0) &&
                almacen.fTerminados.deja(c.terminado()) &&
                almacen.fSeguimiento.deja(c.id in conSeguimiento) &&
                almacen.fLocales.deja(!c.enLinea)
        }
    }
    val agrupar = almacen.agrupar
    val grupos: List<GrupoBiblioteca> = remember(filtrados, agrupar, categorias, asignaciones, mostrarOcultas, fuentes, ext.nombres.version) {
        when (agrupar) {
            Agrupar.CATEGORIA -> {
                val visiblesCats = categorias.filter { mostrarOcultas || !it.oculta }
                val idsCats = visiblesCats.map { it.id }.toSet()
                val sinCategoria = filtrados.filter { c -> asignaciones[c.id].orEmpty().none { it in idsCats } }
                buildList {
                    if (sinCategoria.isNotEmpty() || visiblesCats.isEmpty()) add(GrupoBiblioteca("", "Predeterminada", sinCategoria, null, Actualizador.SIN_CATEGORIA))
                    visiblesCats.forEach { cat ->
                        add(GrupoBiblioteca(cat.id, cat.nombre + if (cat.oculta) " •" else "", filtrados.filter { cat.id in asignaciones[it.id].orEmpty() }, cat.id))
                    }
                }
            }
            Agrupar.FUENTE -> filtrados.groupBy { if (it.enLinea) it.fuenteId else 0L }.map { (id, l) ->
                GrupoBiblioteca("f$id", if (id == 0L) "Local" else ext.nombreDe(id), l, null, Actualizador.DE_FUENTE + id)
            }.sortedBy { it.nombre.lowercase() }
            Agrupar.ESTADO -> filtrados.groupBy { if (it.enLinea) estadoPublicacion(it.estado) else "Local" }.map { (n, l) ->
                GrupoBiblioteca("e$n", n, l, null, Actualizador.DE_ESTADO + n)
            }.sortedBy { it.nombre }
            Agrupar.NINGUNO -> listOf(GrupoBiblioteca("todo", "Biblioteca", filtrados, null))
        }.ifEmpty { listOf(GrupoBiblioteca("", "Predeterminada", emptyList(), null, Actualizador.SIN_CATEGORIA)) }
    }

    // Se vuelve a la pestaña en la que estabas (también al salir de la biblioteca o cerrar la app).
    val inicial = remember { grupos.indexOfFirst { it.clave == almacen.ultimaPestanaBiblioteca }.coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = inicial) { grupos.size }
    val gruposActuales by rememberUpdatedState(grupos)
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { p -> gruposActuales.getOrNull(p)?.let { almacen.ultimaPestanaBiblioteca = it.clave } }
    }
    val grupoActual = grupos.getOrNull(pager.currentPage.coerceAtMost(grupos.lastIndex)) ?: grupos.first()
    val seleccionados = remember(seleccion, comics) { comics.filter { it.id in seleccion } }
    if (seleccion.isNotEmpty() && escogiendo) SideEffect { escogiendo = false }
    val enSeleccion = seleccion.isNotEmpty() || escogiendo
    BackHandler(enabled = enSeleccion && !GestoAtras.hayEncima) { seleccion = emptySet(); escogiendo = false }
    BackHandler(enabled = !enSeleccion && buscando && !GestoAtras.hayEncima) { buscando = false; consulta = "" }

    fun alternar(c: Comic) { seleccion = if (c.id in seleccion) seleccion - c.id else seleccion + c.id }

    // Mantener pulsada una portada abre su menú; «Escoger varias» pasa a la selección múltiple.
    var menuDe by remember { mutableStateOf<Pair<Comic, androidx.compose.ui.geometry.Rect?>?>(null) }
    var editar by remember { mutableStateOf<Comic?>(null) }
    // Lo que tocan las hojas de categorías y de quitar cuando salen de ese menú, sin selección.
    var deMenu by remember { mutableStateOf(emptyList<Comic>()) }
    val acciones = com.example.lector.ui.home.rememberAccionesInicio(almacen, ext, com.example.lector.ui.home.rememberOcultosInicio())
    val pulso = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun largo(c: Comic) { pulso.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); if (enSeleccion) alternar(c) else menuDe = c to OrigenToque.rect.also { OrigenToque.rect = null } }

    val filtrosActivos = listOf(almacen.fDescargados, almacen.fSinLeer, almacen.fEmpezados, almacen.fTerminados, almacen.fSeguimiento, almacen.fLocales)
        .count { it != com.example.lector.Tri.IGNORAR }

    // ---- Acciones de la selección ----
    fun marcar(leido: Boolean) {
        AccionesCapitulos.marcarSeries(ctx, seleccionados, leido)
        seleccion = emptySet()
    }

    fun descargar(soloNoLeidos: Boolean, maximo: Int?) {
        val lista = seleccionados
        seleccion = emptySet()
        AccionesCapitulos.descargarSeries(ctx, lista, soloNoLeidos, maximo)
    }

    // Tirar hacia abajo revisa lo de esta pestaña (como Komikku), también si es una fuente, un estado o «Predeterminada».
    fun revisarPestana() {
        if (Actualizador.corriendo) return
        if (comics.isNotEmpty() && grupoActual.comics.isNotEmpty() && grupoActual.comics.none { it.enLinea }) {
            Avisos.mostrar("Los cómics de tu celular no tienen capítulos que buscar"); return
        }
        Actualizador.iniciar(ctx, grupoActual.revision)
    }

    val anchoPantalla = LocalConfiguration.current.screenWidthDp

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().bajoLaHora()) {
            // ---- Cabecera ----
            val acentoCab = MaterialTheme.colorScheme.primary
            CabeceraCambiante(seleccion.size, seleccion = { n ->
                CabeceraSeleccion(
                    n, onCerrar = { seleccion = emptySet(); escogiendo = false },
                    onTodo = { seleccion = seleccion + grupoActual.comics.map { it.id } },
                    onInvertir = { seleccion = grupoActual.comics.map { it.id }.toSet() - seleccion },
                )
            }) {
                Row(
                    Modifier.fillMaxWidth().padding(start = MargenLateral, end = 16.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BloqueTitulo(
                        "Biblioteca", null,
                        Modifier.weight(1f).pressable(onLongClick = { mostrarOcultas = !mostrarOcultas }) {},
                    ) {
                        if (Actualizador.corriendo) TextoRevision(EstiloFilaSub.copy(fontSize = 12.sp), Tonos.Secundario)
                        else Row(verticalAlignment = Alignment.CenterVertically) {
                            val estiloSub = EstiloFilaSub.copy(fontSize = 12.sp)
                            Odometro("${filtrados.size}", estiloSub, color = Tonos.Secundario)
                            LText(if (filtrados.size == 1) " entrada" else " entradas", estiloSub, color = Tonos.Secundario, maxLines = 1)
                            if (mostrarOcultas) LText(" · ocultas visibles", estiloSub, color = acentoCab, maxLines = 1)
                        }
                    }
                    PastillaCabecera {
                    BotonCabecera(if (buscando) Icons.Rounded.Close else Icons.Rounded.Search, "Buscar", buscando) {
                        buscando = !buscando; if (!buscando) consulta = ""
                    }
                    Box {
                        BotonCabecera(com.example.lector.ui.actualizaciones.IconoFiltrar, "Filtrar y ordenar", filtrosActivos > 0) { filtros = true }
                        // Como en la muestra: qué se ve y en qué orden, en un solo menú que no se cierra al tocar.
                        MenuShiori(filtros, { filtros = false }) {
                            @Composable fun filtro(icono: androidx.compose.ui.graphics.vector.ImageVector, t: String, e: Tri, f: (Tri) -> Unit) = DropdownMenuItem(
                                { Text(t) }, { f(e.siguiente()) }, icono = icono, elegida = e != Tri.IGNORAR, detalle = if (e == Tri.EXCLUIR) "Sin estos" else null,
                                marca = when (e) { Tri.INCLUIR -> Trazos.Listo; Tri.EXCLUIR -> Trazos.Cerrar; Tri.IGNORAR -> null },
                            )
                            filtro(Trazos.Bajar, "Descargados", almacen.fDescargados) { almacen.fDescargados = it }
                            filtro(Trazos.Ojo, "Sin leer", almacen.fSinLeer) { almacen.fSinLeer = it }
                            filtro(Trazos.Play, "Empezados", almacen.fEmpezados) { almacen.fEmpezados = it }
                            filtro(Trazos.Visto, "Terminados", almacen.fTerminados) { almacen.fTerminados = it }
                            filtro(Trazos.Recargar, "Con seguimiento", almacen.fSeguimiento) { almacen.fSeguimiento = it }
                            filtro(Trazos.Carpeta, "Cómics locales", almacen.fLocales) { almacen.fLocales = it }
                            RayaMenu()
                            Orden.entries.forEach { o ->
                                DropdownMenuItem(
                                    { Text(nombreOrden(o)) },
                                    {
                                        if (o == Orden.ALEATORIO) semilla = System.currentTimeMillis()
                                        if (orden == o) almacen.ordenAscendente = !asc else almacen.orden = o
                                    },
                                    icono = if (o == Orden.ALEATORIO) Trazos.Dado else Trazos.Orden, elegida = orden == o,
                                    marca = if (orden != o) null else if (asc) Trazos.Subir else Trazos.Bajar,
                                )
                            }
                        }
                        if (filtrosActivos > 0) Box(
                            Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(acentoCab),
                            Alignment.Center,
                        ) { LText("$filtrosActivos", LectorType.Label.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onPrimary) }
                    }
                    Box {
                        BotonCabecera(Icons.Rounded.MoreVert, "Más", false) { menu = true }
                        MenuShiori(expanded = menu, onDismissRequest = { menu = false }) {
                            @Composable fun op(icono: androidx.compose.ui.graphics.vector.ImageVector, t: String, d: String? = null, f: () -> Unit) =
                                DropdownMenuItem({ Text(t) }, { menu = false; f() }, icono = icono, detalle = d)
                            op(Trazos.Cuadricula, "Cómo se ve", f = alVista)
                            op(Trazos.Capas, "Agrupar por", nombreAgrupar(agrupar)) { eligiendoGrupo = true }
                            op(Trazos.Lapiz, "Editar categorías", f = alEditarCategorias)
                            op(if (mostrarOcultas) Trazos.OjoNo else Trazos.Ojo, if (mostrarOcultas) "Esconder categorías ocultas" else "Mostrar categorías ocultas") { mostrarOcultas = !mostrarOcultas }
                            RayaMenu()
                            op(Trazos.Dado, "Abrir una al azar") { grupoActual.comics.randomOrNull()?.let(alAbrir) ?: Avisos.mostrar("No hay nada en esta pestaña") }
                            op(Trazos.Otra, "Buscar capítulos nuevos") { Actualizador.iniciar(ctx) }
                            if (grupoActual.revision != null && grupos.size > 1) op(Trazos.Otra, "Revisar solo «${grupoActual.nombre}»") { revisarPestana() }
                            op(Trazos.Doble, "Escoger varias") { escogiendo = true }
                            RayaMenu()
                            op(Trazos.Mas, "Añadir cómic", f = alAnadir)
                            op(Trazos.CarpetaMas, "Añadir carpeta", f = alAnadirCarpeta)
                        }
                        MenuShiori(eligiendoGrupo, { eligiendoGrupo = false }) {
                            Agrupar.entries.forEach { a -> DropdownMenuItem({ Text(nombreAgrupar(a)) }, { eligiendoGrupo = false; almacen.agrupar = a }, elegida = a == agrupar) }
                        }
                    }
                    }
                }
            }
            AnimatedVisibility(
                visible = buscando && !enSeleccion,
                enter = if (Mov.reducido) fadeIn() else expandVertically(Muelles.espacial()) + fadeIn(Muelles.efectos()),
                exit = if (Mov.reducido) fadeOut() else shrinkVertically(Muelles.espacialRapido()) + fadeOut(Muelles.efectos()),
            ) {
                Box(Modifier.padding(horizontal = MargenLateral - 8.dp, vertical = 6.dp)) {
                    CampoBusqueda(consulta, { consulta = it }, "Título, autor:, genero:, fuente:, -excluir")
                }
            }

            // ---- Pestañas: píldoras con un indicador de acento que se estira y se desliza con el pager ----
            if (grupos.size > 1) {
                val etiquetas = remember(grupos) { grupos.map { it.nombre } }
                val cuentas = remember(grupos) { grupos.map { it.comics.size } }
                LibraryTabChips(
                    etiquetas, if (almacen.conteoCategorias) cuentas else null,
                    pager.currentPage, modifier = Modifier.pieza(1).padding(top = 2.dp, bottom = 12.dp),
                    onSelect = { i ->
                        scope.launch {
                            if (Mov.reducido) pager.scrollToPage(i) else pager.animateScrollToPage(i, animationSpec = Muelles.espacialLento())
                        }
                    },
                )
            } else Spacer(Modifier.height(8.dp))

            // ---- Contenido ----
            val estadoTirar = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
            val tirado = rememberTirado()
            PullToRefreshBox(
                state = estadoTirar,
                indicator = { IndicadorTirar(estadoTirar, tirado.value, Modifier.align(Alignment.TopCenter), null) },
                isRefreshing = tirado.value,
                onRefresh = { tirado.value = true; revisarPestana() },
                modifier = Modifier.weight(1f),
            ) {
                if (comics.isEmpty()) {
                    VacioBiblioteca("Tu biblioteca está vacía", "Añade cómics .cbz o mangas desde Explorar (corazón «En biblioteca»).", "Añadir cómic", alAnadir)
                } else HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { grupos.getOrNull(it)?.clave ?: it }) { pagina ->
                    val g = grupos.getOrNull(pagina) ?: return@HorizontalPager
                    if (g.comics.isEmpty()) {
                        if (!q.vacia || filtrosActivos > 0) VacioBiblioteca("Sin resultados", "Nada coincide con la búsqueda o los filtros.")
                        else VacioBiblioteca("Categoría vacía", "Mantén pulsada una entrada de otra pestaña y usa «Categorías» para traerla aquí.")
                    } else if (almacen.vista == Vista.LISTA) {
                        val estadoLista = androidx.compose.foundation.lazy.rememberLazyListState()
                        Box(Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.fillMaxSize(), state = estadoLista, contentPadding = PaddingValues(top = 2.dp, bottom = 190.dp)) {
                            itemsAnimados(g.comics, key = { it.id }) { c ->
                                FilaBiblioteca(
                                    c, almacen, c.id in seleccion, descargasDe(c), if (c.enLinea) idiomaDe[c.fuenteId] else null,
                                    onClick = { if (enSeleccion) alternar(c) else alAbrir(c) },
                                    onLargo = { largo(c) }, onContinuar = { alLeer(c) },
                                )
                            }
                        }
                        BarraDesplazamiento(estadoLista, Modifier.padding(bottom = 76.dp))
                        }
                    } else {
                        val columnas = almacen.columnas
                        val estadoRejilla = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                        Box(Modifier.fillMaxSize()) {
                        LazyVerticalGrid(
                            state = estadoRejilla,
                            columns = if (columnas == 0) GridCells.Adaptive(if (anchoPantalla > 600) 150.dp else 112.dp) else GridCells.Fixed(columnas),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = MargenLateral, end = MargenLateral, top = 4.dp, bottom = 190.dp),
                            horizontalArrangement = Arrangement.spacedBy(HuecoTarjetas),
                            verticalArrangement = Arrangement.spacedBy(if (almacen.vista == Vista.CUADRICULA_COMODA) 18.dp else HuecoTarjetas),
                        ) {
                            itemsAnimados(g.comics, key = { it.id }) { c ->
                                CeldaBiblioteca(
                                    c, almacen, almacen.vista, c.id in seleccion, descargasDe(c),
                                    if (c.enLinea) idiomaDe[c.fuenteId] else null,
                                    onClick = { if (enSeleccion) alternar(c) else alAbrir(c) },
                                    onLargo = { largo(c) }, onContinuar = { alLeer(c) },
                                )
                            }
                        }
                        BarraDesplazamiento(estadoRejilla, Modifier.padding(bottom = 76.dp))
                        }
                    }
                }
            }
        }

        // ---- Barra de acciones de la selección ----
        val unoEnLinea = seleccionados.singleOrNull()?.takeIf { it.enLinea }
        val unoLocal = seleccionados.singleOrNull()?.takeIf { !it.enLinea }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 76.dp)) {
            BarraAcciones(
                visible = seleccion.isNotEmpty(),
                acciones = buildList {
                    add(AccionBarra(Icons.Rounded.Menu, "Categorías") { dialogoCategorias = true })
                    add(AccionBarra(Icons.Rounded.Check, "Leído") { marcar(true) })
                    add(AccionBarra(Iconos.OjoTachado, "No leído") { marcar(false) })
                    if (seleccionados.any { it.enLinea }) add(AccionBarra(Iconos.Descargar, "Descargar") { menuDescarga = true })
                    if (unoEnLinea != null) add(AccionBarra(Icons.Rounded.Refresh, "Migrar") { seleccion = emptySet(); alMigrar(unoEnLinea) })
                    if (unoLocal != null) add(AccionBarra(Icons.Rounded.Star, "Seguimiento") { seguimiento = unoLocal })
                    add(AccionBarra(Icons.Rounded.Delete, "Quitar") { confirmarBorrado = true })
                },
            )
            MenuShiori(expanded = menuDescarga, onDismissRequest = { menuDescarga = false }) {
                DropdownMenuItem(icono = Iconos.Descargar, text = { Text("Siguiente capítulo sin leer") }, onClick = { menuDescarga = false; descargar(true, 1) })
                DropdownMenuItem(icono = Iconos.Descargar, text = { Text("Siguientes 5 sin leer") }, onClick = { menuDescarga = false; descargar(true, 5) })
                DropdownMenuItem(icono = Iconos.Descargar, text = { Text("Todos los no leídos") }, onClick = { menuDescarga = false; descargar(true, null) })
                DropdownMenuItem(icono = Iconos.Descargar, text = { Text("Todos") }, onClick = { menuDescarga = false; descargar(false, null) })
            }
        }
    }

    val cambiarPortada = rememberElegirPortada(almacen)
    MenuPortada(menuDe, { menuDe = null }) { c ->
        val uno = listOf(c)
        AccionesPortada(
            ver = { alAbrir(c) }, compartir = { acciones.compartir(c) }, marcar = { acciones.marcar(uno, it) }, descargar = { acciones.descargar(uno, it) },
            categorias = { deMenu = uno; dialogoCategorias = true }, editar = { editar = c }, portada = { cambiarPortada(c) }, escogerVarias = { seleccion = setOf(c.id) },
            quitar = { deMenu = uno; confirmarBorrado = true },
            migrar = if (c.enLinea) ({ alMigrar(c) }) else null, seguimiento = if (!c.enLinea) ({ seguimiento = c }) else null,
            quitarDelHistorial = { acciones.quitarDelHistorial(uno) },
        )
    }
    editar?.let { c -> com.example.lector.ui.home.DialogoEditarInicio(c, almacen) { editar = null } }

    // ---- Hoja: Filtro / Ordenar / Mostrar ----
    // ---- Categorías de los seleccionados (todos / algunos / ninguno) ----
    if (dialogoCategorias) {
        val seleccionados = deMenu.ifEmpty { seleccionados }
        fun cerrar() { dialogoCategorias = false; deMenu = emptyList() }
        val ids = seleccionados.map { it.id }
        val inicial = remember {
            categorias.associate { cat ->
                val cuantos = ids.count { cat.id in asignaciones[it].orEmpty() }
                cat.id to when {
                    ids.isNotEmpty() && cuantos == ids.size -> ToggleableState.On
                    cuantos == 0 -> ToggleableState.Off
                    else -> ToggleableState.Indeterminate
                }
            }
        }
        var estados by remember { mutableStateOf(inicial) }
        DialogoAlerta(
            onDismissRequest = { cerrar() },
            title = { Text("Categorías") },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    if (categorias.isEmpty()) Text("Aún no hay categorías. Pulsa «Editar» para crearlas.")
                    categorias.forEach { cat ->
                        val e = estados[cat.id] ?: ToggleableState.Off
                        Row(
                            Modifier.fillMaxWidth().pressable {
                                estados = estados + (cat.id to if (e == ToggleableState.On) ToggleableState.Off else ToggleableState.On)
                            }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TriStateCheckbox(state = e, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(cat.nombre + if (cat.oculta) " (oculta)" else "")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val agregar = estados.filter { it.value == ToggleableState.On }.keys
                    val quitar = estados.filter { it.value == ToggleableState.Off }.keys
                    almacen.modificarCategorias(ids.toSet(), agregar, quitar)
                    seleccion = emptySet()
                    cerrar()
                }) { Text("Guardar") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { cerrar(); alEditarCategorias() }) { Text("Editar") }
                    TextButton(onClick = { cerrar() }) { Text("Cancelar") }
                }
            },
        )
    }

    // ---- Quitar de la biblioteca ----
    if (confirmarBorrado) {
        val seleccionados = deMenu.ifEmpty { seleccionados }
        fun cerrar() { confirmarBorrado = false; deMenu = emptyList() }
        var tambienDescargas by remember { mutableStateOf(false) }
        val unico = seleccionados.singleOrNull()
        DialogoAlerta(
            onDismissRequest = { cerrar() },
            title = { Text("Quitar de la biblioteca") },
            text = {
                Column {
                    Text(if (unico != null) "¿Quitar «${unico.titulo}»?" else "¿Quitar ${seleccionados.size} entradas?")
                    if (seleccionados.any { !it.enLinea }) {
                        Spacer(Modifier.height(6.dp))
                        Text("Los cómics locales se borran de la app (el archivo original de tu teléfono no se toca).", style = MaterialTheme.typography.bodySmall)
                    }
                    if (seleccionados.any { it.enLinea }) Row(
                        Modifier.fillMaxWidth().pressable { tambienDescargas = !tambienDescargas }.padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CasillaShiori(checked = tambienDescargas, onCheckedChange = { tambienDescargas = it })
                        Text("Borrar también los capítulos descargados")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val lista = seleccionados; val descargas = tambienDescargas
                    com.example.lector.Persistencia.enFondo {
                        if (descargas) lista.forEach { c -> if (c.enLinea) almacen.borrarDescargasDe(c.fuenteId, c.urlManga.orEmpty()) }
                        almacen.eliminarVarios(lista.mapTo(HashSet()) { it.id })
                    }
                    seleccion = emptySet()
                    cerrar()
                }) { Text("Quitar") }
            },
            dismissButton = { TextButton(onClick = { cerrar() }) { Text("Cancelar") } },
        )
    }

    seguimiento?.let { c -> DialogoSeguimientoComic(c, almacen) { seguimiento = null; seleccion = emptySet() } }
}

// ───────────────────── Estado vacío ─────────────────────

/** Vacio : texto centrado y, si hay, la píldora de acción. */
@Composable
private fun VacioBiblioteca(titulo: String, texto: String, accion: String? = null, onAccion: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Vacio(Modifier.entrada(0).padding(top = 24.dp, bottom = 160.dp), texto, titulo, accion, onAccion)
    }
}

/** «Cómo se ve»: la biblioteca a tu gusto. */
@Composable
fun VistaBibliotecaScreen(almacen: Almacen, onBack: () -> Unit) = PaginaAjustes("Cómo se ve", onBack) {
    ListaFilas { Vista.entries.forEach { v -> FilaRadio(nombreVista(v), almacen.vista == v) { almacen.elegirVista(v) } } }
    Spacer(Modifier.height(8.dp))
    ListaFilas {
        if (almacen.vista != Vista.LISTA) FilaPasos("Columnas", if (almacen.columnas == 0) "Auto" else almacen.columnas.toString(), { almacen.elegirColumnas(if (almacen.columnas <= 2) 0 else almacen.columnas - 1) }, {
            almacen.elegirColumnas(if (almacen.columnas == 0) 2 else (almacen.columnas + 1).coerceAtMost(6))
        })
        FilaSwitch("Insignias", "El número de lo que falta", almacen.insigniaSinLeer) { almacen.insigniaSinLeer = it }
        FilaSwitch("Mostrar el progreso", null, almacen.mostrarPagina) { almacen.elegirMostrarPagina(it) }
        FilaSwitch("Botón de continuar leyendo", null, almacen.botonContinuar) { almacen.botonContinuar = it }
        FilaSwitch("Número de entradas en las pestañas", null, almacen.conteoCategorias) { almacen.conteoCategorias = it }
    }
    TituloSeccion("Más insignias")
    ListaFilas {
        FilaSwitch("Capítulos descargados", null, almacen.insigniaDescargas) { almacen.insigniaDescargas = it }
        FilaSwitch("Idioma de la fuente", null, almacen.insigniaIdioma) { almacen.insigniaIdioma = it }
        FilaSwitch("Cómic local", null, almacen.insigniaLocal) { almacen.insigniaLocal = it }
        FilaSwitch("Porcentaje de progreso", null, almacen.insigniaProgreso) { almacen.elegirInsigniaProgreso(it) }
    }
}
