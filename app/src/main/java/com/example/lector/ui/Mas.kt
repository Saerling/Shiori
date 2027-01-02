package com.example.lector.ui

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.lector.ui.Icons
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.Descargas
import com.example.lector.ext.ExtManager

/** Páginas que se abren encima de las pestañas (con animación de deslizamiento). */
enum class Ruta {
    Categorias, Estadisticas, Datos, Ajustes, Apariencia, AjBiblioteca, AjSeguimiento,
    AjVisor, AjDescargas, AjExplorar, AjSeguridad, AjAvanzado, AcercaDe, Replay, Webdav,
    Descargas, BusquedaGlobal, MigrarSerie, MigracionesRecientes,
    // Explorar / extensiones
    VistaBiblioteca, ListadosExt, ExtDetalle, FuenteDetalle,
    // Ficha de un manga de una fuente + lector online
    Ficha, LeerOnline,
    // WebView de una web (p. ej. de una extensión antes de instalarla)
    Web,
}

fun Ruta.padre(): Ruta? = when (this) {
    Ruta.Apariencia, Ruta.AjBiblioteca, Ruta.AjSeguimiento, Ruta.AjVisor, Ruta.AjDescargas, Ruta.AjExplorar,
    Ruta.AjSeguridad, Ruta.AjAvanzado, Ruta.AcercaDe -> Ruta.Ajustes
    Ruta.Replay -> Ruta.Estadisticas
    Ruta.Webdav -> Ruta.Datos
    Ruta.Ficha -> Ruta.FuenteDetalle
    Ruta.LeerOnline -> Ruta.Ficha
    else -> null
}

/** Pestaña "Más": todo lo que no cabe en la barra, igual que en Komikku. */
@Composable
fun MasScreen(almacen: Almacen, onRuta: (Ruta) -> Unit, onAdd: () -> Unit, onAddFolder: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Descargas.cargar(ctx) }
    val acento = MaterialTheme.colorScheme.primary
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().fondoPestana()) {
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 110.dp)
    ) {
        Row(Modifier.pieza(0).anchoLectura().fillMaxWidth().bajoLaHora().padding(start = MargenLateral, end = 16.dp, top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            LText("Más", LectorType.Display, modifier = Modifier.weight(1f))
            IconoOrbitas(Modifier.size(52.dp), 52.dp, anillos = false)
        }
        ColumnaPiezas(Modifier.anchoLectura(), desde = 1) {
        var i = 2
        GrupoMas("Lectura", Modifier.entrada(i++))
        ListaFilas {
        BurbujaMas(
            Trazos.Ojo, "Modo incógnito", "No se anota lo que lees",
            Modifier.entrada(i++), destacado = almacen.incognito, onClick = { almacen.incognito = !almacen.incognito },
        ) { Interruptor(almacen.incognito, { almacen.incognito = it }) }
        run {
            // «Downloaded only» de Mihon: la biblioteca muestra solo lo que tiene capítulos descargados.
            val solo = almacen.fDescargados == com.example.lector.Tri.INCLUIR
            fun cambiar(v: Boolean) { almacen.fDescargados = if (v) com.example.lector.Tri.INCLUIR else com.example.lector.Tri.IGNORAR }
            BurbujaMas(
                Iconos.Descargar, "Solo descargados", "Lo que puedes leer sin conexión",
                Modifier.entrada(i++), destacado = solo, onClick = { cambiar(!solo) },
            ) { Interruptor(solo, { cambiar(it) }) }
        }
        run {
            val sfw = com.example.lector.ModoContenido.modo == com.example.lector.ModoContenido.Modo.SFW
            val nsfw = com.example.lector.ModoContenido.modo == com.example.lector.ModoContenido.Modo.NSFW
            BurbujaMas(
                Trazos.OjoNo, "Modo SFW", "Oculta todo lo +18",
                Modifier.entrada(i++), destacado = sfw, onClick = { com.example.lector.ModoContenido.fijar(if (sfw) com.example.lector.ModoContenido.Modo.NORMAL else com.example.lector.ModoContenido.Modo.SFW) },
            ) { Interruptor(sfw, { com.example.lector.ModoContenido.fijar(if (it) com.example.lector.ModoContenido.Modo.SFW else com.example.lector.ModoContenido.Modo.NORMAL) }) }
            BurbujaMas(
                Icons.Rounded.Warning, "Modo NSFW", "Muestra solo lo +18",
                Modifier.entrada(i++), destacado = nsfw, onClick = { com.example.lector.ModoContenido.fijar(if (nsfw) com.example.lector.ModoContenido.Modo.NORMAL else com.example.lector.ModoContenido.Modo.NSFW) },
            ) { Interruptor(nsfw, { com.example.lector.ModoContenido.fijar(if (it) com.example.lector.ModoContenido.Modo.NSFW else com.example.lector.ModoContenido.Modo.NORMAL) }) }
        }
        }

        GrupoMas("Añadir", Modifier.entrada(i++))
        ListaFilas {
        BurbujaMas(Icons.Rounded.Add, "Añadir cómic", ".cbz, .zip o .pdf", Modifier.entrada(i++), onClick = onAdd)
        BurbujaMas(Trazos.CarpetaMas, "Añadir carpeta", "Imágenes o capítulos", Modifier.entrada(i++), onClick = onAddFolder)
        }

        GrupoMas("Biblioteca", Modifier.entrada(i++))
        ListaFilas {
        val pendientes = Descargas.pendientes
        val fallidas = Descargas.fallidas
        BurbujaMas(
            Iconos.Descargar, "Cola de descargas",
            when {
                pendientes == 0 && fallidas == 0 -> "Sin descargas pendientes"
                else -> listOfNotNull(
                    if (Descargas.pausado && pendientes > 0) "En pausa" else null,
                    if (fallidas > 0) "$fallidas con error" else null,
                    if (pendientes > 0) plural(pendientes, "pendiente", "pendientes") else null,
                ).joinToString(" · ")
            },
            Modifier.entrada(i++), destacado = pendientes > 0 && !Descargas.pausado,
            onClick = { onRuta(Ruta.Descargas) },
        )
        BurbujaMas(Trazos.Lista, "Categorías", null, Modifier.entrada(i++), onClick = { onRuta(Ruta.Categorias) })
        BurbujaMas(Trazos.Barras, "Estadísticas", "Tu racha y lo que más leíste", Modifier.entrada(i++), onClick = { onRuta(Ruta.Estadisticas) })
        BurbujaMas(Trazos.Mover, "Migraciones recientes", null, Modifier.entrada(i++), onClick = { onRuta(Ruta.MigracionesRecientes) })
        BurbujaMas(Trazos.Caja, "Datos y almacenamiento", null, Modifier.entrada(i++), onClick = { onRuta(Ruta.Datos) })
        }

        GrupoMas("App", Modifier.entrada(i++))
        ListaFilas {
        // Biblioteca de animaciones: Command Menu (blocks.so) para saltar a cualquier pantalla escribiendo.
        BurbujaMas(Icons.Rounded.Settings, "Ajustes", null, Modifier.entrada(i++), onClick = { onRuta(Ruta.Ajustes) })
        BurbujaMas(Trazos.Info, "Acerca de", null, Modifier.entrada(i), onClick = { onRuta(Ruta.AcercaDe) })
        }
    } }
    VeloEstado({ scroll.value.toFloat() })
    }
}

