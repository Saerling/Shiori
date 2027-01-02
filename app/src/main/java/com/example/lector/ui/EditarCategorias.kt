package com.example.lector.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.example.lector.Almacen
import com.example.lector.Categoria
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val AltoFila = 60.dp

/**
 * Categorías: una fila por cada una, con asa para arrastrar y ordenar. Tocarla abre su nombre (y si se oculta);
 * deslizarla a la izquierda la borra. Se usa desde Más y desde el diálogo «Asignar categorías».
 */
@Composable
fun EditarCategoriasScreen(almacen: Almacen, onBack: () -> Unit) {
    val lista = remember { mutableStateListOf<Categoria>().apply { addAll(almacen.categorias()) } }
    var nueva by remember { mutableStateOf(false) }
    var renombrar by remember { mutableStateOf<Categoria?>(null) }
    var borrar by remember { mutableStateOf<Categoria?>(null) }
    var arrastrandoId by remember { mutableStateOf<String?>(null) }
    var arrastreY by remember { mutableFloatStateOf(0f) } // dónde va la tarjeta levantada, dentro de la lista
    val desliza = rememberScrollState()
    val scope = rememberCoroutineScope()

    fun refrescar() {
        lista.clear()
        lista.addAll(almacen.categorias())
    }

    val paso = with(LocalDensity.current) { AltoFila.toPx() }
    val borde = with(LocalDensity.current) { 80.dp.toPx() }

    // Cuánto ha tirado el dedo desde que la levantó: sin tirar hacia un borde, la lista no avanza sola.
    val tirado = remember { FloatArray(1) }
    val sitio = remember { FloatArray(1) } // dónde empieza la lista en la pantalla
    val cuenta by produceState(emptyMap<String, Int>(), almacen.version) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { almacen.asignaciones().values.flatten().groupingBy { it }.eachCount() }
    }
    val minimo = with(LocalDensity.current) { 12.dp.toPx() }

    /** La levantada ocupa el hueco que tiene debajo; las demás se corren. */
    fun recolocar() {
        val i = lista.indexOfFirst { it.id == arrastrandoId }
        if (i < 0) return
        val a = (arrastreY / paso).roundToInt().coerceIn(0, lista.lastIndex)
        if (a != i) { lista.add(a, lista.removeAt(i)); Tacto.tic() }
    }

    // Con la tarjeta cerca del borde, la lista avanza sola para llegar a lo que no se ve.
    LaunchedEffect(arrastrandoId) {
        var antes = withFrameNanos { it }
        while (arrastrandoId != null) {
            val ahora = withFrameNanos { it }
            val ms = ((ahora - antes) / 1_000_000f).coerceAtMost(48f); antes = ahora
            val arriba = sitio[0] + arrastreY
            val abajo = desliza.viewportSize - (arriba + paso)
            val v = if (arriba < borde && tirado[0] < -minimo) -(1f - arriba / borde).coerceAtMost(1f) else if (abajo < borde && tirado[0] > minimo) (1f - abajo / borde).coerceAtMost(1f) else 0f
            val tope = lista.lastIndex.coerceAtLeast(0) * paso
            if (v < 0f || v > 0f && arrastreY < tope) { arrastreY = (arrastreY + desliza.scrollBy(v * borde * ms / 100f)).coerceIn(0f, tope); recolocar() }
        }
    }

    PaginaSilencio("Categorías", onBack, { BotonVidrio(Trazos.Mas, "Nueva categoría", Modifier.botonPieza()) { nueva = true } }, scroll = desliza) {
        if (lista.isEmpty()) NotaAjuste("Todavía no tienes categorías. Toca + para crear la primera.")
        else ListaFilas {
            val raya = LectorColors.Linea
            Box(Modifier.fillMaxWidth().height(AltoFila * lista.size).onGloballyPositioned { sitio[0] = it.positionInRoot().y }.drawBehind {
                for (k in 1 until lista.size) drawRect(raya, Offset(64.dp.toPx(), k * paso), Size(size.width - 58.dp.toPx(), 1.dp.toPx()))
            }) {
                lista.toList().forEachIndexed { i, c ->
                    key(c.id) {
                        val moviendo = arrastrandoId == c.id
                        val lugar = remember { Animatable(i * paso) }
                        LaunchedEffect(i, moviendo) { if (!moviendo) { if (Mov.reducido) lugar.snapTo(i * paso) else lugar.animateTo(i * paso, Muelles.espacial()) } }
                        fun soltar() {
                            almacen.reordenarCategorias(lista.map { it.id })
                            scope.launch { lugar.snapTo(arrastreY); arrastrandoId = null } // y desde ahí cae a su sitio
                        }
                        val forma = SuaveShape(20.dp)
                        FilaDeslizable(
                            null, AccionDeslizar(Trazos.Papelera, "Borrar", LectorColors.Error) { borrar = c },
                            Modifier.fillMaxWidth().height(AltoFila).zIndex(if (moviendo) 1f else 0f)
                                .offset { IntOffset(0, (if (moviendo) arrastreY else lugar.value).roundToInt()) }
                                .then(if (moviendo) Modifier.shadow(10.dp, forma).clip(forma).background(LectorColors.Hoja) else Modifier),
                        ) {
                            Row(
                                Modifier.fillMaxSize().clip(forma).pressable { renombrar = c }.padding(start = 6.dp, end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // Asa: arrastrar para cambiar el orden.
                                Box(
                                    Modifier.size(48.dp, AltoFila).pointerInput(c.id) {
                                        detectDragGestures(
                                            onDragStart = { tirado[0] = 0f; arrastreY = lugar.value; arrastrandoId = c.id },
                                            onDragEnd = { soltar() },
                                            onDragCancel = { soltar() },
                                            onDrag = { cambio, delta ->
                                                cambio.consume(); tirado[0] += delta.y
                                                arrastreY = (arrastreY + delta.y).coerceIn(0f, lista.lastIndex.coerceAtLeast(0) * paso)
                                                recolocar()
                                            },
                                        )
                                    },
                                    Alignment.Center,
                                ) { Box(Modifier.size(38.dp).clip(CircleShape).background(LectorColors.CardHigh), Alignment.Center) { Icon(Trazos.Asa, "Arrastrar para ordenar", tint = LectorColors.Text, modifier = Modifier.size(20.dp)) } }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    LText(c.nombre, EstiloFilaTitulo, maxLines = 1)
                                    LText(plural(cuenta[c.id] ?: 0, "entrada", "entradas") + if (c.oculta) ", oculta" else "", EstiloFilaSub, color = LectorColors.Muted, maxLines = 1)
                                }
                                Spacer(Modifier.width(8.dp))
                                Icon(Trazos.Derecha, null, tint = LectorColors.Pista, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
        }
        if (lista.isNotEmpty()) NotaAjuste("Arrastra para ordenar, toca para cambiar el nombre u ocultarla y desliza a la izquierda para borrar.")
    }

    if (nueva) DialogoNombreCategoria(
        "Nueva categoría", "", lista.map { it.nombre },
        { almacen.crearCategoria(it); refrescar(); nueva = false }, { nueva = false },
    )
    renombrar?.let { c ->
        DialogoNombreCategoria(
            "Categoría", c.nombre, lista.filter { it.id != c.id }.map { it.nombre },
            { almacen.renombrarCategoria(c.id, it); refrescar(); renombrar = null }, { renombrar = null },
            oculta = c.oculta, alOcultar = { almacen.alternarOculta(c.id); refrescar() }, alBorrar = { renombrar = null; borrar = c },
        )
    }
    borrar?.let { c ->
        DialogoAlerta(
            onDismissRequest = { borrar = null },
            title = { Text("¿Borrar «${c.nombre}»?") },
            text = { Text("Los mangas y cómics no se borran, solo pierden esta etiqueta.") },
            confirmButton = {
                TextButton(onClick = { almacen.eliminarCategoria(c.id); refrescar(); borrar = null }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { borrar = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun DialogoNombreCategoria(titulo: String, inicial: String, otras: List<String>, alAceptar: (String) -> Unit, alCancelar: () -> Unit,
    oculta: Boolean = false, alOcultar: (() -> Unit)? = null, alBorrar: (() -> Unit)? = null,
) {
    var esconder by remember { mutableStateOf(oculta) }
    var texto by remember { mutableStateOf(inicial) }
    // Con dos iguales, al restaurar una copia se juntarían en una.
    val repetida = texto.trim() != inicial.trim() && otras.any { it.trim().equals(texto.trim(), ignoreCase = true) }
    DialogoAlerta(
        onDismissRequest = alCancelar,
        title = { Text(titulo) },
        text = {
            Column {
                CampoTextoShiori(value = texto, onValueChange = { texto = it }, singleLine = true, label = { Text("Nombre") })
                if (repetida) LText("Ya tienes una categoría con ese nombre", LectorType.Label, Modifier.padding(top = 8.dp), color = LectorColors.Error)
                if (alOcultar != null) Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp).pressable { esconder = !esconder }, verticalAlignment = Alignment.CenterVertically,
                ) {
                    LText("Ocultar en la Biblioteca", LectorType.Body, Modifier.weight(1f))
                    InterruptorSilencio(esconder, null)
                }
                if (alBorrar != null) LText("Borrar categoría", LectorType.Body, Modifier.padding(top = 10.dp).pressable(alBorrar).padding(vertical = 8.dp), color = LectorColors.Error)
            }
        },
        confirmButton = { TextButton(enabled = texto.isNotBlank() && !repetida, onClick = { if (esconder != oculta) alOcultar?.invoke(); alAceptar(texto) }) { Text("Aceptar") } },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/**
 * Diálogo "Asignar categorías" (casillas). Abajo: «Editar» (abre la pantalla de editar categorías),
 * «Cancelar» y «Aceptar».
 */
@Composable
fun DialogoAsignarCategorias(
    categorias: List<Categoria>,
    seleccionInicial: Set<String>,
    alEditar: () -> Unit,
    alCancelar: () -> Unit,
    alAceptar: (Set<String>) -> Unit,
) {
    var sel by remember { mutableStateOf(seleccionInicial) }
    Dialog(onDismissRequest = alCancelar) {
        Surface(shape = SuaveShape(28.dp), color = LectorColors.Hoja) {
            Column(Modifier.padding(top = 24.dp, bottom = 12.dp)) {
                LText("Asignar categorías", LectorType.Display.copy(fontSize = 24.sp), Modifier.padding(horizontal = 24.dp))
                Spacer(Modifier.height(12.dp))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (categorias.isEmpty()) {
                        LText(
                            "Todavía no tienes categorías. Pulsa «Editar» para crearlas.",
                            LectorType.Body, Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                            color = LectorColors.Muted,
                        )
                    }
                    categorias.forEach { c ->
                        val marcada = c.id in sel
                        Row(
                            Modifier.fillMaxWidth()
                                .pressable { sel = if (marcada) sel - c.id else sel + c.id }
                                .padding(horizontal = 16.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CasillaShiori(checked = marcada, onCheckedChange = { sel = if (marcada) sel - c.id else sel + c.id })
                            Spacer(Modifier.width(12.dp))
                            LText(c.nombre, LectorType.Body.copy(fontSize = 16.sp), maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = alEditar) { Text("Editar") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = alCancelar) { Text("Cancelar") }
                    TextButton(onClick = { alAceptar(sel) }) { Text("Aceptar") }
                }
            }
        }
    }
}
