package com.example.lector.ui

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import com.example.lector.ui.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.lector.Almacen
import com.example.lector.EscalaPagina
import com.example.lector.InvertirZonas
import com.example.lector.ModoVisor
import com.example.lector.Orientacion
import com.example.lector.Teclas
import com.example.lector.Tinte
import com.example.lector.ZonasToque
import com.example.lector.colorFondo
import com.example.lector.colorTinte
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** Un capítulo que el visor sabe abrir. */
class CapVisor(val clave: String, val nombre: String, val origen: OrigenPaginas)

/** Lo que el visor puede hacer además de leer (depende de si es un cómic local o un manga de una fuente). */
class AccionesVisor(
    /** Dirección web del capítulo (null = no tiene). */
    val urlWeb: (suspend (Int) -> String?)? = null,
    val estaMarcado: ((Int) -> Boolean)? = null,
    val alternarMarca: ((Int) -> Unit)? = null,
    /** Usar una página como portada de la serie (solo si está en la biblioteca). */
    val usarComoPortada: (suspend (ByteArray) -> Unit)? = null,
    val esLeido: ((Int) -> Boolean)? = null,
    /** Página por la que iba un capítulo a medias (0 = desde el principio). */
    val paginaGuardada: ((Int) -> Int)? = null,
    /** Al salir del lector o de la app: momento de poner al día lo que se ve fuera de él. */
    val alPausar: (() -> Unit)? = null,
    /** Cabeceras de la fuente para abrir el capítulo en el WebView (Cloudflare, captchas). */
    val cabecerasWeb: Map<String, String> = emptyMap(),
    /** Buscar este manga en las demás fuentes (p. ej. si aquí el capítulo está bloqueado). */
    val buscarEnOtras: (() -> Unit)? = null,
)

private data class RefPagina(val indice: Int, val mitad: Int)

private sealed interface ItemVisor {
    // [c]: índice del capítulo al que pertenece (en la tira continua conviven varios; -1 = el actual).
    data class Pagina(val ref: RefPagina, val c: Int = -1) : ItemVisor
    data class Transicion(val siguiente: Boolean, val c: Int = -1) : ItemVisor
}

private enum class AccionToque { SIGUIENTE, ANTERIOR, MENU }

private val ModoVisor.paginado: Boolean
    get() = this == ModoVisor.DERECHA_IZQUIERDA || this == ModoVisor.IZQUIERDA_DERECHA || this == ModoVisor.VERTICAL

fun nombreModoVisor(m: ModoVisor) = when (m) {
    ModoVisor.DERECHA_IZQUIERDA -> "Paginado, de derecha a izquierda (manga)"
    ModoVisor.IZQUIERDA_DERECHA -> "Paginado, de izquierda a derecha (cómic)"
    ModoVisor.VERTICAL -> "Paginado vertical"
    ModoVisor.WEBTOON -> "Webtoon (tira continua)"
    ModoVisor.CONTINUO -> "Vertical continuo (con separación)"
}

/**
 * Zonas de toque de Mihon/Komikku. Las coordenadas son relativas (0..1). En los modos de derecha a izquierda la
 * pantalla se invierte en horizontal, igual que en Komikku.
 */
private fun zonaDe(fx0: Float, fy0: Float, zonas: ZonasToque, invertir: InvertirZonas, modo: ModoVisor): AccionToque {
    if (zonas == ZonasToque.DESACTIVADO) return AccionToque.MENU
    val rtl = modo == ModoVisor.DERECHA_IZQUIERDA
    val invH = (invertir == InvertirZonas.HORIZONTAL || invertir == InvertirZonas.AMBOS) xor rtl
    val invV = invertir == InvertirZonas.VERTICAL || invertir == InvertirZonas.AMBOS
    val x = if (invH) 1f - fx0 else fx0
    val y = if (invV) 1f - fy0 else fy0
    fun en(l: Float, t: Float, r: Float, b: Float) = x in l..r && y in t..b
    val t = 1f / 3f
    return when (zonas) {
        ZonasToque.AUTOMATICO, ZonasToque.L -> when {
            en(0f, t, t, 2 * t) || en(0f, 0f, 1f, t) -> AccionToque.ANTERIOR
            en(2 * t, t, 1f, 2 * t) || en(0f, 2 * t, 1f, 1f) -> AccionToque.SIGUIENTE
            else -> AccionToque.MENU
        }
        ZonasToque.KINDLE -> when {
            en(t, t, 1f, 1f) -> AccionToque.SIGUIENTE
            en(0f, t, t, 1f) -> AccionToque.ANTERIOR
            else -> AccionToque.MENU
        }
        ZonasToque.BORDES -> when {
            en(0f, 0f, t, 1f) || en(2 * t, 0f, 1f, 1f) -> AccionToque.SIGUIENTE
            en(t, 2 * t, 2 * t, 1f) -> AccionToque.ANTERIOR
            else -> AccionToque.MENU
        }
        ZonasToque.IZQUIERDA_DERECHA -> when {
            en(0f, 0f, t, 1f) -> AccionToque.ANTERIOR
            en(2 * t, 0f, 1f, 1f) -> AccionToque.SIGUIENTE
            else -> AccionToque.MENU
        }
        ZonasToque.DESACTIVADO -> AccionToque.MENU
    }
}

