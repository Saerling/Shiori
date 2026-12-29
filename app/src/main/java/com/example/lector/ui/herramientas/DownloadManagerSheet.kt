// Adaptado a Shiori: lee la cola de [Descargas] (cola / progreso / errores) en vez de DownloadSession, el indicador es
// una píldora flotante en lugar de un botón de la barra, y la lista va en una HojaLector con un acceso a la cola completa.
package com.example.lector.ui.herramientas

import com.example.lector.ui.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.List
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.lector.Descargas
import com.example.lector.TareaDescarga
import com.example.lector.ui.HojaLector
import com.example.lector.ui.LectorColors
import com.example.lector.ui.LectorType

/** La píldora sale con lo que sigue pendiente, y en rojo si algo falló y aún no se ha mirado. */
private fun hayQueVer(): Boolean = Descargas.pendientes > 0 || (Descargas.fallidasSinVer && Descargas.fallidas > 0)

/**
 * The download indicator — en Shiori, una píldora pequeña acoplada encima de la barra flotante, a la izquierda.
 *
 * Absent until something is actually downloading, and absent again once the queue is quiet.
 * Vive en la misma columna que la barra de navegación (LectorApp), así que nunca tapa los botones de las
 * barras superiores, y se esconde con ella cuando hay una pantalla encima (lector, ficha, pantalla completa).
 * Entra desplegándose desde abajo para que la columna crezca sin saltos.
 *
 * It draws the batch's overall progress rather than the running chapter's: from here the interesting
 * number is how much of the *batch* is left, and a ring that restarts from zero forty times says
 * nothing about that.
 */
@Composable
fun NavBarDownloadPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    // Personalización → Estilo → Indicador de descargas: si se ve y a qué lado de la barra.
    val estilo = Aspecto
    AnimatedVisibility(
        visible = estilo.verDescargas && hayQueVer(),
        modifier = modifier.fillMaxWidth().wrapContentWidth(
            when (estilo.ladoDescargas) {
                Aspecto.LadoDescargas.IZQUIERDA -> Alignment.Start
                Aspecto.LadoDescargas.CENTRO -> Alignment.CenterHorizontally
                Aspecto.LadoDescargas.DERECHA -> Alignment.End
            },
        ),
        enter = expandVertically(tween(260), expandFrom = Alignment.Bottom) + scaleIn(tween(260), initialScale = 0.6f) + fadeIn(tween(160, delayMillis = 60)),
        exit = fadeOut(tween(120)) + scaleOut(tween(220, delayMillis = 60), targetScale = 0.6f) + shrinkVertically(tween(220, delayMillis = 60), shrinkTowards = Alignment.Bottom),
    ) {
        val izquierda = estilo.ladoDescargas == Aspecto.LadoDescargas.IZQUIERDA
        val derecha = estilo.ladoDescargas == Aspecto.LadoDescargas.DERECHA
        Box(Modifier.padding(start = if (izquierda) 6.dp else 0.dp, end = if (derecha) 6.dp else 0.dp, bottom = 8.dp)) { DownloadPillBody(onClick) }
    }
}

/** La misma píldora suelta (posición libre). Se mantiene por compatibilidad; Shiori usa [NavBarDownloadPill]. */
@Composable
fun TopBarDownloadButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = hayQueVer(),
        modifier = modifier,
        enter = scaleIn(tween(260), initialScale = 0.6f) + fadeIn(tween(160, delayMillis = 60)),
        exit = fadeOut(tween(120)) + scaleOut(tween(220, delayMillis = 60), targetScale = 0.6f),
    ) { DownloadPillBody(onClick) }
}

@Composable
private fun DownloadPillBody(onClick: () -> Unit) {
    val pendientes = Descargas.pendientes
    val fallidas = Descargas.fallidas
    val soloFallidas = pendientes == 0 && fallidas > 0
    // Fracción del lote: los capítulos en curso aportan lo que llevan; los que esperan, nada. De 1 en 1 %: con cada
    // página que baja no hace falta rehacer la píldora.
    val fraction by remember {
        derivedStateOf { Descargas.pendientes.let { n -> if (n == 0) 0f else (Descargas.progreso.values.sum() / n * 100).toInt() / 100f } }
    }
    // Animated, because the fraction lands in steps — one chapter at a time, plus
    // whatever the running one reports — and a ring that jumps reads as a stutter.
    val progress by animateFloatAsState(fraction, tween(300), label = "downloadRingProgress")
    val tint = if (soloFallidas) LectorColors.Error else LectorColors.Text
    Row(
        Modifier
            .shadow(10.dp, CircleShape, clip = false)
            .clip(CircleShape)
            .background(LectorColors.Glass)
            .border(0.5.dp, LectorColors.GlassBorder, CircleShape)
            .clickable(onClick = onClick)
            .padding(start = 5.dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator(
                // Never quite zero: a ring pinned at nothing reads as
                // stalled where the first sliver reads as starting.
                progress = { if (soloFallidas) 1f else progress.coerceAtLeast(0.02f) },
                modifier = Modifier.size(RING_SIZE),
                color = tint,
                trackColor = tint.copy(alpha = 0.22f),
                strokeWidth = 2.dp,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
            )
            // A bare arrow inside the ring: the ring is already saying "downloading".
            Icon(if (soloFallidas) Icons.Rounded.Close else Icons.Rounded.KeyboardArrowDown, if (soloFallidas) "Descargas con error" else "Descargas: ${(fraction * 100).toInt()} %", tint = tint, modifier = Modifier.size(GLYPH_IN_RING))
        }
        Spacer(Modifier.width(8.dp))
        Text("${if (soloFallidas) fallidas else pendientes}", style = LectorType.Label, color = tint)
    }
}

