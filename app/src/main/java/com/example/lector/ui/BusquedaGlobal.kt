package com.example.lector.ui

import kotlinx.coroutines.async
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.asCoroutineDispatcher
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import com.example.lector.Almacen
import com.example.lector.ext.ExtManager
import com.example.lector.ext.FuenteUI
import com.example.lector.ext.MangaFuente
import com.example.lector.ext.Motor
import com.example.lector.ext.bandera
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import androidx.lifecycle.withStarted

internal sealed interface EstadoBusqueda {
    object Cargando : EstadoBusqueda
    data class Hecho(val mangas: List<MangaFuente>) : EstadoBusqueda
    /** [omitida]: no se buscó en ella porque cerró la app en una búsqueda anterior; se puede volver a incluir. */
    data class Fallo(val motivo: String, val omitida: Boolean = false) : EstadoBusqueda
}

/**
 * Búsqueda global (como la de Komikku): busca el mismo texto en todas tus fuentes a la vez (o solo en las ancladas)
 * y enseña una fila de resultados por fuente. Mantener pulsada una portada la añade a la biblioteca.
 */
@Composable
fun BusquedaGlobalScreen(
    ext: ExtManager,
    almacen: Almacen,
    consultaInicial: String,
    onManga: (FuenteUI, MangaFuente) -> Unit,
    /** Con una ficha encima la búsqueda se queda como está, pero no empieza más fuentes hasta que vuelvas. */
    tapada: Boolean = false,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val motor = Motor.actual
    var consulta by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(consultaInicial, TextRange(consultaInicial.length)))
    }
    var enviada by rememberSaveable { mutableStateOf(consultaInicial) }
    var soloConResultados by remember { mutableStateOf(false) }
    val fuentes = remember(ext.fuentes, almacen.globalSoloAncladas, ext.idiomas, ext.mostrarNsfw, com.example.lector.ModoContenido.modo, ext.desactivadas) {
        ext.fuentes.filter {
            com.example.lector.ModoContenido.verNsfw(it.nsfw, ext.mostrarNsfw) && it.lang in ext.idiomas && ext.activa(it.id) &&
                (!almacen.globalSoloAncladas || it.id.toString() in ext.fijadas)
        }.sortedWith(compareBy({ it.id.toString() !in ext.fijadas }, { it.nombre.lowercase() }))
    }
    val enBiblioteca = remember(almacen.version) { almacen.clavesEnLinea() }

    val listState = rememberLazyListState()
    var intento by remember { mutableIntStateOf(0) }
    val resultados = rememberResultadosGlobales(fuentes, enviada, intento, pausada = tapada) { if (soloConResultados) 0 else (listState.firstVisibleItemIndex - 1).coerceAtLeast(0) }
    val terminadas by remember(fuentes) { derivedStateOf { resultados.values.count { it !is EstadoBusqueda.Cargando } } }
    val visibles by remember(fuentes) { derivedStateOf { conResultados(fuentes, resultados, soloConResultados) } }

    // Como OnlineSearchResult : la lista pasa por debajo de la barra de cristal y el título grande se pliega.
    val focusManager = LocalFocusManager.current
    val collapse = rememberCollapseProgress(listState)
    val progressProvider = remember(collapse) { { collapse.value } }
    val recientesFx = true
    LaunchedEffect(Unit) { BusquedasRecientes.iniciar(ctx) }
    val enviar: (String) -> Unit = { texto -> enviada = texto.trim(); CacheBusquedas.olvidarFallos(); intento++; focusManager.clearFocus(); if (recientesFx) BusquedasRecientes.anotar(texto) }
    val alto = altoCabeceraBusqueda(withTitle = true, extra = 50.dp, titleBlockHeight = AltoBloqueTitulo)
    val abajo = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().fondoPantalla()) {
        Box(
            Modifier.fillMaxSize()
        ) {
            when {
                motor == null -> MensajeVacio("El motor de fuentes no está disponible.", modifier = Modifier.padding(top = alto))
                fuentes.isEmpty() -> MensajeVacio(
                    "No hay fuentes. Instala una extensión y pulsa «Confiar» (o desactiva «Solo ancladas»).",
                    modifier = Modifier.padding(top = alto),
                )
                enviada.isBlank() && recientesFx -> ChipsRecientes(
                    { q -> consulta = TextFieldValue(q, TextRange(q.length)); enviar(q) }, Modifier.padding(top = alto),
                )
                enviada.isBlank() -> MensajeVacio("Escribe un título y pulsa buscar.", modifier = Modifier.padding(top = alto))
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = alto, bottom = abajo + 40.dp),
                ) {
                    if (terminadas < fuentes.size) item(key = "progreso", contentType = "progreso") {
                        ProgresoGlobal(terminadas, fuentes.size, quieto = tapada)
                    }
                    items(visibles, key = { it.id }, contentType = { "fuente" }) { f ->
                        val e = resultados[f.id] ?: EstadoBusqueda.Cargando
                        FilaResultados(f, e, enBiblioteca, onManga = { m -> onManga(f, m) }) { m -> alternarEnBiblioteca(ctx, almacen, f, m) }
                    }
                }
            }
        }

        CabeceraBusqueda(
            progressProvider = progressProvider,
            title = "Búsqueda global",
            subtitle = "${fuentes.size} fuentes",
            titleBlockHeight = AltoBloqueTitulo,
            trailing = {
                BotonAvatar(Icons.Rounded.Search, "Buscar", onClick = { Tacto.tic(); enviar(consulta.text) })
            },
            below = {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = MargenLateral),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChipCategoria("Con resultados", soloConResultados) { Tacto.tic(); soloConResultados = !soloConResultados }
                    ChipCategoria(if (almacen.globalSoloAncladas) "Solo ancladas" else "Todas las fuentes", almacen.globalSoloAncladas) {
                        Tacto.tic()
                        almacen.globalSoloAncladas = !almacen.globalSoloAncladas
                    }
                }
            },
        ) {
            CampoBuscar(
                value = consulta,
                onValueChange = { consulta = it },
                onSearch = enviar,
                placeholder = "Buscar en todas las fuentes",
                leading = { GlifoCampo(Icons.Rounded.ArrowBack, "Atrás", onBack) },
                trailing = if (consulta.text.isNotEmpty()) {
                    { GlifoCampo(Icons.Rounded.Close, "Borrar") { consulta = TextFieldValue("") } }
                } else {
                    null
                },
            )
        }
    }
}

