package com.example.lector

import android.content.Context
import com.example.lector.ext.CapituloFuente
import com.example.lector.ext.ExtManager
import com.example.lector.ext.MangaFuente
import com.example.lector.ext.Motor
import com.example.lector.ui.Avisos
import com.example.lector.ui.plural
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Capítulos de un manga sobre los que se actúa. */
class CapitulosDe(val fuenteId: Long, val urlManga: String, val urls: Collection<String>)

/**
 * Marcar leído y descargar, igual desde cualquier sitio (ficha, Novedades, Historial, Biblioteca, Inicio y la notificación):
 * marca, borra la descarga si así lo pide el ajuste, pone al día «leídos / total» y sube el progreso a los seguimientos.
 * Corre aparte de la pantalla: sigue aunque cambies de pestaña y no la congela.
 */
object AccionesCapitulos {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Marca (o desmarca) capítulos y hace lo que va detrás. [aviso] se muestra al terminar. */
    fun marcar(ctx: Context, lista: List<CapitulosDe>, leido: Boolean, aviso: String? = null) {
        val app = ctx.applicationContext
        val ext = ExtManager.obtener(app)
        // La marca se ve al momento; lo demás abre archivos y va en segundo plano.
        lista.forEach { if (leido) ext.marcarLeidos(it.fuenteId, it.urlManga, it.urls) else ext.desmarcarLeidos(it.fuenteId, it.urlManga, it.urls) }
        scope.launch {
            val avances = trasMarcar(app, lista, leido)
            aviso?.let { Avisos.mostrar(it) }
            subirProgreso(app, avances)
        }
    }

    /** Lo que va detrás de marcar a mano, salvo subirlo a internet: devuelve los avances (id del cómic → capítulo) para [subirProgreso]. */
    fun trasMarcar(ctx: Context, lista: List<CapitulosDe>, leido: Boolean): List<Pair<String, Int>> {
        val alm = Almacen.obtener(ctx)
        val ext = ExtManager.obtener(ctx)
        val progresos = HashMap<String, Pair<Int, Int>>()
        val avances = ArrayList<Pair<String, Int>>()
        var borradas = false
        lista.forEach { m ->
            if (m.urls.isEmpty()) return@forEach
            if (leido && alm.borrarAlMarcar) {
                val fuera = m.urls.filter { u -> (alm.borrarMarcados || !ext.esMarcado(m.fuenteId, m.urlManga, u)) && alm.estaDescargado(m.fuenteId, m.urlManga, u) }
                if (fuera.isNotEmpty()) { alm.borrarDescargas(m.fuenteId, m.urlManga, fuera); borradas = true }
            }
            val comic = alm.comicEnLinea(m.fuenteId, m.urlManga) ?: return@forEach
            val caps = CacheFichas.leer(m.fuenteId, m.urlManga)?.capitulos.orEmpty()
            val todos: Collection<String> = if (caps.isNotEmpty()) caps.map { it.url } else alm.capitulosConocidos(m.fuenteId, m.urlManga)
            if (todos.isNotEmpty()) progresos[comic.id] = todos.count { ext.esLeido(m.fuenteId, m.urlManga, it) } to todos.size
            if (leido && alm.segAlMarcar) {
                val elegidas = m.urls.toHashSet()
                caps.filter { it.url in elegidas }.maxOfOrNull { it.numero }?.takeIf { it > 0f }?.let { avances += comic.id to it.toInt() }
            }
        }
        alm.actualizarProgresos(progresos)
        if (borradas) scope.launch(Dispatchers.Main) { Descargas.version.value++ }
        return avances
    }

