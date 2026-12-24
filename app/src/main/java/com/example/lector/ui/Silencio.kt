package com.example.lector.ui

import androidx.compose.ui.draw.drawBehind

import androidx.compose.animation.core.animateFloatAsState

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * «Silencio»: la identidad propia de Shiori 3.
 * Vidrio solo en lo que flota sobre el contenido (barra, mini lector, controles), monocromo,
 * y el color lo ponen las portadas.
 */

/** Vidrio dentro de las pantallas (barras de arriba): translúcido, con la intensidad elegida. */
@Composable
private fun FondoVidrio(modifier: Modifier = Modifier) =
    Box(modifier.background(LectorColors.Bg.copy(alpha = 0.99f - 0.14f * Aspecto.vidrio)))

/**
 * Barra de pestañas flotante (el «dock» de ColorOS 17): una cápsula de vidrio con las cinco pestañas y, aparte, la
 * esfera de Más. La pestaña activa la marca una cápsula de luz que se desliza con un muelle de una a otra.
 */
@Composable
fun BarraSilencio(selected: LectorTab, onSelect: (LectorTab) -> Unit, modifier: Modifier = Modifier) {
    val pestanas = remember { listOf(LectorTab.Home, LectorTab.Library, LectorTab.Updates, LectorTab.History, LectorTab.More) }
    val indice = pestanas.indexOf(selected)
    // Como en iOS 26: mientras bajas por una lista la cápsula se recoge hasta quedarse en la pestaña activa; al subir
    // (o al tocarla) vuelve a abrirse. La búsqueda sigue en su esfera.
    val compacta = BarraCompacta.activa
    val abierta by animateFloatAsState(if (compacta) 0f else 1f, spring(dampingRatio = 0.82f, stiffness = 420f), label = "barraAbierta")
    val luz = rememberSobreLuz()
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val forma = CircleShape
        Box(Modifier.weight(1f).height(62.dp)) {
            Box(Modifier.fillMaxHeight().anchoFraccion(62.dp) { abierta }.vidrioFlotante(forma, sobreLuz = luz).destelloToque()) {
                // La pestaña elegida se ensancha y enseña su nombre AL LADO del icono, dentro de su cápsula de luz
                // (antes: cinco nombres de 9 sp debajo de los iconos, apretados). El ancho fluye con un muelle.
                Row(Modifier.fillMaxSize().padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    pestanas.forEach { t ->
                        PestanaBarra(t, t == selected, abierta, compacta, luz) {
                            if (compacta) { Tacto.tic(); BarraCompacta.activa = false } else onSelect(t)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        // La búsqueda (Explorar) va aparte, en su propia esfera, como en Apple Music.
        val activa = selected == LectorTab.Search
        val fuente = remember { MutableInteractionSource() }
        Box(
            Modifier.size(62.dp).respuestaFlexible(fuente, 0.88f).vidrioFlotante(CircleShape, sobreLuz = luz).destelloToque()
                .selectable(selected = activa, interactionSource = fuente, indication = null, role = Role.Tab) { Tacto.tic(); onSelect(LectorTab.Search) },
            contentAlignment = Alignment.Center,
        ) {
            if (activa) Box(Modifier.matchParentSize().padding(5.dp).clip(CircleShape).background(LectorColors.Text.copy(alpha = 0.12f)))
            Icon(Icons.Rounded.Search, "Explorar", tint = tintaCromo(luz).copy(alpha = if (activa) 1f else 0.75f), modifier = Modifier.size(25.dp))
        }
    }
}

/** Lo que flota cuando tiene la luz de la portada debajo: 0 = vidrio de siempre, 1 = tinta sobre luz. */
@Composable
private fun rememberSobreLuz(): Float {
    val v by animateFloatAsState(if (SobreLuz.cromo) 1f else 0f, tween(220), label = "sobreLuz")
    return v
}

private fun tintaCromo(luz: Float): Color = androidx.compose.ui.graphics.lerp(LectorColors.Text, Luz.Tinta, luz)

/** Ancho del riel de tablet. */
val AnchoRiel = 96.dp

/** Riel vertical de tablet: las mismas pestañas en una cápsula de vidrio y la esfera de Explorar debajo. */
@Composable
fun RielSilencio(selected: LectorTab, onSelect: (LectorTab) -> Unit) {
    val pestanas = remember { listOf(LectorTab.Home, LectorTab.Library, LectorTab.Updates, LectorTab.History, LectorTab.More) }
    var pulsada by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    Column(Modifier.statusBarsPadding().navigationBarsPadding().padding(start = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.width(68.dp).vidrioFlotante(CircleShape).padding(vertical = 8.dp)) {
            pestanas.forEachIndexed { i, t ->
                val d = if (pulsada < 0) 9 else kotlin.math.abs(i - pulsada)
                val lupa by animateFloatAsState(if (!Fx.activas) 1f else when (d) { 0 -> 1.28f; 1 -> 1.1f; else -> 1f }, spring(dampingRatio = 0.86f, stiffness = 600f), label = "lupaR")
                Box(Modifier.fillMaxWidth().height(64.dp).padding(4.dp).clip(CircleShape).background(if (t == selected) LectorColors.Text.copy(alpha = 0.10f) else Color.Transparent)) {
                    PestanaSilencio(t, t == selected, Modifier.fillMaxWidth(), lupa, { p -> pulsada = if (p) i else if (pulsada == i) -1 else pulsada }) { onSelect(t) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val activa = selected == LectorTab.Search
        Box(
            Modifier.size(62.dp).vidrioFlotante(CircleShape).clip(CircleShape)
                .selectable(selected = activa, role = Role.Tab) { Tacto.tic(); onSelect(LectorTab.Search) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Search, "Explorar", tint = LectorColors.Text, modifier = Modifier.size(25.dp)) }
    }
}

@Composable
private fun RowScope.PestanaBarra(t: LectorTab, activa: Boolean, abierta: Float, compacta: Boolean, sobreLuz: Float, onClick: () -> Unit) {
    val muelle = spring<Float>(dampingRatio = 0.9f, stiffness = 500f)
    val pesoBase by animateFloatAsState(if (activa) 2.3f else 1f, muelle, label = "pesoPestana")
    // Recogida: las demás pestañas se quedan sin ancho y se apagan; la activa ocupa la cápsula.
    val peso = if (activa) pesoBase else (pesoBase * abierta).coerceAtLeast(0.0001f)
    val luz by animateFloatAsState(if (activa) 1f else 0f, spring(stiffness = 700f), label = "luzPestana")
    val fuerza by animateFloatAsState(if (activa) 1f else if (Muestra.forma > 0) 0.72f else 0.55f + 0.1f * sobreLuz, spring(stiffness = 700f), label = "tintaPestana")
    val tinta = tintaCromo(sobreLuz).copy(alpha = fuerza)
    val fuente = remember { MutableInteractionSource() }
    val pulsada by fuente.collectIsPressedAsState()
    val escala by animateFloatAsState(if (pulsada) 0.92f else 1f, spring(dampingRatio = 0.9f, stiffness = 900f), label = "pulsaPestana")
    val nombre = when (t) { LectorTab.Updates -> "Novedades"; LectorTab.Library -> "Biblioteca"; else -> t.label }
    Box(
        Modifier.weight(peso).fillMaxHeight()
            .graphicsLayer { scaleX = escala; scaleY = escala; if (!activa) alpha = abierta }
            .clip(CircleShape)
            .drawBehind { if (luz > 0f) drawRoundRect(androidx.compose.ui.graphics.lerp(if (TemaActual.oscuro) Color.White else Color.Black, Luz.Tinta, sobreLuz).copy(alpha = 0.11f * luz), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)) }
            .selectable(selected = activa, interactionSource = fuente, indication = null, role = Role.Tab, onClick = { Tacto.tic(); onClick() })
            .then(if (compacta && activa) Modifier.semantics { stateDescription = "Barra recogida: toca para ver las pestañas" } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (t == LectorTab.More) Icons.Rounded.Settings else if (activa) t.icon else t.iconoApagado, nombre, tint = tinta, modifier = Modifier.size(22.dp))
            androidx.compose.animation.AnimatedVisibility(
                activa && !compacta,
                enter = androidx.compose.animation.fadeIn(tween(180, delayMillis = 60)) + androidx.compose.animation.expandHorizontally(spring(dampingRatio = 0.9f, stiffness = 500f)),
                exit = androidx.compose.animation.fadeOut(tween(90)) + androidx.compose.animation.shrinkHorizontally(spring(dampingRatio = 0.9f, stiffness = 600f)),
            ) {
                LText(nombre, LectorType.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), Modifier.padding(start = 7.dp), color = tinta, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PestanaSilencio(t: LectorTab, activa: Boolean, modifier: Modifier, lupa: Float = 1f, alPulsar: (Boolean) -> Unit = {}, onClick: () -> Unit) {
    val tinta by animateColorAsState(
        if (activa) LectorColors.Text else LectorColors.Text.copy(alpha = 0.55f),
        spring(stiffness = Spring.StiffnessMediumLow), label = "tinta",
    )
    val fuente = remember { MutableInteractionSource() }
    val pulsadaAhora by fuente.collectIsPressedAsState()
    androidx.compose.runtime.LaunchedEffect(pulsadaAhora) { alPulsar(pulsadaAhora) }
    Column(
        modifier.fillMaxHeight().clip(CircleShape)
            .selectable(selected = activa, interactionSource = fuente, indication = null, role = Role.Tab, onClick = { Tacto.tic(); onClick() }),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val salto = rememberSalto(activa)
        Icon(if (t == LectorTab.More) Icons.Rounded.Settings else if (activa) t.icon else t.iconoApagado, null, tint = tinta, modifier = Modifier.size(22.dp).graphicsLayer { scaleX = salto * lupa; scaleY = salto * lupa; translationY = -(lupa - 1f) * 14.dp.toPx() })
        // Solo la pestaña elegida lleva su nombre, a un tamaño legible (antes 9 sp en las cinco: apretado y con ruido).
        androidx.compose.animation.AnimatedVisibility(activa, enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(), exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()) {
            LText(when (t) { LectorTab.Updates -> "Novedades"; LectorTab.Library -> "Biblioteca"; else -> t.label }, LectorType.Label.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold), color = tinta, maxLines = 1)
        }
    }
}

/** Mini lector: píldora de vidrio con la portada, el capítulo y un botón para seguir. */
@Composable
fun MiniSilencio(
    titulo: String, subtitulo: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    progreso: Float? = null,
    portada: @Composable (Modifier) -> Unit,
) {
    val luz = rememberSobreLuz()
    val tinta = tintaCromo(luz)
    val gris = androidx.compose.ui.graphics.lerp(LectorColors.Muted, Luz.Tinta.copy(alpha = if (Muestra.forma > 0) 0.92f else 0.72f), luz)
    val sobreTinta = androidx.compose.ui.graphics.lerp(LectorColors.Bg, if (Muestra.forma > 0 && TemaActual.oscuro) Color(0xFF141C36) else Color.White, luz)
    Box(modifier.fillMaxWidth().height(60.dp).vidrioFlotante(CircleShape, sobreLuz = luz).clickable(onClickLabel = "Seguir leyendo", onClick = onClick)) {
        Row(Modifier.fillMaxSize().padding(start = 9.dp, end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            portada(Modifier.size(42.dp).clip(SuaveShape(10.dp)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                LText(titulo, LectorType.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = tinta, maxLines = 1)
                LText(subtitulo, LectorType.Label, color = gris, maxLines = 1)
            }
            Box(Modifier.size(42.dp).esfera(CircleShape, tinta).clickable(onClickLabel = "Seguir leyendo", onClick = onClick), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, "Seguir leyendo", tint = sobreTinta, modifier = Modifier.size(24.dp))
            }
        }
        if (progreso != null) {
            BarraLuminosa(progreso, Modifier.align(Alignment.BottomCenter).padding(horizontal = 30.dp), alto = 2.dp,
                color = androidx.compose.ui.graphics.lerp(androidx.compose.material3.MaterialTheme.colorScheme.primary, Luz.Tinta, luz),
                pista = androidx.compose.ui.graphics.lerp(LectorColors.PillFill, Luz.Tinta.copy(alpha = 0.16f), luz))
        }
    }
}

// ───────────── Piezas de página (Silencio) ─────────────

/** Botón redondo de vidrio (atrás, menús) que flota sobre el contenido. */
@Composable
fun BotonVidrio(icono: androidx.compose.ui.graphics.vector.ImageVector, descripcion: String, modifier: Modifier = Modifier, tam: androidx.compose.ui.unit.Dp = 40.dp, onClick: () -> Unit) =
    BotonCirculo(icono, descripcion, onClick, modifier, tam = tam)

/**
 * Página con título grande (34 sp) que, al desplazar, pasa a una barra de vidrio arriba con el título pequeño
 * centrado, como en iOS.
 */
@Composable
fun PaginaSilencio(
    titulo: String, onBack: (() -> Unit)?, acciones: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = androidx.compose.foundation.rememberScrollState()
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    val umbral = with(densidad) { 40.dp.toPx() }
    // La barra aparece justo cuando el título grande llega al botón atrás; el título se apaga a la vez (sin solaparse).
    val alfa by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { (scroll.value / umbral).coerceIn(0f, 1f) } }
    Box(Modifier.fillMaxSize().background(LectorColors.Bg)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding().padding(bottom = 120.dp).anchoLectura()) {
            Spacer(Modifier.height(60.dp))
            LText(titulo, LectorType.Display, modifier = Modifier.padding(horizontal = MargenLateral).graphicsLayer { alpha = 1f - alfa; translationY = scroll.value * 0.25f }, maxLines = 2)
            Spacer(Modifier.height(10.dp))
            content()
        }
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = alfa }) {
            Box(Modifier.matchParentSize()) { FondoVidrio(Modifier.matchParentSize()); Regla(Modifier.align(Alignment.BottomCenter)) }
            Box(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp), contentAlignment = Alignment.Center) {
                LText(titulo, LectorType.Body.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, modifier = Modifier.padding(horizontal = 70.dp))
            }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) BotonVidrio(Icons.Rounded.ArrowBack, "Atrás", onClick = onBack)
            Spacer(Modifier.weight(1f))
            acciones()
        }
    }
}

private fun Modifier.graphicsLayerAlpha(a: Float) = this.then(Modifier.graphicsLayer { alpha = a })

/**
 * Fila de ajustes: icono en una esfera pequeña, título, detalle y chevron. Una tarjeta por fila, de esquinas continuas.
 */
@Composable
fun FilaSilencio(
    icon: androidx.compose.ui.graphics.vector.ImageVector?, titulo: String, detalle: String?,
    onClick: (() -> Unit)?, final: (@Composable () -> Unit)? = null,
    interruptor: Boolean? = null,
) {
    val forma = SuaveShape(20.dp)
    val fuente = remember { MutableInteractionSource() }
    Box(Modifier.padding(horizontal = 12.dp, vertical = 3.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clip(forma).background(LectorColors.Card).bordeSuave(forma).respuestaFlexible(fuente, 0.97f)
                .then(
                    if (interruptor != null && onClick != null) Modifier.toggleable(value = interruptor, interactionSource = fuente, indication = null, role = Role.Switch) { onClick() }
                    else if (onClick != null) Modifier.clickable(fuente, null, onClick = onClick) else Modifier
                )
                .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(Modifier.size(32.dp).esfera(CircleShape, LectorColors.CardHigh, sombra = false), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = LectorColors.Text, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(13.dp))
            }
            Column(Modifier.weight(1f)) {
                LText(titulo, LectorType.Body.copy(fontSize = 16.sp))
                if (!detalle.isNullOrBlank()) LText(detalle, LectorType.Label.copy(fontSize = 13.sp, fontWeight = FontWeight.Normal), color = LectorColors.Muted, maxLines = 3)
            }
            if (final != null) { Spacer(Modifier.width(12.dp)); final() }
            else if (onClick != null) { Spacer(Modifier.width(8.dp)); LText("›", LectorType.Body.copy(fontSize = 20.sp), color = LectorColors.Muted) }
        }
    }
}

/** Interruptor nativo de Material 3 (TalkBack, tamaño de letra y gestos del sistema) con los colores de Silencio. */
@Composable
fun InterruptorSilencio(activado: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    androidx.compose.material3.Switch(
        checked = activado, onCheckedChange = onChange, modifier = modifier,
        colors = androidx.compose.material3.SwitchDefaults.colors(
            checkedThumbColor = LectorColors.Bg, checkedTrackColor = LectorColors.Text, checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = LectorColors.Muted, uncheckedTrackColor = LectorColors.CardHigh, uncheckedBorderColor = Color.Transparent,
        ),
    )
}

/** Tarjeta grande de «Seguir leyendo» (como las de Inicio en Apple Music): portada a sangre y franja de vidrio abajo. */
@Composable
fun TarjetaSeguir(
    comic: com.example.lector.Comic, almacen: com.example.lector.Almacen, etiqueta: String,
    onOpen: () -> Unit, onRead: () -> Unit, onLong: () -> Unit,
) {
    val forma = SuaveShape(24.dp)
    Box(
        Modifier.width(260.dp).height(360.dp).shadow(12.dp, forma, clip = false).inclinarAlTocar(6f, 0.98f).clip(forma)
            .hazDeBorde(forma).combinedClickableSilencio(onOpen, onLong),
    ) {
        ComicCover(comic, almacen, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
        Row(
            Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().clip(SuaveShape(18.dp))
                .background(Color.Black.copy(alpha = 0.35f)).padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                LText(comic.titulo, LectorType.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1)
                LText(etiqueta + " · " + comic.textoPagina(), LectorType.Label, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth(comic.progresoLectura().coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White).clickable(onClickLabel = "Leer", onClick = onRead), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, "Leer", tint = Color.Black, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableSilencio(onClick: () -> Unit, onLong: () -> Unit) =
    this.then(Modifier.combinedClickable(onClick = onClick, onLongClick = onLong))

/** Título de sección con «›», como en Apple Music. */
@Composable
fun TituloSilencio(texto: String, cuenta: String? = null, onClick: (() -> Unit)? = null, brillo: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (brillo) TextoBrillante(texto, LectorType.Display.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), LectorColors.Text.copy(alpha = 0.62f))
        else LText(texto, LectorType.Display.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        if (onClick != null) LText(" ›", LectorType.Display.copy(fontSize = 22.sp), color = LectorColors.Muted)
        Spacer(Modifier.weight(1f))
        if (cuenta != null) LText(cuenta, LectorType.Label.copy(fontSize = 14.sp), color = LectorColors.Muted)
    }
}

@Composable
fun TituloSilencioSec(title: String, label: String? = null, expanded: Boolean = false, onClick: (() -> Unit)? = null) =
    TituloSilencio(title, label, onClick)

// ───────────── Biblioteca (Silencio) ─────────────



/** Categorías: FilterChip nativos de Material 3 en una fila; la elegida en blanco. Se desplaza para dejarla a la vista. */
@Composable
fun LibraryTabChips(labels: List<String>, counts: List<Int>?, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val textos = remember(labels, counts) { labels.mapIndexed { i, l -> counts?.getOrNull(i)?.let { "$l  $it" } ?: l } }
    FilaPildoras(textos, selected, onSelect, modifier, margen = 16.dp)
}

/** Chip nativo (FilterChip de Material 3) con el aspecto Silencio: píldora gris; elegido, blanco con texto negro. */
@Composable
fun ChipNativo(texto: String, seleccionado: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val fondo by animateColorAsState(if (seleccionado) LectorColors.Text else LectorColors.Card, spring(stiffness = 700f), label = "pildora")
    val tinta by animateColorAsState(if (seleccionado) LectorColors.Bg else LectorColors.Text, spring(stiffness = 700f), label = "pildoraTinta")
    val fuente = remember { MutableInteractionSource() }
    Box(
        modifier.height(36.dp).respuestaFlexible(fuente, 0.92f).esfera(CircleShape, fondo, sombra = seleccionado)
            .selectable(selected = seleccionado, interactionSource = fuente, indication = null, role = Role.Tab) { Tacto.tic(); onClick() }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { LText(texto, LectorType.Body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = tinta, maxLines = 1) }
}


// ───────────── Ficha (Silencio): como la página de un álbum ─────────────

/** Cabecera de la ficha: título y autores centrados, datos, «Leer» en blanco y las acciones en círculos de vidrio. */
@Composable
fun CabeceraFicha(
    title: String,
    creators: List<String>,
    stats: String,
    playLabel: String,
    playEnabled: Boolean,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    onDescriptionLongClick: () -> Unit = {},
    onCoverClick: () -> Unit = {},
    onTitleClick: () -> Unit = {},
    onTitleLongClick: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val alto = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.55f).dp
    Box(modifier.fillMaxWidth().heightIn(min = alto * 0.975f), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null, onClick = onCoverClick))
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.combinedClickableSilencio(onTitleClick, onTitleLongClick)) {
                LText(title, LectorType.Display.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center), maxLines = 2)
            }
            if (creators.isNotEmpty()) LText(creators.joinToString(", "), LectorType.Body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center), color = LectorColors.Text.copy(alpha = 0.78f), maxLines = 1)
            if (stats.isNotEmpty()) LText(stats, LectorType.Label.copy(fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center), color = LectorColors.Text.copy(alpha = 0.6f), maxLines = 1)
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth().height(50.dp).clip(CircleShape).background(if (playEnabled) LectorColors.Text else LectorColors.Text.copy(alpha = 0.3f))
                    .clickable(enabled = playEnabled, onClickLabel = playLabel) { Tacto.tic(); onPlayClick() },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = LectorColors.Bg, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    LText(playLabel, LectorType.Body.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = LectorColors.Bg, maxLines = 1)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) { actions() }
            if (!description.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().clickable(onClick = onDescriptionLongClick)) {
                    LText(description, LectorType.Body.copy(fontSize = 14.sp, lineHeight = 20.sp), color = LectorColors.Text.copy(alpha = 0.75f), maxLines = 3)
                }
            }
        }
    }
}

/** Acción redonda de vidrio de la ficha (biblioteca, categorías, web, descargar). */
@Composable
fun AccionRedonda(
    icon: androidx.compose.ui.graphics.vector.ImageVector, contentDescription: String, onClick: () -> Unit,
    spinOnClick: Boolean = false, tint: Color? = null, active: Boolean = false,
) {
    BotonCirculo(icon, contentDescription, onClick, Modifier.padding(start = 6.dp), tam = 48.dp, tinte = tint, activo = active)
}
