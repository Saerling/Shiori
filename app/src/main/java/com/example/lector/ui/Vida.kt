package com.example.lector.ui

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.progressSemantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Descargas
import com.example.lector.TareaDescarga
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/*
 * «Vida»: lo que hace que la interfaz responda como un objeto (ideas de iOS 26/27 y HyperOS 3/4).
 *  - La barra se recoge mientras bajas por una lista y vuelve al subir.
 *  - El vidrio se ilumina bajo el dedo y da un destello al soltar.
 *  - Cada portada guarda su color: el hueco sale ya de ese color y la imagen entra enfocándose.
 *  - La ficha local se cierra arrastrándola hacia abajo (sigue al dedo y conserva la velocidad).
 */

/** Barra de pestañas recogida (solo la pestaña activa) mientras se baja por una lista. */
object BarraCompacta {
    var activa by mutableStateOf(false)

    /** Se engancha a las pestañas: bajar recoge la barra; subir (o llegar arriba del todo) la despliega. */
    val conexion = object : NestedScrollConnection {
        // Cuenta lo recorrido, no lo que se movió en un fotograma: a 120 Hz, o deslizando despacio, no llegaba nunca.
        private val umbral = 24f * android.content.res.Resources.getSystem().displayMetrics.density
        private var recorrido = 0f
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            val dy = consumed.y
            if (recorrido * dy < 0f) recorrido = 0f
            recorrido += dy
            if (recorrido < -umbral) { recorrido = 0f; if (!activa) activa = true }
            else if (recorrido > umbral || available.y > 0f) { recorrido = 0f; if (activa) activa = false }
            return Offset.Zero
        }
    }
}

/** Ancho que va de [minimo] (con [f] = 0) a todo el disponible (con [f] = 1). Solo cambia la medida, no recompone. */
fun Modifier.anchoFraccion(minimo: Dp, f: () -> Float): Modifier = this.layout { medible, c ->
    val min = minimo.roundToPx().coerceAtMost(c.maxWidth)
    val w = (min + (c.maxWidth - min) * f().coerceIn(0f, 1f)).roundToInt().coerceIn(min, c.maxWidth)
    val p = medible.measure(c.copy(minWidth = w, maxWidth = w))
    layout(w, p.height) { p.place(0, 0) }
}

/**
 * Luz del vidrio (HyperOS 4 «Soft Light Glass»): mientras aprietas, un brillo suave sigue al dedo; al soltar se
 * abre en un destello que se apaga. No consume el toque. Solo dibuja (no recompone).
 */
fun Modifier.destelloToque(): Modifier = composed {
    if (MovimientoReducido.activo) return@composed this
    val punto = remember { mutableStateOf(Offset.Unspecified) }
    val apretado = remember { mutableStateOf(false) }
    val t = remember { Animatable(1f) }
    val ambito = rememberCoroutineScope()
    val luz = if (TemaActual.oscuro) Color.White else Color.Black
    this.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val c = ev.changes.firstOrNull() ?: continue
                when {
                    c.pressed && !c.previousPressed -> { punto.value = c.position; apretado.value = true; ambito.launch { t.snapTo(0f) } }
                    c.pressed -> punto.value = c.position
                    c.previousPressed -> { apretado.value = false; ambito.launch { t.animateTo(1f, tween(560, easing = EnfasisEasing)) } }
                }
            }
        }
    }.drawWithContent {
        drawContent()
        val p = punto.value
        val v = t.value
        if (!p.isSpecified || (v >= 1f && !apretado.value)) return@drawWithContent
        val r = size.height * (0.7f + 2.2f * v)
        val a = (if (TemaActual.oscuro) 0.2f else 0.1f) * (1f - v)
        if (a <= 0.003f) return@drawWithContent
        drawCircle(Brush.radialGradient(listOf(luz.copy(alpha = a), Color.Transparent), center = p, radius = r), radius = r, center = p)
    }
}

/**
 * Color de cada portada, recordado entre sesiones (un archivo pequeño en la caché). Así el hueco de una portada que
 * aún carga ya tiene su color, como en Fotos de iOS o la galería de HyperOS, en vez de un gris que salta a imagen.
 */
object ColoresPortada {
    private val mapa = ConcurrentHashMap<Int, Int>()
    private var archivo: File? = null
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var guardado: Job? = null
    private const val MAX = 12_000

    fun iniciar(ctx: Context) {
        if (archivo != null) return
        val f = File(ctx.applicationContext.cacheDir, "colores_portadas.bin")
        archivo = f
        ambito.launch {
            runCatching {
                if (f.exists()) DataInputStream(f.inputStream().buffered()).use { e ->
                    val n = e.readInt().coerceIn(0, MAX)
                    repeat(n) { mapa.putIfAbsent(e.readInt(), e.readInt()) }
                }
            }
        }
    }

