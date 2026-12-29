package com.example.lector.ext

import eu.kanade.tachiyomi.source.model.FilterList

/**
 * COSTURA con el motor de fuentes (paso siguiente).
 *
 * Hoy NO hay motor: la app instala, confía y lista extensiones, pero todavía no ejecuta su código.
 * Quien conecte el motor (cargar el APK de la extensión con el source-api de Komikku/Mihon)
 * solo tiene que crear una clase que implemente esta interfaz y asignarla a [Motor.actual].
 * Con eso se activan solas las pestañas Novedades y la pantalla de cada fuente.
 */
// memo: datos internos de la extensión (JSON, tachiyomix 1.6); hay que devolvérselos tal cual. Ver CacheFichas.
data class MangaFuente(val url: String, val titulo: String, val portadaUrl: String?, val memo: String? = null)

data class PaginaMangas(val mangas: List<MangaFuente>, val haySiguiente: Boolean)

/** Ficha de un manga: datos + capítulos (en el orden de la fuente, normalmente el más nuevo primero). */
data class DetalleManga(
    val titulo: String,
    val autor: String?,
    val artista: String?,
    val descripcion: String?,
    val generos: List<String>,
    val estado: Int,
    val portadaUrl: String?,
    // UpdateStrategy.ONLY_FETCH_ONCE de la fuente (one-shots, galerías): no hace falta volver a revisarlo.
    val soloUnaVez: Boolean = false,
)

data class CapituloFuente(
    val url: String,
    val nombre: String,
    val fecha: Long,
    val scanlator: String?,
    val numero: Float,
    val memo: String? = null,
    /** Lo esconde la extensión (premium, bloqueado…) y se recuperó aparte: nunca viene en la lista de la fuente. */
    val oculto: Boolean = false,
)

/**
 * [memo]: el del manga tras cargarlo; [guardada]: cuándo se guardó en el móvil (0 = recién traída de la fuente);
 * [datosEn]: cuándo se pidieron a la web los datos del manga (0 = no se sabe), que no van en cada revisión.
 */
data class FichaManga(
    val detalle: DetalleManga, val capitulos: List<CapituloFuente>, val memo: String? = null, val guardada: Long = 0, val datosEn: Long = 0,
)

interface MotorFuentes {
    suspend fun populares(fuente: FuenteUI, pagina: Int): PaginaMangas
    suspend fun recientes(fuente: FuenteUI, pagina: Int): PaginaMangas
    suspend fun buscar(fuente: FuenteUI, consulta: String, pagina: Int): PaginaMangas

    /**
     * Filtros de búsqueda de la fuente (género, estado, orden…), o null si no tiene. Cada llamada devuelve una lista
     * NUEVA con los valores por defecto; quien la pide la edita y se la pasa a [buscar].
     */
    suspend fun filtros(fuente: FuenteUI): FilterList? = null

    /** Búsqueda con filtros (los mismos objetos que devolvió [filtros], ya editados). */
    suspend fun buscar(fuente: FuenteUI, consulta: String, pagina: Int, filtros: FilterList?): PaginaMangas =
        buscar(fuente, consulta, pagina)

    /**
     * Datos del manga + lista de capítulos. [buscarOcultos]: si faltan números, los busca además en la web con un navegador
     * invisible, en segundo plano (es caro: solo para el manga que se está mirando); al terminar avisa por
     * [Motor.fichasCompletadas]. [soloCapitulos]: puede servirse de los datos guardados hace poco y pedir solo la lista.
     */
    suspend fun ficha(fuente: FuenteUI, manga: MangaFuente, buscarOcultos: Boolean = false, soloCapitulos: Boolean = false): FichaManga

    /**
     * Cuántas páginas tiene un capítulo (también las deja listas para pedirlas con [imagenPagina]).
     * [urlManga]: el manga al que pertenece; hay webs cuyos capítulos tienen la misma dirección en mangas distintos
     * (el manga va en el memo), y sin él la lista de páginas guardada de un manga se colaba en otro.
     */
    suspend fun cantidadPaginas(fuente: FuenteUI, capitulo: CapituloFuente, urlManga: String = ""): Int

    /** Bytes de la imagen de una página, pedidos con el cliente de la propia fuente. */
    suspend fun imagenPagina(fuente: FuenteUI, capitulo: CapituloFuente, indice: Int, urlManga: String = ""): ByteArray

    /** Olvida la lista de páginas guardada del capítulo: sus enlaces vencen, y al recargar hay que pedirlos otra vez. */
    fun olvidarPaginas(fuente: FuenteUI, capitulo: CapituloFuente, urlManga: String = "") {}

    /** Descarga todas las páginas del capítulo y las empaqueta como .cbz en [destino]. */
    suspend fun descargarCbz(
        fuente: FuenteUI, capitulo: CapituloFuente, destino: java.io.File, urlManga: String = "",
        progreso: (hechas: Int, total: Int) -> Unit,
    )

    /** Dirección web de un manga en el sitio de la fuente (null si no se sabe). Puede cargar la extensión: por eso suspende. */
    suspend fun urlManga(fuente: FuenteUI, manga: MangaFuente): String? = null
    /** Dirección web real del capítulo (HttpSource.getChapterUrl): cada web arma la suya. */
    suspend fun urlCapitulo(fuente: FuenteUI, capitulo: CapituloFuente): String? = null

    /**
     * Descarga una imagen (una portada) con el cliente y las cabeceras de la PROPIA fuente, como Mihon/Komikku: así
     * lleva sus cookies (Cloudflare), su User-Agent, su Referer y sus interceptores. Carga la extensión si hace falta.
     * null si no se puede.
     */
    suspend fun bytesImagen(fuenteId: Long, url: String): ByteArray? = null
    /** Mangas parecidos según la propia fuente (si lo ofrece); vacío si no. */
    suspend fun relacionados(fuente: FuenteUI, manga: MangaFuente): List<MangaFuente> = emptyList()

    /** Cliente HTTP general de la app (cookies compartidas con el WebView, Cloudflare, DNS sobre HTTPS). */
    fun clienteGeneral(): okhttp3.OkHttpClient? = null

    /** Cabeceras HTTP (Referer, User-Agent...) para cargar las portadas de esta fuente. */
    fun cabeceras(fuente: FuenteUI): Map<String, String> = emptyMap()

    /** Como [cabeceras], pero si hace falta carga la extensión (en segundo plano). Úsalo con produceState. */
    suspend fun cabecerasCargando(fuente: FuenteUI): Map<String, String> = cabeceras(fuente)
}

object Motor {
    @Volatile
    var actual: MotorFuentes? = null

    /** (fuente, url del manga) cuya ficha guardada ganó capítulos después de devolverla: la pantalla abierta la relee. */
    val fichasCompletadas = kotlinx.coroutines.flow.MutableSharedFlow<Pair<Long, String>>(extraBufferCapacity = 16)
}
