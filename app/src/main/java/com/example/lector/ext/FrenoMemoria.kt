package com.example.lector.ext

import android.util.Log
import com.example.lector.ui.PruebaMemoria
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.supervisorScope
import okhttp3.Call
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Se cortó el trabajo de una fuente (memoria o tiempo). Es un fallo de esa fuente: la app y la extensión siguen. */
class FuenteFrenada(motivo: String, causa: Throwable? = null) : IOException(motivo, causa)

/**
 * Qué fuentes están trabajando ahora mismo, y el freno para las que se descontrolan (sin cerrar la app ni la
 * extensión). Cada trabajo de una fuente es una [Tarea], que acompaña a sus corrutinas aunque cambien de hilo y queda
 * unida a cada petición de red que crean (ver [EscuchaRed]). Así el freno corta de verdad: cancela la corrutina, las
 * peticiones en marcha (también las que ya están leyendo la respuesta) y las que vengan después.
 *
 * Hasta la 0.87 la marca iba por hilo: las extensiones con corrutinas piden y leen en otros hilos, así que el freno no
 * les llegaba (varias búsquedas de Hitomi a la vez llenaban los 512 MB).
 */
object FuentesEnUso {
    const val SIN_MEMORIA = "Pedía más memoria de la que hay. Prueba con una búsqueda más concreta."
    private const val CORTADA = "Cancelado"

    /** Una fuente dentro de una búsqueda en muchas a la vez. [verificar]: puede abrir el navegador invisible para pasar Cloudflare. */
    class EnMasa(val verificar: Boolean) {
        /** Su web pidió la verificación y no tenía permiso: queda para después. */
        @Volatile var pendiente = false
    }
    internal val enMasa = ThreadLocal<EnMasa?>()

    class Tarea(val id: Long, val nombre: String, val enMasa: EnMasa? = null) {
        @Volatile var motivo: String? = null; private set
        @Volatile internal var trabajo: Job? = null
        @Volatile internal var frenadaEn = 0L
        @Volatile internal var terminada = false
        /** Lo que ha bajado: con la memoria justa se frena primero a la que más pesa. */
        @Volatile var bajado = 0L
        private val llamadas: MutableSet<Call> = ConcurrentHashMap.newKeySet()

        internal fun anotar(c: Call) { llamadas.add(c); if (motivo != null) c.cancel() }
        internal fun soltar(c: Call) { llamadas.remove(c) }

        fun frenar(por: String) {
            if (motivo == null) { frenadaEn = Memoria.ahora(); motivo = por }
            trabajo?.cancel()
            llamadas.forEach { runCatching { it.cancel() } }
        }
    }

    /** La tarea a la que pertenece lo que corre en este hilo; las corrutinas la llevan consigo. */
    internal val actual = ThreadLocal<Tarea?>()
    private val tareas: MutableSet<Tarea> = ConcurrentHashMap.newKeySet()
    val activas: Map<Long, String> get() = tareas.associate { it.id to it.nombre }
    private val vigilando = AtomicBoolean(false)
    var alLiberarMemoria: () -> Unit = {}

    /** Frena los trabajos de esa fuente (o todos con null). */
    fun abortar(id: Long?, por: String = SIN_MEMORIA) = tareas.forEach { if (id == null || it.id == id) it.frenar(por) }

    /**
     * Ejecuta el trabajo de una fuente. Si se frena o se queda sin memoria, lanza [FuenteFrenada] (un error normal de
     * la fuente). Si quien lo pidió ya no lo espera, también se cortan sus peticiones de red.
     */
    suspend fun <T> con(f: FuenteUI, bloque: suspend () -> T): T {
        repeat(2) {
            try { return unaVez(f, bloque) } catch (e: IOException) {
                // Algunas extensiones (Hitomi) comparten una sola carpeta de caché entre todos sus idiomas y, al buscar
                // en varios a la vez, se borran archivos unas a otras. No es un fallo de la web: se repite.
                if (e is FuenteFrenada || "/cache/" !in e.message.orEmpty()) throw e
                delay(200)
            }
        }
        return unaVez(f, bloque)
    }

