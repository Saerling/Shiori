package com.example.lector.ui

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import com.example.lector.ui.ListaPiezas as LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import com.example.lector.ui.Icons
import com.example.lector.ui.OpcionMenu as DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Almacen
import com.example.lector.Descargas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Cola de descargas (como la de Komikku): progreso, pausar / reanudar, mover al principio, cancelar y reintentar. */
@Composable
fun ColaDescargasScreen(almacen: Almacen, onBack: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Descargas.cargar(ctx) }
    LaunchedEffect(Descargas.fallidasSinVer) { Descargas.fallidasSinVer = false }
    var menu by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf(false) }
    val grupos by remember { derivedStateOf { Descargas.cola.groupBy { it.fuenteId to it.mangaUrl } } }
    val pendientes = Descargas.pendientes
    val fallidas = Descargas.fallidas
    // Mide cada archivo de la carpeta: fuera del hilo principal.
    val espacio by produceState("calculando…", Descargas.version.value) {
        value = withContext(Dispatchers.IO) {
            Formatter.formatShortFileSize(ctx, almacen.bytesDescargas()) + " en " + plural(almacen.totalDescargas(), "capítulo", "capítulos")
        }
    }

    val lista = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(Modifier.fillMaxSize().fondoPantalla()) {
        LazyColumn(Modifier.fillMaxSize().bajoLaHora(), state = lista, contentPadding = PaddingValues(start = MargenLateral, end = MargenLateral, top = 60.dp, bottom = 60.dp)) {
            item(key = "titulo") {
                Column(Modifier.padding(horizontal = 3.dp).padding(bottom = 14.dp)) {
                    LText("Descargas", LectorType.Display, maxLines = 1)
                    LText(
                        when {
                            grupos.isEmpty() -> "Descargado: $espacio"
                            pendientes == 0 -> "$fallidas con error"
                            Descargas.pausado -> "En pausa, $pendientes en cola" + if (fallidas > 0) ", $fallidas con error" else ""
                            else -> plural(pendientes, "capítulo", "capítulos") + " en cola" + if (fallidas > 0) ", $fallidas con error" else ""
                        },
                        LectorType.Body.copy(fontSize = 15.sp, lineHeight = 20.sp), Modifier.padding(top = 3.dp), color = LectorColors.Muted,
                    )
                }
            }
            if (grupos.isEmpty()) item(key = "vacio") { NotaAjuste("No hay descargas pendientes. Descarga capítulos desde la ficha de un manga o en lote desde la Biblioteca.") }
            itemsIndexed(Descargas.cola, key = { _, t -> t.clave }) { i, t -> FilaCola(t, almacen, i > 0, Modifier.animarItem(this)) }
            if (grupos.isNotEmpty()) item(key = "pie") {
                LText("Descargado: $espacio" + if (almacen.descSoloWifi) ". Solo con Wi‑Fi" else "", LectorType.Label.copy(fontSize = 13.sp), Modifier.padding(horizontal = 5.dp, vertical = 16.dp), color = LectorColors.Muted)
            }
        }
        VeloEstado({ if (lista.firstVisibleItemIndex > 0) 200f else lista.firstVisibleItemScrollOffset.toFloat() })
        Row(Modifier.fillMaxWidth().bajoLaHora().padding(horizontal = MargenLateral, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonAtras(onBack, Modifier.botonPieza())
            Spacer(Modifier.weight(1f))
            if (grupos.isNotEmpty()) PastillaCabecera {
                BotonCabecera(if (Descargas.pausado) Trazos.Play else Trazos.Pausa, if (Descargas.pausado) "Reanudar" else "Pausar", false) { if (Descargas.pausado) Descargas.reanudar(ctx) else Descargas.pausar(ctx) }
                Box {
                    BotonCabecera(Trazos.Puntos, "Más opciones", false) { menu = true }
                    MenuShiori(expanded = menu, onDismissRequest = { menu = false }) {
                        if (Descargas.errores.isNotEmpty()) {
                            DropdownMenuItem(icono = Trazos.Otra, text = { Text("Reintentar las fallidas") }, onClick = { menu = false; Descargas.reintentar(ctx) })
                        }
                        if (Descargas.errores.isNotEmpty()) RayaMenu()
                        DropdownMenuItem(icono = Trazos.Cerrar, mal = true, text = { Text("Cancelar todo") }, onClick = { menu = false; confirmar = true })
                    }
                }
            }
        }
    }

    if (confirmar) {
        DialogoAlerta(
            onDismissRequest = { confirmar = false },
            title = { Text("¿Cancelar todas las descargas?") },
            text = { Text("Se vacía la cola. Lo que ya está descargado se queda.") },
            confirmButton = { TextButton(onClick = { Descargas.cancelarTodo(ctx); confirmar = false }) { Text("Cancelar todas") } },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Volver") } },
        )
    }
}

