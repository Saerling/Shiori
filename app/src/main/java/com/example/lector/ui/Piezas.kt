package com.example.lector.ui

/*
 * Piezas de Silencio: todo lo que las pantallas usan para pintarse, hecho desde cero para Shiori.
 * Idea: monocromo, líneas finísimas (como Obsidian), títulos grandes y listas limpias (como Apple Music),
 * metadatos en letra monoespaciada, y el color lo ponen las portadas y el acento.
 */

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.*
import androidx.compose.ui.composed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.lector.Almacen
import com.example.lector.Comic
import kotlin.math.abs
import kotlin.math.roundToInt

// ───────────── Medidas ─────────────

/** Margen lateral de todas las páginas. */
val MargenLateral = 16.dp
/** Los títulos de sección entran un poco más que las tarjetas. */
val MargenSeccion = 21.dp
/** Margen de la ficha (cabecera y capítulos). */
val MargenFicha = 16.dp
/** Hueco entre tarjetas de una fila o rejilla. */
val HuecoTarjetas = 11.dp
val AltoCampo = 50.dp
val TamPortadaFila = 46.dp
val RadioPortadaFila = 8.dp

// ───────────── Tipografía ─────────────

private val F get() = LectorFont
val EstiloFilaTitulo get() = TextStyle(fontFamily = F, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp, lineHeight = 20.sp, letterSpacing = (-0.012).em)
val EstiloFilaSub get() = TextStyle(fontFamily = F, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 17.sp)
// Metadatos: la misma letra con cifras tabulares (antes monoespaciada en mayúsculas: el rasgo más típico de una
// interfaz generada; se leen por la forma de la palabra, no letra a letra).
val EstiloDatos get() = TextStyle(fontFamily = F, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 16.5.sp, fontFeatureSettings = "tnum")
val EstiloMono get() = EstiloDatos
val EstiloSeccion get() = TextStyle(fontFamily = F, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.02).em)
val EstiloTituloInicio get() = EstiloSeccion.copy(fontWeight = FontWeight.SemiBold, fontSize = 18.5.sp, lineHeight = 23.sp, letterSpacing = (-0.03).em)
val EstiloPildora get() = TextStyle(fontFamily = F, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = (-0.01).em)
val EstiloTarjeta get() = TextStyle(fontFamily = F, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 17.5.sp, letterSpacing = (-0.015).em)
val EstiloCuerpo get() = TextStyle(fontFamily = F, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.75.sp)

/** Escala tipográfica de Material con la letra de Shiori (para lo que use MaterialTheme.typography). */
val TipoBase: Typography by lazy {
    val t = Typography()
    fun TextStyle.f() = copy(fontFamily = LectorFont)
    Typography(
        t.displayLarge.f(), t.displayMedium.f(), t.displaySmall.f(), t.headlineLarge.f(), t.headlineMedium.f(), t.headlineSmall.f(),
        t.titleLarge.f(), t.titleMedium.f(), t.titleSmall.f(), t.bodyLarge.f(), t.bodyMedium.f(), t.bodySmall.f(),
        t.labelLarge.f(), t.labelMedium.f(), t.labelSmall.f(),
    )
}

// ───────────── Colores de superficie ─────────────

/** Colores de campos, filas y chips; siguen al tema. */
object Tonos {
    val Campo: Color get() = LectorColors.Card
    val CampoFoco: Color get() = LectorColors.CardHigh
    val Fila: Color get() = LectorColors.Card
    val FilaAlta: Color get() = LectorColors.CardHigh
    val Linea: Color get() = LectorColors.Linea
    val Primario: Color get() = LectorColors.Text
    val Secundario: Color get() = LectorColors.Muted
    val Pista: Color get() = LectorColors.Pista
    val Chip: Color get() = LectorColors.Card
    val ChipElegido: Color get() = LectorColors.Text
}

/** Relleno de botones neutros (píldoras, círculos). */
val RellenoPildora: Color get() = LectorColors.Card
val TintaPildora: Color get() = LectorColors.Text

/** Línea finísima de separación. */
@Composable
fun Regla(modifier: Modifier = Modifier, inicio: Dp = 0.dp) {
    Box(modifier.padding(start = inicio).fillMaxWidth().height(0.6.dp).background(LectorColors.Linea))
}

