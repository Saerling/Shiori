package com.example.lector

import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.lector.ext.CapituloFuente
import com.example.lector.ext.ExtManager
import com.example.lector.ext.FuenteUI
import com.example.lector.ext.Motor
import com.example.lector.ui.Avisos
import com.example.lector.ui.EstadoDescarga
import com.example.lector.ui.plural
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Un capítulo en la cola de descargas. */
data class TareaDescarga(
    val fuenteId: Long,
    val mangaUrl: String,
    val mangaTitulo: String,
    val capUrl: String,
    val capNombre: String,
    val capNumero: Float,
    val capFecha: Long,
    val scanlator: String?,
) {
    val clave: String = "$fuenteId|$mangaUrl|$capUrl"
    fun capitulo() = CacheFichas.conMemo(fuenteId, mangaUrl, CapituloFuente(capUrl, capNombre, capFecha, scanlator, capNumero))
}

/**
 * Cola de descargas (como el gestor de descargas de Komikku):
 *  - persistente: si cierras la app (o Android la cierra), al volver sigue donde iba;
 *  - corre en un trabajo de WorkManager en primer plano con notificación de progreso;
 *  - descargas simultáneas configurables, pausa, reanudar, cancelar, reintentar y reordenar;
 *  - opción de descargar solo con Wi-Fi.
 * Las pantallas leen [cola], [progreso] y [errores] (estado de Compose).
 */
object Descargas {
    val cola = mutableStateListOf<TareaDescarga>()
    /** clave → fracción descargada (0f = preparando) de las que están en curso. */
    val progreso = mutableStateMapOf<String, Float>()
    /** clave → motivo, de las que fallaron (se quedan en la cola hasta reintentar o quitar). */
    val errores = mutableStateMapOf<String, String>()
    /** Sube cada vez que termina o se borra una descarga, para que las pantallas vuelvan a mirar el disco. */
    val version = mutableStateOf(0)
    var pausado by mutableStateOf(false)
        private set

    private const val TRABAJO = "descargas"
    private val trabajos = ConcurrentHashMap<String, Job>()
    @Volatile private var cargada = false

    fun clave(f: FuenteUI, mangaUrl: String, c: CapituloFuente) = "${f.id}|$mangaUrl|${c.url}"

    // Una vez por cada cambio de la cola: preguntan por aquí todas las filas a la vista.
    private val claves by derivedStateOf { cola.mapTo(HashSet()) { it.clave } }
    fun enCola(clave: String) = clave in claves

    /** Cómo va ese capítulo: bajando, esperando (o en pausa) o fallido; null si no está en la cola. */
    fun estadoDe(clave: String): EstadoDescarga? =
        progreso[clave]?.let { EstadoDescarga.Descargando(it) }
            ?: if (!enCola(clave)) null else if (clave in errores) EstadoDescarga.Fallida else EstadoDescarga.EnCola

    /** Las que siguen en curso o esperando, y las que fallaron. Se calculan una vez por cambio de la cola. */
    val pendientes by derivedStateOf { cola.count { it.clave !in errores } }
    val fallidas by derivedStateOf { cola.count { it.clave in errores } }
    val descargando by derivedStateOf { progreso.size }

    /** Algo falló y aún no se ha abierto la lista de descargas: la píldora sigue ahí, en rojo. */
    var fallidasSinVer by mutableStateOf(false)

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("lector_descargas", Context.MODE_PRIVATE)

