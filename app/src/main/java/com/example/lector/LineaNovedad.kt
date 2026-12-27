package com.example.lector

/** Cuántos capítulos guarda la pantalla Novedades (los más recientes). */
const val MAX_NOVEDADES = 3000

/**
 * Una novedad por línea en «novedades.txt», con los campos separados por tabuladores. No es JSON a propósito: la lista
 * se lee entera al abrir la app y con miles de capítulos el JSON tardaba varias veces más.
 */
internal object LineaNovedad {
    private fun StringBuilder.campo(s: String): StringBuilder {
        for (c in s) when (c) {
            '\\' -> append("\\\\")
            '\t' -> append("\\t")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            else -> append(c)
        }
        return this
    }

    private fun texto(s: String): String {
        if (s.indexOf('\\') < 0) return s
        val r = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c != '\\' || i == s.length) { r.append(c); continue }
            when (val e = s[i++]) { 't' -> r.append('\t'); 'n' -> r.append('\n'); 'r' -> r.append('\r'); else -> r.append(e) }
        }
        return r.toString()
    }

    fun escribir(a: ActualizacionCap): String = StringBuilder(256)
        .append(a.fuenteId).append('\t').campo(a.urlManga).append('\t').campo(a.titulo).append('\t').campo(a.portadaUrl.orEmpty())
        .append('\t').campo(a.capUrl).append('\t').campo(a.capNombre).append('\t').append(a.capNumero).append('\t').append(a.capFecha)
        .append('\t').campo(a.scanlator.orEmpty()).append('\t').append(a.detectado).toString()

    /** Las líneas que no se entiendan se saltan. Los textos repetidos (título, dirección, portada) se comparten en memoria. */
    fun leer(lineas: List<String>): List<ActualizacionCap> {
        val vistos = HashMap<String, String>()
        fun comun(s: String) = texto(s).let { t -> vistos.getOrPut(t) { t } }
        return lineas.mapNotNull { l ->
            val p = l.split('\t')
            if (p.size < 10) return@mapNotNull null
            ActualizacionCap(
                fuenteId = p[0].toLongOrNull() ?: return@mapNotNull null,
                urlManga = comun(p[1]), titulo = comun(p[2]), portadaUrl = comun(p[3]).ifBlank { null },
                capUrl = texto(p[4]), capNombre = texto(p[5]), capNumero = p[6].toFloatOrNull() ?: -1f,
                capFecha = p[7].toLongOrNull() ?: 0L, scanlator = comun(p[8]).ifBlank { null }, detectado = p[9].toLongOrNull() ?: 0L,
            )
        }
    }
}
