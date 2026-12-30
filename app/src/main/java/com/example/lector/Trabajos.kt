package com.example.lector

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.lector.ext.ExtManager
import com.example.lector.ext.FuentesEnUso
import com.example.lector.ext.MangaFuente
import com.example.lector.ext.Motor
import com.example.lector.ui.Avisos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Estado de la búsqueda de capítulos nuevos (lo leen las pantallas: «Revisando 3 de 20…»). */
object Actualizador {
    var corriendo by mutableStateOf(false)
        internal set
    var hechas by mutableIntStateOf(0)
        internal set
    var total by mutableIntStateOf(0)
        internal set
    var actual by mutableStateOf<String?>(null)
        internal set

    /** Cada cuánto se revisa sola al abrir la pestaña Actualizaciones (si no hay revisión automática). */
    const val INTERVALO_MS = 6L * 60 * 60 * 1000

    private const val AHORA = "actualizar_ahora"

    /** Para [iniciar]: solo los mangas sin categoría, los de una fuente o los de un estado (como agrupa las pestañas la Biblioteca). */
    const val SIN_CATEGORIA = "sin_categoria"
    const val DE_FUENTE = "fuente:"
    const val DE_ESTADO = "estado:"

    /** Busca capítulos nuevos ya (en un trabajo de fondo: sigue aunque salgas de la app). [categoria] = solo esa (o uno de los grupos de arriba). */
    fun iniciar(ctx: Context, categoria: String? = null, avisar: Boolean = true) {
        if (corriendo) return
        corriendo = true
        cancelado = false
        hechas = 0; total = 0; actual = null
        val req = OneTimeWorkRequestBuilder<TrabajoActualizar>()
            .addTag(ETIQUETA)
            .setInputData(workDataOf("categoria" to categoria, "manual" to true, "avisar" to avisar))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(AHORA, ExistingWorkPolicy.KEEP, req)
    }

    /** La revisión en curso (manual, periódica o al abrir la pestaña): cancelarla la corta del todo. */
    @Volatile internal var trabajo: kotlinx.coroutines.Job? = null
    @Volatile internal var cancelado = false

    // Como LibraryUpdateJob.stop de Komikku: para TODA revisión en marcha, no solo la manual, y no deja que los mangas
    // que estaban a medio pedir guarden nada al volver.
    fun cancelar(ctx: Context) {
        cancelado = true
        trabajo?.cancel()
        WorkManager.getInstance(ctx).cancelUniqueWork(AHORA)
        WorkManager.getInstance(ctx).cancelAllWorkByTag(ETIQUETA)
        corriendo = false
        actual = null
        Notificaciones.quitar(ctx, Notificaciones.ID_ACTUALIZANDO)
    }

    const val ETIQUETA = "revision_biblioteca"
}

/** Lo que va dejando una revisión. Vive fuera de ella: si Android la corta a la mitad, se avisa y se guarda lo que ya encontró. */
class AvanceRevision {
    val porManga: MutableList<NuevosDeManga> = java.util.Collections.synchronizedList(ArrayList())
    val errores: MutableList<ErrorActualizacion> = java.util.Collections.synchronizedList(ArrayList())
    /** Títulos ya mirados (con suerte o sin ella). */
    val vistos: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Cuántos había que revisar, y cuántos se saltaron por los ajustes. */
    @Volatile var total = 0
    @Volatile var saltados = 0
    @Volatile var empezada = false
}

/**
 * Revisa los mangas en línea de la biblioteca buscando capítulos nuevos (como LibraryUpdateJob de Komikku):
 * anota las novedades, actualiza autor/estado/géneros, «leídos / total», la fecha de revisión, guarda los errores
 * y, si está activado, pone en la cola de descargas los capítulos nuevos.
 */