/** Borde finísimo alrededor de una superficie (estilo Obsidian). */
fun Modifier.borde(radio: Dp = 14.dp): Modifier = this.then(Modifier.border(0.6.dp, LectorColors.Linea, RoundedCornerShape(radio)))

// ───────────── Pulsación ─────────────

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tocar(onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier =
    this.then(Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick))

// ───────────── Botones ─────────────

/** Esfera pulsable (acciones de cabecera, de fila, de la ficha): volumen suave, borde de luz y respuesta flexible. */
@Composable
fun BotonCirculo(
    icono: ImageVector, descripcion: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    tam: Dp = 42.dp, activo: Boolean = false, tinte: Color? = null, relleno: Color? = null,
) {
    val fondo by animateColorAsState(if (activo) LectorColors.Text else relleno ?: RellenoPildora, label = "circulo")
    val fuente = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        modifier.size(tam).respuestaFlexible(fuente, 0.88f)
            .then(if (fondo.alpha == 0f) Modifier.clip(CircleShape) else Modifier.esfera(CircleShape, fondo, sombra = relleno == null))
            .clickable(fuente, null, role = Role.Button, onClickLabel = descripcion) { Tacto.tic(); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icono, descripcion, tint = if (activo) LectorColors.Bg else tinte ?: LectorColors.Text, modifier = Modifier.size(if (tam >= 42.dp) 20.dp else tam * 0.5f))
    }
}

/** Botón principal: cápsula del color del texto (o de acento) con un halo suave debajo. */
@Composable
fun BotonLeer(texto: String, onClick: () -> Unit, modifier: Modifier = Modifier, habilitado: Boolean = true, icono: ImageVector = Icons.Rounded.PlayArrow, color: Color = LectorColors.Text) {
    val tinta = textoSobreSil(color)
    val fuente = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val halo = MaterialTheme.colorScheme.primary
    Row(
        modifier.height(46.dp).respuestaFlexible(fuente, 0.95f)
            .then(if (Aspecto.luminoso && habilitado) Modifier.shadow(14.dp, CircleShape, clip = false, ambientColor = halo.copy(alpha = 0.5f), spotColor = halo.copy(alpha = 0.6f)) else Modifier)
            .esfera(CircleShape, if (habilitado) color else color.copy(alpha = 0.3f), sombra = false)
            .then(if (habilitado) Modifier.destello(if (textoSobreSil(color) == Color.Black) Color.Black.copy(alpha = 0.28f) else Color.White) else Modifier)
            .clickable(fuente, null, enabled = habilitado, onClickLabel = texto) { Tacto.tic(); onClick() }.padding(start = 17.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icono, null, tint = tinta, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        LText(texto, EstiloPildora, color = tinta, maxLines = 1)
    }
}

fun textoSobreSil(c: Color): Color = if ((c.red * 0.299f + c.green * 0.587f + c.blue * 0.114f) > 0.6f) Color.Black else Color.White

/** Botón pequeño de fila (descargar, anclar…): círculo tonal de 34 dp. */
@Composable
fun AccionFila(icon: ImageVector, contentDescription: String, onClick: () -> Unit, tint: Color? = null, fill: Color? = null) =
    BotonCirculo(icon, contentDescription, onClick, tam = 34.dp, tinte = tint, relleno = fill)

// ───────────── Títulos ─────────────

/** Título de página grande con subtítulo opcional. */
@Composable
fun BloqueTitulo(title: String, subtitle: String?, modifier: Modifier = Modifier, subtitleContent: (@Composable () -> Unit)? = null) {
    Column(modifier, verticalArrangement = Arrangement.Center) {
        TituloLetras(title, LectorType.Display)
        if (subtitleContent != null) subtitleContent()
        else if (subtitle != null) LText(subtitle, EstiloDatos, color = LectorColors.Muted, maxLines = 1)
    }
}
val AltoBloqueTitulo = 64.dp

/** Título de sección: negrita, «›» si se puede abrir, y algo al final (cuenta, acción). */
@Composable
fun TituloSeccionS(
    title: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, label: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null, showChevron: Boolean = onClick != null, count: Int? = null,
    thumbnail: (@Composable () -> Unit)? = null, expanded: Boolean = false,
) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = MargenSeccion, end = MargenSeccion, top = 24.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            LText(title, EstiloTituloInicio, Modifier.weight(1f, fill = false), maxLines = 1)
            if (showChevron) LText("  ›", EstiloTituloInicio, color = LectorColors.Muted)
        }
        if (label != null) LText(label, EstiloDatos, color = LectorColors.Muted)
        if (count != null) LText(count.toString(), EstiloDatos, color = LectorColors.Muted)
        trailing?.invoke(this)
    }
}

