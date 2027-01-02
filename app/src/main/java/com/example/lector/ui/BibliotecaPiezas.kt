package com.example.lector.ui

// Celdas de la biblioteca de Silencio: libros en un estante (portada con sombra suave, borde finísimo, insignias
// discretas arriba) y, debajo, título y progreso en monoespaciada. La lista es la misma idea en una fila.

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Actualizador
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.Vista
import com.example.lector.ext.bandera

/**
 * Cabecera que cambia a la de la selección con un fundido y del mismo alto: la lista de abajo no salta bajo el dedo.
 * [cantidad] = seleccionados (0 = la cabecera normal).
 */
@Composable
fun CabeceraCambiante(cantidad: Int, activa: Boolean = cantidad > 0, seleccion: @Composable (Int) -> Unit, normal: @Composable () -> Unit) {
    var alto by remember { mutableIntStateOf(0) }
    val ultima = remember { intArrayOf(1) } // mientras se va, sigue diciendo cuántos había
    if (activa) ultima[0] = cantidad
    val ms = if (Mov.reducido) 0 else 160
    AnimatedContent(
        activa, Modifier.pieza(0), transitionSpec = { (fadeIn(tween(ms)) togetherWith fadeOut(tween(ms))) using null },
        contentAlignment = Alignment.CenterStart, label = "cabecera",
    ) { sel ->
        if (sel) Box(Modifier.fillMaxWidth().heightIn(min = with(LocalDensity.current) { alto.toDp() }), Alignment.CenterStart) { seleccion(if (activa) cantidad else ultima[0]) }
        else Box(Modifier.fillMaxWidth().onSizeChanged { alto = it.height }) { normal() }
    }
}

/** «Revisando 3 de 120…». Aparte, para que cada manga revisado solo repinte esta línea y no la pantalla. */
@Composable
fun TextoRevision(estilo: androidx.compose.ui.text.TextStyle, color: Color) {
    val total = Actualizador.total
    LText(if (total > 0) "Revisando ${Actualizador.hechas} de $total…" else "Preparando la revisión…", estilo, color = color, maxLines = 1)
}

/** El círculo de «tirar para actualizar»: se ve un momento, como acuse de recibo; el avance va en la cabecera. */
@Composable
fun rememberTirado(): MutableState<Boolean> {
    val tirado = remember { mutableStateOf(false) }
    LaunchedEffect(tirado.value) { if (tirado.value) { kotlinx.coroutines.delay(900); tirado.value = false } }
    return tirado
}

@Composable
private fun Insignias(c: Comic, almacen: Almacen, descargas: Int, modifier: Modifier) {
    val acento = MaterialTheme.colorScheme.primary
    val sobre = textoSobreSil(acento)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!c.enLinea && almacen.insigniaLocal) Insignia("Local", Color(0xE6262626), Color.White)
        if (c.enLinea && almacen.insigniaDescargas && descargas > 0) Insignia("↓$descargas", Color(0xD9000000), Color.White)
        if (c.enLinea && almacen.insigniaSinLeer && c.sinLeer > 0) Insignia("${c.sinLeer}", acento, sobre)
        if (almacen.insigniaProgreso && !c.enLinea) {
            val p = (c.progresoLectura() * 100).toInt()
            if (c.terminado()) Insignia("✓", acento, sobre) else if (p in 1..99) Insignia("$p%", Color(0xD9000000), Color.White)
        }
    }
}

