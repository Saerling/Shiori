package com.example.lector

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

// Una serie encontrada en AniList.
data class ResultadoAnilist(
    val id: Int,
    val titulo: String,
    val formato: String?,
    val portada: String? = null,
    // Todos sus títulos (inglés, romaji, original y sinónimos), para encontrarlo en una fuente.
    val titulos: List<String> = emptyList(),
)

// Cliente mínimo de la API de AniList (GraphQL). Todas las funciones bloquean:
// llámalas desde un hilo de fondo (Dispatchers.IO) y captura las excepciones.
object Anilist {
    private const val API = "https://graphql.anilist.co"

    // Dirección a la que se envía al usuario para que autorice la app.
    // AniList devolverá el token a lector://anilist#access_token=...
    fun urlDeLogin(clientId: String) =
        "https://anilist.co/api/v2/oauth/authorize?client_id=$clientId&response_type=token"

    // Solo se acepta un token si el usuario pidió entrar hace poco (evita que otra app inyecte una sesión ajena).
    private fun p(ctx: android.content.Context) = ctx.getSharedPreferences("seguidores", android.content.Context.MODE_PRIVATE)
    fun marcarLogin(ctx: android.content.Context) = p(ctx).edit().putLong("anilist_pedido", System.currentTimeMillis()).apply()
    fun loginEsperado(ctx: android.content.Context): Boolean =
        (System.currentTimeMillis() - p(ctx).getLong("anilist_pedido", 0L) < 15 * 60_000L).also { p(ctx).edit().remove("anilist_pedido").apply() }

    private fun consulta(token: String?, query: String, variables: JSONObject): JSONObject {
        val conexion = URL(API).openConnection() as HttpURLConnection
        try {
            conexion.requestMethod = "POST"
            conexion.connectTimeout = 15000
            conexion.readTimeout = 15000
            conexion.doOutput = true
            conexion.setRequestProperty("Content-Type", "application/json")
            conexion.setRequestProperty("Accept", "application/json")
            if (token != null) conexion.setRequestProperty("Authorization", "Bearer $token")

            val cuerpo = JSONObject().put("query", query).put("variables", variables).toString()
            conexion.outputStream.use { it.write(cuerpo.toByteArray(Charsets.UTF_8)) }

            val codigo = conexion.responseCode
            val flujo = if (codigo in 200..299) conexion.inputStream else conexion.errorStream
            val texto = flujo?.bufferedReader()?.use { it.readText() } ?: ""
            if (codigo !in 200..299) throw IOException("HTTP $codigo")

            val json = JSONObject(texto)
            if (json.has("errors")) {
                val mensaje = json.getJSONArray("errors").getJSONObject(0).optString("message", "Error")
                throw IOException(mensaje)
            }
            return json.getJSONObject("data")
        } finally {
            conexion.disconnect()
        }
    }

    // Nombre del usuario al que pertenece el token.
    fun usuario(token: String): String =
        consulta(token, "query { Viewer { name } }", JSONObject())
            .getJSONObject("Viewer")
            .getString("name")

    fun buscar(texto: String): List<ResultadoAnilist> {
        val datos = consulta(
            null,
            "query(\$s: String) { Page(perPage: 10) { media(search: \$s, type: MANGA) " +
                "{ id title { romaji english } format } } }",
            JSONObject().put("s", texto),
        )
        val medios = datos.getJSONObject("Page").getJSONArray("media")
        return List(medios.length()) { i ->
            val m = medios.getJSONObject(i)
            val t = m.getJSONObject("title")
            val ingles = if (t.isNull("english")) null else t.getString("english")
            val romaji = if (t.isNull("romaji")) null else t.getString("romaji")
            ResultadoAnilist(
                id = m.getInt("id"),
                titulo = ingles ?: romaji ?: "Sin título",
                formato = if (m.isNull("format")) null else m.getString("format"),
            )
        }
    }

