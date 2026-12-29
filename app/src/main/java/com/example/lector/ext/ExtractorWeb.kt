package com.example.lector.ext

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import eu.kanade.tachiyomi.util.system.WebViewUtil
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import kotlin.coroutines.resume

/**
 * Plan B cuando una extensión devuelve 0 páginas: muchos scans ya no ponen las imágenes en la página del capítulo,
 * sino un «Redirigiendo al lector en 4…» (JS) que lleva a otro dominio donde están de verdad. Las extensiones leen
 * solo el HTML de la primera página y no encuentran nada.
 *
 * Aquí se abre el capítulo en un WebView invisible (mismas cookies que la app, así que Cloudflare ya pasado sirve),
 * se deja que el JS redirija y cargue, se baja la página poco a poco para despertar las imágenes perezosas y se
 * recogen las del lector: el grupo más grande de imágenes grandes que comparten carpeta (así quedan fuera logos,
 * avatares y anuncios). Devuelve las URLs y la dirección final (para usarla como Referer).
 */
/** La web tiene el capítulo bloqueado (premium o «desbloquear con anuncio»): lo desbloquea el usuario en el WebView. */
class CapituloBloqueado : Exception("Este capítulo está bloqueado en la web. Desbloquéalo ahí (anuncio o premium) y vuelve: se abre solo.")

internal object ExtractorWeb {

    data class Resultado(val imagenes: List<String>, val urlFinal: String, val bloqueado: Boolean = false, val completa: Boolean = false)

    /** La página entera (no una imagen suelta) no se pudo cargar. Los demás códigos salen también al redirigir o cancelar. */
    private fun sinWeb(req: WebResourceRequest, error: WebResourceError) = req.isForMainFrame && error.errorCode in setOf(
        WebViewClient.ERROR_HOST_LOOKUP, WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_TIMEOUT, WebViewClient.ERROR_FAILED_SSL_HANDSHAKE,
    )

    private val main = Handler(Looper.getMainLooper())

    // Recoge candidatas: <img> (src, data-src y variantes, srcset) con su tamaño real si ya cargó.
    private const val JS = """
(function(){
  var out=[];
  document.querySelectorAll('img').forEach(function(i){
    var u=i.getAttribute('data-src')||i.getAttribute('data-lazy-src')||i.getAttribute('data-original')||i.getAttribute('data-url')||i.currentSrc||i.src||'';
    if(!u){var s=i.getAttribute('srcset')||i.getAttribute('data-srcset')||'';if(s)u=s.split(',').pop().trim().split(' ')[0];}
    if(!u||u.indexOf('data:')===0)return;
    try{u=new URL(u,location.href).href;}catch(e){return;}
    out.push([u,i.naturalWidth||0,i.naturalHeight||0,(i.getAttribute('data-src')||i.getAttribute('data-lazy-src'))?1:0]);
  });
  window.scrollBy(0,Math.max(window.innerHeight*3,2000));
  var t=(document.body&&document.body.innerText||'').slice(0,20000);
  var b=/cap[ií]tulo\s+(premium|bloqueado|exclusivo)|desbloque(a|ar)\s+(con|viendo|este)|se\s+desbloquea|unlock\s+(this\s+)?chapter|chapter\s+is\s+locked|locked\s+chapter/i.test(t);
  return JSON.stringify({u:location.href,i:out,b:b,c:document.readyState==='complete'});
})()
"""

    private val turnoDescargas = kotlinx.coroutines.sync.Mutex()

