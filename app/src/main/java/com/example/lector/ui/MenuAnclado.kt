package com.example.lector.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.Text
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.lector.Comic

/** Aire alrededor del menú dentro de su ventana, para que ni la sombra ni el rebote se corten. */
private val AireMenu = 28.dp

/** Junto a lo que tocas: debajo si cabe, si no encima; pegado al lado en el que está. Crece desde ahí. */
private class SitioMenu(private val d: Density, private val fijo: Rect?) : PopupPositionProvider {
    var origen by mutableStateOf(TransformOrigin(0.5f, 0f))
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = with(d) {
        val a = fijo?.let { IntRect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) } ?: anchorBounds
        val aire = AireMenu.roundToPx(); val lado = 10.dp.roundToPx(); val hueco = 8.dp.roundToPx(); val techo = 52.dp.roundToPx()
        val w = popupContentSize.width - 2 * aire; val h = popupContentSize.height - 2 * aire
        val medio = (a.left + a.right) / 2
        val x = (if (medio > windowSize.width / 2) a.right - w else a.left - 4.dp.roundToPx()).coerceIn(lado, (windowSize.width - w - lado).coerceAtLeast(lado))
        val abajo = a.bottom + hueco; val piso = windowSize.height - 20.dp.roundToPx()
        val encima = abajo + h > piso && a.top - hueco - h >= techo
        val y = if (encima) a.top - hueco - h else abajo.coerceAtMost(piso - h).coerceAtLeast(techo.coerceAtMost((piso - h).coerceAtLeast(0)))
        val o = TransformOrigin(((medio - x + aire).toFloat() / popupContentSize.width.coerceAtLeast(1)).coerceIn(0f, 1f), (if (encima) (h + aire).toFloat() else ((a.bottom - y).coerceIn(0, h) + aire).toFloat()) / popupContentSize.height.coerceAtLeast(1))
        if (origen != o) origen = o
        IntOffset(x - aire, y - aire)
    }
}

/**
 * El menú de la app: una tarjeta de cristal que crece con un rebote desde lo que tocas. [ancla] = el sitio en la ventana del que sale
 * (una portada); si es null, lo que lo contiene. Las filas son [OpcionMenu].
 */
@Composable
fun MenuShiori(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, ancla: Rect? = null, content: @Composable ColumnScope.() -> Unit) {
    var vivo by remember { mutableStateOf(expanded) }
    if (expanded) vivo = true
    if (!vivo) return
    val d = LocalDensity.current
    val sitio = remember(ancla) { SitioMenu(d, ancla) }
    Popup(sitio, onDismissRequest, PopupProperties(focusable = expanded, clippingEnabled = false)) {
        val abre = remember { Animatable(if (Mov.reducido) 1f else 0f) }
        val cierra = remember { Animatable(0f) }
        LaunchedEffect(expanded) {
            if (expanded) { cierra.snapTo(0f); abre.animateTo(1f, tween(380, easing = LinearEasing)) }
            else { cierra.animateTo(1f, tween(if (Mov.reducido) 60 else 150, easing = SuaveEasing)); vivo = false }
        }
        val forma = SuaveShape(24.dp)
        val cerrar by rememberUpdatedState(onDismissRequest)
        Box(
            Modifier.pointerInput(Unit) { detectTapGestures { cerrar() } }.graphicsLayer {
                transformOrigin = sitio.origen
                val t = abre.value
                val e = (0.7f + 0.3f * (if (t >= 1f) 1f else ReboteEasing.transform(t))) * (1f - 0.04f * cierra.value)
                scaleX = e; scaleY = e
                alpha = SuaveEasing.transform((t * 1.4f).coerceAtMost(1f)) * (1f - cierra.value)
            }.padding(AireMenu),
        ) {
            CompositionLocalProvider(LocalEnHoja provides true) {
                Column(
                    modifier.shadow(18.dp, forma, clip = false, ambientColor = Color.Black.copy(alpha = 0.28f), spotColor = Color.Black.copy(alpha = 0.28f))
                        .clip(forma).background(LectorColors.Menu).contorno(forma).pointerInput(Unit) { detectTapGestures { } }
                        .width(IntrinsicSize.Max).widthIn(min = 238.dp, max = 320.dp).verticalScroll(rememberScrollState()).padding(6.dp),
                    content = content,
                )
            }
        }
    }
}

/** Una fila del menú: icono, lo que hace y, si cuenta algo, el número al final. [mal] = quita o borra. */
@Composable
fun OpcionMenu(
    text: @Composable () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier, icono: ImageVector? = null, detalle: String? = null, mal: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null, enabled: Boolean = true, elegida: Boolean = false, marca: ImageVector? = if (elegida) Trazos.Listo else null,
) {
    val fuente = remember { MutableInteractionSource() }
    val pulsada by fuente.collectIsPressedAsState()
    val tinta = if (mal) LectorColors.Error else LectorColors.Text
    val forma = SuaveShape(18.dp)
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp).alpha(if (enabled) 1f else 0.4f).clip(forma).background(if (pulsada || elegida) LectorColors.Text.copy(alpha = 0.07f) else Color.Transparent)
            .clickable(fuente, null, enabled, role = Role.Button) { Tacto.tic(); onClick() }.then(if (elegida) Modifier.semantics { selected = true } else Modifier).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icono != null) Icon(icono, null, tint = if (mal) tinta else LectorColors.Muted, modifier = Modifier.size(20.dp)) else leadingIcon?.invoke()
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(LocalTextStyle provides LectorType.Body.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, color = tinta), content = text)
        }
        if (detalle != null) LText(detalle, EstiloDatos.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium), color = LectorColors.Muted, maxLines = 1)
        if (marca != null) Icon(marca, null, tint = LectorColors.Text, modifier = Modifier.size(18.dp))
    }
}

