package com.example.lector.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import com.example.lector.Almacen
import com.example.lector.Cbz
import com.example.lector.aHex
import com.example.lector.ext.CapituloFuente
import com.example.lector.ext.FuenteUI
import com.example.lector.ext.MotorFuentes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

/** De dónde salen las páginas de un capítulo: un .cbz del disco o una fuente en línea. */
interface OrigenPaginas {
    /** Identifica el capítulo en las cachés. */
    val id: String
    suspend fun total(): Int
    suspend fun bytes(indice: Int): ByteArray
    /** Borra del disco una página leída en línea (null = todas), para volver a pedirla. */
    suspend fun olvidar(indice: Int?) {}
    /** Descarta la lista de páginas guardada: los enlaces de una web vencen. */
    fun renovar() {}
    /** Anota la proporción de las páginas que ya están en el celular (solo lee sus cabeceras): la tira les reserva su hueco exacto. */
    suspend fun medir() {}
}

/** Un archivo .cbz/.zip del disco (cómic local o capítulo descargado). */
class OrigenArchivo(private val archivo: File) : OrigenPaginas {
    override val id: String = "f:" + archivo.path + ":" + archivo.length()

    override suspend fun total(): Int = withContext(Dispatchers.IO) { Cbz.paginas(archivo).size }

    override suspend fun bytes(indice: Int): ByteArray = withContext(Dispatchers.IO) {
        val nombre = Cbz.paginas(archivo).getOrNull(indice) ?: error("Página ${indice + 1} fuera de rango")
        ZipFile(archivo).use { z -> z.getInputStream(z.getEntry(nombre)).use { it.readBytes() } }
    }

    override suspend fun medir() = medirComo(id)

    /** [como]: el nombre del capítulo en la caché (el de su fuente, si es una descarga). */
    suspend fun medirComo(como: String): Unit = withContext(Dispatchers.IO) {
        runCatching {
            ZipFile(archivo).use { z ->
                Cbz.paginas(archivo).forEachIndexed { i, nombre ->
                    ensureActive()
                    if (!CacheVisor.medida(como, i)) z.getInputStream(z.getEntry(nombre)).use { e ->
                        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeStream(e, null, o)
                        CacheVisor.anotar(como, i, o.outWidth, o.outHeight)
                    }
                }
            }
        }
    }
}

/** Capítulo de una fuente: si está descargado se lee del archivo; si no, de la red (con el cliente de la fuente). */
class OrigenFuente(
    private val almacen: Almacen?,
    private val motor: MotorFuentes,
    private val fuente: FuenteUI,
    private val cap: CapituloFuente,
    private val urlManga: String = "",
) : OrigenPaginas {
    override val id: String = "s:${fuente.id}|$urlManga|${cap.url}" + (cap.memo?.let { "|" + it.hashCode() } ?: "")

    private fun local(): File? = almacen?.archivoDescarga(fuente.id, urlManga, cap.url)?.takeIf { it.exists() && it.length() > 0 }

    override suspend fun total(): Int {
        local()?.let { f -> runCatching { OrigenArchivo(f).total() }.getOrNull()?.takeIf { it > 0 }?.let { return it } }
        return motor.cantidadPaginas(fuente, cap, urlManga)
    }

    override suspend fun bytes(indice: Int): ByteArray {
        local()?.let { f -> runCatching { OrigenArchivo(f).bytes(indice) }.getOrNull()?.let { return it } }
        // Lo ya descargado se guarda en disco: volver a una página no la vuelve a pedir a la red.
        withContext(Dispatchers.IO) { CacheBytes.leer(id, indice) }?.let { return it }
        // Una sola petición por página: el capítulo se baja entero por detrás y, a la vez, la pantalla pide la suya. Antes
        // eran dos descargas de lo mismo, y la que estabas esperando hacía cola detrás de la otra.
        return enRedAhora.esperar("$id|$indice") {
            CacheBytes.leer(id, indice) ?: motor.imagenPagina(fuente, cap, indice, urlManga).also {
                // Solo si es una imagen: un aviso de la web guardado como página repetía el mismo error para siempre.
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(it, 0, it.size, o)
                if (o.outWidth > 0) { CacheBytes.guardar(id, indice, it); CacheVisor.anotar(id, indice, o.outWidth, o.outHeight) }
            }
        }
    }

    override suspend fun olvidar(indice: Int?) {
        withContext(Dispatchers.IO) { if (indice != null) CacheBytes.borrar(id, indice) else CacheBytes.borrarCapitulo(id) }
    }

    override fun renovar() = motor.olvidarPaginas(fuente, cap, urlManga)

    override suspend fun medir() {
        val f = local()
        if (f != null) OrigenArchivo(f).medirComo(id) else withContext(Dispatchers.IO) { CacheBytes.medir(id) }
    }

    /** Deja la página en el disco sin abrirla en memoria. Si ya está, no hace nada. */
    suspend fun asegurar(indice: Int) { if (!CacheBytes.tiene(id, indice)) bytes(indice) }

    /** ¿Hay que traer las páginas de la red? (no si está descargado). */
    val enRed: Boolean get() = local() == null

    private companion object {
        val enRedAhora = TareasCompartidas<ByteArray>(CoroutineScope(SupervisorJob() + Dispatchers.IO), margenMs = 150)
    }
}

