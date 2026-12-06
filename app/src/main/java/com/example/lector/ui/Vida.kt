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
 *  - La isla de descargas, arriba, crece con el progreso y se cierra sola con un ✓.
 *  - La ficha local se cierra arrastrándola hacia abajo (sigue al dedo y conserva la velocidad).
 */

/** Barra de pestañas recogida (solo la pestaña activa) mientras se baja por una lista. */
object BarraCompacta {
    var activa by mutableStateOf(false)

    /** Se engancha a las pestañas: bajar recoge la barra; subir la despliega. */
    val conexion = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            val dy = consumed.y
            if (dy < -6f) { if (!activa) activa = true }
            else if (dy > 6f) { if (activa) activa = false }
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

/**
 * Isla de descargas (como la Dynamic Island de iOS o la Super Island de HyperOS): una píldora negra arriba que nace
 * con la primera descarga, enseña el capítulo y su anillo de progreso, se despliega al tocarla (pausar, ver la cola)
 * y, al terminar todo, se queda un momento con un ✓ y se cierra sola.
 */
@Composable
fun IslaDescargas(modifier: Modifier = Modifier, oculta: Boolean = false, encima: Boolean = false, onVerTodo: () -> Unit) {
    if (!Aspecto.verDescargas) return
    val ctx = LocalContext.current
    val pendientes = Descargas.cola.filter { it.clave !in Descargas.errores }
    val actual: TareaDescarga? = pendientes.firstOrNull { Descargas.progreso.containsKey(it.clave) } ?: pendientes.firstOrNull()
    var abierta by remember { mutableStateOf(false) }
    var listo by remember { mutableStateOf(false) }
    var ultimo by remember { mutableStateOf<TareaDescarga?>(null) }
    if (actual != null) ultimo = actual
    // Pulso al terminar cada capítulo; ✓ y cierre al vaciarse la cola (solo si de verdad se descargó: si se canceló,
    // la isla se va sin más).
    val pulso = remember { Animatable(0f) }
    var antes by remember { mutableIntStateOf(pendientes.size) }
    val visto = remember { arrayOfNulls<TareaDescarga>(1) }
    val anterior = visto[0]
    if (actual != null) visto[0] = actual
    LaunchedEffect(pendientes.size) {
        val ahora = pendientes.size
        if (ahora < antes) {
            val a = anterior
            val bajo = a != null && Descargas.cola.none { it.clave == a.clave } && kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { com.example.lector.Almacen.obtener(ctx).estaDescargado(a.fuenteId, a.mangaUrl, a.capUrl) }.getOrDefault(false)
            }
            if (bajo) {
                if (ahora == 0) { listo = true; abierta = false; Tacto.confirmar() } else Tacto.tic()
                if (!MovimientoReducido.activo) { pulso.snapTo(1f); pulso.animateTo(0f, spring(0.5f, 500f)) }
            }
        }
        if (ahora > 0) listo = false
        antes = ahora
    }
    LaunchedEffect(listo) { if (listo) { delay(1600); listo = false } }
    // Encima del lector no se ve; con una página encima se queda pequeña (no tapa su barra) y no se despliega.
    val visible = (pendientes.isNotEmpty() || listo) && !oculta
    LaunchedEffect(visible, encima) { if (!visible || encima) abierta = false }

