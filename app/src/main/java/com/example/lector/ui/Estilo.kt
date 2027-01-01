package com.example.lector.ui

import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.geometry.toRect

import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.*
import androidx.compose.ui.composed
import androidx.compose.ui.unit.isSpecified
import androidx.compose.runtime.remember

import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.Spring
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/*
 * Kit de diseño inspirado en la app : pulsación con rebote, inclinación 3D, resalte suave de filas,
 * esquinas continuas, esqueletos con ola, avisos que caen desde arriba y números que ruedan.
 * Todo está escrito para Lector (Compose 1.7), sin depender de nada más que de Compose.
 */

/** Curva "enfática": arranca rápido y se asienta despacio. La usan las entradas y los cambios de pantalla. */
val EnfasisEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

// ───────────────────────── Formas ─────────────────────────

/**
 * Rectángulo con esquinas continuas (G2, como ColorOS 17 e iOS): la curva entra en el borde sin el quiebre de un
 * cuarto de círculo. Cada esquina ocupa 1,28 × el radio y se dibuja con dos cúbicas.
 */
@Immutable
data class SuaveShape(val radio: Dp, val exponente: Float = 4f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r0 = with(density) { radio.toPx() }
        val r = minOf(r0, size.minDimension / 2f)
        if (r <= 0f) return Outline.Rectangle(size.toRect())
        // Cápsulas: si el radio llega a la mitad del lado corto, una píldora normal (los extremos ya son semicírculos).
        if (r0 >= size.minDimension / 2f) return Outline.Rounded(androidx.compose.ui.geometry.RoundRect(size.toRect(), androidx.compose.ui.geometry.CornerRadius(r)))
        val e = minOf(r * 1.28f, size.minDimension / 2f)
        val w = size.width; val h = size.height
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(e, 0f); lineTo(w - e, 0f)
            cubicTo(w - e * 0.38f, 0f, w, e * 0.38f, w, e)
            lineTo(w, h - e)
            cubicTo(w, h - e * 0.38f, w - e * 0.38f, h, w - e, h)
            lineTo(e, h)
            cubicTo(e * 0.38f, h, 0f, h - e * 0.38f, 0f, h - e)
            lineTo(0f, e)
            cubicTo(0f, e * 0.38f, e * 0.38f, 0f, e, 0f)
            close()
        }
        return Outline.Generic(p)
    }
}

// ───────────────────────── Pulsación ─────────────────────────

/** Botón o tarjeta tocable: se encoge un poco bajo el dedo (sin ondas). Con [onLongClick], también mantener. */
fun Modifier.pressable(onClick: () -> Unit): Modifier = pressableCon(0.96f, null, onClick)
fun Modifier.pressable(onLongClick: (() -> Unit)?, onClick: () -> Unit): Modifier = pressableCon(0.96f, onLongClick, onClick)
fun Modifier.pressableCon(escalaPulsada: Float, onClick: () -> Unit): Modifier = pressableCon(escalaPulsada, null, onClick)

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressableCon(escalaPulsada: Float, onLongClick: (() -> Unit)?, onClick: () -> Unit): Modifier = composed {
    val fuente = remember { MutableInteractionSource() }
    val base = this.rebote(fuente, escalaPulsada)
    if (onLongClick == null) base.clickable(interactionSource = fuente, indication = null, onClick = onClick)
    else base.combinedClickable(interactionSource = fuente, indication = null, onLongClickLabel = "Más opciones", onLongClick = onLongClick, onClick = onClick)
}

/** Fila tocable: al pulsar se ve un velo suave detrás (sin onda). */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.resaltable(radio: Dp = 0.dp, margenX: Dp = 0.dp, onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val fuente = remember { MutableInteractionSource() }
    val pulsado by fuente.collectIsPressedAsState()
    val velo = LectorColors.Resalte
    val base = this.drawBehind { if (pulsado) drawRect(velo) }
    if (onLongClick == null) base.clickable(interactionSource = fuente, indication = null, onClick = onClick)
    else base.combinedClickable(interactionSource = fuente, indication = null, onLongClick = onLongClick, onClick = onClick)
}

/** Portadas: se encogen un poco al pulsar (no consume el toque). */
fun Modifier.press3D(inclinacionMax: Float = 9f, escalaPulsada: Float = 0.97f): Modifier = this.inclinarAlTocar(if (inclinacionMax <= 0f) 9f else inclinacionMax, escalaPulsada)

// ───────────────────────── Esqueletos de carga ─────────────────────────

