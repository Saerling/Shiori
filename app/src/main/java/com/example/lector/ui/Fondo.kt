package com.example.lector.ui

import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize

/*
 * El fondo de toda la app: la luz de la portada, quieta detrás de lo que se mueve (0.86, elegido por Juan). Es la misma imagen
 * de 3 KB con su grano: no se anima y en reposo no pinta nada. En Negro y Grafito, un color liso. El lector no la lleva: teñiría
 * la página.
 */

/** Fondo de una pantalla entera: la raíz de la app y cada página que se abre encima (tapa lo de debajo). */
fun Modifier.fondoPantalla(): Modifier = composed {
    if (!TemaActual.conLuz) background(LectorColors.Bg)
    else { val luz = rememberLuz(); drawBehind { with(luz) { pintar() } } }
}

/** El fondo de la raíz: igual, pero no se pinta mientras una página lo tapa entero. */
fun Modifier.fondoPantalla(visible: () -> Boolean): Modifier = composed {
    if (!TemaActual.conLuz) { val c = LectorColors.Bg; drawBehind { if (visible()) drawRect(c) } }
    else { val luz = rememberLuz(); drawBehind { if (visible()) with(luz) { pintar() } } }
}

/** Fondo de una pestaña: con la luz, ninguno (se ve la de la raíz, que no se mueve al cambiar de pestaña). */
fun Modifier.fondoPestana(): Modifier = composed { if (TemaActual.conLuz) this else background(LectorColors.Bg) }

/** Fondo de lo que se queda fijo mientras la lista pasa por debajo: el trozo de luz que le toca por su sitio, sin costura. */
fun Modifier.fondoCabecera(alfa: Float = 1f): Modifier = composed {
    if (!TemaActual.conLuz) return@composed background(LectorColors.Bg.copy(alpha = alfa))
    val luz = rememberLuz()
    var sitio by remember { mutableStateOf(Offset.Zero) }
    var raiz by remember { mutableStateOf(Size.Zero) }
    onGloballyPositioned { sitio = it.positionInRoot(); raiz = it.findRootCoordinates().size.toSize() }.drawBehind {
        if (raiz.width > 0f) clipRect { translate(-sitio.x, -sitio.y) { with(luz) { pintar(raiz, alfa = alfa) } } }
    }
}

/**
 * Funde una imagen con lo que tenga detrás, sea la luz o un color. Las paradas dicen cuánto queda tapada (0 = se ve entera, 1 = nada).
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