/** Cabecera de grupo (Hoy, Ayer, una fecha) en monoespaciada, como una propiedad de Obsidian. */
@Composable
fun CabeceraGrupo(text: String, modifier: Modifier = Modifier, count: String? = null) {
    Row(modifier.fillMaxWidth().fondoCabecera().padding(start = MargenSeccion, end = MargenSeccion, top = 24.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        LText(text, EstiloDatos.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), Modifier.weight(1f), color = LectorColors.Muted, maxLines = 1)
        if (count != null) LText(count, EstiloDatos.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), color = LectorColors.Muted)
    }
}

/** Cuenta de resultados a la derecha de una cabecera. */
@Composable
fun Cuenta(n: Int) = NumeroRodante(n.toString(), EstiloDatos.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), color = LectorColors.Muted)

/** «N capítulos · FIN · N leídos»: pie de una lista, monoespaciado. */
@Composable
fun PieLista(start: String, end: String, modifier: Modifier = Modifier, center: String = "FIN") {
    Row(modifier.fillMaxWidth().padding(horizontal = MargenFicha, vertical = 22.dp), verticalAlignment = Alignment.CenterVertically) {
        LText(start, EstiloMono, color = LectorColors.Muted)
        Regla(Modifier.weight(1f).padding(horizontal = 10.dp))
        LText(center, EstiloMono, color = LectorColors.Muted)
        Regla(Modifier.weight(1f).padding(horizontal = 10.dp))
        LText(end, EstiloMono, color = LectorColors.Muted)
    }
}

// ───────────── Filas ─────────────

/** Fila genérica: portada pequeña, título, subtítulo y algo al final. Se separan con una línea fina. */
@Composable
fun FilaPortada(
    title: String, subtitle: String?, onClick: (() -> Unit)?, modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null, selected: Float = 0f, dimmed: Boolean = false, titleMaxLines: Int = 1,
    subtitleColor: Color? = null, regla: Boolean = true,
    cover: @Composable () -> Unit, extra: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
    val velo = LectorColors.Text.copy(alpha = 0.10f * selected)
    Column(modifier.fillMaxWidth().clip(SuaveShape(10.dp)).background(velo).then(if (onClick != null) Modifier.tocar(onLongClick, onClick) else Modifier)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            cover()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).graphicsLayer { alpha = if (dimmed) 0.45f else 1f }) {
                LText(title, EstiloFilaTitulo, maxLines = titleMaxLines)
                if (!subtitle.isNullOrEmpty()) LText(subtitle, EstiloFilaSub, color = subtitleColor ?: LectorColors.Muted, maxLines = 1)
                extra?.invoke()
            }
            if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
        }
        if (regla) Regla(inicio = TamPortadaFila + 12.dp)
    }
}

/** La raya finísima que separa una fila de portada de la de arriba: empieza donde el texto. */
@Composable
fun Modifier.rayaArriba(): Modifier {
    val c = LectorColors.Linea
    return drawBehind { val x = (TamPortadaFila + 12.dp).toPx(); drawRect(c, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Size(size.width - x, 1.dp.toPx())) }
}

/** Fila de un cómic de la biblioteca (Inicio, Historial, Novedades). */
@Composable
fun FilaPortada(
    comic: Comic, almacen: Almacen, onClick: () -> Unit, onLongClick: (() -> Unit)?, onMoreClick: (() -> Unit)?,
    modifier: Modifier = Modifier, showProgress: Boolean = false,
) {
    val origen = remember { AnclaOrigen() }
    FilaPortada(
        comic.titulo, if (showProgress) comic.textoPagina() else null, onClick, modifier.tocaOrigen(origen).padding(horizontal = MargenLateral), onLongClick = onLongClick,
        cover = { ComicCover(comic, almacen, Modifier.anclaOrigen(origen).size(TamPortadaFila).aspectRatio(1f), formaPortada(0.8f)) },
        extra = if (showProgress) ({ Spacer(Modifier.height(5.dp)); ProgressLine(comic.progresoLectura(), Modifier.width(120.dp)) }) else null,
        trailing = onMoreClick?.let { { AccionFila(Icons.Rounded.PlayArrow, "Seguir leyendo", it) } },
    )
}