/**
 * Bytes de las páginas leídas en línea, en la caché del móvil (Android la puede vaciar si falta espacio). Una carpeta
 * por capítulo; si pasa de 400 MB se borran los capítulos más viejos.
 */
object CacheBytes {
    private var raiz: File? = null
    private var escrituras = 0

    fun iniciar(ctx: android.content.Context) {
        if (raiz != null) return
        raiz = File(ctx.cacheDir, "paginas").apply { mkdirs() }
        com.example.lector.Persistencia.enFondo { recortar() }
    }

    // El nombre de la carpeta es una cuenta cara y se pide varias veces por página: se recuerda la de los últimos capítulos.
    private val nombres = LruCache<String, String>(32)

    private fun carpeta(id: String): File? = raiz?.let {
        val h = nombres.get(id) ?: java.security.MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).aHex().take(20).also { n -> nombres.put(id, n) }
        File(it, h)
    }

    fun tiene(id: String, i: Int): Boolean = carpeta(id)?.let { File(it, "$i").length() > 0 } == true

    fun leer(id: String, i: Int): ByteArray? = carpeta(id)?.let { File(it, "$i") }?.takeIf { it.length() > 0 }?.let { f ->
        runCatching { f.readBytes() }.getOrNull()?.also { f.parentFile?.setLastModified(System.currentTimeMillis()) }
    }

    fun borrar(id: String, i: Int) { carpeta(id)?.let { File(it, "$i").delete() } }

    fun borrarCapitulo(id: String) { carpeta(id)?.deleteRecursively() }

    fun medir(id: String) {
        carpeta(id)?.listFiles()?.forEach { f ->
            val i = f.name.toIntOrNull() ?: return@forEach
            if (CacheVisor.medida(id, i)) return@forEach
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            CacheVisor.anotar(id, i, o.outWidth, o.outHeight)
        }
    }

    fun guardar(id: String, i: Int, b: ByteArray) {
        val c = carpeta(id) ?: return
        runCatching {
            c.mkdirs()
            val tmp = File(c, "$i.tmp"); tmp.writeBytes(b); tmp.renameTo(File(c, "$i"))
            c.setLastModified(System.currentTimeMillis())
        }
        if (++escrituras % 40 == 0) recortar()
    }

    @Synchronized private fun recortar(max: Long = 200L * 1024 * 1024) {
        val dirs = raiz?.listFiles()?.filter { it.isDirectory }?.sortedBy { it.lastModified() } ?: return
        var total = dirs.sumOf { d -> d.listFiles()?.sumOf { it.length() } ?: 0L }
        for (d in dirs) {
            if (total <= max) break
            total -= d.listFiles()?.sumOf { it.length() } ?: 0L
            d.deleteRecursively()
        }
    }
}

