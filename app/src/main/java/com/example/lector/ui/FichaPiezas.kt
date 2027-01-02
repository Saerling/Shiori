package com.example.lector.ui

// La ficha de Silencio, como la página de un álbum: portada nítida centrada con sombra sobre su propia versión
// desenfocada que se funde con el fondo; título, autor y datos; «Leer» y acciones; luego propiedades, #etiquetas
// y los capítulos como una lista de pistas. Arriba, una barra que aparece al desplazar.

import androidx.compose.material3.Text
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import com.example.lector.ui.Icons
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Alto de la zona de la portada en la ficha. */
@Composable
fun altoPortadaFicha(): Dp = (LocalConfiguration.current.screenHeightDp * 0.42f).dp.coerceIn(260.dp, 420.dp)

/** 0..1: cuánto se ha plegado la cabecera de la ficha (se lee al dibujar). */
@Composable
fun rememberPlegadoFicha(lista: LazyListState, alto: Dp): State<Float> {
    val px = with(LocalDensity.current) { alto.toPx() * 0.8f }
    return remember(lista, px) {
        derivedStateOf { if (lista.firstVisibleItemIndex > 0) 1f else (lista.firstVisibleItemScrollOffset / px).coerceIn(0f, 1f) }
    }
}

/** Fondo de la ficha: la portada desenfocada a sangre que se funde con el color de fondo. */
@Composable
fun FondoFicha(
    portadaSuave: @Composable (Modifier) -> Unit, alto: Dp, progreso: () -> Float, fondo: State<Color>, modifier: Modifier = Modifier,
    // 0..1+: cuánto se tira hacia abajo en lo alto de la ficha (deslizar para recargar). La cabecera se estira con el dedo.
    estiron: () -> Float = { 0f },
) {
    // Antes «respiraba» sin parar: redesenfocar 48 dp una imagen grande en cada fotograma es lo más caro de la app.
    // Ahora entra con un acercamiento suave una sola vez y se queda quieta (la GPU deja de trabajar).
    val resp = remember { androidx.compose.animation.core.Animatable(if (Fx.activas) 1f else 0f) }
    LaunchedEffect(Unit) { resp.animateTo(0f, androidx.compose.animation.core.tween(1400, easing = EnfasisEasing)) }
    Box(modifier.fillMaxWidth().height(alto + 120.dp).clipToBounds().graphicsLayer {
        alpha = 1f - progreso() * 0.8f; translationY = -progreso() * alto.toPx() * 0.3f
        // Cabecera elástica: al tirar en lo alto, el fondo crece desde arriba como si se estirara.
        val e = 1f + 0.22f * estiron().coerceIn(0f, 1.5f)
        if (e > 1f) { transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f); scaleX = e; scaleY = e }
    }) {
        Box(Modifier.matchParentSize()) { portadaSuave(
            Modifier.matchParentSize().graphicsLayer { val r = resp.value; alpha = 0.5f + 0.15f * r; scaleX = 1.2f + 0.1f * r; scaleY = scaleX }
                .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(48.dp) else Modifier),
        ) }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to fondo.value.copy(alpha = 0.2f), 0.55f to fondo.value.copy(alpha = 0.8f), 0.85f to fondo.value, 1f to fondo.value)))
    }
}

