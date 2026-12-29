// y ListeningRecorder.kt (ReplayPeriod, ReplaySummary, rankings, día más activo, hora pico). En Shiori el registro son
// capítulos abiertos (sacados del historial de lectura) en vez de canciones escuchadas; todo se queda en el teléfono.
package com.example.lector.herramientas

import android.content.Context
import android.util.Base64
import android.util.JsonReader
import android.util.JsonWriter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.example.lector.Almacen
import com.example.lector.EntradaHistorial
import com.example.lector.Persistencia
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** Un capítulo abierto: lo que en  es una reproducción. */
data class LecturaCap(
    val fuenteId: Long,
    val urlManga: String,
    val titulo: String,
    val portadaUrl: String?,
    val capUrl: String,
    val capNombre: String,
    val cuando: Long,
)

/**
 * Registro de lectura en el dispositivo. El historial de Shiori solo guarda el último capítulo de cada manga, así que
 * aquí se observa ([snapshotFlow]) y cada capítulo nuevo que aparece se anota con su hora. El tiempo leyendo se
 * reparte por días con las diferencias de [Almacen.tiempoLectura].
 */
object ReplayRegistro {
    private const val MAX = 20_000
    private const val ESPERA_MS = 60_000L
    private var iniciado = false
    private var cargado = false
    private var archivo: File? = null
    private val lecturas = ArrayList<LecturaCap>()
    private val claves = HashSet<String>()
    private val tiempoPorDia = HashMap<String, Long>() // "YYYY-MM-DD" -> ms
    private var tiempoVisto = -1L
    /** Hora de la lectura más reciente ya anotada: en el historial lo nuevo va siempre primero. */
    private var ultimaVista = 0L
    /** Mientras se restaura una copia, el tiempo que trae no cuenta como leído hoy. */
    private var pausado = false
    private val porGuardar = AtomicBoolean(false)

    /** Sube cuando hay algo nuevo anotado: las estadísticas a la vista se recalculan. */
    var version by mutableIntStateOf(0); private set

    private fun clave(f: Long, m: String, c: String) = "$f|$m|$c"
    private fun abrir(ctx: Context) { if (archivo == null) archivo = File(ctx.applicationContext.filesDir, "bitchord_replay.json") }

