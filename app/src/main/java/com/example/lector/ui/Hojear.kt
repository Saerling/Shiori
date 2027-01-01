package com.example.lector.ui

import android.graphics.Bitmap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Apertura «Hojear» (elegida por Juan): el signo sube como un marcapáginas, pasan debajo las páginas de un manga, el número corre
 * con ellas y se detiene en el capítulo donde quedaste. Detrás de la última hoja está la luz; el signo abre los ojos y la luz se
 * encoge hasta la portada de lo que lees, en Inicio. Es la única vez que se ve: dentro el fondo es casi blanco (o negro).
 * Un toque la termina ya.
 *
 * Todo depende de un solo reloj ([Hojeo.t]), que se lee al dibujar: no se recompone nada por fotograma. Al acabar se suelta todo.
 */

/** Cuándo empieza la luz a encogerse (ms); si llegaron capítulos, un poco después, para poder leerlo. */
private const val SALE = 1080f
private const val SALE_AVISO = 1750f
/** Lo que tarda en encogerse y lo que tarda Inicio en asentarse, desde ese momento. */
private const val ENCOGE = 620f
private const val ASIENTA = 900f
/** Cuándo abre los ojos el signo. */
private const val MIRA = 640f

/** Cuándo empieza y acaba de pasar cada hoja. La primera es la pantalla de inicio del sistema. */
private val DESDE = floatArrayOf(60f, 190f, 285f, 365f)
private val HASTA = floatArrayOf(330f, 420f, 500f, 590f)
/** Lo que tarda el número en cambiar desde que su hoja empieza a pasar. */
private const val CAMBIO = 95f

object Hojeo {
    /** Ms desde que empezó. */
    var t by mutableFloatStateOf(0f); internal set
    /** Cuándo empieza a encogerse la luz: un toque la adelanta. */
    var sale by mutableFloatStateOf(SALE); internal set
    var activo by mutableStateOf(false); internal set
    /** Ya empezó a encogerse: hasta entonces lo de debajo no mira el reloj, y no se rehace nada en cada fotograma. */
    internal var salio by mutableStateOf(false)
    /** Lo que dirá el número (null si Inicio no está a la vista). */
    var debajo by mutableStateOf<DebajoDeHojear?>(null)
    /** Dónde está la portada en la que cae la luz y el radio de sus esquinas (null: la luz se funde donde está). */
    var destino by mutableStateOf<Pair<Rect, Dp>?>(null)
    /** Lo que ocupa el riel de pestañas a la izquierda en pantallas anchas: el signo se centra en lo que queda. */
    var margen by mutableStateOf(0.dp)
    /** Quién lleva el reloj: si la pantalla se rehace a mitad, la apertura vieja no apaga la nueva. */
    internal var turno = 0
    /** La luz cubre la pantalla entera. */
    val tapa: Boolean get() = activo && t < sale
}

class DebajoDeHojear(val dato: DatoPortada, val alto: Dp) {
    override fun equals(other: Any?) = other is DebajoDeHojear && other.dato == dato && other.alto == alto
    override fun hashCode() = dato.hashCode() * 31 + alto.hashCode()
}

private fun tramo(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)

/** Los resortes de Compose escritos en función del tiempo: de 0 a 1, y un empujón que vuelve a 0. */
private fun resorte(ms: Float, freno: Float, rigidez: Float): Float {
    if (ms <= 0f) return 0f
    val t = ms / 1000f; val w = sqrt(rigidez); val d = w * sqrt(1f - freno * freno)
    return 1f - exp(-freno * w * t) * (cos(d * t) + freno * w / d * sin(d * t))
}
private fun empujon(ms: Float, v: Float, freno: Float, rigidez: Float): Float {
    if (ms <= 0f) return 0f
    val t = ms / 1000f; val w = sqrt(rigidez); val d = w * sqrt(1f - freno * freno)
    return v / d * exp(-freno * w * t) * sin(d * t)
}

private val Paso = androidx.compose.animation.core.CubicBezierEasing(0.45f, 0.05f, 0.75f, 0.7f)
private fun avance(hoja: Int, t: Float) = Paso.transform(tramo(t, DESDE[hoja], HASTA[hoja]))
private fun vuelta(t: Float) = DESDE.count { t > it + CAMBIO }

