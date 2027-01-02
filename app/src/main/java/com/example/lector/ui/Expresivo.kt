package com.example.lector.ui

import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Base de diseño nueva: movimiento  + componentes de Material 3 Expressive (formas que cambian al pulsar,
 * grupos de botones conectados, indicador de carga que se transforma, slider grueso con asa).
 * Los muelles son los del «MotionScheme.expressive» de Material: espacial (posición, tamaño, forma) con algo de
 * rebote y efectos (color, opacidad) sin rebote.
 */
object Muelles {
    fun <T> espacialRapido(): SpringSpec<T> = spring(0.86f, 800f)
    fun <T> espacial(): SpringSpec<T> = spring(0.8f, 380f)
    fun <T> espacialLento(): SpringSpec<T> = spring(0.8f, 200f)
    fun <T> efectos(): SpringSpec<T> = spring(1f, 1600f)
    fun <T> efectosLento(): SpringSpec<T> = spring(1f, 800f)
}

enum class EstiloBoton { RELLENO, TONAL, CONTORNO, TEXTO }

/**
 * Botón con el aspecto de los controles  (ui/component/ButtonStyles.kt): píldora redonda del todo; el
 * relleno usa el acento (como la píldora de reproducir) y el tonal el blanco al 15 % de sus botones redondos. Al
 * pulsarlo se encoge con el muelle de esa píldora (amortiguación 0,6, rigidez 700) y vuelve con un rebote suave.
 */
@Composable
fun BotonExpresivo(
    texto: String?,
    icono: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    estilo: EstiloBoton = EstiloBoton.TONAL,
    alto: Dp = 48.dp,
    habilitado: Boolean = true,
) {
    val fuente = remember { MutableInteractionSource() }
    val pulsado by fuente.collectIsPressedAsState()
    val escala by animateFloatAsState(if (pulsado) 0.92f else 1f, spring(dampingRatio = 0.86f, stiffness = 700f), label = "boton")
    val acento = MaterialTheme.colorScheme.primary
    val contenedor = if (LocalEnHoja.current) LectorColors.HojaFila else RellenoPildora
    val (fondo, tinta) = when (estilo) {
        EstiloBoton.RELLENO -> acento to MaterialTheme.colorScheme.onPrimary
        EstiloBoton.TONAL -> contenedor to LectorColors.Text
        EstiloBoton.CONTORNO, EstiloBoton.TEXTO -> Color.Transparent to (if (estilo == EstiloBoton.TEXTO) acento else LectorColors.Text)
    }
    val forma = RoundedCornerShape(50)
    val optico = true
    val estiloTexto = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold).let {
        if (optico) it.copy(lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both)) else it
    }
    Row(
        modifier.heightIn(min = alto)
            .graphicsLayer { alpha = if (habilitado) 1f else 0.38f; scaleX = escala; scaleY = escala }
            .clip(forma).background(fondo)
            .then(if (estilo == EstiloBoton.CONTORNO) Modifier.border(1.dp, LectorColors.Linea, forma) else if (estilo == EstiloBoton.TONAL) Modifier.contorno(forma) else Modifier)
            .clickable(fuente, null, enabled = habilitado) { Tacto.tic(); onClick() }
            .then(
                if (optico && icono != null && texto != null) Modifier.padding(start = 18.dp, end = 22.dp)
                else Modifier.padding(horizontal = if (texto == null) 13.dp else 22.dp)
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icono != null) Icon(icono, null, tint = tinta, modifier = Modifier.size(22.dp))
        if (icono != null && texto != null) Spacer(Modifier.width(8.dp))
        if (texto != null) LText(
            texto, estiloTexto,
            color = tinta, maxLines = 1,
        )
    }
}

/**
 * Control segmentado: una pista redonda con una píldora clara
 * que se desliza con un muelle hasta la opción elegida. La posición se lee al dibujar (no recompone al moverse).
 */
