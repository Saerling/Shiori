package com.example.lector.ui

// Piezas visuales de Silencio que acompañan a la capa de animaciones (MovimientoFx.kt):
// tarjetas de datos con números que ruedan, barras que crecen, barra de espacio por partes,
// icono con órbitas, esqueletos con brillo, píldora que se desliza entre categorías y vista previa de temas.

import androidx.compose.ui.unit.em
import androidx.compose.material3.Text
import kotlinx.coroutines.launch
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Esqueleto con un brillo que lo recorre (Magic UI, skeleton shimmer). */
fun Modifier.brilloEsqueleto(base: Color): Modifier = composed {
    if (!Fx.bucles) return@composed this.background(base)
    val ola = LocalOla.current ?: rememberFase(1500)
    this.drawBehind {
        val x = -1f + 3f * ola.value
        drawRect(base)
        val w = size.width
        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.07f), Color.Transparent), Offset(w * (x - 0.5f), 0f), Offset(w * (x + 0.5f), size.height)))
    }
}

/** Tarjeta de un dato: etiqueta monoespaciada y el valor grande que rueda (NumberFlow). */
@Composable
fun TarjetaDato(etiqueta: String, valor: String, modifier: Modifier = Modifier, unidad: String? = null) {
    Column(
        modifier.clip(SuaveShape(20.dp)).background(LectorColors.Card).contorno(SuaveShape(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        LText(etiqueta, EstiloDatos, color = LectorColors.Muted, maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom) {
            NumeroRodante(valor, LectorType.Display.copy(fontSize = 24.sp, lineHeight = 29.sp, letterSpacing = (-0.04).em))
            if (unidad != null) LText(" $unidad", LectorType.Body.copy(fontSize = 13.5.sp), color = LectorColors.Muted, maxLines = 1)
        }
    }
}

/** Barras verticales que crecen con rebote, una tras otra; la de [resaltada] va en el color del texto. */
@Composable
fun BarrasCrecientes(valores: List<Float>, etiquetas: List<String>, modifier: Modifier = Modifier, resaltada: Int = valores.lastIndex) {
    val maximo = (valores.maxOrNull() ?: 1f).coerceAtLeast(1f)
    Row(modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        valores.forEachIndexed { i, v ->
            val a = remember { Animatable(if (Fx.activas) 0f else 1f) }
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(120L + i * 70L); a.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 260f)) }
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(
                    Modifier.fillMaxWidth().fillMaxHeight((v / maximo).coerceIn(0.03f, 1f) * 0.85f)
                        .graphicsLayer { scaleY = a.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }
                        .clip(RoundedCornerShape(10.dp)).background(if (i == resaltada) LectorColors.Text else LectorColors.CardHigh),
                )
                Spacer(Modifier.height(6.dp))
                LText(etiquetas.getOrElse(i) { "" }, EstiloDatos.copy(fontSize = 9.sp), color = LectorColors.Muted, maxLines = 1)
            }
        }
    }
}

/** Barra de espacio por partes: cada tramo se llena por turno. */
@Composable
fun BarraSegmentada(partes: List<Pair<Float, Color>>, modifier: Modifier = Modifier, alto: Dp = 12.dp) {
    val total = partes.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(0.0001f)
    val a = remember { Animatable(if (Fx.activas) 0f else 1f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(1200, 200, EnfasisEasing)) }
    Canvas(modifier.fillMaxWidth().height(alto).clip(CircleShape).background(LectorColors.CardHigh)) {
        var x = 0f
        val hueco = 2.dp.toPx()
        partes.forEach { (v, c) ->
            val w = size.width * (v / total)
            val visible = ((a.value * size.width - x) / w.coerceAtLeast(1f)).coerceIn(0f, 1f)
            if (visible > 0f) drawRect(c, Offset(x, 0f), Size((w - hueco).coerceAtLeast(0f) * visible, size.height))
            x += w
        }
    }
}

/** Icono de Shiori con puntos en órbita (Acerca de, Más). */
@Composable
fun IconoOrbitas(modifier: Modifier = Modifier, tam: Dp = 120.dp, anillos: Boolean = true, nucleo: Boolean = true) {
    // Una vuelta con frenada al aparecer y se queda quieto: un icono que gira sin parar gasta CPU sin aportar nada.
    val giro = remember { androidx.compose.animation.core.Animatable(0f) }
    val mover = Fx.activas
    LaunchedEffect(mover) { if (mover) giro.animateTo(1f, tween(2200, easing = EnfasisEasing)) else giro.snapTo(1f) }
    val tinta = LectorColors.Text
    val linea = LectorColors.Linea
    Canvas(modifier.size(tam)) {
        val c = center
        val r1 = size.minDimension / 2f - 6.dp.toPx()
        val r2 = r1 * 0.68f
        if (anillos) {
            drawCircle(linea, r1, c, style = Stroke(1.dp.toPx()))
            drawCircle(linea, r2, c, style = Stroke(1.dp.toPx()))
        }
        if (nucleo) {
            drawCircle(Brush.radialGradient(listOf(tinta.copy(alpha = 0.25f), Color.Transparent), c, r2), r2, c)
            drawCircle(tinta, r1 * 0.22f, c)
        }
        val g1 = 300f + 360f * giro.value
        val g2 = 300f - 540f * giro.value
        fun punto(r: Float, g: Float, rad: Float, col: Color) {
            val a = Math.toRadians(g.toDouble())
            drawCircle(col, rad, Offset(c.x + r * kotlin.math.cos(a).toFloat(), c.y + r * kotlin.math.sin(a).toFloat()))
        }
        punto(r1, g1, 5.dp.toPx(), tinta)
        punto(r2, g2, 4.dp.toPx(), tinta.copy(alpha = 0.6f))
        punto(r1, g1 + 150f, 3.dp.toPx(), tinta.copy(alpha = 0.4f))
    }
}