    Box(modifier.fillMaxWidth().statusBarsPadding().padding(top = 6.dp), Alignment.TopCenter) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(Muelles.espacial()) { -it * 2 } + fadeIn(tween(160)) +
                scaleIn(spring(0.8f, 380f), initialScale = 0.5f, transformOrigin = TransformOrigin(0.5f, 0f)),
            exit = slideOutVertically(tween(280, easing = CierreEasing)) { -it * 2 } + fadeOut(tween(200)) +
                scaleOut(tween(280), targetScale = 0.5f, transformOrigin = TransformOrigin(0.5f, 0f)),
        ) {
            val prog = actual?.let { Descargas.progreso[it.clave] } ?: if (listo) 1f else 0f
            val anilloEstado = animateFloatAsState(prog, spring(1f, 300f), label = "anilloIsla")
            val anillo by anilloEstado
            val forma = SuaveShape(if (abierta) 28.dp else 22.dp)
            Column(
                Modifier
                    .graphicsLayer { val e = 1f + 0.06f * pulso.value; scaleX = e; scaleY = e }
                    .shadow(14.dp, forma, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(forma)
                    .background(Color.Black)
                    .destelloToque()
                    .pressableCon(0.97f) { if (!listo && !encima) abierta = !abierta }
                    .semantics {
                        role = androidx.compose.ui.semantics.Role.Button
                        stateDescription = if (abierta) "Desplegada" else "Recogida"
                        liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
                    }
                    .animateContentSize(spring(0.8f, 420f))
                    .widthIn(min = 120.dp, max = if (abierta) 360.dp else if (encima) 170.dp else 280.dp)
                    .padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            ) {
                val tarea = actual ?: ultimo
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(listo, transitionSpec = { (fadeIn(tween(200)) + scaleIn(initialScale = 0.5f)).togetherWith(fadeOut(tween(100))) }, label = "iconoIsla") { hecho ->
                        if (hecho) Box(Modifier.size(24.dp).clip(CircleShape).background(Color.White), Alignment.Center) {
                            Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(15.dp))
                        } else AnilloIsla({ anillo }, Descargas.pausado)
                    }
                    Spacer(Modifier.width(9.dp))
                    val texto = when {
                        listo -> "Descargas listas"
                        tarea == null -> "Descargando"
                        else -> tarea.capNombre.trim().ifBlank { "Capítulo" }
                    }
                    LText(texto, LectorType.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), Modifier.weight(1f, fill = false), color = Color.White, maxLines = 1)
                    val mas = (pendientes.size - 1).coerceAtLeast(0)
                    if (!listo && mas > 0 && !abierta) {
                        Spacer(Modifier.width(8.dp))
                        LText("+$mas", LectorType.Label.copy(fontSize = 12.sp), color = Color.White.copy(alpha = 0.6f))
                    }
                }
                if (abierta && !listo && tarea != null) {
                    Spacer(Modifier.height(6.dp))
                    LText(tarea.mangaTitulo, LectorType.Label.copy(fontSize = 12.sp), Modifier.padding(start = 33.dp), color = Color.White.copy(alpha = 0.65f), maxLines = 1)
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.padding(start = 4.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))
                            .drawBehind { drawRect(Color.White, size = Size(size.width * anillo.coerceIn(0f, 1f), size.height)) }.progressSemantics(anillo.coerceIn(0f, 1f)),
                    )
                    Spacer(Modifier.height(8.dp))
                    LText(
                        if (pendientes.size > 1) "${pendientes.size - 1} más en cola" else "Nada más en cola",
                        LectorType.Label.copy(fontSize = 12.sp), Modifier.padding(start = 4.dp), color = Color.White.copy(alpha = 0.55f),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotonIsla(if (Descargas.pausado) "Seguir" else "Pausar", Modifier.weight(1f)) {
                            if (Descargas.pausado) Descargas.reanudar(ctx) else Descargas.pausar(ctx)
                        }
                        BotonIsla("Ver cola", Modifier.weight(1f)) { abierta = false; onVerTodo() }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun BotonIsla(texto: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).pressableCon(0.95f, onClick),
        Alignment.Center,
    ) { LText(texto, LectorType.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1) }
}

@Composable
private fun AnilloIsla(fraccion: () -> Float, pausado: Boolean) {
    Box(
        Modifier.size(24.dp).drawBehind {
            val g = 2.6.dp.toPx()
            val o = Offset(g / 2, g / 2)
            val t = Size(size.width - g, size.height - g)
            drawArc(Color.White.copy(alpha = 0.2f), 0f, 360f, false, o, t, style = Stroke(g))
            drawArc(if (pausado) Color.White.copy(alpha = 0.5f) else Color.White, -90f, 360f * fraccion().coerceIn(0.03f, 1f), false, o, t, style = Stroke(g, cap = StrokeCap.Round))
        },
    )
}
