package com.example.lector.ui

import com.example.lector.ui.herramientas.heldBackdrop
import com.example.lector.ui.herramientas.heldPicture

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import com.example.lector.ui.RejillaPiezas as LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.lector.ext.*
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import kotlinx.coroutines.launch
import com.example.lector.ui.ListaPiezas as LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity

/** Un fallo de una fuente, dicho en cristiano: lo de [mensajeLectura] más lo propio de pedirle una lista a una web. */
internal fun mensajeFuente(e: Throwable): String {
    val causas = generateSequence(e) { it.cause }.take(6).toList()
    val texto = causas.joinToString(" ") { it.message.orEmpty() }
    return when {
        Regex("HTTP (?:error )?(404|410)").containsMatchIn(texto) -> "La web ya no tiene esta página. Puede que haya cambiado de dirección."
        causas.any { it is javax.net.ssl.SSLException } -> "No se pudo abrir una conexión segura con la web."
        causas.any { it is java.net.SocketException && it !is java.net.ConnectException && it !is java.net.NoRouteToHostException } ||
            "unexpected end of stream" in texto -> "Se cortó la conexión con la web. Inténtalo de nuevo."
        causas.any { it is LinkageError } -> "La extensión no funciona con esta versión de Shiori. Mira si tiene una actualización."
        causas.any { it is kotlinx.serialization.SerializationException || it is org.json.JSONException } ->
            "La web contestó algo que la extensión no entiende. Puede que haya cambiado."
        else -> mensajeLectura(e)
    }
}

