package com.example.lector.ui

import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/*
 * El fondo de la app: un color liso y casi blanco de día, negro de noche. La luz azul sale solo al abrir (ui/Hojear.kt) y dentro
 * el color lo ponen las portadas. Un color liso no gasta: el sistema lo pinta en una pasada y en reposo no hay nada que hacer.
 */

/** Fondo de una pantalla entera: la raíz de la app y cada página que se abre encima (tapa lo de debajo). */
fun Modifier.fondoPantalla(): Modifier = composed { background(LectorColors.Bg) }

/** El fondo de la raíz: igual, pero no se pinta mientras una página lo tapa entero. */
fun Modifier.fondoPantalla(visible: () -> Boolean): Modifier = composed { val c = LectorColors.Bg; drawBehind { if (visible()) drawRect(c) } }

/** Fondo de una pestaña: ninguno. Se ve el de la raíz, que no se mueve al cambiar de pestaña (y se pinta una sola vez). */
fun Modifier.fondoPestana(): Modifier = this

/** Fondo de lo que se queda fijo mientras la lista pasa por debajo. */
fun Modifier.fondoCabecera(alfa: Float = 1f): Modifier = composed { background(LectorColors.Bg.copy(alpha = alfa)) }

/**
 * Funde una imagen con lo que tenga detrás. Las paradas dicen cuánto queda tapada (0 = se ve entera, 1 = nada).
 */
fun Modifier.fundir(vararg tapado: Pair<Float, Float>): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val m = Brush.verticalGradient(*Array(tapado.size) { tapado[it].first to Color.Black.copy(alpha = 1f - tapado[it].second) })
        onDrawWithContent { drawContent(); drawRect(m, blendMode = BlendMode.DstIn) }
    }

/**
 * El sitio de la hora, esté a la vista o no: al entrar y salir del lector la barra del sistema se esconde y vuelve, y con su
 * alto de cada momento las páginas de debajo daban un salto.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
val barraEstado: androidx.compose.foundation.layout.WindowInsets
    @Composable get() = androidx.compose.foundation.layout.WindowInsets.statusBarsIgnoringVisibility

@Composable
fun Modifier.bajoLaHora(): Modifier = windowInsetsPadding(barraEstado)

/** La hora y la batería, claras mientras tienen debajo la portada de Inicio (que se oscurece arriba). */
object HoraClara {
    /** La portada de Inicio está bajo la hora. */
    var portada by androidx.compose.runtime.mutableStateOf(false)

    /** La pantalla de bloqueo está encima. */
    var bloqueada by androidx.compose.runtime.mutableStateOf(false)

    fun aplicar(vista: android.view.View) {
        val ventana = (vista.context as? android.app.Activity)?.window ?: return
        androidx.core.view.WindowCompat.getInsetsController(ventana, vista).isAppearanceLightStatusBars = !TemaActual.oscuro && !(portada && !bloqueada && !EnInicio.tapada && !Hojeo.tapa)
    }
}