/** Fila de capítulo: la de Mochy (número en un cuadrado, punto de acento si no se ha leído). */
@Composable
fun FilaCapitulo(
    badge: String, title: String, subtitle: String, read: Boolean, accent: Color,
    onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null, leading: (@Composable () -> Unit)? = null,
    progressLabel: String? = null, selected: Boolean = false,
) = com.example.lector.ui.mochy.FilaCapituloMochy(badge, title, subtitle, read, accent, onClick, onLongClick, modifier, trailing, leading, progressLabel, selected)

/** Marca de selección redonda. */
@Composable
fun MarcaSeleccion(checked: Boolean, modifier: Modifier = Modifier) {
    val a = MaterialTheme.colorScheme.primary
    Box(
        modifier.padding(6.dp).size(22.dp).clip(CircleShape).background(if (checked) a else Color.Transparent)
            .border(1.5.dp, if (checked) a else LectorColors.Muted, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (checked) Icon(Icons.Rounded.Check, null, tint = textoSobreSil(a), modifier = Modifier.size(15.dp)) }
}

/** Control de orden: texto y flecha. */
@Composable
fun ControlOrden(label: String, descending: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.clip(CircleShape).clickable(onClick = onClick).heightIn(min = 40.dp).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        LText(label, EstiloDatos, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        Icon(if (descending) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp, if (descending) "Descendente" else "Ascendente", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
    }
}

// ───────────── Gestos en filas de capítulo ─────────────

/** Deslizar una fila de capítulo: el de Mochy (la fila se mueve sobre una losa y sale la pastilla de la acción). */
@Composable
fun DeslizarCapitulo(
    estado: EstadoGesto, onAction: (AccionGesto) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, slab: Boolean = true, content: @Composable () -> Unit,
) = com.example.lector.ui.mochy.DeslizarCapituloMochy(estado, onAction, modifier, enabled, slab, content)

// ───────────── Búsqueda ─────────────

/** Campo de búsqueda: píldora gris con lupa; lo que haya al final (borrar, filtros). */
@Composable
fun CampoBuscar(
    value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, onSearch: (String) -> Unit, placeholder: String,
    modifier: Modifier = Modifier, focused: Boolean = false, leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null, enabled: Boolean = true, readOnlyClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null, onFocusChanged: ((Boolean) -> Unit)? = null,
) {
    val fondo by animateColorAsState(if (focused) Tonos.CampoFoco else Tonos.Campo, label = "campo")
    Row(
        modifier.fillMaxWidth().height(AltoCampo).clip(CircleShape).background(fondo).bordeSuave(CircleShape)
            .then(if (readOnlyClick != null) Modifier.clickable(onClick = readOnlyClick) else Modifier)
            .padding(start = 17.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) leading() else Icon(Icons.Rounded.Search, null, tint = LectorColors.Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(11.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.text.isEmpty()) LText(placeholder, LectorType.Body.copy(fontSize = 15.5.sp), color = LectorColors.Muted, maxLines = 1)
            if (readOnlyClick == null) BasicTextField(
                value, onValueChange, Modifier.fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged { onFocusChanged?.invoke(it.isFocused) },
                enabled = enabled, singleLine = true,
                textStyle = LectorType.Body.copy(fontSize = 15.5.sp, color = LectorColors.Text),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(value.text) }),
            )
        }
        trailing?.invoke()
    }
}

@Composable
fun GlifoCampo(icon: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LectorColors.Muted, onClick: () -> Unit) =
    GlifoCampo(icon, contentDescription, onClick as (() -> Unit)?, modifier, tint)