    /** Empieza a observar el historial. Se puede llamar varias veces. */
    fun iniciar(ctx: Context, almacen: Almacen) {
        synchronized(this) {
            abrir(ctx)
            if (iniciado) return
            iniciado = true
        }
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            snapshotFlow { almacen.historialLinea }.collectLatest { lista ->
                withContext(Dispatchers.IO) {
                    val cambio = anotar(lista, todo = false)
                    if (anotarTiempo(almacen) || cambio) guardarLuego()
                }
            }
        }
    }

    /** Anota los capítulos que falten. Sin [todo] solo mira las filas nuevas (las primeras), no las 300 en cada página. */
    private fun anotar(lista: List<EntradaHistorial>, todo: Boolean): Boolean {
        var cambio = false
        synchronized(this) {
            cargar()
            val desde = if (todo) 0L else ultimaVista
            for ((i, e) in lista.withIndex()) {
                if (i > 0 && e.leido < desde) break
                if (e.capUrl.isNotBlank() && claves.add(clave(e.fuenteId, e.urlManga, e.capUrl))) {
                    lecturas += LecturaCap(e.fuenteId, e.urlManga, e.titulo, e.portadaUrl, e.capUrl, e.capNombre, e.leido)
                    cambio = true
                }
            }
            lista.firstOrNull()?.let { ultimaVista = maxOf(ultimaVista, it.leido) }
        }
        if (cambio) version++
        return cambio
    }

    /** Repasa todo el historial (tras restaurar una copia entran filas antiguas). */
    fun repasar(ctx: Context, almacen: Almacen) {
        synchronized(this) { abrir(ctx) }
        if (anotar(almacen.historialLinea, todo = true)) guardarLuego()
    }

    /** Suma al día de hoy lo que creció el tiempo de lectura total desde la última vez. */
    fun anotarTiempo(almacen: Almacen): Boolean = synchronized(this) {
        cargar()
        if (pausado) return false
        val total = runCatching { almacen.tiempoLectura }.getOrDefault(0L)
        val antes = tiempoVisto
        tiempoVisto = total
        if (antes < 0 || total <= antes) return false
        val dia = LocalDate.now().toString()
        tiempoPorDia[dia] = (tiempoPorDia[dia] ?: 0L) + (total - antes)
        true
    }

    /** Lee el archivo la primera vez: llamar fuera del hilo principal. */
    fun instantanea(): Pair<List<LecturaCap>, Map<String, Long>> = synchronized(this) { cargar(); lecturas.toList() to tiempoPorDia.toMap() }

    // ---- Copia de seguridad ----

    /** Todo el registro, comprimido (son miles de capítulos). */
    fun exportar(ctx: Context): String {
        synchronized(this) { abrir(ctx) }
        val salida = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(salida).writer(Charsets.UTF_8).buffered().use { escribir(it) }
        return Base64.encodeToString(salida.toByteArray(), Base64.NO_WRAP)
    }

    fun alRestaurar(ctx: Context, almacen: Almacen) {
        synchronized(this) { abrir(ctx) }
        anotarTiempo(almacen)
        synchronized(this) { pausado = true }
    }

    /** Suma lo de la copia ([datos] de [exportar]; null en las copias de antes) a lo que ya hay. */
    fun trasRestaurar(ctx: Context, almacen: Almacen, datos: String?) {
        synchronized(this) {
            abrir(ctx); cargar()
            if (!datos.isNullOrEmpty()) runCatching {
                leer(java.util.zip.GZIPInputStream(Base64.decode(datos, Base64.NO_WRAP).inputStream()), propio = false)
                // Van en el orden en que se leyeron.
                lecturas.sortBy { it.cuando }
            }
            tiempoVisto = runCatching { almacen.tiempoLectura }.getOrDefault(tiempoVisto)
            pausado = false
        }
        anotar(almacen.historialLinea, todo = true)
        version++
        guardarLuego()
    }

    private fun cargar() {
        if (cargado) return
        val f = archivo ?: return
        cargado = true
        if (f.exists()) runCatching { leer(f.inputStream(), propio = true) }
    }

    private fun leer(entrada: java.io.InputStream, propio: Boolean) {
        JsonReader(entrada.bufferedReader(Charsets.UTF_8)).use { r ->
            r.beginObject()
            while (r.hasNext()) when (r.nextName()) {
                "lecturas" -> { r.beginArray(); while (r.hasNext()) leerLectura(r); r.endArray() }
                "tiempo" -> {
                    r.beginObject()
                    while (r.hasNext()) { val dia = r.nextName(); tiempoPorDia[dia] = maxOf(tiempoPorDia[dia] ?: 0L, r.nextLong()) }
                    r.endObject()
                }
                "visto" -> { val v = r.nextLong(); if (propio) tiempoVisto = v }
                else -> r.skipValue()
            }
            r.endObject()
        }
    }

    private fun leerLectura(r: JsonReader) {
        var f = 0L; var m = ""; var t = ""; var p: String? = null; var c = ""; var n = ""; var w = 0L
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "f" -> f = r.nextLong()
            "m" -> m = r.nextString()
            "t" -> t = r.nextString()
            "p" -> p = r.nextString().ifBlank { null }
            "c" -> c = r.nextString()
            "n" -> n = r.nextString()
            "w" -> w = r.nextLong()
            else -> r.skipValue()
        }
        r.endObject()
        if (c.isNotEmpty() && claves.add(clave(f, m, c))) lecturas += LecturaCap(f, m, t, p, c, n, w)
    }

    private fun escribir(salida: java.io.Writer) {
        val (lista, tiempos, visto) = synchronized(this) {
            cargar()
            if (lecturas.size > MAX) {
                lecturas.sortBy { it.cuando }
                lecturas.subList(0, lecturas.size - MAX).clear()
            }
            Triple(lecturas.toList(), tiempoPorDia.toMap(), tiempoVisto)
        }
        val w = JsonWriter(salida)
        w.beginObject().name("lecturas").beginArray()
        lista.forEach { l ->
            w.beginObject().name("f").value(l.fuenteId).name("m").value(l.urlManga).name("t").value(l.titulo).name("p").value(l.portadaUrl ?: "")
                .name("c").value(l.capUrl).name("n").value(l.capNombre).name("w").value(l.cuando).endObject()
        }
        w.endArray().name("tiempo").beginObject()
        tiempos.forEach { (k, v) -> w.name(k).value(v) }
        w.endObject().name("visto").value(visto).endObject()
        w.flush()
    }

    /** Como mucho una escritura por minuto (y al salir de la app): el archivo se rehace entero cada vez. */
    private fun guardarLuego() {
        if (porGuardar.compareAndSet(false, true)) Persistencia.hilo.schedule({ guardar() }, ESPERA_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    /** Escribe ya lo que esperaba turno (al salir de la app). */
    fun guardarPendiente() { if (porGuardar.get()) Persistencia.enFondo { guardar() } }

    private fun guardar() {
        if (!porGuardar.compareAndSet(true, false)) return
        val f = archivo ?: return
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.bufferedWriter().use { escribir(it) }
            if (!tmp.renameTo(f)) throw java.io.IOException("No se pudo guardar ${f.name}")
        }.onFailure { porGuardar.set(true); android.util.Log.w("Lector", "Replay sin guardar", it) }
    }
}

