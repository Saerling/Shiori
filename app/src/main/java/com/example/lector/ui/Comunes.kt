package com.example.lector.ui

import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Tri
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** Una acción de la barra flotante de selección (Marcar leído, Descargar, Borrar…). */
class AccionBarra(val icono: ImageVector, val texto: String, val alPulsar: () -> Unit)

/** Barra flotante de acciones para la selección múltiple (como la de Komikku). Aparece desde abajo. */
@Composable
fun BarraAcciones(visible: Boolean, acciones: List<AccionBarra>, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible, modifier = modifier,
        enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 500f)) { it } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(150)),
    ) {
        Row(
            Modifier.subeAvisos("seleccion").navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth()
                .vidrioFlotante(CircleShape)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            acciones.forEach { a ->
                Column(
                    Modifier.widthIn(min = 64.dp).pressable(a.alPulsar).padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(a.icono, a.texto, tint = LectorColors.Text, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(2.dp))
                    LText(a.texto, LectorType.Label.copy(fontSize = 11.sp), maxLines = 1, color = LectorColors.Text)
                }
            }
        }
    }
}

/** Cabecera durante la selección: «N seleccionados», cerrar, seleccionar todo e invertir. */
@Composable
fun CabeceraSeleccion(cantidad: Int, onCerrar: () -> Unit, onTodo: () -> Unit, onInvertir: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BotonRedondoTema(Icons.Rounded.Close, "Terminar selección", onCerrar)
        Spacer(Modifier.width(12.dp))
        Odometro("$cantidad", LectorType.Display.copy(fontSize = 26.sp))
        LText(if (cantidad == 1) " seleccionado" else " seleccionados", LectorType.Section, Modifier.weight(1f), maxLines = 1)
        ChipSel("Todo", false, onClick = onTodo)
        Spacer(Modifier.width(8.dp))
        ChipSel("Invertir", false, onClick = onInvertir)
    }
}

/** Botón redondo con el fondo de píldora del tema (cabeceras de las pantallas). */
@Composable
fun BotonRedondoTema(icono: ImageVector, desc: String, onClick: () -> Unit, modifier: Modifier = Modifier, tam: Dp = 44.dp) {
    Box(
        modifier.size(tam).pressable(onClick).clip(CircleShape)
            .background(if (LocalEnHoja.current) LectorColors.HojaFila else RellenoPildora).contorno(CircleShape),
        Alignment.Center,
    ) {
        Icon(icono, desc, tint = LectorColors.Text, modifier = Modifier.size(22.dp))
    }
}

/** Mensaje centrado para pantallas o listas vacías, con una acción opcional. */
@Composable
fun MensajeVacio(texto: String, accion: String? = null, onAccion: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(horizontal = 40.dp).padding(bottom = 120.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            texto, color = LectorColors.Muted, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
        )
        if (accion != null && onAccion != null) {
            Spacer(Modifier.height(16.dp))
            PillButton(accion, Icons.Rounded.KeyboardArrowRight, onAccion)
        }
    }
}

/** Fila de filtro de tres estados (□ ignorar · ✓ incluir · ✕ excluir), como los filtros de Komikku. */
@Composable
fun FilaTri(titulo: String, estado: Tri, onCambio: (Tri) -> Unit) {
    val acento = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().resaltable { onCambio(estado.siguiente()) }.padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(24.dp).clip(SuaveShape(7.dp))
                .background(
                    when (estado) {
                        Tri.IGNORAR -> Color.Transparent
                        Tri.INCLUIR -> acento
                        Tri.EXCLUIR -> LectorColors.Error
                    },
                )
                .border(2.dp, if (estado == Tri.IGNORAR) LectorColors.Muted else Color.Transparent, SuaveShape(7.dp)),
            Alignment.Center,
        ) {
            when (estado) {
                Tri.INCLUIR -> LText("✓", LectorType.Body, color = com.example.lector.textoSobre(acento))
                Tri.EXCLUIR -> LText("✕", LectorType.Body, color = Color.White)
                Tri.IGNORAR -> {}
            }
        }
        Spacer(Modifier.width(18.dp))
        LText(titulo, LectorType.Body.copy(fontSize = 16.sp), Modifier.weight(1f))
    }
}