/** Progreso de la búsqueda: los tres puntos , el recuento y una línea fina que avanza con muelle. */
@Composable
private fun ProgresoGlobal(terminadas: Int, total: Int, quieto: Boolean = false) {
    val fr by androidx.compose.animation.core.animateFloatAsState(
        if (total == 0) 0f else terminadas.toFloat() / total,
        // Con muchas fuentes cada paso son un par de píxeles: animarlo tenía la pantalla redibujándose toda la búsqueda.
        if (total > MUCHAS) androidx.compose.animation.core.snap() else if (Mov.reducido) androidx.compose.animation.core.tween(100) else Muelles.espacial(), label = "progresoGlobal",
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = MargenLateral).padding(bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Con cientos de fuentes esto dura minutos: los puntos avanzan con cada fuente que contesta, sin redibujar la pantalla
            // treinta veces por segundo solo para ellos.
            PuntosCarga(paso = terminadas.takeIf { total > MUCHAS || quieto })
            Spacer(Modifier.width(12.dp))
            Text(
                "Buscando · $terminadas de $total fuentes",
                style = TipoBase.bodySmall.copy(fontSize = 12.sp),
                color = Tonos.Secundario, maxLines = 1,
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).clip(CircleShape).background(Tonos.Linea)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fr.coerceIn(0.02f, 1f)).clip(CircleShape).background(Tonos.Primario))
        }
    }
}

// Grupo de hilos solo para la búsqueda global: 5 fuentes a la vez, como Komikku (SearchScreenModel), más 2 para las webs que
// piden la verificación de Cloudflare.
private const val A_LA_VEZ = 5
private const val VERIFICANDO = 2
/** Desde cuántas fuentes la búsqueda dura lo bastante como para no animar nada mientras tanto. */
internal const val MUCHAS = 40
private val hilosBusqueda = java.util.concurrent.Executors.newFixedThreadPool(A_LA_VEZ + VERIFICANDO).asCoroutineDispatcher()

/**
 * Fuentes que estaban buscando cuando la app se cerró (p. ej. una extensión que agota la memoria): se anotan antes de
 * buscar y se quitan al terminar; lo que queda anotado al volver a abrir la app se omite en las búsquedas globales.
 */