enum class ReplayPeriodo(val chip: String) {
    SEMANA("Esta semana"),
    MES("Este mes"),
    ANO("Este año"),
    SIEMPRE("Siempre"),
    ;

    /** El rango (inclusivo) que cubre. Null para SIEMPRE. */
    fun rango(hoy: LocalDate): Pair<LocalDate, LocalDate>? = when (this) {
        SEMANA -> hoy.with(DayOfWeek.MONDAY) to hoy
        MES -> YearMonth.from(hoy).let { it.atDay(1) to it.atEndOfMonth() }
        ANO -> LocalDate.of(hoy.year, 1, 1) to LocalDate.of(hoy.year, 12, 31)
        SIEMPRE -> null
    }

    fun etiqueta(hoy: LocalDate): String = when (this) {
        SEMANA -> "Esta semana"
        MES -> YearMonth.from(hoy).month.getDisplayName(java.time.format.TextStyle.FULL, Locale("es"))
            .replaceFirstChar { it.uppercase(Locale.ROOT) } + " ${hoy.year}"
        ANO -> hoy.year.toString()
        SIEMPRE -> "Desde siempre"
    }
}

data class MangaReplay(val titulo: String, val portadaUrl: String?, val fuenteId: Long, val urlManga: String, val caps: Int)
data class NombreReplay(val nombre: String, val caps: Int)

/** Todo lo que dibuja la pantalla Replay, calculado una vez. */
data class ResumenReplay(
    val periodo: ReplayPeriodo,
    val etiqueta: String,
    val capitulos: Int,
    val tiempoMs: Long,
    val mangas: List<MangaReplay>,
    val generos: List<NombreReplay>,
    /** Capítulos por semana (las últimas 12, la más vieja primero), con la etiqueta del lunes. */
    val porSemana: List<Pair<String, Int>>,
    /** Capítulos por mes (los últimos 12). */
    val porMes: List<Pair<String, Int>>,
    val horas: List<Int>,
    val diaMasActivo: LocalDate?,
    val diaMasActivoCaps: Int,
    val rachaActual: Int,
    val rachaMaxima: Int,
    val diasLeyendo: Int,
    val desde: LocalDate?,
) {
    val vacio: Boolean get() = capitulos == 0
    val horaPico: Int? get() = horas.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index
}

object ReplayEstadisticas {