/** Icono pulsable dentro de un campo o una fila. */
@Composable
fun GlifoCampo(icon: ImageVector, contentDescription: String?, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier, tint: Color = LectorColors.Muted) {
    Box(
        modifier.size(34.dp).clip(CircleShape).then(if (onClick != null) Modifier.clickable(onClickLabel = contentDescription, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(20.dp)) }
}

/** Chip de categoría o filtro: gris; elegido, invertido. */
@Composable
fun ChipCategoria(label: String, selected: Boolean, onClick: () -> Unit) = ChipNativo(label, selected, onClick = onClick)

@Composable
fun FilaCategorias(categories: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    FilaPildoras(categories, selectedIndex, onSelect, modifier)
}

/** Tres puntos que laten mientras se busca. Con [paso] no laten solos: se enciende el siguiente cada vez que cambia. */
@Composable
fun PuntosCarga(modifier: Modifier = Modifier, color: Color = LectorColors.Muted, paso: Int? = null) {
    if (paso != null) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(3) { i -> Box(Modifier.size(6.dp).clip(CircleShape).background(color.copy(alpha = color.alpha * if (paso % 3 == i) 1f else 0.4f))) }
        }
        return
    }
    val fase = rememberFase(900)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(3) { i -> Box(Modifier.size(6.dp).graphicsLayer { alpha = if (Mov.reducido) 0.7f else 0.3f + 0.7f * (1f - abs(((fase.value * 3f - i + 3) % 3) - 0.5f).coerceIn(0f, 1f)) }.clip(CircleShape).background(color)) }
    }
}

/**
 * Cabecera de las pantallas con búsqueda (Explorar, Búsqueda global): título grande que se pliega al desplazar,
 * con el campo de búsqueda debajo y lo que haga falta al final.
 */
@Composable
fun CabeceraBusqueda(
    progressProvider: () -> Float, title: String?, modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null, subtitle: String? = null, titleContent: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null, titleBlockHeight: Dp = AltoBloqueTitulo, field: @Composable () -> Unit,
) {
    val p = progressProvider()
    Column(modifier.fillMaxWidth().fondoCabecera(0.94f + 0.06f * p).bajoLaHora()) {
        if (title != null || titleContent != null) {
            val alto = AltoBloqueTitulo * (1f - p)
            Row(
                Modifier.fillMaxWidth().height(alto.coerceAtLeast(0.dp)).padding(horizontal = MargenLateral).graphicsLayer { alpha = 1f - p },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { if (titleContent != null) titleContent() else BloqueTitulo(title!!, subtitle) }
                trailing?.invoke()
            }
        }
        Box(Modifier.padding(horizontal = MargenLateral, vertical = 8.dp)) { field() }
        below?.invoke()
        if (p > 0.95f) Regla()
    }
}

// ───────────── Resultados ─────────────

/** Fila de resultado: miniatura, título, subtítulo y lo que la fila necesite al final. */
@Composable
fun FilaResultado(
    artwork: @Composable () -> Unit, title: String, subtitle: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null, titleColor: Color = LectorColors.Text, subtitleColor: Color = LectorColors.Muted,
    trailing: (@Composable () -> Unit)? = null, rule: Boolean = true,
) {
    Column(modifier.fillMaxWidth().then(if (onClick != null) Modifier.tocar(onLongClick, onClick) else Modifier)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = MargenLateral, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(TamPortadaFila).clip(RoundedCornerShape(RadioPortadaFila)).background(LectorColors.Card), contentAlignment = Alignment.Center) { artwork() }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                LText(title, EstiloFilaTitulo, color = titleColor, maxLines = 1)
                if (subtitle.isNotEmpty()) LText(subtitle, EstiloFilaSub, color = subtitleColor, maxLines = 1)
            }
            trailing?.invoke()
        }
        if (rule) Regla(inicio = MargenLateral + TamPortadaFila + 12.dp)
    }
}

