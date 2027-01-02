package com.example.lector.ui

import eu.kanade.tachiyomi.util.system.quitarRequestedWith
import androidx.compose.material.icons.rounded.Check

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
 *
 * Nada de la app se pinta encima de la página: una sola barra arriba y, debajo, la web hasta el borde. Las ventanas que
 * abre la web (Google, Apple o Facebook al iniciar sesión) van en su propia vista, encima: si se abrieran en la misma, la
 * página que espera la respuesta desaparecería y la sesión nunca se iniciaría.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebViewScreen(url: String, tituloInicial: String, cabeceras: Map<String, String> = emptyMap(), alVolver: () -> Unit) {
    val ctx = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    val ventanas = remember { mutableStateListOf<WebView>() }
    var progreso by remember { mutableStateOf(0f) }
    var cargandoPagina by remember { mutableStateOf(true) }
    var titulo by remember { mutableStateOf(tituloInicial) }
    var actual by remember { mutableStateOf(url) }
    var puedeAtras by remember { mutableStateOf(false) }
    var puedeAdelante by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var caida by remember { mutableStateOf(false) }
    var escritorio by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var completa by remember { mutableStateOf<Pair<View, WebChromeClient.CustomViewCallback>?>(null) }

    /** La que se ve: la última ventana abierta o, si no hay, la página. */
    fun activa() = ventanas.lastOrNull() ?: web
    fun refrescarNav(v: WebView) { if (v === activa()) { puedeAtras = v.canGoBack(); puedeAdelante = v.canGoForward() } }
    fun cerrarVentana(v: WebView) {
        if (!ventanas.remove(v)) return
        error = null
        activa()?.let { a ->
            actual = a.url ?: url; titulo = a.title?.takeIf { it.isNotBlank() } ?: tituloInicial
            progreso = a.progress / 100f; cargandoPagina = a.progress < 100; refrescarNav(a)
        }
    }

    BackHandler {
        val v = ventanas.lastOrNull()
        when {
            completa != null -> { completa?.second?.onCustomViewHidden(); completa = null }
            v != null -> if (v.canGoBack()) v.goBack() else cerrarVentana(v)
            web?.canGoBack() == true -> web?.goBack()
            else -> alVolver()
        }
    }
    // Al cerrar se guardan las cookies en disco, para que las use en seguida la siguiente petición de la fuente.
    DisposableEffect(Unit) { onDispose { CookieManager.getInstance().flush() } }
    // El teclado encoge la página (con el modo por defecto Android podía empujar la pantalla entera y dejar la barra fuera).
    val ventanaApp = (ctx as? Activity)?.window
    DisposableEffect(ventanaApp) {
        val antes = ventanaApp?.attributes?.softInputMode
        @Suppress("DEPRECATION") ventanaApp?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { if (antes != null) ventanaApp.setSoftInputMode(antes) }
    }
    // Con la app en segundo plano la página se congela (JS, temporizadores, vídeos): antes seguía gastando CPU.
    @Suppress("DEPRECATION") val ciclo = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(ciclo) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> { web?.onPause(); ventanas.forEach { it.onPause() } }
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> { web?.onResume(); ventanas.forEach { it.onResume() } }
                else -> {}
            }
        }
        ciclo.lifecycle.addObserver(obs)
        onDispose { ciclo.lifecycle.removeObserver(obs) }
    }
    // Como Komikku: si la web pedía la verificación de Cloudflare y ya dio la cookie, se avisa para volver.
    var habiaReto by remember { mutableStateOf(false) }
    var superado by remember { mutableStateOf(false) }
    LaunchedEffect(superado) { if (superado) { kotlinx.coroutines.delay(10_000); superado = false } }
    // Cookie de paso que había al abrir: si cambia, el reto se resolvió (aunque el título no lo dijera).
    val cfInicial = remember { cfClearance(url) }
    // El agente de la fuente o, si no da ninguno, el de la app (el del WebView real: coincide con sus Client Hints).
    val agente = remember(cabeceras) {
        cabeceras.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value ?: NetworkHelper.agente(ctx)
    }
    val extra = remember(cabeceras) { cabeceras.filterKeys { !it.equals("User-Agent", ignoreCase = true) } }
    val host = remember(actual) { runCatching { Uri.parse(actual).host?.removePrefix("www.") }.getOrNull() ?: actual }
    val seguro = actual.startsWith("https://")

    fun nueva(c: Context): WebView = WebView(c).apply {
        // Sin esto Android la mide «lo que ocupe»: la página cree que la pantalla mide 0 de alto y lo fijo (barras,
        // ventanas, 100vh) sale cortado o fuera de sitio.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        // La app ya deja libres las barras del sistema y el teclado: que el WebView no los descuente otra vez.
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, _ -> WindowInsetsCompat.CONSUMED }
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            // el captcha de audio necesita poder sonar sin otro toque
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = if (escritorio) aEscritorio(agente) else agente
        }
        CookieManager.getInstance().setAcceptCookie(true)
        // Turnstile y reCAPTCHA viven en iframes de otro dominio: necesitan cookies de terceros.
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        // Sin la cabecera X-Requested-With (delata que es una app y Cloudflare endurece el reto).
        quitarRequestedWith()
        isFocusable = true; isFocusableInTouchMode = true
        setDownloadListener { u, _, _, _, _ -> abrirFuera(ctx, u); if (this in ventanas && !canGoBack()) cerrarVentana(this) }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url.toString()
                if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("about:") || u.startsWith("blob:")) return false
                abrirFuera(ctx, u) // intent:, market:, mailto:…
                if (v in ventanas && v.url.isNullOrEmpty()) cerrarVentana(v)
                return true
            }
            override fun onPageStarted(v: WebView, u: String, favicon: Bitmap?) {
                if (v !== activa()) return
                actual = u; cargandoPagina = true; error = null; refrescarNav(v)
            }
            override fun onPageFinished(v: WebView, u: String) {
                CookieManager.getInstance().flush()
                if (v !== activa()) return
                actual = u; cargandoPagina = false; refrescarNav(v)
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
                // Todas comparten proceso: se quitan todas y «Reintentar» crea la página otra vez.
                ventanas.clear(); web = null; completa = null; caida = true; cargandoPagina = false
                error = "La página se cerró por falta de memoria"
                return true
            }
            override fun doUpdateVisitedHistory(v: WebView, u: String, recarga: Boolean) { if (v === activa()) { actual = u; refrescarNav(v) } }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                if (r.isForMainFrame && v === activa()) { error = e.description?.toString() ?: "No se pudo cargar la página"; cargandoPagina = false }
            }
            override fun onReceivedSslError(v: WebView, h: SslErrorHandler, e: SslError) {
                h.cancel()
                if (v === activa() && Uri.parse(e.url).host == Uri.parse(actual).host) error = "El certificado de seguridad del sitio no es válido"
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) { if (v === activa()) progreso = p / 100f }
            override fun onReceivedTitle(v: WebView, t: String?) { if (v === activa() && !t.isNullOrBlank()) titulo = t }
            override fun onCreateWindow(v: WebView, dialogo: Boolean, conToque: Boolean, mensaje: Message): Boolean {
                // Solo las que pides al tocar: las que salen solas son anuncios.
                if (!conToque || ventanas.size >= 3) return false
                val w = nueva(v.context)
                ventanas.add(w)
                titulo = "Ventana nueva"; puedeAtras = false; puedeAdelante = false; error = null; progreso = 0f; cargandoPagina = true
                (mensaje.obj as WebView.WebViewTransport).webView = w
                mensaje.sendToTarget()
                return true
            }
            override fun onCloseWindow(w: WebView) = cerrarVentana(w)
            override fun onShowCustomView(v: View, c: CustomViewCallback) {
                if (completa != null) { c.onCustomViewHidden(); return }
                completa = v to c
            }
            override fun onHideCustomView() { completa = null }
        }
    }

    // Lo que hay que dejar libre: la barra de navegación (o el teclado, de una vez, sin encoger la página en cada fotograma)
    // y, girado, los lados con la cámara o los botones del sistema.
    val abajo = WindowInsets.navigationBarsIgnoringVisibility.union(WindowInsets.imeAnimationTarget).only(WindowInsetsSides.Bottom)
    val lados = WindowInsets.navigationBarsIgnoringVisibility.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    Box(Modifier.fillMaxSize().fondoPantalla()) {
        Column(Modifier.fillMaxSize().bajoLaHora().windowInsetsPadding(lados).windowInsetsPadding(abajo)) {
            // La única barra: cerrar · título y dominio (con candado) · atrás, recargar y menú
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ventana = ventanas.lastOrNull()
                BotonCabecera(Icons.Rounded.Close, if (ventana != null) "Cerrar ventana" else "Cerrar") { if (ventana != null) cerrarVentana(ventana) else alVolver() }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    LText(titulo, LectorType.Body.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (seguro) Icon(Icons.Rounded.Lock, "Conexión segura", Modifier.size(11.dp), tint = LectorColors.Muted)
                        else Icon(Icons.Rounded.Warning, "Conexión no segura", Modifier.size(11.dp), tint = Color(0xFFE0A030))
                        Spacer(Modifier.width(4.dp))
                        LText(host, LectorType.Label.copy(fontSize = 12.sp, lineHeight = 15.sp), color = LectorColors.Muted, maxLines = 1)
                    }
                }
                Spacer(Modifier.width(10.dp))
                PastillaCabecera {
                    if (puedeAtras) BotonCabecera(Icons.Rounded.ArrowBack, "Atrás") { activa()?.goBack() }
                    BotonCabecera(if (cargandoPagina) Icons.Rounded.Clear else Icons.Rounded.Refresh, if (cargandoPagina) "Detener" else "Recargar") {
                        if (cargandoPagina) { activa()?.stopLoading(); cargandoPagina = false } else activa()?.reload()
                    }
                    Box {
                        BotonCabecera(Icons.Rounded.MoreVert, "Más") { menu = true }
                        MenuShiori(expanded = menu, onDismissRequest = { menu = false }) {
                            @Composable fun op(t: String, icono: ImageVector, puede: Boolean = true, f: () -> Unit) =
                                OpcionMenu({ Text(t) }, { menu = false; f() }, icono = icono, enabled = puede)
                            op("Adelante", Icons.Rounded.ArrowForward, puedeAdelante) { activa()?.goForward() }
                            op("Volver al principio", Icons.Rounded.Home) { ventanas.clear(); error = null; web?.loadUrl(url, extra) }
                            op(if (escritorio) "Versión para móvil" else "Versión de escritorio", Icons.Rounded.AccountBox) {
                                escritorio = !escritorio
                                (ventanas + listOfNotNull(web)).forEach { it.settings.userAgentString = if (escritorio) aEscritorio(agente) else agente }
                                activa()?.reload()
                            }
                            RayaMenu()
                            op("Abrir en el navegador", Iconos.Globo) { abrirFuera(ctx, actual) }
                            op("Compartir enlace", Icons.Rounded.Share) { compartirTexto(ctx, actual) }
                            op("Copiar enlace", Icons.Rounded.Create) {
                                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Enlace", actual))
                                Avisos.mostrar("Enlace copiado")
                            }
                            RayaMenu()
                            OpcionMenu({ Text("Borrar las cookies de este sitio") }, {
                                menu = false; borrarCookies(actual)
                                Avisos.mostrar("Cookies de $host borradas"); activa()?.reload()
                            }, icono = Icons.Rounded.Delete, mal = true)
                        }
                    }
                }
            }
            // Verificación superada: en su propia fila, sin tapar la página. Se va sola.
            androidx.compose.animation.AnimatedVisibility(superado && error == null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 6.dp).clip(CircleShape).background(LectorColors.Text)
                        .pressable { CookieManager.getInstance().flush(); alVolver() }.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Check, null, tint = LectorColors.Bg, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    LText("Verificación superada · Volver", LectorType.Body.copy(fontWeight = FontWeight.SemiBold), color = LectorColors.Bg)
                }
            }
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                if (cargandoPagina && progreso in 0.01f..0.99f) {
                    Box(Modifier.fillMaxWidth(progreso).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                val soltar: (WebView) -> Unit = { v -> runCatching { v.stopLoading(); v.destroy() } }
                if (!caida) AndroidView(
                    modifier = Modifier.fillMaxSize(), onRelease = soltar,
                    factory = { c -> nueva(c).also { web = it; it.loadUrl(actual, extra) } },
                )
                ventanas.forEach { w -> key(w) { AndroidView({ w }, Modifier.fillMaxSize(), onRelease = soltar) } }
                error?.let { msg ->
                    Column(
                        Modifier.fillMaxSize().fondoCabecera().pointerInput(Unit) { detectTapGestures { } }.padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        LText("No se pudo abrir la página", LectorType.Section.copy(fontSize = 18.sp))
                        Spacer(Modifier.height(8.dp))
                        LText(msg, LectorType.Label, color = LectorColors.Muted)
                        Spacer(Modifier.height(20.dp))
                        BotonCabecera(Icons.Rounded.Refresh, "Reintentar") { error = null; if (caida) caida = false else activa()?.reload() }
                    }
                }
            }
        }
        // Un video a pantalla completa: por encima de todo y sin las barras del sistema.
        completa?.let { (v, _) ->
            DisposableEffect(v) {
                val barras = ventanaApp?.let { WindowCompat.getInsetsController(it, it.decorView) }
                val seVeian = ventanaApp?.let { ViewCompat.getRootWindowInsets(it.decorView)?.isVisible(WindowInsetsCompat.Type.statusBars()) } ?: true
                barras?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                barras?.hide(WindowInsetsCompat.Type.systemBars())
                onDispose { if (seVeian) barras?.show(WindowInsetsCompat.Type.systemBars()) }
            }
            key(v) { AndroidView({ v }, Modifier.fillMaxSize().background(Color.Black)) }
        }
    }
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