    /**
     * Recomendaciones de AniList para un título (las que usa la ficha, como las «Sugerencias» de Komikku).
     * No necesita sesión. Lista vacía si AniList no conoce el título.
     */
    fun recomendaciones(titulo: String): List<ResultadoAnilist> {
        val datos = consulta(
            null,
            "query(\$s: String) { Media(search: \$s, type: MANGA) { recommendations(perPage: 15, sort: RATING_DESC) " +
                "{ nodes { mediaRecommendation { id title { romaji english native } synonyms format coverImage { medium } } } } } }",
            JSONObject().put("s", titulo),
        )
        val nodos = datos.optJSONObject("Media")?.optJSONObject("recommendations")?.optJSONArray("nodes") ?: return emptyList()
        return (0 until nodos.length()).mapNotNull { i ->
            val m = nodos.getJSONObject(i).optJSONObject("mediaRecommendation") ?: return@mapNotNull null
            val t = m.getJSONObject("title")
            val ingles = if (t.isNull("english")) null else t.getString("english")
            val romaji = if (t.isNull("romaji")) null else t.getString("romaji")
            val nativo = if (t.isNull("native")) null else t.getString("native")
            val sinonimos = m.optJSONArray("synonyms")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).ifBlank { null } } }.orEmpty()
            ResultadoAnilist(
                id = m.getInt("id"),
                titulo = ingles ?: romaji ?: return@mapNotNull null,
                titulos = (listOfNotNull(ingles, romaji) + sinonimos + listOfNotNull(nativo)).distinct(),
                formato = if (m.isNull("format")) null else m.getString("format"),
                portada = m.optJSONObject("coverImage")?.optString("medium")?.ifBlank { null },
            )
        }
    }

    // Sube el progreso a AniList sin bajarlo nunca.
    // volumenes = true: cuenta volúmenes leídos; false: capítulos leídos.
    fun actualizarProgreso(token: String, mediaId: Int, volumenes: Boolean, numero: Int) {
        val datos = consulta(
            token,
            "query(\$id: Int) { Media(id: \$id) { mediaListEntry { progress progressVolumes status } } }",
            JSONObject().put("id", mediaId),
        )
        val entrada = datos.getJSONObject("Media").optJSONObject("mediaListEntry")
        val actual = entrada?.optInt(if (volumenes) "progressVolumes" else "progress", 0) ?: 0
        if (numero <= actual) return

        // Si no estaba en tu lista o era "Planeado", pasa a "Leyendo". El resto se respeta.
        val estadoActual =
            if (entrada == null || entrada.isNull("status")) null else entrada.getString("status")
        val estadoNuevo =
            if (estadoActual == null || estadoActual == "PLANNING") "CURRENT" else estadoActual

        val campo = if (volumenes) "progressVolumes" else "progress"
        consulta(
            token,
            "mutation(\$id: Int, \$n: Int, \$st: MediaListStatus) " +
                "{ SaveMediaListEntry(mediaId: \$id, $campo: \$n, status: \$st) { id } }",
            JSONObject().put("id", mediaId).put("n", numero).put("st", estadoNuevo),
        )
    }

    // ── Hoja de seguimiento completa (estado, nota, fechas y progreso), como Komikku ──
    private val estados = mapOf(
        "CURRENT" to Seguidores.EstadoLista.LEYENDO, "COMPLETED" to Seguidores.EstadoLista.COMPLETADO,
        "PAUSED" to Seguidores.EstadoLista.PAUSADO, "DROPPED" to Seguidores.EstadoLista.ABANDONADO,
        "PLANNING" to Seguidores.EstadoLista.PLANEADO, "REPEATING" to Seguidores.EstadoLista.RELEYENDO,
    )
    private fun fecha(o: JSONObject?): String? {
        if (o == null || o.isNull("year")) return null
        val m = if (o.isNull("month")) 1 else o.optInt("month", 1)
        val d = if (o.isNull("day")) 1 else o.optInt("day", 1)
        return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", o.optInt("year"), m, d)
    }
    private fun fechaJson(f: String?): Any = f?.split("-")?.takeIf { it.size == 3 }?.let {
        JSONObject().put("year", it[0].toInt()).put("month", it[1].toInt()).put("day", it[2].toInt())
    } ?: JSONObject().put("year", JSONObject.NULL).put("month", JSONObject.NULL).put("day", JSONObject.NULL)

    fun leerEntrada(token: String, mediaId: Int, volumenes: Boolean): Seguidores.Entrada {
        val m = consulta(
            token,
            "query(\$id: Int) { Media(id: \$id) { chapters volumes mediaListEntry { status scoreRaw: score(format: POINT_100) " +
                "progress progressVolumes startedAt { year month day } completedAt { year month day } } } }",
            JSONObject().put("id", mediaId),
        ).getJSONObject("Media")
        val total = m.optInt(if (volumenes) "volumes" else "chapters").takeIf { it > 0 }
        val e = m.optJSONObject("mediaListEntry") ?: return Seguidores.Entrada(total = total)
        return Seguidores.Entrada(
            capitulo = e.optInt(if (volumenes) "progressVolumes" else "progress"), total = total,
            estado = estados[e.optString("status")],
            puntuacion = e.optInt("scoreRaw").takeIf { it > 0 }?.let { ((it + 5) / 10).coerceIn(1, 10) },
            puntuacionLeida = e.optInt("scoreRaw").takeIf { it > 0 }?.let { ((it + 5) / 10).coerceIn(1, 10) },
            inicio = fecha(e.optJSONObject("startedAt")), fin = fecha(e.optJSONObject("completedAt")),
        )
    }

    fun guardarEntrada(token: String, mediaId: Int, volumenes: Boolean, e: Seguidores.Entrada) {
        val st = estados.entries.firstOrNull { it.value == e.estado }?.key ?: "CURRENT"
        val campo = if (volumenes) "progressVolumes" else "progress"
        val conNota = e.puntuacion != e.puntuacionLeida
        consulta(
            token,
            "mutation(\$id: Int, \$n: Int, \$st: MediaListStatus, \$sc: Int, \$ini: FuzzyDateInput, \$fin: FuzzyDateInput) " +
                "{ SaveMediaListEntry(mediaId: \$id, $campo: \$n, status: \$st" + (if (conNota) ", scoreRaw: \$sc" else "") +
                ", startedAt: \$ini, completedAt: \$fin) { id } }",
            JSONObject().put("id", mediaId).put("n", e.capitulo).put("st", st).put("sc", (e.puntuacion ?: 0) * 10)
                .put("ini", fechaJson(e.inicio)).put("fin", fechaJson(e.fin)),
        )
    }
}