/** Mejor resultado: tarjeta con miniatura grande, título y un botón. */
@Composable
fun TarjetaResultado(
    artwork: @Composable () -> Unit, title: String, detail: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null, actionIcon: ImageVector? = null, actionDescription: String? = null,
    extra: (@Composable () -> Unit)? = null, haz: Boolean = false,
) {
    Row(
        modifier.padding(horizontal = MargenLateral).fillMaxWidth().clip(SuaveShape(22.dp)).background(LectorColors.Card).bordeSuave(SuaveShape(22.dp))
            .then(if (haz) Modifier.hazDeBorde(SuaveShape(22.dp)) else Modifier)
            .tocar(onLongClick, onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(76.dp).clip(SuaveShape(10.dp)), contentAlignment = Alignment.Center) { artwork() }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            LText(title, EstiloFilaTitulo.copy(fontSize = 18.sp, lineHeight = 22.sp), maxLines = 2)
            Spacer(Modifier.height(3.dp))
            LText(detail, EstiloDatos, color = LectorColors.Muted, maxLines = 1)
        }
        extra?.invoke()
        if (actionIcon != null) BotonCirculo(actionIcon, actionDescription ?: "", onClick, tam = 40.dp, activo = true)
    }
}

/** Cabecera de una sección de resultados. */
@Composable
fun CabeceraResultados(title: String, modifier: Modifier = Modifier, large: Boolean = true, ruleAbove: Boolean = true, ruleBelow: Boolean = false, trailing: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth()) {
        if (ruleAbove) Regla()
        Row(Modifier.fillMaxWidth().padding(horizontal = MargenSeccion, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            LText(title, EstiloDatos.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), Modifier.weight(1f), color = LectorColors.Muted, maxLines = 1)
            trailing?.invoke()
        }
        if (ruleBelow) Regla()
    }
}

// ───────────── Vacíos y esqueletos ─────────────

@Composable
fun Vacio(modifier: Modifier = Modifier, text: String = "Aquí no hay nada", title: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LText("∅", LectorType.Display.copy(fontSize = 44.sp, fontWeight = FontWeight.Light), color = LectorColors.Muted.copy(alpha = 0.6f))
        Spacer(Modifier.height(10.dp))
        if (title != null) LText(title, EstiloSeccion.copy(textAlign = TextAlign.Center), maxLines = 2)
        LText(text, EstiloCuerpo.copy(textAlign = TextAlign.Center), color = LectorColors.Muted)
        if (action != null && onAction != null) { Spacer(Modifier.height(18.dp)); BotonLeer(action, onAction, icono = Icons.Rounded.Check) }
    }
}

@Composable
fun EsqueletoCapitulos(rows: Int = 7) = BonesCapitulos(rows)

// ───────────── Tarjetas de portada ─────────────

/** Tarjeta de un cómic en una fila horizontal: portada 2:3 con borde fino y título debajo. */
@Composable
fun TarjetaPortada(comic: Comic, almacen: Almacen, modifier: Modifier = Modifier) {
    val origen = remember { AnclaOrigen() }
    Column(modifier.tocaOrigen(origen)) {
        ComicCover(comic, almacen, Modifier.fillMaxWidth().aspectRatio(2f / 3f).anclaOrigen(origen).sombraPortada())
        Spacer(Modifier.height(7.dp))
        LText(comic.titulo, EstiloTarjeta, maxLines = 2)
    }
}

/** Sombra suave de libro en estante (Readest). */
fun Modifier.sombraPortada(): Modifier = this.then(Modifier.shadow(6.dp, FormaPortada, clip = false, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.3f)))

/** Fila horizontal de tarjetas. */
@Composable
fun <T> FilaTarjetas(rowKey: String, items: List<T>, key: (T) -> Any, modifier: Modifier = Modifier, ancho: Dp = 128.dp, content: @Composable (T) -> Unit) {
    LazyRow(modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = MargenLateral), horizontalArrangement = Arrangement.spacedBy(HuecoTarjetas)) {
        items(items, key = key) { Box(Modifier.width(ancho)) { content(it) } }
    }
}

// ───────────── Hoja de abajo flotante ─────────────

/** Hoja que sale de abajo con fondo del tema; se cierra tocando fuera o con atrás. */
@Composable
fun HojaFlotante(onClosed: () -> Unit, fullBleed: Boolean = false, surface: Color? = null, buttonBar: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    HojaLector(onClosed) {
        content()
        if (buttonBar != null) Box(Modifier.fillMaxWidth().padding(horizontal = MargenLateral, vertical = 12.dp)) { buttonBar() }
    }
}

/** Filas de un menú. */
@Composable
fun FilaMenu(icon: (@Composable () -> Unit)?, enabled: Boolean, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null, title: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = MargenLateral, vertical = 13.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { icon() }; Spacer(Modifier.width(14.dp)) }
        Box(Modifier.weight(1f)) { title() }
        trailing?.invoke()
    }
}

