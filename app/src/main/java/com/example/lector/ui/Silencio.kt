package com.example.lector.ui

import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind

import androidx.compose.animation.core.animateFloatAsState

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/*
 * «Silencio»: la identidad propia de Shiori 3.
 * Vidrio solo en lo que flota sobre el contenido (barra, mini lector, controles), monocromo,
 * y el color lo ponen las portadas.
 */

/** Vidrio dentro de las pantallas (barras de arriba): translúcido, con la intensidad elegida. */
@Composable
private fun FondoVidrio(modifier: Modifier = Modifier) =
    Box(modifier.fondoCabecera(0.99f - 0.14f * Aspecto.vidrio))

/**
 * Barra de pestañas flotante (el «dock» de ColorOS 17): una cápsula de vidrio con las cinco pestañas y, aparte, la
 * esfera de Más. La pestaña activa la marca una cápsula de luz que se desliza con un muelle de una a otra.
 */
@Composable
fun BarraSilencio(selected: LectorTab, onSelect: (LectorTab) -> Unit, modifier: Modifier = Modifier) {
    val pestanas = remember { listOf(LectorTab.Home, LectorTab.Library, LectorTab.Updates, LectorTab.History, LectorTab.More) }
    // En Explorar no hay elegida: recogida, la barra se queda en la última en la que estuviste (nunca un círculo vacío).
    val ultima = remember { intArrayOf(0) }
    pestanas.indexOf(selected).let { if (it >= 0) ultima[0] = it }
    val indice = ultima[0]
    // Como en iOS 26: mientras bajas por una lista la cápsula se recoge hasta quedarse en la pestaña activa; al subir
    // (o al tocarla) vuelve a abrirse. La búsqueda sigue en su esfera.
    val compacta = BarraCompacta.activa
    // El pliegue y la luz se leen al medir y al dibujar: abrir o cerrar la barra no la recompone en cada fotograma.
    val abierta = animateFloatAsState(if (compacta) 0f else 1f, spring(dampingRatio = 0.82f, stiffness = 420f), label = "barraAbierta")
    val plegada: () -> Float = remember(abierta) { { abierta.value } }
    // Cuánto necesita la elegida para su nombre entero (22 del icono + 7 + el texto + 8 a cada lado). La letra crece como mucho un 15 %:
    // más ya no cabe junto a las otras cuatro.
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    val estiloNombre = LectorType.Body.copy(fontSize = if (densidad.fontScale > 1.15f) (14.5f * 1.15f / densidad.fontScale).sp else 14.5.sp, letterSpacing = (-0.015).em, fontWeight = FontWeight.SemiBold)
    val medidor = androidx.compose.ui.text.rememberTextMeasurer()
    val anchos = remember(medidor, estiloNombre, densidad) {
        pestanas.map { medidor.measure(nombrePestana(it), estiloNombre, maxLines = 1).size.width + with(densidad) { 47.dp.roundToPx() } }
    }
    val elegida = pestanas.map { t -> animateFloatAsState(if (t == selected) 1f else 0f, tween(520, easing = SuaveEasing), label = "pesoPestana") }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        val forma = CircleShape
        // La píldora mide lo que miden sus pestañas: 40 cada una y, la elegida, además su nombre.
        Box(Modifier.weight(1f, fill = false).height(54.dp).layout { m, c ->
            val suelta = 40.dp.roundToPx()
            var w = 10.dp.roundToPx() + suelta * pestanas.size
            pestanas.indices.forEach { i -> w += ((anchos[i] - suelta) * elegida[i].value.coerceAtLeast(0f)).roundToInt() }
            val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(w.coerceIn(0, c.maxWidth), c.maxHeight))
            layout(p.width, p.height) { p.place(0, 0) }
        }) {
            Box(Modifier.fillMaxHeight().anchoFraccion(54.dp, plegada).vidrioFlotante(forma).destelloToque()) {
                // La pestaña elegida se ensancha y enseña su nombre AL LADO del icono, dentro de su cápsula de luz
                // (antes: cinco nombres de 9 sp debajo de los iconos, apretados). El ancho fluye con un muelle.
                androidx.compose.ui.layout.Layout(
                    modifier = Modifier.fillMaxSize().padding(5.dp),
                    content = {
                        pestanas.forEachIndexed { i, t ->
                            PestanaBarra(t, t == selected, i == indice, plegada, compacta, estiloNombre) {
                                if (compacta) { Tacto.tic(); BarraCompacta.activa = false } else onSelect(t)
                            }
                        }
                    },
                ) { medibles, c ->
                    // Recogida: las demás se quedan sin ancho y la elegida ocupa la cápsula.
                    val k = plegada().coerceIn(0f, 1f)
                    val w = c.maxWidth.toFloat()
                    val otra = minOf(40.dp.toPx(), w / (medibles.size + 1))
                    val tope = maxOf(otra, w - 34.dp.toPx() * (medibles.size - 1))
                    val partes = FloatArray(medibles.size) { i ->
                        val suyo = anchos[i].toFloat().coerceIn(otra, tope)
                        val e = elegida[i].value.coerceIn(0f, 1f)
                        (otra + (suyo - otra) * e) * (if (i == indice) 1f else k)
                    }
                    val total = partes.sum().coerceAtLeast(1e-6f)
                    var x = 0f
                    val piezas = medibles.mapIndexed { i, m ->
                        val desde = x.roundToInt(); x += partes[i] / total * w
                        desde to m.measure(androidx.compose.ui.unit.Constraints.fixed((x.roundToInt() - desde).coerceAtLeast(0), c.maxHeight))
                    }
                    layout(c.maxWidth, c.maxHeight) { piezas.forEach { (px, p) -> p.placeRelative(px, 0) } }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        // La búsqueda (Explorar) va aparte, en su propia esfera, como en Apple Music.
        val activa = selected == LectorTab.Search
        val fuente = remember { MutableInteractionSource() }
        Box(
            Modifier.size(54.dp).respuestaFlexible(fuente, 0.88f).vidrioFlotante(CircleShape).destelloToque()
                .selectable(selected = activa, interactionSource = fuente, indication = null, role = Role.Tab) { Tacto.tic(); onSelect(LectorTab.Search) },
            contentAlignment = Alignment.Center,
        ) {
            if (activa) Box(Modifier.matchParentSize().padding(5.dp).clip(CircleShape).background(LectorColors.Text.copy(alpha = 0.12f)))
            IconoTinta(Icons.Rounded.Search, "Explorar", 23.dp) { LectorColors.Text }
        }
    }
}

/** Un icono cuyo color se lee al dibujar (Icon recompone con cada cambio de tinte). */
@Composable
private fun IconoTinta(icono: androidx.compose.ui.graphics.vector.ImageVector, desc: String?, tam: androidx.compose.ui.unit.Dp, tinta: () -> Color) {
    val pintor = androidx.compose.ui.graphics.vector.rememberVectorPainter(icono)
    Box(
        Modifier.size(tam).then(if (desc == null) Modifier else Modifier.semantics { contentDescription = desc; role = Role.Image })
            .drawBehind { val lado = size; with(pintor) { draw(lado, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(tinta())) } },
    )
}

private fun nombrePestana(t: LectorTab) = when (t) { LectorTab.Updates -> "Novedades"; LectorTab.Library -> "Biblioteca"; else -> t.label }

/** Ancho del riel de tablet. */
val AnchoRiel = 96.dp

/** Riel vertical de tablet: las mismas pestañas en una cápsula de vidrio y la esfera de Explorar debajo. */
@Composable
fun RielSilencio(selected: LectorTab, onSelect: (LectorTab) -> Unit) {
    val pestanas = remember { listOf(LectorTab.Home, LectorTab.Library, LectorTab.Updates, LectorTab.History, LectorTab.More) }
    var pulsada by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    BoxWithConstraints(Modifier.bajoLaHora().navigationBarsPadding().padding(start = 12.dp, top = 4.dp, bottom = 4.dp)) {
    // Con el celular en horizontal hay poco alto: las pestañas se reparten lo que hay y la esfera nunca baja de 48 dp.
    val justo = maxHeight < 410.dp
    val esfera = if (justo) 48.dp else 62.dp
    val altoPestana = ((maxHeight - esfera - (if (justo) 24.dp else 28.dp)) / 5).coerceIn(44.dp, 64.dp)
    Column(if (justo) Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()) else Modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.width(76.dp).vidrioFlotante(CircleShape).padding(vertical = 8.dp)) {
            pestanas.forEachIndexed { i, t ->
                val d = if (pulsada < 0) 9 else kotlin.math.abs(i - pulsada)
                val lupa by animateFloatAsState(if (!Fx.activas) 1f else when (d) { 0 -> 1.28f; 1 -> 1.1f; else -> 1f }, spring(dampingRatio = 0.86f, stiffness = 600f), label = "lupaR")
                Box(Modifier.fillMaxWidth().height(altoPestana).padding(4.dp).background(if (t == selected) LectorColors.Text.copy(alpha = 0.10f) else Color.Transparent, CircleShape)) {
                    PestanaSilencio(t, t == selected, Modifier.fillMaxWidth(), lupa, conNombre = altoPestana >= 50.dp, alPulsar = { p -> pulsada = if (p) i else if (pulsada == i) -1 else pulsada }) { onSelect(t) }
                }
            }
        }
        Spacer(Modifier.height(if (justo) 8.dp else 12.dp))
        val activa = selected == LectorTab.Search
        Box(
            Modifier.size(esfera).vidrioFlotante(CircleShape).clip(CircleShape)
                .selectable(selected = activa, role = Role.Tab) { Tacto.tic(); onSelect(LectorTab.Search) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Search, "Explorar", tint = LectorColors.Text, modifier = Modifier.size(25.dp)) }
    }
    }
}