internal object FuentesOmitidas {
    private var prefs: android.content.SharedPreferences? = null
    // Con cuenta: al cambiar el texto, la búsqueda vieja de una fuente termina cuando la nueva ya empezó.
    private val activas = HashMap<Long, Int>()
    var omitidas by mutableStateOf(emptySet<Long>()); private set

    fun iniciar(ctx: android.content.Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences("busqueda_global", android.content.Context.MODE_PRIVATE).also { prefs = it }
        // Las que cerraron la app antes de la 0.88 vuelven a buscarse: desde esa versión el freno de memoria sí las corta.
        val freno = p.getBoolean("freno_088", false)
        val arch = java.io.File(ctx.filesDir, "busqueda_activas").also { archivo = it }
        val enMarcha = runCatching { arch.readText().split(',').filter { it.isNotBlank() } }.getOrDefault(emptyList())
        val antes = if (!freno) emptySet() else p.getStringSet("omitidas", null).orEmpty() + p.getStringSet("activas", null).orEmpty() + enMarcha
        runCatching { arch.delete() }
        omitidas = antes.mapNotNull { it.toLongOrNull() }.toSet()
        p.edit().putStringSet("omitidas", omitidas.map { "$it" }.toSet()).remove("activas").putBoolean("freno_088", true).commit()
    }
    // En un archivo suelto y sin forzar el disco: si la app se cierra de golpe, el sistema lo escribe igual. Antes eran dos
    // escrituras forzadas por fuente.
    private var archivo: java.io.File? = null
    private fun guardarActivas() { runCatching { archivo?.writeText(activas.keys.joinToString(",")) } }
    @Synchronized fun empieza(id: Long) { activas[id] = (activas[id] ?: 0) + 1; guardarActivas() }
    @Synchronized fun termina(id: Long) {
        val quedan = (activas[id] ?: 1) - 1
        if (quedan > 0) activas[id] = quedan else activas.remove(id)
        guardarActivas()
    }
    fun incluir(id: Long) { omitidas = omitidas - id; prefs?.edit()?.putStringSet("omitidas", omitidas.map { "$it" }.toSet())?.apply() }
    fun restablecer() { omitidas = emptySet(); prefs?.edit()?.remove("omitidas")?.apply() }
}

private val ambitoBusqueda = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + hilosBusqueda)

/**
 * Busca [consulta] en todas las [fuentes] y devuelve el estado de cada una por id. Vuelve a buscar si cambia la consulta, la
 * lista de fuentes o [intento].
 *
 * Pensado para cientos de extensiones (~400): van 5 fuentes a la vez, primero las que se están viendo ([primera] es la posición
 * en la lista de la primera a la vista), y con la app en segundo plano no se empieza ninguna más.
 */
