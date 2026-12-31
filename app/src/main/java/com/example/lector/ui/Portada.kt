package com.example.lector.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
    /** Cuántos capítulos llegaron (con [aviso]). */
    val nuevos: Int = 0,
) {
    val clave: String get() = "$cifra|$frase"
}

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
    return if (nuevos.size == 1) DatoPortada(capituloCorto(nuevos[0].titulo, nuevos[0].capNombre), "nuevo en ${nuevos[0].titulo}", true, nuevos = 1)
    else DatoPortada(
        "${nuevos.size} nuevos",
        when (series.size) { 1 -> "capítulos de ${series[0].titulo}"; 2 -> "${series[0].titulo} y otro título"; else -> "${series[0].titulo} y otros ${series.size - 1}" },
        true, nuevos = nuevos.size,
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
internal fun CifraYFrase(cifra: String, frase: String, figura: Float, baja: Boolean, tinta: Color, alfaFrase: (() -> Float)? = null) {
    val densidad = LocalDensity.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.height(116.dp), contentAlignment = Alignment.BottomCenter) {
            LText(
                cifra, TextStyle(fontFamily = Serif, fontSize = with(densidad) { figura.dp.toSp() }, lineHeight = with(densidad) { (figura * 1.2f).dp.toSp() }, letterSpacing = (-0.02).em),
                color = tinta, maxLines = 1,
            )
        }
        LText(frase, TextStyle(fontFamily = Serif, fontSize = 25.sp, lineHeight = 29.sp, textAlign = TextAlign.Center, lineBreak = LineBreak.Heading), (if (alfaFrase == null) Modifier else Modifier.graphicsLayer { alpha = alfaFrase() }).widthIn(max = if (baja) 520.dp else 300.dp), color = tinta, maxLines = 2)
    }
}

/**
 * Inicio sin nada aún: el signo, una frase y el botón para añadir, sobre el fondo de la app. Quieta no pinta nada; al tocarla, el
 * signo se cierra, te mira y vuelve a lo suyo.
 */
@Composable
fun Portada(dato: DatoPortada, alto: Dp, modifier: Modifier = Modifier, boton: Triple<String, ImageVector, () -> Unit>? = null) {
    val signo = remember { EstadoSigno() }
    val ambito = rememberCoroutineScope()
    val saludo = remember { arrayOfNulls<Job>(1) }
    val altoPx = with(LocalDensity.current) { alto.toPx() }
    val baja = esBaja(alto)
    BoxWithConstraints(
        modifier.fillMaxWidth().height(alto).pointerInput(Unit) {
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
        val tinta = LectorColors.Text
        val figura = tamFigura(alto, maxWidth, dato.cifra.length)
        Canvas(Modifier.fillMaxWidth().height(alto)) { with(signo) { pintar(size.width / 2f, size.height * alturaSigno(baja), radioSigno(anchoPx, altoPx, baja), tinta) } }
        Column(Modifier.fillMaxWidth().offset(y = alturaDato(alto)).padding(horizontal = 28.dp).align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            CifraYFrase(dato.cifra, dato.frase, figura, baja, tinta)
        }
        if (boton != null) BotonLeer(boton.first, boton.third, Modifier.align(Alignment.TopCenter).offset(y = alto * if (baja) 0.565f else 0.75f).entraConHojear(), icono = boton.second)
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
