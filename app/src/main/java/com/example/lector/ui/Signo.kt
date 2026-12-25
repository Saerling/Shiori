package com.example.lector.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.lector.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * La luz y el signo de Shiori (reglas de diseño de Juan, diciembre 2026).
 *  - La luz: un campo azul con grano. Es el fondo de toda la app (ui/Fondo.kt) y del icono. Es una imagen quieta de 3 KB (res/drawable-nodpi/
 *    luz.webp) estirada, con un grano que se repite encima: no hay sombreador ni animación que gaste en reposo.
 *  - El signo: una cinta de lectura cortada en tres, siempre de una tinta. En reposo está cortada; cuando pasa algo se
 *    cierra, abre los ojos y mira.
 */

object Luz {
    /** Tinta de lo que va sobre la luz de la portada: oscura de día, clara de noche. */
    val Tinta: Color get() = if (TemaActual.oscuro) Color(0xFFF5F7FF) else Color(0xFF0B0B0C)
    /** Lo que se escribe sobre un botón lleno de [Tinta]. */
    val SobreTinta: Color get() = if (TemaActual.oscuro) Color(0xFF141C36) else Color.White
    /** Tinta del signo en el icono, que es siempre de día. */
    val TintaIcono = Color(0xFF0B0B0C)
    /** Color medio de la luz: el de la pantalla de inicio del sistema (res/values y values-night/colores.xml). */
    val Media: Color get() = if (TemaActual.oscuro) Color(0xFF0F1630) else Color(0xFFC9DAFD)
    /** El acento de Shiori: el azul de su luz; sobre fondo claro, el azul profundo de la misma luz. */
    val Acento = Color(0xFF93B8FF)
    val AcentoClaro = Color(0xFF1B2E93)

    /** Teja de grano (se hace una vez): cada punto aclara u oscurece un poco. */
    private val teja: Bitmap by lazy {
        val n = 96
        val azar = java.util.Random(7)
        val px = IntArray(n * n) {
            val v = (azar.nextFloat() - 0.5f) * 0.15f
            android.graphics.Color.argb((kotlin.math.abs(v) * 255).roundToInt(), if (v > 0) 255 else 0, if (v > 0) 255 else 0, if (v > 0) 255 else 0)
        }
        Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    }
    private var pincel: PincelLuz? = null
    private var pincelNoche = false

