package com.example.lector.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Nombres propios de la app sobre los trazos de la muestra ([Trazos]). */
object Iconos {
    val Descargar get() = Trazos.Bajar
    val Globo get() = Trazos.Globo
    /** Cuadrado (detener / cancelar). */
    val Detener get() = Trazos.Parar
    val Abajo get() = Trazos.AbajoPunta
    val Arriba get() = Trazos.ArribaPunta
    val Ojo get() = Trazos.Ojo
    val OjoTachado get() = Trazos.OjoNo
    /** Capítulo marcado, y sin marcar. */
    val Marca get() = Trazos.MarcadorLleno
    val MarcaBorde get() = Trazos.Marcador
    val Arrastrar get() = Trazos.Asa
}

/** Estado de la descarga de un capítulo. */
sealed interface EstadoDescarga {
    /** Todavía no descargado. */
    object Libre : EstadoDescarga

    /** Descargando; [fraccion] va de 0f a 1f (0f = preparando). */
    data class Descargando(val fraccion: Float) : EstadoDescarga

    /** Espera su turno (o la cola está en pausa). */
    object EnCola : EstadoDescarga

    /** No se pudo descargar; sigue en la cola hasta reintentar o quitar. */
    object Fallida : EstadoDescarga

    /** Ya está en la biblioteca como .cbz. */
    object Listo : EstadoDescarga
}

/**
 * Botón de descarga estilo Komikku:
 *  - Libre: círculo con flecha hacia abajo.
 *  - Descargando: anillo de progreso con un cuadradito en el centro. Al volver a tocarlo se CANCELA.
 *  - En cola: el mismo anillo, quieto, con la flecha. Tocarlo también cancela.
 *  - Fallida: anillo rojo con «reintentar».
 *  - Listo: círculo relleno con ✓.
 */
@Composable
fun BotonDescarga(
    estado: EstadoDescarga,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val acento = MaterialTheme.colorScheme.primary
    val apagado = LectorColors.Muted
    val fraccion by animateFloatAsState(
        (estado as? EstadoDescarga.Descargando)?.fraccion ?: 0f,
        tween(250), label = "fraccionDescarga",
    )
    // Mientras todavía no hay progreso (preparando), el arco gira.
    // Solo gira mientras se prepara (antes CADA fila de capítulo tenía su animación infinita, aunque no descargara).
    val preparando = estado is EstadoDescarga.Descargando && estado.fraccion <= 0f
    val giro: androidx.compose.runtime.State<Float> = if (preparando) rememberInfiniteTransition(label = "giroDescarga").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "giro",
    ) else androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }

    Box(modifier.size(44.dp).pressable(onClick), Alignment.Center) {
        when (estado) {
            is EstadoDescarga.Libre -> {
                val tinta = LectorColors.Text
                Canvas(Modifier.size(34.dp)) {
                    val trazo = 1.75.dp.toPx()
                    drawCircle(tinta, radius = (size.minDimension - trazo) / 2f, style = Stroke(width = trazo))
                }
                Icon(Iconos.Descargar, "Descargar capítulo", tint = tinta, modifier = Modifier.size(18.dp))
            }
            is EstadoDescarga.Descargando -> {
                Canvas(Modifier.size(34.dp)) {
                    val trazo = 2.5.dp.toPx()
                    val margen = trazo / 2
                    val tam = Size(size.width - trazo, size.height - trazo)
                    drawCircle(acento.copy(alpha = 0.25f), style = Stroke(width = trazo))
                    if (estado.fraccion <= 0f) {
                        drawArc(
                            acento, startAngle = giro.value - 90f, sweepAngle = 90f, useCenter = false,
                            topLeft = Offset(margen, margen), size = tam,
                            style = Stroke(width = trazo, cap = StrokeCap.Round),
                        )
                    } else {
                        drawArc(
                            acento, startAngle = -90f, sweepAngle = 360f * fraccion, useCenter = false,
                            topLeft = Offset(margen, margen), size = tam,
                            style = Stroke(width = trazo, cap = StrokeCap.Round),
                        )
                    }
                }
                Icon(Iconos.Detener, "Cancelar descarga", tint = acento, modifier = Modifier.size(22.dp))
            }
            is EstadoDescarga.EnCola -> {
                Canvas(Modifier.size(34.dp)) {
                    val trazo = 2.5.dp.toPx()
                    drawCircle(acento.copy(alpha = 0.25f), style = Stroke(width = trazo))
                }
                Icon(Iconos.Descargar, "En la cola: cancelar descarga", tint = acento, modifier = Modifier.size(18.dp))
            }
            is EstadoDescarga.Fallida -> {
                val rojo = LectorColors.Error
                Canvas(Modifier.size(34.dp)) { drawCircle(rojo, style = Stroke(width = 2.dp.toPx())) }
                Icon(Icons.Rounded.Refresh, "No se pudo descargar: reintentar", tint = rojo, modifier = Modifier.size(18.dp))
            }
            is EstadoDescarga.Listo -> {
                Box(Modifier.size(34.dp).clip(CircleShape).background(acento), Alignment.Center) {
                    Icon(
                        Icons.Rounded.Check, "Descargado",
                        tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