    suspend fun resumen(almacen: Almacen, periodo: ReplayPeriodo): ResumenReplay = withContext(Dispatchers.Default) {
        ReplayRegistro.anotarTiempo(almacen)
        val (todas, tiempo) = ReplayRegistro.instantanea()
        val zona = ZoneId.systemDefault()
        val hoy = LocalDate.now(zona)
        fun dia(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zona).toLocalDate()
        val rango = periodo.rango(hoy)
        val enRango = if (rango == null) todas else todas.filter { dia(it.cuando).let { d -> d >= rango.first && d <= rango.second } }

        val mangas = enRango.groupBy { it.fuenteId to it.urlManga }.map { (_, l) ->
            val ultima = l.maxBy { it.cuando }
            MangaReplay(ultima.titulo, ultima.portadaUrl, ultima.fuenteId, ultima.urlManga, l.size)
        }.sortedByDescending { it.caps }

        // Géneros: de la biblioteca o, si no está, de la ficha guardada. Cada capítulo vota por los géneros de su manga.
        val biblioteca = runCatching { almacen.cargar() }.getOrDefault(emptyList())
            .filter { it.enLinea }.associateBy { it.fuenteId to it.urlManga }
        val votos = HashMap<String, Pair<String, Int>>()
        mangas.forEach { m ->
            val gen = biblioteca[m.fuenteId to m.urlManga]?.generos?.takeIf { it.isNotEmpty() }
                ?: runCatching { com.example.lector.CacheFichas.leer(m.fuenteId, m.urlManga)?.detalle?.generos }.getOrNull()
                ?: emptyList()
            gen.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.forEach { g ->
                val k = g.lowercase(Locale.ROOT)
                val (n0, c0) = votos[k] ?: (g to 0)
                votos[k] = n0 to c0 + m.caps
            }
        }
        val generos = votos.values.map { NombreReplay(it.first, it.second) }.sortedByDescending { it.caps }

        val lunes = hoy.with(DayOfWeek.MONDAY)
        val porDia = todas.groupingBy { dia(it.cuando) }.eachCount()
        val porSemana = (11 downTo 0).map { i ->
            val ini = lunes.minusWeeks(i.toLong())
            val n = (0L..6L).sumOf { porDia[ini.plusDays(it)] ?: 0 }
            "${ini.dayOfMonth}/${ini.monthValue}" to n
        }
        val mesActual = YearMonth.from(hoy)
        val porMesMapa = todas.groupingBy { YearMonth.from(dia(it.cuando)) }.eachCount()
        val porMes = (11 downTo 0).map { i ->
            val ym = mesActual.minusMonths(i.toLong())
            ym.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale("es")).trimEnd('.') to (porMesMapa[ym] ?: 0)
        }

        val horas = MutableList(24) { 0 }
        enRango.forEach { horas[Instant.ofEpochMilli(it.cuando).atZone(zona).hour]++ }
        val diasRango = enRango.groupingBy { dia(it.cuando) }.eachCount()
        val masActivo = diasRango.maxByOrNull { it.value }

        // Rachas: días seguidos con al menos un capítulo (sobre todo el registro).
        val dias = porDia.keys.sorted()
        var max = 0; var run = 0; var previo: LocalDate? = null
        dias.forEach { d ->
            run = if (previo != null && ChronoUnit.DAYS.between(previo, d) == 1L) run + 1 else 1
            if (run > max) max = run
            previo = d
        }
        var actual = 0
        var d = if (porDia.containsKey(hoy)) hoy else hoy.minusDays(1)
        while (porDia.containsKey(d)) { actual++; d = d.minusDays(1) }

        val tiempoMs = tiempo.entries.sumOf { (k, v) ->
            val fecha = runCatching { LocalDate.parse(k) }.getOrNull() ?: return@sumOf 0L
            if (rango == null || (fecha >= rango.first && fecha <= rango.second)) v else 0L
        }

        ResumenReplay(
            periodo = periodo,
            etiqueta = periodo.etiqueta(hoy),
            capitulos = enRango.size,
            tiempoMs = tiempoMs,
            mangas = mangas,
            generos = generos,
            porSemana = porSemana,
            porMes = porMes,
            horas = horas,
            diaMasActivo = masActivo?.key,
            diaMasActivoCaps = masActivo?.value ?: 0,
            rachaActual = actual,
            rachaMaxima = max,
            diasLeyendo = diasRango.size,
            desde = dias.firstOrNull(),
        )
    }
}