    /** Lee la cola guardada (una vez por proceso). */
    fun cargar(ctx: Context) {
        if (cargada) return
        synchronized(this) {
            if (cargada) return
            val p = prefs(ctx)
            pausado = p.getBoolean("pausado", false)
            runCatching {
                val a = JSONArray(p.getString("cola", "[]"))
                val lista = (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i)
                    TareaDescarga(
                        o.getLong("f"), o.getString("m"), o.optString("t"), o.getString("c"), o.optString("n"),
                        o.optDouble("num", -1.0).toFloat(), o.optLong("d"), o.optString("s").ifBlank { null },
                    ).also { t -> o.optString("e").ifBlank { null }?.let { errores[t.clave] = it } }
                }
                cola.clear(); cola.addAll(lista.distinctBy { it.clave })
            }
            cargada = true
        }
    }

    private val porGuardar = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Escribe la cola en segundo plano, tal como esté al llegarle el turno: varios cambios seguidos son una sola escritura. */
    private fun guardar(ctx: Context) {
        val p = prefs(ctx)
        if (!porGuardar.compareAndSet(false, true)) return
        Persistencia.enFondo {
            porGuardar.set(false)
            val a = JSONArray()
            cola.toList().forEach {
                a.put(
                    // El motivo va también: sin él, cada vez que se abría la app se volvían a intentar todas las que habían fallado.
                    JSONObject().put("f", it.fuenteId).put("m", it.mangaUrl).put("t", it.mangaTitulo).put("c", it.capUrl)
                        .put("n", it.capNombre).put("num", it.capNumero.toDouble()).put("d", it.capFecha).put("s", it.scanlator ?: "")
                        .put("e", errores[it.clave] ?: ""),
                )
            }
            p.edit().putString("cola", a.toString()).putBoolean("pausado", pausado).apply()
        }
    }

    /** Pone capítulos en la cola (salta los ya descargados o en cola) y arranca el trabajo. Devuelve cuántos. */
    fun encolar(
        ctx: Context, f: FuenteUI, mangaUrl: String, mangaTitulo: String, caps: List<CapituloFuente>, avisar: Boolean = true,
        reintentar: Boolean = true, // false: lo pide la app sola, y lo que ya falló no se repite
    ): Int {
        cargar(ctx)
        val alm = Almacen.obtener(ctx)
        val yaEn = cola.mapTo(HashSet()) { it.clave }
        val nuevas = caps.filter { c -> "${f.id}|$mangaUrl|${c.url}" !in yaEn && !alm.estaDescargado(f.id, mangaUrl, c.url) }
            .map { TareaDescarga(f.id, mangaUrl, mangaTitulo, it.url, it.nombre, it.numero, it.fecha, it.scanlator) }.distinctBy { it.clave }
        if (nuevas.isEmpty()) {
            // Las que fallaron siguen en la cola: volver a pedirlas es reintentarlas.
            val fallidas = if (!reintentar) emptyList() else caps.map { "${f.id}|$mangaUrl|${it.url}" }.filter { it in errores }
            fallidas.forEach { errores.remove(it) }
            if (avisar) Avisos.mostrar(if (fallidas.isNotEmpty()) "Se vuelve a intentar" else if (caps.any { "${f.id}|$mangaUrl|${it.url}" in yaEn }) "Ya están en la cola de descargas" else "Ya están descargados")
            if (fallidas.isNotEmpty()) { guardar(ctx); arrancar(ctx) }
            return 0
        }
        // Como Mihon: con menos de 200 MB libres no se encola nada.
        if (ctx.filesDir.usableSpace < 200L * 1024 * 1024) {
            Avisos.mostrar("Queda poco espacio en el celular: no se puede descargar")
            return 0
        }
        // Una pausa de otro día, con la cola ya vacía, no debe frenar lo que se pide ahora.
        if (cola.isEmpty()) pausado = false
        cola.addAll(nuevas)
        nuevas.forEach { errores.remove(it.clave) }
        guardar(ctx)
        if (avisar) Avisos.mostrar(
            if (pausado) "En la cola: las descargas están en pausa"
            else if (nuevas.size == 1) "Capítulo en la cola de descargas" else "${nuevas.size} capítulos en la cola de descargas",
        )
        arrancar(ctx)
        return nuevas.size
    }

    /** Cuántos trabajos están vaciando la cola ahora mismo (0 o 1; 2 un instante al relevarse). */
    internal val activos = java.util.concurrent.atomic.AtomicInteger(0)

    internal fun quedan() = !pausado && cola.any { it.clave !in errores }

    /** Archivo temporal de un capítulo: siempre el mismo, así al reintentar o reanudar se aprovechan las páginas ya bajadas. */
    private fun temporal(ctx: Context, clave: String) = File(
        ctx.cacheDir,
        "cap_" + java.security.MessageDigest.getInstance("SHA-1").digest(clave.toByteArray()).aHex().take(24) + ".cbz",
    )

    /** Borra páginas a medias de capítulos que ya no están en la cola (hasta la 0.83 se quedaban para siempre). */
    private fun limpiarTemporales(ctx: Context) = Persistencia.enFondo {
        val vivos = cola.toList().mapTo(HashSet()) { temporal(ctx, it.clave).name }
        ctx.cacheDir.listFiles { f -> f.name.startsWith("cap_") }?.forEach { f ->
            if (f.name.substringBefore(".cbz") + ".cbz" !in vivos) f.deleteRecursively()
        }
    }

    /**
     * Arranca el trabajo de fondo que procesa la cola. Si ya hay uno en marcha, él mismo recoge lo nuevo. Uno que siga
     * esperando se sustituye: así se aplican los ajustes de ahora (al quitar «Solo con Wi‑Fi» la cola seguía esperando
     * al Wi‑Fi) y no se acumulan trabajos vacíos en cada apertura de la app. [reiniciar] sustituye también al que corre.
     */
    fun arrancar(ctx: Context, reiniciar: Boolean = false, tras: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        cargar(ctx)
        if (!quedan()) return
        if (activos.get() > 0 && !reiniciar) return
        val alm = Almacen.obtener(ctx)
        val req = OneTimeWorkRequestBuilder<TrabajoDescargas>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (alm.descSoloWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build(),
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(TRABAJO, tras, req)
    }

    /** Al abrir la app: con la cola vacía nadie más pasaría a borrar restos de descargas. */
    fun limpiarSobras(ctx: Context) { cargar(ctx); if (activos.get() == 0) limpiarTemporales(ctx.applicationContext) }

    // Todas empiezan por [cargar]: un botón de la notificación puede llegar con la app recién arrancada, y guardar sin haber
    // leído la cola la dejaría vacía.
    fun cancelar(ctx: Context, clave: String) = cancelar(ctx, setOf(clave))

    /** Quita varias de una vez (una sola escritura, aunque sean miles). */
    fun cancelar(ctx: Context, quitar: Set<String>) {
        cargar(ctx)
        // Lo retira él mismo al terminar de verdad: si no, volver a pedir el capítulo arrancaría otro sobre los mismos archivos.
        quitar.forEach { trabajos[it]?.cancel(); progreso.remove(it); errores.remove(it) }
        cola.removeAll(cola.filterTo(HashSet()) { it.clave in quitar })
        guardar(ctx)
        limpiarTemporales(ctx.applicationContext)
        version.value++
    }

    fun cancelarTodo(ctx: Context) {
        cargar(ctx)
        trabajos.values.forEach { it.cancel() }
        progreso.clear()
        errores.clear()
        cola.clear()
        pausado = false
        guardar(ctx)
        limpiarTemporales(ctx.applicationContext)
        WorkManager.getInstance(ctx).cancelUniqueWork(TRABAJO)
        Notificaciones.quitar(ctx, Notificaciones.ID_DESCARGAS)
        Notificaciones.quitar(ctx, Notificaciones.ID_DESCARGAS_FIN)
        version.value++
    }

    fun pausar(ctx: Context) {
        cargar(ctx)
        pausado = true
        trabajos.values.forEach { it.cancel() }
        guardar(ctx)
    }

    fun reanudar(ctx: Context) {
        cargar(ctx)
        pausado = false
        guardar(ctx)
        Notificaciones.quitar(ctx, Notificaciones.ID_DESCARGAS_FIN)
        arrancar(ctx)
    }

    /** Vuelve a intentar una que falló, o todas. Si estaban en pausa, también las pone en marcha. */
    fun reintentar(ctx: Context, clave: String? = null) {
        cargar(ctx)
        if (clave == null) errores.clear() else errores.remove(clave)
        if (errores.isEmpty()) fallidasSinVer = false
        reanudar(ctx)
    }

    /** Mueve una descarga al principio o al final de la cola. */
    fun mover(ctx: Context, clave: String, alPrincipio: Boolean) {
        val i = cola.indexOfFirst { it.clave == clave }
        if (i < 0) return
        val t = cola.removeAt(i)
        if (alPrincipio) cola.add(0, t) else cola.add(t)
        guardar(ctx)
    }

    /** El bucle que descarga. Lo ejecuta [TrabajoDescargas]. */
    internal suspend fun procesar(ctx: Context, notificar: suspend (titulo: String, texto: String, hechas: Int, total: Int) -> Unit) {
        cargar(ctx)
        val alm = Almacen.obtener(ctx)
        val ext = ExtManager.obtener(ctx)
        ext.esperarListo()
        limpiarTemporales(ctx)
        var hechas = 0
        var fallaron = 0
        var ultimaFirma = ""
        var ultimoAviso = 0L
        coroutineScope {
            while (true) {
                if (pausado) break
                val motor = Motor.actual ?: break
                val maximo = alm.descParalelas.coerceIn(1, 4)
                // Un solo capítulo a la vez por fuente (varios de la misma web a la vez provocan «HTTP error 429»);
                // las descargas simultáneas se reparten entre fuentes distintas.
                val ocupadas = trabajos.keys.mapTo(HashSet()) { it.substringBefore('|') }
                val siguientes = cola.toList().asSequence()
                    .filter { !trabajos.containsKey(it.clave) && it.clave !in errores }
                    .filter { ocupadas.add(it.fuenteId.toString()) }
                    .take((maximo - trabajos.size).coerceAtLeast(0)).toList()
                if (siguientes.isEmpty() && trabajos.isEmpty()) break
                for (t in siguientes) {
                    progreso[t.clave] = 0f
                    // LAZY: el trabajo se registra ANTES de empezar (si no, uno muy rápido podría terminar antes y
                    // quedarse "registrado" para siempre).
                    val job = launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                        val tmp = temporal(ctx, t.clave)
                        try {
                            val f = ext.fuente(t.fuenteId) ?: error("La fuente ya no está disponible")
                            motor.descargarCbz(f, t.capitulo(), tmp, t.mangaUrl) { h, tot -> if (tot > 0) progreso[t.clave] = h.toFloat() / tot }
                            alm.guardarDescarga(tmp, t.fuenteId, t.capUrl, t.mangaUrl)
                            cola.remove(t)
                            guardar(ctx)
                            hechas++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Al pausar o cancelar, la petición cortada puede salir como error de red: no es un fallo del capítulo.
                            if (!isActive) throw CancellationException("Cancelada")
                            errores[t.clave] = e.message?.ifBlank { null } ?: e.javaClass.simpleName
                            fallaron++
                            fallidasSinVer = true
                            guardar(ctx)
                        } finally {
                            tmp.delete()
                            progreso.remove(t.clave)
                            version.value++
                        }
                    }
                    trabajos[t.clave] = job
                    job.invokeOnCompletion { trabajos.remove(t.clave, job) } // también si se cancela antes de empezar
                    job.start()
                }
                val enCurso = cola.firstOrNull { trabajos.containsKey(it.clave) }
                val pendientes = cola.count { it.clave !in errores }
                val titulo = "Descargando ($pendientes en cola)"
                val texto = enCurso?.let { "${it.mangaTitulo} · ${it.capNombre}" } ?: "Preparando…"
                // La barra, en centésimas de capítulo: con uno solo también avanza.
                val total = (hechas + pendientes) * 100
                val valor = hechas * 100 + (progreso.values.sum() * 100).toInt()
                // Solo se republica la notificación cuando cambia (la barra, de 5 en 5 %), y como mucho cada segundo.
                val firma = "$titulo|$texto|$hechas|$pendientes|${if (total > 0) valor * 20 / total else 0}"
                val ahora = System.currentTimeMillis()
                if (firma != ultimaFirma && ahora - ultimoAviso > 900) { ultimaFirma = firma; ultimoAviso = ahora; notificar(titulo, texto, valor, total) }
                delay(400)
            }
        }
        val fallidas = errores.size
        val pendientes = cola.count { it.clave !in errores }
        if (pausado && pendientes > 0) avisoFinal(
            ctx, "Descargas en pausa", plural(pendientes, "capítulo pendiente", "capítulos pendientes"),
            Notificaciones.accion(ctx, android.R.drawable.ic_media_play, "Reanudar", Notificaciones.ACCION_REANUDAR_DESCARGAS, 9103),
        ) else if (hechas > 0 || fallaron > 0) avisoFinal(
            ctx, if (hechas > 0) "Descargas terminadas" else "No se pudo descargar",
            listOfNotNull(
                if (hechas > 0) plural(hechas, "capítulo descargado", "capítulos descargados") else null,
                if (fallidas > 0) plural(fallidas, "capítulo no se pudo descargar", "capítulos no se pudieron descargar") else null,
            ).joinToString(" · "),
            if (fallidas > 0) Notificaciones.accion(ctx, android.R.drawable.ic_menu_rotate, "Reintentar", Notificaciones.ACCION_REINTENTAR_DESCARGAS, 9104) else null,
        )
    }

    private fun avisoFinal(ctx: Context, titulo: String, texto: String, accion: androidx.core.app.NotificationCompat.Action?) = Notificaciones.mostrar(
        ctx, Notificaciones.ID_DESCARGAS_FIN,
        Notificaciones.base(ctx, Notificaciones.CANAL_DESCARGAS)
            .setContentTitle(titulo)
            .setLargeIcon(Notificaciones.iconoApp(ctx))
            .setContentText(texto)
            .setContentIntent(Notificaciones.abrirApp(ctx, Notificaciones.DESTINO_DESCARGAS, Notificaciones.ID_DESCARGAS_FIN))
            .setAutoCancel(true)
            .apply { if (accion != null) addAction(accion) }
            .build(),
    )
}

