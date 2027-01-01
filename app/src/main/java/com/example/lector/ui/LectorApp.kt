package com.example.lector.ui

import kotlinx.coroutines.launch
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.ext.CapituloFuente
import com.example.lector.ext.MangaFuente
import com.example.lector.ext.Motor
import com.example.lector.Notificaciones
import com.example.lector.ext.ExtManager

/**
 * Pantalla principal con el diseño nuevo.
 *  - Pestañas: Inicio, Buscar, Biblioteca, Historial, Más.
 *  - Encima de las pestañas se abren (con animación) la página de un cómic y las páginas de Más/Ajustes.
 * `destino` llega de una notificación (actualizaciones, descargas, extensiones) y se consume al abrirlo.
 */
@Composable
fun Inicio(
    tab: LectorTab,
    onTab: (LectorTab) -> Unit,
    comics: List<Comic>,
    almacen: Almacen,
    alAnadir: () -> Unit,
    alAnadirCarpeta: () -> Unit,
    alAbrir: (Comic) -> Unit,
    alEliminar: (Comic) -> Unit,
    alRecargar: () -> Unit,
    destino: String? = null,
    alConsumirDestino: () -> Unit = {},
    // false mientras se lee un cómic local encima: Inicio sigue vivo pero no debe atender el botón atrás.
    activo: Boolean = true,
) {
    // Los cómics de categorías ocultas no salen en Inicio, Buscar ni Historial.
    // Solo se ven en Biblioteca, manteniendo pulsado su título.
    // Modo SFW/NSFW (Ajustes → Seguridad): se filtra aquí una vez para Inicio, Biblioteca e Historial.
    val comics = androidx.compose.runtime.remember(comics, com.example.lector.ModoContenido.modo, com.example.lector.ext.ExtManager.obtener(androidx.compose.ui.platform.LocalContext.current).fuentes) { com.example.lector.ModoContenido.filtrar(comics) }
    val visibles = almacen.sinOcultos(comics)
    val ultimo = visibles.firstOrNull { it.id == almacen.ultimoAbierto }
    // Último manga en línea que se estaba leyendo (si no está en una categoría oculta).
    val ultimoLinea = remember(almacen.historialLinea, visibles) {
        almacen.historialLinea.firstOrNull()?.takeIf { e ->
            val c = almacen.comicEnLinea(e.fuenteId, e.urlManga)
            c == null || visibles.any { it.id == c.id }
        }
    }

    var ruta by rememberSaveable { mutableStateOf<Ruta?>(null) }
    // Estas se abren desde Más (o una pestaña) o desde Ajustes: atrás vuelve a donde estabas.
    val conOrigen = remember { setOf(Ruta.Datos, Ruta.AcercaDe, Ruta.Categorias, Ruta.Descargas, Ruta.ListadosExt) }
    var origenRuta by rememberSaveable { mutableStateOf<Ruta?>(null) }
    var rutaPrevia by rememberSaveable { mutableStateOf<Ruta?>(null) }
    var webUrl by rememberSaveable { mutableStateOf("") }
    var webTitulo by rememberSaveable { mutableStateOf("") }
    var webDesdeExt by rememberSaveable { mutableStateOf(false) }
    val abrirWeb: (String, String) -> Unit = { u, t -> webDesdeExt = ruta == Ruta.ExtDetalle; webUrl = u; webTitulo = t; ruta = Ruta.Web }
    fun volverDe(r: Ruta?): Ruta? = when (r) {
        null -> null
        in conOrigen -> origenRuta
        Ruta.Web -> if (webDesdeExt) Ruta.ExtDetalle else null
        else -> r.padre()
    }
    var detalleId by rememberSaveable { mutableStateOf<String?>(null) }
    // Explorar / extensiones: gestor único + qué extensión o fuente se está viendo.
    val contexto = LocalContext.current
    // Replay: anota en el teléfono cada capítulo que se abre.
    LaunchedEffect(Unit) { com.example.lector.herramientas.ReplayRegistro.iniciar(contexto, almacen) }
    val ext = remember { ExtManager.obtener(contexto) }
    var extPkg by rememberSaveable { mutableStateOf<String?>(null) }
    var fuenteId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Manga abierto desde una fuente y capítulos que se están leyendo online.
    var mangaSel by rememberSaveable(stateSaver = SaverManga) { mutableStateOf<MangaFuente?>(null) }
    var generoBuscar by remember { mutableStateOf<String?>(null) } // género tocado en una ficha → se busca en su fuente
    var desdeNovedades by rememberSaveable { mutableStateOf(false) } // la ficha se abrió desde Explorar → Novedades
    var capsLectura by remember { mutableStateOf<List<CapituloFuente>>(emptyList()) }
    var capIndice by remember { mutableStateOf(0) }
    var paginaLectura by remember { mutableStateOf(0) }
    // Capítulo y página que hay que abrir al cargar la ficha (cuando se entra desde el historial).
    var reanudar by remember { mutableStateOf<Pair<String, Int>?>(null) }
    // Pantalla a la que vuelve la ficha cuando no se abrió desde la lista de una fuente (p. ej. búsqueda global).
    var vueltaFicha by rememberSaveable { mutableStateOf<Ruta?>(null) }
    // Estado guardado (búsqueda, modo, desplazamiento…) de la búsqueda global y de la lista de cada fuente: al ir a un
    // manga y volver, siguen como estaban en vez de reiniciarse.
    val estadosPantallas = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    // Mangas abiertos uno encima de otro desde una ficha (recomendaciones, «Fuente no disponible»): «atrás» vuelve
    // al anterior en vez de salir de la ficha. Se vacía al salir de la ficha.
    val fichasAnteriores = remember { androidx.compose.runtime.mutableStateListOf<Pair<Long, MangaFuente>>() }
    var consultaGlobal by rememberSaveable { mutableStateOf("") }
    // Con qué clave se guarda la búsqueda global abierta: cada una nueva estrena la suya (si no, salía la anterior).
    var claveGlobal by rememberSaveable { mutableStateOf("global") }
    // Desde dónde se abrió la búsqueda global o un género: «atrás» vuelve a esa ficha (o a esa lista).
    val vueltas = remember { androidx.compose.runtime.mutableStateListOf<Vuelta>() }
    fun guardarVuelta() {
        val r = ruta ?: return
        if (r != Ruta.Ficha && r != Ruta.LeerOnline && r != Ruta.FuenteDetalle) return
        vueltas.add(Vuelta(if (r == Ruta.LeerOnline) Ruta.Ficha else r, fuenteId, mangaSel, desdeNovedades, vueltaFicha, fichasAnteriores.toList(), claveGlobal))
    }
    fun abrirGlobal(q: String) {
        guardarVuelta()
        if (vueltas.none { it.claveGlobal == claveGlobal }) estadosPantallas.removeState(claveGlobal)
        claveGlobal = "global_${System.nanoTime()}"
        consultaGlobal = q; ruta = Ruta.BusquedaGlobal
    }
    /** Atrás desde [r] (el gesto y el botón de la pantalla). */
    fun atrasDe(r: Ruta?) {
        val v = if (r == Ruta.BusquedaGlobal || r == Ruta.FuenteDetalle) vueltas.removeLastOrNull() else null
        if (v == null) { ruta = volverDe(r); return }
        // Solo si debajo queda otra búsqueda: cambiar la clave rehace la que aún se está cerrando.
        if (v.claveGlobal != claveGlobal && v.vueltaFicha == Ruta.BusquedaGlobal) { estadosPantallas.removeState(claveGlobal); claveGlobal = v.claveGlobal }
        else if (v.claveGlobal != claveGlobal && vueltas.none { it.claveGlobal == v.claveGlobal }) estadosPantallas.removeState(v.claveGlobal)
        fuenteId = v.fuenteId; mangaSel = v.manga; desdeNovedades = v.desdeNovedades; vueltaFicha = v.vueltaFicha; reanudar = null
        fichasAnteriores.clear(); fichasAnteriores.addAll(v.anteriores)
        ruta = v.ruta
    }
    // Fichas abiertas con su sitio guardado (se sueltan al salir de ellas).
    val fichasGuardadas = remember { HashSet<String>() }
    LaunchedEffect(ruta) {
        val antes = rutaPrevia
        if (ruta == antes) return@LaunchedEffect
        // Al cerrar una página se olvida su sitio; al abrir otra desde ella, no: atrás la deja como estaba.
        if (antes != null && (ruta == null || volverDe(antes) == ruta)) estadosPantallas.removeState("r_${antes.name}")
        if (ruta == null) {
            Ruta.entries.forEach { estadosPantallas.removeState("r_${it.name}") }
            (vueltas.map { it.claveGlobal } + claveGlobal).forEach { estadosPantallas.removeState(it) }
            vueltas.clear()
        }
        if (ruta in conOrigen && antes?.padre() != ruta) origenRuta = antes?.takeIf { it !in conOrigen && (it == Ruta.Ajustes || it.padre() == Ruta.Ajustes) }
        rutaPrevia = ruta
    }
    var migrarId by rememberSaveable { mutableStateOf<String?>(null) }

    // Solo en la versión debug: «probar:<paquete>» confía en esa extensión y abre el catálogo de su primera fuente.
    // Lo usa la prueba automática en el emulador (.github/workflows/probar.yml).
    var paquetePrueba by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(paquetePrueba) {
        val pkg = paquetePrueba ?: return@LaunchedEffect
        ext.refrescarInstaladas()
        var fuente: com.example.lector.ext.FuenteUI? = null
        repeat(60) {
            if (fuente != null) return@repeat
            ext.instaladas.firstOrNull { it.pkg == pkg }?.let { e -> if (!e.confiable) ext.confiar(e) }
            fuente = ext.fuentes.filter { it.pkg == pkg }.let { l -> l.firstOrNull { it.lang == "es" } ?: l.firstOrNull { it.lang == "en" } ?: l.firstOrNull() }
            if (fuente == null) kotlinx.coroutines.delay(500)
        }
        // El id puede ser provisional hasta que la extensión termina de cargar: se espera a que no cambie.
        repeat(20) {
            kotlinx.coroutines.delay(1000)
            val delPaquete = ext.fuentes.filter { it.pkg == pkg }
            val ahora = delPaquete.firstOrNull { it.nombre == fuente?.nombre && it.lang == fuente?.lang }
                ?: delPaquete.firstOrNull { it.lang == "es" } ?: delPaquete.firstOrNull()
            if (ahora != null) fuente = ahora
        }
        android.util.Log.i("LectorPrueba", "fuente=${fuente?.nombre} id=${fuente?.id}")
        val fp = fuente
        // «|capitulo»: recorre populares → ficha → primer capítulo como lo haría el usuario, sin tocar la pantalla.
        var abrirLector: (() -> Unit)? = null
        if (fp != null && PruebaAuto.probarCapitulo) {
            PruebaAuto.probarCapitulo = false
            val motor = com.example.lector.ext.Motor.actual
            val r = runCatching {
                requireNotNull(motor)
                val m = motor.populares(fp, 1).mangas.first()
                val fi = motor.ficha(fp, m)
                val cap = fi.capitulos.firstOrNull() ?: error("«${m.titulo}» sin capítulos")
                // Como al abrirlo desde Actualizaciones o la cola de descargas: sin memo, recuperado de la ficha guardada.
                val recuperado = com.example.lector.CacheFichas.conMemo(fp.id, m.url, cap.copy(memo = null))
                val n = motor.cantidadPaginas(fp, recuperado)
                // Y lo abre en el lector de verdad (para las capturas del emulador).
                abrirLector = {
                    fuenteId = fp.id; mangaSel = m; desdeNovedades = false
                    capsLectura = fi.capitulos; capIndice = 0; paginaLectura = 0; ruta = Ruta.LeerOnline
                }
                "«${m.titulo}»: ${fi.capitulos.size} caps, memo manga=${fi.memo != null}, memo cap=${cap.memo != null} " +
                    "(guardado=${recuperado.memo != null}); «${cap.nombre}»: $n páginas"
            }
            android.util.Log.i("LectorPrueba", "capitulo ${fp.nombre}: " + r.getOrElse { "ERROR ${it.message ?: it.javaClass.simpleName}" })
        }
        val abrir = abrirLector
        if (abrir != null) abrir() else fuente?.let { fuenteId = it.id; desdeNovedades = false; ruta = Ruta.FuenteDetalle }
    }

    // Manga pedido por una notificación de capítulos nuevos (se abre su ficha más abajo, cuando ya existe abrirDetalle).
    var mangaPedido by remember { mutableStateOf<String?>(null) }
    // Abrir desde una notificación.
    LaunchedEffect(destino) {
        when (destino) {
            Notificaciones.DESTINO_ACTUALIZACIONES -> { ruta = null; detalleId = null; onTab(LectorTab.Updates) }
            Notificaciones.DESTINO_DESCARGAS -> { detalleId = null; ruta = Ruta.Descargas }
            Notificaciones.DESTINO_DATOS -> { detalleId = null; ruta = Ruta.Datos }
            com.example.lector.Atajos.DESTINO_BIBLIOTECA -> { ruta = null; detalleId = null; onTab(LectorTab.Library) }
            com.example.lector.Atajos.DESTINO_HISTORIAL -> { ruta = null; detalleId = null; onTab(LectorTab.History) }
            Notificaciones.DESTINO_EXTENSIONES -> { ruta = null; detalleId = null; onTab(LectorTab.Search) }
            Notificaciones.DESTINO_ERRORES -> { ruta = null; detalleId = null; onTab(LectorTab.Updates) }
            com.example.lector.NuevaVersion.DESTINO -> com.example.lector.NuevaVersion.abrirDesdeNotificacion(contexto)
            com.example.lector.TareaCopia.DESTINO -> {
                com.example.lector.TareaCopia.informeVisto = true
                com.example.lector.TareaCopia.verInforme = com.example.lector.TareaCopia.informe != null
            }
            else -> {
                val depurable = (contexto.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                if (destino?.startsWith(Notificaciones.DESTINO_MANGA) == true) mangaPedido = destino.removePrefix(Notificaciones.DESTINO_MANGA)
                // Prueba del emulador: «probar-ruta:AjBiblioteca» abre esa pantalla de ajustes directamente.
                if (destino?.startsWith("probar-ruta:") == true && depurable) {
                    runCatching { Ruta.valueOf(destino.removePrefix("probar-ruta:")) }.getOrNull()?.let { ruta = it }
                }
                if (destino?.startsWith("probar:") == true && depurable) {
                    paquetePrueba = destino.removePrefix("probar:").substringBefore('|')
                    if (destino.endsWith("|autorec")) PruebaAuto.abrirRecomendacion = true
                    if (destino.endsWith("|capitulo")) PruebaAuto.probarCapitulo = true
                }
                // Capturas del emulador: «probar-pantalla:Library» abre esa pestaña; «probar-pantalla:Ajustes», esa ruta.
                if (destino?.startsWith("probar-pantalla:") == true && depurable) {
                    val n = destino.removePrefix("probar-pantalla:")
                    runCatching { LectorTab.valueOf(n) }.getOrNull()?.let { ruta = null; detalleId = null; onTab(it) }
                        ?: runCatching { Ruta.valueOf(n) }.getOrNull()?.let { ruta = it }
                }
                // Pruebas de las copias en el emulador: restaurar un archivo y crear una copia, midiendo el tiempo.
                if (destino?.startsWith("probar-restaurar:") == true && depurable) {
                    val ruta = destino.removePrefix("probar-restaurar:")
                    com.example.lector.TareaCopia.lanzar(contexto, "Restaurando copia") {
                        val t0 = android.os.SystemClock.elapsedRealtime()
                        val inf = com.example.lector.Tachibk.restaurar(contexto, java.io.File(ruta).readBytes(), this)
                        android.util.Log.i("LectorPrueba", "restaurar ms=${android.os.SystemClock.elapsedRealtime() - t0} bien=${inf.bien} avisos=${inf.avisos} errores=${inf.errores}")
                        inf
                    }
                }
                // «probar-memoria:<paquete>|<consulta>|<idiomas con coma>|<sinrangos, lastre300, relacionados>»: búsqueda global midiendo la memoria.
                if (destino?.startsWith("probar-memoria:") == true && depurable) {
                    val (pkg, q, langs, modo) = (destino.removePrefix("probar-memoria:") + "|||").split('|').map { it.replace('_', ' ') }
                    PruebaMemoria.activa = true
                    PruebaMemoria.sinRangos = "sinrangos" in modo
                    PruebaMemoria.ocupar(Regex("lastre(\\d+)").find(modo)?.groupValues?.get(1)?.toInt() ?: 0)
                    PruebaMemoria.vigilar { PruebaMemoria.activa }
                    val n = PruebaMemoria.preparar(ext, pkg, langs.split(',').filter { it.isNotBlank() }.toSet())
                    android.util.Log.i("LectorPrueba", "memoria: $n fuentes, consulta «$q»")
                    if ("relacionados" in modo) PruebaMemoria.relacionados(ext, pkg, q)
                    else abrirGlobal(q)
                }
                // «Fuente no disponible»: abre un manga de una fuente que no existe (busca su título en las demás).
                if (destino?.startsWith("probar-huerfano:") == true && depurable) {
                    fuenteId = 424242L
                    mangaSel = com.example.lector.ext.MangaFuente("/no-existe", destino.removePrefix("probar-huerfano:"), null)
                    desdeNovedades = true; vueltaFicha = null; reanudar = null
                    ruta = Ruta.Ficha
                }
                // Actualización de la app: lee la última versión de GitHub y descarga su APK (sin instalarlo).
                if (destino == "probar-version" && depurable) {
                    kotlin.concurrent.thread {
                        val r = runCatching {
                            val v = kotlinx.coroutines.runBlocking { com.example.lector.NuevaVersion.ultima(contexto) }
                            if (v == null) "sin versiones publicadas" else {
                                val f = java.io.File(contexto.cacheDir, "prueba-version.apk")
                                com.example.lector.ext.ExtRepos.descargarA(v.apkUrl, f) {}
                                "ultima=${v.nombre} codigo=${v.codigo} actual=${com.example.lector.NuevaVersion.codigoActual(contexto)} " +
                                    "descargado=${f.length()} esperado=${v.tamano} notas=${v.notas.lineSequence().firstOrNull()}"
                            }
                        }
                        android.util.Log.i("LectorPrueba", "version " + r.getOrElse { "error ${it.message ?: it.javaClass.simpleName}" })
                    }
                }
                // Direcciones de descarga de unas extensiones (de los listados), para instalarlas en la prueba.
                if (destino?.startsWith("probar-url:") == true && depurable) {
                    val pkgs = destino.removePrefix("probar-url:").split(',')
                    kotlin.concurrent.thread {
                        repeat(90) { if (ext.disponibles.isEmpty()) Thread.sleep(1000) }
                        pkgs.forEach { p ->
                            val d = ext.disponibles.firstOrNull { it.pkg.endsWith(".$p") || it.pkg == p }
                            android.util.Log.i("LectorPrueba", "url $p ${d?.pkg ?: "-"} ${d?.apkUrl ?: "-"}")
                        }
                    }
                }
                // Enlace compartido: primero las fuentes de esa web (las extensiones reconocen su propia dirección al
                // buscarla); si alguna lo encuentra, su ficha; si no, búsqueda en todas las fuentes con el enlace.
                if (destino?.startsWith("abrir-url:") == true) {
                    val url = destino.removePrefix("abrir-url:")
                    val motorU = com.example.lector.ext.Motor.actual
                    Avisos.mostrar("Buscando el manga del enlace…")
                    val host = runCatching { android.net.Uri.parse(url).host?.removePrefix("www.") }.getOrNull()
                    val candidatas = ext.fuentes.filter { host != null && it.baseUrl.contains(host, ignoreCase = true) }
                    var hallado: Pair<com.example.lector.ext.FuenteUI, MangaFuente>? = null
                    for (fc in candidatas) {
                        val r = runCatching { motorU?.buscar(fc, url, 1)?.mangas }.getOrNull()
                        if (!r.isNullOrEmpty()) { hallado = fc to r.first(); break }
                    }
                    val h = hallado
                    if (h != null) {
                        fuenteId = h.first.id; mangaSel = h.second; desdeNovedades = true; vueltaFicha = null; reanudar = null
                        ruta = Ruta.Ficha
                    } else abrirGlobal(url)
                }
                // Prueba de un listado de extensiones: lo mismo que «Añadir listado», sin guardarlo.
                if (destino?.startsWith("probar-repo:") == true && depurable) {
                    val entrada = destino.removePrefix("probar-repo:")
                    kotlin.concurrent.thread {
                        val c = com.example.lector.ext.ExtRepos.candidatos(entrada)
                        for (u in c) {
                            val r = runCatching { com.example.lector.ext.ExtRepos.extensiones(com.example.lector.ext.ExtRepos.leerTienda(u)) }
                            android.util.Log.i(
                                "LectorPrueba",
                                "repo $u -> " + r.fold({ l -> "ok ${l.size} extensiones, p. ej. ${l.firstOrNull()?.apkUrl}" }, { e -> "error ${e.message ?: e.javaClass.simpleName}" }),
                            )
                            if (r.isSuccess) break
                        }
                    }
                }
                if (destino == "probar-copia" && depurable) {
                    com.example.lector.TareaCopia.lanzar(contexto, "Creando copia .tachibk") {
                        val t0 = android.os.SystemClock.elapsedRealtime()
                        val archivo = java.io.File(contexto.filesDir, "exportada.tachibk")
                        val inf = archivo.outputStream().use { com.example.lector.Tachibk.crear(contexto, it, this) }
                        android.util.Log.i("LectorPrueba", "crear ms=${android.os.SystemClock.elapsedRealtime() - t0} bytes=${archivo.length()} bien=${inf.bien} avisos=${inf.avisos}")
                        inf
                    }
                }
            }
        }
        if (destino != null) alConsumirDestino()
    }
    val hayCapa = ruta != null || detalleId != null
    SideEffect { EnInicio.tapada = hayCapa || !activo || tab != LectorTab.Home }
    // Tocar «Inicio» estando en Inicio: vuelve arriba.
    val elegirPestana: (LectorTab) -> Unit = { t -> if (t == LectorTab.Home && tab == LectorTab.Home) EnInicio.subir++; onTab(t) }
    // Tablet en horizontal (≥ 840 dp): la barra pasa a un riel vertical a la izquierda.
    val riel = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
    SideEffect { Hojeo.margen = if (riel) AnchoRiel else 0.dp }

    // Al cerrar cualquier página que estaba encima, relee la biblioteca (progreso, "último leído", etc.).
    LaunchedEffect(hayCapa) { if (!hayCapa) alRecargar(); BarraCompacta.activa = false }
    // Al cambiar de pestaña la barra vuelve a abrirse.
    LaunchedEffect(tab) { BarraCompacta.activa = false }

    // `ruta` y el manga se restauran tras morir el proceso, pero los capítulos abiertos viven solo en memoria: se abre la
    // ficha y ella salta al capítulo y la página que quedaron en el historial.
    LaunchedEffect(ruta) {
        val m = mangaSel
        if ((ruta == Ruta.Ficha || ruta == Ruta.LeerOnline) && m == null) ruta = null
        else if (ruta == Ruta.LeerOnline && capsLectura.isEmpty()) {
            reanudar = almacen.historialLinea.firstOrNull { it.fuenteId == fuenteId && it.urlManga == m?.url }?.let { it.capUrl to it.pagina }
            ruta = Ruta.Ficha
        }
    }

    // Atrás desde una ficha: primero al manga anterior (si se abrió esta desde otra ficha); si no, a donde se venía.
    val volverDeFicha: () -> Unit = {
        val previa = fichasAnteriores.removeLastOrNull()
        if (previa != null) {
            claveFicha(fuenteId, mangaSel).let { k -> if (fichasAnteriores.none { claveFicha(it.first, it.second) == k }) estadosPantallas.removeState(k) }
            fuenteId = previa.first; mangaSel = previa.second; reanudar = null
        } else ruta = if (desdeNovedades) vueltaFicha else Ruta.FuenteDetalle
    }
    LaunchedEffect(ruta) {
        if (ruta == Ruta.Ficha || ruta == Ruta.LeerOnline) return@LaunchedEffect
        fichasAnteriores.clear()
        if (vueltas.isEmpty()) { fichasGuardadas.toList().forEach { estadosPantallas.removeState(it) }; fichasGuardadas.clear() }
    }

    // Atrás desde una pestaña lleva a Inicio, y desde Inicio sale. Va antes que los demás: cualquiera de ellos manda más.
    BackHandler(enabled = activo && ruta == null && detalleId == null && tab != LectorTab.Home) { onTab(LectorTab.Home) }

    // Atrás predictivo (Android 14+): mientras se desliza, la página de arriba sigue al dedo; al soltar, se navega.
    val ambitoGesto = rememberCoroutineScope()
    GestoAtras.hayEncima = ruta != null || detalleId != null
    androidx.activity.compose.PredictiveBackHandler(enabled = activo && (ruta != null || detalleId != null)) { gesto ->
        GestoAtras.vuelta?.cancel()
        try {
            gesto.collect { e ->
                GestoAtras.desdeIzquierda = e.swipeEdge == androidx.activity.BackEventCompat.EDGE_LEFT
                GestoAtras.progreso = e.progress
            }
            val mismaPagina = detalleId == null && ruta == Ruta.Ficha && fichasAnteriores.isNotEmpty()
            if (detalleId != null) detalleId = null else if (ruta == Ruta.Ficha) volverDeFicha() else atrasDe(ruta)
            // Entre fichas encadenadas la página sigue arriba: vuelve a su tamaño con muelle, sin salto.
            if (mismaPagina) GestoAtras.vuelta = ambitoGesto.launchGesto {
                androidx.compose.animation.core.animate(GestoAtras.progreso, 0f, animationSpec = Muelles.espacial()) { v, _ -> GestoAtras.progreso = v }
            } else GestoAtras.progreso = 0f
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            GestoAtras.vuelta = ambitoGesto.launchGesto {
                androidx.compose.animation.core.animate(GestoAtras.progreso, 0f, animationSpec = Muelles.espacial()) { v, _ -> GestoAtras.progreso = v }
            }
            throw e
        }
    }

    // Abre la ficha de un manga de una fuente (desde la biblioteca o el historial).
    val abrirEnLinea: (Long, String, String, String?, Pair<String, Int>?) -> Unit = { fId, url, titulo, portada, cap ->
        fuenteId = fId
        mangaSel = MangaFuente(url, titulo, portada)
        desdeNovedades = true // al volver se regresa a la pestaña desde la que se abrió
        vueltaFicha = null
        reanudar = cap
        ruta = Ruta.Ficha
    }
    // Un manga en línea no tiene .cbz: se abre su ficha. Los cómics locales siguen como siempre.
    val abrirDetalle: (Comic) -> Unit = {
        if (it.enLinea) abrirEnLinea(it.fuenteId, it.urlManga.orEmpty(), it.titulo, it.portadaUrl, null)
        else {
            // La portada tocada (si la hay) es el origen de la ficha local: crece desde ella y vuelve a ella.
            if (!Mov.reducido) OrigenToque.rect?.let { r -> OrigenToque.rectCapa["d:${it.id}"] = r }
            OrigenToque.rect = null
            detalleId = it.id
        }
    }
    // Seguir leyendo: el capítulo por el que vas o, si ya lo terminaste, el siguiente sin leer. Si no se sabe, la ficha.
    val leerComic: (Comic) -> Unit = { c ->
        if (!c.enLinea) alAbrir(c) else ambitoGesto.launch {
            val url = c.urlManga.orEmpty()
            val e = almacen.historialLinea.firstOrNull { it.fuenteId == c.fuenteId && it.urlManga == url }
            val cap = if (e != null && !ext.esLeido(c.fuenteId, url, e.capUrl)) e.capUrl to e.pagina else {
                val caps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.lector.CacheFichas.leer(c.fuenteId, url)?.capitulos.orEmpty() }
                // Del más viejo al más nuevo (la fuente los da al revés).
                val i = if (e == null) -1 else caps.indexOfFirst { it.url == e.capUrl }
                val sin = { x: Int -> !ext.esLeido(c.fuenteId, url, caps[x].url) }
                ((i - 1 downTo 0).firstOrNull(sin) ?: (caps.lastIndex downTo 0).firstOrNull(sin))
                    ?.let { x -> caps[x].url to ext.paginaDe(c.fuenteId, url, caps[x].url) }
            }
            abrirEnLinea(c.fuenteId, url, c.titulo, c.portadaUrl, cap)
        }
    }
    LaunchedEffect(mangaPedido) {
        val id = mangaPedido ?: return@LaunchedEffect
        mangaPedido = null
        almacen.comic(id)?.let { abrirDetalle(it) }
    }
    // Fuente → ficha → lector online forman una pila: las de abajo se quedan en composición (tapadas) mientras
    // hay otra encima, así al volver no se recarga la lista de la extensión ni la ficha ni se pierde el scroll.
    val pila: List<Ruta> = when (ruta) {
        Ruta.LeerOnline -> if (desdeNovedades) listOf(Ruta.Ficha, Ruta.LeerOnline)
            else listOf(Ruta.FuenteDetalle, Ruta.Ficha, Ruta.LeerOnline)
        Ruta.Ficha -> if (desdeNovedades) listOf(Ruta.Ficha) else listOf(Ruta.FuenteDetalle, Ruta.Ficha)
        Ruta.FuenteDetalle -> listOf(Ruta.FuenteDetalle)
        else -> emptyList()
    }
    // Clave de la capa que está encima ("" = ninguna). Se usa como estado de la animación.
    // Las pantallas de la pila se dibujan aparte (más abajo), por eso aquí cuentan como "ninguna".
    val capa = when {
        detalleId != null -> "d:$detalleId"
        ruta != null && ruta !in pila -> ruta!!.name
        // La búsqueda global se queda debajo de la ficha que abrió: al volver sigue ahí, sin abrirse otra vez.
        pila.isNotEmpty() && desdeNovedades && vueltaFicha != null -> vueltaFicha!!.name
        else -> ""
    }

    // Como en : al abrir una ficha (o un cómic) la página de debajo retrocede (se encoge y se apaga) con
    // el muelle con el que se abre; al volver, avanza con una curva suave de 560 ms.
    val abiertaEncima = detalleId != null || pila.isNotEmpty()
    val retroceso = remember { androidx.compose.animation.core.Animatable(0f) }
    // Si la de encima no crece desde una portada, la de debajo se apaga antes de que se lea la nueva (no se cruzan los textos).
    val creceDePortada = remember { booleanArrayOf(false) }
    LaunchedEffect(abiertaEncima) {
        // HomeRecedeSpring / HomeReturnEase  (NavigationBuilder): escala 0,92 y alfa 0,45 (ver graphicsLayer).
        if (abiertaEncima) retroceso.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 150f, visibilityThreshold = 0.001f))
        else retroceso.animateTo(0f, tween(ContenedorCierreMs, easing = CierreEasing))
    }

    // Páginas de la pila (o la capa «capa») ya quietas y a pantalla completa: lo que tienen debajo no se dibuja. En cuanto empiezan a
    // cerrarse, o al deslizar para volver, se vuelve a dibujar.
    val quietas = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    val pilaAhora by rememberUpdatedState(pila)
    val capaAhora by rememberUpdatedState(capa)
    fun tapada(desde: Ruta?): Boolean {
        if (GestoAtras.progreso != 0f) return false
        val i = if (desde == null) -1 else pilaAhora.indexOf(desde)
        if (desde != null && i < 0) return false // esta se está cerrando: es la de encima
        return detalleId == null && pilaAhora.drop(i + 1).any { quietas[it.name] == true }
    }
    // El detalle de un cómic local («d:…») se arrastra para cerrarlo y deja ver lo de debajo: no cuenta.
    fun pestanasTapadas() = tapada(null) || (GestoAtras.progreso == 0f && capaAhora.isNotEmpty() && !capaAhora.startsWith("d:") && quietas[capaAhora] == true)

    Box(
        Modifier.fillMaxSize().fondoPantalla { !pestanasTapadas() }
            // Dónde se tocó por última vez (sin consumir el toque): la ficha crece desde ahí, .
            .onSizeChanged { OrigenToque.tam = it }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        ev.changes.firstOrNull { it.pressed && !it.previousPressed }?.let { OrigenToque.punto = it.position; OrigenToque.rect = null }
                    }
                }
            }
    ) {
      // Todo lo que queda bajo la barra flotante: se graba para el cristal esmerilado de la barra y el mini lector.
      val estadoPestanas = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
      Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = tab, label = "tabs",
            modifier = Modifier.padding(start = if (riel) AnchoRiel else 0.dp)
                .nestedScroll(BarraCompacta.conexion).graphicsLayer {
                if (pestanasTapadas()) { alpha = 0f; return@graphicsLayer }
                val r = retroceso.value
                if (r > 0f) {
                    val e = 1f - 0.08f * r
                    scaleX = e; scaleY = e
                    alpha = if (abiertaEncima && detalleId == null && !creceDePortada[0] && GestoAtras.progreso == 0f) (1f - r / 0.3f).coerceAtLeast(0f) else 1f - 0.55f * r
                }
            },
            // Como el NavHost  (MainActivity): un octavo de pantalla hacia el lado de la pestaña nueva con el
            // muelle por defecto de slideIn, y un fundido de 200 ms.
            transitionSpec = {
                val derecha = targetState.ordinal >= initialState.ordinal
                if (Mov.reducido) ContentTransform(fadeIn(tween(120)), fadeOut(tween(100))) else ContentTransform(
                    // Silencio: fundido suave con un leve acercamiento, sin rebote (como al cambiar de pestaña en iOS).
                    fadeIn(tween(240, delayMillis = 60)) + scaleIn(spring(dampingRatio = 1f, stiffness = 380f), initialScale = 0.985f) +
                        slideInHorizontally(spring(dampingRatio = 1f, stiffness = 380f)) { if (derecha) it / 24 else -it / 24 },
                    fadeOut(tween(140)),
                )
            }
        ) { t ->
            // Cada pestaña guarda su estado (desplazamiento, búsquedas, pestaña interna) al cambiar: nada se reinicia.
            estadoPestanas.SaveableStateProvider(t.name) { when (t) {
                LectorTab.Home -> HomeScreen(
                    visibles, almacen, onOpen = abrirDetalle, onRead = leerComic, onAdd = alAnadir, ext = ext, onEliminar = alEliminar,
                    onNovedades = { onTab(LectorTab.Updates) }, onBiblioteca = { onTab(LectorTab.Library) },
                )
                LectorTab.Search -> ExplorarScreen(
                    ext = ext,
                    onRuta = { ruta = it },
                    onFuente = { fuenteId = it.id; desdeNovedades = false; generoBuscar = BusquedaPendiente.tomar(); ruta = Ruta.FuenteDetalle },
                    onExt = { extPkg = it.pkg; ruta = Ruta.ExtDetalle },
                    onManga = { f, m -> fuenteId = f.id; mangaSel = m; desdeNovedades = true; vueltaFicha = null; reanudar = null; ruta = Ruta.Ficha },
                    almacen = almacen,
                    onMigrar = { migrarId = it.id; ruta = Ruta.MigrarSerie },
                    onBuscarGlobal = { abrirGlobal("") },
                    onBuscarTitulo = { t -> abrirGlobal(t) },
                    onWeb = abrirWeb,
                )
                LectorTab.Library -> Box {
                    BibliotecaScreen(
                        comics = comics,
                        almacen = almacen,
                        ext = ext,
                        alAbrir = abrirDetalle,
                        alLeer = leerComic,
                        alAnadir = alAnadir,
                        alAnadirCarpeta = alAnadirCarpeta,
                        alEditarCategorias = { ruta = Ruta.Categorias },
                        alMigrar = { migrarId = it.id; ruta = Ruta.MigrarSerie },
                        alEliminar = alEliminar,
                    )
                }
                LectorTab.Updates -> Box(Modifier.bajoLaHora().anchoLectura()) {
                    ActualizacionesScreen(
                        almacen = almacen, ext = ext,
                        // Abre el capítulo nuevo directamente (la ficha carga y salta al lector).
                        alAbrir = { a ->
                            abrirEnLinea(
                                a.fuenteId, a.urlManga, a.titulo, a.portadaUrl,
                                a.capUrl to ext.paginaDe(a.fuenteId, a.urlManga, a.capUrl),
                            )
                        },
                        alAbrirManga = { a -> abrirEnLinea(a.fuenteId, a.urlManga, a.titulo, a.portadaUrl, null) },
                        alBuscarGlobal = { t -> abrirGlobal(t) },
                    )
                }
                LectorTab.History -> Box(Modifier.bajoLaHora().anchoLectura()) {
                    HistorialScreen(
                        comics = visibles, almacen = almacen,
                        alAbrir = leerComic,
                        alAbrirOnline = { e ->
                            abrirEnLinea(e.fuenteId, e.urlManga, e.titulo, e.portadaUrl, e.capUrl to e.pagina)
                        },
                        alAbrirManga = { e -> abrirEnLinea(e.fuenteId, e.urlManga, e.titulo, e.portadaUrl, null) },
                    )
                }
                LectorTab.More -> MasScreen(
                    almacen = almacen,
                    onRuta = { ruta = it },
                    onAdd = alAnadir,
                    onAddFolder = alAnadirCarpeta,
                )
            } }
        }

        // Páginas que se deslizan encima (detalle de cómic, Más → Categorías, Ajustes, etc.).
        AnimatedContent(
            targetState = capa, label = "capa",
            // Como  (NavigationBuilder): el detalle de un cómic es una ruta «de portada» (entra con fadeIn 300 y al
            // volver se encoge hacia arriba: scaleOut 260 a 0,82 desde (0,5, 0,22) + fadeOut 180); las demás páginas
            // usan la transición por defecto del NavHost (un octavo de pantalla + fundido de 200).
            transitionSpec = {
                val vuelta = targetState.isEmpty() || (targetState == Ruta.Ajustes.name && initialState.isNotEmpty()) ||
                    (initialState.isNotEmpty() && !initialState.startsWith("d:") && volverDe(Ruta.valueOf(initialState))?.name == targetState)
                val portada = (if (vuelta) initialState else targetState).startsWith("d:")
                if (Mov.reducido) ContentTransform(fadeIn(tween(120)), fadeOut(tween(100)))
                else if (portada && !vuelta && OrigenToque.rectCapa.containsKey(targetState)) {
                    // Abierta tocando una portada: la página crece desde ella (container transform), casi sin fundido.
                    ContentTransform(fadeIn(tween(90)), fadeOut(tween(200)))
                }
                else if (portada && !vuelta) ContentTransform(fadeIn(tween(300)), fadeOut(tween(200)))
                else if (portada && OrigenToque.rectCapa.containsKey(initialState)) ContentTransform(
                    // Vuelve a encogerse hasta su portada; el fundido llega al final, ya pequeña.
                    fadeIn(tween(300)), fadeOut(tween(200, delayMillis = 380)),
                )
                else if (portada) ContentTransform(
                    fadeIn(tween(300)),
                    scaleOut(tween(260), targetScale = 0.82f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.22f)) +
                        fadeOut(tween(180)),
                )
                // Como en iOS: la página nace del punto que tocaste (la fila, el botón) y crece hasta llenar la pantalla
                // mientras la de debajo se aleja un poco; al volver, se encoge de vuelta hacia ese mismo punto.
                else if (!vuelta) {
                    val o = OrigenToque.origen().also { OrigenToque.porCapa[targetState] = it }
                    ContentTransform(
                        scaleIn(spring(dampingRatio = 0.9f, stiffness = 360f), initialScale = 0.18f, transformOrigin = o) +
                            fadeIn(tween(220, easing = EnfasisEasing)),
                        scaleOut(spring(dampingRatio = 1f, stiffness = 360f), targetScale = 0.94f) + fadeOut(tween(260, delayMillis = 60)),
                    )
                } else {
                    val o = OrigenToque.porCapa.remove(initialState) ?: androidx.compose.ui.graphics.TransformOrigin.Center
                    ContentTransform(
                        scaleIn(spring(dampingRatio = 1f, stiffness = 360f), initialScale = 0.94f) + fadeIn(tween(200)),
                        scaleOut(spring(dampingRatio = 0.95f, stiffness = 420f), targetScale = 0.18f, transformOrigin = o) +
                            fadeOut(tween(200, delayMillis = 40)),
                    ).apply { targetContentZIndex = -1f }
                }
            }
        ) { clave ->
          // Gesto atrás predictivo: la página sigue al dedo (se encoge y redondea) antes de soltarla.
          if (clave.isNotEmpty()) AnotarQuieta(clave, transition, quietas)
          Box(
              Modifier.fillMaxSize()
                  .sinPintarSi { tapada(null) }
                  .arrastrarParaCerrar(clave == capa && clave.startsWith("d:")) { detalleId = null }
                  .gestoAtras(clave == capa && (clave.startsWith("d:") || clave == ruta?.name))
          ) {
            when {
                clave.isEmpty() -> Box(Modifier.fillMaxSize())
                clave.startsWith("d:") -> {
                    val c = comics.firstOrNull { it.id == clave.drop(2) }
                    DisposableEffect(clave) { onDispose { OrigenToque.rectCapa.remove(clave) } }
                    if (c != null) {
                        // Como la ficha en línea: si se abrió tocando una portada, la página crece desde ella y vuelve a ella.
                        val rectD = OrigenToque.rectCapa[clave]
                        val pD by transition.animateFloat(
                            transitionSpec = {
                                if (targetState == androidx.compose.animation.EnterExitState.Visible) spring(0.88f, 150f, 0.001f)
                                else tween(ContenedorCierreMs, easing = CierreEasing)
                            }, label = "contenedorLocal",
                        ) { if (it == androidx.compose.animation.EnterExitState.Visible) 1f else 0f }
                        Box(Modifier.fillMaxSize().contenedor(rectD) { pD }.fondoPantalla()) {
                            DetalleScreen(
                                comic = c, almacen = almacen,
                                onBack = { detalleId = null },
                                onRead = { alAbrir(c) },
                                onChanged = alRecargar,
                            )
                        }
                    } else {
                        Box(Modifier.fillMaxSize().fondoPantalla())
                    }
                }
                else -> estadosPantallas.SaveableStateProvider("r_$clave") { when (Ruta.valueOf(clave)) {
                    Ruta.Categorias -> EditarCategoriasScreen(almacen) { ruta = volverDe(Ruta.Categorias) }
                    Ruta.Estadisticas -> EstadisticasScreen(visibles, almacen, ext, { ruta = Ruta.Replay }) { ruta = null }
                    Ruta.Replay -> com.example.lector.ui.herramientas.ReplayScreen(almacen) { ruta = Ruta.Estadisticas }
                    Ruta.Datos -> DatosScreen(almacen, alRecargar, { ruta = Ruta.Webdav }) { ruta = volverDe(Ruta.Datos) }
                    Ruta.Webdav -> com.example.lector.ui.herramientas.WebdavScreen { ruta = Ruta.Datos }
                    Ruta.Ajustes -> AjustesScreen(almacen, { ruta = null }) { ruta = it }
                    Ruta.Apariencia -> AparienciaScreen(almacen) { ruta = Ruta.Ajustes }
                    Ruta.AjBiblioteca -> AjBibliotecaScreen(almacen, { ruta = Ruta.Ajustes }) { ruta = it }
                    Ruta.AjSeguimiento -> AjSeguimientoScreen(almacen) { ruta = Ruta.Ajustes }
                    Ruta.AjVisor -> AjustesVisorScreen(almacen) { ruta = Ruta.Ajustes }
                    Ruta.AjDescargas -> AjDescargasScreen(almacen, { ruta = Ruta.Ajustes }) { ruta = it }
                    Ruta.AjExplorar -> AjExplorarScreen(almacen, ext, { ruta = Ruta.Ajustes }) { ruta = it }
                    Ruta.AjSeguridad -> AjSeguridadScreen(almacen) { ruta = Ruta.Ajustes }
                    Ruta.AjAvanzado -> AjAvanzadoScreen(almacen) { ruta = Ruta.Ajustes }
                    Ruta.AcercaDe -> AcercaDeScreen { ruta = volverDe(Ruta.AcercaDe) }
                    Ruta.Descargas -> ColaDescargasScreen(almacen) { ruta = volverDe(Ruta.Descargas) }
                    Ruta.BusquedaGlobal -> estadosPantallas.SaveableStateProvider(claveGlobal) { BusquedaGlobalScreen(
                        ext, almacen, consultaGlobal, tapada = ruta != Ruta.BusquedaGlobal,
                        onManga = { f, m ->
                            fuenteId = f.id; mangaSel = m; desdeNovedades = true; reanudar = null
                            vueltaFicha = Ruta.BusquedaGlobal; ruta = Ruta.Ficha
                        },
                    ) { atrasDe(Ruta.BusquedaGlobal) } }
                    Ruta.MigracionesRecientes -> com.example.lector.ui.migrar.MigracionesRecientesScreen(
                        onAbrir = { m -> abrirEnLinea(m.aId, m.aUrl.orEmpty(), m.titulo, m.portada, null) },
                    ) { ruta = null }
                    Ruta.MigrarSerie -> {
                        val c = comics.firstOrNull { it.id == migrarId }
                        val origen = c?.let { x -> ext.fuente(x.fuenteId) }
                        if (c == null || origen == null) {
                            // Sin su fuente: se abre su ficha, que enseña «Fuente no disponible» con la búsqueda en las demás.
                            LaunchedEffect(Unit) {
                                if (c != null && c.enLinea) abrirEnLinea(c.fuenteId, c.urlManga.orEmpty(), c.titulo, c.portadaUrl, null)
                                else ruta = null
                            }
                            Box(Modifier.fillMaxSize().fondoPantalla())
                        } else MigrarScreen(
                            ext, almacen, c, origen, null,
                            alHecho = { d -> ruta = null; alRecargar(); Avisos.mostrar("Migrado a ${d.nombre}") },
                            onBack = { ruta = null },
                        )
                    }
                    Ruta.ListadosExt -> ListadosExtScreen(ext) { ruta = volverDe(Ruta.ListadosExt) }
                    Ruta.ExtDetalle -> ExtDetalleScreen(ext, extPkg.orEmpty(), abrirWeb) { ruta = null }
                    Ruta.Web -> WebViewScreen(webUrl, webTitulo) { ruta = volverDe(Ruta.Web) }
                    Ruta.FuenteDetalle, Ruta.Ficha, Ruta.LeerOnline -> Box(Modifier.fillMaxSize())
                } }
            }
          }
        }


        // Pila fuente → ficha → lector online: cada una sigue viva mientras haya otra encima.
        listOf(Ruta.FuenteDetalle, Ruta.Ficha, Ruta.LeerOnline).forEach { r ->
            key(r) {
                // Portada de origen de la ficha: se toma (y se consume) al abrirla, y se usa también al cerrarla.
                val visibleR = r in pila && detalleId == null
                val antes = remember { booleanArrayOf(false) }
                val rectFicha = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
                if (visibleR && !antes[0]) {
                    rectFicha[0] = if (r == Ruta.Ficha && !Mov.reducido) OrigenToque.rect.also { OrigenToque.rect = null } else null
                    creceDePortada[0] = rectFicha[0] != null
                }
                antes[0] = visibleR
                val conContenedor = r == Ruta.Ficha && rectFicha[0] != null
                AnimatedVisibility(
                    visible = visibleR,
                    // La página «crece» al abrirse (muelle suave, interrumpible) y se encoge al cerrarse.
                    // Si se abrió tocando una portada (ficha), la página crece DESDE esa portada (container transform de
                    // ); si no, crece desde el punto tocado.
                    // Sin portada de origen, : la lista de la fuente es una página normal (un octavo de pantalla +
                    // fundido de 200) y la ficha y el lector son rutas «de portada» (fundido; el de la ficha es corto porque sus
                    // piezas entran después, en orden; al cerrar, scaleOut 260 a
                    // 0,82 desde (0,5, 0,22) + fadeOut 180).
                    enter = if (Mov.reducido) fadeIn(tween(120)) else if (conContenedor) fadeIn(tween(90))
                        else if (r == Ruta.FuenteDetalle) slideInHorizontally { it / 8 } + fadeIn(tween(200))
                        else fadeIn(tween(if (r == Ruta.Ficha) 120 else 300)),
                    exit = if (Mov.reducido) fadeOut(tween(100)) else if (conContenedor && detalleId == null) fadeOut(tween(200, delayMillis = 380))
                        else if (r == Ruta.FuenteDetalle) slideOutHorizontally { it / 8 } + fadeOut(tween(200))
                        else scaleOut(tween(260), targetScale = 0.82f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.22f)) +
                            fadeOut(tween(180)),
                ) {
                    val rectOrigen = if (conContenedor && detalleId == null) rectFicha[0] else null
                    val p by transition.animateFloat(
                        transitionSpec = {
                            if (targetState == androidx.compose.animation.EnterExitState.Visible) spring(0.88f, 150f, 0.001f)
                            else tween(ContenedorCierreMs, easing = CierreEasing)
                        }, label = "contenedor",
                    ) { if (it == androidx.compose.animation.EnterExitState.Visible) 1f else 0f }
                    AnotarQuieta(r.name, transition, quietas)
                    // Fondo opaco y toques propios: la pantalla de debajo no se ve ni recibe toques. El lector pone el suyo.
                    Box(Modifier.fillMaxSize().sinPintarSi { tapada(r) }.contenedor(rectOrigen) { p }.gestoAtras(r == ruta).then(if (r == Ruta.LeerOnline) Modifier else Modifier.fondoPantalla()).pointerInput(Unit) { detectTapGestures { } }) {
                        when (r) {
                        Ruta.FuenteDetalle -> estadosPantallas.SaveableStateProvider("fuente_${fuenteId}") { FuenteDetalleScreen(
                            ext, fuenteId ?: 0L,
                            onManga = { mangaSel = it; desdeNovedades = false; reanudar = null; ruta = Ruta.Ficha },
                            generoBuscar = generoBuscar, alConsumirGenero = { generoBuscar = null },
                            onBuscarGlobal = { t -> abrirGlobal(t) },
                        ) { atrasDe(Ruta.FuenteDetalle) } }
                        Ruta.Ficha -> {
                            val m = mangaSel
                            if (m == null) Box(Modifier.fillMaxSize().fondoPantalla())
                            // Una ficha por manga: al pasar a otro (o volver al anterior) se crea de nuevo, con su estado.
                            else androidx.compose.animation.AnimatedContent(
                                targetState = (fuenteId ?: 0L) to m,
                                transitionSpec = {
                                    (fadeIn(tween(200, delayMillis = 90)) + scaleIn(tween(320, easing = EnfasisEasing), initialScale = 0.94f)) togetherWith
                                        fadeOut(tween(90))
                                },
                                contentKey = { "${it.first}|${it.second.url}" },
                                label = "ficha",
                            ) { (fid, mm) -> claveFicha(fid, mm).let { k -> remember(k) { fichasGuardadas.add(k) }; estadosPantallas.SaveableStateProvider(k) { FichaMangaScreen(
                                ext, fid, mm, almacen, alRecargar,
                                onBack = volverDeFicha,
                                onLeer = { caps, i, pagina ->
                                    capsLectura = caps; capIndice = i; paginaLectura = pagina; ruta = Ruta.LeerOnline
                                },
                                reanudarCap = reanudar,
                                alConsumirReanudar = { reanudar = null },
                                // Vuelve a la lista de la fuente (si la ficha venía de la biblioteca, se abre) y busca el género.
                                alGenero = { g -> guardarVuelta(); generoBuscar = g; desdeNovedades = false; ruta = Ruta.FuenteDetalle },
                                alBuscarGlobal = { q -> abrirGlobal(q) },
                                alAbrirOtro = { f2, m2 ->
                                    fichasAnteriores.add(fid to mm)
                                    fuenteId = f2.id; mangaSel = m2; reanudar = null
                                },
                            ) } } }
                        }
                        Ruta.LeerOnline -> LeerOnlineScreen(
                            ext, fuenteId ?: 0L, mangaSel?.titulo.orEmpty(), capsLectura, capIndice,
                            almacen = almacen, manga = mangaSel, paginaInicial = paginaLectura,
                            alBuscarGlobal = { q -> abrirGlobal(q) },
                        ) { ruta = Ruta.Ficha }
                        else -> Unit
                        }
                    }
                }
            }
        }

      }

        var hojaDescargas by remember { mutableStateOf(false) }
        // Lo que pasa por debajo de la barra se funde con el fondo: no compite con ella.
        if (!hayCapa && !riel) {
            val fondoBarra = LectorColors.Bg
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(112.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(fondoBarra.copy(alpha = 0f), fondoBarra.copy(alpha = 0.94f)))))
        }
        // Mini lector + barra flotante (de cristal): se esconden hacia abajo cuando hay una página encima.
        AnimatedVisibility(
            visible = !hayCapa,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(240)) { it } + fadeIn(tween(240)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
        ) {
            Column(
                // En tablet la barra y el mini lector no se estiran de lado a lado: píldora centrada de ancho máximo.
                Modifier.entraConHojear().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 8.dp).widthIn(max = AnchoCromoMax)
            ) {
                // El botón de reanudar abre la ficha del último manga leído (no el capítulo).
                // Solo donde tiene sentido seguir leyendo (Inicio e Historial): en Biblioteca, Explorar, Actualizaciones y
                // Más tapaba contenido y la barra de selección. Entra y sale plegándose, sin saltos.
                AnimatedVisibility(
                    visible = (tab == LectorTab.Home && !com.example.lector.ui.home.SeleccionInicio.activa) || tab == LectorTab.History,
                    // Living Flow: brota de la barra (crece desde abajo) y vuelve a fundirse en ella al salir.
                    enter = expandVertically(tween(300, easing = EnfasisEasing), expandFrom = Alignment.Bottom) + fadeIn(tween(220, 60)) +
                        scaleIn(tween(320, easing = EnfasisEasing), initialScale = 0.88f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)),
                    exit = shrinkVertically(tween(220, easing = EnfasisEasing), shrinkTowards = Alignment.Bottom) + fadeOut(tween(140)) +
                        scaleOut(tween(200), targetScale = 0.92f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)),
                ) { Column {
                    if (ultimoLinea != null && (ultimo == null || ultimoLinea.leido >= ultimo.leido)) {
                        val e = ultimoLinea
                        MiniReaderGenerico(
                            e.titulo, e.capNombre.trim().trimEnd(':').trim().ifBlank { "Seguir leyendo" },
                            onClick = { abrirEnLinea(e.fuenteId, e.urlManga, e.titulo, e.portadaUrl, null) },
                            progreso = if (e.total > 0) ((e.pagina + 1).toFloat() / e.total).coerceIn(0f, 1f) else null,
                        ) { m -> ImagenRemota(e.portadaUrl, m.clip(CircleShape), fuenteId = e.fuenteId, efectosPortada = false) }
                        Spacer(Modifier.height(8.dp))
                    } else if (ultimo != null) {
                        MiniReader(ultimo, almacen, onClick = { abrirDetalle(ultimo) })
                        Spacer(Modifier.height(8.dp))
                    }
                } }
                // Indicador de descargas  (ui/bitchord/DownloadManagerSheet.kt): píldora a la izquierda, encima de
                // la barra; solo mientras hay capítulos bajando o en cola. Se esconde con la barra (lector, fichas, pantallas encima).
                // Indicador de descargas: píldora encima de la barra, solo mientras hay capítulos bajando o en cola.
                // Se esconde con la barra (lector, fichas, pantallas encima).
                com.example.lector.ui.herramientas.NavBarDownloadPill({ hojaDescargas = true })
                if (!riel) FloatingNavBar(tab, onSelect = elegirPestana)
            }
        }
        if (riel) AnimatedVisibility(
            visible = !hayCapa, modifier = Modifier.align(Alignment.CenterStart).entraConHojear(),
            enter = slideInHorizontally(tween(260)) { -it } + fadeIn(tween(240)),
            exit = slideOutHorizontally(tween(200)) { -it } + fadeOut(tween(160)),
        ) { RielSilencio(tab, elegirPestana) }

        // Avance de una copia de seguridad (píldora pequeña arriba) y su informe al terminar.
        // «Ya lo tienes»: al añadir un manga que ya está en la biblioteca desde otra fuente.
        DialogoDuplicado(ext, almacen, alRecargar) { c ->
            if (ruta == Ruta.Ficha && mangaSel != null) {
                // Desde una ficha: se abre encima, y «atrás» vuelve a la que estabas mirando.
                fichasAnteriores.add((fuenteId ?: 0L) to mangaSel!!)
                fuenteId = c.fuenteId; mangaSel = MangaFuente(c.urlManga.orEmpty(), c.titulo, c.portadaUrl); reanudar = null
            } else abrirDetalle(c)
        }
        // Hoja del indicador de descargas (la píldora va acoplada encima de la barra flotante).
        if (hojaDescargas) com.example.lector.ui.herramientas.DownloadManagerSheet({ hojaDescargas = false }) { ruta = Ruta.Descargas }
        InformeCopia()
    }
}