/** Fila de orden: marca la opción elegida con una flecha ↑/↓ según el sentido (tocar otra vez invierte). */
@Composable
fun FilaOrden(titulo: String, elegida: Boolean, ascendente: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().resaltable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(24.dp), Alignment.Center) {
            if (elegida) LText(if (ascendente) "↑" else "↓", LectorType.Section.copy(fontSize = 18.sp), color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(18.dp))
        LText(titulo, LectorType.Body.copy(fontSize = 16.sp), Modifier.weight(1f), color = if (elegida) MaterialTheme.colorScheme.primary else LectorColors.Text)
    }
}

/** Pestañas en píldora dentro de una hoja (Filtro / Ordenar / Mostrar…). */
@Composable
fun PestanasPildora(titulos: List<String>, elegida: Int, onElegir: (Int) -> Unit, modifier: Modifier = Modifier) {
    // Grupo de botones conectados (Expressive).
    GrupoBotones(titulos, elegida, onElegir, modifier.padding(horizontal = 20.dp, vertical = 8.dp))
}


/** Cuántas hojas inferiores hay abiertas: mientras haya alguna, la app de detrás retrocede (ver MainActivity). */
object Hojas {
    var abiertas by mutableIntStateOf(0)
    /** 0..1: cuánto se ha alejado la app detrás de la hoja más abierta (sigue al arrastre). Leer al dibujar. */
    val presencia: Float get() = 0f
}

/**
 * Panel que crece donde tocaste: lo corto (filtros, opciones, el menú de una portada) nace del dedo, flota sobre lo que
 * estabas viendo y vuelve a él al cerrarse. Se cierra tocando fuera o con atrás. Con [centrado] (avisos que salen solos)
 * aparece en medio. Con [abajo] es la hoja inferior: solo para ajustar lo que ya se está viendo (los ajustes del lector).
 */