@Composable
private fun Insignia(texto: String, fondo: Color, tinta: Color) {
    Box(Modifier.defaultMinSize(25.dp, 23.dp).background(fondo, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp), Alignment.Center) {
        Text(texto, color = tinta, style = EstiloDatos.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

@Composable
private fun BotonSeguir(onClick: () -> Unit, modifier: Modifier = Modifier, tam: androidx.compose.ui.unit.Dp = 34.dp) {
    Box(modifier.size(tam).clip(CircleShape).background(Color.White).pressable(onClick), Alignment.Center) {
        Icon(Icons.Rounded.PlayArrow, "Seguir leyendo", tint = Color.Black, modifier = Modifier.size(tam * 0.5f))
    }
}

/** El progreso en la celda, donde la frase entera no cabe: «120 / 1300». */
private fun Comic.progresoCorto(): String = when {
    !enLinea -> "Pág. ${ultimaPagina + 1} / $paginas"
    paginas > 0 -> "$ultimaPagina / $paginas"
    else -> etiquetaProgreso()
}

/** Celda de la rejilla: según la vista, título debajo (cómoda), encima con degradado (compacta) o solo portada. */
@Composable
fun CeldaBiblioteca(
    c: Comic, almacen: Almacen, vista: Vista, seleccionado: Boolean, descargas: Int, lang: String?,
    onClick: () -> Unit, onLargo: () -> Unit, onContinuar: () -> Unit,
) {
    val comoda = vista == Vista.CUADRICULA_COMODA
    val compacta = vista == Vista.CUADRICULA_COMPACTA
    val escala by animateFloatAsState(if (seleccionado) 0.92f else 1f, label = "selCelda")
    val acento = MaterialTheme.colorScheme.primary
    val origen = remember { AnclaOrigen() }
    Column(Modifier.graphicsLayer { scaleX = escala; scaleY = escala }.tocaOrigen(origen).pressable({ origen.tocar(); onLargo() }, onClick)) {
        // La portada es el origen de la ficha: la página crece desde ella y vuelve a ella al cerrarse.
        Box(Modifier.fillMaxWidth().aspectRatio(0.68f).anclaOrigen(origen).sombraPortada()) {
            ComicCover(c, almacen, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().border(0.6.dp, Color.White.copy(alpha = 0.08f), FormaPortada))
            Insignias(c, almacen, descargas, Modifier.align(Alignment.TopStart).padding(7.dp))
            if (lang != null && almacen.insigniaIdioma) Text(bandera(lang), Modifier.align(Alignment.TopEnd).padding(6.dp), fontSize = 12.sp)
            if (compacta) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.45f).clip(FormaPortada)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
                    LText(c.titulo, EstiloFilaTitulo.copy(fontSize = 13.sp, lineHeight = 16.sp), color = Color.White, maxLines = 2)
                    if (almacen.mostrarPagina) LText(c.progresoCorto(), EstiloMono, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
                }
            }
            val puedeSeguir = almacen.botonContinuar && !seleccionado && !c.terminado() && (c.enLinea && c.paginas > 0 || !c.enLinea)
            if (puedeSeguir && !compacta) BotonSeguir(onContinuar, Modifier.align(Alignment.BottomEnd).padding(7.dp))
            if (seleccionado) {
                Box(Modifier.matchParentSize().clip(FormaPortada).background(acento.copy(alpha = 0.25f)).border(2.dp, acento, FormaPortada))
                MarcaSeleccion(true, Modifier.align(Alignment.Center))
            }
        }
        if (comoda) {
            Spacer(Modifier.height(8.dp))
            LText(c.titulo, EstiloTarjeta, Modifier.padding(horizontal = 2.dp), maxLines = 2)
            if (almacen.mostrarPagina) LText(c.progresoCorto(), EstiloMono, Modifier.padding(start = 2.dp, top = 2.dp), color = LectorColors.Muted, maxLines = 1)
        }
    }
}

/** Fila de la vista de lista. */
@Composable
fun FilaBiblioteca(
    c: Comic, almacen: Almacen, seleccionado: Boolean, descargas: Int, lang: String?,
    onClick: () -> Unit, onLargo: () -> Unit, onContinuar: () -> Unit,
) {
    val sub = listOfNotNull(
        if (lang != null && almacen.insigniaIdioma) bandera(lang) else null,
        c.autor?.takeIf { it.isNotBlank() }, if (almacen.mostrarPagina) c.etiquetaProgreso() else null,
    ).joinToString(", ")
    val origen = remember { AnclaOrigen() }
    FilaPortada(
        c.titulo, sub, onClick, Modifier.tocaOrigen(origen).padding(horizontal = MargenLateral), onLongClick = { origen.tocar(); onLargo() },
        selected = if (seleccionado) 1f else 0f,
        cover = { ComicCover(c, almacen, Modifier.anclaOrigen(origen).size(TamPortadaFila, TamPortadaFila * 1.4f), formaPortada(0.7f)) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Insignias(c, almacen, descargas, Modifier.padding(end = 4.dp))
                if (almacen.botonContinuar && !seleccionado && !c.terminado()) AccionFila(Icons.Rounded.PlayArrow, "Seguir leyendo", onContinuar)
            }
        },
    )
}
