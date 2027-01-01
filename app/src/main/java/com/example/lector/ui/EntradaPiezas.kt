package com.example.lector.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measured
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/*
 * Las piezas de cada pantalla entran una tras otra, cada vez que se cambia de pestaña o se abre una página. Un solo reloj por
 * pantalla; las listas lo aplican al dibujar, sobre lo que ya está puesto: ningún elemento se recompone ni lleva capa propia al
 * terminar.
 */

/** Curva de lo que llega o se asienta: sale rápido y frena largo. */
val SuaveEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
/** Curva con rebote corto: menús, indicadores y lo que responde al dedo. */
val ReboteEasing = CubicBezierEasing(0.3f, 1.3f, 0.4f, 1f)

/** El reloj de una pantalla que llega: cada pieza se mueve desde ([dx], [dy]) y aparece, [paso] ms después de la anterior. */
@Stable
class Entrada(val dx: Dp, val dy: Dp, private val retraso: Int = 0, private val paso: Int = 32, private val dura: Int = 620) {
    private val fin = retraso + paso * ULTIMA + dura
    private val ms = Animatable(0f)
    /** Ya acabó. Leído al dibujar o al colocar, avisa justo al acabar. */
    val lista: Boolean by derivedStateOf { ms.value >= fin }
    suspend fun correr() { ms.animateTo(fin.toFloat(), tween(fin, easing = LinearEasing)) }
    /** Los botones de la cabecera saltan cuando la página ya va por la mitad. */
    fun boton(): Float = ((ms.value - retraso - 110f) / 460f).coerceIn(0f, 1f).let { if (it <= 0f) 0f else if (it >= 1f) 1f else ReboteEasing.transform(it) }
    fun de(pieza: Int): Float = SuaveEasing.transform(((ms.value - retraso - paso * pieza.coerceIn(0, ULTIMA)) / dura).coerceIn(0f, 1f))

    companion object {
        private const val ULTIMA = 8
        /** Cambio de pestaña: las piezas llegan del lado de la pestaña nueva. */
        fun pestana(derecha: Boolean) = Entrada(if (derecha) 24.dp else (-24).dp, 0.dp)
        /** Página que se abre: suben mientras la página crece desde lo que tocaste. */
        fun pagina() = Entrada(0.dp, 22.dp, retraso = 150, paso = 38)
        /** Lo que cambia dentro de una pantalla (otra sección de «Mostrar»). */
        fun cambio() = Entrada(0.dp, 18.dp, paso = 40, dura = 520)
    }
}

/** El reloj de la pantalla que se está abriendo; null si no entra nada (paneles, diálogos, movimiento reducido). */
val LocalEntrada = staticCompositionLocalOf<Entrada?> { null }

/** Da a [contenido] un reloj nuevo la primera vez que se compone ([crear] = null: sale ya puesto). */
@Composable
fun ConEntrada(clave: Any?, crear: () -> Entrada?, contenido: @Composable () -> Unit) {
    val e = remember(clave) { if (Fx.activas) crear() else null }
    LaunchedEffect(e) { e?.correr() }
    CompositionLocalProvider(LocalEntrada provides e, content = contenido)
}

/** Una pieza suelta (la cabecera, las píldoras): la [n]ª en entrar. */
@Composable
fun Modifier.pieza(n: Int, e: Entrada? = LocalEntrada.current): Modifier {
    if (e == null) return this
    return graphicsLayer {
        if (e.lista) return@graphicsLayer
        val p = e.de(n); alpha = p
        translationX = e.dx.toPx() * (1f - p); translationY = e.dy.toPx() * (1f - p)
    }
}

/** Un botón de la cabecera de una página que se abre. */
@Composable
fun Modifier.botonPieza(): Modifier {
    val e = LocalEntrada.current?.takeIf { it.dx == 0.dp } ?: return this
    return graphicsLayer { if (e.lista) return@graphicsLayer; val p = e.boton(); alpha = p.coerceAtMost(1f); val s = 0.6f + 0.4f * p; scaleX = s; scaleY = s }
}

/** Las capas que usa una lista mientras entra; se sueltan al acabar. */
private class CapasEntrada(private val ctx: GraphicsContext) : RememberObserver {
    private val capas = arrayOfNulls<GraphicsLayer>(MAX + 1)
    operator fun get(i: Int): GraphicsLayer = capas[i] ?: ctx.createGraphicsLayer().also { capas[i] = it; vacio = false }
    private var vacio = true
    fun soltar() { if (vacio) return; vacio = true; for (i in capas.indices) { capas[i]?.let(ctx::releaseGraphicsLayer); capas[i] = null } }
    override fun onRemembered() {}
    override fun onForgotten() = soltar()
    override fun onAbandoned() = soltar()
    companion object { const val MAX = 96 }
}

/** Pinta cada trozo de [trozos] (los elementos que se ven) con su retraso. El contenido se graba una vez y se reparte. */
@Composable
private fun Modifier.entranTrozos(e: Entrada?, desde: Int, trozos: () -> List<Rect>): Modifier {
    if (e == null) return this
    val ctx = LocalGraphicsContext.current
    val capas = remember(ctx) { CapasEntrada(ctx) }
    return drawWithContent {
        if (e.lista) { capas.soltar(); drawContent(); return@drawWithContent }
        pintarTrozos(e, desde, trozos(), capas)
    }
}