@Composable
internal fun rememberResultadosGlobales(
    fuentes: List<FuenteUI>, consulta: String, intento: Int = 0, pausada: Boolean = false, primera: () -> Int = { 0 },
): Map<Long, EstadoBusqueda> {
    val motor = Motor.actual
    val ctx = LocalContext.current
    @Suppress("DEPRECATION") val vida = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    val desde by rememberUpdatedState(primera)
    val pausa by rememberUpdatedState(pausada)
    remember { FuentesOmitidas.iniciar(ctx.applicationContext) }
    val resultados = remember { mutableStateMapOf<Long, EstadoBusqueda>() }
    // Solo cuentan las fuentes que hay, no sus datos: que una corrija su dirección no vuelve a empezar la búsqueda.
    val ids = remember(fuentes) { fuentes.map { it.id } }
    LaunchedEffect(consulta, ids, FuentesOmitidas.omitidas, intento) {
        resultados.clear()
        if (consulta.isBlank() || motor == null) return@LaunchedEffect
        val q = consulta.trim()
        val omitidas = if (fuentes.size > 1) FuentesOmitidas.omitidas else emptySet()
        // Lo ya buscado sale al instante de la memoria (también lo que falló hace poco: al volver de una ficha no se repite).
        resultados.putAll(fuentes.map { f ->
            f.id to (CacheBusquedas.leer(f.id, q)
                ?: if (f.id in omitidas) EstadoBusqueda.Fallo("Omitida: cerró la app en una búsqueda anterior. Toca para volver a incluirla.", omitida = true) else EstadoBusqueda.Cargando)
        })
        val pendientes = java.util.BitSet(fuentes.size)
        fuentes.forEachIndexed { i, f -> if (resultados[f.id] is EstadoBusqueda.Cargando) pendientes.set(i) }
        // Los idiomas de una misma extensión van contra la misma web y bajan los mismos índices: de dos en dos.
        val porExtension = HashMap<String, Int>()
        fun siguiente(): FuenteUI? {
            fun buscar(de: Int, a: Int): Int {
                var i = pendientes.nextSetBit(de)
                while (i in 0 until a) {
                    if ((porExtension[fuentes[i].pkg] ?: 0) < 2) return i
                    i = pendientes.nextSetBit(i + 1)
                }
                return -1
            }
            val p = desde().coerceIn(0, fuentes.size)
            val i = buscar(p, fuentes.size).takeIf { it >= 0 } ?: buscar(0, p)
            if (i < 0) return null
            pendientes.clear(i)
            return fuentes[i]
        }
        val porVerificar = kotlinx.coroutines.channels.Channel<FuenteUI>(kotlinx.coroutines.channels.Channel.UNLIMITED)
        val trabajadores = List(A_LA_VEZ) {
            launch {
                while (!pendientes.isEmpty) {
                    vida.withStarted { }
                    if (pausa) androidx.compose.runtime.snapshotFlow { pausa }.first { !it }
                    // Lo que queda es de extensiones que ya tienen dos en marcha: se espera a que acaben.
                    val f = siguiente() ?: run { kotlinx.coroutines.delay(200); null } ?: continue
                    porExtension[f.pkg] = (porExtension[f.pkg] ?: 0) + 1
                    try {
                        val r = buscarEnUna(motor, f, q, verificar = false)
                        if (r == null) porVerificar.trySend(f) else resultados[f.id] = r
                    } finally { porExtension[f.pkg] = (porExtension[f.pkg] ?: 1) - 1 }
                }
            }
        }
        // Las webs que piden la verificación de Cloudflare abren un navegador invisible, lo más caro de una búsqueda: van aparte,
        // de dos en dos, sin quitar el turno a las demás.
        repeat(VERIFICANDO) {
            launch {
                for (f in porVerificar) {
                    vida.withStarted { }
                    if (pausa) androidx.compose.runtime.snapshotFlow { pausa }.first { !it }
                    while ((porExtension[f.pkg] ?: 0) >= 2) kotlinx.coroutines.delay(200)
                    porExtension[f.pkg] = (porExtension[f.pkg] ?: 0) + 1
                    try {
                        resultados[f.id] = buscarEnUna(motor, f, q, verificar = true) ?: EstadoBusqueda.Fallo("La web pide una verificación")
                    } finally { porExtension[f.pkg] = (porExtension[f.pkg] ?: 1) - 1 }
                }
            }
        }
        trabajadores.joinAll()
        porVerificar.close()
    }
    return resultados
}

/** Busca en una fuente, 12 s como mucho (25 si puede pasar la verificación). Devuelve null si su web pide la verificación de Cloudflare y no se permitió hacerla ([verificar]). */
private suspend fun buscarEnUna(motor: com.example.lector.ext.MotorFuentes, f: FuenteUI, q: String, verificar: Boolean): EstadoBusqueda? {
    val masa = com.example.lector.ext.FuentesEnUso.EnMasa(verificar)
    val r = try {
        // En su propio grupo de hilos: una fuente colgada no deja sin hilos al resto de la app.
        // La búsqueda va aparte: si se cuelga, se deja de esperar a los 12 s y no retiene el turno.
        val tarea = ambitoBusqueda.async(com.example.lector.ext.FuentesEnUso.enMasa.asContextElement(masa)) {
            FuentesOmitidas.empieza(f.id)
            try { motor.buscar(f, q, 1).mangas.distinctBy { it.url }.take(20) } finally { FuentesOmitidas.termina(f.id) }
        }
        // Al salir, cambiar el texto o pasar el tiempo se cancela: antes la búsqueda vieja seguía a escondidas y se sumaba
        // a la nueva.
        EstadoBusqueda.Hecho(try { kotlinx.coroutines.withTimeout(if (verificar) 25_000 else 12_000) { tarea.await() } } finally { tarea.cancel() })
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
        EstadoBusqueda.Fallo("Tardó demasiado")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // También los Error de extensiones rotas (NoClassDefFoundError, StackOverflow…): antes cerraban la app.
        EstadoBusqueda.Fallo(e.message ?: e.javaClass.simpleName)
    }
    if (masa.pendiente && !verificar) return null
    CacheBusquedas.guardar(f.id, q, r)
    if (PruebaMemoria.activa) android.util.Log.i("LectorPrueba", "busqueda ${f.lang}: " + when (r) {
        is EstadoBusqueda.Hecho -> "${r.mangas.size} resultados"; is EstadoBusqueda.Fallo -> "FALLO ${r.motivo}"; else -> "?"
    })
    return r
}