/** Una página ya decodificada. Las muy altas (webtoon) vienen partidas en tiras que la GPU sí puede dibujar. */
class PaginaLista(
    val partes: List<ImageBitmap>, val anchoOriginal: Int, val altoOriginal: Int,
    /** Bytes de un GIF o WebP animado (Android 9+): se dibuja moviéndose con [ImagenAnimada]; partes[0] es el primer fotograma. */
    val animada: ByteArray? = null,
    /** Reducción con la que se decodifica la animación (la misma que el primer fotograma). */
    val muestra: Int = 1,
) {
    val ancha: Boolean get() = anchoOriginal > altoOriginal * 1.1f
    val proporcion: Float get() = if (anchoOriginal > 0) altoOriginal.toFloat() / anchoOriginal else 1.45f
    /** La de lo que se dibuja de verdad (con los bordes ya recortados). */
    val proporcionDibujada: Float get() = if (animada != null) proporcion else partes.sumOf { it.height }.toFloat() / partes[0].width.coerceAtLeast(1)
    val bytesMemoria: Int get() = partes.sumOf { it.width * it.height * 4 } + (animada?.size ?: 0)
}

private const val ALTO_TIRA = 4096

/**
 * Caché de páginas decodificadas (por bytes) con una sola decodificación por página aunque la pidan a la vez la
 * pantalla y la precarga, y como mucho 3 descargas/decodificaciones simultáneas.
 */
object CacheVisor {
    private val cache = object : LruCache<String, PaginaLista>(
        (Runtime.getRuntime().maxMemory() / 4L).coerceIn(32L * 1024 * 1024, 160L * 1024 * 1024).toInt(),
    ) {
        override fun sizeOf(key: String, value: PaginaLista): Int = value.bytesMemoria.coerceAtLeast(1)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // Dos a la vez: con tres, abrir páginas grandes dejaba sin procesador a la pantalla mientras se desliza.
    private val limite = Semaphore(2)

    /** Cuánto se puede adelantar sin echar de la memoria lo que se está viendo (más allá se abriría todo una y otra vez). */
    val cupoAdelanto: Int get() = cache.maxSize() * 6 / 10

    /** Proporción alto/ancho de la última página: reserva el hueco con la altura probable (la tira no "salta"). */
    @Volatile var proporcion = 1.45f

    // Proporción de cada página ya vista o descargada: al subir en la tira, o al girar el celular, el hueco mide ya lo que
    // medirá la página y la lectura no salta. La segunda clave es la de la página con los bordes recortados.
    private val proporciones = LruCache<String, Float>(4000)

    fun medida(id: String, indice: Int): Boolean = proporciones.get("$id|$indice|false") != null

    fun anotar(id: String, indice: Int, ancho: Int, alto: Int) {
        if (ancho > 0 && alto > 0) proporciones.put("$id|$indice|false", alto.toFloat() / ancho)
    }

    fun proporcionDe(origen: OrigenPaginas, indice: Int, recortar: Boolean): Float? =
        proporciones.get("${origen.id}|$indice|$recortar") ?: if (recortar) proporciones.get("${origen.id}|$indice|false") else null

    // Páginas que ya entraron una vez en pantalla: al volver a ellas salen sin fundido.
    private val vistas = LruCache<String, Boolean>(2000)
    fun yaVista(clave: String): Boolean = vistas.get(clave) != null
    fun vista(clave: String) { vistas.put(clave, true) }

    fun clave(origen: OrigenPaginas, indice: Int, mitad: Int, ancho: Int, recortar: Boolean) =
        "${origen.id}|$indice|$mitad|$ancho|$recortar"

    fun enMemoria(clave: String): PaginaLista? = cache.get(clave)

    suspend fun obtener(
        origen: OrigenPaginas, indice: Int, mitad: Int, anchoMax: Int, recortar: Boolean,
        permitirHardware: Boolean = true,
    ): PaginaLista {
        val k = clave(origen, indice, mitad, anchoMax, recortar)
        cache.get(k)?.let { return it }
        return tareas.esperar(k) {
            // Los bytes se piden fuera del turno: una descarga lenta no frena a las páginas que ya están en el disco.
            val b = origen.bytes(indice)
            val r = try {
                limite.withPermit { decodificar(b, anchoMax, recortar, mitad, permitirHardware) }
            } catch (e: OutOfMemoryError) {
                throw java.io.IOException("No hay memoria para esta página", e) // un fallo de la página, no un cierre de la app
            } catch (e: ImagenNoValida) {
                origen.olvidar(indice) // dañada en el disco (o guardada así por versiones anteriores): la próxima vez se pide otra
                throw e
            }
            cache.put(k, r)
            if (mitad == 0) {
                proporcion = r.proporcion.coerceIn(0.5f, 3f)
                proporciones.put("${origen.id}|$indice|$recortar", r.proporcionDibujada)
            }
            r
        }
    }
    private val tareas by lazy { TareasCompartidas<PaginaLista>(scope, margenMs = 150) }

    fun vaciar() = cache.evictAll()
}

/** Lo que llegó no es una imagen (o llegó a medias). */
class ImagenNoValida : java.io.IOException("Imagen no válida")

/**
 * Decodifica una página:
 *  - reduce con inSampleSize hasta [anchoMax] de ancho (y como mucho ~24 Mpx);
 *  - [mitad] 1 = mitad izquierda, 2 = mitad derecha (dividir páginas dobles);
 *  - si es muy alta la corta en tiras de 4096 px con BitmapRegionDecoder (sin decodificar la imagen gigante entera);
 *  - con [recortar] quita los márgenes lisos;
 *  - las páginas normales usan bitmaps de hardware (Android 8+): no ocupan memoria de la app y se dibujan más rápido.
 */
suspend fun decodificar(
    bytes: ByteArray, anchoMax: Int, recortar: Boolean, mitad: Int, permitirHardware: Boolean = true,
): PaginaLista = withContext(Dispatchers.Default) {
    val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, medidas)
    val w = medidas.outWidth
    val h = medidas.outHeight
    if (w <= 0 || h <= 0) throw ImagenNoValida()

