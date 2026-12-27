package com.example.lector.ext

import kotlinx.coroutines.sync.withPermit
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.system.ChildFirstPathClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.InjektModule
import uy.kohesive.injekt.api.InjektRegistrar
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory
import uy.kohesive.injekt.api.get
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Motor de fuentes real: carga el APK de una extensión (de confianza) con el source-api de Komikku
 * y pide a sus fuentes populares / recientes / búsqueda.
 *
 * Se activa solo: ExtManager asigna `Motor.actual = MotorExt(...)` al arrancar.
 */
class MotorExt(app: Application, private val ext: ExtManager) : MotorFuentes {

    private val ctx: Context = app

    init {
        com.example.lector.CacheFichas.iniciar(app)
        // Lo que las extensiones piden con Injekt.get<...>() / injectLazy<...>().
        Injekt.importModule(object : InjektModule {
            override fun InjektRegistrar.registerInjectables() {
                addSingleton(app)
                addSingletonFactory { NetworkHelper(app) }
                addSingletonFactory { JavaScriptEngine(app) }
                addSingletonFactory { Json { ignoreUnknownKeys = true; explicitNulls = false } }
            }
        })
    }

    private fun fuenteReal(f: FuenteUI): CatalogueSource {
        val e = ext.instaladas.firstOrNull { it.pkg == f.pkg }
            ?: error("La extensión de ${f.nombre} no está instalada")
        check(e.confiable) { "La extensión de ${f.nombre} no es de confianza" }
        e.errorCarga?.let { error("No se puede usar ${f.nombre}: $it") }
        val lista = CargadorExt.fuentes(ctx, e)
        val src = lista.filterIsInstance<CatalogueSource>().let { cs ->
            cs.firstOrNull { it.id == f.id }
                ?: cs.firstOrNull { it.name == f.nombre && it.lang == f.lang }
                ?: cs.singleOrNull()
        }
        return src ?: error("No se encontró la fuente ${f.nombre} dentro de la extensión")
    }

    private fun MangasPage.aPagina() = PaginaMangas(
        mangas = mangas.map { MangaFuente(it.url, it.title, it.thumbnail_url, it.memo.aTexto()) },
        haySiguiente = hasNextPage,
    )

    override suspend fun populares(fuente: FuenteUI, pagina: Int): PaginaMangas = withContext(Dispatchers.IO) {
        FuentesEnUso.con(fuente) { fuenteReal(fuente).getPopularManga(pagina).aPagina() }
    }

    override suspend fun recientes(fuente: FuenteUI, pagina: Int): PaginaMangas = withContext(Dispatchers.IO) {
        val s = fuenteReal(fuente)
        if (!s.supportsLatest) error("${fuente.nombre} no tiene sección de recientes")
        FuentesEnUso.con(fuente) { s.getLatestUpdates(pagina).aPagina() }
    }

    override suspend fun buscar(fuente: FuenteUI, consulta: String, pagina: Int): PaginaMangas =
        buscar(fuente, consulta, pagina, null)

    override suspend fun filtros(fuente: FuenteUI): FilterList? =
        withContext(Dispatchers.IO) { fuenteReal(fuente).getFilterList().takeIf { it.isNotEmpty() } }

    override suspend fun buscar(fuente: FuenteUI, consulta: String, pagina: Int, filtros: FilterList?): PaginaMangas =
        withContext(Dispatchers.IO) {
            FuentesEnUso.con(fuente) {
                val s = fuenteReal(fuente)
                // Como Mihon/Komikku: sin filtros elegidos se pasan los de la fuente por defecto. Con una lista vacía,
                // muchas extensiones (p. ej. LectorTMO) fallan con «Collection contains no element matching the predicate».
                val fs = filtros?.takeIf { it.isNotEmpty() } ?: runCatching { s.getFilterList() }.getOrDefault(FilterList())
                s.getSearchManga(pagina, consulta, fs).aPagina()
            }
        }

    // ---- Ficha, capítulos y páginas ----

