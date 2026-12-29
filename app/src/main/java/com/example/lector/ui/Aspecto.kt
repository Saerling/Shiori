package com.example.lector.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/*
 * Preferencias de aspecto de Silencio (SharedPreferences «aspecto»). Solo lo que cambia cómo se usa la app:
 * fondo grafito, animaciones, portadas panorámicas, mantener pulsado, gestos de capítulos y descargas.
 */
object Aspecto {
    enum class LadoDescargas(val nombre: String) { IZQUIERDA("Izquierda"), CENTRO("Centro"), DERECHA("Derecha") }

    private var prefs: SharedPreferences? = null

    /** Animación al abrir la app. */
    var arranque by mutableStateOf(AnimArranque.HOJEAR); private set
    /** Redondeo de las portadas en toda la app, en dp. */
    var radioPortada by mutableFloatStateOf(14f); private set
    /** Fondo oscuro grafito (como Obsidian) en vez de negro puro. */
    var grafito by mutableStateOf(true); private set
    /** Qué pasa al mantener pulsada una portada en Explorar. */
    enum class Mantener(val nombre: String) { HOJA("Tarjeta"), ELEVADO("Elevado"), DIRECTO("Directo") }
    var mantener by mutableStateOf(Mantener.HOJA); private set
    /** Mantener pulsado añade o quita de la biblioteca directamente, sin menú. */
    val accionDirecta: Boolean get() = mantener == Mantener.DIRECTO
    /** Portadas apaisadas a lo ancho en Historial y Novedades. */
    var panoramica by mutableStateOf(false); private set
    var verDescargas by mutableStateOf(true); private set
    /** Intensidad del vidrio de lo que flota (barra, mini lector, barras de arriba, hojas): 0 = casi opaco, 1 = muy claro. */
    var vidrio by mutableFloatStateOf(0.5f); private set
    /** Brillo de borde y halos (efecto luminoso de ColorOS 17). */
    var luminoso by mutableStateOf(false); private set
    /** Ahorro de batería: apaga los efectos que se repiten sin parar (haz de luz, brillos, cinta de etiquetas). */
    var ahorroFx by mutableStateOf(false); private set
    var ladoDescargas by mutableStateOf(LadoDescargas.IZQUIERDA); private set
    /** Cuándo se vio la portada por última vez: lo que llegó después es «nuevo». Se renueva una vez por apertura. */
    private var vistaPortada = -1L
    fun portadaVistaAntes(): Long {
        if (vistaPortada < 0L) {
            val ahora = System.currentTimeMillis()
            vistaPortada = prefs?.getLong("portada_vista", 0L) ?: 0L
            prefs?.edit()?.putLong("portada_vista", ahora)?.apply()
        }
        return vistaPortada
    }

    fun iniciar(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("aspecto", Context.MODE_PRIVATE).also { prefs = it }
        grafito = p.getBoolean("grafito", true)
        arranque = runCatching { AnimArranque.valueOf(p.getString("arranque", null)!!) }.getOrDefault(AnimArranque.HOJEAR)
        // 0.87: «Hojear» reemplaza a la apertura de antes, también a quien había escogido otra. Una sola vez; «Ninguna» se respeta.
        if (!p.getBoolean("hojear_puesto", false)) {
            if (arranque != AnimArranque.NINGUNA) arranque = AnimArranque.HOJEAR
            p.edit().putBoolean("hojear_puesto", true).putString("arranque", arranque.name).apply()
        }
        radioPortada = p.getFloat("radio_portada3", 14f)
        mantener = when (p.getString("estilo_menu", null)) {
            "ELEVADO" -> Mantener.ELEVADO
            "DIRECTO" -> Mantener.DIRECTO
            else -> if (p.getBoolean("accion_directa", false)) Mantener.DIRECTO else Mantener.HOJA
        }
        panoramica = p.getBoolean("estilo_panoramica", false)
        verDescargas = p.getBoolean("estilo_descargas", true)
        vidrio = p.getFloat("vidrio", 0.5f)
        luminoso = p.getBoolean("luminoso2", false)
        ahorroFx = p.getBoolean("ahorro_fx", false)
        ladoDescargas = runCatching { LadoDescargas.valueOf(p.getString("estilo_descargas_lado", null)!!) }.getOrDefault(LadoDescargas.IZQUIERDA)
    }