@Composable
private fun PestanaBarra(
    t: LectorTab, activa: Boolean, ancla: Boolean, abierta: () -> Float, compacta: Boolean,
    estilo: androidx.compose.ui.text.TextStyle, onClick: () -> Unit,
) {
    val luz by animateFloatAsState(if (activa) 1f else 0f, spring(stiffness = 700f), label = "luzPestana")
    val tinta: () -> Color = { LectorColors.Text }
    val fuente = remember { MutableInteractionSource() }
    val pulsada by fuente.collectIsPressedAsState()
    val escala by animateFloatAsState(if (pulsada) 0.92f else 1f, spring(dampingRatio = 0.9f, stiffness = 900f), label = "pulsaPestana")
    val nombre = nombrePestana(t)
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { scaleX = escala; scaleY = escala; if (!ancla) alpha = abierta().coerceIn(0f, 1f) }
            .clip(CircleShape)
            .drawBehind { if (luz > 0f) drawRoundRect(LectorColors.Text.copy(alpha = (if (TemaActual.oscuro) 0.13f else 0.08f) * luz), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)) }
            .selectable(selected = activa, interactionSource = fuente, indication = null, role = Role.Tab, onClick = { Tacto.tic(); onClick() })
            .then(if (compacta && ancla) Modifier.semantics { stateDescription = "Barra recogida: toca para ver las pestañas" } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconoTinta(if (activa) t.icon else t.iconoApagado, nombre, 22.dp, tinta)
            androidx.compose.animation.AnimatedVisibility(
                activa && !compacta,
                enter = androidx.compose.animation.fadeIn(tween(180, delayMillis = 60)) + androidx.compose.animation.expandHorizontally(spring(dampingRatio = 0.9f, stiffness = 500f)),
                exit = androidx.compose.animation.fadeOut(tween(90)) + androidx.compose.animation.shrinkHorizontally(spring(dampingRatio = 0.9f, stiffness = 600f)),
            ) {
                TextoTinta(nombre, estilo, Modifier.padding(start = 7.dp), tinta)
            }
        }
    }
}