@Composable
private fun GrupoMas(titulo: String, modifier: Modifier) {
    Box(modifier) { TituloSeccion(titulo) }
}

/** Burbuja de apartado (como la raíz de Ajustes): 64 dp+, esquinas de 22 dp, icono en círculo tonal de acento. */
@Composable
private fun BurbujaMas(
    icono: ImageVector, titulo: String, detalle: String?, modifier: Modifier,
    destacado: Boolean = false, onClick: () -> Unit,
    final: (@Composable () -> Unit)? = null,
) {
    Box(modifier) { FilaSilencio(icono, titulo, detalle, onClick, final) }
}

private fun duracion(ms: Long): String {
    val min = ms / 60_000
    return when {
        min < 1 -> "menos de 1 min"
        min < 60 -> "$min min"
        else -> "${min / 60} h ${min % 60} min"
    }
}

/** Estadísticas (como la pantalla de Komikku): biblioteca, capítulos, tiempo de lectura, seguimiento y fuentes. */
@Composable
fun EstadisticasScreen(comics: List<Comic>, almacen: Almacen, ext: ExtManager, onReplay: () -> Unit = {}, onManga: (Long, String, String, String?) -> Unit = { _, _, _, _ -> }, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val enLinea = comics.count { it.enLinea }
    val terminados = comics.count { it.terminado() }
    // Los tres grupos suman el total: abierto alguna vez y sin terminar cuenta como en curso.
    val enCurso = comics.count { !it.terminado() && (it.enCurso() || it.leido > 0L) }
    val sinEmpezar = comics.size - terminados - enCurso
    val capsTotales = comics.filter { it.enLinea }.sumOf { it.paginas }
    val sinLeer = comics.filter { it.enLinea }.sumOf { it.sinLeer }
    val paginasLocales = comics.filter { it.leido > 0 && !it.enLinea }.sumOf { it.ultimaPagina + 1 }
    val seguidos = remember(almacen.version) { almacen.idsConSeguimiento().count { id -> comics.any { it.id == id } } }
    // Mide cada archivo de la carpeta: fuera del hilo principal.
    val descargas by produceState<Pair<Int, Long>?>(null, almacen.version) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { almacen.totalDescargas() to almacen.bytesDescargas() }
    }
    val porFuente = remember(comics, ext.fuentes, ext.nombres.version) {
        comics.filter { it.enLinea }.groupingBy { it.fuenteId }.eachCount().entries.sortedByDescending { it.value }.take(6)
            .map { (id, n) -> ext.nombreDe(id) to n }
    }
    LaunchedEffect(Unit) { com.example.lector.herramientas.ReplayRegistro.iniciar(ctx, almacen) }
    val resumen by produceState<com.example.lector.herramientas.ResumenReplay?>(null, almacen.historialLinea) {
        value = com.example.lector.herramientas.ReplayEstadisticas.resumen(almacen, com.example.lector.herramientas.ReplayPeriodo.SIEMPRE)
    }
    val desde = resumen?.desde?.let { d ->
        "Desde " + d.format(java.time.format.DateTimeFormatter.ofPattern(if (d.year == java.time.LocalDate.now().year || d.isAfter(java.time.LocalDate.now().minusMonths(11))) "MMMM" else "MMMM 'de' yyyy", java.util.Locale("es")))
    }
    PaginaAjustes("Estadísticas", onBack, sub = desde ?: "Lo que llevas leído") {
        Row(Modifier.padding(horizontal = MargenLateral), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TarjetaDato("Capítulos", "${ext.totalLeidos}", Modifier.weight(1f).entrada(0))
            val min = almacen.tiempoLectura / 60_000
            TarjetaDato(if (min < 60) "Minutos" else "Horas", "${if (min < 60) min else min / 60}", Modifier.weight(1f).entrada(1))
            val racha = resumen?.rachaActual ?: 0
            TarjetaDato("Racha", "$racha", Modifier.weight(1f).entrada(2), if (racha == 1) "día" else "días")
        }
        val tops = resumen?.mangas.orEmpty().take(5)
        if (tops.isNotEmpty()) {
            TituloSeccionS("Lo que más leíste")
            tops.forEachIndexed { k, m ->
                val comic = remember(comics, m) { comics.firstOrNull { it.fuenteId == m.fuenteId && it.urlManga == m.urlManga } }
                val forma = formaPortada(0.8f)
                FilaPortada(
                    m.titulo, plural(m.caps, "capítulo", "capítulos"), onClick = { onManga(m.fuenteId, m.urlManga, m.titulo, m.portadaUrl) }, regla = false,
                    subtitleColor = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = MargenLateral).then(if (k > 0) Modifier.rayaArriba() else Modifier),
                    cover = {
                        if (comic != null) ComicCover(comic, almacen, Modifier.size(TamPortadaFila), forma)
                        else ImagenRemota(m.portadaUrl, Modifier.size(TamPortadaFila).clip(forma), rememberCabeceras(m.fuenteId), fuenteId = m.fuenteId)
                    },
                )
            }
        }
        TituloSeccionS("Curiosidades")
        ListaFilas {
            resumen?.horaPico?.let { h ->
                FilaSilencio(
                    if (h in 6..18) Trazos.Sol else Trazos.Luna,
                    "Lees más " + when (h) { in 5..11 -> "por la mañana"; in 12..18 -> "por la tarde"; in 19..23 -> "de noche"; else -> "de madrugada" },
                    "Hacia las " + java.time.LocalTime.of(h, 0).format(java.time.format.DateTimeFormatter.ofPattern("h a", java.util.Locale("es", "CO"))), null,
                )
            }
            resumen?.diaMasActivo?.let { d ->
                FilaSilencio(Trazos.Fuego, "Tu mejor día", d.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", java.util.Locale("es"))).replaceFirstChar { it.uppercase() } + ", " + plural(resumen?.diaMasActivoCaps ?: 0, "capítulo", "capítulos"), null)
            }
            FilaAjuste(Trazos.Brillos, "Replay", "Tu lectura por mes, año o siempre", onClick = onReplay)
        }
        // Esta semana: capítulos por día en barras que crecen con rebote (hoy resaltado).
        val semanaDias = rememberLecturasPorDia(comics, 7)
        val letras = remember {
            val n = listOf("D", "L", "M", "X", "J", "V", "S")
            (6 downTo 0).map { atras -> java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -atras) }.get(java.util.Calendar.DAY_OF_WEEK).let { n[it - 1] } }
        }
        TituloSeccionS("Esta semana")
        BarrasCrecientes((6 downTo 0).map { semanaDias[it].toFloat() }, letras, Modifier.padding(horizontal = MargenLateral).entrada(0))
        Spacer(Modifier.height(10.dp))
        MapaLectura(almacen, comics, semanas = 26)
        TituloSeccionS("Biblioteca")
        // Anillo de la biblioteca (terminados, en curso y sin empezar) que se dibuja al entrar.
        AnilloBiblioteca(terminados, enCurso, sinEmpezar, comics.size)
        ListaFilas {
            FilaDato("De fuentes en línea", "$enLinea"); FilaDato("Cómics locales", "${comics.size - enLinea}")
            FilaDato("Categorías", "${almacen.categorias().size}"); FilaDato("Con seguimiento", "$seguidos")
        }
        TituloSeccionS("Capítulos")
        ListaFilas {
            FilaDato("Leídos", "${ext.totalLeidos}"); FilaDato("Sin leer", "$sinLeer"); FilaDato("En total", "$capsTotales")
            FilaDato("Descargados", descargas?.let { "${it.first}, ${Formatter.formatShortFileSize(ctx, it.second)}" } ?: "…")
            FilaDato("Tiempo leyendo", duracion(almacen.tiempoLectura)); FilaDato("Páginas de cómics locales", "$paginasLocales")
        }
        if (porFuente.isNotEmpty()) {
            TituloSeccionS("Fuentes más usadas")
            ListaFilas { porFuente.forEach { (nombre, n) -> FilaDato(nombre, "$n") } }
        }
    }
}