@Composable
fun HojaLector(onCerrar: () -> Unit, centrado: Boolean = false, abajo: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    DisposableEffect(Unit) {
        Hojas.abiertas++
        onDispose { Hojas.abiertas-- }
    }
    if (abajo) HojaAbajo(onCerrar, content) else PanelQueCrece(onCerrar, centrado, content)
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun HojaAbajo(onCerrar: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = LectorColors.Hoja,
        contentColor = LectorColors.Text,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = { Box(Modifier.padding(vertical = 14.dp).size(36.dp, 4.dp).clip(CircleShape).background(LectorColors.Muted.copy(alpha = 0.5f))) },
    ) {
        CompositionLocalProvider(LocalContentColor provides LectorColors.Text, LocalEnHoja provides true) {
            Column(Modifier.fillMaxWidth().heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.85f).dp)) { content() }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

/** Un panel abierto: su contenido se pinta en [PanelesHost], por encima de todo y con las coordenadas de la app. */
private class PanelAbierto(
    val origen: androidx.compose.ui.geometry.Offset, cerrar: () -> Unit, contenido: @Composable ColumnScope.() -> Unit,
) {
    var cerrar by mutableStateOf(cerrar)
    var contenido by mutableStateOf(contenido)
    /** Quien lo abrió ya lo dio por cerrado: solo le queda encogerse. */
    var saliendo by mutableStateOf(false)
}

private val paneles = androidx.compose.runtime.mutableStateListOf<PanelAbierto>()

/** Hay un panel encima: lo de debajo no se lee con TalkBack ni recibe toques. */
val hayPanel: Boolean get() = paneles.any { !it.saliendo }

@Composable
private fun PanelQueCrece(onCerrar: () -> Unit, centrado: Boolean, content: @Composable ColumnScope.() -> Unit) {
    // De dónde nace: el último toque en la app (o el centro, si salió solo).
    val panel = remember { PanelAbierto(if (centrado) androidx.compose.ui.geometry.Offset.Unspecified else OrigenToque.punto, onCerrar, content) }
    androidx.compose.runtime.SideEffect { panel.cerrar = onCerrar; panel.contenido = content }
    DisposableEffect(panel) { paneles.add(panel); onDispose { panel.saliendo = true } }
}

/** Donde viven los paneles. Va una vez, al final de la raíz de la app. */
@Composable
fun PanelesHost() { paneles.forEach { p -> androidx.compose.runtime.key(p) { PanelFlotante(p) } } }

@Composable
private fun PanelFlotante(panel: PanelAbierto) {
    val origen = panel.origen
    val abierto = remember { androidx.compose.animation.core.Animatable(0f) }
    val ambito = androidx.compose.runtime.rememberCoroutineScope()
    val cerrando = remember { booleanArrayOf(false) }
    fun cerrar() {
        if (cerrando[0]) return
        cerrando[0] = true
        ambito.launch {
            abierto.animateTo(0f, tween(150, easing = EnfasisEasing))
            panel.cerrar()
            kotlinx.coroutines.delay(150)
            cerrando[0] = false // si quien lo abrió decide dejarlo, vuelve a estar a mano
            if (!panel.saliendo) abierto.snapTo(1f)
        }
    }
    androidx.activity.compose.BackHandler(enabled = !panel.saliendo) { cerrar() }
    LaunchedEffect(panel.saliendo) {
        if (!panel.saliendo) abierto.animateTo(1f, spring(0.78f, 420f, 0.001f))
        else {
            // Al elegir una opción también se encoge hacia el dedo (antes solo al tocar fuera).
            if (abierto.value > 0f) abierto.animateTo(0f, if (Mov.reducido) tween(80) else tween(150, easing = EnfasisEasing))
            paneles.remove(panel)
        }
    }
    val pivote = remember { arrayOf(androidx.compose.ui.graphics.TransformOrigin.Center) }
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    val arribaPx = WindowInsets.safeDrawing.getTop(densidad)
    val abajoPx = WindowInsets.safeDrawing.getBottom(densidad)
    val forma = RoundedCornerShape(28.dp)
    androidx.compose.ui.layout.Layout(
        modifier = Modifier.fillMaxSize()
            .drawBehind { drawRect(Color.Black.copy(alpha = 0.5f * abierto.value.coerceIn(0f, 1f))) }
            // Mientras se va, los toques no llegan a sus botones (repetirían la acción).
            .then(
                if (panel.saliendo) Modifier.pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach { it.consume() } }
                } else Modifier.pointerInput(Unit) { detectTapGestures { cerrar() } },
            ),
        content = {
            Column(
                Modifier
                    .graphicsLayer {
                        val p = abierto.value
                        val e = 0.35f + 0.65f * p
                        scaleX = e; scaleY = e
                        alpha = (p * 2.4f).coerceIn(0f, 1f)
                        transformOrigin = pivote[0]
                    }
                    .clip(forma).background(LectorColors.Hoja).border(0.6.dp, LectorColors.Linea, forma)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .animateContentSize(spring(1f, 500f))
                    .padding(top = 18.dp, bottom = 6.dp),
            ) { CompositionLocalProvider(LocalContentColor provides LectorColors.Text, LocalEnHoja provides true) { panel.contenido(this) } }
        },
    ) { medibles, c ->
        val margen = 12.dp.roundToPx()
        val alto = c.maxHeight; val ancho = c.maxWidth
        val util = (alto - arribaPx - abajoPx - margen * 2).coerceAtLeast(0)
        val w = (ancho - 44.dp.roundToPx()).coerceAtMost(400.dp.roundToPx()).coerceAtLeast(0)
        val p = medibles[0].measure(androidx.compose.ui.unit.Constraints(minWidth = w, maxWidth = w, maxHeight = if (alto < 600.dp.roundToPx()) util else minOf(util, (alto * 0.72f).roundToInt())))
        val libre = origen.isSpecified
        val px = if (libre) origen.x else ancho / 2f
        val py = if (libre) origen.y else alto / 2f
        val x = (px - w / 2f).roundToInt().coerceIn(margen, (ancho - w - margen).coerceAtLeast(margen))
        val dedo = 24.dp.toPx()
        // Desde la mitad de abajo crece hacia arriba; desde la de arriba, hacia abajo.
        val ideal = if (!libre) (alto - p.height) / 2f else if (py > alto / 2f) py + dedo - p.height else py - dedo
        val y = ideal.roundToInt().coerceIn(arribaPx + margen, (alto - abajoPx - margen - p.height).coerceAtLeast(arribaPx + margen))
        pivote[0] = androidx.compose.ui.graphics.TransformOrigin(
            ((px - x) / w.coerceAtLeast(1)).coerceIn(0f, 1f), ((py - y) / p.height.coerceAtLeast(1)).coerceIn(0f, 1f),
        )
        layout(ancho, alto) { p.place(x, y) }
    }
}

/**
 * Barra de desplazamiento rápido para listas largas (se pone encima de la lista, ocupando lo mismo): aparece al
 * moverse, y su «pulgar» se puede arrastrar para saltar por la lista. Mientras se arrastra enseña una burbuja con la
 * sección: el `contentType` del primer elemento visible, si es un texto. Solo el pulgar recibe toques, y solo cuando se ve.
 */