private val ColorHueso: Color get() = LectorColors.CardHigh

/** Contenedor de esqueletos: late despacio (quieto con «quitar animaciones»). */
@Composable
fun BonesHost(modifier: Modifier = Modifier, quieto: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    // El latido se lee al dibujar (antes recomponía todo el esqueleto en cada fotograma) y la ola es una para todos los huesos.
    val latido = if (quieto || MovimientoReducido.activo) null else rememberFase(1800)
    val ola = if (quieto) OlaQuieta else if (Fx.bucles) rememberFase(1500) else null
    androidx.compose.runtime.CompositionLocalProvider(LocalOla provides ola) {
        Column(modifier.graphicsLayer {
            // Sin capa aparte: los huesos no se pisan entre sí.
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            alpha = latido?.value?.let { f -> 0.45f + 0.45f * FastOutSlowInEasing.transform(if (f < 0.5f) f * 2f else 2f - f * 2f) } ?: 0.7f
        }, content = content)
    }
}

@Composable
fun Bone(ancho: Dp, alto: Dp, modifier: Modifier = Modifier, forma: Shape = SuaveShape(8.dp)) {
    Box(modifier.size(ancho, alto).clip(forma).brilloEsqueleto(ColorHueso))
}

/** Esqueleto de la lista de capítulos (mismas medidas que las filas reales). */
@Composable
fun BonesCapitulos(filas: Int = 7) {
    BonesHost(Modifier.fillMaxWidth()) {
        repeat(filas) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Bone(39.dp, 39.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    Bone(170.dp, 14.dp, forma = SuaveShape(7.dp))
                    Spacer(Modifier.height(7.dp))
                    Bone(110.dp, 11.dp, forma = SuaveShape(5.dp))
                }
            }
        }
    }
}

/** Esqueleto de una fila horizontal de portadas, con las medidas de las tarjetas que vendrán ([altoTexto] 0 = sin nombre debajo). */
@Composable
fun BonesPortadas(cantidad: Int = 4, ancho: Dp = 96.dp, alto: Dp = 144.dp, altoTexto: Dp = 38.dp) {
    BonesHost(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            repeat(cantidad) {
                Column(Modifier.height(alto + altoTexto)) {
                    Bone(ancho, alto, forma = SuaveShape(12.dp))
                    if (altoTexto > 0.dp) {
                        Spacer(Modifier.height(8.dp))
                        Bone(ancho * 0.8f, 12.dp, forma = SuaveShape(6.dp))
                    }
                }
            }
        }
    }
}

/** Esqueleto de una cuadrícula de portadas (catálogo de una fuente mientras llega la primera página). */
@Composable
fun BonesRejilla(filas: Int = 3, columnas: Int = 3) {
    BonesHost(Modifier.fillMaxWidth()) {
        repeat(filas) {
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                repeat(columnas) {
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth().then(Modifier.aspectRatio(2f / 3f)).clip(SuaveShape(14.dp)).brilloEsqueleto(ColorHueso))
                        Spacer(Modifier.height(8.dp))
                        Bone(80.dp, 12.dp, forma = SuaveShape(6.dp))
                    }
                }
            }
        }
    }
}

// ───────────────────────── Avisos (en lugar de Toast) ─────────────────────────

@Immutable
data class Aviso(val id: Long, val texto: String, val accion: String? = null, val alAccion: (() -> Unit)? = null)

/** Avisos: una píldora abajo (ver [AvisosHost]). Se pueden lanzar desde cualquier hilo; uno nuevo sustituye al anterior. */
object Avisos {
    private val _actual = MutableStateFlow<Aviso?>(null)
    val actual: StateFlow<Aviso?> = _actual.asStateFlow()
    private val contador = AtomicLong(0)

    fun mostrar(texto: String) {
        if (esError(texto)) Tacto.rechazar()
        _actual.value = Aviso(contador.incrementAndGet(), texto)
    }

    /** Aviso con un botón (p. ej. «Buscar en todas»): tocarlo lo ejecuta y cierra el aviso. */
    fun mostrar(texto: String, accion: String, alAccion: () -> Unit) {
        _actual.value = Aviso(contador.incrementAndGet(), texto, accion, alAccion)
    }

    fun ocultar(id: Long) { _actual.update { if (it?.id == id) null else it } }
}

/** Un aviso «de error»: el signo va en rojo y no abre los ojos. */
private fun esError(t: String): Boolean {
    val x = t.lowercase()
    return x.startsWith("no se pudo") || x.startsWith("error") || x.contains("falló") || x.startsWith("no hay")
}

