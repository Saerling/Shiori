package com.example.lector.ext

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import eu.kanade.tachiyomi.util.system.WebViewUtil
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import kotlinx.coroutines.suspendCancellableCoroutine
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
internal object ExtractorWeb {

    data class Resultado(val imagenes: List<String>, val urlFinal: String)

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
  return JSON.stringify({u:location.href,i:out});
})()
"""

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun extraer(ctx: Context, url: String, cabeceras: Map<String, String>, limiteMs: Long = 45_000): Resultado? {
        if (!WebViewUtil.supportsWebView(ctx)) return null
        return withTimeoutOrNull(limiteMs) {
            suspendCancellableCoroutine { cont ->
                var web: WebView? = null
                var terminado = false
                var anterior = -1
                var estables = 0
                var ultimo: Resultado? = null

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
                                // Dos sondeos seguidos con las mismas imágenes: el lector ya terminó de cargar.
                                if (estables >= 2) { cerrar(r); return@evaluateJavascript }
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
                main.postDelayed({ cerrar(ultimo?.takeIf { it.imagenes.size >= 2 }) }, limiteMs - 1000)
            }
        }
    }

    private fun interpretar(crudo: String?): Resultado? {
        if (crudo.isNullOrBlank() || crudo == "null") return null
        // evaluateJavascript devuelve el JSON como cadena JSON (con comillas escapadas).
        val texto = org.json.JSONTokener(crudo).nextValue() as? String ?: return null
        val obj = org.json.JSONObject(texto)
        val urlFinal = obj.optString("u")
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
        val mejor = grupos.values.maxByOrNull { it.size } ?: return Resultado(emptyList(), urlFinal)
        return Resultado(if (mejor.size >= 2) mejor else emptyList(), urlFinal)
    }
}
