package com.example.lector.ui

import kotlin.math.roundToInt

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import com.example.lector.TareaCopia
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import android.webkit.CookieManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Almacen
import com.example.lector.Anilist
import com.example.lector.CopiaSeguridad
import com.example.lector.ModoTema
import com.example.lector.Paletas
import com.example.lector.Programador
import com.example.lector.Vista
import com.example.lector.VistaExplorar
import com.example.lector.colorDePaleta
import com.example.lector.ext.ExtManager
import com.example.lector.ext.bandera
import com.example.lector.ext.nombreIdioma
import com.example.lector.nombreVista
import com.example.lector.textoSobre
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Ajustes: la raíz de ajustes : cabecera con la marca de la app,
 * una línea fina y cada apartado como una burbuja (CategoryBubble). El buscador es el de las subpáginas  y,
 * al escribir, los apartados dejan paso a los ajustes que coinciden.
 */
@Composable
fun AjustesScreen(almacen: Almacen, onBack: () -> Unit, onRuta: (Ruta) -> Unit) {
    var q by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?" }
    val texto = q.trim()
    val hallados = remember(texto) {
        if (texto.isEmpty()) emptyList() else {
            val norm = { t: String -> java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "") }
            val qn = norm(texto)
            AJUSTES_BUSCABLES.filter { (t, d, r) ->
                norm(t).contains(qn) || norm(d).contains(qn) || APARTADOS_AJUSTES.firstOrNull { it.ruta == r }?.let { norm(it.titulo).contains(qn) } == true
            }
        }
    }
    PaginaSilencio("Ajustes", onBack) {
        Box(Modifier.padding(horizontal = MargenLateral, vertical = 6.dp)) { CampoBusqueda(q, { q = it }, "Buscar en ajustes") }
        if (texto.isNotEmpty()) {
            if (hallados.isEmpty()) LText("Ningún ajuste coincide con «$texto».", EstiloCuerpo, Modifier.padding(MargenLateral, 16.dp), color = LectorColors.Muted)
            if (hallados.isNotEmpty()) Column {
                ListaFilas {
                    hallados.forEach { (t, _, r) ->
                        val ap = APARTADOS_AJUSTES.firstOrNull { it.ruta == r }
                        FilaSilencio(ap?.icono ?: Icons.Rounded.Settings, t, ap?.titulo, { onRuta(r) })
                    }
                }
            }
            return@PaginaSilencio
        }
        Spacer(Modifier.height(6.dp))
        ListaFilas(Modifier.entrada(1)) {
            APARTADOS_AJUSTES.forEach { a -> FilaSilencio(a.icono, a.titulo, if (a.ruta == Ruta.AcercaDe) "Versión $version" else a.detalle, { onRuta(a.ruta) }) }
        }
    }
}

private class Apartado(val icono: androidx.compose.ui.graphics.vector.ImageVector, val titulo: String, val ruta: Ruta, val detalle: String? = null)

private val APARTADOS_AJUSTES = listOf(
    Apartado(Trazos.Paleta, "Aspecto", Ruta.Apariencia, "Tema, acento, portadas y animaciones"),
    Apartado(Trazos.Lista, "Biblioteca", Ruta.AjBiblioteca, "Categorías y capítulos nuevos"),
    Apartado(Trazos.Libro, "Visor", Ruta.AjVisor, "Modo, toques y color"),
    Apartado(Trazos.Bajar, "Descargas", Ruta.AjDescargas, "Wi‑Fi, espacio y borrado"),
    Apartado(Trazos.Recargar, "Seguimiento", Ruta.AjSeguimiento, "AniList y otros"),
    Apartado(Trazos.Lupa, "Explorar", Ruta.AjExplorar, "Listados y extensiones"),
    Apartado(Trazos.Caja, "Datos y almacenamiento", Ruta.Datos, "Copias y espacio"),
    Apartado(Trazos.Candado, "Seguridad y privacidad", Ruta.AjSeguridad, "Bloqueo y avisos"),
    Apartado(Trazos.Llave, "Avanzado", Ruta.AjAvanzado, "Red, batería y diagnóstico"),
    Apartado(Trazos.Info, "Acerca de", Ruta.AcercaDe),
)

