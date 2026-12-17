package com.example.lector

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Servicios de seguimiento además de AniList (como Komikku): MyAnimeList, Kitsu y MangaUpdates. Cada manga de la
 * biblioteca se puede vincular a una serie de cada servicio; al terminar un capítulo se sube el progreso a todos.
 */
object Seguidores {
    data class Resultado(val id: Long, val titulo: String, val portada: String?)
    data class Vinculo(val id: Long, val titulo: String, val capitulo: Int)

    /** Estado de la serie en la lista del servicio (como la hoja de seguimiento de Komikku). */
    enum class EstadoLista(val texto: String) {
        LEYENDO("Leyendo"), COMPLETADO("Completado"), PAUSADO("En pausa"), ABANDONADO("Abandonado"),
        PLANEADO("Planeado"), RELEYENDO("Releyendo"),
    }

    /**
     * Lo que el servicio guarda de la serie. [estado] null = aún no está en tu lista. [puntuacion] de 1 a 10 (null = sin
     * nota). Fechas en formato AAAA-MM-DD. [total] = capítulos que tiene la serie según el servicio, si lo sabe.
     */
    data class Entrada(
        val capitulo: Int = 0,
        val total: Int? = null,
        val estado: EstadoLista? = null,
        val puntuacion: Int? = null,
        val inicio: String? = null,
        val fin: String? = null,
        /** Nota tal como se leyó (para no reescribirla redondeada si no se tocó). */
        val puntuacionLeida: Int? = null,
    )

    abstract class Servicio(val clave: String, val nombre: String) {
        abstract fun conectado(ctx: Context): Boolean
        abstract suspend fun buscar(ctx: Context, q: String): List<Resultado>
        abstract suspend fun subir(ctx: Context, id: Long, capitulo: Int)
        fun salir(ctx: Context) = prefs(ctx).edit().remove("tk_$clave").remove("extra_$clave").apply()
        open suspend fun entrar(ctx: Context, usuario: String, clave2: String): Unit = error("Este servicio no usa contraseña")
        open fun autorizar(ctx: Context, idCliente: String) {}
        open suspend fun completar(ctx: Context, codigo: String) {}
        /** Lee la entrada de tu lista para esa serie (estado null si no la tienes). */
        abstract suspend fun leer(ctx: Context, id: Long): Entrada
        /** Guarda estado, nota, progreso y fechas en tu lista (la añade si no estaba). */
        abstract suspend fun guardar(ctx: Context, id: Long, e: Entrada)
        /** Estados que el servicio entiende y si guarda fechas de inicio y fin. */
        open val estados: List<EstadoLista> = EstadoLista.entries
        open val conFechas: Boolean = true
    }

    private val http by lazy { OkHttpClient() }
    private val JSON_TIPO = "application/json".toMediaType()
    private val API_TIPO = "application/vnd.api+json".toMediaType()

    fun prefs(ctx: Context) = ctx.getSharedPreferences("seguidores", Context.MODE_PRIVATE)
    private fun token(ctx: Context, s: String) = Secreto.leer(prefs(ctx), "tk_$s")
    private fun extra(ctx: Context, s: String) = Secreto.leer(prefs(ctx), "extra_$s")

    private fun ejecutar(r: Request): String = http.newCall(r).execute().use { res ->
        val cuerpo = res.body.string()
        if (!res.isSuccessful) error("${res.code}: ${cuerpo.take(160)}")
        cuerpo
    }