// ───────────── Aparición ─────────────

/** Recuerda qué elementos ya aparecieron (para no repetir la entrada al volver; también al cambiar de pestaña). */
class VistosAparicion {
    val vistos = mutableStateMapOf<String, Boolean>()
    /** Los que ya empezaron a entrar: si se quitan a medias, al volver salen puestos. */
    val empezados = HashSet<String>()
}
private val SaverVistos = androidx.compose.runtime.saveable.listSaver<VistosAparicion, String>(
    save = { it.vistos.keys.toList() }, restore = { l -> VistosAparicion().apply { l.forEach { vistos[it] = true } } },
)
@Composable fun rememberVistos(): VistosAparicion = androidx.compose.runtime.saveable.rememberSaveable(saver = SaverVistos) { VistosAparicion() }

/** Aparición suave y corta la primera vez que se ve un elemento. */
fun Modifier.aparecer(key: String, seenState: VistosAparicion, enabled: Boolean = true, delayMillis: Int = 0, cascade: Boolean = false): Modifier =
    if (!enabled || seenState.vistos[key] == true) this else this.composed {
        val a = remember { Animatable(if (seenState.empezados.add(key)) 0f else 1f) }
        LaunchedEffect(key) { a.animateTo(1f, tween(380, delayMillis, EnfasisEasing)); seenState.vistos[key] = true }
        Modifier.entradaSuave { a.value }
    }

@Composable
fun FilasMenu(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), content = content)

val TamAvatar = 36.dp
val FormaFila = RoundedCornerShape(9.dp)

fun smoothstep(from: Float, to: Float, x: Float): Float { val t = ((x - from) / (to - from)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

/** Botón redondo de la cabecera de búsqueda (perfil, filtros…). */
@Composable
fun BotonAvatar(icon: ImageVector, contentDescription: String?, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = TamAvatar, selected: Boolean = false) =
    BotonCirculo(icon, contentDescription ?: "", onClick, modifier, tam = size, activo = selected)

/** Botón de la cabecera de una página (buscar, filtros, menú); activo = invertido. */
@Composable
fun BotonCabecera(icon: ImageVector, contentDescription: String, active: Boolean = false, onClick: () -> Unit) {
    if (!LocalEnPastilla.current) { BotonCirculo(icon, contentDescription, onClick, tam = 42.dp, activo = active); return }
    val fondo by animateColorAsState(if (active) LectorColors.Text else Color.Transparent, label = "pastilla")
    val fuente = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier.size(41.dp, 42.dp).respuestaFlexible(fuente, 0.9f).padding(vertical = 0.5.dp).clip(CircleShape).drawBehind { drawRect(fondo) }
            .clickable(fuente, null, role = androidx.compose.ui.semantics.Role.Button) { Tacto.tic(); onClick() },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription, tint = if (active) LectorColors.Bg else LectorColors.Text, modifier = Modifier.size(20.dp)) }
}

/** Dentro de [PastillaCabecera] los botones no llevan su propio círculo. */
val LocalEnPastilla = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Los botones de la cabecera de una pantalla, juntos en una sola píldora. */
@Composable
fun PastillaCabecera(modifier: Modifier = Modifier, relleno: Color = RellenoPildora, content: @Composable RowScope.() -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(LocalEnPastilla provides true) {
        Row(modifier.height(42.dp).clip(CircleShape).background(relleno).contorno(CircleShape).padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }

/** Progreso 0..1 de plegado de una cabecera según cuánto se desplazó la lista. */
@Composable
fun rememberCollapseProgress(listState: androidx.compose.foundation.lazy.LazyListState): State<Float> {
    val lim = with(LocalDensity.current) { 56.dp.toPx() }
    return remember(listState) { derivedStateOf { if (listState.firstVisibleItemIndex > 0) 1f else (listState.firstVisibleItemScrollOffset / lim).coerceIn(0f, 1f) } }
}

/** Alto de una cabecera con búsqueda (para dejar hueco arriba en la lista). */
@Composable
fun altoCabeceraBusqueda(withTitle: Boolean = true, extra: Dp = 0.dp, titleBlockHeight: Dp = AltoBloqueTitulo): Dp {
    val barra0 = barraEstado
    val barra = with(LocalDensity.current) { barra0.getTop(this).toDp() }
    return barra + (if (withTitle) titleBlockHeight else 0.dp) + AltoCampo + 16.dp + extra
}

/** Plegado por desplazamiento anidado: se pliega al bajar y se despliega al volver arriba. */
class PlegadoAnidado internal constructor(private val entra: Float) : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
    var desplazado by mutableFloatStateOf(0f); private set
    override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
        if (consumed.y != 0f) desplazado = (desplazado - consumed.y).coerceAtLeast(0f)
        if (available.y > 0f && consumed.y == 0f) desplazado = 0f
        return androidx.compose.ui.geometry.Offset.Zero
    }
    val progreso: Float get() = (desplazado / entra).coerceIn(0f, 1f)
}