object RevisorBiblioteca {
    /** [automatica]: sin nadie esperando. [vistosDesde]: no repite los mangas revisados después de ese momento. */
    suspend fun revisar(
        ctx: Context, categoria: String?, avance: AvanceRevision, automatica: Boolean, vistosDesde: Long,
        alProgreso: suspend (hechas: Int, total: Int, titulo: String?) -> Unit,
    ): Unit = withContext(Dispatchers.IO) {
        Actualizador.cancelado = false
        Actualizador.trabajo = coroutineContext[kotlinx.coroutines.Job]
        val alm = Almacen.obtener(ctx)
        val ext = ExtManager.obtener(ctx)
        ext.esperarListo()
        val motor = Motor.actual ?: error("El motor de fuentes no está listo")
        val asign = alm.asignaciones()
        val zona = java.time.ZoneId.systemDefault()
        val actExcl = alm.idsDe(alm.actCatExcluidas)
        val descExcl = alm.idsDe(alm.descCatExcluidas)
        val cats = alm.categorias().mapTo(HashSet()) { it.id }
        fun entra(c: Comic): Boolean {
            val suyas = asign[c.id].orEmpty()
            return when {
                categoria == null -> true
                categoria == Actualizador.SIN_CATEGORIA -> suyas.none { it in cats }
                categoria.startsWith(Actualizador.DE_FUENTE) -> "${c.fuenteId}" == categoria.removePrefix(Actualizador.DE_FUENTE)
                categoria.startsWith(Actualizador.DE_ESTADO) -> estadoPublicacion(c.estado) == categoria.removePrefix(Actualizador.DE_ESTADO)
                else -> categoria in suyas
            }
        }
        val unaCategoria = categoria != null && !categoria.startsWith(Actualizador.DE_FUENTE) && !categoria.startsWith(Actualizador.DE_ESTADO)
        val finDeHoy = java.time.LocalDate.now(zona).plusDays(1).atStartOfDay(zona).toInstant().toEpochMilli()
        val candidatos = alm.cargar().filter { it.enLinea && entra(it) && it.ultimaRevision < vistosDesde }
        val conError = alm.erroresActualizacion.mapTo(HashSet()) { it.titulo }
        val lista = candidatos.filter { c ->
                // Categorías excluidas de la revisión global (al revisar una categoría a mano no se aplica).
                (unaCategoria || actExcl.isEmpty() || asign[c.id].orEmpty().none { it in actExcl }) &&
                // Saltar los terminados (estado «Completado» y nada por leer), como la opción de Komikku.
                !(alm.actSaltarTerminados && c.estado == 2 && c.sinLeer == 0 && c.paginas > 0) &&
                !(alm.actSaltarSinLeer && c.sinLeer > 0) &&
                !(alm.actSaltarNoEmpezados && c.paginas > 0 && c.ultimaPagina == 0) &&
                // Como Komikku: lo que la fuente marca «solo una vez» no se vuelve a pedir, y con la revisión inteligente
                // se saltan los que no esperan capítulo hasta después de hoy.
                !(c.soloUnaVez && c.paginas > 0) &&
                !(alm.actInteligente && c.proximaRevision > finDeHoy)
        // Primero los que llevan más tiempo sin mirarse: si se corta a la mitad, la siguiente empieza por los que faltaron.
        }.sortedWith(compareBy({ it.titulo in conError }, { it.ultimaRevision }))
        avance.total = lista.size
        avance.saltados = candidatos.size - lista.size
        avance.empezada = true
        Actualizador.total = lista.size
        Actualizador.hechas = 0
        val hechas = AtomicInteger(0)
        val fuentes = ext.fuentes.associateBy { it.id }

        /** Revisa un manga. Devuelve false si su web no responde (o pide una verificación que no pasó). */
        suspend fun uno(c: Comic): Boolean {
            if (Actualizador.cancelado) throw CancellationException("Cancelada")
            val url = c.urlManga.orEmpty()
            val f = fuentes[c.fuenteId]
            var responde = true
            try {
                if (f == null) error("La fuente no está disponible (¿extensión desinstalada o sin confianza?)")
                Actualizador.actual = c.titulo
                val ficha = motor.ficha(f, MangaFuente(url, c.titulo, c.portadaUrl), soloCapitulos = true)
                // Si se canceló mientras la fuente respondía (las extensiones no siempre se pueden
                // interrumpir), lo que llegó se descarta.
                if (Actualizador.cancelado) throw CancellationException("Cancelada")
                val portada = ficha.detalle.portadaUrl ?: c.portadaUrl
                val n = alm.registrarCapitulos(c.fuenteId, url, c.titulo, portada, ficha.capitulos)
                // Lo primero, para que esté en el aviso aunque se corte justo aquí: ya cuentan como conocidos.
                if (n.isNotEmpty()) avance.porManga += NuevosDeManga(c.id, c.titulo, c.fuenteId, url, n)
                val detectados = alm.actualizaciones.filter { it.fuenteId == c.fuenteId && it.urlManga == url }.map { it.detectado }
                val proxima = com.example.lector.ui.actualizaciones.proximaRevision(ficha.capitulos.map { it.fecha }, detectados, zona)
                val d = ficha.detalle
                alm.aplicarRevision(
                    c.id, ficha.capitulos.count { ext.esLeido(c.fuenteId, url, it.url) }, ficha.capitulos.size,
                    d.autor, d.estado, d.generos, d.descripcion, d.portadaUrl,
                    ficha.capitulos.maxOfOrNull { it.fecha } ?: 0L, d.soloUnaVez, proxima,
                )
                if (n.isNotEmpty() && alm.descargarNuevos && asign[c.id].orEmpty().none { it in descExcl }) {
                    withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) { Descargas.encolar(ctx, f, url, c.titulo, n.asReversed(), avisar = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val m = e.message ?: e.javaClass.simpleName
                avance.errores += ErrorActualizacion(c.titulo, f?.nombre ?: ext.nombreDe(c.fuenteId), m)
                responde = !(com.example.lector.ext.sinConexion(e) || "429" in m || "503" in m || "Cloudflare" in m)
            }
            avance.vistos += c.titulo
            val h = hechas.incrementAndGet()
            Actualizador.hechas = h
            alProgreso(h, lista.size, c.titulo)
            return responde
        }

        // Como LibraryUpdateJob de Komikku: varias fuentes a la vez (5), pero cada fuente de una en una, para no
        // cargar una sola web con peticiones seguidas (menos «429» y bloqueos).
        val limite = Semaphore(5)
        // Como en la búsqueda global: la web que pide verificación y no la pasa se deja quieta un par de horas, en vez de abrir
        // un navegador invisible por cada manga suyo.
        withContext(FuentesEnUso.enMasa.asContextElement(FuentesEnUso.EnMasa(verificar = true))) {
            lista.groupBy { it.fuenteId }.values.map { suyos ->
                async {
                    var seguidos = 0
                    for (c in suyos) {
                        // Cuatro seguidos sin respuesta: esa web está caída. Sin nadie esperando, se deja para la próxima.
                        if (automatica && seguidos >= 4) break
                        limite.withPermit { if (uno(c)) seguidos = 0 else seguidos++ }
                    }
                }
            }.awaitAll()
        }
        Unit
    }

    /**
     * Guarda y avisa de lo que dejó una revisión, entera o cortada. [sigue]: es la continuación de otra que se cortó, así que
     * los errores de aquella siguen valiendo salvo para los mangas que ya se volvieron a mirar.
     */
    fun cerrar(ctx: Context, r: AvanceRevision, sigue: Boolean) {
        if (!r.empezada) return
        runCatching { com.example.lector.ext.CargadorExt.soltarViejas(sinUsar = 60_000) }
        val alm = Almacen.obtener(ctx)
        val errores = (if (sigue) alm.erroresActualizacion.filter { it.titulo !in r.vistos } else emptyList()) + r.errores.toList()
        alm.guardarErrores(errores)
        alm.marcarActualizado()
        alm.guardarPendiente() // biblioteca, historial y novedades
        // Notificaciones de «capítulos nuevos» y de errores (como LibraryUpdateNotifier de Komikku).
        Notificaciones.capitulosNuevos(ctx, r.porManga.toList().sortedByDescending { it.capitulos.size })
        Notificaciones.erroresRevision(ctx, errores.size)
    }
}

class TrabajoActualizar(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    // Como Komikku: «Actualizando biblioteca · 37 %», los títulos que se están pidiendo y un botón «Cancelar».
    private val recientes = ArrayDeque<String>()

    private fun info(hechas: Int, total: Int, titulo: String?): ForegroundInfo {
        if (titulo != null) synchronized(recientes) {
            recientes.remove(titulo); recientes.addFirst(titulo); while (recientes.size > 4) recientes.removeLast()
        }
        val pct = if (total > 0) " · ${hechas * 100 / total} %" else ""
        return Notificaciones.primerPlano(
            Notificaciones.ID_ACTUALIZANDO,
            Notificaciones.progreso(
                applicationContext, Notificaciones.CANAL_PROGRESO,
                "Actualizando biblioteca$pct",
                if (total > 0) "$hechas de $total" else "Preparando…",
                hechas, total, Notificaciones.DESTINO_ACTUALIZACIONES, Notificaciones.ID_ACTUALIZANDO,
                acciones = listOf(Notificaciones.cancelarRevision(applicationContext)),
                detalle = synchronized(recientes) { recientes.joinToString("\n") { it.take(40) } }.ifBlank { null },
            ),
        )
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = info(0, 0, null)

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        Notificaciones.crearCanales(ctx)
        val manual = inputData.getBoolean("manual", false)
        val avisar = inputData.getBoolean("avisar", true)
        val categoria = inputData.getString("categoria")
        Actualizador.corriendo = true
        // Con la app cerrada, Android 12 o más nuevo no deja ponerlo en primer plano y corta el trabajo a los 10 minutos: se
        // para antes por su cuenta y sigue en otra tanda por donde iba.
        val enPrimerPlano = runCatching { setForeground(getForegroundInfo()) }.isSuccess
        val r = AvanceRevision()
        val sigue = runAttemptCount > 0
        val inicio = System.currentTimeMillis()
        val vistosDesde = when {
            !manual -> inicio - Almacen.obtener(ctx).intervaloActualizacion.coerceAtLeast(1) * 1_800_000L // medio intervalo
            sigue -> inicio - 2 * 3_600_000L
            else -> Long.MAX_VALUE
        }
        return try {
            var ultimo = 0L
            val entera = withTimeoutOrNull(if (enPrimerPlano) 24 * 3_600_000L else 9 * 60_000L) {
                RevisorBiblioteca.revisar(ctx, categoria, r, automatica = !manual, vistosDesde = vistosDesde) { h, t, titulo ->
                    val ahora = System.currentTimeMillis()
                    if (enPrimerPlano && (ahora - ultimo > 700 || h == t)) {
                        ultimo = ahora
                        runCatching { setForeground(info(h, t, titulo)) }
                    }
                }
                true
            } == true
            if (!entera && runAttemptCount < 6) return Result.retry()
            if (manual && avisar && !(sigue && r.total == 0)) {
                val total = r.porManga.sumOf { it.capitulos.size }
                Avisos.mostrar(
                    buildString {
                        append(
                            when {
                                r.total == 0 && r.saltados > 0 -> "Nada que revisar ahora: tus ajustes saltan " + com.example.lector.ui.plural(r.saltados, "manga", "mangas")
                                r.total == 0 -> if (categoria == null) "Tu biblioteca no tiene mangas de fuentes en línea" else "Aquí no hay mangas que revisar"
                                total == 0 -> "Sin capítulos nuevos"
                                else -> com.example.lector.ui.plural(total, "capítulo nuevo", "capítulos nuevos")
                            },
                        )
                        if (r.errores.size > 0) append(" · " + com.example.lector.ui.plural(r.errores.size, "no se pudo revisar", "no se pudieron revisar"))
                    },
                )
            }
            // Las revisiones automáticas también miran si hay extensiones nuevas (como mucho cada 12 h).
            if (!manual) RevisorExtensiones.revisarSiToca(ctx)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (manual && avisar) Avisos.mostrar("No se pudo revisar: ${e.message ?: "error"}")
            Result.failure()
        } finally {
            // También si se cortó a medias: los capítulos que encontró ya cuentan como conocidos y no volverían a avisarse.
            if (!Actualizador.cancelado) runCatching { RevisorBiblioteca.cerrar(ctx, r, sigue) }
            Actualizador.corriendo = false
            Actualizador.actual = null
            Almacen.obtener(ctx).guardarBibliotecaYa()
            Notificaciones.quitar(ctx, Notificaciones.ID_ACTUALIZANDO)
        }
    }
}

/** Avisa de extensiones con versión nueva (como el aviso de Komikku). */
object RevisorExtensiones {
    suspend fun revisarSiToca(ctx: Context) {
        val alm = Almacen.obtener(ctx)
        if (!alm.revisarExtensiones) return
        if (System.currentTimeMillis() - alm.ultimaRevisionExt < 12L * 60 * 60 * 1000) return
        revisar(ctx)
    }

    suspend fun revisar(ctx: Context) {
        val alm = Almacen.obtener(ctx)
        val ext = ExtManager.obtener(ctx)
        ext.esperarListo()
        val pudo = runCatching { ext.actualizarListaAhora() }.isSuccess
        // Si no se pudo leer ningún listado (sin red), se vuelve a probar en la próxima ocasión y no dentro de 12 horas.
        val activos = ext.repos.count { it.activo }
        if (!pudo || (activos > 0 && ext.errores.size >= activos)) return
        alm.ultimaRevisionExt = System.currentTimeMillis()
        val con = ext.conActualizacion()
        if (con.isEmpty()) {
            Notificaciones.quitar(ctx, Notificaciones.ID_EXTENSIONES)
            return
        }
        Notificaciones.mostrar(
            ctx, Notificaciones.ID_EXTENSIONES,
            Notificaciones.base(ctx, Notificaciones.CANAL_EXTENSIONES)
                .setContentTitle(if (con.size == 1) "1 extensión con actualización" else "${con.size} extensiones con actualización")
                .setContentText(con.take(4).joinToString(", ") { it.nombre })
                .setContentIntent(Notificaciones.abrirApp(ctx, Notificaciones.DESTINO_EXTENSIONES, Notificaciones.ID_EXTENSIONES))
                .setAutoCancel(true)
                .build(),
        )
    }
}

class TrabajoExtensiones(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Notificaciones.crearCanales(applicationContext)
        runCatching { RevisorExtensiones.revisarSiToca(applicationContext) }
        // De paso, si hay una versión nueva de la app en GitHub, se avisa con una notificación.
        runCatching { NuevaVersion.revisarEnSegundoPlano(applicationContext) }
        return Result.success()
    }
}

/** Copia de seguridad automática (Ajustes → Datos). */
class TrabajoCopia(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val alm = Almacen.obtener(applicationContext)
        val yaAvisado = alm.copiaError.isNotBlank()
        runCatching { CopiaSeguridad.guardarAutomatica(applicationContext) }.fold(
            {
                if (alm.copiaError.isNotBlank() && !yaAvisado) avisar("No se pudo guardar la copia en tu carpeta", "Quedó dentro de la app. Toca para elegir la carpeta otra vez.")
                Result.success()
            },
            { e ->
                if (runAttemptCount < 2) Result.retry() else {
                    alm.copiaError = e.message ?: e.javaClass.simpleName
                    if (!yaAvisado) avisar("No se pudo hacer la copia automática", alm.copiaError)
                    Result.failure()
                }
            },
        )
    }

