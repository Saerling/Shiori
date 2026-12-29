package eu.kanade.tachiyomi.network.interceptor

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.lector.ext.EscuchaRed
import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.util.system.isOutdated
import eu.kanade.tachiyomi.util.system.toast
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

class CloudflareInterceptor(
    private val context: Context,
    private val cookieManager: AndroidCookieJar,
    defaultUserAgentProvider: () -> String,
) : WebViewInterceptor(context, defaultUserAgentProvider) {

    private val executor = ContextCompat.getMainExecutor(context)

    override fun shouldIntercept(response: Response): Boolean {
        // Check if Cloudflare anti-bot is on
        return if (response.code in ERROR_CODES && response.header("Server") in SERVER_CHECK) {
            val document = Jsoup.parse(
                response.peekBody(Long.MAX_VALUE).string(),
                response.request.url.toString(),
            )

            // solve with webview only on captcha, not on geo block
            document.getElementById("challenge-error-title") != null ||
                document.getElementById("challenge-error-text") != null
        } else {
            false
        }
    }

    override fun intercept(
        chain: Interceptor.Chain,
        request: Request,
        response: Response,
    ): Response {
        try {
            response.close()
            // Shiori: una portada no abre el navegador por su cuenta (ver SinNavegador).
            if (request.tag(SinNavegador::class.java) != null) throw IOException("La web pide una verificación")
            // Shiori: cada intento abre un navegador invisible con la página entera, lo más caro de una búsqueda global. Buscando en
            // muchas fuentes, estas webs se dejan para después y van de dos en dos (ver EnMasa), y la que no pasó hace poco no se
            // reintenta en unas horas. Al abrir esa fuente sola se intenta siempre.
            val masa = EscuchaRed.tareaDe(chain.call())?.enMasa
            val host = request.url.host
            if (masa != null) {
                if (Fallidas.hasta(context, host) > System.currentTimeMillis()) throw CloudflareBypassException()
                if (!masa.verificar) { masa.pendiente = true; throw IOException("La web pide una verificación") }
            }
            val sobra = { cancelada(chain) }
            // Shiori: una sola verificación a la vez por web. Quien esperaba se sirve de lo que consiguió la anterior: si pasó,
            // repite la petición con la cookie nueva; si no, falla con ella en vez de abrir otro navegador.
            val llegada = System.currentTimeMillis()
            val candado = candados.getOrPut(host) { ReentrantLock() }
            while (!candado.tryLock(250, TimeUnit.MILLISECONDS)) if (sobra()) throw IOException("Canceled")
            try {
                if ((falloEn[host] ?: 0L) >= llegada) throw CloudflareBypassException()
                val enviada = response.networkResponse?.request?.header("Cookie").orEmpty()
                val actual = cookieManager.get(request.url).firstOrNull { it.name == "cf_clearance" }
                if (actual == null || "cf_clearance=${actual.value}" in enviada) {
                    cookieManager.remove(request.url, COOKIE_NAMES, 0)
                    val oldCookie = cookieManager.get(request.url)
                        .firstOrNull { it.name == "cf_clearance" }
                    val desde = System.currentTimeMillis()
                    try {
                        resolveWithWebView(request, oldCookie, if (masa != null) 20 else 30, sobra)
                        Fallidas.anotar(context, host, 0L)
                    } catch (e: CloudflareBypassException) {
                        if (!sobra()) falloEn[host] = System.currentTimeMillis()
                        // Solo si la web enseñó su reto y no lo pasó: sin red o si se dejó de buscar, no cuenta.
                        if (e.conReto && (!sobra() || (masa != null && System.currentTimeMillis() - desde > 15_000))) Fallidas.anotar(context, host, System.currentTimeMillis() + SIN_REINTENTAR_MS)
                        throw e
                    }
                }
            } finally { candado.unlock() }

            return chain.proceed(request)
        }
        // Because OkHttp's enqueue only handles IOExceptions, wrap the exception so that
        // we don't crash the entire app
        catch (e: CloudflareBypassException) {
            throw IOException("Este sitio pide pasar la verificación de Cloudflare. Ábrelo en el WebView (menú ⋮ → WebView), resuelve el captcha y vuelve.", e)
        } catch (e: Exception) {
            throw IOException(e)
        }
    }

    /** Quien pidió esto ya no lo espera (salió, cambió el texto o se le pasó el tiempo). */
    private fun cancelada(chain: Interceptor.Chain): Boolean =
        chain.call().isCanceled() || EscuchaRed.tareaDe(chain.call())?.motivo != null

    private fun resolveWithWebView(originalRequest: Request, oldCookie: Cookie?, segundos: Int, sobra: () -> Boolean) {
        // We need to lock this thread until the WebView finds the challenge solution url, because
        // OkHttp doesn't support asynchronous interceptors.
        val latch = CountDownLatch(1)

        var webview: WebView? = null

        var challengeFound = false
        var cloudflareBypassed = false
        var isWebViewOutdated = false

        val origRequestUrl = originalRequest.url.toString()
        val headers = parseHeaders(originalRequest.headers)

        executor.execute {
            webview = createWebView(originalRequest)

            webview.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    fun isCloudFlareBypassed(): Boolean {
                        return cookieManager.get(origRequestUrl.toHttpUrl())
                            .firstOrNull { it.name == "cf_clearance" }
                            .let { it != null && it != oldCookie }
                    }

                    if (isCloudFlareBypassed()) {
                        cloudflareBypassed = true
                        latch.countDown()
                    }

                    if (url == origRequestUrl && !challengeFound) {
                        // The first request didn't return the challenge, abort.
                        latch.countDown()
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?,
                ) {
                    if (request?.isForMainFrame == true) {
                        if (errorResponse?.statusCode in ERROR_CODES) {
                            // Found the Cloudflare challenge page.
                            challengeFound = true
                        } else {
                            // Unlock thread, the challenge wasn't found.
                            latch.countDown()
                        }
                    }
                }
            }

            webview.loadUrl(origRequestUrl, headers)
        }

        // Shiori: si la petición se cancela, el navegador invisible se cierra ya; antes seguía hasta 30 s trabajando para nadie.
        for (i in 0 until segundos * 4) { if (latch.await(250, TimeUnit.MILLISECONDS) || sobra()) break }

        executor.execute {
            if (!cloudflareBypassed) {
                isWebViewOutdated = webview?.isOutdated() == true
            }

            webview?.run {
                stopLoading()
                destroy()
            }
        }

        // Throw exception if we failed to bypass Cloudflare
        if (!cloudflareBypassed) {
            // Prompt user to update WebView if it seems too outdated
            if (isWebViewOutdated) {
                context.toast("Tu WebView está desactualizado; actualízalo desde Play Store", Toast.LENGTH_LONG)
            }

            throw CloudflareBypassException(challengeFound)
        }
    }
}