/** Un capítulo de la cola: tocarlo lo pone primero (o reintenta), deslizarlo lo quita y mantenerlo enseña todo lo que se puede hacer. */
@Composable
private fun FilaCola(t: com.example.lector.TareaDescarga, almacen: Almacen, raya: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    val fraccion = Descargas.progreso[t.clave]
    val error = Descargas.errores[t.clave]
    var menu by remember { mutableStateOf(false) }
    val comic = remember(almacen.version, t.fuenteId, t.mangaUrl) { almacen.comicEnLinea(t.fuenteId, t.mangaUrl) }
    val portada = remember(t.fuenteId, t.mangaUrl, comic) { comic?.portadaUrl ?: almacen.historialLinea.firstOrNull { it.fuenteId == t.fuenteId && it.urlManga == t.mangaUrl }?.portadaUrl }
    FilaDeslizable(null, AccionDeslizar(Trazos.Papelera, "Quitar", LectorColors.Error) { Descargas.cancelar(ctx, t.clave) }, modifier) {
        Box {
            FilaPortada(
                t.mangaTitulo.ifBlank { "Manga" } + ", " + (if (t.capNumero > 0f) "cap. " + (if (t.capNumero % 1f == 0f) "${t.capNumero.toInt()}" else "${t.capNumero}") else t.capNombre.ifBlank { "capítulo" }.replaceFirstChar { it.lowercase() }),
                when {
                    error != null -> "Error: $error"
                    fraccion != null -> if (fraccion <= 0f) "Empezando" else "${(fraccion * 100).toInt()} %"
                    Descargas.pausado -> "En pausa"
                    else -> "En espera"
                },
                onClick = { if (error != null) Descargas.reintentar(ctx, t.clave) else if (fraccion == null) { Descargas.mover(ctx, t.clave, true); Avisos.mostrar("Va primero") } else menu = true },
                onLongClick = { menu = true }, subtitleColor = if (error != null) LectorColors.Error else MaterialTheme.colorScheme.primary, regla = false,
                modifier = if (raya) Modifier.rayaArriba() else Modifier,
                cover = {
                    val forma = formaPortada(0.8f)
                    if (comic != null) ComicCover(comic, almacen, Modifier.size(TamPortadaFila), forma)
                    else ImagenRemota(portada, Modifier.size(TamPortadaFila).clip(forma), rememberCabeceras(t.fuenteId), fuenteId = t.fuenteId)
                },
                trailing = {
                    Box(Modifier.size(42.dp), Alignment.Center) {
                        if (fraccion != null) AnilloCola(fraccion)
                        else Icon(if (error != null) Trazos.Otra else Trazos.Asa, null, tint = LectorColors.Muted, modifier = Modifier.size(20.dp))
                    }
                },
            )
            MenuShiori(menu, { menu = false }) {
                if (error != null) DropdownMenuItem(icono = Trazos.Otra, text = { Text("Reintentar") }, onClick = { menu = false; Descargas.reintentar(ctx, t.clave) })
                if (fraccion == null) {
                    DropdownMenuItem(icono = Trazos.Subir, text = { Text("Mover al principio") }, onClick = { menu = false; Descargas.mover(ctx, t.clave, true) })
                    DropdownMenuItem(icono = Trazos.Bajar, text = { Text("Mover al final") }, onClick = { menu = false; Descargas.mover(ctx, t.clave, false) })
                }
                DropdownMenuItem(icono = Trazos.Papelera, mal = true, text = { Text("Quitar de la cola") }, onClick = { menu = false; Descargas.cancelar(ctx, t.clave) })
            }
        }
    }
}

/** Anillo de 34 con lo que lleva la descarga. */
@Composable
private fun AnilloCola(fraccion: Float) {
    val acento = MaterialTheme.colorScheme.primary
    val carril = LectorColors.CardHigh
    val f by androidx.compose.animation.core.animateFloatAsState(fraccion, androidx.compose.animation.core.tween(250), label = "anillo")
    androidx.compose.foundation.Canvas(Modifier.size(34.dp)) {
        val g = 3.dp.toPx()
        val sitio = androidx.compose.ui.geometry.Offset(g / 2, g / 2); val tam = androidx.compose.ui.geometry.Size(size.width - g, size.height - g)
        drawArc(carril, 0f, 360f, false, sitio, tam, style = androidx.compose.ui.graphics.drawscope.Stroke(g))
        drawArc(acento, -90f, 360f * f.coerceAtLeast(0.02f), false, sitio, tam, style = androidx.compose.ui.graphics.drawscope.Stroke(g, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}
