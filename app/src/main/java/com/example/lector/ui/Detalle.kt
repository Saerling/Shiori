package com.example.lector.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Almacen
import com.example.lector.Anilist
import com.example.lector.Categoria
import com.example.lector.ColorPortada
import com.example.lector.Comic
import com.example.lector.FilaOpcion
import com.example.lector.Modo
import com.example.lector.ResultadoAnilist
import com.example.lector.Seguimiento
import com.example.lector.textoSobre
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Página de un cómic (como la de Komikku): cabecera con la portada difuminada, datos, acciones,
 * categorías como etiquetas con borde y el botón "Reanudar". Se tiñe con el color de la portada.
 */
@Composable
fun DetalleScreen(
    comic: Comic, almacen: Almacen,
    onBack: () -> Unit, onRead: () -> Unit, onChanged: () -> Unit,
) {
    val deLaPortada = remember(comic.id, almacen.colorPortada) {
        if (almacen.colorPortada) ColorPortada.de(almacen.portadaDe(comic.id)) else null
    }
    val acento = remember(deLaPortada, TemaActual.oscuro, TemaActual.luz) { deLaPortada?.let(::legible) } ?: MaterialTheme.colorScheme.primary

    var version by remember { mutableStateOf(0) }
    val propias = remember(comic.id, version) {
        val ids = almacen.asignaciones()[comic.id].orEmpty()
        almacen.categorias().filter { it.id in ids }
    }
    val vinculo = remember(comic.id, version) { almacen.seguimientoDe(comic.id) }
    var modo by remember(comic.id) { mutableStateOf(almacen.modoDe(comic.id) ?: almacen.modoPorDefecto()) }

    var dCategorias by remember { mutableStateOf(false) }
    var dSeguimiento by remember { mutableStateOf(false) }
    var dModo by remember { mutableStateOf(false) }
    var dBorrar by remember { mutableStateOf(false) }

    // Entrada en orden, como la ficha en línea: portada, título, botones y, lo último, los datos.
    val cas = rememberCascada(comic.id)

    val porcentaje = (comic.progresoLectura() * 100).toInt()
    val estado = when {
        comic.terminado() -> "Terminado"
        comic.enCurso() -> "En curso · $porcentaje%"
        else -> "Sin leer"
    }

    val scroll = rememberScrollState()
    val fondo = remember { mutableStateOf(LectorColors.Bg) }
    fondo.value = LectorColors.Bg
    val alto = altoPortadaFicha()
    val altoPx = with(androidx.compose.ui.platform.LocalDensity.current) { alto.toPx() }
    val pliegue = { (scroll.value / (altoPx * 0.8f)).coerceIn(0f, 1f) }
    Box(Modifier.fillMaxSize()) { // el fondo lo pone la caja de LectorApp
        FondoFicha({ m -> ComicCover(comic, almacen, m, RoundedCornerShape(0.dp)) }, alto, pliegue, fondo)
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 130.dp)) {
            CabeceraFichaS(
                portada = { m -> ComicCover(comic, almacen, m, SuaveShape(20.dp)) },
                desplazado = { scroll.value.toFloat() }, cascada = cas,
                title = comic.titulo, creators = listOfNotNull(comic.autor?.takeIf { it.isNotBlank() }),
                stats = listOf(plural(comic.paginas, "página", "páginas"), estado).joinToString(" · "),
                playLabel = if (comic.enCurso()) "Reanudar" else "Leer", playEnabled = true, onPlayClick = onRead, acento = acento,
            ) {
                BotonCirculo(Icons.Rounded.Menu, "Categorías", { dCategorias = true }, tam = 46.dp, activo = propias.isNotEmpty())
                BotonCirculo(Icons.Rounded.Settings, "Modo de lectura", { dModo = true }, tam = 46.dp)
            }
            Column(Modifier.entradaSuave { cas(6) }) {
            Column(Modifier.padding(horizontal = MargenFicha, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LText(comic.textoPagina(), EstiloDatos, Modifier.weight(1f), color = LectorColors.Muted)
                    Odometro("$porcentaje%", EstiloDatos, color = acento)
                }
                Spacer(Modifier.height(8.dp))
                ProgressLine(comic.progresoLectura())
            }
            PropiedadesFicha(
                listOf(
                    "Estado" to estado, "Páginas" to "${comic.paginas}", "Modo" to nombreModo(modo),
                    "Categorías" to propias.joinToString(", ") { it.nombre }.ifEmpty { null },
                    "AniList" to vinculo?.titulo,
                ),
                Modifier.padding(horizontal = MargenFicha, vertical = 6.dp),
            )
            Spacer(Modifier.height(10.dp))
            ListaFilas {
            FilaSilencio(Icons.Rounded.Menu, "Categorías", if (propias.isEmpty()) "Sin categoría" else propias.joinToString(", ") { it.nombre }, { dCategorias = true })
            FilaSilencio(Icons.Rounded.Refresh, "Seguimiento", vinculo?.let { "AniList: ${it.titulo}" } ?: "Sin vincular", { dSeguimiento = true })
            FilaSilencio(Icons.Rounded.Settings, "Modo de lectura", nombreModo(modo), { dModo = true })
            FilaSilencio(Icons.Rounded.Delete, "Eliminar", "Quitar de la biblioteca y borrar la copia", { dBorrar = true })
            }
            }
        }
        BarraFicha(pliegue, comic.titulo, fondo, onBack, null) {}
    }

    if (dCategorias) DialogoCategoriasComic(comic, almacen) { dCategorias = false; version++; onChanged() }
    if (dSeguimiento) DialogoSeguimientoComic(comic, almacen) { dSeguimiento = false; version++ }
    if (dModo) {
        DialogoAlerta(
            onDismissRequest = { dModo = false },
            title = { Text("Modo de lectura") },
            text = {
                Column {
                    Modo.values().forEach { m ->
                        FilaOpcion(etiqueta = nombreModo(m), marcada = modo == m) {
                            modo = m; almacen.guardarModo(comic.id, m); dModo = false
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dModo = false }) { Text("Cerrar") } },
        )
    }
    if (dBorrar) {
        DialogoAlerta(
            onDismissRequest = { dBorrar = false },
            title = { Text("Eliminar") },
            text = { Text("¿Quitar «${comic.titulo}» de la biblioteca? Se borra la copia guardada en la app.") },
            confirmButton = {
                TextButton(onClick = { dBorrar = false; almacen.eliminar(comic.id); onChanged(); onBack() }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { dBorrar = false }) { Text("Cancelar") } },
        )
    }
}