private val ERROR_CODES = listOf(403, 503)
private val SERVER_CHECK = arrayOf("cloudflare-nginx", "cloudflare")
private val COOKIE_NAMES = listOf("cf_clearance")
private const val SIN_REINTENTAR_MS = 2 * 3_600_000L
private val candados = ConcurrentHashMap<String, ReentrantLock>()
private val falloEn = ConcurrentHashMap<String, Long>()

/**
 * Marca (tag) de las peticiones de portadas: si la web pide la verificación, fallan sin abrir el navegador invisible. Con
 * seis portadas a la vez eran seis navegadores; de pasarla se encarga ExtractorWeb.imagen, de una en una.
 */
object SinNavegador

/** Webs que no pasaron la verificación y hasta cuándo no se reintentan en una búsqueda global. Se guarda en el móvil. */
private object Fallidas {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("cloudflare_fallidas", Context.MODE_PRIVATE)
    fun hasta(c: Context, host: String): Long = prefs(c).getLong(host, 0L)
    fun anotar(c: Context, host: String, hasta: Long) {
        val p = prefs(c)
        if (hasta > 0L) p.edit().putLong(host, hasta).apply() else if (p.contains(host)) p.edit().remove(host).apply()
    }
}

private class CloudflareBypassException(val conReto: Boolean = false) : Exception()