/** Dónde estabas al abrir una búsqueda global o un género desde un manga. */
private class Vuelta(
    val ruta: Ruta, val fuenteId: Long?, val manga: MangaFuente?, val desdeNovedades: Boolean, val vueltaFicha: Ruta?,
    val anteriores: List<Pair<Long, MangaFuente>>, val claveGlobal: String,
)

private fun claveFicha(fuenteId: Long?, m: MangaFuente?) = "ficha_$fuenteId|${m?.url}"

/** El manga abierto, para seguir en él si Android cierra la app por detrás. */
private val SaverManga = androidx.compose.runtime.saveable.listSaver<MangaFuente?, String?>(
    save = { m -> if (m == null) emptyList() else listOf(m.url, m.titulo, m.portadaUrl, m.memo?.takeIf { it.length < 8_000 }) },
    restore = { l -> MangaFuente(l[0].orEmpty(), l[1].orEmpty(), l[2], l[3]) },
)

/** Anota en [quietas] si la página [clave] ya terminó de abrirse (ver «tapada»). */
@Composable
private fun AnotarQuieta(clave: String, t: androidx.compose.animation.core.Transition<androidx.compose.animation.EnterExitState>, quietas: MutableMap<String, Boolean>) {
    val visible = androidx.compose.animation.EnterExitState.Visible
    val quieta = t.currentState == visible && t.targetState == visible
    SideEffect { if (quietas[clave] != quieta) quietas[clave] = quieta }
    DisposableEffect(clave) { onDispose { quietas.remove(clave) } }
}