    /** Color de relleno para el hueco de [url] mientras carga, adaptado al tema (o null si aún no se conoce). */
    fun de(url: String?, oscuro: Boolean): Color? {
        val argb = url?.let { mapa[it.hashCode()] } ?: return null
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(argb, hsv)
        return if (oscuro) Color.hsv(hsv[0], (hsv[1] * 0.75f).coerceAtMost(0.6f), 0.26f)
        else Color.hsv(hsv[0], (hsv[1] * 0.3f).coerceAtMost(0.3f), 0.9f)
    }

    /** Apunta el color medio de una portada recién decodificada (barato: 6×6 píxeles). */
    fun anotar(url: String, img: ImageBitmap) {
        val k = url.hashCode()
        if (mapa.containsKey(k) || mapa.size >= MAX) return
        val argb = runCatching {
            val b = android.graphics.Bitmap.createScaledBitmap(img.asAndroidBitmap(), 6, 6, true)
            var r = 0; var g = 0; var bl = 0
            for (x in 0 until 6) for (y in 0 until 6) {
                val p = b.getPixel(x, y); r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; bl += p and 0xFF
            }
            android.graphics.Color.rgb(r / 36, g / 36, bl / 36)
        }.getOrNull() ?: return
        mapa[k] = argb
        programarGuardado()
    }

    @Synchronized
    private fun programarGuardado() {
        if (guardado?.isActive == true) return
        guardado = ambito.launch {
            delay(4000)
            val f = archivo ?: return@launch
            runCatching {
                val tmp = File(f.parentFile, f.name + ".tmp")
                DataOutputStream(tmp.outputStream().buffered()).use { s ->
                    val copia = mapa.entries.take(MAX)
                    s.writeInt(copia.size)
                    copia.forEach { (k, v) -> s.writeInt(k); s.writeInt(v) }
                }
                tmp.renameTo(f)
            }
        }
    }
}

/**
 * Cerrar arrastrando hacia abajo (como una hoja de iOS): cuando la lista ya está arriba del todo, lo que sobra del
 * gesto arrastra la página, que se encoge y redondea con el dedo. Al soltar decide por distancia o por velocidad;
 * si no cierra, vuelve con un muelle que conserva la velocidad del dedo. Se lee al dibujar: no recompone.
 */
@Composable
fun Modifier.arrastrarParaCerrar(activo: Boolean, alCerrar: () -> Unit): Modifier {
    val d = remember { mutableFloatStateOf(0f) }
    val ambito = rememberCoroutineScope()
    val vuelta = remember { arrayOfNulls<Job>(1) }
    val umbral = with(LocalDensity.current) { 110.dp.toPx() }
    val cerrarActual by rememberUpdatedState(alCerrar)
    val conexion = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Página ya arrastrada y el dedo sube: primero se recoge la página, luego se desplaza la lista.
                if (d.floatValue > 0f && available.y < 0f) {
                    vuelta[0]?.cancel()
                    val nuevo = (d.floatValue + available.y).coerceAtLeast(0f)
                    val usado = nuevo - d.floatValue
                    d.floatValue = nuevo
                    return Offset(0f, usado)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && source == NestedScrollSource.UserInput) {
                    vuelta[0]?.cancel()
                    d.floatValue += available.y * 0.8f
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val x = d.floatValue
                if (x <= 0f) return Velocity.Zero
                val v = available.y
                if (v > 1600f || (x > umbral && v > -800f)) {
                    Tacto.umbral()
                    cerrarActual()
                    // La página sale con su animación de cierre; el arrastre se suelta a la vez, sin salto.
                    vuelta[0] = ambito.launch { animate(d.floatValue, 0f, animationSpec = spring(1f, 260f)) { a, _ -> d.floatValue = a } }
                } else {
                    vuelta[0] = ambito.launch { animate(d.floatValue, 0f, initialVelocity = v, animationSpec = Muelles.espacial()) { a, _ -> d.floatValue = a } }
                }
                return available
            }
        }
    }
    // Al cerrarse, la página deja de estar «activa» pero conserva su arrastre mientras sale (no da un salto).
    val base = if (activo && !Mov.reducido) this.nestedScroll(conexion) else this
    return base.graphicsLayer {
        val x = d.floatValue
        if (x <= 0f) return@graphicsLayer
        val k = (x / 700f).coerceIn(0f, 1f)
        val e = 1f - 0.14f * k
        scaleX = e; scaleY = e
        transformOrigin = TransformOrigin(0.5f, 0f)
        translationY = x * 0.55f
        shape = SuaveShape((x / 3f).coerceAtMost(36.dp.toPx()).toDp())
        clip = true
    }
}