/** Una cifra en su fila: el nombre y, al final, cuánto. */
@Composable
private fun FilaDato(nombre: String, valor: String) = FilaSilencio(null, nombre, null, null, final = { LText(valor, EstiloFilaTitulo.copy(fontWeight = FontWeight.Normal), color = LectorColors.Muted, maxLines = 1) })

/** Anillo con tres arcos que se dibujan al entrar (muelle) y el total contando en el centro. */
@Composable
private fun AnilloBiblioteca(terminados: Int, enCurso: Int, sinEmpezar: Int, total: Int) {
    val acento = MaterialTheme.colorScheme.primary
    val colores = listOf(acento, acento.copy(alpha = 0.55f), LectorColors.Muted.copy(alpha = 0.45f))
    val valores = listOf(terminados, enCurso, sinEmpezar)
    val suma = valores.sum().coerceAtLeast(1)
    var listo by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { listo = true }
    val p by androidx.compose.animation.core.animateFloatAsState(
        if (listo) 1f else 0f,
        if (Mov.reducido) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(0.85f, 60f), label = "anillo",
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).entrada(0), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(150.dp), Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize().then(Modifier.rotate(-90f + (1f - p) * -40f))) {
                val grosor = 16.dp.toPx()
                // Las puntas redondas sobresalen casi 7° por lado: el hueco las separa y hasta el grupo más pequeño se ve.
                val grupos = valores.count { it > 0 }
                val hueco = if (grupos > 1) 16f else 0f
                var inicio = hueco / 2
                drawArc(LectorColors.PillFill, 0f, 360f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(grosor),
                    topLeft = androidx.compose.ui.geometry.Offset(grosor / 2, grosor / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - grosor, size.height - grosor))
                valores.forEachIndexed { i, v ->
                    val barrido = if (v > 0) (v.toFloat() / suma * (360f - hueco * grupos)).coerceAtLeast(1f) * p else 0f
                    if (barrido > 0f) drawArc(
                        colores[i], inicio, barrido, false,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(grosor, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                        topLeft = androidx.compose.ui.geometry.Offset(grosor / 2, grosor / 2),
                        size = androidx.compose.ui.geometry.Size(size.width - grosor, size.height - grosor),
                    )
                    if (v > 0) inicio += barrido + hueco * p
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LText("${(total * p).toInt()}", LectorType.Display.copy(fontSize = 32.sp))
                LText("mangas", LectorType.Label, color = LectorColors.Muted)
            }
        }
        Spacer(Modifier.width(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Terminados", "En curso", "Sin empezar").forEachIndexed { i, t ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.entrada(i + 1)) {
                    Box(Modifier.size(12.dp).clip(SuaveShape(4.dp)).background(colores[i]))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        LText(t, LectorType.Label, color = LectorColors.Muted)
                        LText("${valores[i]}", LectorType.Section.copy(fontSize = 18.sp))
                    }
                }
            }
        }
    }
}