    // ───────── MangaUpdates (usuario y contraseña) ─────────
    val mangaUpdates = object : Servicio("mu", "MangaUpdates") {
        private val api = "https://api.mangaupdates.com/v1"
        override fun conectado(ctx: Context) = token(ctx, clave) != null
        override suspend fun entrar(ctx: Context, usuario: String, clave2: String): Unit = withContext(Dispatchers.IO) {
            val cuerpo = JSONObject().put("username", usuario).put("password", clave2).toString().toRequestBody(JSON_TIPO)
            val o = JSONObject(ejecutar(Request.Builder().url("$api/account/login").put(cuerpo).build()))
            val tk = o.getJSONObject("context").getString("session_token")
            Secreto.poner(prefs(ctx).edit(), "tk_$clave", tk).apply()
        }
        private fun auth(ctx: Context, b: Request.Builder) = b.header("Authorization", "Bearer ${token(ctx, clave)}")
        override suspend fun buscar(ctx: Context, q: String) = withContext(Dispatchers.IO) {
            val cuerpo = JSONObject().put("search", q).put("perpage", 15).toString().toRequestBody(JSON_TIPO)
            val a = JSONObject(ejecutar(auth(ctx, Request.Builder().url("$api/series/search").post(cuerpo)).build())).getJSONArray("results")
            (0 until a.length()).map { i ->
                val r = a.getJSONObject(i).getJSONObject("record")
                Resultado(r.getLong("series_id"), r.optString("title"), r.optJSONObject("image")?.optJSONObject("url")?.optString("original"))
            }
        }
        override suspend fun subir(ctx: Context, id: Long, capitulo: Int) = withContext(Dispatchers.IO) {
            val entrada = JSONArray().put(JSONObject().put("series", JSONObject().put("id", id)).put("list_id", 0)
                .put("status", JSONObject().put("chapter", capitulo)))
            val cuerpo = entrada.toString().toRequestBody(JSON_TIPO)
            // Si ya está en su lista se actualiza; si no, se añade a «Leyendo».
            runCatching { ejecutar(auth(ctx, Request.Builder().url("$api/lists/series/update").post(cuerpo)).build()) }
                .getOrElse { ejecutar(auth(ctx, Request.Builder().url("$api/lists/series").post(entrada.toString().toRequestBody(JSON_TIPO))).build()) }
            Unit
        }
        // Listas de MangaUpdates: 0 leyendo, 1 deseos, 2 completado, 3 sin terminar, 4 en pausa. No guarda fechas.
        private val listas = mapOf(0 to EstadoLista.LEYENDO, 1 to EstadoLista.PLANEADO, 2 to EstadoLista.COMPLETADO, 3 to EstadoLista.ABANDONADO, 4 to EstadoLista.PAUSADO)
        override val estados = listOf(EstadoLista.LEYENDO, EstadoLista.PLANEADO, EstadoLista.COMPLETADO, EstadoLista.ABANDONADO, EstadoLista.PAUSADO)
        override val conFechas = false
        override suspend fun leer(ctx: Context, id: Long) = withContext(Dispatchers.IO) {
            val total = runCatching { JSONObject(ejecutar(auth(ctx, Request.Builder().url("$api/series/$id")).build())).optString("latest_chapter").toIntOrNull() }.getOrNull()
            val nota = runCatching { JSONObject(ejecutar(auth(ctx, Request.Builder().url("$api/series/$id/rating")).build())).optDouble("rating").takeIf { !it.isNaN() }?.let { Math.round(it).toInt() } }.getOrNull()
            val o = runCatching { JSONObject(ejecutar(auth(ctx, Request.Builder().url("$api/lists/series/$id")).build())) }.getOrNull()
                ?: return@withContext Entrada(total = total, puntuacion = nota, puntuacionLeida = nota)
            Entrada(
                capitulo = o.optJSONObject("status")?.optInt("chapter") ?: 0, total = total,
                estado = listas[o.optInt("list_id", 0)] ?: EstadoLista.LEYENDO, puntuacion = nota, puntuacionLeida = nota,
            )
        }
        override suspend fun guardar(ctx: Context, id: Long, e: Entrada) = withContext(Dispatchers.IO) {
            val lista = listas.entries.firstOrNull { it.value == (if (e.estado == EstadoLista.RELEYENDO) EstadoLista.LEYENDO else e.estado) }?.key ?: 0
            val entrada = JSONArray().put(JSONObject().put("series", JSONObject().put("id", id)).put("list_id", lista)
                .put("status", JSONObject().put("chapter", e.capitulo)))
            runCatching { ejecutar(auth(ctx, Request.Builder().url("$api/lists/series/update").post(entrada.toString().toRequestBody(JSON_TIPO))).build()) }
                .getOrElse { ejecutar(auth(ctx, Request.Builder().url("$api/lists/series").post(entrada.toString().toRequestBody(JSON_TIPO))).build()) }
            if (e.puntuacion != e.puntuacionLeida) runCatching {
                val nota = Request.Builder().url("$api/series/$id/rating")
                if (e.puntuacion != null) ejecutar(auth(ctx, nota.put(JSONObject().put("rating", e.puntuacion).toString().toRequestBody(JSON_TIPO))).build())
                else ejecutar(auth(ctx, nota.delete()).build())
            }
            Unit
        }
    }

