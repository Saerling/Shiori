package com.example.lector.ui

import eu.kanade.tachiyomi.util.system.quitarRequestedWith
import androidx.compose.material.icons.rounded.Check

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import eu.kanade.tachiyomi.network.NetworkHelper

/** Versión de escritorio del agente con la MISMA versión de Chrome (si no, los captchas ven la incoherencia). */
private fun aEscritorio(ua: String): String =
    ua.replace(Regex("""\(Linux; Android[^)]*\)"""), "(X11; Linux x86_64)").replace(" Mobile Safari/", " Safari/")

/**
 * WebView dentro de la app (como el de Komikku, con más controles): sirve para ver el sitio de la fuente
 * (también antes de instalar su extensión), resolver Cloudflare / captchas o iniciar sesión. Las cookies se
 * comparten con las peticiones de la fuente.
 *
 * Importante: usa el MISMO User-Agent que las peticiones de la extensión ([cabeceras]). Cloudflare ata su cookie
 * de paso (cf_clearance) al navegador que resolvió el reto: con otro User-Agent la cookie no valdría.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewScreen(url: String, tituloInicial: String, cabeceras: Map<String, String> = emptyMap(), alVolver: () -> Unit) {
    val ctx = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var progreso by remember { mutableStateOf(0f) }
    var cargandoPagina by remember { mutableStateOf(true) }
    var titulo by remember { mutableStateOf(tituloInicial) }
    var actual by remember { mutableStateOf(url) }
    var puedeAtras by remember { mutableStateOf(false) }
    var puedeAdelante by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var escritorio by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    fun refrescarNav(v: WebView) { puedeAtras = v.canGoBack(); puedeAdelante = v.canGoForward() }

    BackHandler { if (web?.canGoBack() == true) web?.goBack() else alVolver() }
    // Al cerrar se guardan las cookies en disco, para que las use en seguida la siguiente petición de la fuente.
    DisposableEffect(Unit) { onDispose { CookieManager.getInstance().flush(); web?.apply { stopLoading(); destroy() } } }
    // Con la app en segundo plano la página se congela (JS, temporizadores, vídeos): antes seguía gastando CPU.
    @Suppress("DEPRECATION") val ciclo = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(ciclo, web) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> web?.onPause()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> web?.onResume()
                else -> {}
            }
        }
        ciclo.lifecycle.addObserver(obs)
        onDispose { ciclo.lifecycle.removeObserver(obs) }
    }
    // Como Komikku: si la web pedía la verificación de Cloudflare y ya dio la cookie, se avisa para volver.
    var habiaReto by remember { mutableStateOf(false) }
    var superado by remember { mutableStateOf(false) }
    // Cookie de paso que había al abrir: si cambia, el reto se resolvió (aunque el título no lo dijera).
    val cfInicial = remember { cfClearance(url) }
    // El agente de la fuente o, si no da ninguno, el de la app (el del WebView real: coincide con sus Client Hints).
    val agente = remember(cabeceras) {
        cabeceras.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value ?: NetworkHelper.agente(ctx)
    }
    val extra = remember(cabeceras) { cabeceras.filterKeys { !it.equals("User-Agent", ignoreCase = true) } }
    val host = remember(actual) { runCatching { Uri.parse(actual).host?.removePrefix("www.") }.getOrNull() ?: actual }
    val seguro = actual.startsWith("https://")

    Column(Modifier.fillMaxSize().background(LectorColors.Bg)) {
        // Arriba: volver · título y dominio (con candado) · menú
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BotonAtras({ alVolver() })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                LText(titulo, LectorType.Section.copy(fontSize = 17.sp), maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (seguro) Icon(Icons.Rounded.Lock, "Conexión segura", Modifier.size(12.dp), tint = LectorColors.Muted)
                    else Icon(Icons.Rounded.Warning, "Conexión no segura", Modifier.size(12.dp), tint = Color(0xFFE0A030))
                    Spacer(Modifier.width(4.dp))
                    LText(host, LectorType.Label, color = LectorColors.Muted, maxLines = 1)
                }
            }
            Box {
                BotonWeb(Icons.Rounded.MoreVert, "Más") { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    @Composable fun op(t: String, f: () -> Unit) = DropdownMenuItem({ Text(t) }, { menu = false; f() })
                    op("Copiar enlace") {
                        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Enlace", actual))
                        Avisos.mostrar("Enlace copiado")
                    }
                    op("Compartir enlace") { compartirTexto(ctx, actual) }
                    op("Abrir en el navegador") { abrirFuera(ctx, actual) }
                    op(if (escritorio) "Versión para móvil" else "Versión de escritorio") {
                        escritorio = !escritorio
                        web?.settings?.userAgentString = if (escritorio) aEscritorio(agente) else agente
                        web?.reload()
                    }
                    op("Borrar las cookies de este sitio") {
                        borrarCookies(actual)
                        Avisos.mostrar("Cookies de $host borradas"); web?.reload()
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (cargandoPagina && progreso in 0.01f..0.99f) {
                Box(Modifier.fillMaxWidth(progreso).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    WebView(c).apply {
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            builtInZoomControls = true
                            displayZoomControls = false
                            // window.open (algunos captchas) se abre en esta misma vista
                            setSupportMultipleWindows(false)
                            javaScriptCanOpenWindowsAutomatically = true
                            // el captcha de audio necesita poder sonar sin otro toque
                            mediaPlaybackRequiresUserGesture = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            userAgentString = agente
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        // Turnstile y reCAPTCHA viven en iframes de otro dominio: necesitan cookies de terceros.
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        // Sin la cabecera X-Requested-With (delata que es una app y Cloudflare endurece el reto).
                        quitarRequestedWith()
                        isFocusable = true; isFocusableInTouchMode = true
                        setDownloadListener { u, _, _, _, _ -> abrirFuera(ctx, u) }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                                val u = r.url.toString()
                                if (u.startsWith("http://") || u.startsWith("https://")) return false
                                abrirFuera(ctx, u) // intent:, market:, mailto:…
                                return true
                            }
                            override fun onPageStarted(v: WebView, u: String, favicon: Bitmap?) {
                                actual = u; cargandoPagina = true; error = null; refrescarNav(v)
                            }
                            override fun onPageFinished(v: WebView, u: String) {
                                actual = u; cargandoPagina = false; refrescarNav(v); CookieManager.getInstance().flush()
                                val t = v.title.orEmpty()
                                val esReto = t.contains("Just a moment", true) || t.contains("Un momento", true) ||
                                    t.contains("Attention Required", true) || t.contains("Verify you are human", true) ||
                                    t.contains("Verifica que eres", true) || u.contains("__cf_chl") || u.contains("/cdn-cgi/challenge-platform")
                                if (esReto) { habiaReto = true; superado = false }
                                else {
                                    val cf = cfClearance(u)
                                    if ((habiaReto && cf != null) || (cf != null && cf != cfInicial)) {
                                        if (!superado) Tacto.confirmar()
                                        habiaReto = false; superado = true
                                    }
                                }
                            }
                            // Si el proceso de la página se cae (poca memoria), se avisa en vez de cerrar la app entera.
                            override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean {
                                if (web === v) web = null
                                (v.parent as? android.view.ViewGroup)?.removeView(v)
                                runCatching { v.destroy() }
                                error = "La página se cerró por falta de memoria"
                                return true
                            }
                            override fun doUpdateVisitedHistory(v: WebView, u: String, recarga: Boolean) { actual = u; refrescarNav(v) }
                            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                                if (r.isForMainFrame) error = e.description?.toString() ?: "No se pudo cargar la página"
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(v: WebView, p: Int) { progreso = p / 100f }
                            override fun onReceivedTitle(v: WebView, t: String?) { if (!t.isNullOrBlank()) titulo = t }
                        }
                        loadUrl(url, extra)
                        web = this
                    }
                },
            )
            androidx.compose.animation.AnimatedVisibility(
                superado && error == null, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it },
                exit = androidx.compose.animation.fadeOut(),
            ) {
                Row(
                    Modifier.clip(CircleShape).background(LectorColors.Text).pressable { CookieManager.getInstance().flush(); alVolver() }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Check, null, tint = LectorColors.Bg, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    LText("Verificación superada · Volver", LectorType.Body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = LectorColors.Bg)
                }
            }
            error?.let { msg ->
                Column(
                    Modifier.fillMaxSize().background(LectorColors.Bg).padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LText("No se pudo abrir la página", LectorType.Section.copy(fontSize = 18.sp))
                    Spacer(Modifier.height(8.dp))
                    LText(msg, LectorType.Label, color = LectorColors.Muted)
                    Spacer(Modifier.height(20.dp))
                    BotonWeb(Icons.Rounded.Refresh, "Reintentar") { error = null; if (web == null) alVolver() else web?.reload() }
                }
            }
        }
        // Abajo: atrás · adelante · recargar/detener · inicio · abrir fuera
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BotonWeb(Icons.Rounded.ArrowBack, "Atrás", activo = puedeAtras) { web?.goBack() }
            BotonWeb(Icons.Rounded.ArrowForward, "Adelante", activo = puedeAdelante) { web?.goForward() }
            BotonWeb(if (cargandoPagina) Icons.Rounded.Close else Icons.Rounded.Refresh, if (cargandoPagina) "Detener" else "Recargar") {
                if (cargandoPagina) web?.stopLoading() else web?.reload()
            }
            BotonWeb(Icons.Rounded.Home, "Inicio") { web?.loadUrl(url, extra) }
            BotonWeb(Iconos.Globo, "Abrir en el navegador") { abrirFuera(ctx, actual) }
        }
    }
}

@Composable
private fun BotonWeb(icono: ImageVector, desc: String, activo: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).alpha(if (activo) 1f else 0.35f)
            .then(if (activo) Modifier.pressable(onClick) else Modifier)
            .clip(CircleShape).background(LectorColors.PillFill),
        Alignment.Center,
    ) { Icon(icono, desc, tint = LectorColors.Text, modifier = Modifier.size(22.dp)) }
}

private fun abrirFuera(ctx: Context, u: String) {
    runCatching {
        val intent = if (u.startsWith("intent:")) Intent.parseUri(u, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, Uri.parse(u))
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Avisos.mostrar("No hay ninguna app para abrir esto") }
}

/** Valor de la cookie cf_clearance del sitio (o null). */
private fun cfClearance(url: String): String? =
    runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty().split(';')
        .map { it.trim() }.firstOrNull { it.startsWith("cf_clearance=") }

/** Borra las cookies del sitio y de sus dominios padre (p. ej. www.web.com y .web.com). */
private fun borrarCookies(url: String) {
    val cm = CookieManager.getInstance()
    val host = runCatching { Uri.parse(url).host }.getOrNull() ?: return
    val partes = host.split('.')
    for (i in 0 until partes.size - 1) {
        val d = partes.drop(i).joinToString(".")
        cm.getCookie("https://$d")?.split(';')?.map { it.substringBefore('=').trim() }?.filter { it.isNotEmpty() }?.forEach { n ->
            cm.setCookie("https://$d", "$n=; Max-Age=0; Path=/")
            cm.setCookie("https://$d", "$n=; Max-Age=0; Path=/; Domain=.$d")
        }
    }
    cm.flush()
}