    // Lista de páginas por capítulo; acotada (los últimos 24 capítulos) para que no crezca sin fin.
    private val paginasCache = object : java.util.LinkedHashMap<String, List<Page>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Page>>?): Boolean = size > 24
    }

    // El memo va y vuelve tal cual: si el manga no lo trae, el de su ficha guardada.
    private fun sManga(fuente: FuenteUI, m: MangaFuente) = SManga.create().apply {
        url = m.url; title = m.titulo
        (m.memo ?: com.example.lector.CacheFichas.memoManga(fuente.id, m.url))?.aMemo()?.let { memo = it }
    }

    private fun sCapitulo(c: CapituloFuente) = SChapter.create().apply {
        url = c.url; name = c.nombre; date_upload = c.fecha; chapter_number = c.numero; scanlator = c.scanlator
        c.memo?.aMemo()?.let { memo = it }
    }

    private fun kotlinx.serialization.json.JsonObject.aTexto(): String? = if (isEmpty()) null else toString()
    private fun String.aMemo(): kotlinx.serialization.json.JsonObject? =
        runCatching { kotlinx.serialization.json.Json.parseToJsonElement(this) as? kotlinx.serialization.json.JsonObject }.getOrNull()

    override suspend fun ficha(fuente: FuenteUI, manga: MangaFuente): FichaManga = withContext(Dispatchers.IO) {
        val s = fuenteReal(fuente)
        val entrada = sManga(fuente, manga)
        val r = s.getMangaUpdate(entrada, emptyList(), fetchDetails = true, fetchChapters = true)
        val m = r.manga
        // Como SyncChaptersWithSource de Komikku: el número de cada capítulo se reconoce de su nombre si la fuente no lo da.
        val tituloNum = m.title.ifBlank { manga.titulo }
        val deExt = r.chapters.map {
            CapituloFuente(
                it.url, it.name, it.date_upload, it.scanlator?.takeIf { x -> x.isNotBlank() },
                ReconocerCapitulo.numero(tituloNum, it.name, it.chapter_number), it.memo.aTexto(),
            )
        }
        val ocultos = runCatching { capitulosOcultos(s, entrada, deExt) }
            .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else emptyList() }
        // Los recuperados van en su sitio por número (si la fuente ya venía ordenada de más nuevo a más viejo).
        val ordenada = deExt.zipWithNext().all { (a, b) -> a.numero >= b.numero }
        val capitulos = if (ocultos.isEmpty()) deExt
            else if (ordenada) (deExt + ocultos).sortedByDescending { it.numero } else deExt + ocultos
        FichaManga(
            detalle = DetalleManga(
                titulo = m.title.ifBlank { manga.titulo },
                autor = m.author?.takeIf { it.isNotBlank() },
                artista = m.artist?.takeIf { it.isNotBlank() },
                descripcion = m.description?.takeIf { it.isNotBlank() },
                generos = m.getGenres().orEmpty(),
                estado = m.status,
                portadaUrl = m.thumbnail_url ?: manga.portadaUrl,
                soloUnaVez = m.update_strategy == eu.kanade.tachiyomi.source.model.UpdateStrategy.ONLY_FETCH_ONCE,
            ),
            capitulos = capitulos,
            memo = m.memo.aTexto() ?: entrada.memo.aTexto(),
        ).also {
            // Estado viejo («fuente|url») de un manga aún sin migrar: solo para los capítulos que ya conocía (nunca
            // para los recién traídos, que podrían repetir la url de un capítulo leído de otro manga).
            if (ext.faltaMigrar(fuente.id, manga.url)) runCatching {
                val antes = HashSet<String>()
                com.example.lector.CacheFichas.leer(fuente.id, manga.url)?.capitulos?.forEach { c -> antes += c.url }
                antes += com.example.lector.Almacen.obtener(ctx).capitulosConocidos(fuente.id, manga.url)
                ext.migrarMangaSiHace(fuente.id, manga.url, antes)
            }
            // Capítulos resubidos con otra dirección: heredan leído/marcador/página del que tenía su número y no
            // cuentan como nuevos (antes salían todos sin leer y como novedad).
            runCatching {
                val previa = com.example.lector.CacheFichas.leer(fuente.id, manga.url)?.capitulos
                if (!previa.isNullOrEmpty() && it.capitulos.isNotEmpty()) {
                    val ahora = it.capitulos.mapTo(HashSet()) { c -> c.url }
                    val antes = previa.mapTo(HashSet()) { c -> c.url }
                    val quitados = previa.filter { c -> c.url !in ahora }
                    val anadidos = it.capitulos.filter { c -> c.url !in antes }
                    val heredados = ext.heredarEstado(fuente.id, manga.url, quitados, anadidos, tituloNum)
                    val alm = com.example.lector.Almacen.obtener(ctx)
                    if (heredados.isNotEmpty()) alm.darPorConocidos(fuente.id, manga.url, heredados)
                    // «Marcar como leído el capítulo duplicado» de Komikku: otra versión de un número que ya leíste.
                    if (alm.marcarDuplicadosNuevos && anadidos.isNotEmpty()) {
                        val leidosNum = previa.filter { c -> c.numero >= 0f && ext.esLeido(fuente.id, manga.url, c.url) }.mapTo(HashSet()) { c -> c.numero }
                        ext.marcarLeidos(fuente.id, manga.url, anadidos.filter { c -> c.numero in leidosNum && c.url !in heredados }.map { c -> c.url })
                    }
                }
            }
            com.example.lector.CacheFichas.guardar(fuente.id, manga.url, it) // queda guardada en el móvil
        }
    }

    /**
     * Capítulos que la extensión esconde: muchas quitan de la lista los bloqueados (premium / «desbloquear con
     * anuncio»), y así nunca se pueden abrir para desbloquearlos. Si en la numeración hay huecos (p. ej. 1–8 y 19–21),
     * se recuperan:
     * 1) por el patrón de las direcciones que sí llegaron («…/capitulo-19» → «…/capitulo-12»), sin red;
     * 2) si no hay patrón, leyendo los enlaces de la página del manga en un WebView invisible.
     * Se devuelven en orden de la fuente (más nuevo primero) solo los que faltan.
     */
    private val escaneos = ConcurrentHashMap<String, Pair<Long, List<Pair<String, String>>>>()
    private val porClic = ConcurrentHashMap<String, Map<Int, String>>()
    private val buscandoPorClic: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val fondo = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    private suspend fun capitulosOcultos(src: CatalogueSource, manga: SManga, conocidos: List<CapituloFuente>): List<CapituloFuente> {
        val enteros = conocidos.mapNotNull { c -> c.numero.takeIf { it >= 1f && it == kotlin.math.floor(it) }?.toInt() }.toSet()
        val max = enteros.maxOrNull() ?: return emptyList()
        if (max > 3000 || enteros.size < 2) return emptyList()
        val faltan = (1..max).filter { it !in enteros && (it.toFloat() !in conocidos.map { c -> c.numero }) }
        if (faltan.isEmpty() || faltan.size > 500) return emptyList()

        fun nuevo(n: Int, url: String, vecino: CapituloFuente) =
            CapituloFuente(url, "Capítulo $n", 0L, vecino.scanlator, n.toFloat(), vecino.memo)
        fun vecinoDe(n: Int) = conocidos.minByOrNull { kotlin.math.abs(it.numero - n) }!!

        // 1) Patrón: el número del capítulo aparece una sola vez como número suelto en su dirección, y todos los
        //    conocidos encajan en la misma plantilla.
        val plantillas = conocidos.filter { it.numero >= 1f && it.numero == kotlin.math.floor(it.numero) }.mapNotNull { c ->
            val n = c.numero.toInt().toString()
            val m = Regex("(?<![0-9])$n(?![0-9])").findAll(c.url).toList()
            if (m.size != 1) null else c.url.substring(0, m[0].range.first) + "\u0000" + c.url.substring(m[0].range.last + 1)
        }
        val plantilla = plantillas.groupingBy { it }.eachCount().maxByOrNull { it.value }
            ?.takeIf { it.value >= 2 && it.value >= plantillas.size * 0.8 }?.key
        if (plantilla != null) {
            val urls = conocidos.mapTo(HashSet()) { it.url }
            return faltan.sortedDescending().map { n -> nuevo(n, plantilla.replace("\u0000", n.toString()), vecinoDe(n)) }
                .filter { it.url !in urls }
        }

        // 2) Enlaces de la página del manga, como la ve el navegador.
        val http = src as? HttpSource ?: return emptyList()
        val urlManga = runCatching { http.getMangaUrl(manga) }.getOrNull()?.takeIf { it.startsWith("http") } ?: return emptyList()
        val h = runCatching { http.headers.names().associateWith { http.headers[it].orEmpty() } }.getOrDefault(emptyMap())
        // Una sola lectura por manga cada 6 h (también si no encontró nada): la ficha no debe esperar el WebView siempre.
        val previo = escaneos[urlManga]?.takeIf { it.first > System.currentTimeMillis() }
        val enlaces = previo?.second ?: (ExtractorWeb.enlacesCapitulos(ctx, urlManga, h) ?: emptyList()).also {
            escaneos[urlManga] = System.currentTimeMillis() + 6 * 3_600_000L to it
        }
        val relativas = conocidos.firstOrNull()?.url?.startsWith("http") == false
        fun aUrl(href: String) = if (relativas) runCatching { java.net.URI(href).let { u -> u.rawPath + (u.rawQuery?.let { q -> "?$q" } ?: "") } }.getOrNull() else href
        val porNumero = HashMap<Int, String>()
        // Lo que ya se encontró tocando las filas en segundo plano (ver abajo).
        porClic[urlManga]?.forEach { (n, href) -> if (n in faltan) aUrl(href)?.let { porNumero[n] = it } }
        for ((href, texto) in enlaces) {
            val n = Regex("(?i)(?:cap[ií]tulo|chapter|cap\\.?|ch\\.?|episodio)\\s*0*(\\d{1,4})(?![.,]\\d)").find(texto)
                ?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (n !in faltan || n in porNumero) continue
            porNumero[n] = aUrl(href) ?: continue
        }
        // Los que siguen sin dirección suelen ser filas con botón (no enlaces): se tocan una a una en un WebView
        // invisible, en segundo plano para no frenar la ficha. Al terminar, un aviso pide recargar la ficha.
        val sinUrl = faltan.filter { it !in porNumero }.take(60)
        if (sinUrl.isNotEmpty() && buscandoPorClic.add(urlManga)) {
            fondo.launch {
                try {
                    val hallados = kotlinx.coroutines.withTimeoutOrNull(20_000L + sinUrl.size * 5_000L) {
                        ExtractorWeb.clicCapitulos(ctx, urlManga, h, sinUrl)
                    }.orEmpty()
                    porClic[urlManga] = (porClic[urlManga].orEmpty() + hallados)
                    if (hallados.isNotEmpty()) com.example.lector.ui.Avisos.mostrar(
                        "Se encontraron ${hallados.size} capítulos bloqueados de «${manga.title}». Recarga la ficha para verlos."
                    )
                } finally {
                    // No se vuelve a intentar con este manga hasta dentro de 6 h.
                    kotlinx.coroutines.delay(6 * 3_600_000L); buscandoPorClic.remove(urlManga)
                }
            }
        }
        return porNumero.entries.sortedByDescending { it.key }.map { (n, url) -> nuevo(n, url, vecinoDe(n)) }
    }

    private suspend fun paginasDe(fuente: FuenteUI, capitulo: CapituloFuente, urlManga: String = ""): List<Page> {
        // La clave lleva el manga y el memo: con solo «fuente|url del capítulo», dos mangas cuyos capítulos comparten
        // dirección (p. ej. «?cap=12», con el manga en el memo) recibían las páginas del primero que se abrió.
        val clave = "${fuente.id}|$urlManga|${capitulo.url}|${capitulo.memo.orEmpty()}"
        synchronized(paginasCache) { paginasCache[clave] }?.let { return it }
        val src = fuenteReal(fuente)
        val deExt = runCatching { src.getPageList(sCapitulo(capitulo)) }
        deExt.exceptionOrNull()?.let {
            // Cancelado, o «429/503» (la web pide esperar): eso lo maneja conReintentos, no el WebView.
            if (it is kotlinx.coroutines.CancellationException || it.message.orEmpty().let { m -> "429" in m || "503" in m }) throw it
        }
        val lista = deExt.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: paginasPorWeb(src, capitulo)
            ?: deExt.getOrThrow() // ni la extensión ni el WebView: se muestra el error de siempre
        synchronized(paginasCache) { paginasCache[clave] = lista }
        return lista
    }

    // Imagen → página donde se encontró (Referer): las del plan B viven en otro dominio y su servidor lo exige.
    private val refererWeb = ConcurrentHashMap<String, String>()

    /** Plan B (ver [ExtractorWeb]): la extensión no dio páginas, se lee el capítulo como lo vería el navegador. */
    private suspend fun paginasPorWeb(src: CatalogueSource, capitulo: CapituloFuente): List<Page>? {
        val http = src as? HttpSource ?: return null
        val url = runCatching { http.getChapterUrl(sCapitulo(capitulo)) }.getOrNull()?.takeIf { it.startsWith("http") }
            ?: return null
        val h = runCatching { http.headers.names().associateWith { http.headers[it].orEmpty() } }.getOrDefault(emptyMap())
        val r = ExtractorWeb.extraer(ctx, url, h) ?: return null
        if (r.imagenes.isEmpty()) { if (r.bloqueado) throw CapituloBloqueado(); return null }
        Log.i("MotorExt", "Plan B WebView: ${r.imagenes.size} páginas en ${r.urlFinal}")
        r.imagenes.forEach { refererWeb[it] = r.urlFinal }
        return r.imagenes.mapIndexed { i, img -> Page(i, r.urlFinal, img) }
    }

    private fun bytesPlanB(src: HttpSource, url: String): ByteArray? {
        val referer = refererWeb[url] ?: return null
        val cli = clienteGeneral() ?: src.client
        val pedido = okhttp3.Request.Builder().url(url)
            .header("User-Agent", src.headers["User-Agent"] ?: "Mozilla/5.0")
            .header("Referer", referer)
            .header("Accept", "image/avif,image/webp,image/*,*/*;q=0.8")
            .build()
        return cli.newCall(pedido).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP error ${r.code}")
            r.body.bytes()
        }
    }

    override suspend fun cantidadPaginas(fuente: FuenteUI, capitulo: CapituloFuente, urlManga: String): Int =
        withContext(Dispatchers.IO) { paginasDe(fuente, capitulo, urlManga).size }

    override suspend fun imagenPagina(fuente: FuenteUI, capitulo: CapituloFuente, indice: Int, urlManga: String): ByteArray =
        withContext(Dispatchers.IO) {
            val src = fuenteReal(fuente) as? HttpSource ?: error("${fuente.nombre} no es una fuente web")
            val pagina = conReintentos { paginasDe(fuente, capitulo, urlManga) }.getOrNull(indice) ?: error("Página $indice fuera de rango")
            // Como mucho 2 peticiones a la vez a la misma web (descargas + lectura): así no salta el «429».
            semaforo(fuente.id).withPermit {
                conReintentos {
                    if (pagina.imageUrl.isNullOrEmpty()) pagina.imageUrl = src.getImageUrl(pagina)
                    datosIncrustados(pagina.imageUrl) ?: pagina.imageUrl?.let { bytesPlanB(src, it) } ?: (if (ext.sinAhorro(fuente.id)) null else ahorroDatos(pagina.imageUrl)) ?: src.getImage(pagina).use { it.body.bytes() }
                }
            }
        }

    /**
     * Ahorro de datos (como el «Data saver» de Komikku con wsrv.nl): la imagen se pide recomprimida en WebP de 1080 px.
     * Si el servicio no puede traerla (webs que exigen sus cabeceras), null y se pide normal.
     */
    private fun ahorroDatos(url: String?): ByteArray? {
        if (url.isNullOrBlank() || !url.startsWith("http")) return null
        if (!ctx.getSharedPreferences("lector", Context.MODE_PRIVATE).getBoolean("ahorro_datos", false)) return null
        val cli = clienteGeneral() ?: return null
        val pedido = okhttp3.Request.Builder()
            .url("https://wsrv.nl/?url=" + java.net.URLEncoder.encode(url, "UTF-8") + "&w=1080&q=65&output=webp&we").build()
        return runCatching { cli.newCall(pedido).execute().use { r -> if (r.isSuccessful) r.body.bytes().takeIf { it.size > 512 } else null } }.getOrNull()
    }

    private val semaforos = ConcurrentHashMap<Long, kotlinx.coroutines.sync.Semaphore>()
    private fun semaforo(id: Long) = semaforos.getOrPut(id) { kotlinx.coroutines.sync.Semaphore(2) }

    /**
     * «HTTP error 429» (demasiadas peticiones) o 503: la web pide esperar. Se reintenta solo con esperas crecientes
     * (2, 4, 8, 16, 30 s, con algo de azar) en vez de dar el capítulo por fallido.
     */
    private suspend fun <T> conReintentos(bloque: suspend () -> T): T {
        var espera = 2000L
        repeat(5) {
            try { return bloque() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                val m = e.message.orEmpty()
                if (!m.contains("429") && !m.contains("503")) throw e
                kotlinx.coroutines.delay(espera + (0..800).random())
                espera = (espera * 2).coerceAtMost(30_000)
            }
        }
        return bloque()
    }

    /**
     * Descarga como Komikku: cada página se guarda en su archivo al llegar (carpeta «.partes» junto al destino), 3 a la
     * vez; una página que falla no detiene a las demás, y si alguna falla la carpeta se conserva, así al reintentar
     * solo se bajan las que faltan. Las páginas ya cargadas al leer se copian de la caché, sin red. Cada página se
     * reintenta 3 veces (2, 4 y 8 s), y más si la web responde «429». Al final se empaqueta el .cbz.
     */
    override suspend fun descargarCbz(
        fuente: FuenteUI, capitulo: CapituloFuente, destino: File, urlManga: String, progreso: (Int, Int) -> Unit,
    ): Unit = withContext(Dispatchers.IO) {
        val total = conReintentos { paginasDe(fuente, capitulo, urlManga) }.size
        require(total > 0) { "El capítulo no tiene páginas" }
        val partes = File(destino.parentFile, destino.name + ".partes").apply { mkdirs() }
        // Páginas ya bajadas en un intento anterior (y fuera las que sobren si el capítulo cambió en la web).
        partes.listFiles()?.forEach { p -> if (p.name.endsWith(".tmp") || (p.name.substringBefore('.').toIntOrNull() ?: 0) !in 1..total) p.delete() }
        val yaBajadas = partes.list().orEmpty().mapNotNullTo(HashSet()) { it.substringBefore('.').toIntOrNull()?.minus(1) }
        fun hecha(n: Int) = n in yaBajadas
        // Mismo id que el visor (OrigenFuente): así se aprovechan las páginas ya leídas, y nunca las de otro manga.
        val idCap = "s:${fuente.id}|$urlManga|${capitulo.url}" + (capitulo.memo?.let { "|" + it.hashCode() } ?: "")
        val hechas = java.util.concurrent.atomic.AtomicInteger((0 until total).count { hecha(it) })
        val fallos = java.util.concurrent.atomic.AtomicInteger(0)
        var ultimoError: String? = null
        progreso(hechas.get(), total)
        val cupo = kotlinx.coroutines.sync.Semaphore(3)
        coroutineScope {
            for (n in 0 until total) {
                if (hecha(n)) continue
                launch {
                    cupo.withPermit {
                        val r = runCatching {
                            com.example.lector.ui.CacheBytes.leer(idCap, n) ?: reintentar3 { imagenPagina(fuente, capitulo, n, urlManga) }
                        }
                        val bytes = r.getOrNull()
                        if (bytes == null) {
                            val e = r.exceptionOrNull()
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            fallos.incrementAndGet(); ultimoError = e?.message
                            return@withPermit
                        }
                        val ext = when {
                            bytes.size > 4 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "png"
                            bytes.size > 12 && bytes[0] == 'R'.code.toByte() && bytes[8] == 'W'.code.toByte() -> "webp"
                            else -> "jpg"
                        }
                        val f = File(partes, "%04d.%s".format(n + 1, ext))
                        val tmp = File(partes, f.name + ".tmp")
                        tmp.writeBytes(bytes)
                        tmp.renameTo(f)
                        progreso(hechas.incrementAndGet(), total)
                    }
                }
            }
        }
        if (fallos.get() > 0) {
            error("Fallaron ${fallos.get()} de $total páginas (${ultimoError ?: "error"}). Al reintentar solo se bajan esas.")
        }
        val tmpZip = File(destino.parentFile, destino.name + ".tmp")
        try {
            ZipOutputStream(tmpZip.outputStream().buffered()).use { zip ->
                zip.setLevel(java.util.zip.Deflater.NO_COMPRESSION) // las imágenes ya vienen comprimidas
                partes.listFiles()?.filter { !it.name.endsWith(".tmp") }?.sortedBy { it.name }?.forEach { f ->
                    zip.putNextEntry(ZipEntry(f.name)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
                }
            }
            destino.delete()
            check(tmpZip.renameTo(destino)) { "No se pudo guardar el archivo" }
            partes.deleteRecursively()
        } finally {
            tmpZip.delete()
        }
        Unit
    }

    /** Como Komikku: 3 reintentos con esperas de 2, 4 y 8 s para cualquier error de red. */
    private suspend fun <T> reintentar3(bloque: suspend () -> T): T {
        repeat(3) { intento ->
            try { return bloque() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {
                kotlinx.coroutines.delay((2L shl intento) * 1000)
            }
        }
        return bloque()
    }

    // Como Komikku (WebViewActivity con source.getChapterUrl): antes se pegaba la ruta interna del capítulo al dominio
    // y webs como Olympus daban «404 Page not found».
    override fun urlCapitulo(fuente: FuenteUI, capitulo: CapituloFuente): String? = runCatching {
        (fuenteReal(fuente) as? HttpSource)?.getChapterUrl(sCapitulo(capitulo))?.takeIf { it.startsWith("http") }
    }.getOrNull()

    override fun urlManga(fuente: FuenteUI, manga: MangaFuente): String? = runCatching {
        (fuenteReal(fuente) as? HttpSource)?.getMangaUrl(sManga(fuente, manga))?.takeIf { it.startsWith("http") }
    }.getOrNull()

    private val cabecerasCache = ConcurrentHashMap<Long, Map<String, String>>()

    /** Tras cambiar los ajustes de una fuente (dominio…): descarta cabeceras y listas de páginas guardadas. */
    fun olvidar() {
        cabecerasCache.clear()
        synchronized(paginasCache) { paginasCache.clear() }
    }

    override suspend fun bytesImagen(fuenteId: Long, url: String): ByteArray? = withContext(Dispatchers.IO) {
        val f = ext.fuente(fuenteId) ?: return@withContext null
        val src = runCatching { fuenteReal(f) as? HttpSource }.getOrNull() ?: return@withContext null
        val absoluta = if (url.startsWith("http")) url else src.baseUrl.trimEnd('/') + "/" + url.trimStart('/')
        val pedido = okhttp3.Request.Builder().url(absoluta).headers(src.headers)
            .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8").apply {
                if (src.headers["Referer"].isNullOrBlank()) header("Referer", src.baseUrl.trimEnd('/') + "/")
            }.build()
        // 1) Cliente general (mismas cookies, sin el freno de la extensión). Muchas extensiones limitan a «1 petición
        //    cada 2 s» (p. ej. Ikigai): las portadas iban en esa cola, salían grises y además frenaban la ficha.
        // 2) Si no da una imagen de verdad, el cliente de la extensión (por si sus interceptores hacen falta).
        // 3) Si tampoco, el WebView (ver [ExtractorWeb.imagen]): portadas tras Cloudflare o que exigen JS/cookies.
        val general = clienteGeneral()?.let { cli ->
            // await: si la portada sale de la pantalla se corta la petición (antes seguía bajando para nada).
            runCatching { cli.newCall(pedido).await().use { r -> if (r.isSuccessful) r.body.bytes() else null } }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
        }
        if (general != null && esImagen(general)) return@withContext general
        val propio = runCatching { src.client.newCall(pedido).await().use { r -> if (r.isSuccessful) r.body.bytes() else null } }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
        if (propio != null && esImagen(propio)) return@withContext propio
        ExtractorWeb.imagen(ctx, absoluta, src.baseUrl)?.takeIf { esImagen(it) }
    }

    /** ¿Son bytes de imagen que Android sabe pintar (JPEG, PNG, GIF, WebP, AVIF/HEIF)? Una página HTML de error o de Cloudflare no lo es. */
    private fun esImagen(b: ByteArray): Boolean {
        if (b.size < 12) return false
        fun en(i: Int, t: String) = t.indices.all { b[i + it] == t[it].code.toByte() }
        return (b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) || en(1, "PNG") || en(0, "GIF8") ||
            (en(0, "RIFF") && en(8, "WEBP")) || en(4, "ftyp")
    }

    override suspend fun relacionados(fuente: FuenteUI, manga: MangaFuente): List<MangaFuente> = withContext(Dispatchers.IO) {
        val s = fuenteReal(fuente)
        val res = java.util.Collections.synchronizedList(ArrayList<MangaFuente>())
        // Como Komikku: lo que dé la extensión (y su búsqueda por palabras clave), como mucho 15 s.
        kotlinx.coroutines.withTimeoutOrNull(15_000) {
            runCatching {
                s.getRelatedMangaList(sManga(fuente, manga), {}) { (_, lista), _ ->
                    lista.forEach { res += MangaFuente(it.url, it.title, it.thumbnail_url, it.memo.aTexto()) }
                }
            }
        }
        res.toList().filter { it.url != manga.url }.distinctBy { it.url }.take(20)
    }

    override fun clienteGeneral(): okhttp3.OkHttpClient? =
        runCatching { uy.kohesive.injekt.Injekt.get<NetworkHelper>().client }.getOrNull()

    private fun calcularCabeceras(fuente: FuenteUI): Map<String, String> = runCatching {
        val h = (fuenteReal(fuente) as? HttpSource)?.headers ?: return@runCatching emptyMap<String, String>()
        h.names().associateWith { h[it].orEmpty() }
    }.getOrDefault(emptyMap())

    /**
     * Versión rápida, segura para el hilo de la interfaz: solo responde si la extensión ya está cargada
     * (cargar un APK tarda cientos de ms). Si no, devuelve vacío; usa [cabecerasCargando] fuera del hilo principal.
     */
    override fun cabeceras(fuente: FuenteUI): Map<String, String> {
        cabecerasCache[fuente.id]?.let { return it }
        val e = ext.instaladas.firstOrNull { it.pkg == fuente.pkg } ?: return emptyMap()
        if (CargadorExt.yaCargada(e) == null) return emptyMap()
        return calcularCabeceras(fuente).also { if (it.isNotEmpty()) cabecerasCache[fuente.id] = it }
    }

    override suspend fun cabecerasCargando(fuente: FuenteUI): Map<String, String> {
        cabecerasCache[fuente.id]?.let { return it }
        return withContext(Dispatchers.IO) {
            calcularCabeceras(fuente).also { if (it.isNotEmpty()) cabecerasCache[fuente.id] = it }
        }
    }
}