private fun abrirUrl(ctx: Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

// ───────────────────── Listados de extensiones ─────────────────────

@Composable
fun ListadosExtScreen(ext: ExtManager, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val acento = MaterialTheme.colorScheme.primary
    var anadir by remember { mutableStateOf(false) }
    var borrar by remember { mutableStateOf<RepoExt?>(null) }

    Box(Modifier.fillMaxSize()) {
        PaginaAjustes("Listados de extensiones", onBack) {
            if (ext.repos.isEmpty()) {
                LText("No hay listados. Añade uno con el botón de abajo.", LectorType.Body, Modifier.padding(24.dp), color = LectorColors.Muted)
            }
            ext.repos.forEach { r ->
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        .alpha(if (r.activo) 1f else 0.5f)
                        .clip(SuaveShape(24.dp)).background(LectorColors.Card).padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(56.dp).clip(SuaveShape(14.dp)).background(acento.copy(alpha = 0.2f)),
                            Alignment.Center
                        ) { LText(r.sigla, LectorType.Section, color = acento) }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            LText(r.nombre, LectorType.Section.copy(fontSize = 18.sp), maxLines = 1)
                            LText(r.url, LectorType.Label, color = LectorColors.Muted, maxLines = 2)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                        r.web?.let { w -> AccionTexto("Web") { abrirUrl(ctx, w) } }
                        AccionTexto("Copiar") {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Listado", r.url))
                            Avisos.mostrar("Dirección copiada")
                        }
                        AccionTexto(if (r.activo) "Ocultar" else "Mostrar") { ext.alternarRepo(r.url) }
                        IconButton(onClick = { borrar = r }) { Icon(Icons.Rounded.Delete, "Borrar", tint = LectorColors.Text) }
                    }
                }
            }
            Spacer(Modifier.height(96.dp))
        }
        Row(
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp)
                .pressable { anadir = true }.clip(SuaveShape(20.dp))
                .background(acento.copy(alpha = 0.28f)).padding(horizontal = 22.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Add, null, tint = LectorColors.Text)
            Spacer(Modifier.width(10.dp))
            LText("Añadir", LectorType.Section.copy(fontSize = 17.sp))
        }
    }

    if (anadir) DialogoAnadirRepo(ext) { anadir = false }
    borrar?.let { r ->
        DialogoAlerta(
            onDismissRequest = { borrar = null },
            title = { Text("¿Quitar «${r.nombre}»?") },
            text = { Text("Las extensiones ya instaladas se quedan; solo desaparece este listado.") },
            confirmButton = { TextButton(onClick = { ext.eliminarRepo(r.url); borrar = null }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { borrar = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun AccionTexto(texto: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(texto) }
}

@Composable
private fun DialogoAnadirRepo(ext: ExtManager, cerrar: () -> Unit) {
    // Listados conocidos (direcciones publicadas por sus autores). Salen solo los que aún no tienes.
    val sugeridos = remember(ext.repos) {
        listOf(
            "Keiyoushi" to "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json",
            "Suwayomi" to "https://raw.githubusercontent.com/suwayomi/tachiyomi-extension/repo/index.min.json",
            "Yūzōnō" to "https://github.com/yuzono/manga-repo/raw/repo/index.pb",
            "Cursed Yūzōnō" to "https://raw.githubusercontent.com/yuzono/cursed-manga-repo/repo/index.min.json",
            "Kavita" to "https://raw.githubusercontent.com/Kareadita/tach-extension/repo/index.min.json",
        ).filter { (_, u) -> ext.repos.none { ExtRepos.carpeta(it.url) == ExtRepos.carpeta(ExtRepos.normalizar(u) ?: u) } }
    }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var trabajando by remember { mutableStateOf(false) }
    DialogoAlerta(
        onDismissRequest = { if (!trabajando) cerrar() },
        title = { Text("Añadir listado de extensiones") },
        text = {
            Column {
                CampoTextoShiori(
                    value = url, onValueChange = { url = it; error = null }, singleLine = true,
                    enabled = !trabajando, isError = error != null,
                    label = { Text("Dirección URL del listado") },
                    supportingText = {
                        Text(error ?: "Acepta la dirección del índice, repo.json, un enlace de GitHub o usuario/repositorio")
                    },
                )
                if (sugeridos.isNotEmpty() && !trabajando) {
                    Spacer(Modifier.height(10.dp))
                    Text("Listados conocidos", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sugeridos.forEach { (nombre, u) -> ChipSel(nombre, url == u) { url = u; error = null } }
                    }
                }
                if (trabajando) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IndicadorCarga(Modifier.size(20.dp), strokeWidth = 2.dp, estado = null)
                        Spacer(Modifier.width(12.dp))
                        Text("Comprobando el listado…")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = url.isNotBlank() && !trabajando,
                onClick = {
                    trabajando = true
                    ext.anadirRepo(url) { e ->
                        trabajando = false
                        if (e == null) cerrar() else error = e
                    }
                }
            ) { Text("Añadir") }
        },
        dismissButton = { TextButton(enabled = !trabajando, onClick = cerrar) { Text("Cancelar") } },
    )
}

// ───────────────────── Detalle de una extensión ─────────────────────

@Composable
fun ExtDetalleScreen(ext: ExtManager, pkg: String, onWeb: (String, String) -> Unit = { _, _ -> }, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val e = ext.instaladas.firstOrNull { it.pkg == pkg }
    // Los ajustes abiertos van encima de la página, que sigue donde estaba.
    var ajustesDe by remember { mutableStateOf<ConfigurableSource?>(null) }
    val configurables = ext.configurables(pkg)
    if (e == null) {
        PaginaAjustes("Extensión", onBack) {
            LText("Esta extensión ya no está instalada.", LectorType.Body, Modifier.padding(24.dp), color = LectorColors.Muted)
        }
        return
    }
    // La página de artista  (ui/mochy/artist): el icono hace de banner desenfocado y de foto.
    val abrirInfo = {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${e.pkg}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Unit
    }
    // Las suyas de verdad (también las desactivadas); las del listado solo mientras no se sepan.
    val fuentes = remember(ext.fuentes, ext.disponibles, pkg) {
        ext.fuentes.filter { it.pkg == pkg }.map { FuenteInfo(it.id, it.nombre, it.lang, it.baseUrl, pkg) }
            .ifEmpty { ext.disponibles.firstOrNull { it.pkg == pkg }?.fuentes.orEmpty() }
    }
    val pr = ext.progreso[e.pkg]
    val problema = pr?.error ?: e.errorCarga ?: ext.erroresCarga[e.pkg]
    val borrarCookies = {
        val n = runCatching {
            val cm = android.webkit.CookieManager.getInstance()
            ext.fuentes.filter { it.pkg == e.pkg && it.baseUrl.startsWith("http") }.map { it.baseUrl }.distinct().sumOf { url ->
                val cs = cm.getCookie(url)?.split(';').orEmpty()
                cs.forEach { c -> cm.setCookie(url, c.substringBefore('=').trim() + "=; Max-Age=-1") }
                cs.size
            }.also { cm.flush() }
        }.getOrDefault(0)
        Avisos.mostrar(if (n == 0) "No había cookies" else plural(n, "cookie borrada", "cookies borradas"))
    }
    Box(Modifier.fillMaxSize()) {
    PaginaAjustes(
        e.nombre, onBack, sub = (if (e.lang == "all") "Extensión en varios idiomas" else "Extensión en " + nombreIdioma(e.lang).lowercase()) + ", versión ${e.versionName}" + if (e.nsfw) ", +18" else "",
        acciones = { Box(Modifier.size(42.dp).clip(CircleShape)) { IconoExt(e.pkg, null, Modifier.fillMaxSize()) } },
    ) {
        if (problema != null) LText(problema, LectorType.Label.copy(fontSize = 13.sp, lineHeight = 18.sp), Modifier.padding(start = MargenSeccion, end = MargenSeccion, bottom = 10.dp), color = LectorColors.Error, maxLines = 6)
        ListaFilas {
            val a = e.actualizacion
            when {
                pr?.fase == Fase.DESCARGANDO -> FilaSilencio(Trazos.Bajada, "Descargando", "${pr.porcentaje} %", null)
                pr?.fase == Fase.INSTALANDO -> FilaSilencio(Trazos.Bajada, "Instalando…", null, null)
                a != null -> FilaAjuste(Trazos.Bajada, if (pr != null) "Reintentar" else "Actualizar", "A la versión ${a.versionName}") { if (pr != null) ext.limpiarError(e.pkg); ext.instalar(a) }
            }
            FilaInterruptor(Trazos.Listo, "Confiar", null, e.confiable) { if (it) ext.confiar(e) else ext.dejarDeConfiar(e) }
            if (fuentes.isNotEmpty()) FilaInterruptor(Trazos.Enchufe, "Activada", null, fuentes.any { ext.activa(it.id) }) { ext.encenderExtension(e.pkg, fuentes.map { f -> f.id }, it) }
            FilaInterruptor(Trazos.Ojo, "Modo incógnito", "No se anota lo que lees aquí", ext.esIncognita(e.pkg)) { ext.alternarIncognita(e.pkg) }
            val web = fuentes.firstOrNull { it.baseUrl.startsWith("http") }
            if (web != null) FilaAjuste(Trazos.Globo, "Ver la web", web.baseUrl.substringAfter("://").trimEnd('/')) { onWeb(web.baseUrl, web.nombre) }
            FilaAjuste(Trazos.Galleta, "Borrar cookies") { borrarCookies() }
            if (configurables.size == 1) FilaAjuste(Trazos.Tuerca, "Ajustes") { ajustesDe = configurables.first() }
            FilaAjuste(Trazos.Info, "Información de la app", e.pkg) { abrirInfo() }
            // Código de la extensión (Komikku: «Abrir repositorio»). Para las de Keiyoushi se sabe la carpeta exacta.
            urlCodigo(e.pkg)?.let { codigo -> FilaAjuste(Trazos.Rama, "Ver el código", e.repoSigla?.let { "Del listado @$it" }) { abrirUrl(ctx, codigo) } }
            FilaAjuste(Trazos.Papelera, "Quitar la extensión", mal = true) { ext.desinstalar(e.pkg) }
        }
        if (fuentes.size > 1) {
            Row(verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f)) { TituloSeccion("Idiomas") }
                if (fuentes.any { !ext.activa(it.id) }) LText(
                    "Activar todos", EstiloDatos.copy(fontSize = 13.5.sp), color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(CircleShape).pressable { ext.activarTodas(fuentes.map { it.id }, true) }.padding(horizontal = MargenSeccion, vertical = 9.dp),
                )
            }
            ListaFilas {
                fuentes.forEach { f ->
                    val conf = configurables.firstOrNull { it.id == f.id }
                    FilaSilencio(null, nombreIdioma(f.lang).let { n -> if (fuentes.any { it !== f && it.lang == f.lang }) "${f.nombre}, $n" else n }, f.baseUrl.substringAfter("://").trimEnd('/').ifBlank { null }, null, final = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (f.baseUrl.startsWith("http")) GlifoCampo(Trazos.Globo, "Ver la web", { onWeb(f.baseUrl, f.nombre) }, Modifier.size(40.dp))
                            if (conf != null) GlifoCampo(Trazos.Tuerca, "Ajustes de ${f.nombre}", { ajustesDe = conf }, Modifier.size(40.dp))
                            Spacer(Modifier.width(4.dp))
                            Interruptor(ext.activa(f.id), { ext.activar(f.id, it) })
                        }
                    })
                }
            }
        }
        // La misma extensión en otros listados: se puede cambiar de uno a otro.
        val otras = ext.alternativas(e.pkg).filter { d -> e.firmas.none { it.equals(d.firma, true) } || d.versionCode != e.versionCode }
        if (otras.isNotEmpty()) {
            TituloSeccion("En otros listados")
            ListaFilas {
                otras.forEach { d ->
                    val misma = e.firmas.any { it.equals(d.firma, true) }
                    FilaAjuste(Trazos.Mover, "@${d.repoSigla}, versión ${d.versionName}", if (misma) "Se instala encima" else "Otra firma: primero se quita la actual") { ext.instalarDe(d) }
                }
            }
        }
    }
    CapaEncima(ajustesDe) { c ->
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) { AjustesFuenteScreen(ext, pkg, c, c.name) { ajustesDe = null } }
    }
    }
}

