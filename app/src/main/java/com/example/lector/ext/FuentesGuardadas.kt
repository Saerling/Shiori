package com.example.lector.ext

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Las fuentes que dio cada extensión la última vez que se cargó su código (paquete + versión + firma), guardadas en el
 * móvil. Así, al abrir la app se sabe qué fuentes hay sin cargar cientos de extensiones; si una cambia de versión, se
 * vuelve a cargar. Al actualizar Shiori ([app] = su versión) también: así se nota si alguna dejó de servir.
 */
internal class FuentesGuardadas(
    private val archivo: File, private val app: String,
    /** Fuentes que dejan de estar (se quitó su extensión o la versión nueva ya no las trae): para no perder su nombre. */
    private val alPerder: (List<FuenteInfo>) -> Unit = {},
) {
    private var datos: HashMap<String, List<FuenteInfo>>? = null
    private var cambio = false

    private fun clave(e: ExtInstalada) = "${e.pkg}:${e.versionCode}:${e.firma}"

    private fun abiertas(): HashMap<String, List<FuenteInfo>> = datos ?: HashMap<String, List<FuenteInfo>>().also { m ->
        runCatching {
            if (archivo.exists()) {
                val todo = JSONObject(archivo.readText())
                val o = todo.optJSONObject("fuentes")?.takeIf { todo.optString("app") == app } ?: JSONObject()
                for (k in o.keys()) {
                    val a = o.getJSONArray(k)
                    val pkg = k.substringBefore(':')
                    m[k] = (0 until a.length()).map { i ->
                        val f = a.getJSONArray(i)
                        FuenteInfo(f.getString(0).toLong(), f.getString(1), f.getString(2), f.getString(3), pkg)
                    }
                }
            }
        }.onFailure { m.clear() }
        datos = m
    }

    /** Lo guardado de [e], o null si nunca se cargó esta versión (o no dio ninguna fuente). */
    @Synchronized fun leer(e: ExtInstalada): List<FuenteInfo>? = abiertas()[clave(e)]?.takeIf { it.isNotEmpty() }

    /** Anota lo que dio [e]. Devuelve si es distinto de lo que había. */
    @Synchronized fun poner(e: ExtInstalada, fuentes: List<FuenteInfo>): Boolean {
        val m = abiertas()
        val k = clave(e)
        if (m[k] == fuentes) return false
        val quedan = fuentes.mapTo(HashSet()) { it.id }
        quitar({ it.startsWith("${e.pkg}:") }) { it.id !in quedan }
        m[k] = fuentes
        cambio = true
        return true
    }

    /** Quita las de extensiones que ya no están. */
    @Synchronized fun limpiar(instaladas: List<ExtInstalada>) {
        if (instaladas.isEmpty()) return
        val vivas = instaladas.mapTo(HashSet()) { it.pkg }
        if (quitar({ it.substringBefore(':') !in vivas }) { true }) cambio = true
    }

    private fun quitar(cual: (String) -> Boolean, perdida: (FuenteInfo) -> Boolean): Boolean {
        val m = abiertas()
        val claves = m.keys.filter(cual)
        val perdidas = claves.flatMap { m.remove(it).orEmpty() }.filter(perdida)
        if (perdidas.isNotEmpty()) alPerder(perdidas)
        return claves.isNotEmpty()
    }

    @Synchronized fun escribir() {
        if (!cambio) return
        runCatching {
            val o = JSONObject()
            abiertas().forEach { (k, l) ->
                o.put(k, JSONArray().also { a -> l.forEach { f -> a.put(JSONArray().put(f.id.toString()).put(f.nombre).put(f.lang).put(f.baseUrl)) } })
            }
            val tmp = File(archivo.path + ".tmp")
            tmp.writeText(JSONObject().put("app", app).put("fuentes", o).toString())
            if (!tmp.renameTo(archivo)) { archivo.delete(); tmp.renameTo(archivo) }
            cambio = false
        }
    }
}