/**
 * Lo que se está haciendo, mientras el signo trabaja: «Quitado de Inicio» empieza como «Quitando». Solo cuando el aviso cuenta
 * algo ya hecho; los demás salen directos.
 */
internal fun haciendo(t: String): String? {
    val palabras = t.trimEnd('.', '…').split(' ')
    val enBajas = t.lowercase()
    if (esError(t) || listOf("ya ", "no ", "sin ").any(enBajas::startsWith) || " ya " in enBajas) return null
    fun gerundio(p: String): String? {
        val raiz = p.trimEnd(',', ':').removeSuffix("s").lowercase()
        if (raiz.length < 6 || raiz in NoSonHechos) return null
        return when {
            raiz == "leído" || raiz == "leída" -> "Marcando"
            raiz.endsWith("ado") || raiz.endsWith("ada") -> raiz.dropLast(3) + "ando"
            raiz.endsWith("ido") || raiz.endsWith("ida") -> raiz.dropLast(3) + "iendo"
            else -> null
        }?.replaceFirstChar { it.titlecase() }
    }
    return gerundio(palabras.first()) ?: palabras.getOrNull(1)?.takeIf { palabras[0].toIntOrNull() != null }?.let(::gerundio)
        ?: palabras.last().takeIf { palabras.size in 2..5 }?.let(::gerundio)
}

private val NoSonHechos = setOf("portada", "entrada", "página", "apellido", "contenido", "estado", "listado", "partida", "demasiado")

/**
 * Avisos de toda la app: una píldora de cristal abajo, con el signo de Shiori. El signo trabaja un momento y, al terminar, se cierra y
 * abre los ojos mientras entra lo que quedó hecho.
 */
@Composable
fun AvisosHost(modifier: Modifier = Modifier) {
    val aviso by Avisos.actual.collectAsState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(aviso?.id) { val a = aviso ?: return@LaunchedEffect; kotlinx.coroutines.delay((if (a.accion != null) 5000L else 2600L) + if (haciendo(a.texto) != null) TrabajoMs else 0L); Avisos.ocultar(a.id) }
    // Encima de lo que haya abajo (la barra con el mini lector, la de selección, los controles del lector) o del teclado.
    val borde = with(density) { maxOf(WindowInsets.navigationBars.getBottom(density), WindowInsets.ime.getBottom(density)).toDp() }
    val suelo by androidx.compose.animation.core.animateDpAsState(maxOf(borde + 20.dp, with(density) { SueloAvisos.alto.toDp() } + 12.dp), tween(260, easing = SuaveEasing), label = "sueloAviso")
    Box(modifier.fillMaxWidth().padding(bottom = suelo), contentAlignment = Alignment.BottomCenter) {
        androidx.compose.animation.AnimatedContent(
            aviso, label = "aviso", contentAlignment = Alignment.BottomCenter, contentKey = { it?.id },
            transitionSpec = {
                val baja = with(density) { 16.dp.roundToPx() }
                ((if (Mov.reducido) androidx.compose.animation.fadeIn(tween(120)) else androidx.compose.animation.slideInVertically(tween(320, easing = ReboteEasing)) { baja } +
                    androidx.compose.animation.scaleIn(tween(320, easing = ReboteEasing), initialScale = 0.9f) + androidx.compose.animation.fadeIn(tween(200))) togetherWith
                    (if (Mov.reducido) androidx.compose.animation.fadeOut(tween(100)) else androidx.compose.animation.slideOutVertically(tween(200, easing = SuaveEasing)) { baja * 10 / 16 } + androidx.compose.animation.fadeOut(tween(200)))
                    ).using(androidx.compose.animation.SizeTransform(clip = false))
            },
        ) { a ->
            if (a == null) { Spacer(Modifier.height(1.dp)); return@AnimatedContent }
            PildoraAviso(a)
        }
    }
}

/** Lo que ocupa abajo cada pieza flotante, desde el borde de la pantalla: los avisos salen encima. */
object SueloAvisos {
    private val altos = androidx.compose.runtime.mutableStateMapOf<String, Int>()
    val alto: Int get() = altos.values.maxOrNull() ?: 0
    fun poner(clave: String, px: Int) { if (altos[clave] != px) altos[clave] = px }
    fun quitar(clave: String) { altos.remove(clave) }
}