/**
 * Visor de Lector (como el de Komikku). El MISMO para cómics locales, capítulos descargados y lectura online.
 *  - Modos: paginado ← / →, paginado vertical, webtoon y vertical continuo.
 *  - Zonas de toque (L, Kindle, bordes, izquierda/derecha) con inversión, teclas de volumen, autodesplazamiento.
 *  - Zoom con pellizco y doble toque (también en webtoon), recorte de bordes, división de páginas dobles,
 *    relleno lateral, transiciones entre capítulos, precarga, filtros de color y brillo.
 *  - Mantener pulsada una página: compartir, guardar o usarla como portada.
 *
 * [capitulos] van en orden de lectura (el 0 es el primero). [claveSerie] guarda el modo propio de la serie.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Visor(
    almacen: Almacen,
    titulo: String,
    capitulos: List<CapVisor>,
    inicial: Int,
    paginaInicial: Int,
    claveSerie: String?,
    // Modo propuesto si la serie no tiene uno propio (p. ej. webtoon detectado por la forma de las páginas).
    modoSugerido: ModoVisor? = null,
    alPagina: (cap: Int, pagina: Int, total: Int) -> Unit,
    alTerminarCapitulo: (cap: Int) -> Unit,
    acciones: AccionesVisor = AccionesVisor(),
    onBack: () -> Unit,
) {
    if (capitulos.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
            LText("No se puede abrir el capítulo.", LectorType.Body, color = Color(0xFF9A9AA0))
        }
        return
    }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val densidad = LocalDensity.current
    val conf = LocalConfiguration.current
    // Ya leyendo, las extensiones que cargó una búsqueda sobran: se devuelve esa memoria.
    LaunchedEffect(Unit) { while (true) { delay(60_000); withContext(Dispatchers.IO) { runCatching { com.example.lector.ext.CargadorExt.soltarViejas() } } } }

    var ci by rememberSaveable { mutableIntStateOf(inicial.coerceIn(0, capitulos.lastIndex)) }
    if (ci > capitulos.lastIndex) ci = capitulos.lastIndex
    val cap = capitulos[ci]
    var modo by remember { mutableStateOf(claveSerie?.let { almacen.modoVisorDe(it) } ?: modoSugerido ?: almacen.modoVisor) }
    val paginado = modo.paginado

    // Páginas de cada capítulo ya conocido, para encadenar anterior, actual y siguiente (y abrir el siguiente sin esperas).
    val totales = remember { mutableStateMapOf<String, Int>() }
    var total by remember(cap.clave) { mutableStateOf(totales[cap.clave]) }
    var error by remember(cap.clave) { mutableStateOf<String?>(null) }
    // La web tiene el capítulo bloqueado (premium o «desbloquear con anuncio»).
    var bloqueado by remember(cap.clave) { mutableStateOf(false) }
    var recarga by remember(cap.clave) { mutableIntStateOf(0) }
    // Al volver al capítulo anterior se empieza por su última página.
    var irAlFinal by remember { mutableStateOf(false) }
    var primeraCarga by rememberSaveable { mutableStateOf(true) }

    var barras by remember { mutableStateOf(false) }
    var hoja by remember { mutableStateOf(false) }
    var dialogoCaps by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var webCap by remember { mutableStateOf<String?>(null) }
    // (capítulo, página): en la tira continua la página puede ser del capítulo anterior o del siguiente.
    var menuPagina by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // Solo la mira el autodesplazamiento, y desde su tarea: leída aquí, cada toque volvía a componer el lector entero.
    val tocando = remember { mutableStateOf(false) }

    val refs = remember(cap.clave) { mutableStateListOf<RefPagina>().apply { total?.let { n -> addAll((0 until n).map { RefPagina(it, 0) }) } } }
    // El capítulo cambió porque se llegó a él desplazando la tira: no hay que recolocar nada.
    var porScroll by remember { mutableStateOf(false) }
    LaunchedEffect(cap.clave, recarga) {
        if (recarga == 0 && total != null) return@LaunchedEffect // ya se conocía: sin pantalla de carga
        total = null; error = null; bloqueado = false; refs.clear()
        runCatching { cap.origen.total() }
            .onSuccess { n ->
                if (n <= 0) error = "El capítulo no tiene páginas"
                else { refs.addAll((0 until n).map { RefPagina(it, 0) }); total = n; totales[cap.clave] = n }
            }
            .onFailure {
                if (it is CancellationException) throw it
                bloqueado = it is com.example.lector.ext.CapituloBloqueado
                error = mensajeLectura(it)
            }
    }

    val hayAnterior = ci > 0
    val haySiguiente = ci < capitulos.lastIndex
    val encadenar = almacen.pasarCapituloSolo
    LaunchedEffect(ci, paginado, encadenar) {
        if (paginado || !encadenar) return@LaunchedEffect
        for (c in listOf(ci + 1, ci - 1)) {
            val cv = capitulos.getOrNull(c) ?: continue
            if (totales[cv.clave] == null) runCatching { cv.origen.total() }.getOrNull()?.takeIf { it > 0 }?.let { totales[cv.clave] = it }
        }
    }
    // Por dónde se entra a un capítulo de [n] páginas al avanzar hasta él.
    fun entradaDe(c: Int, n: Int): Int = (acciones.paginaGuardada?.invoke(c) ?: 0).coerceIn(0, n - 1)
    val items by remember(hayAnterior, refs, paginado, ci, encadenar) {
        val aqui = ci // el de esta lista: si se leyera dentro, al cambiar de capítulo la lista vieja buscaba uno que no existe
        derivedStateOf {
            if (!paginado) buildList<ItemVisor> {
                // Anterior, actual y siguiente en la misma lista; al pasar de uno a otro las claves no cambian y la
                // tira no salta (LazyColumn conserva la posición por clave).
                val rango = (if (encadenar) aqui - 1..aqui + 1 else aqui..aqui).filter { it in capitulos.indices && totales[capitulos[it].clave] != null }
                if (rango.isEmpty()) return@buildList
                add(ItemVisor.Transicion(false, rango.first()))
                rango.forEach { c ->
                    repeat(totales[capitulos[c].clave]!!) { add(ItemVisor.Pagina(RefPagina(it, 0), c)) }
                    add(ItemVisor.Transicion(true, c))
                }
            } else buildList<ItemVisor> {
                // A cada lado, tras la tarjeta de paso, va ya la página del otro capítulo por la que se entra: se llega a
                // ella deslizando, y al pararse ahí cambia el capítulo sin que se note.
                val antes = capitulos.getOrNull(aqui - 1)?.let { totales[it.clave] }
                val despues = capitulos.getOrNull(aqui + 1)?.let { totales[it.clave] }
                if (antes != null) add(ItemVisor.Pagina(RefPagina(antes - 1, 0), aqui - 1))
                if (hayAnterior && (antes == null || almacen.mostrarTransiciones)) add(ItemVisor.Transicion(false))
                refs.forEach { add(ItemVisor.Pagina(it)) }
                if (despues == null || almacen.mostrarTransiciones) add(ItemVisor.Transicion(true))
                if (despues != null) add(ItemVisor.Pagina(RefPagina(entradaDe(aqui + 1, despues), 0), aqui + 1))
            }
        }
    }
    // Dónde está en la lista la página [p] del capítulo actual (-1 = todavía no está).
    fun posicionDe(p: Int): Int = items.indexOfFirst { it is ItemVisor.Pagina && it.ref.indice == p && if (paginado) it.c < 0 else it.c == ci }
    // Última página vista de este capítulo: al recargar (WebView, Cloudflare) o recrear la pantalla se vuelve a ella.
    var paginaVista by rememberSaveable(cap.clave) { mutableIntStateOf(-1) }
    // Al cargar un capítulo: la página que toca (la última si se vuelve atrás, la guardada, o la primera).
    fun destinoDe(n: Int): Int = when {
        irAlFinal -> n - 1
        primeraCarga -> paginaInicial.coerceIn(0, n - 1)
        paginaVista >= 0 -> paginaVista.coerceIn(0, n - 1)
        else -> entradaDe(ci, n)
    }

    // Uno por capítulo, y ya puesto en su página: así no se ve ni un fotograma de otra.
    val pager = key(cap.clave, total == null, paginado) {
        rememberPagerState(remember { total?.let { posicionDe(destinoDe(it)) }?.coerceAtLeast(0) ?: 0 }) { items.size }
    }
    val lista = rememberLazyListState()

    // Tamaño al que se decodifican las páginas: ancho de pantalla (con margen para el zoom), con tope.
    val anchoPx = with(densidad) { conf.screenWidthDp.dp.roundToPx() }
    val altoPx = with(densidad) { conf.screenHeightDp.dp.roundToPx() }
    val anchoDecodificar = remember(anchoPx, altoPx, paginado) {
        // La tira, por el lado corto: al girar el celular valen las mismas páginas, sin volver a abrirlas.
        (if (paginado) (maxOf(anchoPx, altoPx) * 1.3f) else (minOf(anchoPx, altoPx) * 1.5f)).roundToInt().coerceIn(720, 2560)
    }
    val recortar = if (paginado) almacen.recortarBordes else almacen.recortarWebtoon
    val dividir = paginado && almacen.dividirDobles

    // En la tira, lo que ocupa el centro de la pantalla.
    var itemTira by remember { mutableStateOf<ItemVisor?>(null) }
    // Al cargar un capítulo: salta a la página que toca.
    // (Con otro modo de lectura, otra vez: la lista es distinta y aún no está en su sitio.)
    var posicionado by remember(cap.clave, paginado) { mutableStateOf(false) }
    val destinoDescarga = remember(cap.clave) { intArrayOf(0) }
    // Ancho de la tira, y qué página y qué punto de ella había arriba con ese ancho.
    val puntoTira = remember { IntArray(3) }
    LaunchedEffect(cap.clave, total) {
        val n = total ?: return@LaunchedEffect
        val pagina = if (porScroll) (itemTira as? ItemVisor.Pagina)?.takeIf { it.c == ci }?.ref?.indice ?: 0 else destinoDe(n)
        destinoDescarga[0] = pagina
        irAlFinal = false
        primeraCarga = false
        if (porScroll) { porScroll = false; posicionado = true; return@LaunchedEffect }
        if (!paginado && posicionado) return@LaunchedEffect // recargar en la tira no te mueve de donde ibas
        val idx = posicionDe(pagina)
        if (paginado) {
            if (idx >= 0 && idx != pager.currentPage) runCatching { pager.scrollToPage(idx) }
        } else {
            puntoTira[0] = 0 // si giraste mientras cargaba, lo apuntado era del capítulo anterior
            if (idx >= 0) runCatching { lista.scrollToItem(idx) }
            androidx.compose.runtime.withFrameNanos { } // que la tira ya esté medida en su sitio antes de mirar qué capítulo hay en el centro
        }
        posicionado = true
    }

    // Progreso: el capítulo se da por leído en la última página, también si pasas de largo sin pararte en ella.
    val terminados = remember { mutableSetOf<Int>() }
    fun terminar(c: Int) {
        val n = totales[capitulos[c].clave] ?: return
        alPagina(c, n - 1, n)
        if (terminados.add(c)) alTerminarCapitulo(c)
    }

    LaunchedEffect(modo, cap.clave, encadenar) {
        if (paginado) return@LaunchedEffect
        // En la tira, la página "actual" es la que ocupa el centro de la pantalla.
        snapshotFlow {
            val info = lista.layoutInfo
            val w = info.viewportSize.width
            if (puntoTira[0] == 0 || puntoTira[0] == w) { puntoTira[0] = w; puntoTira[1] = lista.firstVisibleItemIndex; puntoTira[2] = lista.firstVisibleItemScrollOffset }
            val centro = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.firstOrNull { it.offset + it.size > centro }?.key
        }.distinctUntilChanged().collect { k ->
            val i = lista.layoutInfo.visibleItemsInfo.firstOrNull { it.key == k }?.index ?: return@collect
            // (Si la lista acaba de cambiar y aún no se ha vuelto a medir, el índice es de la anterior: se busca por clave.)
            val it = items.getOrNull(i)?.takeIf { v -> claveItem(v, i) == k } ?: items.firstOrNull { v -> claveItem(v, i) == k } ?: return@collect
            itemTira = it
            // Al entrar en las páginas de otro capítulo de la tira, ese pasa a ser el actual (sin recolocar).
            val c = if (it is ItemVisor.Pagina) it.c else -1
            if (posicionado && c >= 0 && c != ci) { if (c > ci) terminar(ci); porScroll = true; ci = c }
        }
    }
    // Al girar el celular las páginas de la tira cambian de alto: se vuelve al mismo punto de la misma página.
    LaunchedEffect(paginado) {
        if (paginado) { puntoTira[0] = 0; return@LaunchedEffect }
        snapshotFlow { lista.layoutInfo.viewportSize.width }.collect { w ->
            val (antes, indice, resto) = puntoTira
            if (w > 0 && antes > 0 && w != antes) {
                puntoTira[0] = 0
                lista.scrollToItem(indice, (resto.toFloat() * w / antes).roundToInt())
            }
        }
    }
    val actual = if (paginado) items.getOrNull(pager.settledPage) else itemTira
    // Parado en una página que ya es del capítulo de al lado (está a punto de pasar a él).
    val vecino = (actual as? ItemVisor.Pagina)?.c?.takeIf { it >= 0 && it != ci }
    val paginaReal = when (actual) {
        is ItemVisor.Pagina -> if (vecino == null) actual.ref.indice else if (paginado && vecino > ci) (total ?: 1) - 1 else 0
        // La unión con el capítulo anterior (Transicion(true, ci-1)) es el principio de este, no su final.
        is ItemVisor.Transicion -> if (actual.siguiente && (actual.c < 0 || actual.c == ci)) (total ?: 1) - 1 else 0
        null -> 0
    }

    fun irCapitulo(nuevo: Int, alFinal: Boolean) {
        if (nuevo !in capitulos.indices || nuevo == ci) return
        irAlFinal = alFinal
        ci = nuevo
    }

    // El capítulo de esta composición, para las tareas que esperan: mientras tanto [ci] puede ser ya otro.
    val esteCap = ci
    // Se anota la página con una pequeña espera.
    LaunchedEffect(cap.clave, paginaReal, total, posicionado) {
        val n = total ?: return@LaunchedEffect
        if (!posicionado) return@LaunchedEffect
        // En la tira, la transición entre el capítulo anterior y este no cuenta como «final» de este.
        val a = actual
        if (vecino != null || a is ItemVisor.Transicion && a.c >= 0 && a.c != ci) return@LaunchedEffect
        delay(450)
        paginaVista = paginaReal
        if (paginaReal >= n - 1) terminar(esteCap) else alPagina(esteCap, paginaReal.coerceIn(0, n - 1), n)
    }
    // Al salir del lector se guarda la página al momento (la espera de arriba podía perderla, como no pasa en Komikku).
    // (Solo si ya se colocó en su página: si no, guardaría la 0 encima del progreso.)
    val ultimoProgreso = rememberUpdatedState(Triple(ci, paginaReal, if (posicionado && (paginado || vecino == null)) total else null))
    val accionesAhora by rememberUpdatedState(acciones)
    val alPaginaAhora by rememberUpdatedState(alPagina)
    fun anotarYa() {
        val (c, p, n) = ultimoProgreso.value
        if (n != null) alPaginaAhora(c, p.coerceIn(0, n - 1), n)
        accionesAhora.alPausar?.invoke()
    }
    DisposableEffect(Unit) { onDispose { anotarYa() } }

    // Lectura continua (como Komikku): al llegar a la página de transición se pasa solo al capítulo siguiente, y al
    // volver a la del principio, al anterior (por su última página). La tarjeta «Siguiente: …» pasa deslizándose.
    // (La tira no salta de capítulo: los encadena en la misma lista.)
    LaunchedEffect(actual, total, posicionado, pager) {
        val a = actual
        if (total == null || !paginado || !posicionado) return@LaunchedEffect
        val c = vecino ?: (a as? ItemVisor.Transicion)?.let { if (it.siguiente) ci + 1 else ci - 1 }?.takeIf { it in capitulos.indices } ?: return@LaunchedEffect
        if (vecino == null) delay(120)
        // Si entretanto sigue el gesto, o la lista cambió bajo él, manda donde se acabe parando.
        snapshotFlow { pager.isScrollInProgress }.first { !it }
        if (items.getOrNull(pager.currentPage) != a) return@LaunchedEffect
        val lado = pager.currentPage + if (c > ci) 1 else -1
        if (vecino == null && items.getOrNull(lado) is ItemVisor.Pagina) {
            if (almacen.animarPaginas) pager.animateScrollToPage(lado) else pager.scrollToPage(lado)
            return@LaunchedEffect
        }
        if (c > ci) terminar(ci)
        irCapitulo(c, c < ci)
    }

    // Tira: el alto de las páginas que ya están en el celular se sabe de antemano, para que subir hasta ellas no dé saltos.
    LaunchedEffect(cap.clave, total, paginado) {
        if (paginado || total == null) return@LaunchedEffect
        for (c in listOf(ci, ci - 1, ci + 1)) capitulos.getOrNull(c)?.origen?.medir()
    }

    // El capítulo COMPLETO se descarga al abrirlo (a disco, sin decodificar: casi no gasta memoria), 3 a la vez.
    LaunchedEffect(cap.clave, total) {
        val n = total ?: return@LaunchedEffect
        val origen = cap.origen as? OrigenFuente ?: return@LaunchedEffect
        if (!origen.enRed) return@LaunchedEffect
        val cupo = kotlinx.coroutines.sync.Semaphore(3)
        kotlinx.coroutines.coroutineScope {
            // Empieza por donde lees (no por la página 1) para no retrasar la que ves.
            val desde = destinoDescarga[0].coerceIn(0, n - 1)
            for (p in (desde until n) + (0 until desde)) launch(Dispatchers.IO) { cupo.acquire(); try { runCatching { origen.asegurar(p) } } finally { cupo.release() } }
        }
    }

    // Precarga de las páginas siguientes (y del total del capítulo siguiente al acercarse al final). Una sola tarea que sigue a
    // la página: antes se reiniciaba en cada una, tiraba la imagen que estaba abriendo a medias y volvía a empezarla.
    val paginaAhora = rememberUpdatedState(paginaReal)
    LaunchedEffect(cap.clave, total, anchoDecodificar, recortar) {
        val n = total ?: return@LaunchedEffect
        val delante = almacen.precargaPaginas.coerceIn(1, 10)
        suspend fun abrir(o: OrigenPaginas, p: Int): PaginaLista? = try {
            if (o !== cap.origen) CacheVisor.obtener(o, p, 0, anchoDecodificar, recortar)
            else kotlinx.coroutines.coroutineScope {
                val tarea = this
                // Si saltas lejos se deja: esperar a la red de una página que ya no toca retrasaba las de ahora.
                val lejos = launch {
                    snapshotFlow { paginaAhora.value }.collect { if (it > p || it < p - delante) tarea.cancel() }
                }
                CacheVisor.obtener(o, p, 0, anchoDecodificar, recortar).also { lejos.cancel() }
            }
        } catch (e: CancellationException) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            null
        } catch (_: Exception) { null }
        snapshotFlow { paginaAhora.value }.conflate().collect { pagina ->
            // Las que quepan: con páginas muy grandes, cuatro por delante no cabían en la memoria y se abrían sin parar.
            var ocupado = CacheVisor.enMemoria(CacheVisor.clave(cap.origen, pagina, 0, anchoDecodificar, recortar))?.bytesMemoria ?: 0
            for (k in 1..delante) {
                if (pagina + k >= n || paginaAhora.value != pagina) break // ya vas por otra: se sigue desde ahí
                if (k > 1 && ocupado >= CacheVisor.cupoAdelanto) break
                ocupado += abrir(cap.origen, pagina + k)?.bytesMemoria ?: 0
            }
            if (pagina >= n - 3 && haySiguiente && paginaAhora.value == pagina) {
                // Como Komikku: cerca del final se preparan ya las primeras páginas del capítulo siguiente.
                val sig = capitulos.getOrNull(esteCap + 1) ?: return@collect
                val m = totales[sig.clave] ?: try { sig.origen.total() } catch (e: CancellationException) { throw e } catch (_: Exception) { 0 }
                if (m > 0) {
                    if (totales[sig.clave] == null) totales[sig.clave] = m
                    val desde = if (paginado) entradaDe(esteCap + 1, m) else 0 // a la tira se entra siempre por su principio
                    for (p in desde until minOf(desde + 2, m)) {
                        if (p > desde && ocupado >= CacheVisor.cupoAdelanto) break
                        ocupado += abrir(sig.origen, p)?.bytesMemoria ?: 0
                    }
                }
            }
            // El anterior solo si está en el celular: pedir su lista a la web por si acaso sería gastar en cada capítulo.
            val ant = if (paginado && pagina <= 1) capitulos.getOrNull(esteCap - 1) else null
            if (ant != null && totales[ant.clave] == null && (ant.origen as? OrigenFuente)?.enRed != true) {
                val m = try { ant.origen.total() } catch (e: CancellationException) { throw e } catch (_: Exception) { 0 }
                if (m > 0) totales[ant.clave] = m
            }
        }
    }

    // ---- Navegación ----
    fun siguiente() {
        scope.launch {
            if (paginado) {
                // Desde la página a la que ya va: así dos toques seguidos avanzan dos páginas.
                val desde = pager.targetPage
                val a = items.getOrNull(desde)
                if (a is ItemVisor.Transicion && a.siguiente && desde >= items.lastIndex) {
                    if (haySiguiente) { terminar(ci); irCapitulo(ci + 1, false) }
                    return@launch
                }
                val destino = (desde + 1).coerceAtMost(items.lastIndex)
                if (almacen.animarPaginas) pager.animateScrollToPage(destino) else pager.scrollToPage(destino)
            } else {
                val alto = (lista.layoutInfo.viewportEndOffset - lista.layoutInfo.viewportStartOffset).toFloat()
                if (almacen.animarPaginas) lista.animateScrollBy(alto * 0.75f) else lista.scrollBy(alto * 0.75f)
            }
        }
    }

    fun anterior() {
        scope.launch {
            if (paginado) {
                val desde = pager.targetPage
                val a = items.getOrNull(desde)
                if (a is ItemVisor.Transicion && !a.siguiente && desde <= 0) { irCapitulo(ci - 1, true); return@launch }
                val destino = (desde - 1).coerceAtLeast(0)
                if (almacen.animarPaginas) pager.animateScrollToPage(destino) else pager.scrollToPage(destino)
            } else {
                val alto = (lista.layoutInfo.viewportEndOffset - lista.layoutInfo.viewportStartOffset).toFloat()
                if (almacen.animarPaginas) lista.animateScrollBy(-alto * 0.75f) else lista.scrollBy(-alto * 0.75f)
            }
        }
    }

    fun toque(pos: Offset, tam: IntSize) {
        if (barras) { barras = false; return }
        if (auto) { auto = false; return } // un toque detiene el autodesplazamiento
        if (tam.width <= 0 || tam.height <= 0) { barras = true; return }
        when (zonaDe(pos.x / tam.width, pos.y / tam.height, almacen.zonasVisor, almacen.invertirZonas, modo)) {
            AccionToque.SIGUIENTE -> siguiente()
            AccionToque.ANTERIOR -> anterior()
            AccionToque.MENU -> barras = true
        }
    }

    fun irAPagina(p: Int) {
        // En la tira hay varios capítulos en la lista: se busca la página DEL CAPÍTULO ACTUAL (antes caía en el anterior).
        val idx = posicionDe(p)
        if (idx < 0) return
        scope.launch { if (paginado) pager.scrollToPage(idx) else lista.scrollToItem(idx) }
    }

    // Cambiar de modo (paginado ↔ tira) a mitad de capítulo: se vuelve a la página por la que ibas.
    val modoPrevio = remember { booleanArrayOf(paginado) }
    LaunchedEffect(paginado) {
        if (modoPrevio[0] == paginado) return@LaunchedEffect
        modoPrevio[0] = paginado
        val p = paginaVista.takeIf { it >= 0 } ?: paginaReal
        posicionado = false
        snapshotFlow { items.any { it is ItemVisor.Pagina } }.first { it }
        androidx.compose.runtime.withFrameNanos { }
        irAPagina(p)
        delay(80)
        posicionado = true
    }

    // Páginas dobles: al descubrir que una página es apaisada se parte en dos (el orden depende del sentido).
    val primeraDerecha = (modo == ModoVisor.DERECHA_IZQUIERDA) xor almacen.invertirDivision
    fun dividirPagina(indice: Int) {
        val pos = refs.indexOfFirst { it.indice == indice && it.mitad == 0 }
        if (pos < 0) return
        val orden = if (primeraDerecha) listOf(RefPagina(indice, 2), RefPagina(indice, 1)) else listOf(RefPagina(indice, 1), RefPagina(indice, 2))
        refs.removeAt(pos)
        refs.addAll(pos, orden)
        // Si la página partida estaba antes de la actual, todo se corre una posición: se compensa.
        // (El pager conserva la página por clave: no hace falta compensar a mano.)
    }
    // Al apagar la división o cambiar el orden de las mitades, las ya partidas se juntan (y se vuelven a partir si toca).
    val divisionPrevia = remember { booleanArrayOf(almacen.dividirDobles, primeraDerecha) }
    LaunchedEffect(almacen.dividirDobles, primeraDerecha) {
        if (divisionPrevia[0] == almacen.dividirDobles && divisionPrevia[1] == primeraDerecha) return@LaunchedEffect
        divisionPrevia[0] = almacen.dividirDobles; divisionPrevia[1] = primeraDerecha
        val n = total ?: return@LaunchedEffect
        if (refs.none { it.mitad != 0 }) return@LaunchedEffect
        val p = paginaReal
        refs.clear(); refs.addAll((0 until n).map { RefPagina(it, 0) })
        if (paginado) { androidx.compose.runtime.withFrameNanos { }; irAPagina(p) }
    }

    // ---- Teclas de volumen y autodesplazamiento ----
    TeclasVolumen(activas = almacen.teclasVolumen && webCap == null)
    LaunchedEffect(modo, total, cap.clave) {
        Teclas.eventos.collect { d ->
            val delta = if (almacen.invertirVolumen) -d else d
            if (delta > 0) siguiente() else anterior()
        }
    }
    val tapado = barras || hoja || dialogoCaps || menuPagina != null || webCap != null
    LaunchedEffect(auto, tapado, modo, total, cap.clave) {
        if (!auto || tapado || total == null) return@LaunchedEffect
        // Con un dedo en la pantalla se para; al levantarlo, sigue.
        snapshotFlow { tocando.value }.collectLatest { toca -> if (!toca) {
        if (paginado) {
            while (true) {
                delay(((11f - almacen.velocidadAuto.coerceIn(1f, 10f)) * 1000f).toLong())
                val a = items.getOrNull(pager.currentPage)
                if (a is ItemVisor.Transicion && a.siguiente && !haySiguiente) { auto = false; break }
                siguiente()
            }
        } else {
            val pxSeg = with(densidad) { (20f + almacen.velocidadAuto.coerceIn(1f, 10f) * 22f).dp.toPx() }
            var antes = 0L
            while (true) {
                val ahora = withFrameNanos { it }
                if (antes != 0L) {
                    val dt = (ahora - antes) / 1_000_000_000f
                    val movido = lista.scrollBy(pxSeg * dt.coerceAtMost(0.05f))
                    if (movido == 0f && !lista.canScrollForward) { auto = false; break }
                }
                antes = ahora
            }
        }
        } }
    }

    // ---- Pantalla ----
    val fondo = colorFondo(almacen.fondoLector)
    val fondoOscuro = fondo.luminance() < 0.5f
    PantallaCompleta(oculta = almacen.pantallaCompleta && !barras, fondoClaro = !fondoOscuro, tapada = webCap != null)
    PantallaEncendida(activa = almacen.mantenerEncendida || auto)
    AjustesPantalla(almacen)
    val vista = LocalView.current
    // Tiempo de lectura (estadísticas).
    @Suppress("DEPRECATION") val ciclo = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(Unit) {
        // Solo cuenta con la app a la vista: antes sumaba también las horas con el móvil bloqueado o en otra app.
        var inicio = 0L
        fun cerrar() { if (inicio != 0L) { almacen.sumarTiempoLectura(SystemClock.elapsedRealtime() - inicio); inicio = 0L } }
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) { if (inicio == 0L) inicio = SystemClock.elapsedRealtime() }
            else if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { cerrar(); auto = false; anotarYa() }
        }
        ciclo.lifecycle.addObserver(obs) // al añadirlo ya avisa del estado actual
        onDispose { ciclo.lifecycle.removeObserver(obs); cerrar() }
    }
    BackHandler(enabled = barras || hoja) { if (hoja) hoja = false else barras = false }

    val filtro = remember(almacen.escalaGrises, almacen.invertirColores) {
        construirFiltro(almacen.escalaGrises, almacen.invertirColores)
    }

    // Con el doble toque encendido, un toque suelto espera a ver si viene otro: aquí, menos que en el resto de Android,
    // para que pasar de página se sienta al momento. (Donde no hay doble toque, no se espera nada.)
    val toques = LocalViewConfiguration.current
    val toquesLector = remember(toques) {
        object : ViewConfiguration by toques {
            override val doubleTapTimeoutMillis: Long get() = 180L
        }
    }
    // Vuelve a pedir el capítulo entero: imágenes y enlaces.
    fun recargarTodo() {
        scope.launch {
            // Primero se pregunta a la web: sin conexión no se borran las páginas que ya tenías.
            cap.origen.renovar()
            try { cap.origen.total() } catch (e: CancellationException) { throw e } catch (e: Throwable) { // (Throwable: una extensión rota)
                Avisos.mostrar("No se pudo recargar: siguen las páginas que ya tenías"); return@launch
            }
            cap.origen.olvidar(null); CacheVisor.vaciar(); recarga++
        }
    }

    Box(
        Modifier.fillMaxSize().background(fondo)
            // Saber si hay un dedo en la pantalla (pausa el autodesplazamiento), sin consumir nada.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val abajo = ev.changes.any { it.pressed }
                        if (abajo != tocando.value) tocando.value = abajo
                    }
                }
            }
    ) {
        val n = total
        when {
            n == null && (paginado || items.isEmpty() || error != null || (!porScroll && totales[cap.clave] == null)) -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                if (error == null) {
                    // Solo si tarda: un capítulo que abre enseguida no enseña una pantalla de carga que se va al momento.
                    var tarda by remember(cap.clave) { mutableStateOf(false) }
                    LaunchedEffect(cap.clave) { delay(150); tarda = true }
                    AnimatedVisibility(tarda, enter = fadeIn(Muelles.efectosLento()), exit = ExitTransition.None) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IndicadorCarga(Modifier.size(48.dp), color = MaterialTheme.colorScheme.primary, estado = null, sobreOscuro = fondoOscuro)
                            Spacer(Modifier.height(16.dp))
                            Text(cap.nombre, style = LectorType.Section, color = grisSobre(fondoOscuro), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 40.dp))
                            Text("Cargando capítulo…", style = LectorType.Label, color = grisSobre(fondoOscuro))
                        }
                    }
                }
                else Column(
                    Modifier.padding(24.dp).widthIn(max = 420.dp).fillMaxWidth().clip(FormaTarjeta).background(LectorColors.Hoja)
                        .border(1.dp, LectorColors.Linea, FormaTarjeta).padding(horizontal = 24.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val tono = if (bloqueado) Color(0xFFF2A93B) else LectorColors.Error
                    Box(Modifier.size(56.dp).clip(CircleShape).background(tono.copy(alpha = 0.16f)), Alignment.Center) {
                        Icon(if (bloqueado) Icons.Rounded.Lock else Icons.Rounded.Warning, null, tint = tono, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(if (bloqueado) "Capítulo bloqueado" else "No se pudo abrir el capítulo", style = LectorType.Section.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold), color = LectorColors.Text, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = LectorColors.Muted, textAlign = TextAlign.Center, style = LectorType.Body)
                    Spacer(Modifier.height(22.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotonExpresivo("Volver", Icons.Rounded.ArrowBack, { onBack() }, estilo = EstiloBoton.TONAL)
                        BotonExpresivo("Reintentar", Icons.Rounded.Refresh, { recarga++ }, estilo = EstiloBoton.RELLENO)
                    }
                    // Último recurso: leerlo en la web (pasar un captcha ahí también deja las cookies para reintentar).
                    acciones.urlWeb?.let { urlDe ->
                        Spacer(Modifier.height(10.dp))
                        BotonExpresivo(if (bloqueado) "Desbloquear en la web" else "Abrir en WebView", if (bloqueado) Icons.Rounded.Lock else Icons.Rounded.ArrowForward, {
                            scope.launch {
                                val u = urlDe(ci)
                                if (u == null) Avisos.mostrar("Este capítulo no tiene dirección web") else webCap = u
                            }
                        }, estilo = if (bloqueado) EstiloBoton.RELLENO else EstiloBoton.TONAL)
                    }
                    if (bloqueado) acciones.buscarEnOtras?.let { buscar ->
                        Spacer(Modifier.height(10.dp))
                        BotonExpresivo("Buscar en otras fuentes", Icons.Rounded.Search, { buscar() }, estilo = EstiloBoton.TONAL)
                    }
                }
            }
            paginado -> CompositionLocalProvider(LocalViewConfiguration provides toquesLector) { key(cap.clave) {
                val contenido: @Composable (Int) -> Unit = { i ->
                    when (val it = items.getOrNull(i)) {
                        is ItemVisor.Pagina -> PaginaPaginada(
                            origen = (capitulos.getOrNull(it.c) ?: cap).origen, ref = it.ref, anchoMax = anchoDecodificar, recortar = recortar,
                            escala = almacen.escalaPagina, filtro = filtro, dobleToque = almacen.dobleToqueZoom,
                            detectarAncha = dividir, onAncha = { if (it.c < 0) dividirPagina(it.ref.indice) },
                            onToque = ::toque, onLargo = { menuPagina = (if (it.c >= 0) it.c else ci) to it.ref.indice },
                            modo = modo, fondoOscuro = fondoOscuro, recarga = recarga,
                            rotarAnchas = almacen.rotarAnchas,
                            alaVista = i == pager.currentPage || i == pager.targetPage,
                        )
                        is ItemVisor.Transicion -> Transicion(
                            siguiente = it.siguiente,
                            actual = cap.nombre,
                            otro = if (it.siguiente) capitulos.getOrNull(ci + 1)?.nombre else capitulos.getOrNull(ci - 1)?.nombre,
                            modo = modo, fondoOscuro = fondoOscuro,
                            // Con la página del otro capítulo ya detrás de la tarjeta, arrastra el paginador.
                            arrastrar = items.getOrNull(if (it.siguiente) i + 1 else i - 1) == null,
                            onIr = { if (it.siguiente) { terminar(ci); irCapitulo(ci + 1, false) } else irCapitulo(ci - 1, true) },
                            onToque = ::toque,
                        )
                        null -> Box(Modifier.fillMaxSize())
                    }
                }
                if (modo == ModoVisor.VERTICAL) {
                    VerticalPager(
                        state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1,
                        key = { i -> claveItem(items.getOrNull(i), i) },
                    ) { i -> contenido(i) }
                } else {
                    HorizontalPager(
                        state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1,
                        reverseLayout = modo == ModoVisor.DERECHA_IZQUIERDA,
                        key = { i -> claveItem(items.getOrNull(i), i) },
                    ) { i -> contenido(i) }
                }
            } }
            // Hasta estar en su página no se pinta: se veía un instante la que hubiera.
            else -> CompositionLocalProvider(LocalViewConfiguration provides toquesLector) { Box(Modifier.fillMaxSize().drawWithContent { if (posicionado || porScroll) drawContent() }) { Tira(
                items = items, lista = lista, cap = cap, capitulos = capitulos, ci = ci,
                anchoMax = anchoDecodificar, recortar = recortar, filtro = filtro, fondo = fondo,
                relleno = (conf.screenWidthDp * almacen.rellenoLateral.coerceIn(0, 25) / 100f).dp,
                separacion = if (modo == ModoVisor.CONTINUO) 14.dp else 0.dp,
                dobleToque = almacen.dobleToqueZoom,
                onToque = ::toque,
                onLargo = { pg -> menuPagina = (if (pg.c >= 0) pg.c else ci) to pg.ref.indice },
                recarga = recarga, fondoOscuro = fondoOscuro,
                onIr = if (encadenar) null else { sig -> if (sig) { terminar(ci); irCapitulo(ci + 1, false) } else irCapitulo(ci - 1, true) },
            ) } }
        }

        // Capa de color (luz cálida, sepia…) sobre las páginas; no intercepta toques.
        if (almacen.tinte != Tinte.NINGUNO) {
            Box(Modifier.fillMaxSize().background(colorTinte(almacen.tinte).copy(alpha = almacen.intensidadTinte)))
        }

        // Tras la hora y la batería, una sombra: se leen también sobre una página blanca.
        AnimatedVisibility(barras || !almacen.pantallaCompleta, Modifier.align(Alignment.TopCenter), enter = fadeIn(Muelles.efectosLento()), exit = fadeOut(Muelles.efectos())) {
            Box(
                Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBarsIgnoringVisibility)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent))),
            )
        }

        // Número de página cuando el menú está oculto. (Con pantalla completa va abajo del todo, sin seguir a la barra del
        // sistema mientras se esconde.)
        AnimatedVisibility(
            visible = !barras && n != null && almacen.mostrarNumeroPagina,
            modifier = Modifier.align(Alignment.BottomCenter).then(if (almacen.pantallaCompleta) Modifier else Modifier.navigationBarsPadding()).padding(bottom = 8.dp),
            enter = entraPildora(), exit = salePildora(),
        ) {
            Text(
                "${paginaReal + 1} / ${n ?: 0}",
                style = EstiloContador, color = TintaBarra,
                modifier = Modifier.pildoraCristal(CircleShape, sombra = false).padding(horizontal = 14.dp, vertical = 5.dp),
            )
        }
        AnimatedVisibility(
            visible = auto && !barras,
            modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility).padding(top = 8.dp),
            enter = entraPildora(), exit = salePildora(),
        ) {
            Row(
                Modifier.pildoraCristal(CircleShape, sombra = false).pressable { auto = false }
                    .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                Spacer(Modifier.width(8.dp))
                Text("Autodesplazamiento", style = LectorType.Label, color = TintaBarra)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Rounded.Close, "Detener el autodesplazamiento", tint = SubBarra, modifier = Modifier.size(16.dp))
            }
        }

        // Margen fijo, esté o no la barra del sistema: si no, las del lector cambiaban de alto mientras entraban.
        val margen = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
        // ── Barra superior ──
        AnimatedVisibility(
            visible = barras, modifier = Modifier.align(Alignment.TopCenter),
            enter = entraBarra(arriba = true),
            exit = saleBarra(arriba = true),
        ) {
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(margen.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotonRedondo(Icons.Rounded.ArrowBack, "Atrás") { onBack() }
                Spacer(Modifier.width(9.dp))
                Column(
                    Modifier.weight(1f).heightIn(min = 48.dp).pildoraCristal(CircleShape).then(if (capitulos.size > 1) Modifier.pressable { dialogoCaps = true } else Modifier).padding(horizontal = 18.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Text(cap.nombre, style = LectorType.Section.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = TintaBarra, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(titulo, style = LectorType.Label, color = SubBarra, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(10.dp))
                acciones.alternarMarca?.let { alternar ->
                    val marcado = acciones.estaMarcado?.invoke(ci) == true
                    BotonRedondo(if (marcado) Iconos.Marca else Iconos.MarcaBorde, if (marcado) "Quitar marca" else "Marcar capítulo", activo = marcado) { alternar(ci) }
                } ?: acciones.urlWeb?.let { url ->
                    BotonRedondo(Icons.Rounded.Share, "Compartir enlace") {
                        scope.launch {
                            val u = url(ci)
                            if (u == null) Avisos.mostrar("Este capítulo no tiene dirección web")
                            else compartirTexto(ctx, "$titulo - ${cap.nombre}\n$u")
                        }
                    }
                }
            }
        }

        // ── Barra inferior: avance + acciones ──
        AnimatedVisibility(
            visible = barras, modifier = Modifier.align(Alignment.BottomCenter),
            enter = entraBarra(arriba = false),
            exit = saleBarra(arriba = false),
        ) {
            Column(
                Modifier.subeAvisos("visor").fillMaxWidth().windowInsetsPadding(margen.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val rtl = modo == ModoVisor.DERECHA_IZQUIERDA
                Row(
                    Modifier.fillMaxWidth().height(50.dp).pildoraCristal(CircleShape).padding(horizontal = 7.dp)
                        .graphicsLayer { if (rtl) scaleX = -1f },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // En manga la fila va volteada, flechas incluidas (miran hacia fuera); el número se endereza.
                    val girar = Modifier.graphicsLayer { if (rtl) scaleX = -1f }
                    BotonCapitulo(Icons.Rounded.KeyboardArrowLeft, "Capítulo anterior", hayAnterior, Modifier) { irCapitulo(ci - 1, false) }
                    Spacer(Modifier.width(8.dp))
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val tot = n ?: 0
                        // El número, siempre a la derecha: en manga la fila va volteada y por eso va primero.
                        val cuenta: @Composable () -> Unit = { Row(girar.widthIn(min = 56.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            // NumberFlow: el número de página rueda al pasar de página.
                            NumeroRodante("${if (tot > 0) paginaReal + 1 else 0}", EstiloContador, color = TintaBarra)
                            Text(" / $tot", style = EstiloContador, color = TintaBarra, maxLines = 1)
                        } }
                        if (rtl) cuenta()
                        if (tot > 1) {
                            var arrastre by remember { mutableStateOf<Float?>(null) }
                            var ultimaP by remember { mutableIntStateOf(-1) }
                            DeslizadorExpresivo(
                                valor = arrastre ?: paginaReal.toFloat(),
                                onCambio = {
                                    arrastre = it
                                    // Solo al cambiar de página (no en cada píxel), con un toque háptico como Komikku.
                                    val p = it.roundToInt()
                                    if (ultimaP == -1) ultimaP = paginaReal
                                    if (p != ultimaP) { ultimaP = p; Tacto.tic(); irAPagina(p) }
                                },
                                alTerminar = { arrastre = null; ultimaP = -1 },
                                rango = 0f..(tot - 1).toFloat(),
                                modifier = Modifier.weight(1f),
                            )
                        } else Spacer(Modifier.weight(1f))
                        if (!rtl) cuenta()
                    }
                    Spacer(Modifier.width(8.dp))
                    BotonCapitulo(Icons.Rounded.KeyboardArrowRight, "Capítulo siguiente", haySiguiente, Modifier) { irCapitulo(ci + 1, false) }
                }
                Spacer(Modifier.height(9.dp))
                var menuBarra by remember { mutableStateOf("") }
                val cierraMenu = { menuBarra = "" }
                Row(Modifier.height(50.dp).pildoraCristal(CircleShape).padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (capitulos.size > 1) AccionVisor(Icons.Rounded.List, "Capítulos") { dialogoCaps = true }
                    Box {
                        AccionVisor(Trazos.Columnas, "Modo de lectura") { menuBarra = "modo" }
                        MenuModo(menuBarra == "modo", cierraMenu, modo) { m ->
                            modo = m
                            if (claveSerie != null) almacen.guardarModoVisor(claveSerie, m) else almacen.modoVisor = m
                        }
                    }
                    Box {
                        AccionVisor(Trazos.Recargar, "Orientación") { menuBarra = "girar" }
                        MenuOrientacion(menuBarra == "girar", cierraMenu, almacen)
                    }
                    Box {
                        AccionVisor(Trazos.Compartir, "Compartir") { menuBarra = "compartir" }
                        fun conEnlace(f: (String) -> Unit) { scope.launch {
                            val u = acciones.urlWeb?.invoke(ci)
                            if (u == null) Avisos.mostrar("Este capítulo no tiene dirección web") else f(u)
                        } }
                        MenuCompartirPagina(
                            menuBarra == "compartir", cierraMenu, ctx, scope, cap.origen, paginaReal, "$titulo - ${cap.nombre}", acciones.usarComoPortada,
                            compartirEnlace = acciones.urlWeb?.let { { conEnlace { u -> compartirTexto(ctx, "$titulo - ${cap.nombre}\n$u") } } },
                            verWeb = acciones.urlWeb?.let { { conEnlace { u -> webCap = u } } },
                            recargar = { recargarTodo() },
                        )
                    }
                    Box {
                        AccionVisor(Trazos.Tuerca, "Ajustes del lector") { menuBarra = "ajustes" }
                        MenuAjustesLector(
                            menuBarra == "ajustes", cierraMenu, almacen, modo, auto,
                            alAuto = { auto = it; if (it) barras = false }, todos = { hoja = true },
                        )
                    }
                }
            }
        }
    }

    // Capítulo bloqueado: se abre la web justo en él (una vez por capítulo), para desbloquearlo ahí.
    LaunchedEffect(bloqueado, cap.clave) {
        if (!bloqueado || webCap != null || !CapitulosAbiertosBloqueo.primeraVez(cap.clave)) return@LaunchedEffect
        acciones.urlWeb?.invoke(ci)?.let { webCap = it }
    }
    // Mientras está abierta la web de un capítulo bloqueado, se mira cada 6 s si ya tiene páginas; en cuanto las
    // tiene, se cierra la web y se sigue leyendo (sin tocar «Reintentar»).
    LaunchedEffect(webCap != null, bloqueado, cap.clave) {
        if (webCap == null || !bloqueado) return@LaunchedEffect
        while (true) {
            delay(6000)
            val n = runCatching { cap.origen.total() }.getOrElse { if (it is CancellationException) throw it else 0 }
            if (n > 0) {
                webCap = null; CacheVisor.vaciar(); recarga++
                Avisos.mostrar("Capítulo desbloqueado")
                break
            }
        }
    }

    // Al volver del WebView se recargan las páginas (por si se pasó un captcha o Cloudflare).
    CapaEncima(webCap) { u -> WebViewScreen(u, titulo, acciones.cabecerasWeb) { webCap = null; cap.origen.renovar(); CacheVisor.vaciar(); recarga++ } }

    if (hoja) {
        HojaLector({ hoja = false }, abajo = true) {
            Column(Modifier.fillMaxWidth().heightIn(max = (conf.screenHeightDp * 0.75f).dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ajustes del lector", style = LectorType.Section.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), color = LectorColors.Text)
                        Text(nombreModoVisor(modo), style = LectorType.Label, color = LectorColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(12.dp))
                    BotonRedondoTema(Icons.Rounded.Close, "Cerrar", { hoja = false })
                }
                run {
                    AjustesVisorContenido(
                        almacen = almacen,
                        modoActual = modo,
                        paraSerie = claveSerie != null,
                        alElegirModo = { m, soloSerie ->
                            modo = m
                            if (soloSerie && claveSerie != null) almacen.guardarModoVisor(claveSerie, m)
                            else { almacen.modoVisor = m; if (claveSerie != null) almacen.guardarModoVisor(claveSerie, null) }
                        },
                        autodesplaza = auto,
                        // Al encenderlo se cierra todo y empieza.
                        alAutodesplazar = { auto = it; if (it) { hoja = false; barras = false } },
                    )
                }
            }
        }
    }

    if (dialogoCaps) {
        DialogoAlerta(
            onDismissRequest = { dialogoCaps = false },
            title = { Text("Capítulos") },
            text = {
                val estado = rememberLazyListState(initialFirstVisibleItemIndex = (ci - 3).coerceAtLeast(0))
                val acento = MaterialTheme.colorScheme.primary
                LazyColumn(Modifier.heightIn(max = 440.dp), state = estado, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    itemsIndexed(capitulos, key = { i, _ -> i }) { i, c ->
                        val leido = acciones.esLeido?.invoke(i) == true
                        val esActual = i == ci
                        Row(
                            Modifier.fillMaxWidth().pressableCon(0.98f) { irCapitulo(i, false); dialogoCaps = false }
                                .clip(SuaveShape(16.dp)).background(if (esActual) acento.copy(alpha = 0.16f) else Color.Transparent)
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(8.dp).clip(CircleShape).background(
                                    when { esActual -> acento; leido -> Color.Transparent; else -> LectorColors.Muted.copy(alpha = 0.5f) },
                                ),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                c.nombre, Modifier.weight(1f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = LectorType.Body,
                                fontWeight = if (esActual) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (esActual) acento else if (leido) LectorColors.Muted.copy(alpha = 0.7f) else LectorColors.Text,
                            )
                            if (esActual) {
                                Spacer(Modifier.width(8.dp))
                                Text("Leyendo", style = LectorType.Label, color = acento)
                            }
                        }
                    }
                }
            },
            confirmButton = { BotonExpresivo("Cerrar", null, { dialogoCaps = false }, estilo = EstiloBoton.TEXTO, alto = 40.dp) },
        )
    }

    menuPagina?.let { (cm, p) ->
        val capMenu = capitulos.getOrNull(cm) ?: cap
        MenuPagina(
            ctx = ctx, origen = capMenu.origen, pagina = p, titulo = "$titulo - ${capMenu.nombre}",
            usarComoPortada = acciones.usarComoPortada,
            onCerrar = { menuPagina = null },
        )
    }
}

private fun claveItem(i: ItemVisor?, pos: Int): Any = when (i) {
    is ItemVisor.Pagina -> "p${i.c}_${i.ref.indice}_${i.ref.mitad}"
    // La transición de arriba usa la clave que tendrá la unión con el capítulo anterior: al añadirlo, no salta.
    is ItemVisor.Transicion -> if (i.siguiente || i.c < 0) (if (i.siguiente) "t_sig${i.c}" else "t_ant") else "t_sig${i.c - 1}"
    null -> "x$pos"
}

// Las barras del lector: superficie del tema casi opaca con una línea finísima.
private val ColorBarra: Color get() = LectorColors.Cristal.copy(alpha = 0.9f)
private val BordeBarra: Color get() = LectorColors.Linea
internal val TintaBarra: Color get() = LectorColors.Text
private val SubBarra: Color get() = LectorColors.Muted

// Formas y colores fijos del lector (constantes: nada se reserva en cada fotograma).
private val FormaBarra = SuaveShape(28.dp)
private val FormaTarjeta = SuaveShape(28.dp)
private val FormaEsqueleto = SuaveShape(24.dp)
private val GrisNeutro = Color(0xFF9A9AA0)
private val ColorEsqueleto = Color(0x1F8E8E93)
private fun grisSobre(oscuro: Boolean) = if (oscuro) GrisNeutro else Color(0xFF5F5F66)
internal val EstiloContador = LectorType.Label.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")

/** Píldora de cristal flotante: tinte de la barra, línea finísima y una sombra suave (salvo en «Líquido»). */
@Composable
internal fun Modifier.pildoraCristal(forma: Shape, sombra: Boolean = true): Modifier =
    this.vidrioFlotante(forma, if (sombra) 12.dp else 0.dp)