/** Lo que se puede buscar en Ajustes: (título, palabras clave, apartado donde está). */
private val AJUSTES_BUSCABLES: List<Triple<String, String, Ruta>> = listOf(
    Triple("Tema", "claro oscuro día noche luz negro puro grafito sistema", Ruta.Apariencia),
    Triple("Color de acento", "color tema portada", Ruta.Apariencia),
    Triple("Animación al abrir", "hojear portada órbitas agujero negro arranque inicio", Ruta.Apariencia),
    Triple("Gestos de capítulos", "deslizar leído marcar descargar", Ruta.Apariencia),
    Triple("Redondeo de portadas", "esquinas portada", Ruta.Apariencia),
    Triple("Animaciones", "velocidad quitar animaciones movimiento", Ruta.Apariencia),
    Triple("Intensidad del vidrio", "vidrio transparencia cristal claro tintado", Ruta.Apariencia),
    Triple("Efecto luminoso", "luz brillo halo bordes", Ruta.Apariencia),
    Triple("Ahorro de batería", "animaciones batería haz brillo", Ruta.Apariencia),
    Triple("Vista de la biblioteca", "cuadrícula lista columnas portadas", Ruta.AjBiblioteca),
    Triple("Categorías", "categoría ordenar ocultas", Ruta.AjBiblioteca),
    Triple("Actualizar biblioteca", "actualizaciones automáticas novedades capítulos nuevos", Ruta.AjBiblioteca),
    Triple("Modo de lectura", "paginado tira webtoon continuo derecha izquierda vertical", Ruta.AjVisor),
    Triple("Zonas de toque", "tocar pasar página toque", Ruta.AjVisor),
    Triple("Zoom", "doble toque ampliar", Ruta.AjVisor),
    Triple("Filtros de color", "tinte sepia luz cálida brillo", Ruta.AjVisor),
    Triple("Precarga de páginas", "precargar páginas siguiente capítulo", Ruta.AjVisor),
    Triple("Teclas de volumen", "volumen pasar página", Ruta.AjVisor),
    Triple("Pasar de capítulo solo", "continuo transición siguiente capítulo", Ruta.AjVisor),
    Triple("Solo con Wi‑Fi", "wifi datos móviles descargas", Ruta.AjDescargas),
    Triple("Borrar al leer", "borrar descargas leídos", Ruta.AjDescargas),
    Triple("Descargar por adelantado", "descarga automática siguientes", Ruta.AjDescargas),
    Triple("AniList", "seguimiento sincronizar progreso", Ruta.AjSeguimiento),
    Triple("MyAnimeList, Kitsu y MangaUpdates", "mal kitsu mangaupdates seguimiento", Ruta.AjSeguimiento),
    Triple("Contenido +18", "nsfw adultos", Ruta.AjExplorar),
    Triple("Idiomas", "idioma lenguaje fuentes", Ruta.AjExplorar),
    Triple("Listados de extensiones", "repositorios repos extensiones", Ruta.AjExplorar),
    Triple("Copias de seguridad", "backup copia restaurar mihon komikku tachiyomi", Ruta.Datos),
    Triple("Carpeta de la app", "almacenamiento carpeta descargas ubicación", Ruta.Datos),
    Triple("Borrar cachés", "caché memoria espacio", Ruta.Datos),
    Triple("Bloqueo de la app", "huella bloqueo seguridad pin", Ruta.AjSeguridad),
    Triple("Modo incógnito", "incógnito historial privacidad", Ruta.AjSeguridad),
    Triple("Modo SFW", "sfw nsfw +18 adultos ocultar contenido", Ruta.AjSeguridad),
    Triple("Modo NSFW", "nsfw +18 adultos solo contenido", Ruta.AjSeguridad),
    Triple("Pantalla segura", "capturas pantalla segura", Ruta.AjSeguridad),
    Triple("DNS sobre HTTPS", "dns doh cloudflare google bloqueo red", Ruta.AjAvanzado),
    Triple("Cookies", "cookies webview borrar", Ruta.AjAvanzado),
    Triple("Batería", "batería optimización segundo plano", Ruta.AjAvanzado),
    Triple("Ahorro de datos", "datos móviles comprimir imágenes webp wsrv", Ruta.AjAvanzado),
    Triple("Agente de usuario", "user agent navegador chrome", Ruta.AjAvanzado),
    Triple("Diagnóstico de extensiones", "informe escanear extensiones que faltan", Ruta.AjAvanzado),
    Triple("Restablecer el modo de lectura de cada serie", "modo paginado tira serie", Ruta.AjAvanzado),
    Triple("Revocar la confianza en extensiones desconocidas", "confiar extensiones", Ruta.AjAvanzado),
    Triple("Borrar los datos de WebView", "navegador sesiones cloudflare", Ruta.AjAvanzado),
    Triple("Vaciar la caché de red", "caché internet", Ruta.AjAvanzado),
    Triple("Notificaciones", "avisos permiso canales", Ruta.AjAvanzado),
    Triple("Ocultar el contenido de las notificaciones", "avisos pantalla de bloqueo privacidad", Ruta.AjSeguridad),
    Triple("Copias en WebDAV", "nextcloud owncloud nas servidor subir nube copia", Ruta.Webdav),
    Triple("Copias automáticas", "backup copia diaria semanal carpeta de las copias", Ruta.Datos),
    Triple("Crear copia", "backup exportar json", Ruta.Datos),
    Triple("Restaurar copia", "backup importar json tachibk mihon komikku", Ruta.Datos),
    Triple("Exportar para Mihon / Komikku", "tachibk tachiyomi copia", Ruta.Datos),
    Triple("Exportar la lista de la biblioteca", "csv excel lista", Ruta.Datos),
    Triple("Limpiar datos de mangas que no tienes", "espacio fichas borrar", Ruta.Datos),
    Triple("Vaciar la caché de imágenes", "portadas espacio memoria", Ruta.Datos),
    Triple("Color de la portada", "acento ficha lector", Ruta.Apariencia),
    Triple("Portadas panorámicas", "apaisadas ancho historial novedades", Ruta.Apariencia),
    Triple("Categoría por defecto al añadir", "categoría añadir biblioteca", Ruta.AjBiblioteca),
    Triple("Revisión inteligente", "actualizar capítulos ritmo", Ruta.AjBiblioteca),
    Triple("Saltar los completados", "revisión actualizar terminados sin leer no empezados", Ruta.AjBiblioteca),
    Triple("Descargar los capítulos nuevos", "descarga automática", Ruta.AjDescargas),
    Triple("Fuentes a la vez", "descargas simultáneas paralelas", Ruta.AjDescargas),
    Triple("Cola de descargas", "pendientes pausar", Ruta.AjDescargas),
    Triple("Borrar todas las descargas", "espacio eliminar", Ruta.AjDescargas),
    Triple("Extensiones privadas", "instalar sin permisos", Ruta.AjExplorar),
    Triple("Instalar una extensión desde un archivo", "apk", Ruta.AjExplorar),
    Triple("Avisar de actualizaciones de extensiones", "notificación extensiones", Ruta.AjExplorar),
    Triple("Búsqueda global solo en fuentes ancladas", "buscar ancladas", Ruta.AjExplorar),
    Triple("Esconder lo que ya está en la biblioteca", "explorar catálogo", Ruta.AjExplorar),
    Triple("Versión y actualizaciones", "versión actualizar app novedades", Ruta.AcercaDe),
)



// ───────────────────── Apariencia ─────────────────────

private fun nombreTema(m: ModoTema) = when (m) {
    ModoTema.SISTEMA -> "Sistema"
    ModoTema.OSCURO_PURO -> "Negro"
    ModoTema.OSCURO -> "Grafito"
    ModoTema.CLARO -> "Día"
    ModoTema.NOCHE -> "Noche"
}