/** Marca una pieza flotante de abajo para que los avisos no la tapen. */
@Composable
fun Modifier.subeAvisos(clave: String): Modifier {
    DisposableEffect(clave) { onDispose { SueloAvisos.quitar(clave) } }
    return onGloballyPositioned { c -> SueloAvisos.poner(clave, if (c.size.height == 0) 0 else (c.findRootCoordinates().size.height - c.positionInRoot().y).toInt().coerceAtLeast(0)) }
}

private const val TrabajoMs = 620L

@Composable
private fun PildoraAviso(a: Aviso) {
    val error = remember(a.id) { esError(a.texto) }
    val antes = remember(a.id) { if (Mov.reducido) null else haciendo(a.texto) }
    var hecho by remember(a.id) { androidx.compose.runtime.mutableStateOf(antes == null) }
    val signo = remember(a.id) { EstadoSigno() }
    val vaiven = remember(a.id) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(a.id) {
        if (Mov.reducido) { signo.junto.snapTo(1f); signo.ojos.snapTo(1f); return@LaunchedEffect }
        if (!error) { // trabaja: late de lado a lado
            val fin = if (antes != null) 2 else 1
            repeat(fin) { vaiven.animateTo(1f, tween(155)); vaiven.animateTo(0f, tween(155)) }
        }
        hecho = true
        if (!error) { signo.despertar(); kotlinx.coroutines.delay(900); signo.parpadear() }
    }
    val tinta = if (error) LectorColors.Error else androidx.compose.material3.MaterialTheme.colorScheme.primary
    val forma = RoundedCornerShape(21.dp)
    Row(
        Modifier.padding(horizontal = 20.dp).widthIn(max = 520.dp).heightIn(min = 42.dp).vidrioFlotante(forma, 12.dp)
            .clickable(interactionSource = null, indication = null, onClickLabel = "Cerrar el aviso") { Avisos.ocultar(a.id) }
            .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
            .padding(start = 11.dp, end = if (a.accion != null) 5.dp else 17.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(23.dp).graphicsLayer { val v = vaiven.value; rotationZ = 5f * v; val e = 1f + 0.07f * v; scaleX = e; scaleY = e }) {
            with(signo) { pintar(center.x, center.y, size.minDimension * 0.5f, tinta) }
        }
        Spacer(Modifier.width(9.dp))
        val estilo = LectorType.Body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
        if (antes == null) LText(a.texto, estilo, Modifier.weight(1f, fill = false).padding(vertical = 6.dp), maxLines = 3)
        else androidx.compose.animation.AnimatedContent(
            hecho, Modifier.weight(1f, fill = false).padding(vertical = 6.dp), label = "avisoTexto", contentAlignment = Alignment.CenterStart,
            transitionSpec = {
                ((androidx.compose.animation.slideInVertically(tween(260, easing = ReboteEasing)) { it / 2 } + androidx.compose.animation.fadeIn(tween(200))) togetherWith androidx.compose.animation.fadeOut(tween(60)))
                    .using(androidx.compose.animation.SizeTransform(clip = false) { _, _ -> tween(260, easing = SuaveEasing) })
            },
        ) { ya -> LText(if (ya) a.texto else antes, estilo, maxLines = 3) }
        if (a.accion != null) LText(
            a.accion, estilo, Modifier.clip(CircleShape).clickable(role = androidx.compose.ui.semantics.Role.Button) { a.alAccion?.invoke(); Avisos.ocultar(a.id) }
                .heightIn(min = 42.dp).wrapContentHeight().padding(horizontal = 12.dp),
            color = androidx.compose.material3.MaterialTheme.colorScheme.primary, maxLines = 1,
        )
    }
}

// ───────────────────────── Números que ruedan ─────────────────────────

/** Texto (normalmente un número) que se desliza al cambiar. */
@Composable
fun Odometro(texto: String, estilo: TextStyle, modifier: Modifier = Modifier, color: Color = LectorColors.Text) {
    androidx.compose.animation.AnimatedContent(
        texto, modifier, label = "odometro",
        transitionSpec = {
            (androidx.compose.animation.slideInVertically(tween(260)) { it / 2 } + androidx.compose.animation.fadeIn(tween(200))) togetherWith
                (androidx.compose.animation.slideOutVertically(tween(200)) { -it / 2 } + androidx.compose.animation.fadeOut(tween(150)))
        },
    ) { t -> Text(t, style = estilo.copy(fontWeight = estilo.fontWeight ?: FontWeight.Bold), color = color, maxLines = 1) }
}