/** eu.kanade.tachiyomi.extension.es.olympusscanlation → carpeta del código en keiyoushi/extensions-source. */
private fun urlCodigo(pkg: String): String? {
    val partes = pkg.removePrefix("eu.kanade.tachiyomi.extension.").split('.')
    if (!pkg.startsWith("eu.kanade.tachiyomi.extension.") || partes.size != 2) return null
    return "https://github.com/keiyoushi/extensions-source/tree/main/src/${partes[0]}/${partes[1]}"
}

@Composable
private fun Dato(etiqueta: String, valor: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp)) {
        LText(etiqueta, LectorType.Label.copy(fontSize = 13.sp), Modifier.width(92.dp), color = LectorColors.Muted)
        LText(valor, LectorType.Body.copy(fontWeight = FontWeight.Bold), Modifier.weight(1f))
    }
}

// ───────────────────── Una fuente ─────────────────────

@Composable
fun FuenteDetalleScreen(
    ext: ExtManager, fuenteId: Long, onManga: (MangaFuente) -> Unit,
    // Género que se acaba de tocar en una ficha: se busca nada más abrir (y se avisa al terminar).
    generoBuscar: String? = null, alConsumirGenero: () -> Unit = {},
    // «Buscar en todas» del menú de mantener pulsado una portada (búsqueda global con el título).
    onBuscarGlobal: ((String) -> Unit)? = null,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val f = ext.fuente(fuenteId)
    val motor = Motor.actual
    LaunchedEffect(fuenteId) { f?.let { ext.marcarReciente(it.id) } }

    when {
        f == null -> PaginaAjustes("Fuente", onBack) {
            LText("No se encontró la fuente. Quizá se desinstaló la extensión.", LectorType.Body, Modifier.padding(24.dp), color = LectorColors.Muted)
        }
        motor == null -> PaginaAjustes(f.nombre, onBack) {
            Dato("Idioma", "${bandera(f.lang)} ${nombreIdioma(f.lang)}")
            if (f.baseUrl.isNotBlank()) Dato("Sitio", f.baseUrl)
            Divisor()
            if (f.baseUrl.isNotBlank()) {
                FilaAjuste(Trazos.Globo, "Abrir sitio web", "Se abre en tu navegador") { abrirUrl(ctx, f.baseUrl) }
            }
            LText(
                "Explorar los títulos de esta fuente dentro de la app necesita el motor de fuentes, que se conecta en el siguiente paso (mira HANDOFF.md).",
                LectorType.Label, Modifier.padding(24.dp), color = LectorColors.Muted
            )
        }
        else -> {
            val configurable = ext.configurables(f.pkg).firstOrNull { it.id == f.id }
            // Encima del catálogo, que sigue con su búsqueda y en su sitio; si se cambió algo, se vuelve a pedir.
            var ajustes by remember { mutableStateOf<ConfigurableSource?>(null) }
            var recargarPor by remember { mutableIntStateOf(0) }
            Box(Modifier.fillMaxSize()) {
                NavegarFuente(
                    f, motor, onManga, onBack, if (configurable != null) ({ ajustes = configurable }) else null,
                    generoInicial = generoBuscar, alConsumirGenero = alConsumirGenero, onBuscarGlobal = onBuscarGlobal, recargarPor = recargarPor,
                )
                CapaEncima(ajustes) { c ->
                    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
                        AjustesFuenteScreen(ext, f.pkg, c, f.nombre) { cambio -> ajustes = null; if (cambio) recargarPor++ }
                    }
                }
            }
        }
    }
}

/** Port de searchGenre de Komikku: marca el filtro con el nombre del género. Falso si la fuente no tiene ese filtro. */
private fun marcarGenero(filtros: FilterList, genero: String): Boolean {
    for (filtro in filtros) {
        if (filtro is Filter.Group<*>) {
            for (hijo in filtro.state) {
                if (hijo is Filter<*> && hijo.name.equals(genero, true)) {
                    when (hijo) {
                        is Filter.TriState -> hijo.state = Filter.TriState.STATE_INCLUDE
                        is Filter.CheckBox -> hijo.state = true
                        else -> {}
                    }
                    return true
                }
            }
        } else if (filtro is Filter.Select<*>) {
            val i = filtro.values.filterIsInstance<String>().indexOfFirst { it.equals(genero, true) }
            if (i != -1) {
                filtro.state = i
                return true
            }
        }
    }
    return false
}