@Composable
fun rememberPlegadoAnidado(clave: Any?): Pair<PlegadoAnidado, State<Float>> {
    val entra = with(LocalDensity.current) { 56.dp.toPx() }
    val c = remember(clave) { PlegadoAnidado(entra) }
    val p = remember(c) { derivedStateOf { c.progreso } }
    return c to p
}

/** Barra de progreso fina de Material, con los colores de Silencio. */
@Composable
fun ProgresoLinea(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, trackColor: Color = LectorColors.PillFill) =
    androidx.compose.material3.LinearProgressIndicator(modifier, color, trackColor)

@Composable
fun ProgresoLinea(progress: () -> Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, trackColor: Color = LectorColors.PillFill) =
    androidx.compose.material3.LinearProgressIndicator(progress, modifier, color, trackColor, gapSize = 0.dp, drawStopIndicator = {})

// ───────────── Menú de mantener pulsado ─────────────

/**
 * Menú al mantener pulsada una portada. Según Aspecto: «Elevado» (la portada se levanta sobre el fondo desenfocado,
 * HeldContextMenu) u «Hoja» (hoja desde abajo con la portada pequeña, el título y las acciones en cápsulas).
 */
@Composable
fun <T : Any> MenuMantener(
    item: T?, held: com.example.lector.ui.herramientas.HeldItem?, hazeState: com.example.lector.ui.herramientas.HeldBackdrop,
    onDismiss: () -> Unit, onPreviewClick: ((T) -> Unit)?, titulo: (T) -> String, subtitulo: (T) -> String? = { null },
    actions: @Composable (T) -> Unit,
) {
    if (Aspecto.mantener == Aspecto.Mantener.ELEVADO) {
        com.example.lector.ui.herramientas.HeldContextMenu(item, held, hazeState, onDismiss, onPreviewClick, actions)
        return
    }
    val i = item ?: return
    HojaLector(onDismiss) {
        Row(
            Modifier.fillMaxWidth().then(if (onPreviewClick != null) Modifier.clickable { onPreviewClick(i) } else Modifier).padding(horizontal = MargenLateral),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp, 68.dp).clip(SuaveShape(12.dp)).background(LectorColors.HojaFila)) {
                val img = held?.image
                if (img != null) androidx.compose.foundation.Image(img, null, Modifier.matchParentSize(), alignment = Alignment.TopStart, contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                LText(titulo(i), EstiloFilaTitulo.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp), maxLines = 2)
                subtitulo(i)?.takeIf { it.isNotBlank() }?.let { LText(it, EstiloFilaSub.copy(fontSize = 13.sp), color = LectorColors.Muted, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(18.dp))
        androidx.compose.runtime.CompositionLocalProvider(com.example.lector.ui.herramientas.LocalHeldMenuMochy provides true) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { actions(i) }
        }
    }
}

/** Fila de acción en cápsula (dentro de la hoja de mantener pulsado). */
@Composable
fun FilaMenuCapsula(icono: ImageVector, texto: String, destructive: Boolean = false, onClick: () -> Unit) {
    val tinta = if (destructive) LectorColors.Error else LectorColors.Text
    val fuente = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().height(54.dp).respuestaFlexible(fuente, 0.97f).esfera(CircleShape, LectorColors.HojaFila, sombra = false)
            .clickable(fuente, null, onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icono, null, tint = tinta, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        LText(texto, LectorType.Body.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium), color = tinta)
    }
}