/** Una línea de texto cuyo color se lee al dibujar. */
@Composable
private fun TextoTinta(texto: String, estilo: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier, tinta: () -> Color) =
    androidx.compose.foundation.text.BasicText(
        texto, modifier, estilo, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, maxLines = 1,
        color = androidx.compose.ui.graphics.ColorProducer { tinta() },
    )

@Composable
private fun PestanaSilencio(t: LectorTab, activa: Boolean, modifier: Modifier, lupa: Float = 1f, conNombre: Boolean = true, alPulsar: (Boolean) -> Unit = {}, onClick: () -> Unit) {
    val tinta = LectorColors.Text
    val fuente = remember { MutableInteractionSource() }
    val pulsadaAhora by fuente.collectIsPressedAsState()
    androidx.compose.runtime.LaunchedEffect(pulsadaAhora) { alPulsar(pulsadaAhora) }
    Column(
        modifier.fillMaxHeight()
            .selectable(selected = activa, interactionSource = fuente, indication = null, role = Role.Tab, onClick = { Tacto.tic(); onClick() }),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val salto = rememberSalto(activa)
        Icon(if (activa) t.icon else t.iconoApagado, null, tint = tinta, modifier = Modifier.size(22.dp).graphicsLayer { scaleX = salto * lupa; scaleY = salto * lupa; translationY = -(lupa - 1f) * 14.dp.toPx() })
        // Solo la pestaña elegida lleva su nombre, a un tamaño legible (antes 9 sp en las cinco: apretado y con ruido).
        androidx.compose.animation.AnimatedVisibility(activa && conNombre, enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(), exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()) {
            val escalaLetra = androidx.compose.ui.platform.LocalDensity.current.fontScale
            LText(nombrePestana(t), LectorType.Label.copy(fontSize = (if (escalaLetra > 1.1f) 11f * 1.1f / escalaLetra else 11f).sp, fontWeight = FontWeight.SemiBold), color = tinta, maxLines = 1)
        }
    }
}