@Composable
private fun NavegarFuente(
    f: FuenteUI, motor: MotorFuentes, onManga: (MangaFuente) -> Unit, onBack: () -> Unit,
    onAjustes: (() -> Unit)? = null,
    generoInicial: String? = null, alConsumirGenero: () -> Unit = {},
    onBuscarGlobal: ((String) -> Unit)? = null,
    /** Sube al cambiar los ajustes de la fuente: hay que pedir la lista otra vez. */
    recargarPor: Int = 0,
) {
    val scope = rememberCoroutineScope()
    val foco = LocalFocusManager.current
    val ctx = LocalContext.current
    val almacen = remember { com.example.lector.Almacen.obtener(ctx) }
    val ext = remember { ExtManager.obtener(ctx) }
    val enBiblioteca = remember(almacen.version) { almacen.clavesEnLinea() }
    val rejilla = rememberLazyGridState()
    var guardar by remember { mutableStateOf(false) }
    // WebView del sitio (como en Komikku): para pasar Cloudflare / captchas o iniciar sesión, y luego recargar.
    var webAbierta by rememberSaveable { mutableStateOf(false) }
    var modo by rememberSaveable { mutableStateOf(0) } // 0 populares, 1 recientes, 2 búsqueda, 3 al azar
    // «Al azar»: una página cualquiera de las populares, barajada; si la fuente no tiene tantas, la primera.
    var desdeAzar by rememberSaveable { mutableIntStateOf(1) }
    // El botón «Recientes» manda también sobre lo que quedó guardado de la última visita.
    remember { if (BusquedaPendiente.recientes) { BusquedaPendiente.recientes = false; modo = 1 } }
    var consulta by rememberSaveable { mutableStateOf("") }
    var enviada by rememberSaveable { mutableStateOf("") }
    val lista = remember { mutableStateListOf<MangaFuente>() }
    var pagina by remember { mutableStateOf(1) }
    var hay by remember { mutableStateOf(true) }
    var cargando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Filtros de la fuente (género, estado, orden…): los que se editan en el panel y los que usa la búsqueda actual.
    var filtros by remember { mutableStateOf<FilterList?>(null) }
    var aplicados by remember { mutableStateOf<FilterList?>(null) }
    var panel by remember { mutableStateOf(false) }
    var recarga by remember { mutableIntStateOf(0) }
    LaunchedEffect(f.id) { runCatching { motor.filtros(f) }.onSuccess { if (filtros == null) filtros = it } }
    // Un género tocado en la ficha: se marca en los filtros (o, si la fuente no lo tiene, se busca como texto).
    LaunchedEffect(generoInicial) {
        val g = generoInicial ?: return@LaunchedEffect
        val nuevos = runCatching { motor.filtros(f) }.getOrNull()
        val coincide = nuevos != null && marcarGenero(nuevos, g)
        if (nuevos != null) filtros = nuevos
        aplicados = nuevos
        consulta = if (coincide) "" else g
        enviada = if (coincide) "" else g
        modo = 2
        recarga++
        alConsumirGenero()
    }

    // Repite una búsqueda guardada con sus filtros (los de esa fuente, puestos como estaban al guardarla).
    fun aplicarGuardada(b: ExtManager.BusquedaGuardada) {
        scope.launch {
            val nuevos = b.filtros?.let { t -> runCatching { motor.filtros(f) }.getOrNull()?.let { FiltrosTexto.aplicar(it, t) } }
            if (nuevos != null) filtros = nuevos
            aplicados = nuevos
            consulta = b.consulta; enviada = b.consulta; modo = 2; recarga++
        }
    }
    // «Más reciente»: el orden de la fuente puesto en fecha/actualización; si no tiene, su sección de recientes.
    fun masReciente() {
        scope.launch {
            val nuevos = runCatching { motor.filtros(f) }.getOrNull()
            if (nuevos != null && FiltrosTexto.ponerMasReciente(nuevos)) {
                filtros = nuevos; aplicados = nuevos; enviada = consulta.trim(); modo = 2; recarga++
            } else modo = 1
        }
    }
    // Abierta desde un chip de Novedades: se aplica esa búsqueda guardada.
    LaunchedEffect(f.id) { BusquedaPendiente.guardada?.let { BusquedaPendiente.guardada = null; aplicarGuardada(it) } }

    suspend fun pedir(p: Int): PaginaMangas = when (modo) {
        0 -> motor.populares(f, p)
        1 -> motor.recientes(f, p)
        3 -> {
            val lejos = if (p == 1 && desdeAzar > 1) try { motor.populares(f, desdeAzar).takeIf { it.mangas.isNotEmpty() } }
                // Sin red, o frenada por la memoria, no es que falten páginas: que lo diga, sin pedir otra vez.
                catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: java.io.IOException) { throw e } catch (e: Throwable) { null } else null
            if (p == 1 && lejos == null) { EstadoListaFuente.topeAzar[f.id] = (desdeAzar - 1).coerceAtLeast(1); desdeAzar = 1 }
            val r = lejos ?: motor.populares(f, desdeAzar + p - 1)
            r.copy(mangas = r.mangas.shuffled())
        }
        else -> motor.buscar(f, enviada, p, aplicados)
    }

    // Al cambiar de modo, de búsqueda o de filtros se vuelve a empezar por la página 1.
    // Al volver de un manga (la pantalla se recrea) se recupera la lista ya cargada en vez de pedirla otra vez.
    val restaurada = remember {
        // Una lista vacía (se salió antes de que llegara, o falló) no se da por buena: se pide otra vez.
        EstadoListaFuente.ultimo[f.id]?.takeIf { it.modo == modo && it.enviada == enviada && it.lista.isNotEmpty() }?.also { e ->
            lista.addAll(e.lista); pagina = e.pagina; hay = e.hay; filtros = e.filtros; aplicados = e.aplicados; recarga = e.recarga
        } != null
    }
    var saltar by remember { mutableStateOf(restaurada) }
    DisposableEffect(f.id) {
        onDispose {
            EstadoListaFuente.ultimo[f.id] = EstadoListaFuente(modo, enviada, recarga, lista.toList(), pagina, hay, filtros, aplicados)
            CargadorExt.noConservar(f.pkg)
        }
    }
    LaunchedEffect(recargarPor) { if (recargarPor > 0) recarga++ }
    // Cada lista nueva es otra «vuelta»: una página de la anterior que llegue tarde se descarta.
    val vuelta = remember { intArrayOf(0) }
    LaunchedEffect(modo, enviada, recarga) {
        if (saltar) { saltar = false; return@LaunchedEffect }
        val v = ++vuelta[0]
        lista.clear(); pagina = 1; hay = true; error = null; cargando = true
        try {
            val r = pedir(1)
            lista.clear()
            lista.addAll(r.mangas.distinctBy { m -> m.url }); hay = r.haySiguiente
            // «Páginas por carga» de esta fuente: se piden las siguientes seguidas.
            repeat(ext.paginasPorCarga(f.id) - 1) {
                if (!hay) return@repeat
                val s2 = pedir(pagina + 1)
                val ya = lista.mapTo(HashSet()) { v -> v.url }
                lista.addAll(s2.mangas.filter { n -> ya.add(n.url) }); hay = s2.haySiguiente; pagina += 1
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // se cambió de pestaña o de búsqueda: no es un error
        } catch (e: Throwable) {
            error = mensajeFuente(e)
        } finally {
            if (v == vuelta[0]) cargando = false // la que se cancela al cambiar de lista no apaga la carga de la nueva
        }
    }
    var hojaVista by remember { mutableStateOf(false) }

    val acento = MaterialTheme.colorScheme.primary
    if (hojaVista) HojaVistaCatalogo(almacen, filtros != null, alFiltrosFuente = { hojaVista = false; panel = true }, ext = ext, fuenteId = f.id) { hojaVista = false }
    if (guardar) {
        var nombre by remember { mutableStateOf(enviada.ifBlank { "Filtros" }) }
        var enNovedades by remember { mutableStateOf(true) }
        DialogoAlerta(
            onDismissRequest = { guardar = false },
            title = { Text("Guardar búsqueda") },
            text = {
                Column {
                    CampoTextoShiori(nombre, { nombre = it }, label = { Text("Nombre") }, singleLine = true)
                    LText(if (aplicados != null) "Se guarda con los filtros puestos." else "Se guarda el texto buscado.", LectorType.Label, Modifier.padding(top = 8.dp), color = LectorColors.Muted)
                    FilaSwitch("Mostrar en Novedades", "Como una fila propia en Explorar → Novedades", enNovedades) { enNovedades = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (nombre.isNotBlank()) {
                        ext.guardarBusqueda(f.id, ExtManager.BusquedaGuardada(nombre.trim(), enviada, aplicados?.let { FiltrosTexto.guardar(it) }))
                        val k = "${f.id}\t${nombre.trim()}"
                        if (enNovedades != (k in ext.novedadesBusq)) ext.alternarNovedadBusqueda(f.id, nombre.trim())
                        Tacto.confirmar(); Avisos.mostrar(if (enNovedades) "Guardada y añadida a Novedades" else "Búsqueda guardada")
                    }
                    guardar = false
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { guardar = false }) { Text("Cancelar") } },
        )
    }
    if (panel) filtros?.let { lista0 ->
        PanelFiltros(
            lista0, onMasReciente = { panel = false; masReciente() },
            onReset = { scope.launch { runCatching { motor.filtros(f) }.getOrNull()?.let { filtros = it } } },
            onFiltrar = { aplicados = lista0; enviada = consulta.trim(); modo = 2; recarga++ },
            onCerrar = { panel = false },
        )
    }
    val vista = almacen.vistaExplorar
    val cabeceras = remember(f.id, recarga) { motor.cabeceras(f) }
    val degradadoPortada = remember {
        androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to Color.Transparent, 0.45f to Color(0x66000000), 1f to Color(0xF2000000),
        )
    }
    val enLista = vista == com.example.lector.VistaExplorar.LISTA
    // Filtro «en la biblioteca» y orden (sobre lo ya cargado; «orden de la fuente» = como lo da la fuente).
    // Escribir en el buscador recompone esta pantalla: que no vuelva a filtrar y ordenar todo lo cargado en cada letra.
    val visibles by remember(enBiblioteca, f.id) { derivedStateOf { val filtroBiblio = almacen.explorarEnBiblioteca; lista.filter { filtroBiblio.deja("${f.id}|${it.url}" in enBiblioteca) }.let { l ->
        when (almacen.explorarOrden) {
            1 -> l.sortedBy { it.titulo.lowercase() }.let { if (almacen.explorarDescendente) it.asReversed() else it }
            else -> if (almacen.explorarDescendente) l.reversed() else l
        }
    } } }
    suspend fun cargarMas() {
        if (cargando || !hay || lista.isEmpty()) return
        val v = vuelta[0]
        cargando = true
        try {
            repeat(ext.paginasPorCarga(f.id)) {
                if (!hay) return@repeat
                val r = pedir(pagina + 1)
                if (v != vuelta[0]) return
                // Las fuentes a veces repiten un manga (en la misma página o en la siguiente): se descarta,
                // porque dos elementos con la misma clave cierran la app.
                val ya = lista.mapTo(HashSet()) { x -> x.url }
                lista.addAll(r.mangas.filter { n -> ya.add(n.url) })
                hay = r.haySiguiente; pagina += 1
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // la pantalla se cerró a mitad: no es un error que haya que enseñar
        } catch (e: Throwable) {
            if (v == vuelta[0]) error = mensajeFuente(e)
        } finally {
            if (v == vuelta[0]) cargando = false
        }
    }
    // Desplazamiento infinito: al acercarse al final se pide la siguiente página.
    val cercaDelFinal by remember {
        derivedStateOf {
            val info = rejilla.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 7
        }
    }
    // Una sola corrutina que escucha y carga de una en una. (Antes se reiniciaba al cambiar «cargando» y cancelaba la
    // carga a medias: de ahí el «The coroutine scope left the composition» en rojo.)
    LaunchedEffect(Unit) {
        snapshotFlow { cercaDelFinal && !cargando && hay && error == null && lista.isNotEmpty() }
            .collect { listo ->
                // En una pantalla ancha una página puede no llenarla: se sigue hasta llenarla, con un tope por si un filtro lo esconde todo.
                var n = 0
                while (listo && n++ < 4 && cercaDelFinal && hay && error == null && lista.isNotEmpty()) {
                    cargarMas()
                    withFrameNanos { }; withFrameNanos { }
                }
            }
    }

    // Como en la muestra: título grande que pasa a la barra al bajar, el buscador, las píldoras y la cuadrícula de la Biblioteca.
    val umbral = with(LocalDensity.current) { 40.dp.toPx() }
    val plegado: () -> Float = { if (rejilla.firstVisibleItemIndex > 0) 1f else (rejilla.firstVisibleItemScrollOffset / umbral).coerceIn(0f, 1f) }
    var menu by remember { mutableStateOf(false) }
    // Menú de mantener pulsado  (ui/bitchord/HeldContextMenu.kt): la portada se levanta y la página se desenfoca.
    val fondoRetenido = remember { com.example.lector.ui.herramientas.HeldBackdrop() }
    var mangaRetenido by remember { mutableStateOf<MangaFuente?>(null) }
    var fotoRetenida by remember { mutableStateOf<com.example.lector.ui.herramientas.HeldItem?>(null) }
    fun soltar() { mangaRetenido = null; fotoRetenida = null }
    val buscarYa = { if (consulta.isNotBlank()) { foco.clearFocus(); enviada = consulta.trim(); modo = 2; recarga++ } }
    Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().heldBackdrop(fondoRetenido)) {
    Box(Modifier.fillMaxSize().fondoPantalla()) {
        LazyVerticalGrid(
            when {
                enLista -> GridCells.Fixed(1)
                almacen.explorarColumnas > 0 -> GridCells.Fixed(almacen.explorarColumnas)
                else -> GridCells.Adaptive(if (vista == com.example.lector.VistaExplorar.PORTADAS) 96.dp else 112.dp)
            },
            state = rejilla,
            contentPadding = PaddingValues(start = MargenLateral, end = MargenLateral, top = barraEstado.asPaddingValues().calculateTopPadding() + 60.dp, bottom = 40.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
            horizontalArrangement = Arrangement.spacedBy(HuecoTarjetas),
            verticalArrangement = Arrangement.spacedBy(if (enLista) 10.dp else if (vista == com.example.lector.VistaExplorar.CUADRICULA) 18.dp else HuecoTarjetas),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                Column {
                    LText(f.nombre, LectorType.Display, Modifier.padding(horizontal = 3.dp).graphicsLayer { alpha = 1f - plegado() }, maxLines = 2)
                    LText(nombreIdioma(f.lang), LectorType.Body.copy(fontSize = 15.sp, lineHeight = 20.sp), Modifier.padding(horizontal = 3.dp).padding(top = 3.dp, bottom = 14.dp), color = LectorColors.Muted)
                    CampoBusqueda(consulta, { consulta = it }, "Buscar en esta fuente", alBuscar = buscarYa)
                    Spacer(Modifier.height(10.dp))
                    FilaPildoras(listOf("Recientes", "Populares", "Al azar"), when (modo) { 1 -> 0; 0 -> 1; 3 -> 2; else -> -1 }, { i ->
                        when (i) {
                            0 -> modo = 1
                            1 -> modo = 0
                            else -> { desdeAzar = (1..(EstadoListaFuente.topeAzar[f.id] ?: 10)).random(); if (modo == 3) recarga++ else modo = 3 }
                        }
                    }, Modifier.sangrar(MargenLateral))
                    // Búsquedas guardadas (TachiyomiSY/Komikku): tocar = repetirla, mantener pulsado = borrarla.
                    val guardadas = ext.busquedas(f.id)
                    if (guardadas.isNotEmpty() || (modo == 2 && (enviada.isNotBlank() || aplicados != null))) {
                        Row(
                            Modifier.sangrar(MargenLateral).horizontalScroll(rememberScrollState()).padding(horizontal = MargenLateral).padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            guardadas.forEach { b ->
                                PildoraBusqueda(b.nombre, Trazos.Estrella, enviada == b.consulta && modo == 2, onLongClick = {
                                    ext.borrarBusqueda(f.id, b.nombre); Avisos.mostrar("Búsqueda «${b.nombre}» borrada")
                                }) { aplicarGuardada(b) }
                            }
                            if (modo == 2 && (enviada.isNotBlank() || aplicados != null)) PildoraBusqueda("Guardar búsqueda", Trazos.Mas, false) { guardar = true }
                        }
                    }
                }
            }
            error?.let {
                item(key = "error", span = { GridItemSpan(maxLineSpan) }, contentType = "card") {
                    TarjetaPerfil(Modifier.padding(top = 14.dp), tint = LectorColors.Error) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Warning, null, tint = LectorColors.Error, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(it, style = EstiloCuerpo, color = LectorColors.Error, maxLines = 4, modifier = Modifier.weight(1f))
                            }
                            if (f.baseUrl.isNotBlank()) {
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    BotonLeer("Abrir en WebView", icono = Icons.Rounded.ArrowForward, onClick = { webAbierta = true })
                                    AccionRedonda(Icons.Rounded.Refresh, "Reintentar", { error = null; recarga++ })
                                }
                            }
                        }
                    }
                }
            }
            // Mientras llega la primera página: esqueletos con la ola, que se revelan en las portadas reales.
            if (cargando && lista.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { BonesRejilla(filas = 4) }
            itemsIndexed(visibles, key = { _, m -> m.url }) { i, m ->
                val esta = "${f.id}|${m.url}" in enBiblioteca
                // Mantener pulsado = añadir o quitar de la biblioteca (como en Komikku).
                val foto = com.example.lector.ui.herramientas.rememberHeldPicture()
                val mod = Modifier.entrada(i, enLista = true).origenTransicion().press3D().pressable(onLongClick = {
                    if (Aspecto.accionDirecta) alternarEnBiblioteca(ctx, almacen, f, m)
                    else scope.launch { fotoRetenida = foto.capture(); mangaRetenido = m }
                }) { onManga(m) }.heldPicture(foto)
                if (enLista) Row(
                    mod.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // fila de pista : portada pequeña con FormaFila, título y subtítulo
                    ImagenRemota(m.portadaUrl, Modifier.width(46.dp).aspectRatio(2f / 3f).clip(FormaFila), cabeceras, fuenteId = f.id)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(m.titulo, style = EstiloFilaTitulo.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold), color = LectorColors.Text, maxLines = 2)
                        if (esta) {
                            Spacer(Modifier.height(6.dp))
                            EnBiblioteca()
                        }
                    }
                    Icon(Icons.Rounded.KeyboardArrowRight, null, tint = LectorColors.Muted)
                } else if (vista == com.example.lector.VistaExplorar.CUADRICULA) Column(mod) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.68f).sombraPortada()) {
                        ImagenRemota(m.portadaUrl, Modifier.fillMaxSize().clip(FormaPortada).alpha(if (esta) 0.55f else 1f), cabeceras, fuenteId = f.id)
                        Box(Modifier.matchParentSize().border(0.6.dp, Color.White.copy(alpha = 0.08f), FormaPortada))
                        if (esta) EnBiblioteca(Modifier.align(Alignment.TopStart).padding(7.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    LText(m.titulo, EstiloTarjeta, Modifier.padding(horizontal = 2.dp), maxLines = 2)
                } else Box(mod.fillMaxWidth().aspectRatio(2f / 3f).clip(FormaPortada)) {
                    // Compacta (título sobre la portada) o solo portadas.
                    ImagenRemota(m.portadaUrl, Modifier.fillMaxSize().alpha(if (esta) 0.55f else 1f), cabeceras, fuenteId = f.id)
                    if (vista == com.example.lector.VistaExplorar.COMPACTA) {
                        Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                .background(degradadoPortada)
                                .padding(start = 10.dp, end = 10.dp, top = 44.dp, bottom = 10.dp),
                        ) {
                            Text(
                                m.titulo, style = EstiloFilaTitulo.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
                                color = Color.White, maxLines = 2,
                            )
                        }
                    }
                    if (esta) EnBiblioteca(Modifier.align(Alignment.TopStart).padding(6.dp))
                }
            }
            item(key = "footer", span = { GridItemSpan(maxLineSpan) }, contentType = "footer") {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
                    when {
                        cargando && lista.isNotEmpty() -> IndicadorCarga(Modifier.size(32.dp), estado = null)
                        cargando -> {}
                        hay && lista.isNotEmpty() -> BotonLeer(
                            if (error != null) "Reintentar" else "Cargar más", icono = if (error != null) Icons.Rounded.Refresh else Icons.Rounded.Add,
                            onClick = {
                            error = null
                            scope.launch { cargarMas() }
                        })
                        !cargando && lista.isEmpty() && error == null -> Column(
                            Modifier.padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.size(96.dp).clip(SuaveShape(34.dp)).background(acento.copy(alpha = 0.16f)), Alignment.Center) {
                                Icon(Icons.Rounded.Search, null, tint = acento, modifier = Modifier.size(44.dp))
                            }
                            Spacer(Modifier.height(16.dp))
                            // Sin buscar nada, un catálogo vacío no es culpa de la búsqueda: casi siempre la web pide una verificación.
                            val vacioDeLaWeb = modo != 2
                            Text(if (vacioDeLaWeb) "La fuente no devolvió nada" else "Sin resultados", style = EstiloFilaTitulo.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = LectorColors.Text)
                            Text(
                                if (vacioDeLaWeb) "Puede que su web pida una verificación. Ábrela, pásala y vuelve." else "Prueba con otra búsqueda o quita filtros",
                                style = EstiloFilaSub, color = LectorColors.Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            if (vacioDeLaWeb && f.baseUrl.isNotBlank()) {
                                Spacer(Modifier.height(14.dp))
                                BotonLeer("Abrir en WebView", icono = Icons.Rounded.ArrowForward, onClick = { webAbierta = true })
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = plegado() }) {
            val fondo = LectorColors.Bg
            Box(Modifier.matchParentSize().drawBehind { drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(0f to fondo, 0.84f to fondo, 1f to fondo.copy(alpha = 0f))) })
            Box(Modifier.fillMaxWidth().bajoLaHora().height(56.dp), contentAlignment = Alignment.Center) {
                LText(f.nombre, LectorType.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, modifier = Modifier.padding(horizontal = 110.dp))
            }
        }
        Row(Modifier.fillMaxWidth().bajoLaHora().padding(horizontal = MargenLateral, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonAtras(onBack, Modifier.botonPieza())
            Spacer(Modifier.weight(1f))
            PastillaCabecera {
                if (filtros != null) BotonCabecera(Trazos.Embudo, "Filtros", aplicados != null) { panel = true }
                Box {
                    val activos = almacen.explorarEnBiblioteca != com.example.lector.Tri.IGNORAR || almacen.explorarOrden != 0 || almacen.explorarDescendente
                    BotonCabecera(Trazos.Tuerca, "Ajustes de la fuente", activos) { menu = true }
                    MenuShiori(menu, { menu = false }) {
                        @Composable fun op(t: String, icono: androidx.compose.ui.graphics.vector.ImageVector, puesta: Boolean = false, accion: () -> Unit) =
                            OpcionMenu({ Text(t) }, { menu = false; accion() }, icono = icono, elegida = puesta)
                        if (onAjustes != null) op("Ajustes de la extensión", Trazos.Tuerca) { onAjustes() }
                        op("Cómo se ve", Trazos.Cuadricula, activos) { hojaVista = true }
                        if (f.baseUrl.isNotBlank()) op("Ver la web", Trazos.Globo) { webAbierta = true }
                        val anclada = f.id.toString() in ext.fijadas
                        op("Anclar", Trazos.Estrella, anclada) { ext.alternarFijada(f.id); Avisos.mostrar(if (anclada) "Ya no está anclada" else "Anclada: va arriba en Explorar") }
                        // Incógnito de esta extensión (menú de la barra en Komikku).
                        val oculta = ext.esIncognita(f.pkg)
                        op("Modo incógnito", Trazos.OjoNo, oculta) {
                            ext.alternarIncognita(f.pkg)
                            Avisos.mostrar(if (oculta) "Incógnito desactivado" else "Incógnito: no se guarda el historial de esta extensión")
                        }
                    }
                }
            }
        }
    }
    }
    // Personalización → Estilo: hoja , menú elevado  o (Directo) ninguno.
    MenuMantener(item = mangaRetenido, held = fotoRetenida, hazeState = fondoRetenido, onDismiss = ::soltar,
        onPreviewClick = { m -> soltar(); onManga(m) }, titulo = { it.titulo }, subtitulo = { f.nombre },
    ) { m ->
        val esta = "${f.id}|${m.url}" in enBiblioteca
        com.example.lector.ui.herramientas.HeldMenuAction(
            if (esta) Icons.Rounded.Delete else Icons.Rounded.Add, if (esta) "Quitar de la biblioteca" else "Añadir a la biblioteca", destructive = esta,
        ) { soltar(); alternarEnBiblioteca(ctx, almacen, f, m) }
        com.example.lector.ui.herramientas.HeldMenuAction(Icons.Rounded.Info, "Abrir ficha") { soltar(); onManga(m) }
        if (onBuscarGlobal != null) com.example.lector.ui.herramientas.HeldMenuAction(Icons.Rounded.Search, "Buscar en todas") { soltar(); onBuscarGlobal(m.titulo) }
        com.example.lector.ui.herramientas.HeldMenuAction(Icons.Rounded.Share, "Compartir") {
            soltar()
            scope.launch { compartirTexto(ctx, motor.urlManga(f, m)?.let { "${m.titulo}\n$it" } ?: m.titulo) }
        }
    }
    CapaEncima(webAbierta && f.baseUrl.isNotBlank()) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
            WebViewScreen(f.baseUrl, f.nombre, motor.cabeceras(f)) {
                // Al volver se repite la carga: ya con las cookies que dejó el captcha.
                webAbierta = false; error = null; recarga++
            }
        }
    }
    }
}

