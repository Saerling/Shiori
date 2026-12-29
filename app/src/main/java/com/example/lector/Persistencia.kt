package com.example.lector

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Datos que crecen con la biblioteca (capítulos leídos, marcados, páginas, capítulos conocidos de cada manga) en
 * archivos propios, NO en SharedPreferences: Android carga cada archivo de preferencias entero en memoria y lo reescribe
 * entero en cada cambio, y con una biblioteca grande eso eran decenas de MB y cierres por falta de memoria.
 *
 * Las escrituras van a un único hilo de fondo y se agrupan (varios cambios seguidos = una escritura), línea a línea,
 * sin montar un texto gigante en memoria. Se escribe a un .tmp y se renombra: un corte a medias no deja el archivo roto.
 */
object Persistencia {
    internal val hilo = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "lector-guardado").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }

    /** Escribe [lineas] en [archivo] de forma segura (tmp en disco de verdad + renombrar: un apagón no lo deja vacío). */
    fun escribirLineas(archivo: File, lineas: Sequence<String>) {
        archivo.parentFile?.mkdirs()
        val tmp = File(archivo.path + ".tmp")
        java.io.FileOutputStream(tmp).use { fo ->
            val w = fo.writer(Charsets.UTF_8).buffered(64 * 1024)
            lineas.forEach { w.write(it); w.write('\n'.code) }
            w.flush(); fo.fd.sync()
        }
        if (!tmp.renameTo(archivo)) { archivo.delete(); if (!tmp.renameTo(archivo)) throw java.io.IOException("No se pudo guardar ${archivo.name}") }
    }

    fun leerLineas(archivo: File): List<String> =
        if (!archivo.exists()) emptyList() else archivo.bufferedReader(Charsets.UTF_8).useLines { s -> s.filter { it.isNotEmpty() }.toList() }

    /**
     * Como [escribirLineas] pero comprimido (gzip rápido). Para listas largas y repetitivas (direcciones de capítulos que
     * comparten casi todo el principio): ocupan del orden de 10 veces menos en el móvil.
     */
    fun escribirLineasGz(archivo: File, lineas: Sequence<String>) {
        archivo.parentFile?.mkdirs()
        val tmp = File(archivo.path + ".tmp")
        java.io.FileOutputStream(tmp).use { fo ->
            val gz = object : java.util.zip.GZIPOutputStream(fo, 32 * 1024) { init { def.setLevel(java.util.zip.Deflater.BEST_SPEED) } }
            gz.use {
                val w = it.bufferedWriter(Charsets.UTF_8)
                lineas.forEach { l -> w.write(l); w.write('\n'.code) }
                w.flush(); it.finish(); fo.fd.sync() // en el disco de verdad antes de renombrar
            }
        }
        if (!tmp.renameTo(archivo)) { archivo.delete(); tmp.renameTo(archivo) }
    }

    /** Lee un archivo de líneas, comprimido con [escribirLineasGz] o en texto plano (los de versiones anteriores). */
    fun leerLineasGzOTexto(archivo: File): List<String> {
        if (!archivo.exists()) return emptyList()
        val entrada = java.io.BufferedInputStream(archivo.inputStream(), 32 * 1024)
        entrada.mark(2)
        val esGz = entrada.read() == 0x1f && entrada.read() == 0x8b
        entrada.reset()
        val flujo = if (esGz) java.util.zip.GZIPInputStream(entrada, 32 * 1024) else entrada
        return flujo.bufferedReader(Charsets.UTF_8).useLines { s -> s.filter { it.isNotEmpty() }.toList() }
    }

    /** Ejecuta en el hilo de guardado. */
    fun enFondo(tarea: () -> Unit) { hilo.execute { runCatching(tarea) } }
}

/**
 * Un conjunto (o mapa) guardado en un archivo, con escrituras agrupadas: [guardar] recibe el estado actual (inmutable)
 * y, al cabo de [esperaMs], se escribe la última versión. Varios cambios en ese rato = una sola escritura.
 */
class ArchivoAgrupado(private val archivo: File, private val esperaMs: Long = 400) {
    private val pendiente = java.util.concurrent.atomic.AtomicReference<(() -> Sequence<String>)?>(null)
    private val despues = java.util.concurrent.ConcurrentLinkedQueue<() -> Unit>()
    private val programado = AtomicBoolean(false)

    fun existe() = archivo.exists()
    fun leer(): List<String> = Persistencia.leerLineas(archivo)

