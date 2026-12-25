package com.example.lector.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.EntradaHistorial
import com.example.lector.ModoContenido
import com.example.lector.R
import com.example.lector.ext.ExtManager
import com.example.lector.ext.ReconocerCapitulo
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Instrument Serif: solo en la portada (© The Instrument Serif Project Authors, SIL Open Font License 1.1). */
private val Serif = FontFamily(Font(R.font.instrument_serif, FontWeight.Normal))

/** Lo que dice la portada: un dato grande y su frase. [aviso]: pasó algo (el signo se cierra y abre los ojos). */
data class DatoPortada(
    val cifra: String, val frase: String, val aviso: Boolean = false,
    /** Lo que se abre al tocarlo. */
    val linea: EntradaHistorial? = null, val comic: Comic? = null,
) {
    val clave: String get() = "$cifra|$frase"
}

/** El último aviso que el signo ya contó: no lo repite cada vez que la portada vuelve a verse. */
private var contado: String? = null

private fun capituloCorto(titulo: String, nombre: String): String {
    val n = ReconocerCapitulo.numero(titulo, nombre)
    if (n >= 0f) return "Cap. " + (if (n % 1f == 0f) n.toInt().toString() else n.toString().trimEnd('0').trimEnd('.'))
    return nombre.trim().trimEnd(':').trim().takeIf { it.isNotEmpty() && it.length <= 10 } ?: "Sigue"
}

/** Lo que toca enseñar en reposo: dónde quedaste. */
fun datoEnReposo(comics: List<Comic>, almacen: Almacen): DatoPortada {
    val local = comics.firstOrNull { it.id == almacen.ultimoAbierto }
    val linea = almacen.historialLinea.firstOrNull()?.takeIf { e ->
        val c = almacen.comicEnLinea(e.fuenteId, e.urlManga)
        // Sin añadir a la biblioteca no se sabe si es +18: con el modo SFW no sale en grande.
        if (c == null) ModoContenido.modo != ModoContenido.Modo.SFW else comics.any { it.id == c.id }
    }
    return when {
        linea != null && (local == null || linea.leido >= local.leido) -> DatoPortada(capituloCorto(linea.titulo, linea.capNombre), "sigue en ${linea.titulo}", linea = linea)
        local != null && !local.enLinea && local.leido > 0 -> DatoPortada("Pág. ${local.ultimaPagina + 1}", "sigue en ${local.titulo}", comic = local)
        comics.isEmpty() -> DatoPortada("Hola", "añade un cómic o busca uno en Explorar")
        else -> DatoPortada("${comics.size}", if (comics.size == 1) "título en tu biblioteca" else "títulos en tu biblioteca")
    }
}

/** Capítulos que llegaron desde la última vez que viste la portada y no has leído (null si no hay). */
fun datoNovedad(comics: List<Comic>, almacen: Almacen, ext: ExtManager?, desde: Long): DatoPortada? {
    if (desde <= 0L) return null
    val mios = HashSet<String>(comics.size * 2).also { s -> comics.forEach { if (it.enLinea) s.add("${it.fuenteId}|${it.urlManga}") } }
    val nuevos = almacen.actualizaciones.filter {
        it.detectado > desde && "${it.fuenteId}|${it.urlManga}" in mios && ext?.esLeido(it.fuenteId, it.urlManga, it.capUrl) != true
    }
    if (nuevos.isEmpty()) return null
    val series = nuevos.distinctBy { it.fuenteId to it.urlManga }
    return if (nuevos.size == 1) DatoPortada(capituloCorto(nuevos[0].titulo, nuevos[0].capNombre), "nuevo en ${nuevos[0].titulo}", true)
    else DatoPortada(
        "${nuevos.size} nuevos",
        when (series.size) { 1 -> "capítulos de ${series[0].titulo}"; 2 -> "${series[0].titulo} y otro título"; else -> "${series[0].titulo} y otros ${series.size - 1}" },
        true,
    )
}