private fun ContentDrawScope.pintarTrozos(e: Entrada, desde: Int, trozos: List<Rect>, capas: CapasEntrada) {
    val todo = capas[CapasEntrada.MAX]
    todo.record { this@pintarTrozos.drawContent() }
    val dx = e.dx.toPx(); val dy = e.dy.toPx()
    trozos.forEachIndexed { i, r ->
        val p = e.de(desde + i)
        val arriba = r.top.coerceAtLeast(-dy - 1f); val abajo = r.bottom.coerceAtMost(size.height + dy + 1f)
        if (p <= 0f || abajo <= arriba || i >= CapasEntrada.MAX) return@forEachIndexed
        val c = capas[i]
        val tam = IntSize(r.width.roundToInt().coerceAtLeast(1), (abajo - arriba).roundToInt().coerceAtLeast(1))
        c.record(size = tam) { translate(-r.left, -arriba) { drawLayer(todo) } }
        c.clip = true
        c.alpha = p
        c.topLeft = IntOffset.Zero
        c.translationX = r.left + dx * (1f - p); c.translationY = arriba + dy * (1f - p)
        drawLayer(c)
    }
}

/** Separa por la mitad del hueco, para no cortar sombras; el primero y el último llegan hasta el borde. */
private fun franjas(n: Int, ancho: Float, alto: Float, ini: (Int) -> Int, fin: (Int) -> Int): List<Rect> = List(n) { i ->
    val a = if (i == 0) minOf(0f, ini(0).toFloat()) else (fin(i - 1) + ini(i)) / 2f
    val b = if (i == n - 1) maxOf(alto, fin(i).toFloat()) else (fin(i) + ini(i + 1)) / 2f
    Rect(0f, a, ancho, b)
}

/** [LazyColumn] cuyos elementos entran uno tras otro al llegar a la pantalla. [desde] = piezas que hay encima de la lista. */
@Composable
fun ListaPiezas(
    modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top, horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(), desde: Int = 2, content: LazyListScope.() -> Unit,
) {
    val e = LocalEntrada.current
    LazyColumn(
        modifier.entranTrozos(e, desde) {
            val l = state.layoutInfo; val v = l.visibleItemsInfo; val o = l.viewportStartOffset
            franjas(v.size, l.viewportSize.width.toFloat(), l.viewportSize.height.toFloat(), { v[it].offset - o }, { v[it].offset + v[it].size - o })
        },
        state, contentPadding, verticalArrangement = verticalArrangement, horizontalAlignment = horizontalAlignment, flingBehavior = flingBehavior, content = content,
    )
}

/** Lo mismo para una cuadrícula: entra portada por portada. */
@Composable
fun RejillaPiezas(
    columns: GridCells, modifier: Modifier = Modifier, state: LazyGridState = rememberLazyGridState(), contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top, horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    desde: Int = 2, content: LazyGridScope.() -> Unit,
) {
    val e = LocalEntrada.current
    // La x de cada celda no cuenta el margen de los lados.
    val margen = with(androidx.compose.ui.platform.LocalDensity.current) { contentPadding.calculateLeftPadding(LayoutDirection.Ltr).toPx() }
    LazyVerticalGrid(
        columns,
        modifier.entranTrozos(e, desde) {
            val l = state.layoutInfo; val o = l.viewportStartOffset
            val hx = l.mainAxisItemSpacing / 2f
            l.visibleItemsInfo.map { c ->
                val x = c.offset.x + margen; val y = (c.offset.y - o).toFloat()
                Rect(x - hx.coerceAtMost(x), y - hx, x + c.size.width + hx, y + c.size.height + hx)
            }
        },
        state, contentPadding, verticalArrangement = verticalArrangement, horizontalArrangement = horizontalArrangement, content = content,
    )
}

/** Columna normal (sin pesos) cuyos hijos entran uno tras otro; al acabar se coloca como cualquiera, sin capas. */
@Composable
fun ColumnaPiezas(modifier: Modifier = Modifier, desde: Int = 0, content: @Composable ColumnScope.() -> Unit) {
    val e = LocalEntrada.current
    Layout({ AmbitoColumna.content() }, modifier) { hijos, limites ->
        val sueltos = limites.copy(minWidth = 0, minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)
        val p = hijos.map { it.measure(sueltos) }
        val ancho = limites.constrainWidth(p.maxOfOrNull { it.width } ?: 0)
        layout(ancho, limites.constrainHeight(p.sumOf { it.height })) {
            val lista = e == null || e.lista
            var y = 0; var n = desde
            p.forEachIndexed { i, h ->
                val x = ((hijos[i].parentData as? AlineaH)?.a ?: Alignment.Start).align(h.width, ancho, LayoutDirection.Ltr)
                if (lista || h.height == 0) h.place(x, y)
                else {
                    val k = n++
                    h.placeWithLayer(x, y) {
                        val v = e!!.de(k); alpha = v
                        translationX = e.dx.toPx() * (1f - v); translationY = e.dy.toPx() * (1f - v)
                    }
                }
                y += h.height
            }
        }
    }
}

private class AlineaH(val a: Alignment.Horizontal) : ParentDataModifier { override fun Density.modifyParentData(parentData: Any?): Any = this@AlineaH }

private object AmbitoColumna : ColumnScope {
    override fun Modifier.align(alignment: Alignment.Horizontal): Modifier = then(AlineaH(alignment))
    override fun Modifier.alignBy(alignmentLine: VerticalAlignmentLine): Modifier = this
    override fun Modifier.alignBy(alignmentLineBlock: (Measured) -> Int): Modifier = this
    override fun Modifier.weight(weight: Float, fill: Boolean): Modifier = this
}