/** Aspecto: tema, acento, portadas, biblioteca, gestos y animaciones. Cada elección se ve en su muestra. */
@Composable
fun AparienciaScreen(almacen: Almacen, onBack: () -> Unit) {
    val opciones = Paletas.fijas.map { it.nombre to it.color } +
        if (Build.VERSION.SDK_INT >= 31) listOf(Paletas.SISTEMA to colorDePaleta(Paletas.SISTEMA)) else emptyList()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { GestosCapitulos.iniciar(ctx) }
    PaginaAjustes("Aspecto", onBack) {
        val temas = ModoTema.entries
        GrupoBotones(temas.map { nombreTema(it) }, temas.indexOf(almacen.modoTema), { almacen.modoTema = temas[it] }, Modifier.padding(horizontal = MargenLateral).padding(bottom = 9.dp))
        ListaFilas {
            FilaSwitch("Portadas panorámicas", null, Aspecto.panoramica) { Aspecto.elegirPanoramica(it) }
            if (almacen.vista == Vista.CUADRICULA_COMODA || almacen.vista == Vista.CUADRICULA_COMPACTA) FilaSwitch("Nombre debajo de la portada", null, almacen.vista == Vista.CUADRICULA_COMODA) { almacen.elegirVista(if (it) Vista.CUADRICULA_COMODA else Vista.CUADRICULA_COMPACTA) }
            FilaSwitch("Color de la portada en la ficha", "Y en el lector", almacen.colorPortada) { almacen.elegirColorPortada(it) }
            FilaSwitch("Efecto luminoso", "Bordes de luz en botones y progreso", Aspecto.luminoso) { Aspecto.elegirLuminoso(it) }
            FilaSwitch("Ahorro de batería", "Apaga los brillos que se repiten", Aspecto.ahorroFx) { Aspecto.elegirAhorroFx(it) }
        }
        ListaFilas(Modifier.padding(top = 4.dp)) {
            FilaAcento(opciones, almacen.paleta) { almacen.elegirPaleta(it) }
            FilaDeslizador(Trazos.Capas, "Intensidad del vidrio", "${(Aspecto.vidrio * 100).roundToInt()} %", Aspecto.vidrio, 0f..1f) { Aspecto.elegirVidrio(it) }
            FilaDeslizador(Trazos.Cuadro, "Redondeo de portadas", "${Aspecto.radioPortada.toInt()}", Aspecto.radioPortada, 0f..28f) { Aspecto.elegirRadioPortada(it.roundToInt().toFloat()) }
            val velocidades = VelocidadesAnimacion
            FilaElegir(
                Trazos.Rayo, "Movimiento y animaciones", listOf("Sin animaciones") + velocidades.map { textoVelocidad(it) },
                if (!MovimientoApp.activado) 0 else velocidades.indexOf(MovimientoApp.velocidad) + 1,
                if (!MovimientoApp.activado) "Ninguna" else if (MovimientoApp.velocidad == 1f) "Todas" else "Todas, a ${textoVelocidad(MovimientoApp.velocidad)}",
            ) { if (it == 0) MovimientoApp.elegirActivado(false) else { MovimientoApp.elegirActivado(true); MovimientoApp.elegirVelocidad(velocidades[it - 1]) } }
            FilaElegir(Trazos.Libro, "Animación al abrir", AnimArranque.entries.map { it.nombre }, Aspecto.arranque.ordinal) { Aspecto.elegir(AnimArranque.entries[it]); ArranqueRevelado.repetir++ }
            FilaAjuste(Trazos.Brillos, "Ver la animación") { ArranqueRevelado.repetir++ }
        }
        ListaFilas(Modifier.padding(top = 4.dp)) {
            FilaMantener()
            FilaGesto("Deslizar un capítulo a la derecha", GestosCapitulos.derecha) { GestosCapitulos.elegirDerecha(it) }
            FilaGesto("Deslizar un capítulo a la izquierda", GestosCapitulos.izquierda) { GestosCapitulos.elegirIzquierda(it) }
        }
    }
}

/** El color de acento: la fila enseña el elegido y el menú, una bola de cada uno. */
@Composable
private fun FilaAcento(opciones: List<Pair<String, Color>>, elegido: String, alElegir: (String) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    fun nombre(n: String) = if (n == Paletas.MONO) "Mono" else n
    Box {
        FilaSilencio(Trazos.Paleta, "Color de acento", nombre(elegido), { abierto = true })
        MenuShiori(abierto, { abierto = false }) {
            opciones.forEach { (n, c) ->
                DropdownAcento(nombre(n), c, n == elegido) { abierto = false; alElegir(n) }
            }
        }
    }
}

@Composable
private fun DropdownAcento(nombre: String, color: Color, elegido: Boolean, onClick: () -> Unit) =
    OpcionMenu({ Text(nombre) }, onClick, leadingIcon = { Box(Modifier.size(20.dp).clip(CircleShape).background(color).border(1.dp, LectorColors.Linea, CircleShape)) }, elegida = elegido)

/** Qué hace mantener pulsada una portada. */
@Composable
private fun FilaMantener() = FilaElegir(Trazos.Capas, "Mantener pulsada una portada", Aspecto.Mantener.entries.map { it.nombre }, Aspecto.mantener.ordinal) { Aspecto.elegir(Aspecto.Mantener.entries[it]) }

@Composable
private fun FilaGesto(titulo: String, actual: AccionGesto, alElegir: (AccionGesto) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box { FilaSilencio(actual.icono, titulo, actual.titulo, { abierto = true })
        MenuShiori(expanded = abierto, onDismissRequest = { abierto = false }) {
            AccionGesto.entries.forEach { a ->
                OpcionMenu(
                    text = { Text(a.titulo) }, leadingIcon = { Icon(a.icono, null, tint = a.color) },
                    onClick = { abierto = false; alElegir(a) },
                )
            }
        }
    }
}


// ───────────────────── Biblioteca y actualizaciones ─────────────────────

@Composable
fun AjBibliotecaScreen(almacen: Almacen, onBack: () -> Unit, onRuta: (Ruta) -> Unit) {
    val ctx = LocalContext.current
    fun reprogramar() = Programador.programar(ctx)
    LaunchedEffect(Unit) { GestosCapitulos.iniciar(ctx) }
    PaginaAjustes("Biblioteca", onBack) {
        val horas = listOf(0, 6, 12, 24, 48, 168)
        val cada = listOf("Solo a mano", "Cada 6 horas", "Cada 12 horas", "Cada día", "Cada 2 días", "Cada semana")
        val h = horas.indexOf(almacen.intervaloActualizacion).coerceAtLeast(0)
        ListaFilas {
            FilaSwitch("Buscar capítulos nuevos sola", cada[h], h > 0) {
                if (!it) almacen.intervaloAntes = almacen.intervaloActualizacion
                almacen.intervaloActualizacion = if (it) almacen.intervaloAntes.takeIf { n -> n > 0 } ?: 24 else 0; reprogramar()
            }
            if (h > 0) {
                FilaSwitch("Solo con Wi‑Fi", null, almacen.actSoloWifi) { almacen.actSoloWifi = it; reprogramar() }
                FilaSwitch("Solo cargando", null, almacen.actSoloCargando) { almacen.actSoloCargando = it; reprogramar() }
            }
            FilaSwitch("Revisión inteligente", "Solo los que esperan capítulo hoy", almacen.actInteligente) { almacen.actInteligente = it }
            FilaSwitch("Saltar los completados", null, almacen.actSaltarTerminados) { almacen.actSaltarTerminados = it }
            FilaSwitch("Saltar los que tienen capítulos sin leer", null, almacen.actSaltarSinLeer) { almacen.actSaltarSinLeer = it }
            FilaSwitch("Saltar los no empezados", null, almacen.actSaltarNoEmpezados) { almacen.actSaltarNoEmpezados = it }
            FilaSwitch("Marcar leído el capítulo repetido", null, almacen.marcarDuplicadosNuevos) { almacen.marcarDuplicadosNuevos = it }
        }
        ListaFilas(Modifier.padding(top = 4.dp)) {
            FilaElegir(Trazos.Reloj, "Cada cuánto se busca", cada, h) { almacen.intervaloActualizacion = horas[it]; reprogramar() }
            val opciones = listOf("" to "Preguntar siempre", "-" to "Ninguna, sin preguntar") + almacen.categorias().map { it.id to it.nombre }
            FilaElegir(Trazos.Marcador, "Categoría por defecto", opciones.map { it.second }, opciones.indexOfFirst { it.first == almacen.catDefecto }.coerceAtLeast(0)) { almacen.catDefecto = opciones[it].first }
            FilaCategoriasExcluidas(almacen, "Categorías que no se revisan", almacen.actCatExcluidas) { almacen.actCatExcluidas = it }
            FilaAjuste(Trazos.Lista, "Editar categorías") { onRuta(Ruta.Categorias) }
            FilaAjuste(Trazos.Cuadricula, "Cómo se ve", nombreVista(almacen.vista)) { onRuta(Ruta.VistaBiblioteca) }
            FilaGesto("Deslizar un capítulo a la derecha", GestosCapitulos.derecha) { GestosCapitulos.elegirDerecha(it) }
            FilaGesto("Deslizar un capítulo a la izquierda", GestosCapitulos.izquierda) { GestosCapitulos.elegirIzquierda(it) }
            FilaMantener()
        }
        NotaAjuste("Android puede retrasar las revisiones para ahorrar batería.")
    }
}