/** Curva de cierre de las páginas (empieza suave: un primer fotograma lento no se nota). */
val CierreEasing = CubicBezierEasing(0.4f, 0f, 0.1f, 1f)

/** Último punto tocado, como origen de la pantalla que se abre (efecto «la portada crece hasta ser la página»). */
object OrigenToque {
    /** Portada tocada (su rectángulo en la ventana), si el toque fue sobre una: la ficha crece desde ella. */
    var rect: androidx.compose.ui.geometry.Rect? = null
    var punto = androidx.compose.ui.geometry.Offset.Unspecified
    var tam = androidx.compose.ui.unit.IntSize.Zero
    /** Portada de origen de cada ficha local abierta (para crecer desde ella y volver a ella). */
    val rectCapa = HashMap<String, androidx.compose.ui.geometry.Rect>()
    /** Punto desde el que nació cada página abierta, para encogerla hacia él al volver. */
    val porCapa = HashMap<String, androidx.compose.ui.graphics.TransformOrigin>()
    fun origen(): androidx.compose.ui.graphics.TransformOrigin =
        if (!punto.isSpecified || tam.width == 0 || tam.height == 0) androidx.compose.ui.graphics.TransformOrigin.Center
        else androidx.compose.ui.graphics.TransformOrigin((punto.x / tam.width).coerceIn(0f, 1f), (punto.y / tam.height).coerceIn(0f, 1f))
}