    /** [alEscribir]: lo que solo debe hacerse cuando [lineas] ya esté en el disco. */
    fun guardar(alEscribir: (() -> Unit)? = null, lineas: () -> Sequence<String>) {
        pendiente.set(lineas)
        alEscribir?.let { despues.add(it) }
        if (programado.compareAndSet(false, true)) {
            Persistencia.hilo.schedule({
                programado.set(false)
                escribirPendiente()
            }, esperaMs, TimeUnit.MILLISECONDS)
        }
    }

    /** Escribe ya lo que estuviera esperando (al salir de la app: Android puede cerrarla en cualquier momento). */
    fun guardarYa() { Persistencia.hilo.execute { escribirPendiente() } }

    // Se retira y se lee en un solo paso: un cambio que llegue justo ahora queda para la siguiente escritura, no se pierde.
    private fun escribirPendiente() {
        // Las tareas se apuntan después que sus datos: las que se retiren aquí van seguro en esta escritura o en una anterior.
        val tareas = generateSequence { despues.poll() }.toList()
        val p = pendiente.getAndSet(null)
        val fallo = p?.let { runCatching { Persistencia.escribirLineas(archivo, it()) }.exceptionOrNull() }
        if (fallo == null) despues.addAll(tareas.filter { runCatching(it).isFailure }) else {
            // Sin espacio o sin memoria: queda para el siguiente guardado (o al salir), salvo que ya haya algo más nuevo.
            android.util.Log.e("Lector", "no se pudo guardar ${archivo.name}", fallo)
            pendiente.compareAndSet(null, p)
            despues.addAll(tareas)
        }
    }
}

/**
 * Capítulos conocidos de cada manga (para saber cuáles son nuevos al actualizar): un archivo pequeño por manga,
 * comprimido (con 600 mangas grandes pasaban de 100 MB en texto plano). Antes iban todos juntos en las preferencias.
 */
class CapitulosConocidos(carpetaBase: File) {
    private val carpeta = File(carpetaBase, "conocidos").apply { mkdirs() }

    // Listas que esperan a que sus novedades estén en el disco (nombre del archivo -> direcciones).
    private val enEspera = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    private fun archivo(fuenteId: Long, urlManga: String): File {
        val h = MessageDigest.getInstance("SHA-1").digest("$fuenteId|$urlManga".toByteArray()).aHex()
        return File(carpeta, h)
    }

    fun limpiar(conservar: Set<Pair<Long, String>>): Int {
        val nombres = conservar.mapTo(HashSet()) { archivo(it.first, it.second).name }
        return carpeta.listFiles()?.count { it.isFile && !it.name.startsWith(".") && it.name !in nombres && it.delete() } ?: 0
    }

    /**
     * null = nunca se registró. También si el archivo quedó vacío o roto (una lista vacía nunca se guarda): se vuelve a tomar
     * como base la próxima lista, en vez de dar por nuevos todos los capítulos.
     */
    fun leer(fuenteId: Long, urlManga: String): Set<String>? {
        val f = archivo(fuenteId, urlManga)
        enEspera[f.name]?.let { return it }
        return if (f.exists()) runCatching { Persistencia.leerLineasGzOTexto(f).toHashSet() }.getOrNull()?.takeIf { it.isNotEmpty() } else null
    }

    fun guardar(fuenteId: Long, urlManga: String, urls: Set<String>) {
        val f = archivo(fuenteId, urlManga)
        // Si ese manga espera a sus novedades, se cambia lo que espera; escribirlo ya se adelantaría a ellas.
        if (enEspera.computeIfPresent(f.name) { _, _ -> urls.toHashSet() } != null) return
        val copia = urls.toList()
        Persistencia.enFondo { Persistencia.escribirLineasGz(f, copia.asSequence()) }
    }

    /**
     * Como [guardar], pero no escribe hasta que se llame a lo que devuelve (en el hilo de guardado). Así un capítulo
     * nuevo solo pasa a «conocido» cuando su novedad ya está guardada: si la app se cierra en medio, vuelve a salir.
     */
    fun guardarEnEspera(fuenteId: Long, urlManga: String, urls: Set<String>): () -> Unit {
        val f = archivo(fuenteId, urlManga)
        enEspera[f.name] = urls
        return {
            while (true) {
                val v = enEspera[f.name] ?: break
                Persistencia.escribirLineasGz(f, v.asSequence())
                if (enEspera.remove(f.name, v)) break
            }
        }
    }