/** Mini lector: píldora de vidrio con la portada, el capítulo y un botón para seguir. */
@Composable
fun MiniSilencio(
    titulo: String, subtitulo: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    progreso: Float? = null,
    portada: @Composable (Modifier) -> Unit,
) {
    Box(modifier.fillMaxWidth().height(56.dp).vidrioFlotante(CircleShape).clickable(onClickLabel = "Seguir leyendo", onClick = onClick)) {
        Row(Modifier.fillMaxSize().padding(start = 7.dp, end = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            portada(Modifier.size(42.dp).clip(CircleShape))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                TextoTinta(titulo, LectorType.Body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.015).em)) { LectorColors.Text }
                TextoTinta(subtitulo, LectorType.Label) { LectorColors.Muted }
            }
            Box(Modifier.size(42.dp).esfera(CircleShape, Color.Transparent).background(LectorColors.Text).clickable(onClickLabel = "Seguir leyendo", onClick = onClick), contentAlignment = Alignment.Center) {
                IconoTinta(Icons.Rounded.PlayArrow, "Seguir leyendo", 19.dp) { LectorColors.Bg }
            }
        }
        if (progreso != null) BarraLuminosa(progreso, Modifier.align(Alignment.BottomCenter).padding(horizontal = 30.dp), alto = 2.dp)
    }
}

// ───────────── Piezas de página (Silencio) ─────────────

/** Botón redondo de vidrio (atrás, menús) que flota sobre el contenido. */
@Composable
fun BotonVidrio(icono: androidx.compose.ui.graphics.vector.ImageVector, descripcion: String, modifier: Modifier = Modifier, tam: androidx.compose.ui.unit.Dp = 42.dp, onClick: () -> Unit) =
    BotonCirculo(icono, descripcion, onClick, modifier, tam = tam)

/**
 * Página con título grande (34 sp) que, al desplazar, pasa a una barra de vidrio arriba con el título pequeño
 * centrado, como en iOS.
 */