const val ContenedorCierreMs = 560

/** Ancho máximo de la barra flotante y del mini lector (pantallas anchas). */
private val AnchoCromoMax = 520.dp

/** Marca una portada como origen del «container transform»: al pulsarla se guarda su rectángulo. */
fun Modifier.origenTransicion(): Modifier = composed {
    val a = remember { AnclaOrigen() }
    this.anclaOrigen(a).tocaOrigen(a)
}

/**
 * Lo mismo para piezas con el nombre debajo o al lado: la portada lleva [anclaOrigen] y toda la pieza [tocaOrigen], así
 * tocar el nombre también abre la página desde su portada.
 */
class AnclaOrigen { var c: androidx.compose.ui.layout.LayoutCoordinates? = null }
fun Modifier.anclaOrigen(a: AnclaOrigen): Modifier = this.onGloballyPositioned { a.c = it }
fun Modifier.tocaOrigen(a: AnclaOrigen): Modifier = this.pointerInput(a) {
    awaitPointerEventScope {
        while (true) {
            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (ev.changes.any { it.pressed && !it.previousPressed }) a.c?.takeIf { it.isAttached }?.let { OrigenToque.rect = it.boundsInRoot() }
        }
    }
}

/**
 * Container transform: con [p] = 0 la página ocupa exactamente la portada de origen (mismo ancho, recortada a
 * su alto y con sus esquinas); con [p] = 1, la pantalla entera. Se escala por el ancho desde arriba.
 */
fun Modifier.contenedor(rect: androidx.compose.ui.geometry.Rect?, p: () -> Float): Modifier =
    if (rect == null) this else this.graphicsLayer {
        val t = p()
        if (t >= 0.999f || size.width <= 0f) return@graphicsLayer
        val e0 = rect.width / size.width
        val e = e0 + (1f - e0) * t
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
        scaleX = e; scaleY = e
        translationX = rect.left * (1f - t)
        translationY = rect.top * (1f - t)
        val altoVisible = (rect.height / e0) + (size.height - rect.height / e0) * t
        val radio = (16.dp.toPx() / e0) * (1f - t)
        shape = androidx.compose.foundation.shape.GenericShape { s, _ ->
            addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, s.width, altoVisible.coerceAtMost(s.height), androidx.compose.ui.geometry.CornerRadius(radio)))
        }
        clip = true
    }

private fun kotlinx.coroutines.CoroutineScope.launchGesto(bloque: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) =
    this.launch(block = bloque)