    val region = when (mitad) {
        1 -> Rect(0, 0, w / 2, h)
        2 -> Rect(w / 2, 0, w, h)
        else -> Rect(0, 0, w, h)
    }
    val rw = region.width()
    val rh = region.height()
    var muestra = 1
    while (rw / (muestra * 2) >= anchoMax || (rw / muestra).toLong() * (rh / muestra) > 24_000_000L) muestra *= 2

    val altoFinal = rh / muestra
    val alta = altoFinal > ALTO_TIRA

    // GIF y WebP animados (Komikku los mueve; antes aquí salían quietos). Se guarda el primer fotograma para medir.
    if (mitad == 0 && !alta && android.os.Build.VERSION.SDK_INT >= 28 && esAnimada(bytes) && variosFotogramas(bytes)) {
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = muestra })
        if (b != null) return@withContext PaginaLista(listOf(b.asImageBitmap()), w, h, animada = bytes, muestra = muestra)
    }

    // «Girar las páginas anchas» de Mihon (mitad 3): entera y girada 90° para que ocupe la pantalla en vertical.
    if (mitad == 3) {
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = muestra })
            ?: throw ImagenNoValida()
        val girada = Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(90f) }, true)
        return@withContext PaginaLista(listOf((if (permitirHardware) aLaGpu(girada) else girada).asImageBitmap()), h, w)
    }

    // Página normal y entera: decodificación directa (de hardware si se puede).
    if (!alta && mitad == 0) {
        val usarHardware = permitirHardware && !recortar && Build.VERSION.SDK_INT >= 26
        val op = BitmapFactory.Options().apply {
            inSampleSize = muestra
            if (usarHardware) inPreferredConfig = Bitmap.Config.HARDWARE
        }
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, op)
            ?: BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = muestra })
            ?: throw ImagenNoValida()
        if (recortar) { bmp = runCatching { Cbz.recortarBordes(bmp) }.getOrDefault(bmp); if (permitirHardware) bmp = aLaGpu(bmp) }
        return@withContext PaginaLista(listOf(bmp.asImageBitmap()), w, h)
    }

    // Tira muy alta: se abre UNA vez y se corta. Pedirla por trozos volvía a recorrer la imagen desde arriba en cada uno.
    if (mitad == 0) {
        val entera = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = muestra })
                ?.let { b -> if (recortar) recortada(b) else b }
        } catch (_: OutOfMemoryError) { null } // sin sitio para la imagen entera: por trozos, como antes
        if (entera != null) {
            val trozos = ArrayList<Bitmap>()
            var listo = false
            try {
                var y = 0
                while (y < entera.height) {
                    ensureActive() // si ya nadie la espera, se deja aquí
                    val alto = minOf(ALTO_TIRA, entera.height - y)
                    val b = Bitmap.createBitmap(entera, 0, y, entera.width, alto)
                    trozos += if (permitirHardware && b !== entera) aLaGpu(b) else b
                    y += alto
                }
                listo = true
            } catch (_: OutOfMemoryError) { // sin sitio para los trozos: se sigue abajo, por regiones
            } finally {
                // Se suelta ya, sin esperar al recolector: son decenas de megas.
                if (!listo) trozos.forEach { it.recycle() }
                if (!listo || trozos.size > 1) entera.recycle()
            }
            if (listo) return@withContext PaginaLista(trozos.map { it.asImageBitmap() }, w, h)
        }
    }

    // Mitades: con BitmapRegionDecoder (no admite GIF; en ese caso se decodifica entera y se corta).
    val decoder = runCatching {
        if (Build.VERSION.SDK_INT >= 31) BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
        else @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
    }.getOrNull()

    val partes = ArrayList<ImageBitmap>()
    if (decoder != null) {
        try {
            val op = BitmapFactory.Options().apply { inSampleSize = muestra }
            val paso = ALTO_TIRA * muestra
            var y = region.top
            while (y < region.bottom) {
                val fin = minOf(y + paso, region.bottom)
                val b = decoder.decodeRegion(Rect(region.left, y, region.right, fin), op) ?: break
                val final = if (recortar && !alta) runCatching { Cbz.recortarBordes(b) }.getOrDefault(b) else b
                partes += (if (permitirHardware) aLaGpu(final) else final).asImageBitmap()
                y = fin
            }
        } finally {
            decoder.recycle()
        }
    }
    if (partes.isEmpty()) {
        val completo = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = muestra })
            ?: throw ImagenNoValida()
        val r = Rect(region.left / muestra, 0, (region.right / muestra).coerceAtMost(completo.width), completo.height)
        var y = 0
        while (y < r.bottom) {
            val alto = minOf(ALTO_TIRA, r.bottom - y)
            partes += Bitmap.createBitmap(completo, r.left, y, r.width(), alto).asImageBitmap()
            y += alto
        }
    }
    PaginaLista(partes, if (mitad == 0) w else rw, h)
}