/**
 * Categorías con una píldora que se desliza (Motion Primitives, animated-background): la píldora clara viaja con
 * rebote hasta la elegida y el texto cambia de color.
 */
private val Cuenta = Regex("  \\d+$")
/** «Leyendo  20»: la cuenta va más tenue y un punto más pequeña. */
private fun conCuenta(t: String, tenue: Color): androidx.compose.ui.text.AnnotatedString {
    val c = Cuenta.find(t) ?: return androidx.compose.ui.text.AnnotatedString(t)
    return androidx.compose.ui.text.buildAnnotatedString {
        append(t)
        addStyle(androidx.compose.ui.text.SpanStyle(fontSize = 13.sp, color = tenue), c.range.first, t.length)
    }
}

@Composable
fun FilaPildoras(opciones: List<String>, elegida: Int, onElegir: (Int) -> Unit, modifier: Modifier = Modifier, margen: Dp = MargenLateral) {
    val pos = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val objetivo = pos[elegida]
    // La píldora elegida: sale ya en su sitio y, al cambiar, se desliza con un rebote corto. Se lee solo al dibujar.
    val x = remember { Animatable(0f) }; val w = remember { Animatable(0f) }
    val ultima = remember { intArrayOf(elegida) }
    LaunchedEffect(objetivo, elegida) {
        val (ox, ow) = objetivo ?: return@LaunchedEffect
        // Si solo cambió de ancho (la cuenta de la categoría al buscar), se ajusta sin animar.
        val misma = ultima[0] == elegida && !x.isRunning && !w.isRunning; ultima[0] = elegida
        if (w.value == 0f || misma || !Fx.activas) { x.snapTo(ox); w.snapTo(ow) }
        else { launch { x.animateTo(ox, tween(520, easing = ReboteEasing)) }; w.animateTo(ow, tween(520, easing = ReboteEasing)) }
    }
    val pildora = LectorColors.Text
    val scroll = rememberScrollState()
    LaunchedEffect(elegida, objetivo) { objetivo?.let { scroll.animateScrollTo((it.first - 80f).toInt().coerceAtLeast(0)) } }
    Row(
        modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = margen)
            .drawBehind { if (w.value > 0f && elegida in opciones.indices) drawRoundRect(pildora, Offset(x.value, 0f), Size(w.value, size.height), CornerRadius(size.height / 2)) },
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        opciones.forEachIndexed { i, o ->
            val sel = i == elegida
            val tinta by animateColorAsState(if (sel) LectorColors.Bg else LectorColors.Text, spring(stiffness = 500f), label = "t")
            val fuente = remember { MutableInteractionSource() }
            Box(
                Modifier.height(38.dp).onGloballyPositioned { pos[i] = it.positionInParent().x to it.size.width.toFloat() }
                    .clip(CircleShape).background(if (sel || objetivo != null) Color.Transparent else LectorColors.Card)
                    .then(if (!sel && objetivo != null) Modifier.background(if (LocalEnHoja.current) LectorColors.HojaFila else LectorColors.Card).contorno(CircleShape) else Modifier)
                    .respuestaFlexible(fuente, 0.92f)
                    .selectable(sel, interactionSource = fuente, indication = null, role = Role.Tab) { Tacto.tic(); onElegir(i) }
                    .padding(horizontal = 15.dp),
                contentAlignment = Alignment.Center,
            ) { Text(conCuenta(o, tinta.tenue(0.62f)), color = tinta, style = LectorType.Body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold), maxLines = 1) }
        }
    }
}

/** Vista previa en miniatura de un tema (Aspecto): barra, dos portadas y la barra de abajo en sus colores. */
@Composable
fun VistaTema(nombre: String, fondo: Color, texto: Color, tarjeta: Color, elegido: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val borde by animateColorAsState(if (elegido) LectorColors.Text else LectorColors.Linea, label = "borde")
    val escala by animateFloatAsState(if (elegido) 1f else 0.95f, spring(dampingRatio = 0.86f, stiffness = 500f), label = "esc")
    Column(modifier.graphicsLayer { scaleX = escala; scaleY = escala }.pressable(onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(150.dp).clip(SuaveShape(20.dp)).background(fondo).border(2.dp, borde, SuaveShape(20.dp)).padding(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth(0.6f).height(10.dp).clip(CircleShape).background(texto.copy(alpha = 0.8f)))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(2) { Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(8.dp)).background(tarjeta)) }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(16.dp).clip(CircleShape).background(tarjeta))
        }
        Spacer(Modifier.height(8.dp))
        LText(nombre, LectorType.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

/** Borde punteado que avanza (zona para soltar archivos). */
fun Modifier.bordeMarchando(color: Color, radio: Dp = 26.dp): Modifier = composed {
    val fase = if (Fx.bucles) rememberInfiniteTransition(label = "marcha")
        .animateFloat(0f, 24f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "f") else null
    this.drawWithContent {
        drawContent()
        val f = fase?.value ?: 0f
        drawRoundRect(
            color, cornerRadius = CornerRadius(radio.toPx()),
            style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 8f), -f)),
        )
    }
}

@Suppress("unused") private val _pv = PaddingValues(0.dp)
@Suppress("unused") private fun _fs(m: Modifier) = m.fillMaxSize().width(1.dp)
