package com.example.lector.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay

/*
 * El ritmo de lo que se mueve sin parar mientras algo carga (puntos, esqueletos, orbe) y lo que no hace falta dibujar porque
 * tiene una página encima. Un indicador de carga a 120 imágenes por segundo tiene la GPU encendida toda una búsqueda.
 */

private const val PASO = 1_000_000_000L / 30

/**
 * Espera al siguiente latido y devuelve su hora, unas 30 veces por segundo. Todos caen en los mismos instantes: diez esqueletos
 * en pantalla piden un fotograma, no diez.
 */
internal suspend fun pulso(): Long {
    delay((PASO - System.nanoTime() % PASO) / 1_000_000 + 1)
    return withFrameNanos { it }
}

/** Fase de 0 a 1 que se repite cada [ms], al ritmo de [pulso]. Respeta la velocidad de las animaciones de la app. */
@Composable
internal fun rememberFase(ms: Int): State<Float> {
    val fase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(ms, MovimientoReducido.activo) {
        while (!MovimientoReducido.activo) {
            val escala = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
            if (escala == 0f) { delay(1_000); continue }
            val t = pulso()
            val dura = (ms * escala * 1_000_000f).toLong()
            fase.floatValue = if (dura <= 0L) 0f else (t % dura).toFloat() / dura
        }
    }
    return fase
}

/** La ola de los esqueletos que comparten contenedor (ver BonesHost). */
internal val LocalOla = staticCompositionLocalOf<State<Float>?> { null }
internal val OlaQuieta: State<Float> = mutableFloatStateOf(0f)

/**
 * Deja de dibujar lo que está tapado del todo por la página de encima. Sigue vivo y donde estaba: solo no se pinta. Antes, con el
 * lector abierto, cada fotograma volvía a pintar debajo la ficha, el catálogo e Inicio.
 */
internal fun Modifier.sinPintarSi(tapado: () -> Boolean): Modifier = graphicsLayer { alpha = if (tapado()) 0f else 1f }