// ───────────────────── Descargas ─────────────────────

@Composable
fun AjDescargasScreen(almacen: Almacen, onBack: () -> Unit, onRuta: (Ruta) -> Unit) {
    val ctx = LocalContext.current
    var confirmar by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    // Mide cada archivo de la carpeta: fuera del hilo principal, y no más de una vez seguida mientras bajan capítulos.
    val espacio by produceState<String?>(null, version, almacen.version) {
        if (value != null) kotlinx.coroutines.delay(300)
        value = withContext(Dispatchers.IO) { Formatter.formatShortFileSize(ctx, almacen.bytesDescargas()) }
    }
    PaginaAjustes("Descargas", onBack) {
        ListaFilas {
            FilaSwitch("Solo con Wi‑Fi", null, almacen.descSoloWifi) {
                almacen.descSoloWifi = it
                com.example.lector.Descargas.arrancar(ctx, reiniciar = true) // la cola en marcha pasa ya a la nueva condición
            }
            FilaSwitch("Descargar los capítulos nuevos", null, almacen.descargarNuevos) { almacen.descargarNuevos = it }
            FilaSwitch("Borrar al terminar de leer", null, almacen.borrarAlLeer) { almacen.borrarAlLeer = it }
            FilaSwitch("Borrar al marcar como leído", null, almacen.borrarAlMarcar) { almacen.borrarAlMarcar = it }
            if (almacen.borrarAlLeer || almacen.borrarAlMarcar) FilaSwitch("Borrar también los que tienen marcador", null, almacen.borrarMarcados) { almacen.borrarMarcados = it }
        }
        ListaFilas(Modifier.padding(top = 4.dp)) {
            val opciones = listOf(0, 1, 2, 3, 5, 10)
            FilaElegir(Trazos.Bajada, "Descargar por adelantado", opciones.map { if (it == 0) "No" else plural(it, "capítulo", "capítulos") }, opciones.indexOf(almacen.descargarAdelante).coerceAtLeast(0)) { almacen.descargarAdelante = opciones[it] }
            FilaCategoriasExcluidas(almacen, "Categorías que no se descargan solas", almacen.descCatExcluidas) { almacen.descCatExcluidas = it }
            FilaElegir(Trazos.Capas, "Fuentes a la vez", listOf("1", "2", "3", "4"), (almacen.descParalelas - 1).coerceIn(0, 3)) { almacen.descParalelas = it + 1 }
            FilaAjuste(Trazos.Bajar, "Cola de descargas", com.example.lector.Descargas.let { d -> plural(d.pendientes, "pendiente", "pendientes") + if (d.fallidas > 0) ", ${d.fallidas} con error" else "" }) { onRuta(Ruta.Descargas) }
            FilaAjuste(Trazos.Papelera, "Borrar todas las descargas", espacio ?: "Calculando…", mal = true) { confirmar = true }
        }
    }
    if (confirmar) DialogoBorrarDescargas(almacen, { confirmar = false }) { version++ }
}

@Composable
private fun DialogoBorrarDescargas(almacen: Almacen, alCerrar: () -> Unit, alBorrar: () -> Unit) = DialogoAlerta(
    onDismissRequest = alCerrar,
    title = { Text("¿Borrar todas las descargas?") },
    text = { Text("Se borran los capítulos descargados. Podrás seguir leyéndolos en línea.") },
    confirmButton = {
        TextButton(onClick = {
            alCerrar()
            kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { // aparte de la pantalla: salir de aquí no lo deja a medias
                withContext(Dispatchers.IO) { almacen.borrarTodasLasDescargas() }
                com.example.lector.Descargas.version.value++
                alBorrar()
                Avisos.mostrar("Descargas borradas")
            }
        }) { Text("Borrar") }
    },
    dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
)

// ───────────────────── Seguimiento ─────────────────────

@Composable
fun AjSeguimientoScreen(almacen: Almacen, onBack: () -> Unit) {
    val contexto = LocalContext.current
    var clientId by remember { mutableStateOf(almacen.anilistClientId) }
    var anilist by remember { mutableStateOf(false) }
    PaginaAjustes("Seguimiento", onBack) {
        ListaFilas {
            FilaSwitch("Subir el progreso al marcar como leído", null, almacen.segAlMarcar) { almacen.segAlMarcar = it }
            FilaSwitch("Traer el progreso al abrir la ficha", null, almacen.segTraerAlAbrir) { almacen.segTraerAlAbrir = it }
        }
        CuentasSeguimiento(Modifier.padding(top = 4.dp)) {
            val con = almacen.anilistToken != null
            FilaCuenta("AniList", if (con) "Conectado como ${almacen.anilistUsuario ?: "…"}" else "Sin conectar", con) { anilist = true }
        }
        NotaAjuste("Para vincular una serie, toca «Seguimiento» en su ficha.")
    }
    if (anilist) {
        if (almacen.anilistToken != null) DialogoAlerta(
            onDismissRequest = { anilist = false },
            title = { Text("AniList") },
            text = { Text("Conectado como ${almacen.anilistUsuario ?: "…"}. Los mangas en línea suben el progreso al terminar cada capítulo, y los cómics, al llegar a la última página.") },
            confirmButton = { TextButton(onClick = { almacen.cerrarSesionAnilist(); anilist = false }) { Text("Cerrar sesión") } },
            dismissButton = { TextButton(onClick = { anilist = false }) { Text("Volver") } },
        ) else DialogoShiori(
            "Conectar AniList", { anilist = false },
            aceptar = "Iniciar sesión" to {
                if (clientId.isEmpty()) Avisos.mostrar("Pega tu Client ID de AniList") else {
                    almacen.guardarClientId(clientId)
                    runCatching { Anilist.marcarLogin(contexto); contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Anilist.urlDeLogin(clientId)))) }
                    anilist = false
                }
            },
        ) {
            LText(
                "En anilist.co, Settings, Developer, crea una aplicación con la redirección «lector://anilist» y pega aquí su Client ID.",
                LectorType.Label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = LectorColors.Muted,
            )
            CampoTextoShiori(clientId, { clientId = it.filter { c -> c.isDigit() } }, Modifier.fillMaxWidth().padding(horizontal = 10.dp), placeholder = { Text("Client ID") }, singleLine = true)
        }
    }
}

// ───────────────────── Explorar ─────────────────────