    fun olvidar(fuenteId: Long, urlManga: String) {
        val f = archivo(fuenteId, urlManga)
        enEspera.remove(f.name)
        Persistencia.enFondo { f.delete() }
    }

    /** Pasa a comprimidos los archivos que quedaron en texto plano (una sola vez: deja una marca en la carpeta). */
    fun comprimirViejos() {
        val marca = File(carpeta, ".comprimidos")
        if (marca.exists()) return
        carpeta.listFiles()?.forEach { f ->
            if (!f.isFile || f.name.startsWith(".") || f.name.endsWith(".tmp")) return@forEach
            runCatching {
                val esGz = f.inputStream().use { it.read() == 0x1f && it.read() == 0x8b }
                if (!esGz) Persistencia.escribirLineasGz(f, Persistencia.leerLineas(f).asSequence())
            }
        }
        runCatching { marca.createNewFile() }
    }

    /** Escritura inmediata (para la migración desde las preferencias). */
    fun guardarYa(fuenteId: Long, urlManga: String, urls: Collection<String>) {
        val f = archivo(fuenteId, urlManga)
        if (enEspera.computeIfPresent(f.name) { _, _ -> urls.toHashSet() } == null) Persistencia.escribirLineasGz(f, urls.asSequence())
    }
}

/**
 * Conjunto de números de 64 bits sin objetos por elemento (direccionamiento abierto): 300.000 capítulos leídos ocupan
 * ~5 MB en vez de los ~60 MB de un Set<String>. Se modifica en sitio (antes se copiaba el conjunto entero en cada
 * capítulo leído). Seguro entre hilos (los métodos están sincronizados).
 */
class ConjuntoLargo(capacidad: Int = 1024) {
    private var tabla = LongArray(potencia(capacidad * 2))
    var size = 0; private set

    private fun potencia(n: Int): Int { var c = 16; while (c < n) c = c shl 1; return c }

    /** 0 marca hueco libre: el 0 real se guarda como 1 (una colisión en 2^64, despreciable). */
    private fun norm(v: Long) = if (v == 0L) 1L else v
    private fun pos(v: Long, mask: Int) = ((v xor (v ushr 32)).toInt() * -0x61c88647) and mask

    @Synchronized fun contains(v0: Long): Boolean {
        val v = norm(v0); val mask = tabla.size - 1
        var i = pos(v, mask)
        while (true) { val x = tabla[i]; if (x == 0L) return false; if (x == v) return true; i = (i + 1) and mask }
    }

    @Synchronized fun add(v0: Long): Boolean {
        val v = norm(v0)
        if ((size + 1) * 2 > tabla.size) crecer()
        val mask = tabla.size - 1
        var i = pos(v, mask)
        while (true) {
            val x = tabla[i]
            if (x == 0L) { tabla[i] = v; size++; return true }
            if (x == v) return false
            i = (i + 1) and mask
        }
    }

    @Synchronized fun remove(v0: Long): Boolean {
        val v = norm(v0); val mask = tabla.size - 1
        var i = pos(v, mask)
        while (true) {
            val x = tabla[i]
            if (x == 0L) return false
            if (x == v) break
            i = (i + 1) and mask
        }
        // Borrado con desplazamiento hacia atrás (sin lápidas).
        tabla[i] = 0L; size--
        var j = (i + 1) and mask
        while (tabla[j] != 0L) {
            val y = tabla[j]; tabla[j] = 0L; size--
            addSinCrecer(y)
            j = (j + 1) and mask
        }
        return true
    }

    private fun addSinCrecer(v: Long) {
        val mask = tabla.size - 1
        var i = pos(v, mask)
        while (tabla[i] != 0L) i = (i + 1) and mask
        tabla[i] = v; size++
    }

    private fun crecer() {
        val vieja = tabla
        tabla = LongArray(vieja.size * 2); size = 0
        for (x in vieja) if (x != 0L) addSinCrecer(x)
    }

    @Synchronized fun addAll(otro: ConjuntoLargo) { otro.aArreglo().forEach { add(it) } }

    @Synchronized fun aArreglo(): LongArray {
        val r = LongArray(size); var k = 0
        for (x in tabla) if (x != 0L) r[k++] = x
        return r
    }