    /** Sube el progreso a AniList y a los demás servicios vinculados (nunca lo baja). */
    suspend fun subirProgreso(ctx: Context, avances: List<Pair<String, Int>>) = withContext(Dispatchers.IO) {
        val alm = Almacen.obtener(ctx)
        // Primero se apunta todo aquí: si la red tarda o Android corta, queda pendiente y se sube después.
        avances.forEach { (id, n) -> Seguidores.apuntar(ctx, id, n); alm.apuntarSeguimiento(id, n) }
        avances.forEach { (id, n) ->
            try {
                Seguidores.avanzar(ctx, id, n)
                if (id in alm.sincronizacionesPendientes()) alm.sincronizarAnilist(id)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Lector", "progreso sin subir", e) }
        }
    }

    /**
     * Al terminar un capítulo en el lector: cuenta los leídos sobre la lista completa del manga ([enLector] puede venir
     * filtrada) y sube el progreso. Sigue aunque salgas en ese momento.
     */
    fun terminado(ctx: Context, fuenteId: Long, urlManga: String, enLector: List<CapituloFuente>, numero: Float) {
        val app = ctx.applicationContext
        scope.launch {
            val alm = Almacen.obtener(app)
            val ext = ExtManager.obtener(app)
            val comic = alm.comicEnLinea(fuenteId, urlManga) ?: return@launch
            val todos = CacheFichas.leer(fuenteId, urlManga)?.capitulos?.takeIf { it.isNotEmpty() } ?: enLector
            val leidos = todos.count { ext.esLeido(fuenteId, urlManga, it.url) }
            alm.actualizarProgresoEnLinea(fuenteId, urlManga, leidos, todos.size)
            subirProgreso(app, listOf(comic.id to (if (numero > 0f) numero.toInt() else leidos)))
        }
    }

    /** Gesto «Anteriores leídos»: los que van antes de [capUrl] en la lista del manga (viene del más nuevo al más viejo). */
    fun marcarAnteriores(ctx: Context, fuenteId: Long, urlManga: String, capUrl: String) {
        val app = ctx.applicationContext
        scope.launch {
            val ext = ExtManager.obtener(app)
            val caps = CacheFichas.leer(fuenteId, urlManga)?.capitulos.orEmpty()
            val i = caps.indexOfFirst { it.url == capUrl }
            if (i < 0) { Avisos.mostrar("Abre el manga una vez para poder marcar los anteriores"); return@launch }
            val urls = caps.drop(i + 1).map { it.url }.filter { !ext.esLeido(fuenteId, urlManga, it) }
            if (urls.isEmpty()) { Avisos.mostrar("Los anteriores ya estaban leídos"); return@launch }
            marcar(app, listOf(CapitulosDe(fuenteId, urlManga, urls)), true, plural(urls.size, "anterior marcado como leído", "anteriores marcados como leídos"))
        }
    }

    /** Marca series enteras de la biblioteca (de fuentes y cómics del celular). */
    fun marcarSeries(ctx: Context, lista: List<Comic>, leido: Boolean) {
        val app = ctx.applicationContext
        scope.launch {
            val alm = Almacen.obtener(app)
            val (enLinea, locales) = lista.partition { it.enLinea }
            locales.forEach { c -> alm.actualizarComic(c.id) { it.copy(ultimaPagina = if (leido) (it.paginas - 1).coerceAtLeast(0) else 0) } }
            val grupos = enLinea.mapNotNull { c ->
                val url = c.urlManga.orEmpty()
                val urls = CacheFichas.leer(c.fuenteId, url)?.capitulos.orEmpty().mapTo(HashSet()) { it.url }.also { it += alm.capitulosConocidos(c.fuenteId, url) }
                if (urls.isEmpty()) null else CapitulosDe(c.fuenteId, url, urls)
            }
            val sinDatos = enLinea.size - grupos.size
            marcar(
                app, grupos, leido,
                if (sinDatos > 0) plural(sinDatos, "manga aún no tiene", "mangas aún no tienen") + " la lista de capítulos: ábrelos o busca actualizaciones"
                else if (leido) "Marcado como leído" else "Marcado como no leído",
            )
        }
    }

    /** Pone en la cola los capítulos de varias series (pide la lista a cada fuente). [maximo] por serie; null = todos. */
    fun descargarSeries(ctx: Context, lista: List<Comic>, soloNoLeidos: Boolean, maximo: Int?) {
        val app = ctx.applicationContext
        val ext = ExtManager.obtener(app)
        val motor = Motor.actual
        val enLinea = lista.filter { it.enLinea }
        if (enLinea.isEmpty()) { Avisos.mostrar("Los cómics locales ya están en el teléfono"); return }
        if (motor == null) { Avisos.mostrar("Las fuentes aún se están cargando"); return }
        Avisos.mostrar("Preparando ${plural(enLinea.size, "manga", "mangas")}…")
        scope.launch(Dispatchers.Main) {
            var total = 0; var fallos = 0
            enLinea.forEach { c ->
                val url = c.urlManga.orEmpty()
                val f = ext.fuente(c.fuenteId)
                if (f == null) { fallos++; return@forEach }
                val ficha = try { motor.ficha(f, MangaFuente(url, c.titulo, c.portadaUrl)) } catch (e: CancellationException) { throw e } catch (e: Throwable) { null } // también los Error de una extensión rota
                if (ficha == null) { fallos++; return@forEach }
                var caps = ficha.capitulos.asReversed().filter { !soloNoLeidos || !ext.esLeido(f.id, url, it.url) }
                if (maximo != null) caps = caps.take(maximo)
                total += Descargas.encolar(app, f, url, c.titulo, caps, avisar = false)
            }
            val hecho = if (total > 0) plural(total, "capítulo", "capítulos") + " en la cola de descargas" else "No había capítulos que descargar"
            val mal = "No se pudo leer la lista de " + plural(fallos, "manga", "mangas")
            Avisos.mostrar(if (fallos == 0) hecho else if (total == 0) mal else "$hecho · ${mal.replaceFirstChar { it.lowercase() }}")
        }
    }

    /** Pone en la cola capítulos de Novedades. */
    fun descargarNovedades(ctx: Context, filas: List<ActualizacionCap>) {
        val app = ctx.applicationContext
        scope.launch {
            val ext = ExtManager.obtener(app)
            var n = 0; var sinFuente = 0
            filas.groupBy { it.fuenteId to it.urlManga }.forEach { (k, caps) ->
                val f = ext.fuente(k.first)
                if (f == null) { sinFuente++; return@forEach }
                val lista = caps.map { CacheFichas.conMemo(it.fuenteId, it.urlManga, CapituloFuente(it.capUrl, it.capNombre, it.capFecha, it.scanlator, it.capNumero)) }.asReversed()
                n += withContext(Dispatchers.Main) { Descargas.encolar(app, f, k.second, caps.first().titulo, lista, avisar = false) }
            }
            Avisos.mostrar(
                if (n > 0) plural(n, "capítulo", "capítulos") + " en la cola de descargas"
                else if (sinFuente > 0) "Esa fuente no está disponible ahora" else "Ya estaban descargados",
            )
        }
    }
}
