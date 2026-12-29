package com.example.lector.ui

// Página de perfil (extensión, fuente): el icono desenfocado como cabecera, el icono nítido, nombre, datos en
// monoespaciada, acciones, y tarjetas con propiedades al estilo de una nota de Obsidian.

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.ext.ExtManager

const val AvatarPerfilEn = 0.62f

@Composable
fun altoCabeceraPerfil(fraccion: Float = 0.42f): Dp = (LocalConfiguration.current.screenHeightDp * fraccion).dp.coerceAtMost(340.dp)

@Composable
fun PaginaPerfil(
    title: String, bannerHeight: Dp, scrollProgress: State<Float>, onBack: () -> Unit,
    banner: @Composable BoxScope.() -> Unit, topActions: @Composable RowScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().fondoPantalla()) {
        Box(Modifier.fillMaxWidth().height(bannerHeight).clipToBounds().graphicsLayer { alpha = 1f - scrollProgress.value; translationY = -scrollProgress.value * size.height * 0.3f }) {
            Box(Modifier.matchParentSize().fundir(0f to 0.2f, 1f to 1f)) { banner() }
        }
        content()
        // Todo se lee al dibujar: plegar la cabecera no recompone nada. La barra ya tapa del todo cuando el nombre y los botones
        // llegan a ella, y el título aparece cuando el nombre grande ya se fue.
        val regla by remember(scrollProgress) { derivedStateOf { scrollProgress.value > 0.6f } }
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = ((scrollProgress.value - 0.3f) / 0.3f).coerceIn(0f, 1f) }.fondoCabecera())
            Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonCirculo(Icons.Rounded.ArrowBack, "Atrás", onBack, relleno = LectorColors.Bg.copy(alpha = 0.6f))
                Spacer(Modifier.width(12.dp))
                LText(title, EstiloFilaTitulo, Modifier.weight(1f).graphicsLayer { alpha = ((scrollProgress.value - 0.6f) / 0.2f).coerceIn(0f, 1f) }, maxLines = 1)
                topActions()
            }
            if (regla) Regla(Modifier.align(Alignment.BottomCenter))
        }
    }
}

/**
 * Fondo de cabecera: el icono de la extensión a sangre, muy desenfocado. Es el icono reducido a unos pocos puntos y estirado: un
 * desenfoque de verdad se volvía a calcular en cada fotograma al plegar la cabecera.
 */
@Composable
fun FondoIcono(pkg: String) {
    val ctx = LocalContext.current
    val version = ExtManager.obtener(ctx).instaladas.firstOrNull { it.pkg == pkg }?.versionCode ?: 0L
    val icono by produceState(IconosExt.guardado(pkg, version), pkg, version) { if (value == null) value = IconosExt.leer(ctx, pkg, version) }
    val borroso = remember(icono) {
        icono?.imagen?.let { i ->
            runCatching {
                val medio = Bitmap.createScaledBitmap(i.asAndroidBitmap(), 32, 32, true)
                Bitmap.createScaledBitmap(medio, 8, 8, true).asImageBitmap()
            }.getOrNull()
        }
    } ?: return
    Image(
        borroso, null, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.4f; scaleY = 1.4f; alpha = 0.6f },
        contentScale = ContentScale.Crop, filterQuality = FilterQuality.High,
    )
}

@Composable
fun AvatarPerfil(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.size(96.dp).clip(SuaveShape(22.dp)).background(LectorColors.Card).border(0.6.dp, LectorColors.Linea, SuaveShape(22.dp)), content = content)
}

@Composable
fun NombrePerfil(name: String, modifier: Modifier = Modifier) = LText(name, LectorType.Display, modifier, maxLines = 2)

@Composable
fun DatosPerfil(text: String, modifier: Modifier = Modifier) = LText(text, EstiloDatos, modifier, color = LectorColors.Muted, maxLines = 2)

/** Botones de la página; si no caben en una fila (texto largo o letra grande) pasan a la siguiente en vez de aplastarse. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccionesPerfil(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    FlowRow(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** Tarjeta plana con borde fino. */
@Composable
fun TarjetaPerfil(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, tint: Color = LectorColors.Text, content: @Composable BoxScope.() -> Unit) {
    val forma = SuaveShape(14.dp)
    Box(
        modifier.fillMaxWidth().clip(forma).background(LectorColors.Card).border(0.6.dp, if (tint == LectorColors.Text) LectorColors.Linea else tint.copy(alpha = 0.5f), forma)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(14.dp),
        content = content,
    )
}

/** Propiedad «clave  valor» (como en Obsidian). */
@Composable
fun FilaPropiedad(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        LText(label, EstiloFilaSub, Modifier.width(96.dp), color = LectorColors.Muted, maxLines = 1)
        LText(value, LectorType.Body.copy(fontSize = 14.sp), Modifier.weight(1f), maxLines = 3)
    }
}
