package com.example.lector.ext

import android.content.Context
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Cómo se llama una fuente que ya no está ni instalada ni en tus listados: del id no se puede sacar el nombre.
 *
 * Mira la tabla que trae la app (assets/fuentes_conocidas.txt, hecha con .github/scripts/nombres_fuentes.py) y lo anotado
 * en este móvil: las fuentes de las copias restauradas y las de las extensiones que quitaste. No trabaja al abrir la app
 * ni guarda la tabla en memoria: solo si falta un nombre recorre el archivo, una vez para todos los que falten, en
 * segundo plano, y recuerda únicamente esos.
 */
class NombresFuente(private val app: Context, private val scope: CoroutineScope) {
    class Nombre(val nombre: String, val lang: String)

    private val sabidos = ConcurrentHashMap<Long, Nombre>()
    private val propias = File(app.filesDir, "fuentes_vistas.txt")

    /** Cambia cuando se averiguan nombres: va de clave en los `remember` que los usan. */
    var version by mutableIntStateOf(0); private set

    // Solo se toca en el hilo principal.
    private val pendientes = HashSet<Long>()

    /** El nombre de [id] o null. En el hilo principal no espera: si aún no se sabe, se busca y la pantalla se repinta. */
    fun de(id: Long): Nombre? {
        if (Looper.getMainLooper().isCurrentThread) {
            @Suppress("UNUSED_VARIABLE") val v = version
            if (sabidos[id] == null && pendientes.add(id) && pendientes.size == 1) buscarPendientes()
        } else preparar(listOf(id))
        return sabidos[id]?.takeIf { it !== NINGUNO }
    }

    private fun buscarPendientes() {
        scope.launch(Dispatchers.Main) {
            delay(32) // Los que pida la misma pantalla van en la misma pasada.
            while (pendientes.isNotEmpty()) {
                val lote = pendientes.toList()
                withContext(Dispatchers.IO) { preparar(lote) }
                pendientes.removeAll(lote.toSet())
            }
            version++
        }
    }

    /** Averigua de una pasada los nombres de [ids] (fuera del hilo principal). */
    @Synchronized fun preparar(ids: Collection<Long>) {
        val faltan = ids.filterTo(HashSet()) { !sabidos.containsKey(it) }
        if (faltan.isEmpty()) return
        runCatching { app.assets.open(TABLA).bufferedReader().use { buscar(it, faltan, sabidos::put) } }
        if (faltan.isNotEmpty() && propias.exists()) runCatching { propias.bufferedReader().use { buscar(it, faltan, sabidos::put) } }
        faltan.forEach { sabidos[it] = NINGUNO }
    }

    /** Guarda los nombres que no estén ya en la tabla ni anotados (fuera del hilo principal). Solo añade al final del archivo. */
    @Synchronized fun anotar(fuentes: Map<Long, Nombre>) {
        val utiles = fuentes.filterValues { n -> n.nombre.any { !it.isDigit() } }
        preparar(utiles.keys)
        val nuevas = utiles.filterKeys { sabidos[it] === NINGUNO }
        if (nuevas.isEmpty()) return
        runCatching { propias.appendText(nuevas.entries.joinToString("") { (id, n) -> linea(id, n) }) }
        sabidos.putAll(nuevas)
        scope.launch(Dispatchers.Main) { version++ }
    }

    companion object {
        const val TABLA = "fuentes_conocidas.txt"
        private val NINGUNO = Nombre("", "")

        internal fun linea(id: Long, n: Nombre) = "$id|${n.lang}|${n.nombre.replace('\n', ' ').replace('\r', ' ')}\n"

        /** Recorre las líneas `id|idioma|nombre`, quita de [faltan] las que encuentra y para en cuanto están todas. */
        internal fun buscar(r: BufferedReader, faltan: MutableSet<Long>, hallada: (Long, Nombre) -> Unit) {
            while (faltan.isNotEmpty()) {
                val l = r.readLine() ?: return
                val a = l.indexOf('|')
                val b = l.indexOf('|', a + 1)
                if (a <= 0 || b < 0) continue
                val id = l.substring(0, a).toLongOrNull() ?: continue
                if (faltan.remove(id)) hallada(id, Nombre(l.substring(b + 1), l.substring(a + 1, b)))
            }
        }
    }
}