/** Medidas compartidas por la portada y la apertura: el signo cae en el mismo píxel en las dos. */
internal fun radioSigno(ancho: Float, alto: Float, bajo: Boolean) = minOf(ancho * 0.24f, alto * if (bajo) 0.11f else 0.13f)
/** Pantallas bajas (móvil tumbado): todo sube para dejar sitio a la barra. */
internal fun esBaja(alto: Dp) = alto < 520.dp
internal fun alturaSigno(bajo: Boolean) = if (bajo) 0.2f else 0.32f

/** Dónde empieza el dato, y el tamaño de su figura: no crece con el tamaño de letra del sistema, porque ya es enorme. */
internal fun alturaDato(alto: Dp) = alto * (if (esBaja(alto)) 0.47f else 0.59f) - 116.dp
internal fun tamFigura(alto: Dp, ancho: Dp, letras: Int) = minOf(96f, alto.value * 0.13f) * minOf(1f, 8f / letras.coerceAtLeast(1)) * minOf(1f, ancho.value / 360f)

/** La figura y su frase, iguales en la portada y en la apertura. */
@Composable
internal fun CifraYFrase(cifra: String, frase: String, figura: Float, baja: Boolean, alfaFrase: (() -> Float)? = null) {
    val densidad = LocalDensity.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.height(116.dp), contentAlignment = Alignment.BottomCenter) {
            LText(
                cifra, TextStyle(fontFamily = Serif, fontSize = with(densidad) { figura.dp.toSp() }, lineHeight = with(densidad) { (figura * 1.2f).dp.toSp() }, letterSpacing = (-0.02).em),
                color = Luz.Tinta, maxLines = 1,
            )
        }
        LText(frase, TextStyle(fontFamily = Serif, fontSize = 25.sp, lineHeight = 29.sp, textAlign = TextAlign.Center, lineBreak = LineBreak.Heading), (if (alfaFrase == null) Modifier else Modifier.graphicsLayer { alpha = alfaFrase() }).widthIn(max = if (baja) 520.dp else 300.dp), color = Luz.Tinta, maxLines = 2)
    }
}

/** Cuánto sigue la portada por debajo de la pantalla para fundirse con lo que viene. */
private val COLA = 150.dp
private val FUNDIDO = 150.dp

/**
 * La portada: luz con grano, el signo y un dato con su frase; justo debajo empieza Inicio. [desplazado] es lo que se ha
 * bajado, en px, y se lee al dibujar: la luz se queda quieta mientras el contenido sube por encima. Quieta no pinta nada.
 */