@Composable
fun PaginaSilencio(
    titulo: String, onBack: (() -> Unit)?, acciones: @Composable RowScope.() -> Unit = {}, sub: String? = null,
    scroll: androidx.compose.foundation.ScrollState = androidx.compose.foundation.rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    val umbral = with(densidad) { 40.dp.toPx() }
    // La barra aparece justo cuando el título grande llega al botón atrás; el título se apaga a la vez (sin solaparse).
    val alfa: () -> Float = { (scroll.value / umbral).coerceIn(0f, 1f) } // se lee al dibujar
    // No se queda a medio plegar: al parar en ese tramo se asienta en el extremo más cercano (abierto si no hay recorrido).
    androidx.compose.runtime.LaunchedEffect(scroll, umbral) {
        androidx.compose.runtime.snapshotFlow { scroll.isScrollInProgress }.collect { moviendo -> // (con collectLatest se cancelaría a sí mismo sin fin)
            val y = scroll.value
            if (moviendo || y <= 0 || y >= umbral) return@collect
            val destino = if (scroll.maxValue < umbral || y < umbral / 2) 0 else kotlin.math.ceil(umbral).toInt()
            // Si lo tomas con el dedo a mitad, manda el dedo.
            try { scroll.animateScrollTo(destino, Muelles.efectosLento()) }
            catch (e: kotlinx.coroutines.CancellationException) { currentCoroutineContext().ensureActive() }
        }
    }
    Box(Modifier.fillMaxSize().fondoPantalla()) {
        ColumnaPiezas(Modifier.fillMaxSize().verticalScroll(scroll).bajoLaHora().padding(bottom = 120.dp).anchoLectura()) {
            Spacer(Modifier.height(60.dp))
            LText(titulo, LectorType.Display, modifier = Modifier.fillMaxWidth().padding(horizontal = MargenLateral + 3.dp).graphicsLayer { alpha = 1f - alfa(); translationY = scroll.value * 0.25f }, maxLines = 2)
            if (sub != null) LText(sub, LectorType.Body.copy(fontSize = 15.sp, lineHeight = 20.sp), Modifier.padding(horizontal = MargenLateral + 3.dp).padding(top = 3.dp, bottom = 4.dp), color = LectorColors.Muted)
            Spacer(Modifier.height(10.dp))
            content()
        }
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = alfa() }) {
            val fondo = LectorColors.Bg
            Box(Modifier.matchParentSize().drawBehind { drawRect(Brush.verticalGradient(0f to fondo, 0.84f to fondo, 1f to fondo.copy(alpha = 0f))) })
            Box(Modifier.fillMaxWidth().bajoLaHora().height(56.dp), contentAlignment = Alignment.Center) {
                LText(titulo, LectorType.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em), maxLines = 1, modifier = Modifier.padding(horizontal = 70.dp))
            }
        }
        Row(Modifier.fillMaxWidth().bajoLaHora().padding(horizontal = MargenLateral, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) BotonVidrio(Icons.Rounded.ArrowBack, "Atrás", Modifier.botonPieza(), onClick = onBack)
            Spacer(Modifier.weight(1f))
            acciones()
        }
    }
}

private fun Modifier.graphicsLayerAlpha(a: Float) = this.then(Modifier.graphicsLayer { alpha = a })

/**
 * Fila de ajustes: icono en una esfera pequeña, título, detalle y chevron. Una tarjeta por fila, de esquinas continuas.
 */
@Composable
fun FilaSilencio(
    icon: androidx.compose.ui.graphics.vector.ImageVector?, titulo: String, detalle: String?,
    onClick: (() -> Unit)?, final: (@Composable () -> Unit)? = null,
    interruptor: Boolean? = null, mal: Boolean = false, bien: Boolean = false,
) {
    val forma = SuaveShape(20.dp)
    val fuente = remember { MutableInteractionSource() }
    // Dentro de una [ListaFilas] la tarjeta es de todas; suelta, lleva la suya.
    val enLista = LocalEnLista.current
    Box(if (enLista) Modifier.rayaDeFila(if (icon == null) 12.dp else 64.dp) else Modifier.padding(horizontal = MargenLateral, vertical = 3.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clip(forma).then(if (enLista) Modifier else Modifier.background(rellenoTarjeta()).bordeSuave(forma)).respuestaFlexible(fuente, 0.97f)
                .then(
                    if (interruptor != null && onClick != null) Modifier.toggleable(value = interruptor, interactionSource = fuente, indication = null, role = Role.Switch) { onClick() }
                    else if (onClick != null) Modifier.clickable(fuente, null, onClick = onClick) else Modifier
                )
                .heightIn(min = if (icon == null && detalle.isNullOrBlank()) 50.dp else 60.dp)
                .padding(start = if (!enLista) 14.dp else if (icon == null) 12.dp else 11.dp, end = if (enLista) 12.dp else 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(Modifier.size(38.dp).esfera(CircleShape, if (mal) LectorColors.Error.copy(alpha = 0.16f) else if (bien) LectorColors.Exito.copy(alpha = 0.18f) else LectorColors.CardHigh, sombra = false), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = if (mal) LectorColors.Error else if (bien) LectorColors.Exito else LectorColors.Text, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(15.dp))
            }
            Column(Modifier.weight(1f)) {
                LText(titulo, LectorType.Body.copy(fontSize = 15.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.012).em))
                if (!detalle.isNullOrBlank()) LText(detalle, LectorType.Label.copy(fontSize = 13.sp, lineHeight = 17.sp), Modifier.padding(top = 1.dp), color = LectorColors.Muted, maxLines = 3)
            }
            if (final != null) { Spacer(Modifier.width(12.dp)); final() }
            else if (onClick != null) { Spacer(Modifier.width(8.dp)); Icon(Trazos.Derecha, null, tint = LectorColors.Pista, modifier = Modifier.size(17.dp)) }
        }
    }
}