/** Cabecera de la ficha: portada nítida centrada, título, autor, datos, «Leer» y acciones. */
@Composable
fun CabeceraFichaS(
    portada: @Composable (Modifier) -> Unit,
    title: String, creators: List<String>, stats: String,
    playLabel: String, playEnabled: Boolean, onPlayClick: () -> Unit,
    acento: Color,
    description: String? = null, onDescriptionLongClick: () -> Unit = {},
    onCoverClick: () -> Unit = {}, onTitleClick: () -> Unit = {}, onTitleLongClick: () -> Unit = {},
    // Píxeles desplazados de la cabecera (paralaje: la portada va más lenta que el texto, como si estuviera más lejos).
    desplazado: () -> Float = { 0f },
    estiron: () -> Float = { 0f },
    // La entrada por orden (portada, título, botones, descripción); la ficha en línea pasa la suya, que sigue en la tabla de datos.
    cascada: ((Int) -> Float)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val alto = altoPortadaFicha()
    val cas = cascada ?: rememberCascada(title)
    Column(Modifier.fillMaxWidth().bajoLaHora().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val forma = SuaveShape(20.dp)
        portada(
            // Visible desde el primer fotograma: es lo que se tocó y de donde crece la página.
            Modifier.graphicsLayer {
                val v = cas(0)
                val d = desplazado().coerceAtLeast(0f)
                // Paralaje: baja más despacio que el texto y a la vez se encoge desde arriba, así su borde de abajo nunca
                // pisa el título; se va apagando al pasar bajo la barra.
                translationY = (1f - v) * 16.dp.toPx() + d * 0.2f
                scaleX = (0.94f + 0.06f * v) * (1f - (d / 2500f).coerceAtMost(0.15f)) * (1f + 0.06f * estiron().coerceIn(0f, 1.5f))
                scaleY = scaleX
                if (d > 0f) alpha = 1f - (d / 900f).coerceIn(0f, 0.9f)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            }
                .height((alto - 40.dp).coerceAtMost(300.dp)).aspectRatio(206f / 300f)
                .shadow(24.dp, forma, clip = false, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.6f))
                .clip(forma).border(0.6.dp, Color.White.copy(alpha = 0.1f), forma).clickable(onClick = onCoverClick),
        )
        Spacer(Modifier.height(16.dp))
        Box(Modifier.entradaSuave { cas(1) }.padding(horizontal = MargenFicha).tocar(onTitleLongClick, onTitleClick)) {
            LText(title, (if (title.length > 42) LectorType.Hero else LectorType.Display).copy(textAlign = TextAlign.Center), maxLines = 3)
        }
        // «Lee Do-gyeom, en emisión en MangaDex»: quién y dónde, en una sola frase.
        if (creators.isNotEmpty() || stats.isNotEmpty()) Text(
            androidx.compose.ui.text.buildAnnotatedString {
                append(creators.joinToString(", "))
                if (stats.isNotEmpty()) {
                    val desde = length
                    append(if (creators.isEmpty()) stats else ", " + stats.replaceFirstChar { it.lowercase() })
                    addStyle(androidx.compose.ui.text.SpanStyle(color = LectorColors.Muted), desde, length)
                }
            },
            Modifier.entradaSuave { cas(2) }.padding(horizontal = MargenFicha).padding(top = 2.dp), color = LectorColors.Text,
            style = LectorType.Body.copy(fontSize = 14.5.sp, lineHeight = 20.sp, textAlign = TextAlign.Center), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(14.dp))
        // Una acción principal, con todo el ancho que dejan una o dos redondas: así su texto no se corta («Continuar cap. 260»).
        Row(
            Modifier.entradaSuave { cas(4) }.padding(horizontal = MargenFicha).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            BotonLeer(playLabel, onPlayClick, Modifier.weight(1f), habilitado = playEnabled)
            actions()
        }
        if (!description.isNullOrBlank()) {
            Spacer(Modifier.height(16.dp))
            Box(Modifier.entradaSuave { cas(5) }.fillMaxWidth().padding(horizontal = MargenFicha + 3.dp).clickable(onClick = onDescriptionLongClick)) {
                LText(description, EstiloCuerpo, maxLines = 4)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Estado de la selección para la barra de la ficha. */
class SeleccionFicha(val cuenta: Int, val todo: Boolean, val alternarTodo: () -> Unit, val invertir: () -> Unit, val cerrar: () -> Unit)

/** Barra de arriba de la ficha: atrás; al desplazar aparece el fondo y el título; eligiendo, la barra de selección. */
@Composable
fun BarraFicha(
    progreso: () -> Float, titulo: String, fondo: State<Color>, onBack: () -> Unit,
    seleccion: SeleccionFicha?, trailing: @Composable RowScope.() -> Unit,
) {
    // Se lee al dibujar: plegar la portada no rehace la barra en cada fotograma.
    val eligiendoAhora = seleccion != null
    val pegada by remember(eligiendoAhora, progreso) { derivedStateOf { eligiendoAhora || progreso() > 0.95f } }
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = if (eligiendoAhora) 1f else progreso() }.background(fondo.value.copy(alpha = 0.96f)))
        if (pegada) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(0.6.dp).background(LectorColors.Linea))
        AnimatedContent(seleccion != null, label = "barraFicha") { eligiendo ->
            Row(Modifier.fillMaxWidth().bajoLaHora().height(56.dp).padding(horizontal = MargenFicha), verticalAlignment = Alignment.CenterVertically) {
                if (eligiendo && seleccion != null) {
                    BotonCirculo(Icons.Rounded.Close, "Cerrar selección", seleccion.cerrar)
                    Spacer(Modifier.width(12.dp))
                    LText(plural(seleccion.cuenta, "elegido", "elegidos"), EstiloFilaTitulo.copy(fontSize = 17.sp), Modifier.weight(1f))
                    BotonCirculo(Icons.Rounded.Refresh, "Invertir selección", seleccion.invertir)
                    Spacer(Modifier.width(8.dp))
                    BotonCirculo(Icons.Rounded.Check, "Elegir todos", seleccion.alternarTodo, activo = seleccion.todo)
                } else {
                    BotonCirculo(Icons.Rounded.ArrowBack, "Atrás", onBack, tam = 42.dp, relleno = LectorColors.Card.copy(alpha = 0.78f))
                    Spacer(Modifier.width(12.dp))
                    LText(titulo, EstiloFilaTitulo.copy(fontSize = 17.sp), Modifier.weight(1f).graphicsLayer { alpha = progreso() }, maxLines = 1)
                    trailing()
                }
            }
        }
    }
}

/** Botón redondo de la barra de la ficha (sobre la portada lleva fondo translúcido). */
@Composable
fun BotonBarraFicha(icono: androidx.compose.ui.graphics.vector.ImageVector, descripcion: String, onClick: () -> Unit, modifier: Modifier = Modifier, lleno: Boolean = false) =
    BotonCirculo(icono, descripcion, onClick, modifier, tam = 42.dp, activo = lleno, relleno = LectorColors.Card.copy(alpha = 0.78f))

/** Tres datos de un vistazo, en una sola tarjeta. */
@Composable
fun DatosFicha(datos: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val forma = SuaveShape(26.dp)
    val raya = LectorColors.Linea
    Row(modifier.fillMaxWidth().clip(forma).background(LectorColors.Card).contorno(forma).padding(start = 4.dp, end = 10.dp, top = 14.dp, bottom = 14.dp)) {
        datos.forEach { (etiqueta, valor) ->
            Column(
                Modifier.weight(if (valor.length > 9) 1.5f else 1f).drawBehind { if (etiqueta != datos.first().first) drawRect(raya, size = androidx.compose.ui.geometry.Size(1.dp.toPx(), size.height)) }
                    .padding(start = 13.dp, top = 2.dp, bottom = 2.dp),
            ) {
                LText(etiqueta, EstiloDatos, color = LectorColors.Muted, maxLines = 1)
                LText(valor, EstiloFilaTitulo, maxLines = 1)
            }
        }
    }
}