    // ───────── Kitsu (usuario y contraseña; credenciales públicas de su API) ─────────
    val kitsu = object : Servicio("kitsu", "Kitsu") {
        private val api = "https://kitsu.io/api/edge"
        private val idCliente = "dd031b32d2f56c990b1425efe6c42ad847e7fe3ab46bf1299f05ecd856bdb7dd"
        private val secreto = "54d7307928f63414defd96399fc31ba847961ceaecef3a5fd93144e960c0e151"
        override fun conectado(ctx: Context) = token(ctx, clave) != null
        override suspend fun entrar(ctx: Context, usuario: String, clave2: String): Unit = withContext(Dispatchers.IO) {
            val form = FormBody.Builder().add("grant_type", "password").add("username", usuario).add("password", clave2)
                .add("client_id", idCliente).add("client_secret", secreto).build()
            val tk = JSONObject(ejecutar(Request.Builder().url("https://kitsu.io/api/oauth/token").post(form).build())).getString("access_token")
            val yo = JSONObject(ejecutar(Request.Builder().url("$api/users?filter[self]=true").header("Authorization", "Bearer $tk").build()))
                .getJSONArray("data").getJSONObject(0).getString("id")
            Secreto.poner(Secreto.poner(prefs(ctx).edit(), "tk_$clave", tk), "extra_$clave", yo).apply()
        }
        private fun auth(ctx: Context, b: Request.Builder) = b.header("Authorization", "Bearer ${token(ctx, clave)}").header("Accept", "application/vnd.api+json")
        override suspend fun buscar(ctx: Context, q: String) = withContext(Dispatchers.IO) {
            val a = JSONObject(ejecutar(auth(ctx, Request.Builder().url("$api/manga?page[limit]=15&filter[text]=" + Uri.encode(q))).build())).getJSONArray("data")
            (0 until a.length()).map { i ->
                val d = a.getJSONObject(i); val at = d.getJSONObject("attributes")
                Resultado(d.getString("id").toLong(), at.optString("canonicalTitle"), at.optJSONObject("posterImage")?.optString("small"))
            }
        }
        override suspend fun subir(ctx: Context, id: Long, capitulo: Int) = withContext(Dispatchers.IO) {
            val yo = extra(ctx, clave) ?: error("Vuelve a conectar Kitsu")
            val existentes = JSONObject(ejecutar(auth(ctx, Request.Builder().url("$api/library-entries?filter[userId]=$yo&filter[mangaId]=$id")).build())).getJSONArray("data")
            if (existentes.length() > 0) {
                val eid = existentes.getJSONObject(0).getString("id")
                val cuerpo = JSONObject().put("data", JSONObject().put("type", "libraryEntries").put("id", eid)
                    .put("attributes", JSONObject().put("progress", capitulo))).toString().toRequestBody(API_TIPO)
                ejecutar(auth(ctx, Request.Builder().url("$api/library-entries/$eid").patch(cuerpo)).build())
            } else {
                val cuerpo = JSONObject().put("data", JSONObject().put("type", "libraryEntries")
                    .put("attributes", JSONObject().put("status", "current").put("progress", capitulo))
                    .put("relationships", JSONObject()
                        .put("user", JSONObject().put("data", JSONObject().put("type", "users").put("id", yo)))
                        .put("media", JSONObject().put("data", JSONObject().put("type", "manga").put("id", id.toString())))))
                    .toString().toRequestBody(API_TIPO)
                ejecutar(auth(ctx, Request.Builder().url("$api/library-entries").post(cuerpo)).build())
            }
            Unit
        }
        private val estadosKitsu = mapOf(
            "current" to EstadoLista.LEYENDO, "completed" to EstadoLista.COMPLETADO, "on_hold" to EstadoLista.PAUSADO,
            "dropped" to EstadoLista.ABANDONADO, "planned" to EstadoLista.PLANEADO,
        )
        private fun entradaDe(ctx: Context, id: Long): JSONObject? {
            val yo = extra(ctx, clave) ?: error("Vuelve a conectar Kitsu")
            val a = JSONObject(ejecutar(auth(ctx, Request.Builder().url("$api/library-entries?filter[userId]=$yo&filter[mangaId]=$id")).build())).getJSONArray("data")
            return if (a.length() > 0) a.getJSONObject(0) else null
        }
        override suspend fun leer(ctx: Context, id: Long) = withContext(Dispatchers.IO) {
            val total = runCatching {
                JSONObject(ejecutar(auth(ctx, Request.Builder().url("$api/manga/$id")).build())).getJSONObject("data")
                    .getJSONObject("attributes").optInt("chapterCount").takeIf { it > 0 }
            }.getOrNull()
            val d = entradaDe(ctx, id) ?: return@withContext Entrada(total = total)
            val at = d.getJSONObject("attributes")
            val st = estadosKitsu[at.optString("status")]
            Entrada(
                capitulo = at.optInt("progress"), total = total,
                estado = if (at.optBoolean("reconsuming") && st == EstadoLista.LEYENDO) EstadoLista.RELEYENDO else st,
                puntuacion = if (at.isNull("ratingTwenty")) null else ((at.optInt("ratingTwenty") + 1) / 2).coerceIn(1, 10),
                puntuacionLeida = if (at.isNull("ratingTwenty")) null else ((at.optInt("ratingTwenty") + 1) / 2).coerceIn(1, 10),
                inicio = at.optString("startedAt").takeIf { it.length >= 10 && it != "null" }?.take(10),
                fin = at.optString("finishedAt").takeIf { it.length >= 10 && it != "null" }?.take(10),
            )
        }
        override suspend fun guardar(ctx: Context, id: Long, e: Entrada) = withContext(Dispatchers.IO) {
            val yo = extra(ctx, clave) ?: error("Vuelve a conectar Kitsu")
            val est = if (e.estado == EstadoLista.RELEYENDO) EstadoLista.LEYENDO else (e.estado ?: EstadoLista.LEYENDO)
            val at = JSONObject().put("status", estadosKitsu.entries.first { it.value == est }.key).put("progress", e.capitulo)
                .put("reconsuming", e.estado == EstadoLista.RELEYENDO)
            if (e.puntuacion != e.puntuacionLeida) at.put("ratingTwenty", e.puntuacion?.let { it * 2 } ?: JSONObject.NULL)
            at
                .put("startedAt", e.inicio?.let { "${it}T00:00:00.000Z" } ?: JSONObject.NULL)
                .put("finishedAt", e.fin?.let { "${it}T00:00:00.000Z" } ?: JSONObject.NULL)
            val d = entradaDe(ctx, id)
            if (d != null) {
                val eid = d.getString("id")
                val cuerpo = JSONObject().put("data", JSONObject().put("type", "libraryEntries").put("id", eid).put("attributes", at))
                ejecutar(auth(ctx, Request.Builder().url("$api/library-entries/$eid").patch(cuerpo.toString().toRequestBody(API_TIPO))).build())
            } else {
                val cuerpo = JSONObject().put("data", JSONObject().put("type", "libraryEntries").put("attributes", at)
                    .put("relationships", JSONObject()
                        .put("user", JSONObject().put("data", JSONObject().put("type", "users").put("id", yo)))
                        .put("media", JSONObject().put("data", JSONObject().put("type", "manga").put("id", id.toString())))))
                ejecutar(auth(ctx, Request.Builder().url("$api/library-entries").post(cuerpo.toString().toRequestBody(API_TIPO))).build())
            }
            Unit
        }
    }