@Composable
fun Portada(
    dato: DatoPortada, alto: Dp, desplazado: () -> Float, onDato: (() -> Unit)?, onBajar: (() -> Unit)?,
    modifier: Modifier = Modifier, boton: Triple<String, ImageVector, () -> Unit>? = null,
) {
    val luz = rememberLuz()
    val signo = remember { EstadoSigno() }
    val ambito = rememberCoroutineScope()
    val saludo = remember { arrayOfNulls<Job>(1) }
    val fondo = LectorColors.Bg
    // Con la luz de fondo en toda la app, la portada no pinta la suya: se ve la de la raíz.
    val conLuz = TemaActual.conLuz
    val densidad = LocalDensity.current
    val altoPx = with(densidad) { alto.toPx() }
    val conCola = onBajar != null
    val baja = esBaja(alto)

    // La apertura «Hojear» necesita saber en qué número se detiene.
    SideEffect { Hojeo.debajo = DebajoDeHojear(dato, alto) }
    DisposableEffect(Unit) { onDispose { Hojeo.debajo = null } }

    // Pasó algo: con la apertura ya fuera, el signo se cierra, abre los ojos, parpadea dos veces y vuelve al reposo.
    LaunchedEffect(dato.clave, ArranqueRevelado.lista, SobreLuz.tapada) {
        if (!dato.aviso) { signo.ojos.snapTo(0f); signo.junto.snapTo(0f) }
        if (!dato.aviso || !ArranqueRevelado.lista || SobreLuz.tapada) return@LaunchedEffect
        if (MovimientoReducido.activo) { signo.junto.snapTo(1f); signo.ojos.snapTo(1f); return@LaunchedEffect }
        if (contado == dato.clave) { signo.ojos.snapTo(0f); signo.junto.snapTo(0f); return@LaunchedEffect }
        delay(260); Tacto.tic()
        contado = dato.clave
        signo.despertar(0f, 0.8f)
        delay(900); signo.parpadear(); delay(1300); signo.parpadear(); delay(500)
        signo.reposar()
    }

    BoxWithConstraints(
        modifier.fillMaxWidth().height(if (conCola) alto + COLA else alto).clipToBounds()
            .drawBehind {
                val y = desplazado()
                drawContext.canvas.save(); drawContext.canvas.translate(0f, y)
                if (!conLuz) with(luz) { pintar(Size(size.width, altoPx)) }
                drawContext.canvas.restore()
                if (conCola && !conLuz) {
                    val f = FUNDIDO.toPx()
                    drawRect(
                        Brush.verticalGradient(listOf(fondo.copy(alpha = 0f), fondo), size.height - f, size.height),
                        Offset(0f, size.height - f), Size(size.width, f),
                    )
                }
            }
            // Tocar la luz: el signo se cierra, te mira y vuelve a lo suyo.
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    if (MovimientoReducido.activo) return@detectTapGestures
                    Tacto.tic()
                    saludo[0]?.cancel()
                    saludo[0] = ambito.launch {
                        signo.despertar((p.x / size.width - 0.5f) * 2f, ((p.y / altoPx) - alturaSigno(baja)) * 2.4f)
                        delay(700); signo.parpadear(); delay(500); signo.reposar()
                    }
                }
            },
    ) {
        val anchoPx = constraints.maxWidth.toFloat()
        val alejar = Modifier.graphicsLayer {
            val y = desplazado()
            translationY = y * 0.4f
            alpha = (1f - y / (altoPx * 0.45f)).coerceIn(0f, 1f)
        }
        Canvas(Modifier.fillMaxWidth().height(alto).then(alejar)) {
            val y = size.height * alturaSigno(baja); val r = radioSigno(anchoPx, altoPx, baja)
            // Mientras pasan las hojas lo pinta la apertura; después, él mismo acaba de asentarse.
            if (!Hojeo.activo) with(signo) { pintar(size.width / 2f, y, r) }
            else if (!Hojeo.tapa) signoHojeando(signo, Hojeo.t, size.height, (size.width - Hojeo.margen.toPx()) / 2f, size.width / 2f, y, r)
        }
        val figura = tamFigura(alto, maxWidth, dato.cifra.length)
        val fuente = remember { MutableInteractionSource() }
        Column(
            Modifier.fillMaxWidth().then(alejar).offset(y = alturaDato(alto)).padding(horizontal = 28.dp).align(Alignment.TopCenter)
                .then(if (Hojeo.activo) Modifier.graphicsLayer { if (Hojeo.tapa) alpha = 0f else datoHojeando(Hojeo.t) } else Modifier)
                .then(if (onDato != null) Modifier.respuestaFlexible(fuente, 0.96f).clickable(fuente, null, role = Role.Button) { Tacto.tic(); onDato() } else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                dato, label = "dato", contentKey = { it.clave },
                transitionSpec = {
                    (fadeIn(tween(220, 80)) + slideInVertically(spring(0.7f, 260f)) { it / 3 }) togetherWith (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 4 })
                },
            ) { d ->
                CifraYFrase(d.cifra, d.frase, figura, baja)
            }
        }
        if (boton != null) {
            val f = remember { MutableInteractionSource() }
            Row(
                Modifier.align(Alignment.TopCenter).offset(y = alto * if (baja) 0.565f else 0.75f).entraConHojear().height(48.dp).respuestaFlexible(f, 0.95f).clip(CircleShape).background(Luz.Tinta)
                    .clickable(f, null, role = Role.Button) { Tacto.tic(); boton.third() }.padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            ) {
                Icon(boton.second, null, tint = Luz.SobreTinta, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                LText(boton.first, EstiloPildora, color = Luz.SobreTinta, maxLines = 1)
            }
        }
        val pie = with(densidad) { WindowInsets.navigationBars.getBottom(this).toDp() }
        // «Hay más abajo»: una flecha quieta, encima del mini lector.
        if (onBajar != null && alto >= 700.dp) Box(
            Modifier.align(Alignment.TopCenter).offset(y = alto - 192.dp - pie).then(alejar).entraConHojear().size(48.dp).clip(CircleShape)
                .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { Tacto.tic(); onBajar() },
            contentAlignment = Alignment.Center,
        ) { Icon(Iconos.Abajo, "Seguir hacia abajo", tint = Luz.Tinta.copy(alpha = 0.8f), modifier = Modifier.size(26.dp)) }
    }
}