    private suspend fun <T> unaVez(f: FuenteUI, bloque: suspend () -> T): T {
        val t = Tarea(f.id, f.nombre, enMasa.get())
        tareas.add(t)
        vigilar()
        try {
            return supervisorScope {
                val hijo = async(actual.asContextElement(t)) { bloque() }
                t.trabajo = hijo
                if (t.motivo != null) hijo.cancel()
                try { hijo.await() } catch (e: Throwable) { t.frenar(CORTADA); throw e }
            }
        } catch (e: Throwable) {
            currentCoroutineContext().ensureActive()
            if (generateSequence(e) { it.cause }.take(8).any { it is OutOfMemoryError }) {
                liberar()
                throw FuenteFrenada(SIN_MEMORIA)
            }
            val m = t.motivo
            throw when {
                m != null && m != CORTADA -> FuenteFrenada(m, e)
                // Un límite de tiempo de la propia extensión no es una cancelación de quien pidió: es un fallo suyo.
                e is CancellationException -> FuenteFrenada("La fuente dejó de responder", e)
                else -> e
            }
        } finally {
            t.terminada = true
            tareas.remove(t)
            Memoria.soltar(t)
        }
    }

    /** Vigía de memoria: solo mientras hay fuentes trabajando. Nada de lo que falle aquí puede cerrar la app. */
    private fun vigilar() {
        if (!vigilando.compareAndSet(false, true)) return
        try {
            Thread(::ronda, "vigia-memoria").apply { isDaemon = true }.start()
        } catch (_: Throwable) {
            vigilando.set(false)
        }
    }

    private fun ronda() {
        while (true) {
            while (tareas.isNotEmpty()) {
                try { revisar() } catch (_: Throwable) { frenarTodas() }
                try { Thread.sleep(200) } catch (_: Throwable) { }
            }
            vigilando.set(false)
            // Una tarea que entró justo ahora vio el vigía encendido y no arrancó otro: sigue este.
            if (tareas.isEmpty() || !vigilando.compareAndSet(false, true)) return
        }
    }

    private fun frenarTodas() {
        try { tareas.forEach { it.frenar(SIN_MEMORIA) } } catch (_: Throwable) { }
    }

    private var liberadoEn = 0L

    /** Suelta lo que guarda la propia app (portadas, páginas ya vistas), como mucho una vez cada 10 s. */
    @Synchronized internal fun liberar() {
        val ahora = System.nanoTime() / 1_000_000
        if (liberadoEn != 0L && ahora - liberadoEn < 10_000) return
        liberadoEn = ahora
        try { alLiberarMemoria() } catch (_: Throwable) { }
    }

    /** ¿Hay otra fuente con algo grande entre manos? Cuando acabe, soltará memoria. */
    internal fun otraConPeso(t: Tarea) = tareas.any { it !== t && it.bajado > Memoria.GRANDE }

    private var revisadoEn = 0L

    private fun revisar() {
        val alta = Memoria.max * 8 / 10
        if (Memoria.usada() < alta) return
        if (Memoria.ahora() - revisadoEn < 500 && Memoria.usada() < Memoria.max * 95 / 100) return
        // Mucho de lo «usado» puede ser basura sin recoger: se decide con lo que queda después de recogerla.
        liberar()
        Memoria.recoger(ya = true)
        revisadoEn = Memoria.ahora()
        val u = Memoria.usada()
        if (u < alta) return
        if (u > Memoria.max * 9 / 10) frenarTodas()
        else {
            // Una recién frenada puede tardar en soltar lo suyo: se le da un momento antes de frenar a otra.
            if (tareas.any { it.motivo != null && revisadoEn - it.frenadaEn < 3_000 }) return
            // A la que más ha bajado, y solo si ha bajado algo de peso.
            tareas.filter { it.motivo == null && it.bajado > Memoria.GRANDE }.maxByOrNull { it.bajado }?.frenar(SIN_MEMORIA)
        }
        Log.w("LectorPrueba", "memoria al ${u * 100 / Memoria.max} %: freno")
    }
}