    companion object {
        /** Huella de 64 bits de un capítulo («fuente|url»): FNV-1a + mezcla final. */
        fun clave(fuenteId: Long, url: String): Long {
            var h = -0x340d631b7bdddcdbL xor (fuenteId * -0x61c8864680b583ebL)
            for (ch in url) { h = h xor ch.code.toLong(); h *= 0x100000001b3L }
            h = h xor (h ushr 33); h *= -0xae502812aa7333L; h = h xor (h ushr 33); h *= -0x3b314601e57a13adL; h = h xor (h ushr 33)
            return h
        }

        /** Lo mismo desde el texto «fuente|url» de las versiones anteriores. */
        fun claveDeTexto(k: String): Long? {
            val i = k.indexOf('|'); if (i <= 0) return null
            val f = k.substring(0, i).toLongOrNull() ?: return null
            return clave(f, k.substring(i + 1))
        }
    }
}

/**
 * Guarda un [ConjuntoLargo] en binario (8 bytes por elemento), agrupando cambios seguidos en una escritura. Conserva el
 * archivo de hace un día o más («.bak»): si el bueno falta o quedó vacío por un apagón, se lee ese.
 */
class ArchivoConjuntoLargo(private val archivo: File, private val esperaMs: Long = 600) {
    private val respaldo = File(archivo.path + ".bak")
    private val programado = AtomicBoolean(false)
    /** El archivo bueno no se pudo leer: no se guarda encima del respaldo. */
    @Volatile private var danado = false
    fun existe() = archivo.exists() || respaldo.exists()

    fun leer(): ConjuntoLargo {
        runCatching { leerDe(archivo) }.getOrNull()?.let { if (it.size > 0 || !respaldo.exists()) return it }
        if (!respaldo.exists()) return leerDe(archivo)
        danado = true
        android.util.Log.e("Lector", "${archivo.name} no se puede leer: se usa el respaldo")
        return leerDe(respaldo)
    }

    private fun leerDe(f: File): ConjuntoLargo {
        val bytes = f.readBytes()
        val n = bytes.size / 8
        val c = ConjuntoLargo(n)
        val bb = java.nio.ByteBuffer.wrap(bytes)
        // Un cero nunca se escribe (se guarda como 1): si sale, es un trozo que no llegó al disco.
        repeat(n) { val v = bb.long; if (v == 0L && respaldo.exists() && f != respaldo) error("dañado"); if (v != 0L) c.add(v) }
        return c
    }

    fun guardar(c: ConjuntoLargo) {
        if (!programado.compareAndSet(false, true)) return
        Persistencia.hilo.schedule({ escribirSiHace(c) }, esperaMs, TimeUnit.MILLISECONDS)
    }

    /** Escribe ya lo que estuviera esperando (al salir de la app). */
    fun guardarYa(c: ConjuntoLargo) { if (programado.get()) Persistencia.hilo.execute { escribirSiHace(c) } }

    private fun escribirSiHace(c: ConjuntoLargo) {
        if (programado.getAndSet(false)) runCatching { escribirYa(c) }.onFailure { android.util.Log.e("Lector", "no se pudo guardar ${archivo.name}", it) }
    }

    fun escribirYa(c: ConjuntoLargo) {
        val datos = c.aArreglo()
        archivo.parentFile?.mkdirs()
        val tmp = File(archivo.path + ".tmp")
        java.io.FileOutputStream(tmp).use { fo ->
            val o = java.io.DataOutputStream(fo.buffered(64 * 1024))
            datos.forEach { o.writeLong(it) }
            o.flush(); fo.fd.sync()
        }
        if (danado) { respaldo.setLastModified(System.currentTimeMillis()); danado = false }
        else if (archivo.length() > 0 && System.currentTimeMillis() - respaldo.lastModified() > 24L * 60 * 60 * 1000) {
            respaldo.delete()
            if (archivo.renameTo(respaldo)) respaldo.setLastModified(System.currentTimeMillis())
        }
        if (!tmp.renameTo(archivo)) { archivo.delete(); if (!tmp.renameTo(archivo)) throw java.io.IOException("No se pudo guardar ${archivo.name}") }
        if (datos.isEmpty()) respaldo.delete() // vaciado a propósito: el respaldo no debe volver
    }
}

private val DIGITOS_HEX = "0123456789abcdef".toCharArray()

/** Bytes en hexadecimal (para nombres de archivo de cachés). Sin String.format por byte: se llama en cada portada. */
fun ByteArray.aHex(): String {
    val r = CharArray(size * 2)
    for (i in indices) { val v = this[i].toInt() and 0xFF; r[i * 2] = DIGITOS_HEX[v ushr 4]; r[i * 2 + 1] = DIGITOS_HEX[v and 0x0F] }
    return String(r)
}