/** Filtro de tres estados en un menú: todos, solo estos o sin estos. El menú no se cierra al tocarla. */
@Composable
fun OpcionTri(icono: ImageVector, texto: String, estado: com.example.lector.Tri, alCambiar: (com.example.lector.Tri) -> Unit) = OpcionMenu(
    { Text(texto) }, { alCambiar(estado.siguiente()) },
    Modifier.semantics { stateDescription = when (estado) { com.example.lector.Tri.INCLUIR -> "Solo estos"; com.example.lector.Tri.EXCLUIR -> "Sin estos"; com.example.lector.Tri.IGNORAR -> "Sin filtrar" } }, icono = icono, elegida = estado != com.example.lector.Tri.IGNORAR,
    detalle = if (estado == com.example.lector.Tri.EXCLUIR) "Sin estos" else null,
    marca = when (estado) { com.example.lector.Tri.INCLUIR -> Trazos.Listo; com.example.lector.Tri.EXCLUIR -> Trazos.Cerrar; com.example.lector.Tri.IGNORAR -> null },
)

/** Raya entre grupos del menú. */
@Composable
fun RayaMenu() = Box(Modifier.padding(horizontal = 12.dp, vertical = 5.dp).fillMaxWidth().height(0.8.dp).background(LectorColors.Linea))

/** Abre la galería para cambiarle la portada a un cómic, sin pasar por «Editar información». */
@Composable
fun rememberElegirPortada(almacen: com.example.lector.Almacen, alCambiar: () -> Unit = {}): (Comic) -> Unit {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ambito = rememberCoroutineScope()
    // Android puede cerrar la app mientras está abierta la galería: se recuerda de cuál era.
    var de by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val galeria = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        val id = de
        if (uri != null && id != null) ambito.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()?.let { almacen.cambiarPortada(id, it) } == true
            }
            Avisos.mostrar(if (ok) "Portada cambiada" else "No se pudo usar esa imagen")
            if (ok) alCambiar()
        }
    }
    return remember(galeria) { { c -> de = c.id; galeria.launch("image/*") } }
}

/** Lo que se puede hacer con una portada de Inicio o de la Biblioteca. Lo que no aplica a una pantalla va en null. */
class AccionesPortada(
    val ver: () -> Unit, val compartir: () -> Unit, val marcar: (Boolean) -> Unit, val descargar: (Int?) -> Unit,
    val categorias: () -> Unit, val editar: () -> Unit, val escogerVarias: () -> Unit, val quitar: (() -> Unit)?,
    val migrar: (() -> Unit)? = null, val seguimiento: (() -> Unit)? = null,
    val portada: (() -> Unit)? = null, val quitarDeInicio: (() -> Unit)? = null, val quitarDelHistorial: (() -> Unit)? = null,
)

/** El menú de una portada, junto a ella. [de] = la que se mantuvo presionada y su sitio. */
@Composable
fun MenuPortada(de: Pair<Comic, Rect?>?, alCerrar: () -> Unit, acciones: (Comic) -> AccionesPortada) {
    var ultima by remember { mutableStateOf(de) } // mientras se va, sigue siendo el de esa portada
    if (de != null) ultima = de
    val (c, sitio) = ultima ?: return
    MenuShiori(de != null, alCerrar, ancla = sitio) {
        val a = acciones(c)
        @Composable fun op(icono: ImageVector, t: String, detalle: String? = null, mal: Boolean = false, f: () -> Unit) =
            OpcionMenu({ LText(t, LocalTextStyle.current, color = LocalTextStyle.current.color, maxLines = 1) }, { alCerrar(); f() }, icono = icono, detalle = detalle, mal = mal)
        op(Trazos.Libro, "Ver ficha") { OrigenToque.rect = sitio; a.ver() } // nace de su portada
        op(Trazos.Hecho, "Escoger varias", f = a.escogerVarias)
        op(Icons.Rounded.Share, "Compartir", f = a.compartir)
        op(Trazos.Doble, "Marcar como leído") { a.marcar(true) }
        op(Trazos.Deshacer, "Marcar como no leído") { a.marcar(false) }
        if (c.enLinea) {
            RayaMenu()
            op(Iconos.Descargar, "Siguiente sin leer") { a.descargar(1) }
            op(Iconos.Descargar, "Los 5 siguientes") { a.descargar(5) }
            op(Iconos.Descargar, "Todos los no leídos", c.sinLeer.takeIf { it > 0 }?.toString()) { a.descargar(null) }
        }
        RayaMenu()
        op(Trazos.Marcador, "Categorías", f = a.categorias)
        op(Trazos.Lapiz, "Editar información", f = a.editar)
        a.portada?.let { op(Trazos.Foto, "Cambiar la portada", f = it) }
        a.seguimiento?.let { op(Trazos.Recargar, "Seguimiento", f = it) }
        a.migrar?.let { op(Trazos.Mover, "Migrar a otra fuente", f = it) }
        RayaMenu()
        a.quitarDeInicio?.let { op(Trazos.Cerrar, "Quitar de Inicio", f = it) }
        if (c.leido > 0) a.quitarDelHistorial?.let { op(Trazos.Reloj, "Quitar del historial", f = it) }
        a.quitar?.let { op(Icons.Rounded.Delete, "Quitar de la biblioteca", mal = true, f = it) }
    }
}