/** El interruptor de la app: la bola se asienta con un rebote corto. Con [onChange], se alterna y TalkBack lo lee como interruptor. */
@Composable
fun InterruptorSilencio(activado: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val pista = androidx.compose.animation.animateColorAsState(if (activado) LectorColors.Text else LectorColors.CardHigh, tween(250), label = "pistaInterruptor")
    val sitio = animateFloatAsState(if (activado) 1f else 0f, if (Mov.reducido) androidx.compose.animation.core.snap() else tween(420, easing = ReboteEasing), label = "interruptor")
    val linea = LectorColors.Linea
    // Apagado, la bola blanca sobre pista clara se distingue por su sombra; encendido, por el color de la pista.
    val bola = if (!TemaActual.oscuro) Color.White else if (activado) Color(0xFF0B0B0C) else Color(0xFFD9D8D4)
    Box(
        modifier.then(if (onChange != null) Modifier.toggleable(activado, remember { MutableInteractionSource() }, null, role = Role.Switch, onValueChange = onChange) else Modifier)
            .size(50.dp, 30.dp).drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                drawRoundRect(pista.value, cornerRadius = r)
                if (!activado) drawRoundRect(linea, cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                val c = Offset(15.dp.toPx() + 20.dp.toPx() * sitio.value, size.height / 2)
                drawCircle(Color.Black.copy(alpha = 0.14f), 12.5.dp.toPx(), Offset(c.x, c.y + 1.dp.toPx()))
                drawCircle(bola, 12.dp.toPx(), c)
            },
    )
}