// Barras: se apartan un poco mientras se desvanecen, y vuelven igual.
private fun entraBarra(arriba: Boolean): EnterTransition =
    if (Mov.reducido) fadeIn(tween(120))
    else fadeIn(tween(300)) + slideInVertically(tween(500, easing = SuaveEasing)) { if (arriba) -it / 2 else it / 3 }

private fun saleBarra(arriba: Boolean): ExitTransition =
    if (Mov.reducido) fadeOut(tween(100))
    else fadeOut(tween(300)) + slideOutVertically(tween(500, easing = SuaveEasing)) { if (arriba) -it / 2 else it / 3 }

private fun entraPildora(): EnterTransition =
    if (Mov.reducido) fadeIn(tween(120)) else fadeIn(Muelles.efectosLento()) + scaleIn(Muelles.espacial(), initialScale = 0.85f)

private fun salePildora(): ExitTransition =
    if (Mov.reducido) fadeOut(tween(100)) else fadeOut(Muelles.efectos()) + scaleOut(Muelles.efectos(), targetScale = 0.9f)

/** Botón redondo tonal de 48 dp; [activo] lo pinta con el acento tonal. */
@Composable
private fun BotonRedondo(icono: ImageVector, desc: String, activo: Boolean = false, onClick: () -> Unit) {
    val acento = MaterialTheme.colorScheme.primary
    val fondo by animateColorAsState(if (activo) acento.copy(alpha = 0.2f) else Color.Transparent, Muelles.efectos(), label = "fondoBoton")
    Box(Modifier.size(42.dp).pressable(onClick).pildoraCristal(CircleShape).background(fondo), Alignment.Center) {
        Icon(icono, desc, tint = if (activo) acento else TintaBarra, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun BotonCapitulo(
    icono: ImageVector, desc: String, activo: Boolean, extra: Modifier, onClick: () -> Unit,
) {
    Box(
        Modifier.size(40.dp, 50.dp).then(if (activo) Modifier.pressable(onClick) else Modifier)
            .graphicsLayer { alpha = if (activo) 1f else 0.38f }
            .clip(CircleShape),
        Alignment.Center,
    ) { Icon(icono, desc, tint = TintaBarra, modifier = extra.size(20.dp)) }
}

/** Acción de la barra inferior (cápsula de herramientas): icono de 48 dp sin rótulo, como las barras de iOS. */
@Composable
private fun AccionVisor(icono: ImageVector, texto: String, onClick: () -> Unit) {
    Box(Modifier.size(50.dp).clip(CircleShape).pressable(onClick), Alignment.Center) {
        Icon(icono, texto, tint = TintaBarra, modifier = Modifier.size(21.dp))
    }
}

/** Esqueleto de una página que aún carga: bloque redondeado con el indicador y el número de página. */
@Composable
private fun EsqueletoPagina(numero: Int, modifier: Modifier, fondoOscuro: Boolean, alaVista: Boolean = true, colocar: (GraphicsLayerScope.() -> Unit)? = null) {
    // Una página que ya está en el celular se abre antes de esto: sin el recuadro no hay parpadeo.
    var tarda by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(120); tarda = true }
    if (!tarda) { Box(modifier); return }
    Box(modifier.clip(FormaEsqueleto).background(ColorEsqueleto), Alignment.Center) {
        Column(if (colocar == null) Modifier else Modifier.graphicsLayer(colocar), horizontalAlignment = Alignment.CenterHorizontally) {
            // La página de al lado también se prepara: que no anime un indicador que nadie ve mientras lees esta.
            IndicadorCarga(Modifier.size(40.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f), estado = null, quieto = !alaVista, sobreOscuro = fondoOscuro)
            Spacer(Modifier.height(14.dp))
            Text(
                "$numero", style = EstiloContador, color = grisSobre(fondoOscuro),
                modifier = Modifier.clip(CircleShape).background(ColorEsqueleto).padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

/** Tarjeta de error de una página con su botón «Reintentar». */
@Composable
private fun FalloPagina(numero: Int, mensaje: String, onReintentar: () -> Unit) {
    Column(
        Modifier.padding(24.dp).widthIn(max = 380.dp).fillMaxWidth().clip(FormaTarjeta).background(LectorColors.Hoja)
            .border(1.dp, LectorColors.Linea, FormaTarjeta).padding(horizontal = 22.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(LectorColors.Error.copy(alpha = 0.16f)), Alignment.Center) {
            Icon(Icons.Rounded.Warning, null, tint = LectorColors.Error, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text("Página $numero", style = LectorType.Section.copy(fontWeight = FontWeight.Bold), color = LectorColors.Text)
        Spacer(Modifier.height(4.dp))
        Text(mensaje, style = LectorType.Label, color = LectorColors.Muted, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        BotonExpresivo("Reintentar", Icons.Rounded.Refresh, onReintentar, estilo = EstiloBoton.RELLENO)
    }
}

/** Tarjeta de paso entre capítulos (paginado y tira). Sin botones, la lectura sigue sola; con [onIr], espera a que lo toques. */
@Composable
private fun TarjetaTransicion(siguiente: Boolean, actual: String, otro: String?, modifier: Modifier = Modifier, onIr: (() -> Unit)? = null) {
    val falta = remember(actual, otro) { if (otro == null) 0 else huecoCapitulos(actual, otro) }
    val acento = MaterialTheme.colorScheme.primary
    val nombre = LectorType.Section.copy(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
    Column(
        modifier.widthIn(max = 440.dp).fillMaxWidth().clip(FormaTarjeta).background(LectorColors.Hoja)
            .border(1.dp, LectorColors.Linea, FormaTarjeta).padding(horizontal = 24.dp, vertical = 24.dp),
    ) {
        Text(if (siguiente) "Finalizado" else "Actual", style = LectorType.Label, color = LectorColors.Muted)
        Spacer(Modifier.height(4.dp))
        Text(actual, style = nombre, color = LectorColors.Text, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Box(Modifier.padding(vertical = 18.dp).fillMaxWidth().height(1.dp).background(LectorColors.Linea))
        if (otro != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (siguiente) Icons.Rounded.ArrowForward else Icons.Rounded.ArrowBack, null, tint = acento, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (siguiente) "Siguiente:" else "Anterior:", style = LectorType.Label.copy(fontWeight = FontWeight.Bold), color = acento)
            }
            Spacer(Modifier.height(4.dp))
            Text(otro, style = nombre, color = LectorColors.Text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            // Como Komikku: avisa si entre los dos capítulos faltan algunos.
            if (falta > 0) {
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.clip(CircleShape).background(LectorColors.Error.copy(alpha = 0.14f)).padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Warning, null, tint = LectorColors.Error, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (falta == 1) "Falta 1 capítulo" else "Faltan $falta capítulos", style = LectorType.Label, color = LectorColors.Error)
                }
            }
            if (onIr != null) {
                Spacer(Modifier.height(18.dp))
                BotonExpresivo(if (siguiente) "Siguiente capítulo" else "Capítulo anterior", if (siguiente) Icons.Rounded.ArrowForward else Icons.Rounded.ArrowBack, onIr, estilo = EstiloBoton.RELLENO)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (siguiente) Icons.Rounded.CheckCircle else Icons.Rounded.Info, null, tint = LectorColors.Muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (siguiente) "No hay más capítulos" else "Es el primer capítulo", style = LectorType.Body, color = LectorColors.Muted)
            }
        }
    }
}

// ───────────────────── Páginas en los modos paginados ─────────────────────

/**
 * Fundido corto de una página que acaba de llegar. La que ya estaba preparada, o la que ya se vio, sale sin más. Se funde
 * sin lienzo aparte (una tira larga no cabría) y al acabar no queda ninguna capa.
 */
@Composable
private fun fundidoAlLlegar(clave: String, llego: Boolean): Modifier {
    val entra = remember(clave) { Animatable(if (llego || CacheVisor.yaVista(clave)) 1f else 0f) }
    LaunchedEffect(clave, llego) {
        if (!llego) return@LaunchedEffect
        CacheVisor.vista(clave)
        if (entra.value < 1f) entra.animateTo(1f, tween(160))
    }
    val fundiendo by remember(clave) { derivedStateOf { entra.value < 1f } }
    return if (llego && fundiendo) Modifier.graphicsLayer { alpha = entra.value; compositingStrategy = CompositingStrategy.ModulateAlpha } else Modifier
}

/** Un fallo al leer, dicho en cristiano y con qué hacer. Lo que ya explica la app (o la extensión) se deja igual. */
internal fun mensajeLectura(e: Throwable): String {
    val causas = generateSequence(e) { it.cause }.take(6).toList()
    val texto = causas.joinToString(" ") { it.message.orEmpty() }
    val codigo = Regex("HTTP (?:error )?(\\d{3})").find(texto)?.groupValues?.get(1)?.toInt()
    return when {
        causas.any { it is ImagenNoValida } -> "La página llegó dañada. Toca «Reintentar» para pedirla otra vez."
        causas.any { it is java.util.zip.ZipException } -> "El archivo está dañado."
        causas.any { it is java.io.FileNotFoundException } -> "El archivo ya no está en el celular."
        causas.any { it is java.net.UnknownHostException || it is java.net.ConnectException || it is java.net.NoRouteToHostException } -> "No hay conexión con la web. Revisa tu internet y vuelve a intentarlo."
        causas.any { it is java.net.SocketTimeoutException } || texto.trim() == "timeout" -> "La web tarda demasiado en responder. Inténtalo en un momento."
        codigo == 403 || "cloudflare" in texto.lowercase() -> "La web pide una verificación. Ábrela en WebView, pásala y vuelve."
        codigo == 404 || codigo == 410 -> "La web ya no tiene esta página."
        codigo == 429 || codigo == 503 -> "La web pide esperar un momento. Inténtalo en unos minutos."
        codigo != null && codigo >= 500 -> "La web está fallando. Inténtalo más tarde."
        else -> e.message?.takeIf { it.isNotBlank() } ?: "No se pudo cargar."
    }
}

@Composable
private fun PaginaPaginada(
    origen: OrigenPaginas, ref: RefPagina, anchoMax: Int, recortar: Boolean, escala: EscalaPagina,
    filtro: ColorFilter?, dobleToque: Boolean, detectarAncha: Boolean,
    onAncha: () -> Unit, onToque: (Offset, IntSize) -> Unit, onLargo: () -> Unit,
    modo: ModoVisor, fondoOscuro: Boolean, recarga: Int = 0,
    rotarAnchas: Boolean = false, alaVista: Boolean = true,
) {
    // Girar las páginas anchas: al ver que lo es, se vuelve a pedir girada (mitad 3).
    var girada by remember(origen.id, ref.indice, rotarAnchas) { mutableStateOf(false) }
    val mitadReal = if (girada && !detectarAncha && ref.mitad == 0) 3 else ref.mitad
    val clave = CacheVisor.clave(origen, ref.indice, mitadReal, anchoMax, recortar)
    var pag by remember(clave, recarga) { mutableStateOf(CacheVisor.enMemoria(clave)) }
    var fallo by remember(clave, recarga) { mutableStateOf<String?>(null) }
    var intento by remember(clave, recarga) { mutableIntStateOf(0) }
    LaunchedEffect(clave, intento, recarga, detectarAncha, rotarAnchas) {
        if (pag == null) {
            fallo = null
            try {
                if (intento > 0) { origen.olvidar(ref.indice); origen.renovar() }
                pag = CacheVisor.obtener(origen, ref.indice, mitadReal, anchoMax, recortar)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fallo = mensajeLectura(e)
            }
        }
        val p = pag
        if (p != null && rotarAnchas && !detectarAncha && mitadReal == 0 && p.ancha) girada = true
        if (p != null && detectarAncha && ref.mitad == 0 && p.ancha) onAncha()
    }

    val p = pag
    val toque by rememberUpdatedState(onToque)
    val largo by rememberUpdatedState(onLargo)
    val fundido = fundidoAlLlegar(clave, p != null)
    when {
        p == null -> Box(
            Modifier.fillMaxSize().pointerInput(clave) {
                detectTapGestures(onTap = { toque(it, size) }, onLongPress = { largo() })
            },
            Alignment.Center,
        ) {
            if (fallo == null) EsqueletoPagina(ref.indice + 1, Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 64.dp), fondoOscuro, alaVista)
            else FalloPagina(ref.indice + 1, fallo ?: "") { intento++ }
        }
        p.partes.size == 1 && escala != EscalaPagina.AJUSTAR_ANCHO ->
            ZoomPagina(p, escala, filtro, dobleToque, modo, fundido, onToque, onLargo)
        else -> {
            // Ajustar al ancho (o página muy alta): se desplaza dentro de la página.
            val rollo = rememberScrollState()
            CajaZoom(rollo, dobleToque, ladosDelPaginador = modo != ModoVisor.VERTICAL, onToque, { onLargo() }, fundido) { capa ->
                Column(capa.fillMaxSize().verticalScroll(rollo), verticalArrangement = Arrangement.Center) {
                    val anim = p.animada
                    if (anim != null) ImagenAnimada(anim, p.muestra, p.partes[0], filtro, Modifier.fillMaxWidth().aspectRatio(1f / p.proporcion), ajustarAncho = true)
                    else p.partes.forEach { Image(it, null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth, colorFilter = filtro) }
                }
            }
        }
    }
}

private const val ZOOM_MAXIMO = 5f
private const val ZOOM_DOBLE_TOQUE = 2.5f

/**
 * Página con zoom (pellizco y doble toque). Si no cabe entera (ampliada, o con «Ajustar al alto» y «Tamaño original») se
 * mueve con un dedo; empujando contra el borde, el gesto se deja pasar al paginador.
 */
@Composable
private fun ZoomPagina(
    p: PaginaLista, escalaModo: EscalaPagina, filtro: ColorFilter?, dobleToque: Boolean, modo: ModoVisor, fundido: Modifier,
    onToque: (Offset, IntSize) -> Unit, onLargo: () -> Unit,
) {
    val contentScale = when (escalaModo) {
        EscalaPagina.AJUSTAR -> ContentScale.Fit
        EscalaPagina.AJUSTAR_ALTO -> ContentScale.FillHeight
        EscalaPagina.ORIGINAL -> ContentScale.None
        EscalaPagina.AJUSTAR_ANCHO -> ContentScale.FillWidth
    }
    var escala by remember(p) { mutableFloatStateOf(1f) }
    // Cuánto se ha corrido la página (null = nada todavía: se ve desde donde se empieza a leer).
    var corrida by remember(p, escalaModo, modo) { mutableStateOf<Offset?>(null) }
    val imagen = Size(p.partes[0].width.toFloat(), p.partes[0].height.toFloat())
    // Hasta dónde se puede correr en cada sentido: lo que sobresale de la pantalla, no más.
    fun topes(caja: Size, e: Float): Offset {
        if (caja.minDimension <= 0f) return Offset.Zero
        val k = contentScale.computeScaleFactor(imagen, caja).scaleX * e
        return Offset(((imagen.width * k - caja.width) / 2f).coerceAtLeast(0f), ((imagen.height * k - caja.height) / 2f).coerceAtLeast(0f))
    }
    fun limitar(d: Offset, caja: Size, e: Float): Offset = topes(caja, e).let { t -> Offset(d.x.coerceIn(-t.x, t.x), d.y.coerceIn(-t.y, t.y)) }
    fun posicion(caja: Size): Offset = corrida ?: topes(caja, escala).let { t -> if (modo == ModoVisor.DERECHA_IZQUIERDA) Offset(-t.x, t.y) else t }

    val toque by rememberUpdatedState(onToque)
    val largo by rememberUpdatedState(onLargo)
    val scope = rememberCoroutineScope()
    val frenado = rememberSplineBasedDecay<Offset>()
    // Lo que se esté moviendo solo (ampliación o frenado): un dedo en la pantalla lo para.
    val movimiento = remember(p) { arrayOfNulls<Job>(1) }
    Box(
        Modifier.fillMaxSize().clipToBounds().then(fundido)
            .pointerInput(p, dobleToque, escalaModo, modo) {
                detectTapGestures(
                    onTap = { toque(it, size) },
                    onLongPress = { largo() },
                    onDoubleTap = if (!dobleToque) null else { t ->
                        val caja = size.toSize()
                        val e0 = escala
                        val d0 = posicion(caja)
                        val e1 = if (e0 > 1f) 1f else ZOOM_DOBLE_TOQUE
                        // Lo que está bajo el dedo se queda ahí.
                        val foco = t - Offset(caja.width / 2f, caja.height / 2f)
                        val d1 = limitar(d0 * (e1 / e0) + foco * (1f - e1 / e0), caja, e1)
                        movimiento[0]?.cancel()
                        movimiento[0] = scope.launch {
                            if (!Mov.reducido) animate(0f, 1f, animationSpec = Muelles.espacialRapido()) { v, _ ->
                                corrida = d0 + (d1 - d0) * v
                                escala = e0 + (e1 - e0) * v
                            }
                            corrida = d1
                            escala = e1
                        }
                    },
                )
            }
            // Pellizco y arrastre. Si la página cabe entera no se consume nada: el paginador pasa de página.
            .pointerInput(p, escalaModo, modo) {
                val margen = viewConfiguration.touchSlop
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    movimiento[0]?.cancel()
                    val velocidad = VelocityTracker()
                    var recorrido = Offset.Zero
                    var pellizco = false
                    var arrastra = false
                    var cedido = false
                    do {
                        val ev = awaitPointerEvent()
                        val caja = size.toSize()
                        val pan = ev.calculatePan()
                        if (ev.changes.count { it.pressed } >= 2) pellizco = true
                        else if (!pellizco && !arrastra && !cedido) {
                            recorrido += pan
                            if (recorrido.getDistance() > margen) {
                                // ¿Mueve la página, o empuja contra el borde (o no hay nada que mover) y toca pasar a otra?
                                val d = posicion(caja)
                                val queda = limitar(d + recorrido, caja, escala) - d
                                cedido = if (modo == ModoVisor.VERTICAL) abs(queda.y) < 0.5f && (abs(recorrido.y) > abs(recorrido.x) || abs(queda.x) < 0.5f)
                                    else abs(queda.x) < 0.5f && (abs(recorrido.x) > abs(recorrido.y) || abs(queda.y) < 0.5f)
                                arrastra = !cedido
                            }
                        }
                        if (pellizco || arrastra) {
                            val centroide = ev.calculateCentroid(useCurrent = false)
                            if (centroide.isSpecified) {
                                val nueva = (escala * ev.calculateZoom()).coerceIn(1f, ZOOM_MAXIMO)
                                val z = nueva / escala
                                val foco = centroide - Offset(caja.width / 2f, caja.height / 2f)
                                corrida = limitar(posicion(caja) * z + foco * (1f - z) + pan, caja, nueva)
                                escala = nueva
                            }
                            ev.changes.forEach {
                                if (it.pressed) velocidad.addPosition(it.uptimeMillis, it.position)
                                if (it.positionChanged()) it.consume()
                            }
                        }
                    } while (ev.changes.any { it.pressed })
                    if (arrastra && !pellizco && !Mov.reducido) {
                        val v = velocidad.calculateVelocity()
                        val caja = size.toSize()
                        val desde = posicion(caja)
                        movimiento[0] = scope.launch {
                            AnimationState(Offset.VectorConverter, desde, Offset(v.x, v.y)).animateDecay(frenado) {
                                val d = limitar(value, caja, escala)
                                if (d != value && d == corrida) cancelAnimation() // ya está contra el borde
                                corrida = d
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Se dibuja siempre entera y lo que pida el ajuste se suma a la escala: con la imagen más grande que su caja,
        // Android recortaba lo que sobresalía y no había forma de verlo.
        val capa = Modifier.fillMaxSize().graphicsLayer {
            val base = if (size.minDimension <= 0f) 1f
                else contentScale.computeScaleFactor(imagen, size).scaleX / ContentScale.Fit.computeScaleFactor(imagen, size).scaleX
            val d = posicion(size)
            scaleX = escala * base; scaleY = escala * base
            translationX = d.x; translationY = d.y
        }
        val anim = p.animada
        if (anim != null) ImagenAnimada(anim, p.muestra, p.partes[0], filtro, capa)
        else Image(bitmap = p.partes[0], contentDescription = null, contentScale = ContentScale.Fit, colorFilter = filtro, modifier = capa)
    }
}

/**
 * Zoom de algo que se desplaza hacia abajo (la tira, o una página muy alta). [lista] se sigue moviendo por dentro; aquí van
 * la escala, lo que se corre hacia los lados y lo que falta por correr en los extremos, donde la lista ya no da más.
 */
private class ZoomDesplazable(private val lista: ScrollableState) : NestedScrollConnection {
    var escala by mutableFloatStateOf(1f)
        private set
    var lados by mutableFloatStateOf(0f)
        private set
    var extremo by mutableFloatStateOf(0f)
        private set
    var caja = IntSize.Zero

    private val topeLados get() = caja.width * (escala - 1f) / 2f
    private val topeExtremo get() = caja.height * (escala - 1f) / 2f

    /** Pasa a la escala [nueva] sin mover lo que hay en [foco] (medido desde el centro), y lo arrastra [pan]. */
    fun ampliar(nueva: Float, foco: Offset, pan: Offset = Offset.Zero) {
        val e = nueva.coerceIn(1f, ZOOM_TIRA_MAXIMO)
        val z = e / escala
        val dy = foco.y * (1f - z) + extremo * (z - 1f) + pan.y
        escala = e
        lados = (lados * z + foco.x * (1f - z) + pan.x).coerceIn(-topeLados, topeLados)
        extremo = extremo.coerceIn(-topeExtremo, topeExtremo)
        mover(dy)
    }

    /** Baja el contenido [d] píxeles de pantalla: con la lista, y con el extremo cuando ella no puede. */
    private fun mover(d: Float) {
        val resto = d - recoger(d)
        if (resto == 0f) return
        val falta = resto + lista.dispatchRawDelta(-resto / escala) * escala
        if (abs(falta) > 0.5f) extremo = (extremo + falta).coerceIn(-topeExtremo, topeExtremo)
    }

    /** Antes de que la lista se mueva en sentido contrario se recoge lo corrido en el extremo. Devuelve lo usado de [d]. */
    private fun recoger(d: Float): Float {
        if (extremo * d >= 0f) return 0f
        val r = if (d > 0f) minOf(d, -extremo) else maxOf(d, -extremo)
        extremo += r
        return r
    }

    fun aUnLado(d: Float) { lados = (lados + d).coerceIn(-topeLados, topeLados) }
    fun quedaLado(d: Float) = if (d > 0f) lados < topeLados - 0.5f else lados > -topeLados + 0.5f

    /** De la pantalla a la altura dentro de la lista. */
    fun alturaEnLista(y: Float) = (y - caja.height / 2f - extremo) / escala + caja.height / 2f

    // Con un dedo se mueve la lista ella sola (con su inercia); aquí solo entra lo de los extremos.
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (extremo == 0f) Offset.Zero else Offset(0f, recoger(available.y * escala) / escala)

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (escala <= 1f || available.y == 0f) return Offset.Zero
        val antes = extremo
        extremo = (antes + available.y * escala).coerceIn(-topeExtremo, topeExtremo)
        return Offset(0f, (extremo - antes) / escala)
    }
}

private const val ZOOM_TIRA_MAXIMO = 3f
private const val ZOOM_TIRA_DOBLE_TOQUE = 2f

/**
 * Pellizco y doble toque sobre algo que se desplaza hacia abajo. [contenido] recibe la capa que lo amplía; [onLargo], la
 * altura dentro de la lista. [ladosDelPaginador]: hacia los lados también se pasa de página, así que el gesto solo se le
 * quita al paginador mientras quede página por ver en ese sentido.
 */
@Composable
private fun CajaZoom(
    lista: ScrollableState, dobleToque: Boolean, ladosDelPaginador: Boolean,
    onToque: (Offset, IntSize) -> Unit, onLargo: (Float) -> Unit, modifier: Modifier = Modifier,
    contenido: @Composable (Modifier) -> Unit,
) {
    val zoom = remember(lista) { ZoomDesplazable(lista) }
    val toque by rememberUpdatedState(onToque)
    val largo by rememberUpdatedState(onLargo)
    val scope = rememberCoroutineScope()
    val movimiento = remember(lista) { arrayOfNulls<Job>(1) }
    Box(
        Modifier.fillMaxSize().clipToBounds().then(modifier)
            .onSizeChanged { zoom.caja = it }
            .nestedScroll(zoom)
            .pointerInput(zoom, ladosDelPaginador) {
                val margen = viewConfiguration.touchSlop
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    movimiento[0]?.cancel()
                    var pellizco = false
                    var recorrido = Offset.Zero
                    var decidido = !ladosDelPaginador
                    var aLosLados = false
                    do {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val pan = ev.calculatePan()
                        if (ev.changes.count { it.pressed } >= 2) pellizco = true
                        if (pellizco) {
                            val centroide = ev.calculateCentroid(useCurrent = false)
                            if (centroide.isSpecified) zoom.ampliar(zoom.escala * ev.calculateZoom(), centroide - Offset(size.width / 2f, size.height / 2f), pan)
                            ev.changes.forEach { if (it.positionChanged()) it.consume() } // que la lista no lo tome además
                        } else if (zoom.escala > 1f) {
                            recorrido += pan
                            if (!decidido && recorrido.getDistance() > margen) {
                                decidido = true
                                aLosLados = abs(recorrido.x) > abs(recorrido.y) && zoom.quedaLado(recorrido.x)
                            }
                            if (decidido) zoom.aUnLado(pan.x)
                            if (aLosLados) ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            }
            .pointerInput(zoom, dobleToque) {
                detectTapGestures(
                    onTap = { toque(it, size) },
                    onDoubleTap = if (!dobleToque) null else { t ->
                        val foco = t - Offset(size.width / 2f, size.height / 2f)
                        val e0 = zoom.escala
                        val e1 = if (e0 > 1f) 1f else ZOOM_TIRA_DOBLE_TOQUE
                        movimiento[0]?.cancel()
                        movimiento[0] = scope.launch {
                            if (!Mov.reducido) animate(e0, e1, animationSpec = Muelles.espacialRapido()) { v, _ -> zoom.ampliar(v, foco) }
                            zoom.ampliar(e1, foco)
                        }
                    },
                    onLongPress = { largo(zoom.alturaEnLista(it.y)) },
                )
            },
    ) {
        contenido(
            Modifier.graphicsLayer {
                scaleX = zoom.escala; scaleY = zoom.escala
                translationX = zoom.lados; translationY = zoom.extremo
            },
        )
    }
}

/** Página de transición entre capítulos (como la de Komikku). Arrastrar otra vez hacia delante cambia de capítulo. */
@Composable
private fun Transicion(
    siguiente: Boolean, actual: String, otro: String?, modo: ModoVisor, fondoOscuro: Boolean, arrastrar: Boolean,
    onIr: () -> Unit, onToque: (Offset, IntSize) -> Unit,
) {
    val umbral = with(LocalDensity.current) { 60.dp.toPx() }
    val toque by rememberUpdatedState(onToque)
    Box(
        Modifier.fillMaxSize()
            .pointerInput(siguiente, otro) { detectTapGestures(onTap = { toque(it, size) }) }
            .pointerInput(siguiente, otro, modo, arrastrar) {
                if (otro == null || !arrastrar) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var acumulado = Offset.Zero
                    do {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull() ?: break
                        acumulado += c.position - c.previousPosition
                        // Hacia delante: ← en cómic, → en manga, ↑ en vertical (al revés en la transición anterior).
                        val avance = when (modo) {
                            ModoVisor.DERECHA_IZQUIERDA -> acumulado.x
                            ModoVisor.VERTICAL -> -acumulado.y
                            else -> -acumulado.x
                        }
                        val haciaDondeToca = if (siguiente) avance else -avance
                        if (haciaDondeToca > 0) c.consume() // en el sentido contrario lo maneja el paginador
                        if (haciaDondeToca > umbral) { onIr(); break }
                    } while (ev.changes.any { it.pressed })
                }
            },
        Alignment.Center,
    ) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TarjetaTransicion(siguiente, actual, otro)
            if (otro != null) {
                Spacer(Modifier.height(14.dp))
                Text("Desliza para continuar", color = grisSobre(fondoOscuro), style = LectorType.Label)
            }
        }
    }
}

// ───────────────────── Tira vertical (webtoon / continuo) ─────────────────────

@Composable
private fun Tira(
    items: List<ItemVisor>, lista: androidx.compose.foundation.lazy.LazyListState,
    cap: CapVisor, capitulos: List<CapVisor>, ci: Int,
    anchoMax: Int, recortar: Boolean, filtro: ColorFilter?, fondo: Color, relleno: Dp, separacion: Dp,
    dobleToque: Boolean,
    onToque: (Offset, IntSize) -> Unit, onLargo: (ItemVisor.Pagina) -> Unit,
    /** Solo si la tira no encadena capítulos: las tarjetas de los extremos llevan un botón para pasar al otro. */
    onIr: ((Boolean) -> Unit)?,
    fondoOscuro: Boolean, recarga: Int = 0,
) {
    // Zoom de toda la tira (pellizco o doble toque) con desplazamiento lateral.
    CajaZoom(
        lista, dobleToque, ladosDelPaginador = false, onToque,
        onLargo = { alto ->
            // ¿Qué página hay bajo el dedo?
            val y = alto.roundToInt()
            val info = lista.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }
            (items.getOrNull(info?.index ?: -1) as? ItemVisor.Pagina)?.let { onLargo(it) }
        },
    ) { capa ->
        LazyColumn(
            state = lista,
            modifier = capa.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = relleno),
            verticalArrangement = Arrangement.spacedBy(separacion),
        ) {
            items(items.size, key = { claveItem(items.getOrNull(it), it) }, contentType = { if (items.getOrNull(it) is ItemVisor.Pagina) 0 else 1 }) { i ->
                when (val it = items[i]) {
                    is ItemVisor.Pagina -> PaginaTira((capitulos.getOrNull(it.c) ?: cap).origen, it.ref.indice, anchoMax, recortar, filtro, fondo, fondoOscuro, lista, claveItem(it, i), recarga)
                    is ItemVisor.Transicion -> {
                        val este = capitulos.getOrNull(it.c) ?: cap
                        val k = if (it.c >= 0) it.c else ci
                        val otro = if (it.siguiente) capitulos.getOrNull(k + 1)?.nombre else capitulos.getOrNull(k - 1)?.nombre
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp).navigationBarsPadding(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            TarjetaTransicion(it.siguiente, este.nombre, otro, onIr = onIr?.let { ir -> { ir(it.siguiente) } })
                            if (it.siguiente && otro == null) Spacer(Modifier.height(160.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaginaTira(
    origen: OrigenPaginas, indice: Int, anchoMax: Int, recortar: Boolean, filtro: ColorFilter?, fondo: Color,
    fondoOscuro: Boolean, lista: androidx.compose.foundation.lazy.LazyListState, claveLista: Any, recarga: Int = 0,
) {
    val clave = CacheVisor.clave(origen, indice, 0, anchoMax, recortar)
    // [recarga]: al volver del WebView (Cloudflare) las páginas que fallaron se vuelven a pedir solas.
    var pag by remember(clave, recarga) { mutableStateOf(CacheVisor.enMemoria(clave)) }
    var fallo by remember(clave, recarga) { mutableStateOf<String?>(null) }
    var intento by remember(clave, recarga) { mutableIntStateOf(0) }
    // El hueco mide lo que medirá la página; si aún no se sabe, lo que la última.
    val hueco = remember(clave, recarga) { CacheVisor.proporcionDe(origen, indice, recortar) ?: CacheVisor.proporcion }
    LaunchedEffect(clave, intento, recarga) {
        if (pag != null) return@LaunchedEffect
        fallo = null
        try {
            if (intento > 0) { origen.olvidar(indice); origen.renovar() }
            val nueva = CacheVisor.obtener(origen, indice, 0, anchoMax, recortar)
            // Si de esta página solo asoma el final (vas subiendo), que crezca hacia arriba: lo que lees no se mueve.
            val info = lista.layoutInfo
            info.visibleItemsInfo.firstOrNull { it.key == claveLista }?.let { e ->
                val crece = (e.size * (nueva.proporcionDibujada / hueco - 1f)).roundToInt()
                if (abs(crece) > 1 && e.index == lista.firstVisibleItemIndex && e.offset < 0 && e.offset + e.size < info.viewportEndOffset) {
                    if (lista.isScrollInProgress) { // colocarla cortaría el impulso: se compensa cuando ya mide lo suyo
                        pag = nueva
                        androidx.compose.runtime.withFrameNanos { }
                        lista.dispatchRawDelta(crece.toFloat())
                    } else lista.requestScrollToItem(e.index, (crece - e.offset).coerceAtLeast(0))
                }
            }
            pag = nueva
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fallo = mensajeLectura(e)
        }
    }
    val p = pag
    val fundido = fundidoAlLlegar(clave, p != null)
    if (p != null) {
        Column(Modifier.fillMaxWidth().then(fundido)) {
            val anim = p.animada
            if (anim != null) ImagenAnimada(anim, p.muestra, p.partes[0], filtro, Modifier.fillMaxWidth().aspectRatio(1f / p.proporcion), ajustarAncho = true)
            else p.partes.forEach { Image(it, null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth, colorFilter = filtro) }
        }
    } else {
        // En una página de varias pantallas, el indicador (o el aviso) va en el centro del trozo que se ve.
        val colocar: (GraphicsLayerScope.() -> Unit)? = if (hueco < 2.2f) null else { {
            val info = lista.layoutInfo
            info.visibleItemsInfo.firstOrNull { it.key == claveLista }?.let { e ->
                val centro = (maxOf(0, -e.offset) + minOf(e.size, info.viewportEndOffset - e.offset)) / 2f
                val tope = (e.size / 2f - 150.dp.toPx()).coerceAtLeast(0f)
                translationY = (centro - e.size / 2f).coerceIn(-tope, tope)
            }
        } }
        Box(Modifier.fillMaxWidth().aspectRatio(1f / hueco).background(fondo), Alignment.Center) {
            if (fallo == null) EsqueletoPagina(indice + 1, Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp), fondoOscuro, colocar = colocar)
            else Box(if (colocar == null) Modifier else Modifier.graphicsLayer(colocar)) { FalloPagina(indice + 1, fallo ?: "") { intento++ } }
        }
    }
}

// ───────────────────── Menú de una página (mantener pulsado) ─────────────────────

@Composable
private fun MenuPagina(
    ctx: Context, origen: OrigenPaginas, pagina: Int, titulo: String,
    usarComoPortada: (suspend (ByteArray) -> Unit)?, onCerrar: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var trabajando by remember { mutableStateOf(false) }
    fun conBytes(accion: suspend (ByteArray) -> Unit) {
        if (trabajando) return
        trabajando = true
        scope.launch {
            val bytes = runCatching { origen.bytes(pagina) }.getOrNull()
            if (bytes == null) Avisos.mostrar("No se pudo leer la página")
            else runCatching { accion(bytes) }.onFailure { Avisos.mostrar(it.message ?: "No se pudo completar") }
            trabajando = false
            onCerrar()
        }
    }
    DialogoAlerta(
        onDismissRequest = onCerrar,
        title = { Text("Página ${pagina + 1}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (trabajando) Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), Arrangement.Center, Alignment.CenterVertically) {
                    IndicadorCarga(Modifier.size(32.dp), estado = null)
                    Spacer(Modifier.width(12.dp))
                    Text("Preparando la página…", style = LectorType.Body, color = LectorColors.Muted)
                }
                else {
                    OpcionPagina(Icons.Rounded.Share, "Compartir página") { conBytes { compartirImagen(ctx, it, titulo) } }
                    OpcionPagina(Icons.Rounded.Add, "Copiar al portapapeles") { conBytes { copiarImagen(ctx, it) } }
                    OpcionPagina(Iconos.Descargar, "Guardar en el teléfono") { conBytes { Avisos.mostrar(guardarImagen(ctx, it, titulo, pagina)) } }
                    if (usarComoPortada != null) {
                        OpcionPagina(Icons.Rounded.Star, "Usar como portada") { conBytes { usarComoPortada(it); Avisos.mostrar("Portada cambiada") } }
                    }
                }
            }
        },
        confirmButton = { BotonExpresivo("Cerrar", null, onCerrar, estilo = EstiloBoton.TEXTO, alto = 40.dp) },
    )
}

/** Opción del menú de página: fila tipo tarjeta con el icono en un círculo tonal. */
@Composable
private fun OpcionPagina(icono: ImageVector, texto: String, onClick: () -> Unit) {
    val acento = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().pressableCon(0.98f, onClick).clip(SuaveShape(18.dp)).background(LectorColors.CardHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(acento.copy(alpha = 0.18f)), Alignment.Center) {
            Icon(icono, null, tint = acento, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(texto, style = LectorType.Body.copy(fontSize = 15.sp), color = LectorColors.Text)
    }
}

private fun extensionImagen(b: ByteArray): String = when {
    b.size > 4 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() -> "png"
    b.size > 12 && b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte() -> "webp"
    b.size > 3 && b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() -> "gif"
    // AVIF y HEIC: «ftyp» y la marca de quién es.
    b.size > 12 && String(b, 4, 4, Charsets.US_ASCII) == "ftyp" -> if (String(b, 8, 4, Charsets.US_ASCII).startsWith("avi")) "avif" else "heic"
    else -> "jpg"
}

private fun mimeDe(ext: String) = when (ext) { "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"; "avif" -> "image/avif"; "heic" -> "image/heic"; else -> "image/jpeg" }

/** Copia una imagen al portapapeles (como «Copy to clipboard» del lector de Mihon). */
suspend fun copiarImagen(ctx: Context, bytes: ByteArray) {
    val ext = extensionImagen(bytes)
    val archivo = withContext(Dispatchers.IO) {
        File(File(ctx.cacheDir, "compartir").apply { mkdirs() }, "copiada.$ext").apply { writeBytes(bytes) }
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.archivos", archivo)
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newUri(ctx.contentResolver, "Página", uri))
    if (android.os.Build.VERSION.SDK_INT < 33) Avisos.mostrar("Página copiada")
}

/** Comparte una imagen con otras apps (vía FileProvider). */
suspend fun compartirImagen(ctx: Context, bytes: ByteArray, texto: String) {
    val ext = extensionImagen(bytes)
    val archivo = withContext(Dispatchers.IO) {
        File(File(ctx.cacheDir, "compartir").apply { mkdirs() }, "pagina.$ext").apply { writeBytes(bytes) }
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.archivos", archivo)
    val envio = Intent(Intent.ACTION_SEND).setType(mimeDe(ext))
        .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, texto)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(envio, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun compartirTexto(ctx: Context, texto: String) {
    val envio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto)
    runCatching { ctx.startActivity(Intent.createChooser(envio, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Guarda una imagen en Imágenes/Shiori (Android 10+) o en la carpeta de la app. Devuelve el aviso para el usuario. */
suspend fun guardarImagen(ctx: Context, bytes: ByteArray, titulo: String, pagina: Int): String = withContext(Dispatchers.IO) {
    val ext = extensionImagen(bytes)
    val nombre = (titulo.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").take(60).trim().ifBlank { "pagina" }) + " - ${pagina + 1}.$ext"
    if (Build.VERSION.SDK_INT >= 29) {
        val valores = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, nombre)
            put(MediaStore.Images.Media.MIME_TYPE, mimeDe(ext))
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Shiori")
        }
        val uri: Uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valores)
            ?: error("No se pudo crear la imagen")
        ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("No se pudo escribir la imagen")
        "Guardada en Imágenes/Shiori"
    } else {
        val dir = File(ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES), "Shiori").apply { mkdirs() }
        File(dir, nombre).writeBytes(bytes)
        "Guardada en ${dir.path}"
    }
}

// ───────────────────── Pantalla: barras del sistema, brillo, orientación, filtros ─────────────────────

// Oculta las barras del sistema (estado y navegación) mientras `oculta` sea true. Al salir, las vuelve a mostrar.
// La hora y la batería van claras (llevan una sombra detrás) y los botones de navegación, según el fondo de lectura.
// [tapada]: hay otra pantalla encima (la web), que usa los colores del tema.
@Composable
fun PantallaCompleta(oculta: Boolean, fondoClaro: Boolean, tapada: Boolean) {
    val vista = LocalView.current
    val temaClaro = !TemaActual.oscuro
    DisposableEffect(fondoClaro, tapada, temaClaro) {
        val control = (vista.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, vista) }
        control?.isAppearanceLightStatusBars = tapada && temaClaro
        control?.isAppearanceLightNavigationBars = if (tapada) temaClaro else fondoClaro
        onDispose { control?.isAppearanceLightNavigationBars = temaClaro; HoraClara.aplicar(vista) }
    }
    DisposableEffect(oculta) {
        val ventana = (vista.context as? Activity)?.window
        val control: WindowInsetsControllerCompat? =
            if (ventana != null) WindowCompat.getInsetsController(ventana, vista) else null
        if (oculta) {
            control?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            control?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            control?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { control?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

// Mantiene la pantalla encendida mientras lees.
@Composable
fun PantallaEncendida(activa: Boolean) {
    val vista = LocalView.current
    DisposableEffect(activa) {
        vista.keepScreenOn = activa
        onDispose { vista.keepScreenOn = false }
    }
}

// Avisa a la actividad de que debe interceptar las teclas de volumen.
@Composable
fun TeclasVolumen(activas: Boolean) {
    DisposableEffect(activas) {
        Teclas.activo = activas
        onDispose { Teclas.activo = false }
    }
}

// Matriz de color para escala de grises y/o colores invertidos (null si no hay ninguno).
fun construirFiltro(grises: Boolean, invertir: Boolean): ColorFilter? {
    if (!grises && !invertir) return null
    val matriz = ColorMatrix()
    if (grises) matriz.setToSaturation(0f)
    if (invertir) {
        matriz *= ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
    }
    return ColorFilter.colorMatrix(matriz)
}

// Orientación y brillo propios mientras el visor está abierto. Al salir se restauran.
@Composable
fun AjustesPantalla(almacen: Almacen) {
    val vista = LocalView.current
    val actividad = vista.context as? Activity

    DisposableEffect(almacen.orientacion) {
        actividad?.requestedOrientation = when (almacen.orientacion) {
            Orientacion.LIBRE -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            Orientacion.VERTICAL -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            Orientacion.HORIZONTAL -> ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        }
        onDispose { actividad?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    DisposableEffect(almacen.brilloPersonalizado, almacen.brillo) {
        val ventana = actividad?.window
        if (ventana != null) {
            val atributos = ventana.attributes
            atributos.screenBrightness = if (almacen.brilloPersonalizado) almacen.brillo.coerceIn(0.01f, 1f)
            else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            ventana.attributes = atributos
        }
        onDispose {
            if (ventana != null) {
                val atributos = ventana.attributes
                atributos.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                ventana.attributes = atributos
            }
        }
    }
}

/** Número de capítulo sacado del nombre («Capítulo 12.5: …» → 12.5), con el reconocedor de Komikku. */
private fun numeroCapitulo(nombre: String): Float? =
    com.example.lector.ext.ReconocerCapitulo.numero("", nombre).takeIf { it >= 0f }

/** Cuántos capítulos enteros faltan entre dos (0 si son seguidos o no se sabe). */
private fun huecoCapitulos(a: String, b: String): Int {
    val x = numeroCapitulo(a) ?: return 0
    val y = numeroCapitulo(b) ?: return 0
    return (kotlin.math.floor(maxOf(x, y)) - kotlin.math.floor(minOf(x, y)) - 1).toInt().coerceIn(0, 999)
}

/** Copia [texto] al portapapeles y lo avisa (Android 13+ ya muestra su propio aviso). */
fun copiarTexto(ctx: Context, texto: String) {
    if (texto.isBlank()) return
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newPlainText("Shiori", texto))
    if (android.os.Build.VERSION.SDK_INT < 33) Avisos.mostrar("Copiado")
}

/** Capítulos bloqueados para los que ya se abrió la web sola (no volver a abrirla en cada reintento). */
private object CapitulosAbiertosBloqueo {
    private val vistos = java.util.Collections.synchronizedSet(HashSet<String>())
    fun primeraVez(clave: String) = vistos.add(clave)
}