/**
 * The list behind that indicator: every chapter still going, and a way out of each.
 *
 * Rows carry the title and the chapter because a key is not how anybody remembers a chapter.
 * Ver la cola completa abre la pantalla de descargas de siempre (pausa, reordenar, reintentar…).
 */
@Composable
fun DownloadManagerSheet(onCerrar: () -> Unit, onVerCola: () -> Unit) {
    val ctx = LocalContext.current
    val activas by remember { derivedStateOf { Descargas.cola.filter { it.clave !in Descargas.errores } } }
    val fallidas = Descargas.fallidas
    LaunchedEffect(Descargas.fallidasSinVer) { Descargas.fallidasSinVer = false }
    // Con el aspecto de las hojas : cabecera en Inter, sin líneas (el hueco separa) y las acciones en píldoras.
    HojaLector(onCerrar) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Descargas", style = LectorType.Section.copy(fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = LectorColors.Text)
                Text(
                    summary(activas.size, fallidas),
                    style = LectorType.Body.copy(fontSize = 13.sp),
                    color = if (fallidas > 0 && activas.isEmpty()) LectorColors.Error else LectorColors.Muted,
                )
            }
            if (activas.isNotEmpty()) {
                if (Descargas.pausado) {
                    PildoraHoja("Reanudar") { Descargas.reanudar(ctx) }
                    Spacer(Modifier.width(8.dp))
                }
                // Only what is still going: a failed row stays for the full queue to retry.
                PildoraHoja("Cancelar todo") { Descargas.cancelar(ctx, activas.mapTo(HashSet()) { it.clave }) }
            } else if (fallidas > 0) PildoraHoja("Reintentar") { Descargas.reintentar(ctx) }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 420.dp)) {
            items(activas, key = { it.clave }) { t ->
                DownloadManagerRow(t, Descargas.progreso[t.clave], Modifier.animarItem(this)) { Descargas.cancelar(ctx, t.clave) }
            }
        }
        Spacer(Modifier.height(12.dp))
        FilaMenu(
            icon = { Icon(Icons.Rounded.List, null) }, enabled = true, onClick = { onCerrar(); onVerCola() },
            trailing = { Icon(Icons.Rounded.KeyboardArrowRight, null, tint = LectorColors.Muted) },
        ) { Text("Ver la cola completa") }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun PildoraHoja(texto: String, onClick: () -> Unit) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier.rebote(src, 0.94f).clip(CircleShape)
            .background(LectorColors.HojaFila)
            .clickable(src, null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(texto, style = LectorType.Label.copy(fontSize = 13.sp), color = LectorColors.Text) }
}

/** One chapter: what it is, and where it has got to. */
@Composable
private fun DownloadManagerRow(item: TareaDescarga, progress: Float?, modifier: Modifier = Modifier, onCancel: () -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.mangaTitulo.ifBlank { "Sin título" }, style = LectorType.Body, color = LectorColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.capNombre, style = LectorType.Label, color = LectorColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            when {
                progress == null -> RowStatus(if (Descargas.pausado) "En pausa" else "En cola")
                else -> {
                    com.example.lector.ui.ProgresoLinea(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = LectorColors.Text,
                        trackColor = LectorColors.Text.copy(alpha = 0.18f),
                    )
                    Spacer(Modifier.height(3.dp))
                    RowStatus(if (progress > 0f) "Descargando ${(progress * 100).toInt()} %" else "Empezando…")
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        RowAction(Icons.Rounded.Close, "Cancelar", onCancel)
    }
}

@Composable
private fun RowStatus(text: String, color: Color = LectorColors.Muted) {
    Text(text, style = LectorType.Label, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun RowAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = LectorColors.Muted, modifier = Modifier.size(20.dp))
    }
}

/** The one line under the heading — counts rather than a percentage. */
private fun summary(activas: Int, fallidas: Int): String {
    val enCurso = Descargas.descargando.coerceAtMost(activas)
    val esperando = activas - enCurso
    val parts = listOfNotNull(
        if (Descargas.pausado && activas > 0) "En pausa" else null,
        enCurso.takeIf { it > 0 }?.let { "$it descargando" },
        esperando.takeIf { it > 0 }?.let { "$it en cola" },
        fallidas.takeIf { it > 0 }?.let { "$it con error" },
    )
    return if (parts.isEmpty()) "Nada descargándose" else parts.joinToString(" · ")
}

/** The progress ring in the pill. */
private val RING_SIZE = 26.dp

/** The glyph inside that ring, small enough to leave the stroke clear. */
private val GLYPH_IN_RING = 15.dp