/** Una búsqueda guardada del catálogo: píldora con su icono, como las demás. */
@Composable
private fun PildoraBusqueda(texto: String, icono: androidx.compose.ui.graphics.vector.ImageVector, elegida: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val tinta = if (elegida) LectorColors.Bg else LectorColors.Text
    Row(
        Modifier.pressable(onLongClick) { Tacto.tic(); onClick() }.height(38.dp).clip(CircleShape).background(if (elegida) LectorColors.Text else LectorColors.Card)
            .contorno(CircleShape).padding(start = 12.dp, end = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icono, null, tint = tinta, modifier = Modifier.size(16.dp))
        LText(texto, LectorType.Body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold), color = tinta, maxLines = 1)
    }
}

/** Ensancha un elemento de ancho completo de la rejilla por encima de su margen lateral (para filas que se desplazan de borde a borde). */
private fun Modifier.sangrar(margen: androidx.compose.ui.unit.Dp): Modifier = layout { medible, restricciones ->
    val px = margen.roundToPx()
    val ancho = restricciones.maxWidth + 2 * px
    val p = medible.measure(restricciones.copy(minWidth = ancho, maxWidth = ancho))
    layout(restricciones.maxWidth, p.height) { p.place(-px, 0) }
}

/** Hoja Filtro / Ordenar / Mostrar del catálogo de una fuente (los ajustes se guardan para todas las fuentes). */
@Composable
private fun HojaVistaCatalogo(almacen: com.example.lector.Almacen, hayFiltrosFuente: Boolean, alFiltrosFuente: () -> Unit, ext: ExtManager? = null, fuenteId: Long = 0, alCerrar: () -> Unit) {
    var pestana by remember { mutableIntStateOf(0) }
    HojaLector(alCerrar) {
        PestanasPildora(listOf("Filtro", "Ordenar", "Mostrar"), pestana, { pestana = it })
        Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
            when (pestana) {
                0 -> {
                    FilaTri("En la biblioteca", almacen.explorarEnBiblioteca) { almacen.explorarEnBiblioteca = it }
                    if (hayFiltrosFuente) {
                        Spacer(Modifier.height(8.dp))
                        FilaAjuste(Trazos.Embudo, "Filtros de la fuente", "Género, estado, orden… (los de la extensión)", onClick = alFiltrosFuente)
                    }
                }
                1 -> {
                    listOf("Orden de la fuente", "Título").forEachIndexed { i, n ->
                        FilaOrden(n, almacen.explorarOrden == i, !almacen.explorarDescendente) {
                            if (almacen.explorarOrden == i) almacen.explorarDescendente = !almacen.explorarDescendente
                            else { almacen.explorarOrden = i; almacen.explorarDescendente = false }
                        }
                    }
                    LText(
                        "Se ordena lo que ya se cargó. Para otro orden de la web usa «Filtros de la fuente».",
                        LectorType.Label, Modifier.padding(horizontal = 24.dp, vertical = 10.dp), color = LectorColors.Muted,
                    )
                }
                else -> {
                    TituloSeccion("Vista")
                    listOf(
                        com.example.lector.VistaExplorar.CUADRICULA to "Cuadrícula cómoda (título debajo)",
                        com.example.lector.VistaExplorar.COMPACTA to "Cuadrícula compacta (título sobre la portada)",
                        com.example.lector.VistaExplorar.PORTADAS to "Solo portadas",
                        com.example.lector.VistaExplorar.LISTA to "Lista",
                    ).forEach { (v, n) -> FilaRadio(n, almacen.vistaExplorar == v) { almacen.vistaExplorar = v } }
                    if (almacen.vistaExplorar != com.example.lector.VistaExplorar.LISTA) {
                        TituloSeccion("Columnas")
                        val cols = listOf(0, 2, 3, 4, 5, 6)
                        FilaChips(listOf("Auto", "2", "3", "4", "5", "6"), cols.indexOf(almacen.explorarColumnas).coerceAtLeast(0)) {
                            almacen.explorarColumnas = cols[it]
                        }
                    }
                    if (ext != null) {
                        TituloSeccion("Páginas por carga (esta fuente)")
                        val ops = listOf(1, 2, 3, 5, 10)
                        FilaChips(ops.map { "$it" }, ops.indexOf(ext.paginasPorCarga(fuenteId)).coerceAtLeast(0)) { ext.fijarPaginasPorCarga(fuenteId, ops[it]) }
                        LText("Cuántas páginas de la web se cargan de una vez. Más = más mangas por carga, pero más lento y más datos.", LectorType.Label, Modifier.padding(horizontal = 24.dp), color = LectorColors.Muted)
                    }
                }
            }
        }
    }
}


/** Lo último que mostraba la lista de cada fuente (en memoria): se recupera al volver de una ficha. */
private class EstadoListaFuente(
    val modo: Int, val enviada: String, val recarga: Int, val lista: List<MangaFuente>, val pagina: Int, val hay: Boolean,
    val filtros: FilterList?, val aplicados: FilterList?,
) {
    // Pocas: sus filtros sujetan el código de la extensión, que si no ya se habría soltado de la memoria.
    companion object {
        /** Hasta qué página se puede saltar en «Al azar» en cada fuente, cuando se supo que tiene menos de diez. */
        val topeAzar = HashMap<Long, Int>()
        val ultimo = object : LinkedHashMap<Long, EstadoListaFuente>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, EstadoListaFuente>?) = size > 8
        }
    }
}