/**
 * Cuentas de memoria para las respuestas grandes. Una lista que llega comprimida en bytes ocupa muchas veces más al
 * abrirla (los índices de Hitomi son números de 4 bytes que acaban en unos 70 cada uno), así que antes de leerla se
 * comprueba que quepa abierta. Si hay otras fuentes abriendo las suyas, espera su turno; si no cabe ni sola, esa
 * búsqueda falla con un aviso en vez de llenar la memoria.
 */
internal object Memoria {
    private val rt = Runtime.getRuntime()
    val max: Long = rt.maxMemory()
    fun ahora() = System.nanoTime() / 1_000_000
    fun usada() = rt.totalMemory() - rt.freeMemory()

    /** Hasta aquí se reparte sitio; el vigía frena por encima, a partir del 80 %. */
    private val tope = max * 3 / 4

    const val GRANDE = 512L * 1024
    private const val PASO = 1024L * 1024
    private const val ESPERA_MS = 10_000L
    /** Tras cerrar la respuesta, la fuente aún está armando sus listas: el hueco se guarda un poco más. */
    private const val COLA_MS = 1_500L

    private var ultimaRecogida = 0L
    @Synchronized fun recoger(ya: Boolean = false): Boolean {
        val ahora = System.nanoTime() / 1_000_000
        if (!ya && ultimaRecogida != 0L && ahora - ultimaRecogida < 700) return false
        rt.gc()
        ultimaRecogida = System.nanoTime() / 1_000_000
        return true
    }

    class Hueco(val tarea: FuentesEnUso.Tarea) {
        @Volatile var bytes = 0L
        @Volatile var caduca = Long.MAX_VALUE
        fun soltar() { if (caduca == Long.MAX_VALUE) caduca = System.nanoTime() / 1_000_000 + COLA_MS }
    }
    private val huecos: MutableSet<Hueco> = ConcurrentHashMap.newKeySet()

    /** La tarea terminó: lo que armó ya es basura, así que su sitio queda libre (aunque no cerrara sus respuestas). */
    @Synchronized fun soltar(t: FuentesEnUso.Tarea) { huecos.removeAll { it.tarea === t } }

    /** Cuánto ocupa abierto un byte bajado: los índices binarios se vuelven listas de objetos; el texto, mucho menos. */
    fun factor(tipo: String?): Int = when {
        tipo == null -> 18
        tipo.startsWith("image/") || "zip" in tipo -> 3
        tipo.startsWith("text/") || "json" in tipo || "xml" in tipo || "javascript" in tipo -> 5
        else -> 18
    }

    /** Aparta sitio para [bytes] más en [h]. Lanza [FuenteFrenada] si no caben. */
    fun apartar(h: Hueco, bytes: Long, factor: Int, cancelada: () -> Boolean) {
        val pide = bytes * factor
        val limite = System.nanoTime() / 1_000_000 + ESPERA_MS
        while (true) {
            h.tarea.motivo?.let { throw FuenteFrenada(it) }
            if (cancelada()) throw IOException("Canceled")
            if (cabe(h, pide)) return
            recoger()
            if (cabe(h, pide)) return
            // Mientras haya otra respuesta abriéndose, u otra fuente con listas grandes, se va a soltar sitio: se espera.
            val esperable = (huecos.any { it !== h } || FuentesEnUso.otraConPeso(h.tarea)) && pide <= tope && System.nanoTime() / 1_000_000 < limite
            if (!esperable) {
                // Última comprobación, sin lo que guarda la app y con la basura recogida: no rendirse por memoria que sobra.
                FuentesEnUso.liberar()
                recoger(ya = true)
                if (cabe(h, pide)) return
                h.tarea.frenar(FuentesEnUso.SIN_MEMORIA)
                throw FuenteFrenada(FuentesEnUso.SIN_MEMORIA)
            }
            try { Thread.sleep(150) } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw java.io.InterruptedIOException("interrupted")
            }
        }
    }

    @Synchronized private fun cabe(h: Hueco, pide: Long): Boolean {
        val ahora = System.nanoTime() / 1_000_000
        huecos.removeAll { it.caduca < ahora }
        if (usada() + huecos.sumOf { it.bytes } + pide > tope) return false
        h.bytes += pide
        if (!h.tarea.terminada) huecos.add(h)
        return true
    }

    /** Respuesta que aparta sitio para lo grande antes de leerlo y se corta si la fuente se frena. */
    fun vigilada(cuerpo: ResponseBody, t: FuentesEnUso.Tarea, llamada: Call): ResponseBody {
        val cancelada = { llamada.isCanceled() }
        val f = factor(cuerpo.contentType()?.toString())
        val largo = cuerpo.contentLength()
        val h = Hueco(t)
        if (largo > GRANDE) apartar(h, largo, f, cancelada)
        var leido = 0L
        var apartado = if (largo > GRANDE) largo else GRANDE
        val fuente = object : ForwardingSource(cuerpo.source()) {
            override fun read(sink: Buffer, byteCount: Long): Long {
                t.motivo?.let { throw FuenteFrenada(it) }
                val n = super.read(sink, byteCount)
                if (n < 0) h.soltar()
                if (n > 0) {
                    leido += n; t.bajado += n
                    // Sin tamaño anunciado (o si mentía): se aparta por tramos, según llega.
                    if (leido > apartado) { apartar(h, PASO, f, cancelada); apartado += PASO }
                }
                return n
            }
            override fun close() { try { super.close() } finally { h.soltar(); t.soltar(llamada) } }
        }
        return fuente.buffer().asResponseBody(cuerpo.contentType(), largo)
    }
}