/**
 * Qué fuentes están trabajando ahora mismo, y el freno para las que se descontrolan (sin cerrar la app ni la
 * extensión): si una tarda demasiado o la memoria se acerca al límite, su hilo queda marcado y la siguiente petición
 * de red que haga falla con IOException (ver [CorteRed]). Las extensiones que entran en bucle suelen pedir página tras
 * página, así que el bucle se corta solo y la extensión sigue sirviendo para lo demás. Mientras no hay fuentes
 * trabajando, no se vigila nada (no gasta).
 */
object FuentesEnUso {
    class Tarea(val id: Long, val nombre: String, val hilo: Thread)
    val tareas = java.util.concurrent.ConcurrentHashMap<Thread, Tarea>()
    val activas: Map<Long, String> get() = tareas.values.associate { it.id to it.nombre }
    private val abortados: MutableSet<Thread> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    @Volatile private var vigilando = false
    var alLiberarMemoria: () -> Unit = {}

    fun abortado(t: Thread = Thread.currentThread()) = t in abortados

    /** Frena las tareas de esa fuente (o todas con null). */
    fun abortar(id: Long?) {
        tareas.values.filter { id == null || it.id == id }.forEach { abortados.add(it.hilo) }
    }

    inline fun <T> con(f: FuenteUI, bloque: () -> T): T {
        val h = Thread.currentThread()
        tareas[h] = Tarea(f.id, f.nombre, h)
        vigilar()
        try { return bloque() } finally { tareas.remove(h); soltar(h) }
    }