/** El signo a los [t] ms: del centro de la pantalla a su sitio; se cierra al salir y se corta al llegar. */
internal fun DrawScope.signoHojeando(signo: EstadoSigno, t: Float, alto: Float, xIni: Float, xFin: Float, yFin: Float, rFin: Float) {
    val s = resorte(t - 20f, 0.62f, 190f)
    val r0 = RADIO_SISTEMA.dp.toPx()
    val junto = tramo(t, 0f, 90f) - resorte(t - 520f, 0.6f, 300f)
    val apreton = empujon(t, 4f, 0.4f, 320f) + empujon(t - 520f, 4f, 0.36f, 380f)
    // Más lo suyo, por si lo tocas mientras se asienta.
    with(signo) { pintar(xIni + (xFin - xIni) * s, alto / 2f + (yFin - alto / 2f) * s, r0 + (rFin - r0) * s, j = maxOf(junto, this.junto.value), golpe = apreton + this.apreton.value) }
}

/** El número: un salto corto con cada hoja y, en la última, el rebote con que se queda. */
internal fun GraphicsLayerScope.datoHojeando(t: Float, primera: Int = 1) {
    val m = vuelta(t); if (m == 0) { alpha = 0f; return }
    val u = t - DESDE[m - 1] - CAMBIO
    val ultima = m == DESDE.size
    val s = if (ultima) resorte(u, 0.42f, 380f) else resorte(u, 0.7f, 900f)
    alpha = if (m <= primera) tramo(u, 0f, 60f) else 1f
    translationY = (if (ultima) 34f else 20f) * density * (1f - s)
    val e = if (ultima) 0.9f + 0.1f * s else 1f
    scaleX = e; scaleY = e
    transformOrigin = TransformOrigin(0.5f, if (size.height > 0f) 116f * density / size.height else 1f)
}

/** Las piezas de Inicio, la barra y el mini lector suben una tras otra ([orden]) mientras la luz se encoge. En reposo no añade nada. */
@Composable
fun Modifier.entraConHojear(orden: Int = 5): Modifier = if (!Hojeo.activo) this else graphicsLayer {
    if (!Hojeo.salio) { alpha = 0f; return@graphicsLayer }
    val u = Hojeo.t - Hojeo.sale - 70f - orden * 38f
    alpha = tramo(u, 0f, 170f)
    translationY = 28f * density * (1f - resorte(u, 0.82f, 210f))
}

/** Lo que va marcando el número con cada hoja: «Cap. 1», «Cap. 38», «Cap. 79», «Cap. 113». Sin número que correr, solo el final. */
internal fun pasosCifra(cifra: String): List<String?> {
    val m = Regex("\\d+").find(cifra)
    val n = m?.value?.toIntOrNull()
    if (m == null || n == null || n < 4) return listOf(null, null, null, cifra)
    val antes = cifra.substring(0, m.range.first)
    val luego = cifra.substring(m.range.last + 1).let { if (it.startsWith(".")) "" else it }
    val dos = maxOf(2, (n * 0.34f).roundToInt()); val tres = maxOf(dos + 1, (n * 0.7f).roundToInt())
    return listOf(1, dos, tres).map { "$antes$it$luego" } + cifra
}