@Composable
fun AjExplorarScreen(almacen: Almacen, ext: ExtManager, onBack: () -> Unit, onRuta: (Ruta) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var idiomas by remember { mutableStateOf(false) }
    var revisando by remember { mutableStateOf(false) }
    val elegirApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val error = withContext(Dispatchers.IO) {
                val tmp = java.io.File(java.io.File(ctx.cacheDir, "ext").apply { mkdirs() }, "archivo.apk")
                runCatching {
                    ctx.contentResolver.openInputStream(uri)!!.use { e -> tmp.outputStream().use { e.copyTo(it) } }
                    ext.instalarPrivadaDe(tmp)
                }.getOrElse { it.message ?: "No se pudo leer el archivo" }.also { tmp.delete() }
            }
            Avisos.mostrar(error ?: "Extensión instalada. Si no aparece en Fuentes, pulsa «Confiar» en Extensiones")
        }
    }
    PaginaAjustes("Explorar", onBack) {
        ListaFilas {
            FilaSwitch("Avisar de extensiones nuevas", null, almacen.revisarExtensiones) { almacen.revisarExtensiones = it; Programador.programar(ctx) }
            FilaSwitch("Extensiones privadas", "Sin instalarlas en Android", ext.extPrivadas) { ext.cambiarExtPrivadas(it) }
            FilaSwitch("Buscar solo en las ancladas", null, almacen.globalSoloAncladas) { almacen.globalSoloAncladas = it }
            FilaSwitch("Esconder lo que ya tienes", null, almacen.explorarEnBiblioteca == com.example.lector.Tri.EXCLUIR) {
                almacen.explorarEnBiblioteca = if (it) com.example.lector.Tri.EXCLUIR else com.example.lector.Tri.IGNORAR
            }
            FilaSwitch("Mostrar contenido +18", null, ext.mostrarNsfw) { ext.alternarNsfw() }
        }
        ListaFilas(Modifier.padding(top = 4.dp)) {
            FilaAjuste(Trazos.Enchufe, "Listados de extensiones", plural(ext.repos.size, "listado", "listados")) { onRuta(Ruta.ListadosExt) }
            FilaAjuste(Trazos.Bajada, "Instalar desde un archivo") { elegirApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) }
            FilaAjuste(Trazos.Otra, if (revisando) "Revisando…" else "Buscar actualizaciones ahora") {
                if (!revisando) {
                    revisando = true
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { ext.actualizarListaAhora() } }
                        val n = ext.conActualizacion().size
                        Avisos.mostrar(if (n == 0) "Todas las extensiones están al día" else plural(n, "extensión con actualización", "extensiones con actualización"))
                        revisando = false
                    }
                }
            }
            FilaAjuste(Trazos.Idiomas, "Idiomas", resumenIdiomas(ext.idiomas)) { idiomas = true }
            FilaElegir(Trazos.Cuadricula, "Cómo se ve una fuente", listOf("Cuadrícula", "Lista", "Compacta", "Solo portadas"), almacen.vistaExplorar.ordinal) { almacen.vistaExplorar = VistaExplorar.entries[it] }
        }
    }
    if (idiomas) {
        val todos = (ext.disponibles.map { it.lang } + ext.instaladas.map { it.lang } + ext.idiomas + "all")
            .filter { it.isNotBlank() }.distinct().sortedBy { nombreIdioma(it) }
        DialogoAlerta(
            onDismissRequest = { idiomas = false },
            title = { Text("Idiomas") },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    todos.forEach { l ->
                        Row(Modifier.fillMaxWidth().pressable { ext.alternarIdioma(l) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            CasillaShiori(checked = l in ext.idiomas, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                            Text("${bandera(l)}  ${nombreIdioma(l)}")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { idiomas = false }) { Text("Listo") } },
            dismissButton = { TextButton(onClick = { ext.activarTodosIdiomas() }) { Text("Todos") } },
        )
    }
}

// ───────────────────── Datos y almacenamiento ─────────────────────

/** Cuánto ocupa Shiori, por partes: descargas, caché y lo demás. Se mide fuera del hilo principal. */
@Composable
private fun rememberEspacio(almacen: com.example.lector.Almacen, version: Int): State<LongArray?> {
    val ctx = LocalContext.current
    return produceState<LongArray?>(null, almacen.version, version) {
        value = withContext(Dispatchers.IO) {
            fun tam(f: java.io.File?): Long = f?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
            val bases = tam(ctx.getDatabasePath("x").parentFile) + tam(java.io.File(ctx.filesDir.parentFile, "shared_prefs"))
            // Sin las descargas (si están en la carpeta de fábrica), que ya se cuentan aparte.
            val otros = (tam(ctx.filesDir) - tam(java.io.File(ctx.filesDir, "descargas"))).coerceAtLeast(0L)
            longArrayOf(almacen.bytesDescargas(), tam(ctx.cacheDir), bases + otros)
        }
    }
}

/** Una fila que lanza una [TareaCopia]: mientras corre la suya ([tarea] = su título), enseña el avance. Aparte, para no repintar la página. */
@Composable
private fun FilaTareaCopia(icono: androidx.compose.ui.graphics.vector.ImageVector, titulo: String, detalle: String?, tarea: String, onClick: () -> Unit) {
    val e = TareaCopia.estado?.takeIf { it.titulo == tarea }
    FilaAjuste(icono, titulo, if (e == null) detalle else "${e.detalle}, ${(e.fraccion * 100).toInt()} %", onClick = onClick)
}

@Composable
fun DatosScreen(almacen: Almacen, alRecargar: () -> Unit, onWebdav: () -> Unit, onBack: () -> Unit) {
    val contexto = LocalContext.current
    val scope = rememberCoroutineScope()
    var resultado by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }

    // Carpeta de la app (descargas y copias), como «Ubicación de almacenamiento» de Komikku.
    val rutaCarpeta = remember(TareaCopia.terminadas) { com.example.lector.CarpetaApp.ruta(contexto) }

    // Crear, restaurar y mover van en segundo plano con avance (píldora arriba + notificación) e informe al terminar.
    fun ocupado() = Avisos.mostrar("Ya hay una copia en marcha: espera a que termine")
    fun usarCarpeta(ruta: String?) {
        if (!TareaCopia.lanzar(contexto, "Moviendo descargas") {
                val (movidas, faltan) = com.example.lector.CarpetaApp.cambiar(contexto, ruta) { i, n -> paso(i / n.toFloat(), "Descarga ${i + 1} de $n") }
                TareaCopia.Informe(
                    "Carpeta de la app",
                    bien = listOf(if (movidas > 0) "Carpeta lista: " + plural(movidas, "descarga movida", "descargas movidas") else "Carpeta lista"),
                    avisos = if (faltan > 0) listOf(plural(faltan, "descarga no se pudo mover", "descargas no se pudieron mover") + ": se intentará otra vez al volver a abrir la app") else emptyList(),
                )
            }
        ) ocupado()
    }
    val elegirCarpetaApp = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) com.example.lector.CarpetaApp.rutaDeArbol(uri)?.let { usarCarpeta(it) } ?: Avisos.mostrar("Elige una carpeta de la memoria del celular")
    }
    val crear = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && !TareaCopia.lanzar(contexto, "Creando copia") {
                val (texto, informe) = CopiaSeguridad.crearConInforme(contexto, this)
                contexto.contentResolver.openOutputStream(uri)?.use { it.write(texto.toByteArray(Charsets.UTF_8)) } ?: error("No se pudo escribir el archivo")
                informe
            }
        ) ocupado()
    }
    val restaurar = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !TareaCopia.lanzar(contexto, "Restaurando copia") {
                paso(0.02f, "Abriendo el archivo…")
                val bytes = contexto.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("No se pudo leer el archivo")
                if (com.example.lector.Tachibk.esTachibk(bytes)) {
                    // Copia de Mihon / Komikku / TachiyomiSY / J2K (.tachibk o .proto.gz).
                    com.example.lector.Tachibk.restaurar(contexto, bytes, this)
                } else {
                    val texto = com.example.lector.Tachibk.descomprimirSiHace(bytes).toString(Charsets.UTF_8)
                    runCatching { CopiaSeguridad.restaurarConInforme(contexto, texto, this) }
                        .getOrElse { throw IllegalStateException("El archivo no es una copia válida (${it.message ?: it.javaClass.simpleName})") }
                }
            }
        ) ocupado()
    }
    // Copia en el formato de Mihon / Komikku (.tachibk): para pasar la biblioteca a esas apps.
    val crearCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val ext = com.example.lector.ext.ExtManager.obtener(contexto)
                    val texto = almacen.bibliotecaCsv { id -> ext.nombreDe(id) }
                    contexto.contentResolver.openOutputStream(uri)!!.use { it.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())); it.write(texto.toByteArray()) }
                }.isSuccess
            }
            Avisos.mostrar(if (ok) "Lista exportada" else "No se pudo exportar")
        }
    }
    val crearTachibk = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null && !TareaCopia.lanzar(contexto, "Creando copia .tachibk") {
                val informe = contexto.contentResolver.openOutputStream(uri)?.use { com.example.lector.Tachibk.crear(contexto, it, this) }
                    ?: error("No se pudo escribir el archivo")
                informe.copy(bien = informe.bien + "Restáurala en Mihon, Komikku o TachiyomiSY (Ajustes → Copia de seguridad → Restaurar)")
            }
        ) ocupado()
    }
    val elegirCarpeta = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                contexto.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            almacen.copiaCarpeta = uri.toString(); almacen.copiaError = ""
        }
    }

    val tamImagenes by produceState<String?>(null, version) {
        value = withContext(Dispatchers.IO) { Formatter.formatShortFileSize(contexto, Imagenes.tamanoDisco()) }
    }
    val espacio by rememberEspacio(almacen, version)
    fun ocupa(b: Long) = Formatter.formatShortFileSize(contexto, b)
    var borrarDescargas by remember { mutableStateOf(false) }
    val permiso = com.example.lector.CarpetaApp.hayPermiso(contexto)
    PaginaAjustes("Datos", onBack, sub = espacio?.let { ocupa(it.sum()) + " en el celular" } ?: "Calculando…") {
        val acento = androidx.compose.material3.MaterialTheme.colorScheme.primary
        val e = espacio ?: longArrayOf(0L, 0L, 1L)
        Column(Modifier.padding(horizontal = MargenLateral + 3.dp).padding(bottom = 14.dp)) {
            BarraSegmentada(listOf(e[0].toFloat() to acento, e[1].toFloat() to androidx.compose.ui.graphics.lerp(LectorColors.CardHigh, acento, 0.45f), e[2].toFloat() to LectorColors.CardHigh), alto = 9.dp)
            if (espacio != null) LText("Descargas ${ocupa(e[0])}, caché ${ocupa(e[1])}, datos ${ocupa(e[2])}", LectorType.Label.copy(fontSize = 13.sp), Modifier.padding(top = 8.dp), color = LectorColors.Muted)
        }
        val dias = listOf(0, 1, 2, 3, 7)
        ListaFilas {
            FilaTareaCopia(Trazos.Subida, "Crear copia", null, "Creando copia") { crear.launch(CopiaSeguridad.nombreArchivo()) }
            FilaTareaCopia(Trazos.Bajada, "Restaurar copia", null, "Restaurando copia") { restaurar.launch(arrayOf("*/*")) }
            FilaElegir(Trazos.Reloj, "Copias automáticas", listOf("No", "Cada día", "Cada 2 días", "Cada 3 días", "Cada semana"), dias.indexOf(almacen.copiaAutoDias).coerceAtLeast(0)) { almacen.copiaAutoDias = dias[it]; Programador.programar(contexto) }
            if (almacen.copiaAutoDias > 0) {
                FilaAjuste(
                    Trazos.Carpeta, "Carpeta de las copias",
                    when {
                        almacen.copiaCarpeta.isNotBlank() && almacen.copiaError.isNotBlank() -> "No se pudo guardar en tu carpeta: tócala para elegirla otra vez"
                        almacen.copiaError.isNotBlank() -> "No se pudo guardar la última copia: ${almacen.copiaError}"
                        almacen.copiaCarpeta.isNotBlank() -> "Una carpeta que elegiste"
                        else -> if (rutaCarpeta != null) "En la carpeta de la app" else "Dentro de la app"
                    },
                ) { elegirCarpeta.launch(null) }
                if (almacen.copiaCarpeta.isNotBlank()) FilaAjuste(Trazos.Deshacer, "Volver a la carpeta de la app", "Para las copias nuevas") { almacen.copiaCarpeta = ""; almacen.copiaError = "" }
                val maximos = listOf(2, 5, 10, 20)
                FilaElegir(Trazos.Capas, "Copias que se guardan", maximos.map { "$it" }, maximos.indexOf(almacen.copiasMax).let { if (it < 0) 1 else it }) { almacen.copiasMax = maximos[it] }
            }
            FilaTareaCopia(Trazos.Listo, "Hacer una copia ahora", if (almacen.ultimaCopia > 0) "Última automática: ${hace(almacen.ultimaCopia)}" else null, "Haciendo la copia") {
                if (!TareaCopia.lanzar(contexto, "Haciendo la copia") {
                        paso(0.2f, "Reuniendo la biblioteca…")
                        val donde = CopiaSeguridad.guardarAutomatica(contexto)
                        TareaCopia.Informe(
                            "Copia de seguridad", listOf("Copia guardada en $donde"),
                            avisos = if (almacen.copiaError.isBlank()) emptyList() else listOf("No se pudo guardar en la carpeta que elegiste (${almacen.copiaError}): elígela otra vez en «Carpeta de las copias»"),
                        )
                    }
                ) ocupado()
            }
            FilaAjuste(
                Trazos.Nube, "Copias en WebDAV",
                com.example.lector.herramientas.WebDavAjustes(contexto).let { w -> if (w.configurado) com.example.lector.herramientas.WebDavClient.hostOf(w.url) + (if (w.autoSubir) ", sube las automáticas" else "") else null },
            ) { onWebdav() }
            FilaTareaCopia(Trazos.Compartir, "Exportar para Mihon o Komikku", null, "Creando copia .tachibk") { crearTachibk.launch(com.example.lector.Tachibk.nombreArchivo()) }
            FilaAjuste(Trazos.Archivo, "Exportar la lista de la biblioteca") { crearCsv.launch("biblioteca-shiori.csv") }
            FilaAjuste(
                Trazos.Carpeta, "Carpeta de la app",
                when {
                    rutaCarpeta == null -> null
                    !permiso -> "Falta el permiso de acceso a archivos: toca para darlo"
                    else -> rutaCarpeta
                },
            ) {
                if (!com.example.lector.CarpetaApp.hayPermiso(contexto)) {
                    Avisos.mostrar("Activa «Permitir acceso para gestionar todos los archivos» y vuelve")
                    com.example.lector.CarpetaApp.pedirPermiso(contexto)
                } else elegirCarpetaApp.launch(null)
            }
            if (rutaCarpeta != null && permiso) FilaAjuste(Trazos.Deshacer, "Volver a la carpeta de fábrica", "Trae las descargas dentro de la app") { usarCarpeta(null) }
            FilaAjuste(Trazos.Caja, "Vaciar caché", tamImagenes ?: "Calculando…") {
                scope.launch {
                    withContext(Dispatchers.IO) { Imagenes.vaciar() }
                    CacheVisor.vaciar()
                    version++
                    Avisos.mostrar("Caché vaciada")
                }
            }
            FilaAjuste(Trazos.Papelera, "Borrar todas las descargas", espacio?.let { ocupa(it[0]) }, mal = true) { borrarDescargas = true }
            FilaAjuste(Trazos.Papelera, "Limpiar datos de mangas que no tienes", mal = true) {
                scope.launch {
                    val n = withContext(Dispatchers.IO) { almacen.limpiarHuerfanos() }
                    Avisos.mostrar(if (n == 0) "No había nada que limpiar" else plural(n, "archivo borrado", "archivos borrados"))
                }
            }
        }
        NotaAjuste("La copia guarda biblioteca, progreso, historial, marcas, notas, seguimientos, portadas, listados, búsquedas y ajustes. No incluye los archivos de los cómics, las descargas ni tus contraseñas.")
    }
    if (borrarDescargas) DialogoBorrarDescargas(almacen, { borrarDescargas = false }) { version++ }
    resultado?.let {
        DialogoAlerta(
            onDismissRequest = { resultado = null },
            title = { Text("Copia de seguridad") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { resultado = null }) { Text("Aceptar") } },
        )
    }
}