/** Sin los bordes lisos, y soltando ya la original. Si no hay sitio para la copia, se queda como está. */
private fun recortada(b: Bitmap): Bitmap {
    val r = try { Cbz.recortarBordes(b) } catch (_: OutOfMemoryError) { b }
    if (r !== b) b.recycle()
    return r
}

/**
 * Pasa la imagen a la memoria de la GPU aquí, en segundo plano, y suelta la copia de la app. Si no, se subía (hasta 17 MB
 * por trozo) en el fotograma en que la página entra en la pantalla: el tirón al deslizar.
 */
private fun aLaGpu(b: Bitmap): Bitmap {
    if (b.config == Bitmap.Config.HARDWARE) return b
    val g = runCatching { b.copy(Bitmap.Config.HARDWARE, false) }.getOrNull() ?: return b.also { it.prepareToDraw() }
    b.recycle()
    return g
}

/**
 * Cargas compartidas que se cancelan solas cuando ya nadie las espera (como Coil/Komikku al salir una página de la
 * pantalla): tras un desplazamiento rápido, las páginas que pasaste sueltan su turno y la visible carga antes.
 * [margenMs]: lo que se espera antes de cancelar. Al pasar de capítulo, quien pedía la página y quien la pide ahora se
 * relevan en el mismo instante: sin margen se tiraba a medias y se volvía a pedir y a abrir desde cero.
 */
internal class TareasCompartidas<T>(private val scope: CoroutineScope, private val margenMs: Long = 0) {
    private class Entrada<T>(var esperando: Int) { lateinit var tarea: Deferred<T> }
    private val mapa = HashMap<String, Entrada<T>>()