/** [conHojas] = false es la apertura «Portada»: la luz se enciende, el signo sube y todo acaba igual. */
@Composable
fun AperturaHojear(conHojas: Boolean = true, alTerminar: () -> Unit) {
    val signo = remember { EstadoSigno() }
    val luz = rememberLuz()
    val recorte = remember { Path() }
    var hojas by remember { mutableStateOf<HojasManga?>(null) }
    var lista by remember { mutableStateOf(false) }
    val vista = androidx.compose.ui.platform.LocalView.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val ancho = constraints.maxWidth; val alto = constraints.maxHeight; val anchoDp = maxWidth
        LaunchedEffect(Unit) {
            ArranqueRevelado.valor = 1f // Inicio ya está en su sitio debajo: no «emerge»
            val turno = ++Hojeo.turno
            Hojeo.t = 0f; Hojeo.sale = if (Hojeo.debajo?.dato?.aviso == true) SALE_AVISO else SALE; Hojeo.salio = false; Hojeo.activo = true
            HoraClara.aplicar(vista)
            val gesto = launch {
                snapshotFlow { Hojeo.t >= MIRA }.first { it }
                signo.despertar(0f, 0.7f); delay(560); signo.parpadear()
            }
            try {
                val noche = TemaActual.oscuro
                // En IO y con un tope: al arrancar, las extensiones llenan Default. Si no llegan a tiempo, la hoja lisa se funde y ya.
                if (conHojas) {
                    val pintadas = CoroutineScope(Dispatchers.IO).async { runCatching { HojasManga(ancho, alto, noche) }.getOrNull() }
                    hojas = withTimeoutOrNull(350) { pintadas.await() }
                }
                lista = true
                val escala = (currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f).coerceAtLeast(0.05f)
                val inicio = withFrameNanos { it }
                var antes = inicio
                var fuera = false
                while (Hojeo.t < Hojeo.sale + ASIENTA) {
                    withFrameNanos { ahora ->
                        // Al arrancar se pierden fotogramas: el reloj no salta más de 50 ms, para que las hojas se vean pasar. Con un
                        // tope: si el móvil va muy apurado, a los 1,5 s se sigue al ritmo real y no se retiene la app.
                        val dt = (ahora - antes) / 1_000_000f; antes = ahora
                        Hojeo.t += (if (ahora - inicio < 1_500_000_000L) min(dt, 50f) else dt) / escala
                    }
                    if (!fuera && !Hojeo.tapa) { fuera = true; Hojeo.salio = true; HoraClara.aplicar(vista) }
                }
            } finally {
                gesto.cancel()
                if (turno == Hojeo.turno) { Hojeo.activo = false; Luz.soltar(); HoraClara.aplicar(vista) }
            }
            alTerminar()
        }
        // Antes del primer latido Hojeo aún no está activo: la capa ya tiene que tapar.
        val puesta by remember { derivedStateOf { !lista || Hojeo.t < Hojeo.sale + ENCOGE } }
        if (!puesta) return@BoxWithConstraints
        val saliendo by remember { derivedStateOf { lista && Hojeo.t >= Hojeo.sale } }
        val debajo = Hojeo.debajo
        val margen = Hojeo.margen
        // Mientras cubre, un toque entra ya; cuando se encoge, los toques son de la app.
        Canvas(Modifier.fillMaxSize().then(if (saliendo) Modifier else Modifier.pointerInput(Unit) { detectTapGestures { if (Hojeo.activo) Hojeo.sale = min(Hojeo.sale, Hojeo.t) } })) {
            val t = if (Hojeo.activo) Hojeo.t else 0f
            val u = t - Hojeo.sale
            val k = resorte(u, 0.96f, 120f).coerceIn(0f, 1f)
            val destino = Hojeo.destino.takeIf { !EnInicio.tapada }
            val alfa = if (destino == null) 1f - tramo(u, 0f, 260f) else 1f - tramo(u, ENCOGE - 230f, ENCOGE)
            val hoja = conHojas && t < HASTA.last()
            fun pintar() {
                val h = hojas
                if (!hoja || h == null || avance(DESDE.lastIndex, t) > 0f) with(luz) { pintar(zoom = 1f + 0.16f * (1f - tramo(t, 0f, 900f).let { it * (2f - it) }), alfa = alfa) }
                if (h == null) { val a = 1f - (if (conHojas) tramo(t, 365f, 590f) else tramo(t, 0f, 460f)); if (a > 0f) drawRect(Luz.Media, alpha = a) }
                else if (hoja) for (i in DESDE.indices.reversed()) {
                    val p = avance(i, t)
                    if (p >= 1f || (i > 0 && avance(i - 1, t) <= 0f)) continue
                    with(h) { pinta(i, p) }
                }
            }
            if (destino == null || u <= 0f) pintar()
            else {
                val (d, radio) = destino
                val l = d.left * k; val a = d.top * k; val dr = size.width + (d.right - size.width) * k; val ab = size.height + (d.bottom - size.height) * k
                if (radio <= 0.dp) clipRect(l, a, dr, ab) { pintar() }
                else {
                    recorte.rewind(); recorte.addRoundRect(RoundRect(l, a, dr, ab, CornerRadius(radio.toPx() * k)))
                    clipPath(recorte) { pintar() }
                }
            }
            val queda = 1f - tramo(u, 0f, 190f)
            if (queda > 0f) {
                val m = margen.toPx()
                val (y, r) = sitioSigno(size.width - m, debajo?.alto?.toPx() ?: size.height)
                if (queda < 1f) drawContext.canvas.nativeCanvas.saveLayerAlpha(null, (queda * 255).roundToInt())
                signoHojeando(signo, t, size.height, size.width / 2f, (size.width + m) / 2f, y, r)
                if (queda < 1f) drawContext.canvas.restore()
            }
        }
        if (debajo != null) {
            val pasos = remember(debajo.dato.cifra) { if (conHojas) pasosCifra(debajo.dato.cifra) else listOf(null, null, null, debajo.dato.cifra) }
            val primera = pasos.indexOfFirst { it != null } + 1
            val n by remember { derivedStateOf { vuelta(if (Hojeo.activo) Hojeo.t else 0f) } }
            val cifra = pasos.getOrNull(n - 1)
            if (cifra != null) Column(
                Modifier.fillMaxWidth().padding(start = margen).offset(y = alturaDato(debajo.alto)).padding(horizontal = 28.dp)
                    .graphicsLayer { datoHojeando(Hojeo.t, primera); alpha *= 1f - tramo(Hojeo.t - Hojeo.sale, 0f, 190f) }.clearAndSetSemantics { },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CifraYFrase(cifra, debajo.dato.frase, tamFigura(debajo.alto, anchoDp - margen, debajo.dato.cifra.length), esBaja(debajo.alto), Luz.Tinta) { tramo(Hojeo.t, 560f, 700f) }
            }
        }
    }
}

