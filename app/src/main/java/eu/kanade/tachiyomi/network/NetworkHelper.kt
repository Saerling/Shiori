package eu.kanade.tachiyomi.network

import android.content.Context
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Versión reducida del NetworkHelper de Komikku/Mihon (misma API pública que usan las extensiones).
 * Incluye DNS sobre HTTPS (Ajustes → Avanzado) y el CloudflareInterceptor (WebView).
 */
open class NetworkHelper(
    private val context: Context,
) {

    open val cookieJar = AndroidCookieJar()

    open val client: OkHttpClient by lazy {
        val builder = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .cache(Cache(directory = File(context.cacheDir, "network_cache"), maxSize = 5L * 1024 * 1024))
            .eventListenerFactory(com.example.lector.ext.EscuchaRed)
            .addInterceptor(com.example.lector.ext.CorteRed)
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))
            .addInterceptor(CloudflareInterceptor(context, cookieJar, ::defaultUserAgentProvider))
        // DNS sobre HTTPS: lo eligió el usuario en Ajustes (se aplica al reiniciar la app).
        when (context.getSharedPreferences("lector", Context.MODE_PRIVATE).getInt("doh", 0)) {
            PREF_DOH_CLOUDFLARE -> builder.dohCloudflare()
            PREF_DOH_GOOGLE -> builder.dohGoogle()
            PREF_DOH_ADGUARD -> builder.dohAdGuard()
            PREF_DOH_QUAD9 -> builder.dohQuad9()
            else -> builder.dns(DnsRespaldo)
        }
        builder.build()
    }

    @Deprecated("The regular client handles Cloudflare by default", ReplaceWith("client"))
    @Suppress("UNUSED")
    open val cloudflareClient: OkHttpClient
        get() = client

    // Ajustes → Avanzado → Agente de usuario (vacío = el del WebView del teléfono).
    fun defaultUserAgentProvider(): String = agente(context)

    companion object {
        @Volatile private var deSistema: String? = null

        /** Solo lo que admite una cabecera: con un salto de línea u otro carácter raro, OkHttp rechaza todas las peticiones. */
        fun agenteLimpio(texto: String): String = texto.replace(Regex("\\s+"), " ").filter { it.code in 0x20..0x7E }.trim()

        /**
         * Agente de usuario de la app: el que puso el usuario o, si no, el del WebView real del teléfono (sin «; wv» ni
         * «Version/4.0»). Así coincide con la versión de Chrome que el WebView anuncia en sus Client Hints: si el agente
         * dice Chrome 141 y el motor es 143, Cloudflare Turnstile y otros captchas ven la incoherencia y no dejan pasar
         * (el captcha vuelve a salir una y otra vez). La cookie cf_clearance queda atada a este mismo agente.
         */
        fun agente(context: Context): String {
            context.getSharedPreferences("lector", Context.MODE_PRIVATE).getString("user_agent", null)
                ?.let { agenteLimpio(it) }?.takeIf { it.isNotEmpty() }?.let { return it }
            deSistema?.let { return it }
            val ua = runCatching { android.webkit.WebSettings.getDefaultUserAgent(context.applicationContext) }.getOrNull()
                ?.replace("; wv)", ")")?.replace(Regex("""Version/\d+(\.\d+)* """), "")
                ?.takeIf { "Chrome/" in it }
            if (ua != null) deSistema = ua
            return ua ?: DEFAULT_USER_AGENT
        }

        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/141.0.0.0 Mobile Safari/537.36"
    }
}