@Composable
private fun BarraBase(
    total0: () -> Int, vis0: () -> Int, primero0: () -> Int, seccion0: () -> String?, mov0: () -> Boolean,
    ir0: suspend (Int) -> Unit, modifier: Modifier,
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var arrastrando by remember { mutableStateOf(false) }
    var alto by remember { mutableIntStateOf(1) }
    val total by remember { androidx.compose.runtime.derivedStateOf { total0() } }
    val visibles by remember { androidx.compose.runtime.derivedStateOf { vis0().coerceAtLeast(1) } }
    val fraccion by remember {
        androidx.compose.runtime.derivedStateOf {
            val t = total0() - vis0()
            if (t <= 0) 0f else (primero0().toFloat() / t).coerceIn(0f, 1f)
        }
    }
    val seccion by remember {
        androidx.compose.runtime.derivedStateOf { seccion0() }
    }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(mov0(), arrastrando) {
        if (mov0() || arrastrando) visible = true
        else { kotlinx.coroutines.delay(1500); visible = false }
    }
    if (total <= visibles * 2) return // lista corta: no hace falta
    val opacidad by androidx.compose.animation.core.animateFloatAsState(if (visible) 1f else 0f, tween(250), label = "barra")
    val ancho by androidx.compose.animation.core.animateDpAsState(if (arrastrando) 10.dp else 5.dp, label = "anchoBarra")
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    val altoPulgar = 56.dp
    val y = with(densidad) { ((alto - altoPulgar.toPx()).coerceAtLeast(0f) * fraccion).toDp() }

    Box(modifier.fillMaxSize().onSizeChanged { alto = it.height }.graphicsLayer { alpha = opacidad }) {
        // Solo el pulgar tapa la lista, y solo mientras se ve.
        Box(
            Modifier.align(Alignment.TopEnd).offset(y = y).width(36.dp).height(altoPulgar)
                .then(
                    if (!visible) Modifier else Modifier.pointerInput(total) {
                        val libre = { (alto - altoPulgar.toPx()).coerceAtLeast(1f) }
                        // Se arrastra desde donde está: agarrarlo por un lado no hace saltar la lista.
                        var arriba = 0f
                        detectVerticalDragGestures(
                            onDragStart = { arrastrando = true; arriba = fraccion * libre() },
                            onDragEnd = { arrastrando = false },
                            onDragCancel = { arrastrando = false },
                        ) { cambio, dy ->
                            cambio.consume()
                            arriba = (arriba + dy).coerceIn(0f, libre())
                            val destino = (arriba / libre() * (total - visibles)).roundToInt().coerceIn(0, (total - 1).coerceAtLeast(0))
                            scope.launch { ir0(destino) }
                        }
                    },
                ),
        ) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(end = 6.dp).width(ancho).fillMaxHeight()
                    .clip(CircleShape).background(if (arrastrando) LectorColors.Text else LectorColors.Muted.copy(alpha = 0.8f)),
            )
        }
        val s = seccion
        if (arrastrando && s != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(end = 44.dp).offset(y = y + 8.dp)
                    .clip(CircleShape).background(LectorColors.Aviso).padding(horizontal = 16.dp, vertical = 9.dp),
            ) { LText(s, LectorType.Body, maxLines = 1) }
        }
    }
}

@Composable
fun BarraDesplazamiento(estado: androidx.compose.foundation.lazy.LazyListState, modifier: Modifier = Modifier) = BarraBase(
    { estado.layoutInfo.totalItemsCount }, { estado.layoutInfo.visibleItemsInfo.size }, { estado.firstVisibleItemIndex },
    { estado.layoutInfo.visibleItemsInfo.firstOrNull()?.contentType as? String }, { estado.isScrollInProgress },
    { estado.scrollToItem(it) }, modifier,
)

/** La misma barra para cuadrículas (biblioteca en cuadrícula). */
@Composable
fun BarraDesplazamiento(estado: androidx.compose.foundation.lazy.grid.LazyGridState, modifier: Modifier = Modifier) = BarraBase(
    { estado.layoutInfo.totalItemsCount }, { estado.layoutInfo.visibleItemsInfo.size }, { estado.firstVisibleItemIndex },
    { estado.layoutInfo.visibleItemsInfo.firstOrNull()?.contentType as? String }, { estado.isScrollInProgress },
    { estado.scrollToItem(it) }, modifier,
)