    /** La luz del tema en uso, decodificada una sola vez para todas las pantallas y cabeceras. */
    internal fun pincel(noche: Boolean, densidad: Float, recursos: android.content.res.Resources): PincelLuz {
        pincel?.let { if (pincelNoche == noche) return it }
        val imagen = ImageBitmap.imageResource(recursos, if (noche) R.drawable.luz_noche else R.drawable.luz)
        val lado = (densidad / 2f).roundToInt().coerceAtLeast(1)
        val grande = if (lado > 1) Bitmap.createScaledBitmap(teja, teja.width * lado, teja.height * lado, false) else teja
        val brocha = ShaderBrush(ImageShader(grande.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
        return PincelLuz(imagen, teja, brocha, if (noche) 0.45f else 1f).also { pincel = it; pincelNoche = noche }
    }
}

/**
 * La luz lista para pintar: la imagen y su grano. Son dos pasadas a toda la pantalla; como es el fondo de toda la app, en cuanto
 * se sabe el tamaño de la pantalla se funden en segundo plano en una sola imagen opaca (a media resolución, unos 2,5 MB) y desde
 * entonces es una pasada.
 */
@Stable
class PincelLuz(private val imagen: ImageBitmap, private val teja: Bitmap, private val brocha: ShaderBrush, private val fuerzaGrano: Float) {
    private class Hecha(val tam: IntSize, val imagen: ImageBitmap)
    private var hecha by mutableStateOf<Hecha?>(null)
    private var pedida = IntSize.Zero

    /** Cubre [tam] sin deformarse; [zoom] ≥ 1 la acerca. */
    fun DrawScope.pintar(tam: Size = size, zoom: Float = 1f, alfa: Float = 1f) {
        val entero = IntSize(tam.width.roundToInt(), tam.height.roundToInt())
        if (zoom == 1f) {
            hecha?.takeIf { it.tam == entero }?.let { drawImage(it.imagen, dstSize = entero, alpha = alfa); return }
            fundir(entero)
        }
        val e = max(tam.width / imagen.width, tam.height / imagen.height) * zoom
        val w = (imagen.width * e).roundToInt(); val h = (imagen.height * e).roundToInt()
        // Recortada a [tam]: al cubrir, la imagen se sale por los lados o por arriba y abajo.
        clipRect(0f, 0f, tam.width, tam.height) {
            drawImage(
                imagen, IntOffset.Zero, IntSize(imagen.width, imagen.height),
                IntOffset(((tam.width - w) / 2f).roundToInt(), ((tam.height - h) / 2f).roundToInt()), IntSize(w, h), alpha = alfa,
            )
        }
        drawRect(brocha, size = tam, alpha = alfa * fuerzaGrano)
    }

    /** Solo para el tamaño mayor (la pantalla): si dos tamaños se turnaran, se rehacería sin parar. */
    private fun fundir(tam: IntSize) {
        if (tam == pedida || tam.width < 2 || tam.height < 2 || tam.width.toLong() * tam.height < pedida.width.toLong() * pedida.height) return
        pedida = tam
        CoroutineScope(Dispatchers.Default).launch {
            val w = tam.width / 2; val h = tam.height / 2
            val b = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return@launch
            val lienzo = android.graphics.Canvas(b)
            val e = max(w.toFloat() / imagen.width, h.toFloat() / imagen.height)
            val iw = imagen.width * e; val ih = imagen.height * e
            lienzo.drawBitmap(
                imagen.asAndroidBitmap(), null, android.graphics.RectF((w - iw) / 2f, (h - ih) / 2f, (w + iw) / 2f, (h + ih) / 2f),
                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
            )
            lienzo.drawPaint(android.graphics.Paint().apply {
                shader = android.graphics.BitmapShader(teja, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
                alpha = (255 * fuerzaGrano).roundToInt()
            })
            b.setHasAlpha(false); b.prepareToDraw()
            withContext(Dispatchers.Main) { if (pedida == tam) hecha = Hecha(tam, b.asImageBitmap()) }
        }
    }
}

@Composable
fun rememberLuz(): PincelLuz = Luz.pincel(TemaActual.oscuro, LocalDensity.current.density, androidx.compose.ui.platform.LocalContext.current.resources)

/** Los trazos del signo, reutilizados entre fotogramas. */
private class TrazosSigno {
    val piezas = Array(3) { Path() }
    val capa = Paint()
}

/**
 * Cómo está el signo. [junto]: 0 cortado en tres (reposo), 1 entero. [ojos]: 0 cerrados, 1 abiertos. [mira]: hacia dónde
 * mira (−1..1 en cada eje). Todo con muelles; en cuanto se asientan no se dibuja nada más.
 */
@Stable
class EstadoSigno {
    val junto = Animatable(0f)
    val ojos = Animatable(0f)
    val miraX = Animatable(0f)
    val miraY = Animatable(0f)
    /** Aplastón al cerrarse o al tocarlo. */
    val apreton = Animatable(0f)
    private val trazos = TrazosSigno()

    /** Se cierra, abre los ojos y mira hacia ([x], [y]). */
    suspend fun despertar(x: Float = 0f, y: Float = 0f): Unit = coroutineScope {
        launch { apreton.animateTo(0f, spring(0.36f, 320f), initialVelocity = 5f) }
        launch { junto.animateTo(1f, spring(0.62f, 190f)) }
        launch { delay(170); ojos.animateTo(1f, spring(0.6f, 260f)) }
        launch { miraX.animateTo(x.coerceIn(-1f, 1f), spring(0.68f, 120f)) }
        launch { miraY.animateTo(y.coerceIn(-1f, 1f), spring(0.68f, 120f)) }
    }

    suspend fun parpadear() {
        ojos.animateTo(0f, tween(80)); ojos.animateTo(1f, tween(110))
    }

    /** Vuelve al reposo: cierra los ojos y se corta otra vez. */
    suspend fun reposar(): Unit = coroutineScope {
        launch { ojos.animateTo(0f, tween(110)) }
        launch { delay(90); junto.animateTo(0f, spring(0.62f, 190f)) }
        launch { miraX.animateTo(0f, tween(200)); miraY.snapTo(0f) }
    }

    /** Pinta el signo con centro en ([cx], [cy]) y media altura [r]. Los ojos y los cortes son huecos: se ve el fondo. */
    fun DrawScope.pintar(cx: Float, cy: Float, r: Float, tinta: Color = Luz.Tinta, j: Float = junto.value, golpe: Float = apreton.value) {
        @Suppress("NAME_SHADOWING") val j = j.coerceIn(0f, 1f)
        val abre = ojos.value.coerceIn(0f, 1.2f)
        val q = golpe * 0.3f
        val z = r * 0.95f
        val zx = z * (1f + q); val zy = z * (1f - q)
        val ancho = 0.62f
        val corte = 0.13f * (1f - j)
        val c1 = 0.24f + 0.06f * j; val c2 = 0.62f + 0.03f * j
        fun Path.pieza(arriba: Float?, abajo: Float) {
            rewind()
            if (arriba == null) { moveTo(cx - ancho * zx, cy - zy); lineTo(cx + ancho * zx, cy - zy) }
            else { moveTo(cx - ancho * zx, cy + arriba * zy); lineTo(cx, cy + (arriba - 0.4f) * zy); lineTo(cx + ancho * zx, cy + arriba * zy) }
            lineTo(cx + ancho * zx, cy + abajo * zy); lineTo(cx, cy + (abajo - 0.4f) * zy); lineTo(cx - ancho * zx, cy + abajo * zy); close()
        }
        val (p0, p1, p2) = trazos.piezas
        p0.pieza(null, c1); p1.pieza(c1 + corte, c2); p2.pieza(c2 + corte, 1f)
        val conOjos = abre > 0.03f
        // Capa aparte solo cuando hay ojos que recortar.
        if (conOjos) drawContext.canvas.saveLayer(Rect(cx - r * 1.4f, cy - r * 1.4f, cx + r * 1.4f, cy + r * 1.4f), trazos.capa)
        val borde = Stroke(0.05f * z, join = StrokeJoin.Round)
        for (p in trazos.piezas) { drawPath(p, tinta); drawPath(p, tinta, style = borde) }
        if (conOjos) {
            val w = 0.15f * z * 0.9f
            val h = max(0.4f * z * 0.9f * abre, w * 0.16f)
            for (s in intArrayOf(-1, 1)) {
                val x = cx + s * 0.24f * z + miraX.value * 0.13f * z
                val y = cy - 0.3f * z + miraY.value * 0.11f * z
                drawRoundRect(Color.Black, Offset(x - w / 2, y - h / 2), Size(w, h), CornerRadius(w / 2), blendMode = BlendMode.Clear)
            }
            drawContext.canvas.restore()
        }
    }
}

/** El icono de Shiori dentro de la app (Ajustes, Acerca de, bloqueo): la luz con el signo cortado, quieto. */
@Composable
fun IconoShiori(tam: Dp, modifier: Modifier = Modifier) {
    val luz = ImageBitmap.imageResource(R.drawable.icono_luz)
    val signo = remember { EstadoSigno() }
    Canvas(modifier.then(Modifier.semantics { contentDescription = "Shiori" }).size(tam).clip(SuaveShape(tam * 0.28f))) {
        drawImage(luz, IntOffset(luz.width / 6, luz.height / 6), IntSize(luz.width * 2 / 3, luz.height * 2 / 3), IntOffset.Zero, IntSize(size.width.roundToInt(), size.height.roundToInt()))
        with(signo) { pintar(center.x, center.y, size.minDimension * 0.29f, Luz.TintaIcono) }
    }
}

/** La barra y el mini lector pasan a tinta mientras tienen debajo la portada de Inicio. */
object SobreLuz {
    /** La portada de Inicio llega hasta la barra de pestañas. */
    var abajo by mutableStateOf(false)
    /** Hay algo encima de Inicio (ficha, lector…). */
    var tapada by mutableStateOf(false)
    val cromo: Boolean get() = abajo && !tapada
    /** Se toca «Inicio» estando en Inicio: de la portada al contenido, o del contenido a la portada. */
    var alternar by mutableIntStateOf(0)
}