private fun nombreModo(m: Modo) = when (m) {
    Modo.MANGA -> "Manga"
    Modo.COMIC -> "Cómic"
    Modo.VERTICAL -> "Vertical"
}

@Composable
private fun Accion(icon: ImageVector, texto: String, activa: Boolean, acento: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.pressable(onClick).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = if (activa) acento else LectorColors.Muted, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(6.dp))
        LText(texto, LectorType.Label, color = if (activa) acento else LectorColors.Muted, maxLines = 1)
    }
}

@Composable
private fun DialogoCategoriasComic(comic: Comic, almacen: Almacen, alCerrar: () -> Unit) {
    val todas = remember { almacen.categorias() }
    var marcadas by remember { mutableStateOf(almacen.asignaciones()[comic.id].orEmpty()) }
    DialogoAlerta(
        onDismissRequest = alCerrar,
        title = { Text("Categorías") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (todas.isEmpty()) Text("Crea categorías en Más → Categorías.")
                todas.forEach { c: Categoria ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CasillaShiori(checked = c.id in marcadas, onCheckedChange = {
                            marcadas = if (it) marcadas + c.id else marcadas - c.id
                        })
                        Text(c.nombre)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { almacen.asignarCategorias(comic.id, marcadas); alCerrar() }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

// Intenta adivinar el número de volumen o capítulo a partir del título ("Vol. 3", "Cap 12"...).
private fun numeroDeTitulo(titulo: String): Int? {
    val conPrefijo = Regex("(?i)(?:vol(?:umen|ume)?|cap(?:[ií]tulo)?|ch(?:apter)?|[vc#])[ .]*0*(\\d+)").find(titulo)
    if (conPrefijo != null) return conPrefijo.groupValues[1].toIntOrNull()
    return Regex("(\\d+)").findAll(titulo).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
}

/**
 * Vincular un cómic con una serie de AniList (mismo comportamiento que el diálogo de la biblioteca). En un manga de una
 * fuente [leidoHasta] es el capítulo por el que vas (en línea, ultimaPagina son los capítulos leídos).
 */
@Composable
fun DialogoSeguimientoComic(comic: Comic, almacen: Almacen, leidoHasta: Int = comic.ultimaPagina, alCerrar: () -> Unit) {
    val ambito = rememberCoroutineScope()
    val vinculoInicial = remember(comic.id) { almacen.seguimientoDe(comic.id) }
    var elegido by remember(comic.id) { mutableStateOf(vinculoInicial?.let { it.mediaId to it.titulo }) }
    var porVolumenes by remember(comic.id) { mutableStateOf(vinculoInicial?.volumenes ?: !comic.enLinea) }
    var numero by remember(comic.id) {
        mutableStateOf((vinculoInicial?.numero ?: if (comic.enLinea) leidoHasta else numeroDeTitulo(comic.titulo))?.toString() ?: "")
    }
    var busqueda by remember(comic.id) { mutableStateOf(comic.titulo) }
    var resultados by remember(comic.id) { mutableStateOf<List<ResultadoAnilist>?>(null) }
    var cargando by remember(comic.id) { mutableStateOf(false) }
    var error by remember(comic.id) { mutableStateOf<String?>(null) }
    fun buscar() {
        if (busqueda.isBlank() || cargando) return
        cargando = true; error = null; resultados = null
        ambito.launch {
            withContext(Dispatchers.IO) { runCatching { Anilist.buscar(busqueda.trim()) } }
                .onSuccess { resultados = it }
                .onFailure { error = "No se pudo buscar. Revisa tu conexión y prueba otra vez." }
            cargando = false
        }
    }

    DialogoAlerta(
        onDismissRequest = alCerrar,
        title = { Text("Seguimiento") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val serie = elegido
                if (serie != null) {
                    Text("Serie en AniList")
                    Text(serie.second)
                    TextButton(onClick = { elegido = null }) { Text("Cambiar serie") }
                    Text(if (comic.enLinea) "Contar por…" else "Este archivo es un…")
                    FilaOpcion(etiqueta = if (comic.enLinea) "Volúmenes (no avanza al leer)" else "Volumen", marcada = porVolumenes) { porVolumenes = true }
                    FilaOpcion(etiqueta = if (comic.enLinea) "Capítulos" else "Capítulo", marcada = !porVolumenes) { porVolumenes = false }
                    CampoTextoShiori(
                        value = numero, onValueChange = { numero = it.filter { c -> c.isDigit() }.take(5) },
                        singleLine = true, label = { Text(if (!comic.enLinea) "Número" else if (porVolumenes) "Volumen por el que vas" else "Capítulo por el que vas") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    if (almacen.anilistToken == null) {
                        Text("Aún no has iniciado sesión: Más → Ajustes → Seguimiento.", color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    CampoTextoShiori(
                        value = busqueda, onValueChange = { busqueda = it },
                        singleLine = true, label = { Text("Buscar en AniList") },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { buscar() }),
                    )
                    TextButton(enabled = busqueda.isNotBlank() && !cargando, onClick = { buscar() }) { Text(if (cargando) "Buscando…" else "Buscar") }
                    if (cargando) IndicadorCarga(Modifier.padding(8.dp), estado = null)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (resultados?.isEmpty() == true) Text("No apareció. Prueba con otro título.", color = LectorColors.Muted)
                    resultados?.forEach { r ->
                        TextButton(onClick = { elegido = r.id to r.titulo }) {
                            Text(r.titulo + (r.formato?.let { " · $it" } ?: ""))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = elegido != null && numero.isNotEmpty(),
                onClick = {
                    val serie = elegido
                    val n = numero.toIntOrNull()
                    if (serie != null && n != null) {
                        almacen.guardarSeguimiento(comic.id, Seguimiento(serie.first, serie.second, porVolumenes, n))
                        if (comic.enLinea && n > 0 || comic.ultimaPagina >= comic.paginas - 1) {
                            almacen.marcarSincronizacion(comic.id, true)
                            ambito.launch { withContext(Dispatchers.IO) { almacen.sincronizarAnilist(comic.id) } }
                        }
                        alCerrar()
                    }
                },
            ) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (vinculoInicial != null) {
                    TextButton(onClick = { almacen.guardarSeguimiento(comic.id, null); alCerrar() }) { Text("Desvincular") }
                }
                TextButton(onClick = alCerrar) { Text("Cancelar") }
            }
        },
    )
}
