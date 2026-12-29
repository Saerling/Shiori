package com.example.lector.ui

import android.util.Log
import com.example.lector.ext.ExtManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Solo en compilaciones depurables: prepara una búsqueda global con las fuentes de una extensión y mide la memoria
 * mientras busca (.github/scripts/memoria.sh). No anota títulos ni portadas: solo cifras.
 */
object PruebaMemoria {
    /** Con la prueba en marcha, cada respuesta de red deja su tamaño en el registro (ver CorteRed). */
    @Volatile var activa = false

    /** Imita un servidor que ignora «Range» en el índice de Hitomi: en vez de un trozo manda los 2,7 GB enteros. */
    @Volatile var sinRangos = false

    fun peticion(r: okhttp3.Request): okhttp3.Request =
        if (sinRangos && r.url.encodedPath.endsWith(".data")) r.newBuilder().removeHeader("Range").build() else r

    /** Memoria ocupada a propósito, para imitar una app ya cargada o un teléfono con menos. */
    private var lastre: ByteArray? = null
    fun ocupar(megas: Int) { lastre = if (megas > 0) ByteArray(megas * 1_048_576) else null }

    /** «Relacionados» de una ficha con título largo, en todas las fuentes de [pkg] activas a la vez. */
    suspend fun relacionados(ext: ExtManager, pkg: String, titulo: String) = kotlinx.coroutines.coroutineScope {
        val motor = com.example.lector.ext.Motor.actual ?: return@coroutineScope
        ext.fuentes.filter { it.pkg == pkg && ext.activa(it.id) }.forEach { f ->
            launch(kotlinx.coroutines.Dispatchers.IO) {
                val r = runCatching { motor.relacionados(f, com.example.lector.ext.MangaFuente("/galleries/1.html", titulo, null)) }
                Log.i("LectorPrueba", "busqueda ${f.lang}: relacionados " + r.fold({ "${it.size}" }, { "FALLO ${it.message}" }))
            }
        }
    }

    fun mb(b: Long) = b / 1_048_576

    /** Anota cada segundo la memoria en uso y el máximo visto. Con [seguir] en falso, termina. */
    fun vigilar(seguir: () -> Boolean) {
        val rt = Runtime.getRuntime()
        Thread {
            var pico = 0L
            var n = 0
            try {
                while (seguir()) {
                    val u = rt.totalMemory() - rt.freeMemory()
                    if (u > pico) pico = u
                    if (n++ % 20 == 0) Log.i("LectorPrueba", "heap usado=${mb(u)} pico=${mb(pico)} max=${mb(rt.maxMemory())}")
                    Thread.sleep(50)
                }
            } catch (e: OutOfMemoryError) {
                Log.e("LectorPrueba", "heap SIN MEMORIA en el medidor")
            }
            Log.i("LectorPrueba", "heap FIN pico=${mb(pico)} max=${mb(rt.maxMemory())}")
        }.apply { isDaemon = true; name = "medidor-prueba" }.start()
    }

    /** Confía en [pkg] (con «*» al final, en todas las que empiecen así) y deja activas solo sus fuentes de [idiomas] (vacío = todas). Devuelve cuántas quedan. */
    suspend fun preparar(ext: ExtManager, pkg: String, idiomas: Set<String>): Int {
        fun es(p: String) = if (pkg.endsWith("*")) p.startsWith(pkg.dropLast(1)) else p == pkg
        ext.refrescarInstaladas()
        repeat(60) {
            ext.confiarTodas(ext.instaladas.filter { es(it.pkg) && !it.confiable })
            if (ext.fuentes.none { es(it.pkg) }) delay(500)
        }
        // Los identificadores son provisionales hasta que la extensión termina de cargar: se espera a que dejen de cambiar.
        var antes = emptyList<Long>()
        for (i in 1..40) { delay(6000); val ids = ext.fuentes.map { it.id }; if (ids == antes) break; antes = ids }
        ext.activarTodosIdiomas()
        val (si, no) = ext.fuentes.partition { es(it.pkg) && (idiomas.isEmpty() || it.lang in idiomas) }
        ext.activarTodas(si.map { it.id }, true); ext.activarTodas(no.map { it.id }, false)
        delay(500)
        return si.size
    }
}
