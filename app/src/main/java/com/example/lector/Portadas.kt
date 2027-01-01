package com.example.lector

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Portadas guardadas en disco (cómics locales y mangas de la biblioteca), con caché en memoria.
 * Antes cada tarjeta decodificaba su JPEG en el hilo principal en cuanto aparecía (tirones al hacer scroll en
 * bibliotecas grandes); ahora se decodifica en segundo plano, reducida, y se reutiliza.
 */
object Portadas {
    private val memoria = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 10L).coerceIn(12L * 1024 * 1024, 64L * 1024 * 1024).toInt(),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    /** La copia nítida de la portada grande de Inicio (solo una a la vez). */
    const val GRANDE = "#g"

    fun enMemoria(id: String): ImageBitmap? = memoria.get(id)

    fun olvidar(id: String) {
        memoria.remove(id); memoria.remove(id + GRANDE)
    }

    /** Suelta parte (o todas) las portadas decodificadas; se vuelven a leer del disco al hacer falta. */
    fun recortarMemoria(todo: Boolean) { if (todo) memoria.evictAll() else memoria.trimToSize(memoria.maxSize() / 2) }

    suspend fun cargar(archivo: File, id: String, ladoMax: Int = 600): ImageBitmap? {
        memoria.get(id)?.let { return it }
        return withContext(Dispatchers.IO) {
            if (!archivo.exists()) return@withContext null
            runCatching {
                val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(archivo.path, medidas)
                var muestra = 1
                while (maxOf(medidas.outWidth, medidas.outHeight) / (muestra * 2) >= ladoMax) muestra *= 2
                BitmapFactory.decodeFile(archivo.path, BitmapFactory.Options().apply { inSampleSize = muestra })
                    ?.also { it.prepareToDraw() } // textura a la GPU en segundo plano: sin tirones al desplazar
                    ?.asImageBitmap()
            }.getOrNull()?.also { memoria.put(id, it) }
        }
    }

    /** Guarda la portada bajada de internet de un manga de la biblioteca que no la tenía: la próxima vez sale sin su extensión. */
    fun guardarRemota(almacen: Almacen, id: String, img: ImageBitmap) = Persistencia.enFondo {
        val f = almacen.portadaDe(id)
        if (f.exists() || almacen.comic(id) == null) return@enFondo
        val tmp = File(f.path + ".tmp")
        val bien = tmp.outputStream().use { img.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        if (!bien || !tmp.renameTo(f)) tmp.delete()
    }
}

/** La portada guardada: [lista] = ya se miró en el disco ([img] null entonces quiere decir que no tiene). */
class PortadaLeida(val img: ImageBitmap?, val lista: Boolean)

/** Portada guardada de una serie. Se refresca si se cambia la portada. */
@Composable
fun rememberPortadaLeida(almacen: Almacen, id: String, grande: Boolean = false): PortadaLeida {
    val version = almacen.versionPortadas
    var leida by remember(id) { mutableStateOf(((if (grande) Portadas.enMemoria(id + Portadas.GRANDE) else null) ?: Portadas.enMemoria(id)).let { PortadaLeida(it, it != null) }) }
    LaunchedEffect(id, version) {
        val img = (if (grande) Portadas.cargar(almacen.portadaDe(id), id + Portadas.GRANDE, 1200) else null)
            ?: Portadas.enMemoria(id) ?: Portadas.cargar(almacen.portadaDe(id), id)
        if (!leida.lista || leida.img !== img) leida = PortadaLeida(img, true)
    }
    return leida
}

/** Solo la imagen (null mientras carga o si no tiene). */
@Composable
fun rememberPortada(almacen: Almacen, id: String): ImageBitmap? = rememberPortadaLeida(almacen, id).img
