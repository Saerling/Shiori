package com.example.lector.ui

import androidx.compose.ui.draw.drawBehind

import androidx.compose.animation.core.animateFloatAsState

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest

/*
 * «Silencio»: la identidad propia de Shiori 3.
 * Vidrio solo en lo que flota sobre el contenido (barra, mini lector, controles), monocromo,
 * y el color lo ponen las portadas.
 */

/** Vidrio dentro de las pantallas (barras de arriba): translúcido, con la intensidad elegida. */
@Composable
private fun FondoVidrio(modifier: Modifier = Modifier) =
    Box(modifier.fondoCabecera(if (TemaActual.conLuz) 1f else 0.99f - 0.14f * Aspecto.vidrio))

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
    val luzEstado = rememberSobreLuz()
    val luz: () -> Float = remember(luzEstado) { { luzEstado.value } }
    val plegada: () -> Float = remember(abierta) { { abierta.value } }
    // Cuánto necesita la elegida para su nombre entero (22 del icono + 7 + el texto + 8 a cada lado). La letra crece como mucho un 15 %:
    // más ya no cabe junto a las otras cuatro.
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    val estiloNombre = LectorType.Body.copy(fontSize = if (densidad.fontScale > 1.15f) (13f * 1.15f / densidad.fontScale).sp else 13.sp, fontWeight = FontWeight.SemiBold)
    val medidor = androidx.compose.ui.text.rememberTextMeasurer()
    val anchos = remember(medidor, estiloNombre, densidad) {
        pestanas.map { medidor.measure(nombrePestana(it), estiloNombre, maxLines = 1).size.width + with(densidad) { 45.dp.roundToPx() } }
    }
    val elegida = pestanas.map { t -> animateFloatAsState(if (t == selected) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 500f), label = "pesoPestana") }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val forma = CircleShape
        Box(Modifier.weight(1f).height(62.dp)) {
            Box(Modifier.fillMaxHeight().anchoFraccion(62.dp, plegada).vidrioFlotante(forma, sobreLuz = luz).destelloToque()) {
                // La pestaña elegida se ensancha y enseña su nombre AL LADO del icono, dentro de su cápsula de luz
                // (antes: cinco nombres de 9 sp debajo de los iconos, apretados). El ancho fluye con un muelle.
                androidx.compose.ui.layout.Layout(
                    modifier = Modifier.fillMaxSize().padding(5.dp),
                    content = {
                        pestanas.forEachIndexed { i, t ->
                            PestanaBarra(t, t == selected, i == indice, plegada, compacta, luz, estiloNombre) {
                                if (compacta) { Tacto.tic(); BarraCompacta.activa = false } else onSelect(t)
                            }
                        }
                    },
                ) { medibles, c ->
                    // Recogida: las demás se quedan sin ancho y la elegida ocupa la cápsula.
                    val k = plegada().coerceIn(0f, 1f)
                    val w = c.maxWidth.toFloat()
                    val minimo = w * 2.3f / 6.3f
                    val tope = maxOf(minimo, w - 34.dp.toPx() * (medibles.size - 1))
                    val partes = FloatArray(medibles.size) { i ->
                        val suyo = anchos[i].toFloat().coerceIn(minimo, tope)
                        val e = elegida[i].value.coerceIn(0f, 1f)
                        val otra = (w - minimo) / (medibles.size - 1)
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
        Spacer(Modifier.width(10.dp))
        // La búsqueda (Explorar) va aparte, en su propia esfera, como en Apple Music.
        val activa = selected == LectorTab.Search
        val fuente = remember { MutableInteractionSource() }
        Box(
            Modifier.size(62.dp).respuestaFlexible(fuente, 0.88f).vidrioFlotante(CircleShape, sobreLuz = luz).destelloToque()
                .selectable(selected = activa, interactionSource = fuente, indication = null, role = Role.Tab) { Tacto.tic(); onSelect(LectorTab.Search) },
            contentAlignment = Alignment.Center,
        ) {
            if (activa) Box(Modifier.matchParentSize().padding(5.dp).clip(CircleShape).background(LectorColors.Text.copy(alpha = 0.12f)))
            IconoTinta(Icons.Rounded.Search, "Explorar", 25.dp) { tintaCromo(luz()).copy(alpha = if (activa) 1f else 0.75f) }
        }
    }
}

/** Lo que flota cuando tiene la luz de la portada debajo: 0 = vidrio de siempre, 1 = tinta sobre luz. */
@Composable
private fun rememberSobreLuz(): androidx.compose.runtime.State<Float> =
    animateFloatAsState(if (SobreLuz.cromo) 1f else 0f, tween(220), label = "sobreLuz")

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

private fun tintaCromo(luz: Float): Color = androidx.compose.ui.graphics.lerp(LectorColors.Text, Luz.Tinta, luz)

/** Ancho del riel de tablet. */
val AnchoRiel = 96.dp

/** Riel vertical de tablet: las mismas pestañas en una cápsula de vidrio y la esfera de Explorar debajo. */
@Composable
fun RielSilencio(selected: LectorTab, onSelect: (LectorTab) -> Unit) {
    val pestanas = remember { listOf(LectorTab.Home, LectorTab.Library, LectorTab.Updates, LectorTab.History, LectorTab.More) }
    var pulsada by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    BoxWithConstraints(Modifier.statusBarsPadding().navigationBarsPadding().padding(start = 12.dp, top = 4.dp, bottom = 4.dp)) {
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
    t: LectorTab, activa: Boolean, ancla: Boolean, abierta: () -> Float, compacta: Boolean, sobreLuz: () -> Float,
    estilo: androidx.compose.ui.text.TextStyle, onClick: () -> Unit,
) {
    val luz by animateFloatAsState(if (activa) 1f else 0f, spring(stiffness = 700f), label = "luzPestana")
    val tinta: () -> Color = {
        val l = sobreLuz()
        val apagada = if (TemaActual.conLuz) 0.72f else 0.55f + 0.17f * l
        tintaCromo(l).copy(alpha = apagada + (1f - apagada) * luz.coerceIn(0f, 1f))
    }
    val fuente = remember { MutableInteractionSource() }
    val pulsada by fuente.collectIsPressedAsState()
    val escala by animateFloatAsState(if (pulsada) 0.92f else 1f, spring(dampingRatio = 0.9f, stiffness = 900f), label = "pulsaPestana")
    val nombre = nombrePestana(t)
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { scaleX = escala; scaleY = escala; if (!ancla) alpha = abierta().coerceIn(0f, 1f) }
            .clip(CircleShape)
            .drawBehind { if (luz > 0f) drawRoundRect(androidx.compose.ui.graphics.lerp(if (TemaActual.oscuro) Color.White else Color.Black, Luz.Tinta, sobreLuz()).copy(alpha = 0.11f * luz), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)) }
            .selectable(selected = activa, interactionSource = fuente, indication = null, role = Role.Tab, onClick = { Tacto.tic(); onClick() })
            .then(if (compacta && ancla) Modifier.semantics { stateDescription = "Barra recogida: toca para ver las pestañas" } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconoTinta(if (t == LectorTab.More) Icons.Rounded.Settings else if (activa) t.icon else t.iconoApagado, nombre, 22.dp, tinta)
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
    val tinta by animateColorAsState(
        if (activa) LectorColors.Text else LectorColors.Text.copy(alpha = if (TemaActual.conLuz) 0.72f else 0.55f),
        spring(stiffness = Spring.StiffnessMediumLow), label = "tinta",
    )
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
        Icon(if (t == LectorTab.More) Icons.Rounded.Settings else if (activa) t.icon else t.iconoApagado, null, tint = tinta, modifier = Modifier.size(22.dp).graphicsLayer { scaleX = salto * lupa; scaleY = salto * lupa; translationY = -(lupa - 1f) * 14.dp.toPx() })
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
    val luzEstado = rememberSobreLuz()
    val luz: () -> Float = remember(luzEstado) { { luzEstado.value } }
    Box(modifier.fillMaxWidth().height(60.dp).vidrioFlotante(CircleShape, sobreLuz = luz).clickable(onClickLabel = "Seguir leyendo", onClick = onClick)) {
        Row(Modifier.fillMaxSize().padding(start = 9.dp, end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            portada(Modifier.size(42.dp).clip(SuaveShape(10.dp)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                TextoTinta(titulo, LectorType.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)) { tintaCromo(luz()) }
                TextoTinta(subtitulo, LectorType.Label) { androidx.compose.ui.graphics.lerp(LectorColors.Muted, Luz.Tinta.copy(alpha = 0.92f), luz()) }
            }
            Box(Modifier.size(42.dp).esfera(CircleShape, Color.Transparent).drawBehind { drawRect(tintaCromo(luz())) }.clickable(onClickLabel = "Seguir leyendo", onClick = onClick), contentAlignment = Alignment.Center) {
                IconoTinta(Icons.Rounded.PlayArrow, "Seguir leyendo", 24.dp) { androidx.compose.ui.graphics.lerp(LectorColors.Bg, Luz.SobreTinta, luz()) }
            }
        }
        if (progreso != null) ProgresoMini(progreso, luz, Modifier.align(Alignment.BottomCenter).padding(horizontal = 30.dp))
    }
}

/** Aparte: solo esto se recompone al cruzar la portada. */
@Composable
private fun ProgresoMini(progreso: Float, luz: () -> Float, modifier: Modifier) = BarraLuminosa(
    progreso, modifier, alto = 2.dp,
    color = androidx.compose.ui.graphics.lerp(androidx.compose.material3.MaterialTheme.colorScheme.primary, Luz.Tinta, luz()),
    pista = androidx.compose.ui.graphics.lerp(LectorColors.PillFill, Luz.Tinta.copy(alpha = 0.16f), luz()),
)

// ───────────── Piezas de página (Silencio) ─────────────

/** Botón redondo de vidrio (atrás, menús) que flota sobre el contenido. */
@Composable
fun BotonVidrio(icono: androidx.compose.ui.graphics.vector.ImageVector, descripcion: String, modifier: Modifier = Modifier, tam: androidx.compose.ui.unit.Dp = 40.dp, onClick: () -> Unit) =
    BotonCirculo(icono, descripcion, onClick, modifier, tam = tam)

/**
 * Página con título grande (34 sp) que, al desplazar, pasa a una barra de vidrio arriba con el título pequeño
 * centrado, como en iOS.
 */
@Composable
fun PaginaSilencio(
    titulo: String, onBack: (() -> Unit)?, acciones: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = androidx.compose.foundation.rememberScrollState()
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    val umbral = with(densidad) { 40.dp.toPx() }
    // La barra aparece justo cuando el título grande llega al botón atrás; el título se apaga a la vez (sin solaparse).
    val alfa: () -> Float = { (scroll.value / umbral).coerceIn(0f, 1f) } // se lee al dibujar
    // No se queda a medio plegar: al parar en ese tramo se asienta en el extremo más cercano (abierto si no hay recorrido).
    androidx.compose.runtime.LaunchedEffect(scroll, umbral) {
        androidx.compose.runtime.snapshotFlow { scroll.isScrollInProgress }.collectLatest { moviendo ->
            val y = scroll.value
            if (moviendo || y <= 0 || y >= umbral) return@collectLatest
            val destino = if (scroll.maxValue < umbral || y < umbral / 2) 0 else kotlin.math.ceil(umbral).toInt()
            // Si lo tomas con el dedo a mitad, manda el dedo.
            try { scroll.animateScrollTo(destino, Muelles.efectosLento()) }
            catch (e: kotlinx.coroutines.CancellationException) { currentCoroutineContext().ensureActive() }
        }
    }
    Box(Modifier.fillMaxSize().fondoPantalla()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding().padding(bottom = 120.dp).anchoLectura()) {
            Spacer(Modifier.height(60.dp))
            LText(titulo, LectorType.Display, modifier = Modifier.padding(horizontal = MargenLateral).graphicsLayer { alpha = 1f - alfa(); translationY = scroll.value * 0.25f }, maxLines = 2)
            Spacer(Modifier.height(10.dp))
            content()
        }
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = alfa() }) {
            Box(Modifier.matchParentSize()) { FondoVidrio(Modifier.matchParentSize()); Regla(Modifier.align(Alignment.BottomCenter)) }
            Box(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp), contentAlignment = Alignment.Center) {
                LText(titulo, LectorType.Body.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, modifier = Modifier.padding(horizontal = 70.dp))
            }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) BotonVidrio(Icons.Rounded.ArrowBack, "Atrás", onClick = onBack)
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
    interruptor: Boolean? = null,
) {
    val forma = SuaveShape(20.dp)
    val fuente = remember { MutableInteractionSource() }
    Box(Modifier.padding(horizontal = 12.dp, vertical = 3.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clip(forma).background(LectorColors.Card).bordeSuave(forma).respuestaFlexible(fuente, 0.97f)
                .then(
                    if (interruptor != null && onClick != null) Modifier.toggleable(value = interruptor, interactionSource = fuente, indication = null, role = Role.Switch) { onClick() }
                    else if (onClick != null) Modifier.clickable(fuente, null, onClick = onClick) else Modifier
                )
                .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(Modifier.size(32.dp).esfera(CircleShape, LectorColors.CardHigh, sombra = false), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = LectorColors.Text, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(13.dp))
            }
            Column(Modifier.weight(1f)) {
                LText(titulo, LectorType.Body.copy(fontSize = 16.sp))
                if (!detalle.isNullOrBlank()) LText(detalle, LectorType.Label.copy(fontSize = 13.sp, fontWeight = FontWeight.Normal), color = LectorColors.Muted, maxLines = 3)
            }
            if (final != null) { Spacer(Modifier.width(12.dp)); final() }
            else if (onClick != null) { Spacer(Modifier.width(8.dp)); LText("›", LectorType.Body.copy(fontSize = 20.sp), color = LectorColors.Muted) }
        }
    }
}