/** Tarjeta de «Seguir leyendo»: la portada con su nombre y por dónde vas; el botón sigue leyendo sin pasar por la ficha. */
@Composable
fun TarjetaSeguir(
    comic: com.example.lector.Comic, almacen: com.example.lector.Almacen,
    onOpen: () -> Unit, onRead: () -> Unit, onLong: () -> Unit, elegido: Boolean = false, modifier: Modifier = Modifier,
) {
    val forma = SuaveShape(22.dp)
    Box(
        modifier.width(188.dp).height(256.dp).inclinarAlTocar(6f, 0.98f).clip(forma)
            .hazDeBorde(forma).origenTransicion().combinedClickableSilencio(onOpen, onLong),
    ) {
        ComicCover(comic, almacen, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp).background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.5f), 0.6f to Color.Black.copy(alpha = 0.64f), 1f to Color.Black.copy(alpha = 0.78f))))
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 13.dp, end = 6.dp, bottom = 7.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                LText(comic.titulo, LectorType.Body.copy(fontSize = 15.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em), color = Color.White, maxLines = 2)
                LText(comic.textoPagina(), LectorType.Label.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Normal), color = Color.White.copy(alpha = 0.88f), maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(42.dp).clip(CircleShape).clickable(onClickLabel = "Leer", onClick = onRead), contentAlignment = Alignment.Center) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PlayArrow, "Leer", tint = Color.Black, modifier = Modifier.size(17.dp)) }
            }
        }
        if (elegido) MarcaSeleccion(true, Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableSilencio(onClick: () -> Unit, onLong: () -> Unit) =
    this.then(Modifier.combinedClickable(onLongClickLabel = "Más opciones", onClick = onClick, onLongClick = onLong))

// ───────────── Biblioteca (Silencio) ─────────────



/** Categorías: FilterChip nativos de Material 3 en una fila; la elegida en blanco. Se desplaza para dejarla a la vista. */
@Composable
fun LibraryTabChips(labels: List<String>, counts: List<Int>?, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val textos = remember(labels, counts) { labels.mapIndexed { i, l -> counts?.getOrNull(i)?.let { "$l  $it" } ?: l } }
    FilaPildoras(textos, selected, onSelect, modifier, margen = 16.dp)
}

/** Chip nativo (FilterChip de Material 3) con el aspecto Silencio: píldora gris; elegido, blanco con texto negro. */
@Composable
fun ChipNativo(texto: String, seleccionado: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val fondo by animateColorAsState(if (seleccionado) LectorColors.Text else when { LocalEnTarjeta.current -> LectorColors.CardHigh; LocalEnHoja.current -> LectorColors.HojaFila; else -> LectorColors.Card }, spring(stiffness = 700f), label = "pildora")
    val tinta by animateColorAsState(if (seleccionado) LectorColors.Bg else LectorColors.Text, spring(stiffness = 700f), label = "pildoraTinta")
    val fuente = remember { MutableInteractionSource() }
    Box(
        modifier.height(38.dp).respuestaFlexible(fuente, 0.92f).esfera(CircleShape, fondo, sombra = !seleccionado)
            .selectable(selected = seleccionado, interactionSource = fuente, indication = null, role = Role.Tab) { Tacto.tic(); onClick() }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { LText(texto, LectorType.Body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium), color = tinta, maxLines = 1) }
}


/** Acción redonda de vidrio de la ficha (biblioteca, categorías, web, descargar). */
@Composable
fun AccionRedonda(
    icon: androidx.compose.ui.graphics.vector.ImageVector, contentDescription: String, onClick: () -> Unit,
    spinOnClick: Boolean = false, tint: Color? = null, active: Boolean = false,
) {
    BotonCirculo(icon, contentDescription, onClick, Modifier.padding(start = 6.dp), tam = 48.dp, tinte = tint, activo = active)
}

/** Las filas de [ListaFilas] no llevan tarjeta propia. */
val LocalEnLista = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Dentro de una hoja o un panel, que ya son del color de las tarjetas. */
val LocalEnHoja = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Dentro de una tarjeta: las píldoras sueltas van un tono más. */
val LocalEnTarjeta = androidx.compose.runtime.staticCompositionLocalOf { false }

/** El color de una tarjeta, según lo que tenga debajo: la página o una hoja. */
@Composable
fun rellenoTarjeta(): Color = if (LocalEnHoja.current) LectorColors.HojaFila else LectorColors.Card

/** Dónde está la tarjeta, para que cada fila sepa si es la primera. */
class SitioLista { var sitio: androidx.compose.ui.layout.LayoutCoordinates? = null }
val LocalSitioLista = androidx.compose.runtime.staticCompositionLocalOf<SitioLista?> { null }

/** La raya que separa una fila de la de arriba: sale desde el texto y llega al borde de la tarjeta. La primera no lleva. */
@Composable
fun Modifier.rayaDeFila(desde: androidx.compose.ui.unit.Dp): Modifier {
    val lista = LocalSitioLista.current ?: return this
    val primera = remember { androidx.compose.runtime.mutableStateOf(true) }
    val raya = LectorColors.Linea
    return this.onPlaced { c ->
        val l = lista.sitio
        if (l != null && l.isAttached) primera.value = l.localPositionOf(c, Offset.Zero).y < 4f
    }.drawBehind { if (!primera.value) drawRect(raya, Offset(desde.toPx(), 0f), androidx.compose.ui.geometry.Size(size.width - desde.toPx() + 6.dp.toPx(), 1.dp.toPx())) }
}

/** Filas de un mismo asunto, juntas en una sola tarjeta. */
@Composable
fun ListaFilas(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val forma = SuaveShape(26.dp)
    val lista = remember { SitioLista() }
    androidx.compose.runtime.CompositionLocalProvider(LocalEnLista provides true, LocalSitioLista provides lista) {
        Column(modifier.padding(horizontal = MargenLateral, vertical = 3.dp).fillMaxWidth().clip(forma).background(rellenoTarjeta()).contorno(forma).padding(6.dp).onPlaced { lista.sitio = it }, content = content)
    }
}