// ───────────────────── Seguridad y privacidad ─────────────────────

@Composable
fun AjSeguridadScreen(almacen: Almacen, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val seguro = remember { (ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure == true }
    PaginaAjustes("Seguridad y privacidad", onBack) {
        val modoC = com.example.lector.ModoContenido.modo
        ListaFilas {
            FilaSwitch("Bloquear la app", if (seguro) "Con el bloqueo del celular" else "Primero pon un bloqueo de pantalla en Android", almacen.bloqueo && seguro) {
                if (seguro) almacen.bloqueo = it else Avisos.mostrar("Configura un bloqueo de pantalla en los ajustes de Android")
            }
            FilaSwitch("Pantalla segura", "Sin capturas ni vista en recientes", almacen.pantallaSegura) { almacen.pantallaSegura = it }
            FilaSwitch("Ocultar lo que dicen los avisos", null, almacen.ocultarNotificaciones) { almacen.ocultarNotificaciones = it }
            FilaSwitch("Modo incógnito", "No se anota lo que lees", almacen.incognito) { almacen.incognito = it }
            FilaSwitch("Modo SFW", "Oculta todo lo +18", modoC == com.example.lector.ModoContenido.Modo.SFW) {
                com.example.lector.ModoContenido.fijar(if (it) com.example.lector.ModoContenido.Modo.SFW else com.example.lector.ModoContenido.Modo.NORMAL)
            }
            FilaSwitch("Modo NSFW", "Muestra solo lo +18", modoC == com.example.lector.ModoContenido.Modo.NSFW) {
                com.example.lector.ModoContenido.fijar(if (it) com.example.lector.ModoContenido.Modo.NSFW else com.example.lector.ModoContenido.Modo.NORMAL)
            }
        }
        if (almacen.bloqueo && seguro) ListaFilas(Modifier.padding(top = 4.dp)) {
            val minutos = listOf(0, 1, 2, 5, 10, 30)
            FilaElegir(Trazos.Candado, "Pedirlo al volver a la app", minutos.map { if (it == 0) "Siempre" else "Después de $it min" }, minutos.indexOf(almacen.bloqueoMinutos).coerceAtLeast(0)) { almacen.bloqueoMinutos = minutos[it] }
        }
    }
}

// ───────────────────── Avanzado ─────────────────────

@Composable
fun AjAvanzadoScreen(almacen: Almacen, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var informe by remember { mutableStateOf<String?>(null) }
    val ext = remember { com.example.lector.ext.ExtManager.obtener(ctx) }
    val scope = rememberCoroutineScope()
    fun escanear() {
        ext.refrescarInstaladas()
        scope.launch {
            kotlinx.coroutines.delay(2500) // que termine de leer y cargar las extensiones
            informe = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ext.informe() }
        }
    }
    informe?.let { texto ->
        DialogoAlerta(
            onDismissRequest = { informe = null },
            title = { androidx.compose.material3.Text("Diagnóstico de extensiones") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    LText(texto, LectorType.Label)
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Diagnóstico Shiori", texto))
                    Avisos.mostrar("Informe copiado: pégalo en el chat")
                }) { androidx.compose.material3.Text("Copiar") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { escanear() }) { androidx.compose.material3.Text("Volver a escanear") } },
        )
    }
    PaginaAjustes("Avanzado", onBack) {
        val prefsUa = remember { ctx.getSharedPreferences("lector", android.content.Context.MODE_PRIVATE) }
        var ahorro by remember { mutableStateOf(prefsUa.getBoolean("ahorro_datos", false)) }
        var uaAbierto by remember { mutableStateOf(false) }
        var ua by remember { mutableStateOf(prefsUa.getString("user_agent", "").orEmpty()) }
        ListaFilas {
            FilaSwitch("Ahorro de datos", "Pide las páginas más livianas a wsrv.nl", ahorro) { ahorro = it; prefsUa.edit().putBoolean("ahorro_datos", it).apply() }
            FilaSwitch("Ahorro de batería", "Apaga los brillos que se repiten", Aspecto.ahorroFx) { Aspecto.elegirAhorroFx(it) }
        }
        ListaFilas(Modifier.padding(top = 4.dp)) {
            FilaElegir(Trazos.Candado, "DNS sobre HTTPS", listOf("Desactivado", "Cloudflare", "Google", "AdGuard", "Quad9"), almacen.doh.coerceIn(0, 4)) {
                almacen.doh = it
                Avisos.mostrar("Se aplicará al volver a abrir la app")
            }
            FilaAjuste(Trazos.Globo, "Agente de usuario", ua.ifBlank { null }) { uaAbierto = true }
            FilaAjuste(Trazos.Galleta, "Borrar cookies") { CookieManager.getInstance().removeAllCookies { Avisos.mostrar("Cookies borradas") } }
            FilaAjuste(Trazos.Caja, "Borrar datos de WebView") {
                runCatching {
                    android.webkit.WebStorage.getInstance().deleteAllData()
                    android.webkit.WebView(ctx).apply { clearCache(true); clearHistory(); destroy() }
                }
                Avisos.mostrar("Datos de WebView borrados")
            }
            FilaAjuste(Trazos.Caja, "Vaciar la caché de red") {
                File(ctx.cacheDir, "network_cache").deleteRecursively()
                Avisos.mostrar("Caché de red vaciada")
            }
            FilaAjuste(Trazos.Bicho, "Diagnóstico de extensiones") {
                Avisos.mostrar("Escaneando extensiones…")
                escanear()
            }
            FilaAjuste(Trazos.Enchufe, "Revocar la confianza en extensiones", "Las que no vienen de tus listados") {
                com.example.lector.ext.ExtManager.obtener(ctx).revocarConfianza(); Avisos.mostrar("Confianza revocada")
            }
            FilaAjuste(Trazos.Columnas, "Restablecer el modo de lectura de cada serie") {
                Avisos.mostrar(plural(almacen.restablecerModosDeSerie(), "serie restablecida", "series restablecidas"))
            }
            FilaAjuste(Trazos.Campana, "Notificaciones") {
                runCatching {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
            FilaAjuste(Trazos.Rayo, "Optimización de batería", "Quítala para que las revisiones no se retrasen") {
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            FilaAjuste(Trazos.Info, "Información de la app") {
                runCatching {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        }
        if (uaAbierto) {
            var texto by remember { mutableStateOf(ua) }
            DialogoAlerta(
                onDismissRequest = { uaAbierto = false },
                title = { Text("Agente de usuario") },
                text = {
                    androidx.compose.material3.OutlinedTextField(
                        texto, { texto = it }, placeholder = { Text("Vacío = el de fábrica") }, maxLines = 4,
                    )
                },
                dismissButton = { TextButton({ texto = "" }) { Text("Restablecer") } },
                confirmButton = {
                    TextButton({
                        // Un salto de línea o un carácter raro pegado con el texto hacía fallar todas las peticiones.
                        ua = eu.kanade.tachiyomi.network.NetworkHelper.agenteLimpio(texto); prefsUa.edit().putString("user_agent", ua).apply(); uaAbierto = false
                        Avisos.mostrar("Se aplicará del todo al volver a abrir la app")
                    }) { Text("Guardar") }
                },
            )
        }
    }
}

// ───────────────────── Acerca de ─────────────────────

@Composable
fun AcercaDeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    var creditos by remember { mutableStateOf(false) }
    fun abrir(u: String) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    PaginaAjustes("Acerca de", onBack, sub = "Versión $version") {
        val hay = com.example.lector.NuevaVersion.disponible
        ListaFilas {
            FilaAjuste(
                Trazos.Recargar,
                when {
                    com.example.lector.NuevaVersion.comprobando -> "Buscando actualizaciones…"
                    hay != null -> "Actualizar a la ${hay.nombre}"
                    else -> "Buscar actualizaciones"
                },
            ) {
                if (hay != null) com.example.lector.NuevaVersion.verDialogo = true
                else com.example.lector.NuevaVersion.buscarAhora(ctx)
            }
            FilaAjuste(Trazos.Globo, "Código fuente") { abrir("https://github.com/Saerling/Shiori") }
            FilaAjuste(Trazos.Globo, "Komikku en GitHub") { abrir("https://github.com/komikku-app/komikku") }
            FilaAjuste(Trazos.Corazon, "Quiénes la hacen") { creditos = true }
        }
    }
    if (creditos) DialogoAlerta(
        onDismissRequest = { creditos = false },
        title = { Text("Quiénes la hacen") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Lector de cómics y manga para Android, inspirado en Komikku (fork de Mihon y Tachiyomi). Usa las extensiones de Mihon y Komikku: source-api y red copiados de Komikku, licencia Apache 2.0.\n\n" +
                        "Letras: Inter, © The Inter Project Authors, e Instrument Serif, © The Instrument Serif Project Authors, con licencia SIL Open Font License 1.1.\n\n" +
                        "Iconos: Lucide, © Lucide Contributors, licencia ISC.",
                )
            }
        },
        confirmButton = { TextButton(onClick = { creditos = false }) { Text("Listo") } },
    )
}

@Composable
private fun Dato2(etiqueta: String, valor: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp)) {
        LText(etiqueta, LectorType.Body, Modifier.width(110.dp), color = LectorColors.Muted)
        LText(valor, LectorType.Body, Modifier.weight(1f))
    }
}