/** Une cada petición a la tarea que la crea: OkHttp avisa aquí en el mismo hilo que la pide, no en el que la atiende. */
object EscuchaRed : okhttp3.EventListener.Factory {
    // Clave débil: la petición y su dato se sueltan solos.
    private val duenas = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Call, java.lang.ref.WeakReference<FuentesEnUso.Tarea>>())
    fun tareaDe(c: Call): FuentesEnUso.Tarea? = duenas[c]?.get() ?: FuentesEnUso.actual.get()

    override fun create(call: Call): okhttp3.EventListener {
        val t = FuentesEnUso.actual.get() ?: return okhttp3.EventListener.NONE
        duenas[call] = java.lang.ref.WeakReference(t)
        // «callEnd» puede llegar antes de que se lea el cuerpo: la petición se suelta al cerrarlo (ver Memoria.vigilada).
        return object : okhttp3.EventListener() {
            override fun callStart(call: Call) = t.anotar(call)
            override fun callFailed(call: Call, ioe: IOException) = t.soltar(call)
        }
    }
}

/** Interceptor que corta las peticiones de una fuente frenada y vigila el tamaño de lo que recibe. */
object CorteRed : okhttp3.Interceptor {
    override fun intercept(chain: okhttp3.Interceptor.Chain): okhttp3.Response {
        val t = EscuchaRed.tareaDe(chain.call()) ?: return chain.proceed(chain.request())
        t.motivo?.let { throw FuenteFrenada(it) }
        try {
            // Los interceptores de la extensión pueden pedir más cosas en este hilo: también son de esta tarea.
            val antes = FuentesEnUso.actual.get()
            FuentesEnUso.actual.set(t)
            val r = try { chain.proceed(PruebaMemoria.peticion(chain.request())) } finally { FuentesEnUso.actual.set(antes) }
            if (PruebaMemoria.activa) Log.i(
                "LectorPrueba", "red ${r.code} ${r.header("Content-Length") ?: "?"} pedido=${chain.request().header("Range") ?: "entero"} " +
                    "dado=${r.header("Content-Range") ?: "-"} cache=${r.cacheResponse != null} ${r.request.url.encodedPath.takeLast(60)}",
            )
            if (chain.request().method == "HEAD") return r // anuncia un tamaño que no trae
            return try {
                r.newBuilder().body(Memoria.vigilada(r.body, t, chain.call())).build()
            } catch (e: Throwable) { r.close(); throw e }
        } catch (e: OutOfMemoryError) {
            // En un hilo de OkHttp, un OutOfMemoryError sin atrapar cierra la app.
            t.frenar(FuentesEnUso.SIN_MEMORIA)
            throw FuenteFrenada(FuentesEnUso.SIN_MEMORIA)
        }
    }
}