    /** Una sola vez por fallo: mientras siga fallando no se repite cada día. */
    private fun avisar(titulo: String, texto: String) = Notificaciones.mostrar(
        applicationContext, Notificaciones.ID_COPIA,
        Notificaciones.base(applicationContext, Notificaciones.CANAL_COPIAS)
            .setContentTitle(titulo).setContentText(texto).setAutoCancel(true)
            .setContentIntent(Notificaciones.abrirApp(applicationContext, Notificaciones.DESTINO_DATOS, Notificaciones.ID_COPIA))
            .build(),
    )
}

/** Programa (o quita) los trabajos periódicos según los ajustes. Se llama al abrir la app y al cambiar un ajuste. */
object Programador {
    private const val PERIODICO = "actualizar_periodico"
    private const val EXTENSIONES = "revisar_extensiones"
    private const val COPIA = "copia_automatica"

    fun programar(ctx: Context) {
        val alm = Almacen.obtener(ctx)
        val wm = WorkManager.getInstance(ctx)

        val horas = alm.intervaloActualizacion
        if (horas > 0) {
            val req = PeriodicWorkRequestBuilder<TrabajoActualizar>(horas.toLong(), TimeUnit.HOURS, 30, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (alm.actSoloWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                        .setRequiresCharging(alm.actSoloCargando)
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .setInputData(workDataOf("manual" to false))
                .setInitialDelay(horas.toLong(), TimeUnit.HOURS)
                .build()
            wm.enqueueUniquePeriodicWork(PERIODICO, ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork(PERIODICO)
        }

        if (alm.revisarExtensiones) {
            // Sin gastar batería cuando queda poca (como la revisión de la biblioteca).
            val req = PeriodicWorkRequestBuilder<TrabajoExtensiones>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .build()
            wm.enqueueUniquePeriodicWork(EXTENSIONES, ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork(EXTENSIONES)
        }

        val dias = alm.copiaAutoDias
        if (dias > 0) {
            val req = PeriodicWorkRequestBuilder<TrabajoCopia>(dias.toLong(), TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).setRequiresBatteryNotLow(true).build())
                .build()
            wm.enqueueUniquePeriodicWork(COPIA, ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork(COPIA)
        }

        com.example.lector.herramientas.WebDavCopias.programar(ctx)

        CarpetaApp.retomar(ctx)
        // Descargas que quedaron pendientes (app cerrada a mitad).
        Descargas.arrancar(ctx)
        Descargas.limpiarSobras(ctx)
    }
}