    // ───────── MyAnimeList (OAuth con el Client ID propio del usuario; vuelve a lector://mal) ─────────
    val mal = object : Servicio("mal", "MyAnimeList") {
        private val api = "https://api.myanimelist.net/v2"
        override fun conectado(ctx: Context) = token(ctx, clave) != null
        /** Abre el navegador para autorizar. El Client ID se crea gratis en myanimelist.net/apiconfig (redirección: lector://mal). */
        override fun autorizar(ctx: Context, idCliente: String) {
            val verificador = (1..64).map { "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~".random() }.joinToString("")
            prefs(ctx).edit().putString("mal_cliente", idCliente.trim()).putString("mal_verif", verificador).apply()
            val url = "https://myanimelist.net/v1/oauth2/authorize?response_type=code&client_id=${idCliente.trim()}" +
                "&code_challenge=$verificador&code_challenge_method=plain&redirect_uri=" + Uri.encode("lector://mal")
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        override suspend fun completar(ctx: Context, codigo: String): Unit = withContext(Dispatchers.IO) {
            val p = prefs(ctx)
            val form = FormBody.Builder().add("client_id", p.getString("mal_cliente", "")!!).add("code", codigo)
                .add("code_verifier", p.getString("mal_verif", "")!!).add("grant_type", "authorization_code")
                .add("redirect_uri", "lector://mal").build()
            val tk = JSONObject(ejecutar(Request.Builder().url("https://myanimelist.net/v1/oauth2/token").post(form).build())).getString("access_token")
            Secreto.poner(p.edit(), "tk_$clave", tk).apply()
        }
        private fun auth(ctx: Context, b: Request.Builder) = b.header("Authorization", "Bearer ${token(ctx, clave)}")
        override suspend fun buscar(ctx: Context, q: String) = withContext(Dispatchers.IO) {
            val a = JSONObject(ejecutar(auth(ctx, Request.Builder().url("$api/manga?limit=15&q=" + Uri.encode(q.take(60)))).build())).getJSONArray("data")
            (0 until a.length()).map { i ->
                val n = a.getJSONObject(i).getJSONObject("node")
                Resultado(n.getLong("id"), n.optString("title"), n.optJSONObject("main_picture")?.optString("medium"))
            }
        }
        override suspend fun subir(ctx: Context, id: Long, capitulo: Int) = withContext(Dispatchers.IO) {
            val form = FormBody.Builder().add("num_chapters_read", "$capitulo").add("status", "reading").build()
            ejecutar(auth(ctx, Request.Builder().url("$api/manga/$id/my_list_status").patch(form)).build())
            Unit
        }
        private val estadosMal = mapOf(
            "reading" to EstadoLista.LEYENDO, "completed" to EstadoLista.COMPLETADO, "on_hold" to EstadoLista.PAUSADO,
            "dropped" to EstadoLista.ABANDONADO, "plan_to_read" to EstadoLista.PLANEADO,
        )
        override suspend fun leer(ctx: Context, id: Long) = withContext(Dispatchers.IO) {
            val o = JSONObject(ejecutar(auth(ctx, Request.Builder().url("$api/manga/$id?fields=num_chapters,my_list_status")).build()))
            val total = o.optInt("num_chapters").takeIf { it > 0 }
            val m = o.optJSONObject("my_list_status") ?: return@withContext Entrada(total = total)
            val st = estadosMal[m.optString("status")]
            Entrada(
                capitulo = m.optInt("num_chapters_read"), total = total,
                estado = if (m.optBoolean("is_rereading") && st != null) EstadoLista.RELEYENDO else st,
                puntuacion = m.optInt("score").takeIf { it > 0 },
                inicio = m.optString("start_date").takeIf { it.length == 10 },
                fin = m.optString("finish_date").takeIf { it.length == 10 },
            )
        }
        override suspend fun guardar(ctx: Context, id: Long, e: Entrada) = withContext(Dispatchers.IO) {
            val est = if (e.estado == EstadoLista.RELEYENDO) EstadoLista.COMPLETADO else (e.estado ?: EstadoLista.LEYENDO)
            val form = FormBody.Builder().add("status", estadosMal.entries.first { it.value == est }.key)
                .add("is_rereading", (e.estado == EstadoLista.RELEYENDO).toString())
                .add("num_chapters_read", "${e.capitulo}").add("score", "${e.puntuacion ?: 0}")
            // MAL no deja borrar una fecha por la API: solo se envían las que hay.
            e.inicio?.let { form.add("start_date", it) }
            e.fin?.let { form.add("finish_date", it) }
            ejecutar(auth(ctx, Request.Builder().url("$api/manga/$id/my_list_status").patch(form.build())).build())
            Unit
        }
    }

    val todos: List<Servicio> get() = listOf(mal, kitsu, mangaUpdates)

    // ───────── Vínculos por manga ─────────
    fun vinculo(ctx: Context, s: Servicio, comicId: String): Vinculo? = prefs(ctx).getString("v_${s.clave}_$comicId", null)?.let {
        runCatching { JSONObject(it).let { o -> Vinculo(o.getLong("id"), o.getString("t"), o.optInt("c")) } }.getOrNull()
    }

    fun vincular(ctx: Context, s: Servicio, comicId: String, v: Vinculo?) {
        val e = prefs(ctx).edit()
        if (v == null) e.remove("v_${s.clave}_$comicId")
        else e.putString("v_${s.clave}_$comicId", JSONObject().put("id", v.id).put("t", v.titulo).put("c", v.capitulo).toString())
        e.apply()
    }

    /** Al terminar un capítulo: sube el progreso a cada servicio vinculado (sin bajarlo nunca). */
    suspend fun avanzar(ctx: Context, comicId: String, capitulo: Int) {
        for (s in todos) {
            val v = vinculo(ctx, s, comicId) ?: continue
            if (!s.conectado(ctx) || capitulo <= v.capitulo) continue
            runCatching { s.subir(ctx, v.id, capitulo) }.onSuccess { vincular(ctx, s, comicId, v.copy(capitulo = capitulo)) }
        }
    }
}
