package com.example.lector.ext

/**
 * Qué fuentes de las que hay se parecen a una que ya no existe. Solo compara nombres (una web que cierra suele volver con otro
 * dominio o casi el mismo nombre): sin internet y sin cargar el código de ninguna extensión.
 */
object Parecidas {
    /** Desde aquí se enseña como posible; desde [CASI_IGUAL], parece la misma con el nombre retocado. */
    const val MINIMO = 0.6f
    const val CASI_IGUAL = 0.93f

    class Candidata(
        val id: Long, val nombre: String, val lang: String, val pkg: String, val parecido: Float,
        val instalada: FuenteUI?, val disponible: ExtDisponible?,
    )

    // Palabras que llevan cientos de fuentes: que coincidan no dice nada. Las largas, antes que las que contienen.
    private val COMUNES = Regex(
        "translations?|webtoons?|scanlations?|scanlators?|fansubs?|scanner|scans?|hentai|mangas?|manhwas?|manhuas?|toons?|" +
            "comics?|novels?|online|reader|read|team|official|the",
    )
    private val DOMINIO = Regex("\\.(com|net|org|io|to|me|cc|co|xyz|site|online|club|info|tv|fr|es|ru|in|lat|app|gg|ms)\\b|\\(unoriginal\\)")
    private val ACENTOS = Regex("\\p{Mn}+")

    /** Un nombre listo para comparar: solo letras y números ([todo]) y lo mismo sin las palabras comunes ([propio]). */
    class Clave(nombre: String) {
        val todo: String
        val propio: String
        init {
            val bajo = java.text.Normalizer.normalize(nombre.lowercase(), java.text.Normalizer.Form.NFD).replace(ACENTOS, "")
            val limpio = bajo.replace(DOMINIO, "").filter { it.isLetterOrDigit() }
            todo = limpio.ifEmpty { bajo.trim() }
            propio = todo.replace(COMUNES, "")
        }
    }

    /** De 0 (nada) a 1 (el mismo nombre). Lo que decide es la parte propia: «Lector Manga» y «Leer Manga» no son la misma. */
    fun parecido(a: Clave, b: Clave): Float {
        if (a.todo == b.todo) return 1f
        val entero = similitud(a.todo, b.todo)
        if (a.propio.isEmpty() || b.propio.isEmpty()) return entero * 0.6f
        // Con una o dos letras propias («E», «N»), que coincidan puede ser casualidad.
        if (a.propio == b.propio) return if (a.propio.length >= 3) 0.62f + 0.36f * entero else 0.55f + 0.3f * entero
        return 0.3f * entero + 0.7f * similitud(a.propio, b.propio)
    }

    /** 1 − distancia de edición / largo. */
    fun similitud(a: String, b: String): Float {
        val largo = maxOf(a.length, b.length)
        if (largo == 0) return 1f
        // Con largos muy distintos ya no puede salir parecido: se ahorra la cuenta.
        val corto = minOf(a.length, b.length)
        if (corto * 2 < largo) return if (corto >= 4 && (a.startsWith(b) || b.startsWith(a))) 0.6f else 0f
        var previa = IntArray(b.length + 1) { it }
        var fila = IntArray(b.length + 1)
        for (i in 1..a.length) {
            fila[0] = i
            for (j in 1..b.length) {
                fila[j] = minOf(fila[j - 1] + 1, previa[j] + 1, previa[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            val t = previa; previa = fila; fila = t
        }
        return 1f - previa[b.length].toFloat() / largo
    }

    private fun base(l: String) = l.substringBefore('-').substringBefore('_').lowercase()
    private fun todos(l: String) = l.isEmpty() || l == "all" || l == "multi" || l == "other"

    /**
     * Las [cuantas] más parecidas a «[nombre]» ([lang] vacío si no se sabe), una por extensión y con las instaladas delante si
     * empatan. [vale] decide si se ofrece una (idioma, +18). [elegida]: la que el usuario ya dijo que era, va primero.
     */
    fun buscar(
        nombre: String, lang: String, instaladas: List<FuenteUI>, disponibles: List<ExtDisponible>,
        descartadas: Set<String> = emptySet(), elegida: Long? = null, cuantas: Int = 3,
        vale: (lang: String, nsfw: Boolean) -> Boolean = { _, _ -> true },
    ): List<Candidata> {
        val clave = Clave(nombre)
        val mejores = HashMap<String, Candidata>()
        // Las de una extensión se llaman casi siempre igual en todos sus idiomas: se compara una vez.
        var ultimo = ""; var nota = 0f
        fun mirar(id: Long, n: String, l: String, pkg: String, nsfw: Boolean, inst: FuenteUI?, disp: ExtDisponible?) {
            if (n != ultimo) { ultimo = n; nota = parecido(clave, Clave(n)) }
            var p = nota
            if (id == elegida) p = 2f else {
                if (p < MINIMO || pkg in descartadas) return
                if (!todos(lang) && !todos(l) && base(lang) != base(l)) p *= 0.75f
                if (p < MINIMO || !vale(l, nsfw)) return
            }
            val ya = mejores[pkg]
            if (ya == null || p > ya.parecido || (p == ya.parecido && l == lang && ya.lang != lang)) mejores[pkg] = Candidata(id, n, l, pkg, p, inst, disp)
        }
        val puestas = instaladas.mapTo(HashSet()) { it.pkg }
        instaladas.forEach { mirar(it.id, it.nombre, it.lang, it.pkg, it.nsfw, it, null) }
        disponibles.forEach { d -> if (d.pkg !in puestas) d.fuentes.forEach { mirar(it.id, it.nombre, it.lang, d.pkg, d.nsfw, null, d) } }
        return mejores.values.sortedWith(compareByDescending<Candidata> { it.parecido }.thenBy { it.instalada == null }.thenBy { it.nombre }).take(cuantas)
    }
}