    /** Vuelve a leer lo guardado (tras restaurar una copia). */
    fun recargar(ctx: Context) { prefs = null; iniciar(ctx) }

    private fun b(k: String, v: Boolean) { prefs?.edit()?.putBoolean(k, v)?.apply() }
    fun elegir(a: AnimArranque) { arranque = a; prefs?.edit()?.putString("arranque", a.name)?.apply() }
    fun elegirRadioPortada(v: Float) { radioPortada = v; prefs?.edit()?.putFloat("radio_portada3", v)?.apply() }
    fun elegirGrafito(v: Boolean) { grafito = v; b("grafito", v) }
    fun elegir(v: Mantener) { mantener = v; prefs?.edit()?.putString("estilo_menu", if (v == Mantener.HOJA) "MOCHY" else v.name)?.remove("accion_directa")?.apply() }
    fun elegirPanoramica(v: Boolean) { panoramica = v; b("estilo_panoramica", v) }
    fun elegirVidrio(v: Float) { vidrio = v.coerceIn(0f, 1f); prefs?.edit()?.putFloat("vidrio", vidrio)?.apply() }
    fun elegirLuminoso(v: Boolean) { luminoso = v; b("luminoso2", v) }
    fun elegirAhorroFx(v: Boolean) { ahorroFx = v; b("ahorro_fx", v) }
    fun elegirVerDescargas(v: Boolean) { verDescargas = v; b("estilo_descargas", v) }
    fun elegir(v: LadoDescargas) { ladoDescargas = v; prefs?.edit()?.putString("estilo_descargas_lado", v.name)?.apply() }

    /** Portadas que resultaron apaisadas al cargarse (alto/ancho ≤ 0,75). */
    private val anchas = mutableStateMapOf<String, Boolean>()
    fun anotarPortada(clave: String?, ancho: Int, alto: Int) {
        if (clave.isNullOrBlank() || ancho <= 0) return
        val ancha = alto.toFloat() / ancho <= 0.75f
        if (anchas[clave] != ancha && (ancha || clave in anchas)) anchas[clave] = ancha
    }
    fun factorAncho(vararg claves: String?): Float = if (panoramica && claves.any { it != null && anchas[it] == true }) 1.6f else 1f
}

/** Animación al abrir la app. */
enum class AnimArranque(val nombre: String) { HOJEAR("Hojear"), PORTADA("Portada"), PUNTOS("Órbitas"), AGUJERO("Agujero negro"), RAPIDA("Rápida"), NINGUNA("Ninguna") }

/** Forma de las portadas según el ajuste de redondeo ([escala] para portadas pequeñas). */
val FormaPortada: androidx.compose.ui.graphics.Shape get() = SuaveShape(Aspecto.radioPortada.dp)
fun formaPortada(escala: Float): androidx.compose.ui.graphics.Shape = SuaveShape((Aspecto.radioPortada * escala).dp)

/** Velocidad global de las animaciones: se entrega al Recomposer de la ventana. */
object MovimientoApp {
    private var prefs: SharedPreferences? = null
    var activado by mutableStateOf(true); private set
    var velocidad by mutableFloatStateOf(1f); private set
    private var escalaSistema by mutableFloatStateOf(1f)

    val escala: androidx.compose.ui.MotionDurationScale = object : androidx.compose.ui.MotionDurationScale {
        override val scaleFactor: Float get() = if (!activado) 0f else escalaSistema / velocidad.coerceAtLeast(0.1f)
    }

    fun iniciar(ctx: Context) {
        val p = ctx.getSharedPreferences("aspecto", Context.MODE_PRIVATE).also { prefs = it }
        leerGuardado(p)
        Aspecto.iniciar(ctx)
        val res = ctx.contentResolver
        fun leer() = android.provider.Settings.Global.getFloat(res, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        escalaSistema = leer()
        res.registerContentObserver(
            android.provider.Settings.Global.getUriFor(android.provider.Settings.Global.ANIMATOR_DURATION_SCALE), false,
            object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { escalaSistema = leer(); MovimientoReducido.actualizar() }
            },
        )
    }

