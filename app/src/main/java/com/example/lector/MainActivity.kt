package com.example.lector

import android.content.res.Configuration
import android.content.Context
import android.app.UiModeManager
import com.example.lector.ui.fondoPantalla
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.runtime.SideEffect
import com.example.lector.ui.TemaActual
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import com.example.lector.ui.ArranqueOverlay
import com.example.lector.ui.Inicio
import com.example.lector.ui.LectorTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    // Solo memoria: antes también borraba del disco todas las portadas descargadas (Imagenes.vaciar), y como Android
    // avisa cada vez que la app pasa a segundo plano, al volver se descargaban otra vez todas por internet.
    private fun liberarMemoria() {
        runCatching { com.example.lector.ui.CacheVisor.vaciar() }
        runCatching { com.example.lector.ui.Imagenes.recortarMemoria(todo = true) }
        runCatching { Portadas.recortarMemoria(todo = true) }
        runCatching { com.example.lector.ui.IconosExt.vaciar() }
    }

    // El sistema avisa de que falta memoria: se sueltan las cachés antes de que llegue a cerrar la app.
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            // La app acaba de pasar a segundo plano: se suelta la mitad de las portadas (ocupa menos mientras no se ve
            // y es menos probable que Android la cierre); la página del lector se queda para volver al instante.
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                runCatching { com.example.lector.ui.Imagenes.recortarMemoria(todo = false) }
                runCatching { Portadas.recortarMemoria(todo = false) }
                Persistencia.enFondo { runCatching { com.example.lector.ext.CargadorExt.soltarViejas() } }
                // Las de una búsqueda recién hecha, un rato después: por si vuelves enseguida a buscar otra cosa.
                Persistencia.hilo.schedule({ runCatching { com.example.lector.ext.CargadorExt.soltarViejas() } }, 125, java.util.concurrent.TimeUnit.SECONDS)
            }
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                liberarMemoria()
                if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
                    Persistencia.enFondo { runCatching { com.example.lector.ext.CargadorExt.soltarViejas(sinUsar = 0) } }
            }
        }
    }

    private lateinit var almacen: Almacen

    // Destino pedido por una notificación (lo consume la pantalla principal).
    private var destino by mutableStateOf<String?>(null)

    // Bloqueo de la app (Ajustes → Seguridad): se pide el PIN / huella del sistema al volver.
    private var bloqueada by mutableStateOf(false)
    // Detalle del último cierre inesperado (se enseña al abrir).
    private var fallo by mutableStateOf<String?>(null)
    private var salioEn = 0L
    private var ultimoEscaneo = 0L

    private val desbloqueo = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) bloqueada = false
    }
    private val permisoNotificaciones = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // «Quitar animaciones» puede cambiar con la app en segundo plano.
    override fun onResume() {
        super.onResume()
        com.example.lector.ui.MovimientoReducido.actualizar()
        // Al volver a la app se reescanean las extensiones, como mucho cada 3 min (instalar/quitar ya lo avisa el
        // sistema con su propio aviso; esto es solo para las privadas). Antes era en cada vuelta: mucha CPU.
        val ahora = android.os.SystemClock.elapsedRealtime()
        val ext = com.example.lector.ext.ExtManager.obtener(applicationContext)
        when {
            // Primera vez: ExtManager ya las lee al crearse (antes se escaneaban y cargaban dos veces a la vez al abrir).
            ultimoEscaneo == 0L -> ultimoEscaneo = ahora
            ahora - ultimoEscaneo > 180_000L -> { ultimoEscaneo = ahora; ext.refrescarInstaladas(soloSiCambio = true) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fallos.instalar(applicationContext)
        crearEstadosGlobales()
        // Si la memoria aprieta mientras trabaja una fuente: se vacían las cachés de imágenes (se recargan solas).
        com.example.lector.ext.FuentesEnUso.alLiberarMemoria = { liberarMemoria() }
        com.example.lector.ui.MovimientoReducido.actualizar()
        com.example.lector.ui.Tacto.iniciar(window.decorView)
        com.example.lector.ui.Aspecto.iniciar(applicationContext)
        com.example.lector.ui.CacheBytes.iniciar(applicationContext)
        if (savedInstanceState == null) fallo = Fallos.recoger(applicationContext)
        if (savedInstanceState == null) Thread { Atajos.publicar(applicationContext) }.apply { priority = Thread.MIN_PRIORITY }.start()
        almacen = Almacen.obtener(applicationContext)
        // Antes del primer fotograma: si no, abría un instante con los colores de otro tema.
        TemaActual.fijar(almacen.modoTema, resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
        aplicarBarras(oscuro = TemaActual.oscuro)
        com.example.lector.ui.Imagenes.iniciar(applicationContext)
        Notificaciones.crearCanales(applicationContext)
        Programador.programar(applicationContext)
        // Abierta de nuevo, o Android la cerró por detrás: cuenta el tiempo que llevaba fuera. Al recrearse (tamaño de letra) sigue como estaba.
        val fuera = savedInstanceState?.getLong("salio") ?: 0L
        bloqueada = almacen.bloqueo && dispositivoSeguro() && (savedInstanceState == null || savedInstanceState.getBoolean("bloqueada", true) ||
            (fuera > 0L && System.currentTimeMillis() - fuera >= almacen.bloqueoMinutos * 60_000L))
        if (savedInstanceState == null) {
            pedirPermisoNotificaciones()
            // App abierta de nuevo: Novedades se vuelven a pedir (dentro de la misma sesión se reutilizan).
            com.example.lector.ui.NovedadesGuardadas.olvidar()
            // ¿Hay versión nueva en GitHub? Si la hay, sale el aviso para actualizar.
            NuevaVersion.alArrancar(applicationContext)
        }
        procesarEnlace(intent)
        // El color de la luz solo hace falta mientras arranca; detrás de la app, negro (no asoma al girar o con el teclado).
        window.setBackgroundDrawableResource(android.R.color.black)
        // Como : un Recomposer propio con nuestra escala de duración, así «Animación» (encendida / velocidad)
        // de Personalización afecta a TODAS las animaciones de Compose de la app.
        com.example.lector.ui.MovimientoApp.iniciar(applicationContext)
        com.example.lector.ui.MovimientoReducido.actualizar()
        @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
        val recompositor = window.decorView.createLifecycleAwareWindowRecomposer(com.example.lector.ui.MovimientoApp.escala, lifecycle)
        setContent(parent = recompositor) {
            App(
                almacen,
                destino = destino, alConsumirDestino = { destino = null },
                bloqueada = bloqueada, alDesbloquear = ::pedirDesbloqueo,
                alCambiarTema = { aplicarBarras(it) },
            )
            fallo?.let { texto -> DialogoFallo(texto) { fallo = null } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        procesarEnlace(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("bloqueada", bloqueada)
        outState.putLong("salio", if (isChangingConfigurations) 0L else System.currentTimeMillis())
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) salioEn = System.currentTimeMillis()
        // Lo leído hace un momento se escribe ya: en segundo plano Android puede cerrar la app sin avisar.
        almacen.guardarPendiente()
        com.example.lector.ext.ExtManager.obtener(applicationContext).guardarPendiente()
    }

    override fun onStart() {
        super.onStart()
        // Si pasó el tiempo elegido fuera de la app, vuelve a bloquear.
        if (salioEn > 0 && almacen.bloqueo && dispositivoSeguro() &&
            System.currentTimeMillis() - salioEn >= almacen.bloqueoMinutos * 60_000L
        ) bloqueada = true
        // Pantalla segura: oculta el contenido en "recientes" y bloquea las capturas.
        if (almacen.pantallaSegura) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun aplicarBarras(oscuro: Boolean) {
        val estilo = if (oscuro) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = estilo, navigationBarStyle = estilo)
    }

    private fun dispositivoSeguro(): Boolean =
        (getSystemService(KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure == true

    @Suppress("DEPRECATION")
    private fun pedirDesbloqueo() {
        val km = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager
        val i = km?.createConfirmDeviceCredentialIntent("Shiori", "Desbloquea para entrar")
        if (i == null) bloqueada = false else runCatching { desbloqueo.launch(i) }.onFailure { bloqueada = false }
    }

    private fun pedirPermisoNotificaciones() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) permisoNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Tras iniciar sesión, AniList nos devuelve aquí: lector://anilist#access_token=...
    // Las notificaciones traen el extra "destino" (actualizaciones, descargas, extensiones).
    private fun procesarEnlace(intent: Intent?) {
        intent?.getStringExtra("destino")?.let { destino = it; intent.removeExtra("destino") }
        // Enlace compartido desde otra app: se busca ese manga por su dirección.
        if (intent?.action == Intent.ACTION_SEND) {
            val texto = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            Regex("https?://\\S+").find(texto)?.value?.let { destino = "abrir-url:$it" }
            intent.action = null
        }
        val datos = intent?.data ?: return
        // Vuelta de MyAnimeList tras autorizar: lector://mal?code=…
        if (datos.scheme == "lector" && datos.host == "mal") {
            val codigo = datos.getQueryParameter("code") ?: return
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                runCatching { Seguidores.mal.completar(applicationContext, codigo) }
                    .onSuccess { com.example.lector.ui.Avisos.mostrar("MyAnimeList conectado") }
                    .onFailure { com.example.lector.ui.Avisos.mostrar("No se pudo conectar MyAnimeList: ${it.message}") }
            }
            return
        }
        if (datos.scheme != "lector" || datos.host != "anilist") return
        val token = datos.fragment
            ?.split("&")
            ?.map { it.split("=", limit = 2) }
            ?.firstOrNull { it.size == 2 && it[0] == "access_token" }
            ?.get(1)
        if (!token.isNullOrEmpty() && Anilist.loginEsperado(this)) {
            almacen.guardarTokenAnilist(token)
            Toast.makeText(this, "Sesión de AniList iniciada", Toast.LENGTH_SHORT).show()
        }
    }

    // Teclas de volumen: solo se interceptan mientras el lector las tiene activadas.
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (Teclas.activo &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        ) {
            if (event?.repeatCount == 0) {
                Teclas.eventos.tryEmit(if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) 1 else -1)
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (Teclas.activo &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        ) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }
}

@Composable
fun App(
    almacen: Almacen,
    destino: String? = null,
    alConsumirDestino: () -> Unit = {},
    bloqueada: Boolean = false,
    alDesbloquear: () -> Unit = {},
    alCambiarTema: (oscuro: Boolean) -> Unit = {},
) {
    // La animación de arranque solo se ve al abrir la app (no al girar la pantalla).
    var arranque by rememberSaveable { mutableStateOf(true) }
    // «Ver animación» en Apariencia la repite.
    androidx.compose.runtime.LaunchedEffect(com.example.lector.ui.ArranqueRevelado.repetir) {
        if (com.example.lector.ui.ArranqueRevelado.repetir > 0 && !arranque) { com.example.lector.ui.ArranqueRevelado.valor = 0f; arranque = true }
    }
    val sistemaOscuro = isSystemInDarkTheme()
    val oscuro = when (almacen.modoTema) {
        ModoTema.SISTEMA -> sistemaOscuro
        ModoTema.CLARO -> false
        else -> true
    }
    val puro = almacen.modoTema != ModoTema.OSCURO
    // Los colores de la app (LectorColors) se leen de aquí.
    SideEffect { TemaActual.fijar(almacen.modoTema, sistemaOscuro) }
    LaunchedEffect(oscuro) { alCambiarTema(oscuro) }
    val ctxTema = LocalContext.current
    LaunchedEffect(almacen.modoTema) { almacen.modoTema.decirAlSistema(ctxTema) }
    // Al cambiar el ajuste se aplica ya (onStart solo lo ponía al volver a la app).
    LaunchedEffect(almacen.pantallaSegura) {
        (ctxTema as? android.app.Activity)?.window?.setFlags(if (almacen.pantallaSegura) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE)
    }
    val vistaHora = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(bloqueada) { com.example.lector.ui.HoraClara.bloqueada = bloqueada; com.example.lector.ui.HoraClara.aplicar(vistaHora) }
    LectorTheme(acento = colorDePaleta(almacen.paleta, oscuro).let { c -> remember(c, TemaActual.oscuro, TemaActual.luz) { com.example.lector.ui.legible(c) } }, oscuro = oscuro, puro = puro) {
      // Sin ripple de Material en toda la app: cada componente da su propia
      // respuesta al toque (pressable, resaltable, pressBounce).
      @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
      androidx.compose.runtime.CompositionLocalProvider(
          androidx.compose.material3.LocalRippleConfiguration provides null,
          androidx.compose.foundation.LocalIndication provides SinIndicacion,
      ) {
        // El fondo lo pinta la app de dentro (LectorApp); aquí basta un color.
        Box(Modifier.fillMaxSize().background(com.example.lector.ui.LectorColors.Bg)) {
            // Mientras hay una hoja inferior abierta, la app se aleja (0,92) y redondea las esquinas (28 dp), como el
            // PopupSheetHost : se lee la presencia de la hoja al dibujar, así sigue al arrastre fotograma a fotograma.
            Box(
                Modifier.fillMaxSize().then(
                    // Con un panel encima, TalkBack se queda en el panel.
                    if (com.example.lector.ui.hayPanel) Modifier.clearAndSetSemantics { } else Modifier,
                ).graphicsLayer {
                    // Al arrancar, la app emerge del agujero: de 1,08 a 1 mientras se revela.
                    if (arranque) {
                        val e = 1.08f - 0.08f * com.example.lector.ui.ArranqueRevelado.valor
                        scaleX = e; scaleY = e
                    }
                },
            ) { Contenido(almacen, destino, alConsumirDestino) }
            com.example.lector.ui.PanelesHost()
            // Aquí y no dentro de Inicio, que no se dibuja mientras lees un cómic tuyo.
            com.example.lector.ui.AvisosHost(Modifier.align(Alignment.BottomCenter))
            if (arranque) ArranqueOverlay { arranque = false }
            if (!bloqueada) com.example.lector.ui.DialogoActualizacion()
            if (bloqueada) PantallaBloqueo(alDesbloquear)
        }
      }
    }
}

/** Android 12+: la pantalla de inicio del sistema sigue el tema elegido en la app, no el del móvil. */
private fun ModoTema.decirAlSistema(ctx: Context) {
    if (Build.VERSION.SDK_INT < 31) return
    val ui = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager ?: return
    ui.setApplicationNightMode(when (this) { ModoTema.SISTEMA -> UiModeManager.MODE_NIGHT_AUTO; ModoTema.CLARO -> UiModeManager.MODE_NIGHT_NO; else -> UiModeManager.MODE_NIGHT_YES })
}

/** Indicación vacía: los clickable sin indicación propia no pintan nada (ni ripple ni velo). */
private object SinIndicacion : androidx.compose.foundation.IndicationNodeFactory {
    override fun create(interactionSource: androidx.compose.foundation.interaction.InteractionSource): androidx.compose.ui.node.DelegatableNode =
        object : androidx.compose.ui.Modifier.Node() {}
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 7
}

@Composable
private fun PantallaBloqueo(alDesbloquear: () -> Unit) {
    LaunchedEffect(Unit) { alDesbloquear() }
    BackHandler { }
    Box(
        Modifier.fillMaxSize().fondoPantalla().pointerInput(Unit) { detectTapGestures { } },
        Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
            com.example.lector.ui.IconoShiori(84.dp)
            Spacer(Modifier.size(24.dp))
            com.example.lector.ui.PillButton("Desbloquear", androidx.compose.material.icons.Icons.Rounded.Lock, alDesbloquear)
        }
    }
}

@Composable
private fun Contenido(almacen: Almacen, destino: String?, alConsumirDestino: () -> Unit) {
    val contexto = LocalContext.current
    val scope = rememberCoroutineScope()
    var comics by remember { mutableStateOf(almacen.cargar()) }
    // Se guarda cuál es: si Android cierra la app por detrás, al volver sigues en el cómic que leías.
    var abierto by rememberSaveable(stateSaver = Saver<Comic?, String>(save = { it?.id }, restore = { almacen.comic(it) })) { mutableStateOf<Comic?>(null) }
    var importando by remember { mutableStateOf(false) }
    // Pestaña de la barra inferior y vista (biblioteca/historial) dentro de la pestaña Biblioteca.
    var tab by rememberSaveable { mutableStateOf(LectorTab.Home) }
    // Al terminar una copia (crear o restaurar) se relee la biblioteca.
    LaunchedEffect(TareaCopia.terminadas) { if (TareaCopia.terminadas > 0) comics = almacen.cargar() }
    // Y con cualquier cambio de la biblioteca (marcar, añadir, una revisión): agrupados, y no mientras hay una página encima
    // (al cerrarla se relee), así leer no recalcula las pestañas tapadas en cada página.
    LaunchedEffect(Unit) {
        snapshotFlow { if (abierto != null || com.example.lector.ui.GestoAtras.hayEncima) null else almacen.version }.conflate().collect {
            if (it != null) { comics = almacen.cargar(); delay(if (Actualizador.corriendo) 1_500 else 80) }
        }
    }
    // Una notificación o un enlace piden otra pantalla: se cierra el cómic que la taparía.
    LaunchedEffect(destino) { if (destino != null && abierto != null) { abierto = null; comics = almacen.cargar() } }

    // Los demás servicios (MyAnimeList, Kitsu, MangaUpdates) reintentan lo que no pudieron subir.
    LaunchedEffect(abierto == null) { if (abierto == null) Seguidores.subirPendientes(contexto) }

    // Con sesión de AniList: averigua el nombre de usuario y sube lo que quedó pendiente.
    // Se repite al volver a la biblioteca.
    LaunchedEffect(almacen.anilistToken, abierto == null) {
        val token = almacen.anilistToken
        if (token != null && abierto == null) {
            withContext(Dispatchers.IO) {
                if (almacen.anilistUsuario == null) {
                    runCatching { Anilist.usuario(token) }.getOrNull()
                        ?.let { almacen.guardarUsuarioAnilist(it) }
                }
                almacen.sincronizarPendientes()
            }
        }
    }

    // Añadir un archivo .cbz.
    val selector = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                importando = true
                val nuevo = withContext(Dispatchers.IO) {
                    runCatching { almacen.importar(uri) }.getOrNull()
                }
                importando = false
                if (nuevo == null) {
                    Toast.makeText(contexto, "No se pudo abrir ese archivo (¿PDF con contraseña o archivo dañado?)", Toast.LENGTH_SHORT).show()
                }
                comics = almacen.cargar()
            }
        }
    }

    // Añadir una carpeta de imágenes.
    val selectorCarpeta = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                importando = true
                val nuevo = withContext(Dispatchers.IO) {
                    runCatching { almacen.importarCarpeta(uri) }.getOrNull()
                }
                importando = false
                if (nuevo == null) {
                    Toast.makeText(
                        contexto,
                        "No se encontraron imágenes en esa carpeta",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                comics = almacen.cargar()
            }
        }
    }

    // Aviso mientras se copia o se empaqueta (puede tardar con archivos grandes).
    if (importando) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Importando…") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.example.lector.ui.IndicadorCarga(Modifier.size(24.dp), estado = null)
                    Spacer(Modifier.width(16.dp))
                    Text("Esto puede tardar con archivos o carpetas grandes.")
                }
            },
        )
    }

    val actual = abierto
    // Inicio se queda en composición mientras lees: así, al cerrar el capítulo, vuelves exactamente donde estabas
    // (ficha abierta, scroll, lista de la extensión...) en vez de recargar todo desde cero.
    Box(Modifier.fillMaxSize()) {
        // Con el lector encima y ya quieto no se dibuja (el lector es opaco): sigue vivo, pero no gasta.
        val lectorQuieto = remember { mutableStateOf(false) }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (lectorQuieto.value) 0f else 1f }) { Inicio(
            tab = tab,
            onTab = { tab = it },
            comics = comics,
            almacen = almacen,
            alAnadir = { selector.launch(arrayOf("*/*")) },
            alAnadirCarpeta = { selectorCarpeta.launch(null) },
            alAbrir = { abierto = it },
            alEliminar = {
                almacen.eliminar(it.id)
                comics = almacen.cargar()
            },
            alRecargar = { comics = almacen.cargar() },
            destino = destino,
            alConsumirDestino = alConsumirDestino,
            activo = actual == null,
        ) }
        val cerrar = {
            abierto = null
            comics = almacen.cargar()
        }
        // La misma transición que las demás páginas que se abren encima (ver CapaEncima). Mientras se va, sigue pintando el último.
        var ultimo by remember { mutableStateOf(actual) }
        if (actual != null) ultimo = actual
        androidx.compose.animation.AnimatedVisibility(actual != null, enter = com.example.lector.ui.Mov.entraCapa(), exit = com.example.lector.ui.Mov.saleCapa()) {
            val c = ultimo ?: return@AnimatedVisibility
            val visible = androidx.compose.animation.EnterExitState.Visible
            val quieto = transition.currentState == visible && transition.targetState == visible
            SideEffect { lectorQuieto.value = quieto }
            androidx.compose.runtime.DisposableEffect(Unit) { onDispose { lectorQuieto.value = false } }
            BackHandler { cerrar() }
            // El lector tapa todo y se queda con los toques (Inicio sigue vivo debajo).
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
                LectorScreen(comic = c, almacen = almacen, alCerrar = cerrar)
            }
            // Mientras se va, «atrás» no llega al lector que sale.
            BackHandler(transition.targetState == androidx.compose.animation.EnterExitState.PostExit) { }
        }
    }
}

/** Aviso de que la app se cerró la última vez, con el detalle para copiar y mandarlo. */
@Composable
private fun DialogoFallo(texto: String, alCerrar: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("La app se cerró por un error") },
        text = {
            androidx.compose.foundation.layout.Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())
            ) {
                Text("Copia este detalle y mándalo para poder arreglarlo:")
                Spacer(Modifier.size(8.dp))
                Text(texto, style = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp)))
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Error de Shiori", texto))
                Toast.makeText(ctx, "Copiado", Toast.LENGTH_SHORT).show()
            }) { Text("Copiar") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}