/** Fila que abre las casillas de categorías y guarda las elegidas como ids separados por coma. */
@Composable
private fun FilaCategoriasExcluidas(almacen: Almacen, titulo: String, valor: String, alCambiar: (String) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    val cats = almacen.categorias()
    val elegidas = almacen.idsDe(valor)
    val nombres = cats.filter { it.id in elegidas }.joinToString(", ") { it.nombre }
    FilaAjuste(Trazos.Embudo, titulo, nombres.ifBlank { "Ninguna" }) {
        if (cats.isEmpty()) Avisos.mostrar("Aún no tienes categorías") else abierto = true
    }
    if (abierto) DialogoAsignarCategorias(
        categorias = cats, seleccionInicial = elegidas,
        alEditar = { abierto = false }, alCancelar = { abierto = false },
        alAceptar = { alCambiar(it.joinToString(",")); abierto = false },
    )
}

/** «Español, Inglés y 6 más»: con solo las banderas, los idiomas sin una propia salían como globos iguales. */
private fun resumenIdiomas(idiomas: Collection<String>): String {
    // Primero el del celular; los que no son un idioma concreto, al final.
    val tuyo = java.util.Locale.getDefault().language
    val nombres = idiomas.sortedWith(compareBy<String>({ it.substringBefore('-') != tuyo }, { it == "all" || it == "other" || it.isBlank() }, { nombreIdioma(it) })).map(::nombreIdioma)
    return when {
        nombres.isEmpty() -> "Todos"
        nombres.size <= 3 -> nombres.joinToString(", ")
        else -> nombres.take(3).joinToString(", ") + " y ${nombres.size - 3} más"
    }
}