    fun soltar(h: Thread) { abortados.remove(h) }

    /** Vigía de memoria: cada medio segundo, solo mientras hay fuentes trabajando. */
    fun vigilar() {
        if (vigilando) return
        vigilando = true
        Thread {
            val rt = Runtime.getRuntime()
            while (tareas.isNotEmpty()) {
                val usada = rt.totalMemory() - rt.freeMemory()
                if (usada > rt.maxMemory() * 0.8) {
                    android.util.Log.w("LectorPrueba", "memoria al ${usada * 100 / rt.maxMemory()} %: freno ${activas.values}")
                    alLiberarMemoria()
                    abortar(null)
                }
                Thread.sleep(500)
            }
            vigilando = false
        }.apply { isDaemon = true; name = "vigia-memoria" }.start()
    }
}

/** Interceptor que corta las peticiones de un hilo frenado por [FuentesEnUso]. */
object CorteRed : okhttp3.Interceptor {
    override fun intercept(chain: okhttp3.Interceptor.Chain): okhttp3.Response {
        if (FuentesEnUso.abortado()) throw java.io.IOException("Cancelado: la fuente tardaba demasiado o gastaba demasiada memoria")
        val r = chain.proceed(com.example.lector.ui.PruebaMemoria.peticion(chain.request()))
        if (com.example.lector.ui.PruebaMemoria.activa) Log.i(
            "LectorPrueba", "red ${r.code} ${r.header("Content-Length") ?: "?"} pedido=${chain.request().header("Range") ?: "entero"} " +
                "dado=${r.header("Content-Range") ?: "-"} cache=${r.cacheResponse != null} ${r.request.url.encodedPath.takeLast(60)}",
        )
        return r
    }
}

/**
 * Imagen incrustada en la propia dirección («data:image/webp;base64,…»): algunas fuentes (p. ej. BarManga) la usan
 * para la última página. OkHttp solo descarga http/https, así que se decodifica aquí, como hace Mihon.
 */
internal fun datosIncrustados(url: String?): ByteArray? {
    if (url == null || !url.startsWith("data:", ignoreCase = true)) return null
    val coma = url.indexOf(',').takeIf { it > 0 } ?: return null
    val cabecera = url.substring(5, coma)
    val datos = url.substring(coma + 1)
    return runCatching {
        if (cabecera.endsWith(";base64", ignoreCase = true)) android.util.Base64.decode(datos, android.util.Base64.DEFAULT)
        else java.net.URLDecoder.decode(datos, "UTF-8").toByteArray()
    }.getOrNull()
}