    /** [descarga]: las de la cola de descargas van de una en una (podían ser cuatro navegadores a la vez); leer no espera por ellas. */
    suspend fun extraer(ctx: Context, url: String, cabeceras: Map<String, String>, descarga: Boolean = false): Resultado? =
        if (descarga) turnoDescargas.withLock { extraerYa(ctx, url, cabeceras) } else extraerYa(ctx, url, cabeceras)

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun extraerYa(ctx: Context, url: String, cabeceras: Map<String, String>, limiteMs: Long = 45_000): Resultado? {
        if (!WebViewUtil.supportsWebView(ctx)) return null
        return withTimeoutOrNull(limiteMs) {
            suspendCancellableCoroutine { cont ->
                var web: WebView? = null
                var terminado = false
                var anterior = -1
                var estables = 0
                var bloqueos = 0 // dos sondeos seguidos sin imágenes y con aviso de bloqueo
                var ultimo: Resultado? = null
                var vacios = 0 // sondeos seguidos con la página ya cargada del todo y ninguna imagen

                fun cerrar(r: Resultado?) {
                    if (terminado) return
                    terminado = true
                    web?.run { stopLoading(); destroy() }
                    web = null
                    if (cont.isActive) cont.resume(r)
                }

                val sondeo = object : Runnable {
                    override fun run() {
                        val w = web ?: return
                        w.evaluateJavascript(JS) { crudo ->
                            if (terminado) return@evaluateJavascript
                            val r = runCatching { interpretar(crudo) }.getOrNull()
                            if (r != null) {
                                val n = r.imagenes.size
                                if (n >= 2 && n == anterior) estables++ else estables = 0
                                anterior = n
                                ultimo = r
                                // La web dice (dos veces seguidas) que el capítulo está bloqueado: no hace falta esperar más.
                                if (r.bloqueado && n == 0) { if (++bloqueos >= 2) { cerrar(r); return@evaluateJavascript } } else bloqueos = 0
                                // Dos sondeos seguidos con las mismas imágenes: el lector ya terminó de cargar.
                                if (estables >= 2) { cerrar(r); return@evaluateJavascript }
                                // Quince segundos sin nada que enseñar: ahí no hay capítulo.
                                if (n == 0 && r.completa) { if (++vacios >= 9) { cerrar(null); return@evaluateJavascript } } else vacios = 0
                            }
                            main.postDelayed(this, 1500)
                        }
                    }
                }

                main.post {
                    try {
                        val w = WebView(ctx).apply {
                            setDefaultSettings()
                            settings.setSupportMultipleWindows(false) // sin ventanas emergentes de anuncios
                            settings.blockNetworkImage = false
                            cabeceras.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
                                ?.takeIf { it.isNotBlank() }?.let { settings.userAgentString = it }
                            // Sin tamaño, el WebView no carga las imágenes perezosas.
                            val ex = android.view.View.MeasureSpec.EXACTLY
                            measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, ex), android.view.View.MeasureSpec.makeMeasureSpec(2400, ex))
                            layout(0, 0, 1080, 2400)
                            webViewClient = object : WebViewClient() {
                                // Las redirecciones del propio sitio se siguen; esquemas raros (intent:, market:) no.
                                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest) =
                                    !req.url.scheme.orEmpty().startsWith("http")
                                override fun onPageStarted(view: WebView, u: String?, favicon: android.graphics.Bitmap?) { vacios = 0 }
                                // Sin internet o con la web caída no hay nada que esperar (sí vale lo que ya se hubiera visto).
                                override fun onReceivedError(view: WebView, req: WebResourceRequest, error: WebResourceError) {
                                    if (sinWeb(req, error)) cerrar(ultimo?.takeIf { it.imagenes.size >= 2 || it.bloqueado })
                                }
                            }
                        }
                        web = w
                        val seguras = cabeceras.filterKeys { k ->
                            k.lowercase() !in setOf("user-agent", "content-length", "host", "cookie", "connection")
                        }
                        w.loadUrl(url, seguras)
                        main.postDelayed(sondeo, 3000)
                    } catch (e: Exception) {
                        cerrar(null)
                    }
                }
                cont.invokeOnCancellation { main.post { if (!terminado) { terminado = true; web?.run { stopLoading(); destroy() }; web = null } } }
                // Al agotar el tiempo se devuelve lo último encontrado (mejor algo que nada).
                main.postDelayed({ cerrar(ultimo?.takeIf { it.imagenes.size >= 2 || it.bloqueado }) }, limiteMs - 1000)
            }
        }
    }

    private fun interpretar(crudo: String?): Resultado? {
        if (crudo.isNullOrBlank() || crudo == "null") return null
        // evaluateJavascript devuelve el JSON como cadena JSON (con comillas escapadas).
        val texto = org.json.JSONTokener(crudo).nextValue() as? String ?: return null
        val obj = org.json.JSONObject(texto)
        val urlFinal = obj.optString("u")
        val bloqueado = obj.optBoolean("b")
        val completa = obj.optBoolean("c")
        val arr: JSONArray = obj.optJSONArray("i") ?: return null
        val candidatas = LinkedHashMap<String, Boolean>()
        for (k in 0 until arr.length()) {
            val e = arr.getJSONArray(k)
            val u = e.getString(0)
            val ancho = e.getInt(1); val alto = e.getInt(2); val perezosa = e.getInt(3) == 1
            val grande = ancho >= 300 && alto >= 300
            val pinta = Regex("""\.(jpe?g|png|webp|avif|gif)(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(u)
            if (grande || (perezosa && pinta) || (ancho == 0 && pinta)) candidatas.putIfAbsent(u, true)
        }
        // El lector es el grupo más grande que comparte carpeta; los iconos sueltos quedan fuera.
        val grupos = candidatas.keys.groupBy { it.substringBefore('?').substringBeforeLast('/') }
        val mejor = grupos.values.maxByOrNull { it.size } ?: return Resultado(emptyList(), urlFinal, bloqueado, completa)
        return Resultado(if (mejor.size >= 2) mejor else emptyList(), urlFinal, bloqueado, completa)
    }

    // ---- Portadas ----

    // Un solo WebView a la vez, y si una web falla no se reintenta con ella durante 10 min (no gastar batería).
    private val turno = kotlinx.coroutines.sync.Mutex()
    private val fallidas = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Último recurso para una imagen suelta (portadas): se abre la propia imagen en un WebView invisible con el
     * Referer de la web, así se pasan Cloudflare y las protecciones con cookies/JS; ya cargada, se copia a un canvas
     * (la imagen es el documento, así que no queda «contaminado») y se devuelven sus bytes en PNG.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun imagen(ctx: Context, url: String, referer: String): ByteArray? {
        val host = runCatching { android.net.Uri.parse(url).host }.getOrNull() ?: return null
        if ((fallidas[host] ?: 0L) > System.currentTimeMillis()) return null
        if (!WebViewUtil.supportsWebView(ctx)) return null
        // Espera su turno, pero no sin fin: mientras, ocupa uno de los seis sitios de las portadas que sí cargan.
        var mio = false
        withTimeoutOrNull(20_000) { turno.lock(); mio = true }
        if (!mio) return null
        try {
            // Otra portada de la misma web pudo fallar mientras esta esperaba turno.
            if ((fallidas[host] ?: 0L) > System.currentTimeMillis()) return null
            return withTimeoutOrNull(20_000) { cargarImagen(ctx, url, referer) }
                .also { if (it == null) fallidas[host] = System.currentTimeMillis() + 10 * 60_000 }
        } finally { turno.unlock() }
    }

    private const val JS_IMAGEN = """
(function(){
  var i=document.images&&document.images[0];
  if(!i||!i.complete||!i.naturalWidth)return '';
  try{var c=document.createElement('canvas');c.width=i.naturalWidth;c.height=i.naturalHeight;
  c.getContext('2d').drawImage(i,0,0);return c.toDataURL('image/png');}catch(e){return '';}
})()
"""

    private suspend fun cargarImagen(ctx: Context, url: String, referer: String): ByteArray? =
        suspendCancellableCoroutine { cont ->
            var web: WebView? = null
            var listo = false
            fun cerrar(b: ByteArray?) {
                if (listo) return
                listo = true
                web?.run { stopLoading(); destroy() }; web = null
                if (cont.isActive) cont.resume(b)
            }
            val intento = object : Runnable {
                var veces = 0
                override fun run() {
                    val w = web ?: return
                    w.evaluateJavascript(JS_IMAGEN) { crudo ->
                        if (listo) return@evaluateJavascript
                        val datos = runCatching { org.json.JSONTokener(crudo).nextValue() as? String }.getOrNull().orEmpty()
                        if (datos.startsWith("data:image")) {
                            cerrar(runCatching { android.util.Base64.decode(datos.substringAfter(','), android.util.Base64.DEFAULT) }.getOrNull())
                        } else if (++veces < 12) main.postDelayed(this, 1500) else cerrar(null)
                    }
                }
            }
            main.post {
                try {
                    web = WebView(ctx).apply {
                        setDefaultSettings()
                        settings.setSupportMultipleWindows(false)
                        webViewClient = object : WebViewClient() {
                            override fun onReceivedError(view: WebView, req: WebResourceRequest, error: WebResourceError) {
                                if (sinWeb(req, error)) cerrar(null)
                            }
                        }
                        loadUrl(url, mapOf("Referer" to referer.trimEnd('/') + "/"))
                    }
                    main.postDelayed(intento, 1500)
                } catch (e: Exception) { cerrar(null) }
            }
            cont.invokeOnCancellation { main.post { if (!listo) { listo = true; web?.run { stopLoading(); destroy() }; web = null } } }
        }

    // ---- Capítulos que la extensión esconde ----

    // Turno propio: esta búsqueda dura minutos y dejaba esperando a las portadas.
    private val turnoCapitulos = kotlinx.coroutines.sync.Mutex()

    private const val JS_ENLACES = """
(function(){
  var out=[],vistos={};
  document.querySelectorAll('a[href]').forEach(function(a){
    var h=a.href;if(!h||h.indexOf('http')!==0||vistos[h])return;
    var t=(a.innerText||a.textContent||'').replace(/\s+/g,' ').trim().slice(0,120);
    if(!/(cap[ií]tulo|chapter|cap\.?|ch\.?|episodio)\s*\d/i.test(t))return;
    vistos[h]=1;out.push([h,t]);
  });
  window.scrollBy(0,Math.max(window.innerHeight*3,2000));
  return JSON.stringify(out);
})()
"""

    /** Enlaces [dirección, texto] a capítulos en la página del manga, ya renderizada (listas con JS o perezosas). */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun enlacesCapitulos(ctx: Context, url: String, cabeceras: Map<String, String>): List<Pair<String, String>>? {
        if (!WebViewUtil.supportsWebView(ctx)) return null
        return turnoCapitulos.withLock {
            withTimeoutOrNull(30_000) {
                suspendCancellableCoroutine { cont ->
                    var web: WebView? = null
                    var listo = false
                    var anterior = -1; var estables = 0; var veces = 0
                    var ultimo: List<Pair<String, String>> = emptyList()
                    fun cerrar(r: List<Pair<String, String>>?) {
                        if (listo) return
                        listo = true
                        web?.run { stopLoading(); destroy() }; web = null
                        if (cont.isActive) cont.resume(r)
                    }
                    val sondeo = object : Runnable {
                        override fun run() {
                            val w = web ?: return
                            w.evaluateJavascript(JS_ENLACES) { crudo ->
                                if (listo) return@evaluateJavascript
                                val lista = runCatching {
                                    val arr = JSONArray(org.json.JSONTokener(crudo).nextValue() as String)
                                    (0 until arr.length()).map { arr.getJSONArray(it).let { e -> e.getString(0) to e.getString(1) } }
                                }.getOrNull()
                                if (lista != null) {
                                    ultimo = lista
                                    if (lista.isNotEmpty() && lista.size == anterior) estables++ else estables = 0
                                    anterior = lista.size
                                }
                                if (estables >= 2 || ++veces >= 16) cerrar(ultimo) else main.postDelayed(this, 1500)
                            }
                        }
                    }
                    main.post {
                        try {
                            web = WebView(ctx).apply {
                                setDefaultSettings()
                                settings.setSupportMultipleWindows(false)
                                settings.blockNetworkImage = true // aquí solo hacen falta los enlaces
                                cabeceras.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
                                    ?.takeIf { it.isNotBlank() }?.let { settings.userAgentString = it }
                                val ex = android.view.View.MeasureSpec.EXACTLY
                                measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, ex), android.view.View.MeasureSpec.makeMeasureSpec(2400, ex))
                                layout(0, 0, 1080, 2400)
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest) =
                                        !req.url.scheme.orEmpty().startsWith("http")
                                    override fun onReceivedError(view: WebView, req: WebResourceRequest, error: WebResourceError) {
                                        if (sinWeb(req, error)) cerrar(null)
                                    }
                                }
                                loadUrl(url, cabeceras.filterKeys { k -> k.lowercase() !in setOf("user-agent", "content-length", "host", "cookie", "connection") })
                            }
                            main.postDelayed(sondeo, 2500)
                        } catch (e: Exception) { cerrar(null) }
                    }
                    cont.invokeOnCancellation { main.post { if (!listo) { listo = true; web?.run { stopLoading(); destroy() }; web = null } } }
                }
            }
        }
    }

    // ---- Capítulos bloqueados que en la web son botones (no enlaces) ----

    // Baja por la página para que se pinte la lista entera (listas perezosas).
    private const val JS_BAJAR = "(function(){window.scrollBy(0,Math.max(window.innerHeight*2,1600));return document.body?document.body.scrollHeight:0})()"

    // Toca la fila del capítulo N: el elemento cuyo texto propio es «Capítulo N» (o «Cap. N», «Chapter N»…).
    private fun jsTocar(n: Int) = """
(function(){
  var re=/^\s*(cap[ií]tulo|chapter|cap\.?|ch\.?|episodio)\s*0*$n\s*${'$'}/i;
  var w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT,null);var t;
  while((t=w.nextNode())){
    if(re.test(t.nodeValue)){
      var e=t.parentElement;e.scrollIntoView({block:'center'});
      var c=e.closest('a,button,[role=button],[onclick],li,article')||e;
      var a=c.tagName==='A'?c:c.querySelector('a[href]');
      if(a&&a.href&&a.href.indexOf('http')===0)return 'href:'+a.href;
      ['pointerdown','mousedown','pointerup','mouseup','click'].forEach(function(ev){
        e.dispatchEvent(new MouseEvent(ev,{bubbles:true,cancelable:true,view:window}));});
      return 'ok';
    }
  }
  return 'no';
})()
"""

    private suspend fun WebView.js(codigo: String): String = suspendCancellableCoroutine { c ->
        evaluateJavascript(codigo) { r ->
            val v = runCatching { org.json.JSONTokener(r).nextValue() }.getOrNull()
            if (c.isActive) c.resume(v?.toString().orEmpty())
        }
    }

    /**
     * Para cada número de [numeros], abre la página del manga en un WebView invisible, toca la fila de ese capítulo
     * y anota a qué dirección lleva (sin llegar a cargarla). Sirve en webs donde los capítulos bloqueados no son
     * enlaces sino filas con un botón. Devuelve número → dirección absoluta, los que dé tiempo en [limiteMs].
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun clicCapitulos(ctx: Context, url: String, cabeceras: Map<String, String>, numeros: List<Int>, limiteMs: Long = 120_000): Map<Int, String> {
        if (numeros.isEmpty() || !WebViewUtil.supportsWebView(ctx)) return emptyMap()
        val res = LinkedHashMap<Int, String>()
        var sinSuerte = 0 // toques seguidos que no llevaron a ningún sitio
        turnoCapitulos.withLock {
            withTimeoutOrNull(limiteMs) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                var capturando = false
                var destino: String? = null
                val w = WebView(ctx)
                try {
                    w.setDefaultSettings()
                    w.settings.setSupportMultipleWindows(false)
                    w.settings.blockNetworkImage = true
                    cabeceras.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
                        ?.takeIf { it.isNotBlank() }?.let { w.settings.userAgentString = it }
                    val ex = android.view.View.MeasureSpec.EXACTLY
                    w.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, ex), android.view.View.MeasureSpec.makeMeasureSpec(2400, ex))
                    w.layout(0, 0, 1080, 2400)
                    w.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                            val u = req.url.toString()
                            if (!u.startsWith("http")) return true
                            // Al tocar una fila: se anota a dónde iba y no se carga (la página del manga sigue).
                            if (capturando && req.isForMainFrame) { destino = u; return true }
                            return false
                        }
                    }
                    val seguras = cabeceras.filterKeys { k -> k.lowercase() !in setOf("user-agent", "content-length", "host", "cookie", "connection") }
                    suspend fun cargar() {
                        capturando = false
                        w.loadUrl(url, seguras)
                        // Espera a que haya filas de capítulos (pasa también la verificación «Verificando tu navegador…»).
                        repeat(16) {
                            kotlinx.coroutines.delay(1000)
                            w.js(JS_BAJAR)
                            if (w.js("(/(cap[ií]tulo|chapter)\\s*\\d/i).test(document.body?document.body.innerText:'')") == "true" && it >= 2) return
                        }
                    }
                    cargar()
                    for (n in numeros) {
                        destino = null
                        val antes = w.url
                        capturando = true
                        val r = w.js(jsTocar(n))
                        if (r.startsWith("href:")) { res[n] = r.removePrefix("href:"); continue }
                        if (r != "ok") continue
                        // Navegación de verdad (la capta shouldOverrideUrlLoading) o de SPA (cambia location sin cargar).
                        var cambio: String? = null
                        repeat(10) {
                            if (cambio == null) {
                                kotlinx.coroutines.delay(300)
                                cambio = destino ?: w.url?.takeIf { u -> u != antes && u.startsWith("http") }
                            }
                        }
                        capturando = false
                        cambio?.let { res[n] = it }
                        // En esta web tocar no abre nada: no se sigue con los demás.
                        if (cambio != null) sinSuerte = 0 else if (++sinSuerte >= 5) break
                        // Si la página cambió (SPA) o se abrió algo encima, se vuelve a cargar la del manga.
                        if (w.url != antes || cambio != null && destino == null) cargar()
                    }
                } finally {
                    w.stopLoading(); w.destroy()
                }
            } }
        }
        return res
    }
}