    private fun leerGuardado(p: SharedPreferences) {
        activado = p.getBoolean("animaciones", true)
        velocidad = p.getFloat("velocidad_anim", 1f)
    }
    /** Vuelve a leer lo guardado (tras restaurar una copia). */
    fun recargar(ctx: Context) {
        leerGuardado(ctx.applicationContext.getSharedPreferences("aspecto", Context.MODE_PRIVATE))
        Aspecto.recargar(ctx)
        MovimientoReducido.actualizar()
    }

    fun elegirActivado(v: Boolean) { activado = v; prefs?.edit()?.putBoolean("animaciones", v)?.apply(); MovimientoReducido.actualizar() }
    fun elegirVelocidad(v: Float) { velocidad = v; prefs?.edit()?.putFloat("velocidad_anim", v)?.apply() }
}

val VelocidadesAnimacion = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
fun textoVelocidad(v: Float): String = (if (v % 1f == 0f) v.toInt().toString() else v.toString().trimEnd('0')) + "×"

// ───────────── Gestos de capítulos ─────────────

/** Lo que hace deslizar una fila de capítulo, a cada lado (Ajustes → Aspecto → Gestos). */
enum class AccionGesto(val titulo: String, val icono: ImageVector, val color: Color, val corto: String) {
    NADA("Nada", Icons.Rounded.Close, Color(0xFF8E8E93), "Nada"),
    LEIDO("Marcar leído / no leído", Icons.Rounded.Check, Color(0xFF4C8DFF), "Leído"),
    MARCA("Marcar / desmarcar", Iconos.Marca, Color(0xFFF2C14E), "Marca"),
    DESCARGA("Descargar / borrar descarga", Iconos.Descargar, Color(0xFF3DDC84), "Descargar"),
    ANTERIORES("Marcar anteriores como leídos", Icons.Rounded.KeyboardArrowDown, Color(0xFFA88BFA), "Anteriores");
}

object GestosCapitulos {
    private var prefs: SharedPreferences? = null
    /** Deslizar hacia la derecha. */
    var derecha by mutableStateOf(AccionGesto.LEIDO); private set
    /** Deslizar hacia la izquierda. */
    var izquierda by mutableStateOf(AccionGesto.MARCA); private set

    // Claves antiguas (nombres en inglés) → nuevas: se conservan los gestos que ya tenías elegidos.
    private val viejos = mapOf("NONE" to AccionGesto.NADA, "MARK_READ" to AccionGesto.LEIDO, "BOOKMARK" to AccionGesto.MARCA,
        "DOWNLOAD" to AccionGesto.DESCARGA, "MARK_PREVIOUS_READ" to AccionGesto.ANTERIORES)

    fun iniciar(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("gestos", Context.MODE_PRIVATE).also { prefs = it }
        fun leer(k: String, d: AccionGesto) = p.getString(k, null)?.let { n -> viejos[n] ?: runCatching { AccionGesto.valueOf(n) }.getOrNull() } ?: d
        derecha = leer("derecha", AccionGesto.LEIDO)
        izquierda = leer("izquierda", AccionGesto.MARCA)
    }
    /** Vuelve a leer lo guardado (tras restaurar una copia). */
    fun recargar(ctx: Context) { prefs = null; iniciar(ctx) }
    fun elegirDerecha(a: AccionGesto) { derecha = a; prefs?.edit()?.putString("derecha", a.name)?.apply() }
    fun elegirIzquierda(a: AccionGesto) { izquierda = a; prefs?.edit()?.putString("izquierda", a.name)?.apply() }
}

/** Cómo está el capítulo: decide el texto de las acciones que alternan. */
class EstadoGesto(val leido: Boolean, val marcado: Boolean, val descargado: Boolean, val descargando: Boolean = false)