/** Las fuentes que se enseñan: todas, o con [solo] nada más las que encontraron algo. */
internal fun conResultados(fuentes: List<FuenteUI>, resultados: Map<Long, EstadoBusqueda>, solo: Boolean): List<FuenteUI> =
    if (!solo) fuentes else fuentes.filter { f -> (resultados[f.id] as? EstadoBusqueda.Hecho)?.mangas?.isNotEmpty() == true }

/** Título reducido a letras y números en minúsculas, para comparar títulos de fuentes distintas. */
internal fun tituloComparable(t: String): String = t.lowercase().filter { it.isLetterOrDigit() }

/**
 * Una fila de la búsqueda global: nombre de la fuente y sus resultados en horizontal (como en Novedades). Con
 * [destacar], los resultados con ese mismo título van primero y llevan la insignia «Mismo título».
 */
@Composable
internal fun FilaResultados(
    f: FuenteUI,
    e: EstadoBusqueda,
    enBiblioteca: Set<String>,
    destacar: String? = null,
    onManga: (MangaFuente) -> Unit,
    onLargo: (MangaFuente) -> Unit,
) {
    val motor = Motor.actual
    val clave = destacar?.let { tituloComparable(it) }
    // Lo normal es que conteste en un momento. La que tarda (o espera su turno) deja de moverse: así no tiene la pantalla
    // redibujándose durante minutos.
    var quieta by remember(f.id) { mutableStateOf(false) }
    LaunchedEffect(f.id, e) { quieta = false; if (e is EstadoBusqueda.Cargando) { kotlinx.coroutines.delay(4_000); quieta = true } }
    val cabeceras = remember(f.id, e is EstadoBusqueda.Hecho) { motor?.cabeceras(f).orEmpty() }
    // Cada fuente es una sección como las de OnlineSearchResult : regla, cabecera grande y el carrusel debajo.
    Column(Modifier.fillMaxWidth().padding(bottom = 22.dp)) {
        Regla()
        Spacer(Modifier.height(18.dp))
        Row(Modifier.padding(horizontal = MargenLateral), verticalAlignment = Alignment.CenterVertically) {
            IconoExt(f.pkg, null, Modifier.size(36.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    f.nombre, style = TipoBase.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                    color = Tonos.Primario, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    bandera(f.lang), style = TipoBase.bodySmall.copy(fontSize = 12.sp),
                    color = Tonos.Secundario, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            when (e) {
                EstadoBusqueda.Cargando -> PuntosCarga(paso = if (quieta) 0 else null)
                is EstadoBusqueda.Hecho -> if (e.mangas.isNotEmpty()) Cuenta(e.mangas.size)
                is EstadoBusqueda.Fallo -> Icon(Icons.Rounded.Warning, null, tint = LectorColors.Error, modifier = Modifier.size(20.dp))
            }
        }
        when (e) {
            EstadoBusqueda.Cargando -> {
                Spacer(Modifier.height(16.dp))
                BonesCarrusel(104.dp, quieta)
            }
            is EstadoBusqueda.Fallo -> Text(
                e.motivo, style = TipoBase.bodySmall.copy(fontSize = 12.sp),
                modifier = (if (e.omitida) Modifier.clickable { FuentesOmitidas.incluir(f.id) } else Modifier)
                    .fillMaxWidth().padding(horizontal = MargenLateral, vertical = 10.dp),
                color = LectorColors.Error, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            is EstadoBusqueda.Hecho -> if (e.mangas.isEmpty()) {
                Text(
                    "Sin resultados", style = TipoBase.bodySmall.copy(fontSize = 12.sp),
                    modifier = Modifier.padding(start = MargenLateral, end = MargenLateral, top = 8.dp),
                    color = Tonos.Secundario,
                )
            } else {
                val lista = remember(e.mangas, clave) { if (clave == null) e.mangas else e.mangas.sortedByDescending { tituloComparable(it.titulo) == clave } }
                Spacer(Modifier.height(16.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = MargenLateral), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(lista, key = { it.url }) { m ->
                        val esta = "${f.id}|${m.url}" in enBiblioteca
                        val igual = clave != null && tituloComparable(m.titulo) == clave
                        Column(Modifier.width(112.dp).origenTransicion().press3D().pressable(onLongClick = { onLargo(m) }) { onManga(m) }) {
                            Box {
                                ImagenRemota(
                                    m.portadaUrl,
                                    Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(FormaPortada).background(Tonos.FilaAlta),
                                    cabeceras, fuenteId = f.id,
                                )
                                if (esta) EnBiblioteca(Modifier.align(Alignment.TopStart).padding(6.dp))
                                else if (igual) Insignia("Mismo título", Modifier.align(Alignment.TopStart).padding(6.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                m.titulo, style = TipoBase.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
                                color = Tonos.Primario, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Insignia pequeña sobre una portada. */
@Composable
internal fun Insignia(texto: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xE6000000)).padding(horizontal = 8.dp, vertical = 3.dp)) {
        LText(texto, LectorType.Label.copy(fontSize = 10.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = Color.White, maxLines = 1)
    }
}

/** Insignia «En biblioteca» sobre una portada de Explorar: píldora de acento con un visto. */
@Composable
fun EnBiblioteca(modifier: Modifier = Modifier) {
    val acento = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val tinta = com.example.lector.textoSobre(acento)
    Row(
        modifier.clip(androidx.compose.foundation.shape.CircleShape).background(acento)
            .padding(start = 5.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Check, null, tint = tinta, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(3.dp))
        LText("En biblioteca", LectorType.Label.copy(fontSize = 10.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = tinta, maxLines = 1)
    }
}

/** Mantener pulsada una portada en Explorar: la añade a la biblioteca (o la quita si ya estaba), como en Komikku. */
fun alternarEnBiblioteca(ctx: android.content.Context, almacen: Almacen, f: FuenteUI, m: MangaFuente) {
    val ya = almacen.comicEnLinea(f.id, m.url)
    if (ya != null) {
        Tacto.confirmar()
        almacen.eliminar(ya.id)
        Avisos.mostrar("Quitado de la biblioteca")
    } else Duplicados.comprobar(almacen, f, m) {
        Tacto.confirmar()
        almacen.anadirEnLinea(f.id, m.url, m.titulo, m.portadaUrl, null, 0, 0)
        Avisos.mostrar("Añadido a la biblioteca")
    }
}

/** Búsquedas recientes en memoria (fuente + texto), 10 minutos: repetir una búsqueda, o volver a ella, es instantáneo. */
internal object CacheBusquedas {
    private class Entrada(val cuando: Long, val estado: EstadoBusqueda)
    // Con 400 extensiones una sola búsqueda pasa de 500 fuentes: con el tope de 400 que había, cada una borraba la anterior antes de
    // usarla y al volver de una ficha se buscaba todo otra vez.
    private val datos = object : LinkedHashMap<String, Entrada>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entrada>?) = size > 2_500
    }

    fun leer(fuente: Long, q: String): EstadoBusqueda? = synchronized(datos) {
        // Lo que falló, 2 minutos: lo justo para no repetirlo al volver de una ficha.
        datos["$fuente|${q.lowercase()}"]?.takeIf { System.currentTimeMillis() - it.cuando < (if (it.estado is EstadoBusqueda.Fallo) 2 else 10) * 60_000 }?.estado
    }

    fun guardar(fuente: Long, q: String, e: EstadoBusqueda) = synchronized(datos) {
        datos["$fuente|${q.lowercase()}"] = Entrada(System.currentTimeMillis(), e)
    }

    /** Al pulsar buscar, las que fallaron se vuelven a intentar. */
    fun olvidarFallos() = synchronized(datos) { datos.values.removeAll { it.estado is EstadoBusqueda.Fallo || System.currentTimeMillis() - it.cuando > 10 * 60_000 } }
}