/**
 * Apertura «Portada» (la de fábrica en la 0.85 y la 0.86; sigue en Aspecto). El primer fotograma es la pantalla de inicio del sistema: el signo,
 * del mismo tamaño y en el mismo sitio, sobre el color de la luz. Se enciende la luz, el signo sube con rebote a su sitio
 * en la portada y todo se funde con Inicio, que tiene debajo la misma luz y el mismo signo: no hay corte.
 */
@Composable
fun AperturaLuz(alTerminar: () -> Unit) {
    val luz = rememberLuz()
    val signo = remember { EstadoSigno() }
    val encender = remember { Animatable(0f) }
    val subir = remember { Animatable(0f) }
    val irse = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        ArranqueRevelado.valor = 1f // Inicio ya está en su sitio debajo: no «emerge»
        coroutineScope {
            launch { encender.animateTo(1f, tween(460, easing = CubicBezierEasing(0.3f, 0f, 0.2f, 1f))) }
            launch { signo.apreton.animateTo(0f, spring(0.4f, 320f), initialVelocity = 4f) }
            launch { subir.animateTo(1f, spring(0.68f, 210f, 0.002f)) }
            delay(430)
            irse.animateTo(1f, tween(220))
        }
        alTerminar()
    }
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - irse.value }.pointerInput(Unit) { detectTapGestures { } }) {
        drawRect(Luz.Media)
        val e = encender.value
        with(luz) { pintar(size, zoom = 1f + 0.22f * (1f - e), alfa = e) }
        val s = subir.value
        val r0 = RADIO_SISTEMA.dp.toPx()
        val baja = esBaja(size.height.toDp())
        val r = r0 + (radioSigno(size.width, size.height, baja) - r0) * s
        val y = size.height * (0.5f + (alturaSigno(baja) - 0.5f) * s)
        with(signo) { pintar(size.width / 2f, y, r) }
    }
}

/** Media altura del signo en la pantalla de inicio del sistema: 20,4/0,95 en la rejilla de 108, a 288 dp. */
const val RADIO_SISTEMA = 20.4f / 0.95f * 288f / 108f

/** Para las aperturas que empiezan en negro: el color de la pantalla de inicio del sistema se funde en vez de cortar. */
@Composable
fun FundidoDesdeLuz() {
    val a = remember { Animatable(1f) }
    val signo = remember { EstadoSigno() }
    LaunchedEffect(Unit) { a.animateTo(0f, tween(200)) }
    if (a.value > 0f) Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = a.value }) {
        drawRect(Luz.Media)
        with(signo) { pintar(center.x, center.y, RADIO_SISTEMA.dp.toPx()) }
    }
}
