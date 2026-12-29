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
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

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
            cookieManager.remove(request.url, COOKIE_NAMES, 0)
            val oldCookie = cookieManager.get(request.url)
                .firstOrNull { it.name == "cf_clearance" }
            // Shiori: cada intento abre un navegador invisible con la página entera, lo más caro de una búsqueda global. Buscando en
            // muchas fuentes van de dos en dos, y la que acaba de no pasar no se reintenta en 10 min (al abrirla sola, sí).
            val masa = EscuchaRed.tareaDe(chain.call())?.enMasa == true
            val host = request.url.host
            val sobra = { cancelada(chain) }
            if (masa && (fallidas[host] ?: 0L) > System.currentTimeMillis()) throw CloudflareBypassException()
            if (masa) while (!turnos.tryAcquire(250, TimeUnit.MILLISECONDS)) if (sobra()) throw IOException("Canceled")
            val desde = System.currentTimeMillis()
            try {
                resolveWithWebView(request, oldCookie, sobra)
                fallidas.remove(host)
            } catch (e: CloudflareBypassException) {
                if (!sobra() || System.currentTimeMillis() - desde > 8_000) fallidas[host] = System.currentTimeMillis() + 10 * 60_000
                throw e
            } finally { if (masa) turnos.release() }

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

    private fun resolveWithWebView(originalRequest: Request, oldCookie: Cookie?, sobra: () -> Boolean) {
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
        for (i in 0 until 120) { if (latch.await(250, TimeUnit.MILLISECONDS) || sobra()) break }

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

            throw CloudflareBypassException()
        }
    }
}

private val ERROR_CODES = listOf(403, 503)
private val SERVER_CHECK = arrayOf("cloudflare-nginx", "cloudflare")
private val COOKIE_NAMES = listOf("cf_clearance")
private val turnos = Semaphore(2)
private val fallidas = ConcurrentHashMap<String, Long>()

private class CloudflareBypassException : Exception()
