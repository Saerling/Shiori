package com.example.lector.ui

// Capa de animaciones de Silencio, reescrita en Compose a partir de las ideas de:
//  · Magic UI (blur-fade, animated-shiny-text, border-beam, shine)
//  · Motion Primitives (tilt + spotlight, sliding-number)
//  · NumberFlow (dígitos que ruedan)
// Todo se apaga con «Animaciones» (MovimientoApp) y los efectos que se repiten sin parar con «Ahorro de batería».

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min

/** Interruptores de la capa de animación. */
object Fx {
    /** Animaciones encendidas (respeta «Animaciones» y el movimiento reducido del sistema). */
    val activas: Boolean get() = MovimientoApp.activado && !MovimientoReducido.activo
    /** Efectos que se repiten sin parar (haz de luz, brillo, cinta de etiquetas). */
    val bucles: Boolean get() = activas && !Aspecto.ahorroFx
    /** Desenfoque real al aparecer (Android 12+). */
    val desenfoque: Boolean get() = activas && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
}

/** Blur-fade (Magic UI): [p] de 0 a 1; desenfoca, sube y escala un poco mientras entra. */
fun Modifier.entradaDesenfocada(p: () -> Float): Modifier = this.graphicsLayer {
    val v = p()
    alpha = v
    translationY = (1f - v) * 16.dp.toPx()
    val s = 0.96f + 0.04f * v
    scaleX = s; scaleY = s
    if (Fx.desenfoque && v < 0.999f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val r = (1f - v) * 14.dp.toPx()
        renderEffect = if (r > 0.5f) RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL).asComposeRenderEffect() else null
    } else renderEffect = null
}

/**
 * Tilt + spotlight (Motion Primitives): al pulsar, la portada se inclina hacia el dedo y una luz suave
 * aparece donde tocas. No consume el toque.
 */
fun Modifier.inclinarAlTocar(maxGrados: Float = 9f, escala: Float = 0.97f): Modifier = composed {
    if (!Fx.activas) return@composed this
    val inc = remember { Animatable(0f) }
    var punto by remember { mutableStateOf(Offset.Unspecified) }
    var dx by remember { mutableStateOf(0f) }
    var dy by remember { mutableStateOf(0f) }
    LaunchedEffect(punto) {
        inc.animateTo(if (punto.isSpecified) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
    }
    this.pointerInput(Unit) {
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            punto = d.position
            dx = (d.position.x / size.width - 0.5f) * 2f
            dy = (d.position.y / size.height - 0.5f) * 2f
            do {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val c = e.changes.firstOrNull() ?: break
                if (c.pressed) {
                    punto = c.position
                    dx = (c.position.x / size.width - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                    dy = (c.position.y / size.height - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                }
            } while (e.changes.any { it.pressed })
            punto = Offset.Unspecified
        }
    }.graphicsLayer {
        val v = inc.value
        rotationY = dx * maxGrados * v
        rotationX = -dy * maxGrados * v
        val s = 1f - (1f - escala) * v
        scaleX = s; scaleY = s
        cameraDistance = 14f * density
    }.drawWithContent {
        drawContent()
        val v = inc.value
        if (v > 0.01f) {
            val c = Offset((dx / 2f + 0.5f) * size.width, (dy / 2f + 0.5f) * size.height)
            drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.28f * v), Color.Transparent), c, size.maxDimension * 0.6f))
        }
    }
}

/** Animated shiny text (Magic UI): un reflejo de luz recorre el texto. */
@Composable
fun TextoBrillante(texto: String, estilo: TextStyle, base: Color, modifier: Modifier = Modifier) {
    if (!Fx.bucles) { LText(texto, estilo, modifier, color = base, maxLines = 1); return }
    val t = rememberInfiniteTransition(label = "brillo")
    val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(2800, easing = LinearEasing)), label = "x")
    var ancho by remember { mutableStateOf(1f) }
    val pincel = Brush.linearGradient(
        0f to base, 0.4f to base, 0.5f to Color.White, 0.6f to base, 1f to base,
        start = Offset(ancho * (x - 0.5f), 0f), end = Offset(ancho * (x + 0.5f), 0f),
    )
    androidx.compose.material3.Text(
        texto, modifier.onSizeChanged { ancho = it.width.toFloat().coerceAtLeast(1f) }, style = estilo.copy(brush = pincel), maxLines = 1,
    )
}

/** Border beam (Magic UI): un haz de luz da vueltas por el borde. */
fun Modifier.hazDeBorde(forma: Shape, ancho: androidx.compose.ui.unit.Dp = 1.5.dp, color: Color = Color.White): Modifier = composed {
    if (!Fx.bucles) return@composed this
    val t = rememberInfiniteTransition(label = "haz")
    val h by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "h")
    this.drawWithContent {
        drawContent()
        val n = 48
        val cols = List(n + 1) { i ->
            val p = i / n.toFloat()
            var d = h - p; if (d < 0f) d += 1f
            val a = if (d < 0.16f) (1f - d / 0.16f) else 0f
            color.copy(alpha = 0.95f * a * a)
        }
        val o = forma.createOutline(size, layoutDirection, this)
        drawOutline(o, Brush.sweepGradient(cols, center), style = Stroke(ancho.toPx() * 2))
    }
}