@Composable
fun GrupoBotones(opciones: List<String>, elegida: Int, onElegir: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (opciones.isEmpty()) return
    val pos = remember { Animatable(elegida.toFloat()) }
    androidx.compose.runtime.LaunchedEffect(elegida) {
        if (Mov.reducido) pos.snapTo(elegida.toFloat())
        else pos.animateTo(elegida.toFloat(), tween(520, easing = ReboteEasing))
    }
    val pista = LectorColors.CardHigh
    val pildora = LectorColors.Text
    // Dónde empieza y acaba cada opción (en píxeles): lo anota la medida y lo lee el dibujo de la píldora.
    val bordes = remember(opciones.size) { mutableStateOf(FloatArray(opciones.size + 1)) }
    androidx.compose.ui.layout.Layout(
        {
            opciones.forEachIndexed { i, t ->
                val sel = i == elegida
                val tinta by animateColorAsState(if (sel) LectorColors.Bg else LectorColors.Text, Muelles.efectos(), label = "tinta")
                Box(
                    Modifier.fillMaxHeight().clip(RoundedCornerShape(50))
                        .selectable(sel, remember { MutableInteractionSource() }, null, role = androidx.compose.ui.semantics.Role.RadioButton) { if (!sel) { Tacto.tic(); onElegir(i) } }
                        .padding(horizontal = 4.dp),
                    Alignment.Center,
                ) {
                    LText(t, LectorType.Body.copy(fontSize = 14.5.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = tinta, maxLines = 1)
                }
            }
        },
        modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(50)).background(pista).drawBehind {
            val b = bordes.value
            val p = pos.value.coerceIn(0f, (b.size - 2).toFloat())
            val i = p.toInt().coerceAtMost(b.size - 2); val f = p - i
            val ini = b[i] + (if (i + 1 < b.size - 1) (b[i + 1] - b[i]) * f else 0f)
            val fin = b[i + 1] + (if (i + 2 < b.size) (b[i + 2] - b[i + 1]) * f else 0f)
            drawRoundRect(pildora, Offset(ini, 4.dp.toPx()), androidx.compose.ui.geometry.Size(fin - ini, size.height - 8.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(size.height / 2f))
        }.selectableGroup(),
    ) { ms, c ->
        val m = 4.dp.roundToPx()
        val libre = c.maxWidth - m * 2
        val pide = ms.map { it.maxIntrinsicWidth(c.maxHeight) }
        val suma = pide.sum().coerceAtLeast(1)
        val b = FloatArray(ms.size + 1); var x = m.toFloat()
        val anchos = pide.mapIndexed { i, w ->
            val a = if (suma <= libre) w + (libre - suma).toFloat() / ms.size else libre * w / suma.toFloat()
            b[i] = x; x += a; b[i + 1] = x; a
        }
        if (!b.contentEquals(bordes.value)) bordes.value = b
        val ps = ms.mapIndexed { i, me -> me.measure(androidx.compose.ui.unit.Constraints.fixed(anchos[i].toInt().coerceAtLeast(0), (c.maxHeight - m * 2).coerceAtLeast(0))) }
        layout(c.maxWidth, c.maxHeight) { ps.forEachIndexed { i, p -> p.placeRelative(b[i].toInt(), m) } }
    }
}

/**
 * Indicador de «tirar para recargar»: los puntos en órbita (los del icono de Shiori) crecen y aparecen según tiras y
 * se quedan girando mientras recarga.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun IndicadorTirar(
    estado: androidx.compose.material3.pulltorefresh.PullToRefreshState, recargando: Boolean, modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") tarea: Any? = null,
) {
    val f = if (recargando) 1f else estado.distanceFraction.coerceIn(0f, 1f)
    if (f <= 0f) return
    Box(
        modifier.padding(top = 14.dp).graphicsLayer { alpha = f; scaleX = 0.6f + 0.4f * f; scaleY = 0.6f + 0.4f * f; translationY = (f - 1f) * 40f }
            .size(48.dp).clip(CircleShape).background(LectorColors.Card),
        Alignment.Center,
    ) { IndicadorCarga(Modifier.size(38.dp)) }
}

/**
 * Indicador de carga: los puntos en órbita (thinking orbs de Jakub Antalik, modo «orbits», el mismo dibujo del icono).
 * Solo repinta el lienzo; con «Quitar animaciones» se queda quieto.
 */
@Composable
fun IndicadorCarga(
    modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, @Suppress("UNUSED_PARAMETER") strokeWidth: Dp = 0.dp,
    @Suppress("UNUSED_PARAMETER") estado: Any? = null, quieto: Boolean = false,
    /** ¿Va sobre un fondo oscuro? null = el del tema (en el lector manda el fondo elegido para leer). */
    sobreOscuro: Boolean? = null,
) {
    com.example.lector.ui.orbes.OrbePensante(
        com.example.lector.ui.orbes.EstadoOrbe.WORKING, modifier.size(28.dp),
        // Sobre una capa oscura (color blanco) o con el tema oscuro, la tinta se invierte: los puntos cercanos brillan.
        oscuro = sobreOscuro ?: (color == Color.White || TemaActual.oscuro),
        quieto = quieto || Mov.reducido,
    )
}

/**
 * Deslizador: el LineSlider  (ui/player/menu/LineSlider.kt, pista de 6 dp redonda del todo, toque en 28 dp
 * de alto) con el gesto de iOS: mientras se arrastra la pista engorda a 10 dp con un muelle. [pasos] = 0 para continuo.
 */
@Composable
fun DeslizadorExpresivo(
    valor: Float,
    rango: ClosedFloatingPointRange<Float>,
    onCambio: (Float) -> Unit,
    modifier: Modifier = Modifier,
    pasos: Int = 0,
    alTerminar: (() -> Unit)? = null,
    colorActivo: Color = MaterialTheme.colorScheme.primary,
    colorPista: Color = LectorColors.Carril,
) {
    var ancho by remember { mutableIntStateOf(1) }
    var arrastrando by remember { mutableStateOf(false) }
    // Los gestos viven más que cada recomposición: siempre llaman a la versión actual de los callbacks.
    val cambio by androidx.compose.runtime.rememberUpdatedState(onCambio)
    val fin by androidx.compose.runtime.rememberUpdatedState(alTerminar)
    val grosor by animateDpAsState(if (arrastrando) 8.dp else 4.dp, spring(dampingRatio = 0.86f, stiffness = 600f), label = "pista")
    val span = (rango.endInclusive - rango.start).takeIf { it > 0f } ?: 1f
    // La bola nunca se sale: el recorrido empieza y acaba a su medida.
    val borde = with(androidx.compose.ui.platform.LocalDensity.current) { 12.dp.toPx() }
    fun aValor(x: Float): Float {
        var v = rango.start + ((x - borde) / (ancho - 2 * borde).coerceAtLeast(1f)).coerceIn(0f, 1f) * span
        if (pasos > 0) { val paso = span / (pasos + 1); v = rango.start + ((v - rango.start) / paso).roundToInt() * paso }
        return v.coerceIn(rango)
    }
    val frac = ((valor - rango.start) / span).coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(36.dp).onSizeChanged { ancho = it.width.coerceAtLeast(1) }
            .pointerInput(rango, pasos) { detectTapGestures { cambio(aValor(it.x)); fin?.invoke() } }
            .pointerInput(rango, pasos) {
                detectHorizontalDragGestures(
                    onDragStart = { arrastrando = true; cambio(aValor(it.x)) },
                    onDragEnd = { arrastrando = false; fin?.invoke() },
                    onDragCancel = { arrastrando = false; fin?.invoke() },
                ) { ch, _ -> cambio(aValor(ch.position.x)) }
            },
        Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxWidth().height(36.dp)) {
            val h = grosor.toPx(); val y = (size.height - h) / 2f
            val r = androidx.compose.ui.geometry.CornerRadius(h / 2f)
            drawRoundRect(colorPista, Offset(0f, y), androidx.compose.ui.geometry.Size(size.width, h), r)
            val w = borde + frac * (size.width - 2 * borde)
            drawRoundRect(colorActivo, Offset(0f, y), androidx.compose.ui.geometry.Size(w, h), r)
            // Marcas de los pasos (si los hay y caben), como las de iOS.
            if (pasos in 1..20) {
                for (k in 1..pasos) {
                    val x = borde + (size.width - 2 * borde) * k / (pasos + 1f)
                    drawCircle((if (x <= w) Color.Black else LectorColors.Muted).copy(alpha = 0.35f), 1.5.dp.toPx(), Offset(x, size.height / 2f))
                }
            }
            drawCircle(Color.Black.copy(alpha = 0.16f), 12.5.dp.toPx(), Offset(w, size.height / 2f + 0.5.dp.toPx()))
            drawCircle(Color.White, 12.dp.toPx(), Offset(w, size.height / 2f))
            drawCircle(colorActivo, 9.dp.toPx(), Offset(w, size.height / 2f))
        }
    }
}

/**
 * Título grande que nunca se corta: usa [maximo] si cabe en una línea y, si no, el tamaño más grande que quepa (hasta
 * [minimo]). Se mide una vez por texto y ancho, no en cada fotograma.
 */
@Composable
fun TituloAjustable(
    texto: String,
    modifier: Modifier = Modifier,
    maximo: androidx.compose.ui.unit.TextUnit = 40.sp,
    minimo: androidx.compose.ui.unit.TextUnit = 24.sp,
) {
    val medidor = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val ancho = constraints.maxWidth
        val tam = remember(texto, ancho, maximo, minimo) {
            var t = maximo.value
            while (t > minimo.value) {
                val r = medidor.measure(texto, LectorType.Display.copy(fontSize = t.sp, lineHeight = (t * 1.1f).sp), maxLines = 1, softWrap = false)
                if (r.size.width <= ancho) break
                t -= 1f
            }
            t
        }
        LText(texto, LectorType.Display.copy(fontSize = tam.sp, lineHeight = (tam * 1.1f).sp), maxLines = 1)
    }
}