    suspend fun esperar(k: String, bloque: suspend () -> T): T {
        val e = synchronized(mapa) {
            mapa.getOrPut(k) {
                Entrada<T>(0).also { n ->
                    n.tarea = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                        try { bloque() } finally { synchronized(mapa) { if (mapa[k] === n) mapa.remove(k) } }
                    }
                }
            }.also { it.esperando++ }
        }
        e.tarea.start()
        try {
            return e.tarea.await()
        } finally {
            val sola = synchronized(mapa) { --e.esperando <= 0 && !e.tarea.isCompleted }
            if (sola) { if (margenMs <= 0) soltar(k, e) else scope.launch { delay(margenMs); soltar(k, e) } }
        }
    }

    private fun soltar(k: String, e: Entrada<T>) {
        // La decisión y la retirada van juntas: nadie puede engancharse a una tarea que se va a cancelar.
        val cancelar = synchronized(mapa) {
            (e.esperando <= 0 && !e.tarea.isCompleted).also { if (it && mapa[k] === e) mapa.remove(k) }
        }
        if (cancelar) e.tarea.cancel()
    }
}


/** GIF (cabecera «GIF8») o WebP con la marca de animación en su bloque VP8X. */
fun esAnimada(b: ByteArray): Boolean {
    if (b.size > 6 && b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte() && b[3] == '8'.code.toByte()) return true
    if (b.size < 21) return false
    fun en(i: Int, t: String) = t.indices.all { b[i + it] == t[it].code.toByte() }
    return en(0, "RIFF") && en(8, "WEBP") && en(12, "VP8X") && (b[20].toInt() and 0x02) != 0
}

/** Un GIF de un solo fotograma sigue el camino normal (recorte de bordes y bitmap de hardware). */
private fun variosFotogramas(b: ByteArray): Boolean {
    if (b[0] != 'G'.code.toByte()) return true // WebP: ya se miró la marca de animación
    if (android.os.Build.VERSION.SDK_INT < 28) return false
    return runCatching {
        android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(b))) { d, info, _ ->
            d.setTargetSize((info.size.width / 8).coerceAtLeast(1), (info.size.height / 8).coerceAtLeast(1))
        } is android.graphics.drawable.AnimatedImageDrawable
    }.getOrDefault(false)
}

/** Dibuja una imagen animada con AnimatedImageDrawable (Android 9+), con el filtro de color del visor. */
@androidx.compose.runtime.Composable
fun ImagenAnimada(
    bytes: ByteArray,
    muestra: Int,
    primerFotograma: androidx.compose.ui.graphics.ImageBitmap,
    filtro: androidx.compose.ui.graphics.ColorFilter?,
    modifier: androidx.compose.ui.Modifier,
    ajustarAncho: Boolean = false,
) {
    if (android.os.Build.VERSION.SDK_INT < 28) return
    var dib by androidx.compose.runtime.remember(bytes) { androidx.compose.runtime.mutableStateOf<android.graphics.drawable.Drawable?>(null) }
    androidx.compose.runtime.LaunchedEffect(bytes) {
        dib = withContext(Dispatchers.Default) {
            runCatching {
                android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))) { d, info, _ ->
                    if (muestra > 1) d.setTargetSize((info.size.width / muestra).coerceAtLeast(1), (info.size.height / muestra).coerceAtLeast(1))
                }
            }.getOrNull()
        }
    }
    androidx.compose.runtime.DisposableEffect(dib) {
        (dib as? android.graphics.drawable.AnimatedImageDrawable)?.start()
        onDispose { (dib as? android.graphics.drawable.AnimatedImageDrawable)?.stop() }
    }
    // Mientras se prepara la animación se ve el primer fotograma (sin parpadeo).
    if (dib == null) {
        androidx.compose.foundation.Image(
            primerFotograma, null, modifier,
            contentScale = if (ajustarAncho) androidx.compose.ui.layout.ContentScale.FillWidth else androidx.compose.ui.layout.ContentScale.Fit,
            colorFilter = filtro,
        )
        return
    }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { c -> android.widget.ImageView(c).apply { scaleType = android.widget.ImageView.ScaleType.FIT_CENTER; adjustViewBounds = ajustarAncho } },
        update = { v ->
            if (v.drawable !== dib) v.setImageDrawable(dib)
            v.colorFilter = filtro?.asAndroidColorFilter()
        },
        modifier = modifier,
    )
}