/**
 * Las hojas: la del sistema (lisa) y tres páginas de manga con sus viñetas, pintadas una vez en pequeño (≈1 MB cada una) y fuera
 * del hilo principal. Cada una pasa como una malla curvada que gira sobre el borde derecho, como en un manga.
 */
private class HojasManga(ancho: Int, alto: Int, private val noche: Boolean) {
    private val papel = if (noche) Color(0xFF1C2754) else Color(0xFFD6E3FF)
    private val hojas: List<Bitmap>
    private val reverso = lisa(papel)

    init {
        val k = min(1f, 800f / maxOf(ancho, alto))
        val w = (ancho * k).toInt().coerceAtLeast(1); val h = (alto * k).toInt().coerceAtLeast(1)
        hojas = listOf(lisa(if (noche) Color(0xFF0F1630) else Color(0xFFC9DAFD))) + VINETAS.mapIndexed { i, v -> pagina(w, h, v, i + 1) }
    }

    private fun lisa(c: Color) = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(c.toArgb()) }

    private fun pagina(w: Int, h: Int, vinetas: List<FloatArray>, i: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.eraseColor(papel.toArgb())
        val c = android.graphics.Canvas(b)
        val u = w / 412f; val azar = java.util.Random(i * 91L)
        fun trama(a: Float) = (if (noche) Color(0xFF93B8FF) else Color(0xFF1B2E93)).copy(alpha = a).toArgb()
        val relleno = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val linea = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 2f * u; color = trama(0.5f) }
        val m = 14f * u; val aw = w - 2 * m; val ah = h - 2 * m
        vinetas.forEachIndexed { n, (x0, y0, x1, y1) ->
            val r = android.graphics.RectF(m + x0 * aw, m + y0 * ah, m + x1 * aw, m + y1 * ah)
            c.save(); c.clipRect(r)
            relleno.color = trama(if (noche) 0.07f + 0.05f * (n % 3) else 0.03f + 0.02f * (n % 3)); c.drawRect(r, relleno)
            relleno.color = trama(if (noche) 0.13f else 0.06f)
            if ((n + i) % 2 == 1) c.drawCircle(r.left + r.width() * (0.3f + azar.nextFloat() * 0.4f), r.top + r.height() * 0.45f, min(r.width(), r.height()) * 0.3f, relleno)
            else {
                // Líneas de velocidad desde el centro de la viñeta.
                val largo = r.width() + r.height(); val rayos = android.graphics.Path()
                repeat(9) { q ->
                    val a = q / 9f * 2f * PI.toFloat() + azar.nextFloat()
                    rayos.moveTo(r.centerX(), r.centerY()); rayos.lineTo(r.centerX() + largo * cos(a), r.centerY() + largo * sin(a))
                    rayos.lineTo(r.centerX() + largo * cos(a + 0.16f), r.centerY() + largo * sin(a + 0.16f)); rayos.close()
                }
                c.drawPath(rayos, relleno)
            }
            c.restore(); c.drawRoundRect(r, 4f * u, 4f * u, linea)
        }
        b.prepareToDraw(); return b
    }

    private val xs = FloatArray(N + 1); private val es = FloatArray(N + 1); private val giros = FloatArray(N)
    private val puntos = FloatArray((N + 1) * 4); private val tonos = IntArray((N + 1) * 2)
    private val pincel = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    private val entera = android.graphics.RectF()

    /** La hoja [k] cuando ya ha pasado [p] (0 quieta, 1 fuera). */
    fun DrawScope.pinta(k: Int, p: Float) {
        val w = size.width; val h = size.height
        val lienzo = drawContext.canvas.nativeCanvas
        if (p <= 0f) { entera.set(0f, 0f, w, h); lienzo.drawBitmap(hojas[k], null, entera, pincel); return }
        // De la costilla (borde derecho) al borde libre, que gira más: así se curva como papel.
        val d = w / N; val lejos = w * 2.67f
        var x = w; var z = 0f; var izquierda = w
        xs[0] = w; es[0] = 1f
        for (i in 0 until N) {
            val a = min(p * 3.2f * (0.5f + 0.75f * i / N), 2.6f); giros[i] = a
            x -= d * cos(a); z += d * sin(a)
            val e = lejos / (lejos - z); es[i + 1] = e; xs[i + 1] = w - (w - x) * e
            izquierda = min(izquierda, xs[i + 1])
        }
        // La sombra que deja sobre la de abajo.
        if (izquierda > 0f) drawRect(
            Brush.horizontalGradient(listOf(SOMBRA.copy(alpha = 0f), SOMBRA), izquierda - w * 0.3f, izquierda),
            Offset.Zero, Size(w, h),
        )
        // Lo que ya ha dado la vuelta enseña el reverso.
        val doblez = giros.indexOfFirst { it > PI.toFloat() / 2f }.let { if (it < 0) N else it }
        malla(lienzo, hojas[k], 0, doblez, h, if (noche) 0.3f else 0.1f)
        if (doblez < N) malla(lienzo, reverso, doblez, N, h, if (noche) 0.12f else 0.05f)
    }

    private fun malla(lienzo: android.graphics.Canvas, b: Bitmap, desde: Int, hasta: Int, h: Float, sombra: Float) {
        for (i in 0..N) {
            val v = i.coerceIn(desde, hasta); val c = N - i // la malla va de izquierda a derecha
            val y = h / 2f * es[v]
            puntos[c * 2] = xs[v]; puntos[c * 2 + 1] = h / 2f - y
            puntos[(N + 1 + c) * 2] = xs[v]; puntos[(N + 1 + c) * 2 + 1] = h / 2f + y
            val s = sombra * sin(min(giros[(v - 1).coerceAtLeast(0)], PI.toFloat() / 2f))
            val tono = androidx.compose.ui.graphics.lerp(Color.White, if (noche) Color(0xFF040614) else Color(0xFF263CA0), s).toArgb()
            tonos[c] = tono; tonos[N + 1 + c] = tono
        }
        lienzo.drawBitmapMesh(b, N, 1, puntos, 0, tonos, 0, pincel)
    }

    private companion object {
        const val N = 32
        val SOMBRA = Color(0x1A060A22)
        val VINETAS = listOf(
            listOf(floatArrayOf(0f, 0f, 1f, .36f), floatArrayOf(0f, .37f, .46f, .7f), floatArrayOf(.48f, .37f, 1f, .7f), floatArrayOf(0f, .71f, 1f, 1f)),
            listOf(floatArrayOf(0f, 0f, .6f, .3f), floatArrayOf(.62f, 0f, 1f, .3f), floatArrayOf(0f, .31f, 1f, .72f), floatArrayOf(0f, .73f, .5f, 1f), floatArrayOf(.52f, .73f, 1f, 1f)),
            listOf(floatArrayOf(0f, 0f, 1f, .5f), floatArrayOf(0f, .51f, .32f, 1f), floatArrayOf(.34f, .51f, 1f, .74f), floatArrayOf(.34f, .75f, 1f, 1f)),
        )
    }
}

/** Dónde cae el signo, en un sitio con [alto] px. */
internal fun Density.sitioSigno(ancho: Float, alto: Float): Pair<Float, Float> {
    val baja = esBaja(alto.toDp())
    return alto * alturaSigno(baja) to radioSigno(ancho, alto, baja)
}