/** Interruptor nativo de Material 3 (TalkBack, tamaño de letra y gestos del sistema) con los colores de Silencio. */
@Composable
fun InterruptorSilencio(activado: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    androidx.compose.material3.Switch(
        checked = activado, onCheckedChange = onChange, modifier = modifier,
        colors = androidx.compose.material3.SwitchDefaults.colors(
            checkedThumbColor = LectorColors.Bg, checkedTrackColor = LectorColors.Text, checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = LectorColors.Muted, uncheckedTrackColor = LectorColors.CardHigh, uncheckedBorderColor = Color.Transparent,
        ),
    )
}

/** Tarjeta grande de «Seguir leyendo» (como las de Inicio en Apple Music): portada a sangre y franja de vidrio abajo. */
@Composable
fun TarjetaSeguir(
    comic: com.example.lector.Comic, almacen: com.example.lector.Almacen, etiqueta: String,
    onOpen: () -> Unit, onRead: () -> Unit, onLong: () -> Unit,
) {
    val forma = SuaveShape(24.dp)
    Box(
        Modifier.width(260.dp).height(360.dp).shadow(12.dp, forma, clip = false).inclinarAlTocar(6f, 0.98f).clip(forma)
            .hazDeBorde(forma).origenTransicion().combinedClickableSilencio(onOpen, onLong),
    ) {
        ComicCover(comic, almacen, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
        Row(
            Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().clip(SuaveShape(18.dp))
                .background(Color.Black.copy(alpha = 0.35f)).padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                LText(comic.titulo, LectorType.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1)
                LText(etiqueta + " · " + comic.textoPagina(), LectorType.Label, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth(comic.progresoLectura().coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White).clickable(onClickLabel = "Leer", onClick = onRead), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, "Leer", tint = Color.Black, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableSilencio(onClick: () -> Unit, onLong: () -> Unit) =
    this.then(Modifier.combinedClickable(onClick = onClick, onLongClick = onLong))

/** Título de sección con «›», como en Apple Music. */
@Composable
fun TituloSilencio(texto: String, cuenta: String? = null, onClick: (() -> Unit)? = null, brillo: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (brillo) TextoBrillante(texto, LectorType.Display.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), LectorColors.Text.copy(alpha = 0.62f))
        else LText(texto, LectorType.Display.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        if (onClick != null) LText(" ›", LectorType.Display.copy(fontSize = 22.sp), color = LectorColors.Muted)
        Spacer(Modifier.weight(1f))
        if (cuenta != null) LText(cuenta, LectorType.Label.copy(fontSize = 14.sp), color = LectorColors.Muted)
    }
}

@Composable
fun TituloSilencioSec(title: String, label: String? = null, expanded: Boolean = false, onClick: (() -> Unit)? = null) =
    TituloSilencio(title, label, onClick)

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
    val fondo by animateColorAsState(if (seleccionado) LectorColors.Text else LectorColors.Card, spring(stiffness = 700f), label = "pildora")
    val tinta by animateColorAsState(if (seleccionado) LectorColors.Bg else LectorColors.Text, spring(stiffness = 700f), label = "pildoraTinta")
    val fuente = remember { MutableInteractionSource() }
    Box(
        modifier.height(36.dp).respuestaFlexible(fuente, 0.92f).esfera(CircleShape, fondo, sombra = seleccionado)
            .selectable(selected = seleccionado, interactionSource = fuente, indication = null, role = Role.Tab) { Tacto.tic(); onClick() }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { LText(texto, LectorType.Body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = tinta, maxLines = 1) }
}


// ───────────── Ficha (Silencio): como la página de un álbum ─────────────

/** Cabecera de la ficha: título y autores centrados, datos, «Leer» en blanco y las acciones en círculos de vidrio. */
@Composable
fun CabeceraFicha(
    title: String,
    creators: List<String>,
    stats: String,
    playLabel: String,
    playEnabled: Boolean,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    onDescriptionLongClick: () -> Unit = {},
    onCoverClick: () -> Unit = {},
    onTitleClick: () -> Unit = {},
    onTitleLongClick: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val alto = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.55f).dp
    Box(modifier.fillMaxWidth().heightIn(min = alto * 0.975f), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null, onClick = onCoverClick))
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.combinedClickableSilencio(onTitleClick, onTitleLongClick)) {
                LText(title, LectorType.Display.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center), maxLines = 2)
            }
            if (creators.isNotEmpty()) LText(creators.joinToString(", "), LectorType.Body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center), color = LectorColors.Text.copy(alpha = 0.78f), maxLines = 1)
            if (stats.isNotEmpty()) LText(stats, LectorType.Label.copy(fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center), color = LectorColors.Text.copy(alpha = 0.6f), maxLines = 1)
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth().height(50.dp).clip(CircleShape).background(if (playEnabled) LectorColors.Text else LectorColors.Text.copy(alpha = 0.3f))
                    .clickable(enabled = playEnabled, onClickLabel = playLabel) { Tacto.tic(); onPlayClick() },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = LectorColors.Bg, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    LText(playLabel, LectorType.Body.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = LectorColors.Bg, maxLines = 1)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) { actions() }
            if (!description.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().clickable(onClick = onDescriptionLongClick)) {
                    LText(description, LectorType.Body.copy(fontSize = 14.sp, lineHeight = 20.sp), color = LectorColors.Text.copy(alpha = 0.75f), maxLines = 3)
                }
            }
        }
    }
}

/** Acción redonda de vidrio de la ficha (biblioteca, categorías, web, descargar). */
@Composable
fun AccionRedonda(
    icon: androidx.compose.ui.graphics.vector.ImageVector, contentDescription: String, onClick: () -> Unit,
    spinOnClick: Boolean = false, tint: Color? = null, active: Boolean = false,
) {
    BotonCirculo(icon, contentDescription, onClick, Modifier.padding(start = 6.dp), tam = 48.dp, tinte = tint, activo = active)
}