/** Shine (Magic UI): un destello cruza el botón cada pocos segundos. Va dentro de la forma ya recortada. */
fun Modifier.destello(color: Color = Color.White): Modifier = composed {
    if (!Fx.bucles) return@composed this
    val t = rememberInfiniteTransition(label = "destello")
    val x by t.animateFloat(-0.5f, 2.6f, infiniteRepeatable(tween(3200, delayMillis = 600), RepeatMode.Restart), label = "x")
    this.clipToBounds().drawWithContent {
        drawContent()
        if (x in -0.4f..1.4f) {
            val w = size.width * 0.35f
            val cx = x * size.width
            drawRect(Brush.linearGradient(listOf(Color.Transparent, color.copy(alpha = color.alpha * 0.55f), Color.Transparent), Offset(cx - w, 0f), Offset(cx + w, size.height)))
        }
    }
}

/**
 * Número que rueda (NumberFlow / sliding-number): cada cifra sube o baja hasta su valor; la primera vez
 * que aparece arranca desde cero.
 */
@Composable
fun NumeroRodante(valor: String, estilo: TextStyle, modifier: Modifier = Modifier, color: Color = LectorColors.Text) {
    if (!Fx.activas) { LText(valor, estilo, modifier, color = color, maxLines = 1); return }
    var mostrado by rememberSaveable { mutableStateOf(valor.map { if (it.isDigit()) '0' else it }.joinToString("")) }
    LaunchedEffect(valor) { mostrado = valor }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        mostrado.forEachIndexed { i, ch ->
            if (!ch.isDigit()) LText(ch.toString(), estilo, color = color, maxLines = 1)
            else AnimatedContent(
                targetState = ch,
                transitionSpec = {
                    val sube = targetState > initialState
                    val esp = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.75f, stiffness = 260f - min(i, 5) * 20f)
                    (slideInVertically(esp) { if (sube) it else -it } + fadeIn(tween(220))) togetherWith
                        (slideOutVertically(esp) { if (sube) -it else it } + fadeOut(tween(180)))
                },
                label = "cifra",
            ) { c -> LText(c.toString(), estilo, color = color, maxLines = 1) }
        }
    }
}

/**
 * Text effect (Motion Primitives): el título entra letra por letra, desenfocado y subiendo. Solo la primera vez
 * que se ve cada título en la sesión.
 */
@Composable
fun TituloLetras(texto: String, estilo: TextStyle, modifier: Modifier = Modifier, color: Color = LectorColors.Text) {
    if (!Fx.activas || texto.length > 28 || texto in TitulosVistos.vistos) { LText(texto, estilo, modifier, color = color, maxLines = 1); return }
    val a = remember(texto) { Animatable(0f) }
    LaunchedEffect(texto) { a.animateTo(1f, tween(380 + texto.length * 40, easing = LinearEasing)); TitulosVistos.vistos += texto }
    Row(modifier) {
        val n = texto.length
        texto.forEachIndexed { i, c ->
            LText(c.toString(), estilo, Modifier.entradaDesenfocada {
                val inicio = i / (n + 6f); val fin = (i + 7f) / (n + 6f)
                ((a.value - inicio) / (fin - inicio)).coerceIn(0f, 1f)
            }, color = color, maxLines = 1)
        }
    }
}

/**
 * Cascada: devuelve una función que da el progreso (0..1) de la pieza i; cada pieza entra 90 ms después de la anterior.
 * Solo la primera vez que se ve [clave] en la sesión.
 */
@Composable
fun rememberCascada(clave: String, piezas: Int = 6): (Int) -> Float {
    val ya = !Fx.activas || clave in TitulosVistos.cascadas
    val a = remember(clave) { Animatable(if (ya) 1f else 0f) }
    LaunchedEffect(clave) { if (!ya) { a.animateTo(1f, tween(500 + piezas * 90, easing = LinearEasing)); TitulosVistos.cascadas += clave } }
    return { i ->
        val total = 500f + piezas * 90f
        val ini = i * 90f / total; val fin = (i * 90f + 500f) / total
        val x = ((a.value - ini) / (fin - ini)).coerceIn(0f, 1f)
        1f - (1f - x) * (1f - x) * (1f - x)
    }
}

object TitulosVistos { val vistos = mutableSetOf<String>(); val cascadas = mutableSetOf<String>() }

/** Pop de la pestaña: al activarse, el icono salta con rebote. */
@Composable
fun rememberSalto(activo: Boolean): Float {
    val a = remember { Animatable(1f) }
    LaunchedEffect(activo) {
        if (activo && Fx.activas) {
            a.snapTo(0.82f)
            a.animateTo(1.12f, spring(dampingRatio = 0.4f, stiffness = 700f))
            a.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 400f))
        }
    }
    return a.value
}

/** Distancia circular (para efectos que dan la vuelta). */
@Suppress("unused")
internal fun distCirc(a: Float, b: Float): Float { val d = abs(a - b) % 1f; return min(d, 1f - d) }