/** Trabajo de WorkManager que vacía la cola de descargas (en primer plano, con notificación). */
class TrabajoDescargas(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    private fun info(titulo: String, texto: String, hechas: Int, total: Int): ForegroundInfo =
        Notificaciones.primerPlano(
            Notificaciones.ID_DESCARGAS,
            Notificaciones.progreso(
                applicationContext, Notificaciones.CANAL_DESCARGAS, titulo, texto, hechas, total,
                Notificaciones.DESTINO_DESCARGAS, Notificaciones.ID_DESCARGAS,
                acciones = listOf(
                    Notificaciones.accion(applicationContext, android.R.drawable.ic_media_pause, "Pausar", Notificaciones.ACCION_PAUSAR_DESCARGAS, 9101),
                    Notificaciones.accion(applicationContext, android.R.drawable.ic_menu_close_clear_cancel, "Cancelar todo", Notificaciones.ACCION_CANCELAR_DESCARGAS, 9102),
                ),
            ),
        )

    override suspend fun getForegroundInfo(): ForegroundInfo = info("Descargando capítulos", "Preparando…", 0, 0)

    override suspend fun doWork(): Result {
        Descargas.activos.incrementAndGet() // lo primero: desde ya, quien llame a arrancar sabe que hay uno en marcha
        try {
            Notificaciones.crearCanales(applicationContext)
            runCatching { setForeground(getForegroundInfo()) }
            Descargas.procesar(applicationContext) { titulo, texto, hechas, total ->
                runCatching { setForeground(info(titulo, texto, hechas, total)) }
            }
        } finally {
            // Algo entró en la cola justo cuando este trabajo terminaba (o se estaba cancelando): se encadena otro.
            if (Descargas.activos.decrementAndGet() == 0 && Descargas.quedan() && Motor.actual != null) {
                Descargas.arrancar(applicationContext, tras = if (isStopped) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.APPEND_OR_REPLACE)
            }
        }
        Notificaciones.quitar(applicationContext, Notificaciones.ID_DESCARGAS)
        return Result.success()
    }
}
