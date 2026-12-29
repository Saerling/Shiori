package com.example.lector.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import com.example.lector.ModoTema
import com.example.lector.ActualizacionCap
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.EntradaHistorial
import com.example.lector.LectorTheme
import com.example.lector.Portadas
import com.example.lector.ext.CapituloFuente
import com.example.lector.ext.DetalleManga
import com.example.lector.ext.ExtInstalada
import com.example.lector.ext.ExtManager
import com.example.lector.ext.FichaManga
import com.example.lector.ext.FuenteInfo
import com.example.lector.ext.FuenteUI
import com.example.lector.ext.MangaFuente
import com.example.lector.ext.Motor
import com.example.lector.ext.MotorFuentes
import com.example.lector.ext.PaginaMangas
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/**
 * Capturas de las pantallas reales en tamaño de móvil, con datos inventados y sin emulador, de día, de noche y en Negro. Van a
 * build/diseno/<pantalla>-<modo>.png; el workflow «Capturas de diseño» las escribe además en su registro.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasDisenoTest(private val id: String) {
    @get:Rule val rule = createComposeRule()

    @After fun limpiar() { TemaActual.fijar(ModoTema.NOCHE, true); SobreLuz.abajo = false }

    private fun avanzar(veces: Int = 20) = repeat(veces) { rule.mainClock.advanceTimeBy(100); Thread.sleep(12) }

    @Suppress("UNCHECKED_CAST")
    private fun <T> estado(o: Any, campo: String, v: T) { (o.javaClass.getDeclaredField("$campo\$delegate").apply { isAccessible = true }.get(o) as MutableState<T>).value = v }

    @Test fun captura() {
        val (pantalla, modo) = id.split("-")
        val app = RuntimeEnvironment.getApplication()
        val almacen = Almacen.obtener(app); val ext = ExtManager.obtener(app)
        TemaActual.fijar(when (modo) { "dia" -> ModoTema.CLARO; "noche" -> ModoTema.NOCHE; else -> ModoTema.OSCURO_PURO }, true)
        val comics = datos(almacen, ext)
        ArranqueRevelado.lista = pantalla != "apertura" && !pantalla.startsWith("hojear")
        almacen.ultimoAbierto = "ej0"
        val acento = legibleSobreLuz(if (TemaActual.oscuro) Luz.Acento else Luz.AcentoClaro)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            LectorTheme(acento = acento, oscuro = TemaActual.oscuro) {
                Box(Modifier.fillMaxSize().fondoPantalla()) {
                    when (pantalla) {
                        "ajustes" -> AjustesScreen(almacen, {}) {}
                        "aspecto" -> AparienciaScreen(almacen) {}
                        "ficha", "fichaabajo" -> FichaMangaScreen(ext, 101L, manga(0), almacen, {}, {}, { _, _, _ -> })
                        "apertura" -> AperturaLuz {}
                        "aviso" -> Portada(DatoPortada("3 nuevos", "La leyenda del faro y otro título", true), 915.dp, { 0f }, {}, {})
                        "tumbado" -> Box(Modifier.fillMaxSize()) { Portada(DatoPortada("Cap. 113", "sigue en La leyenda"), 380.dp, { 0f }, {}, null, boton = Triple("Añadir cómic", Icons.Rounded.Add) {}) }
                        "visorajustes" -> AjustesVisorScreen(almacen) {}
                        "estadisticas" -> EstadisticasScreen(comics, almacen, ext) {}
                        "categorias" -> EditarCategoriasScreen(almacen) {}
                        "visor" -> Visor(almacen, titulos[0], listOf(CapVisor("c1", "Capítulo 113", Paginas)), 0, 3, null, com.example.lector.ModoVisor.DERECHA_IZQUIERDA, { _, _, _ -> }, {}) {}
                        else -> {
                            var tab by remember { mutableStateOf(when (pantalla) { "portada", "inicio", "hojear0", "hojear230", "hojear330", "hojear420", "hojear505", "hojear600", "hojear700", "hojear1300" -> LectorTab.Home; "novedades" -> LectorTab.Updates; "historial", "historialabajo" -> LectorTab.History; "mas", "masabajo" -> LectorTab.More; "explorar", "extnovedades" -> LectorTab.Search; else -> LectorTab.Library }) }
                            Inicio(tab = tab, onTab = { tab = it }, comics = comics, almacen = almacen, alAnadir = {}, alAnadirCarpeta = {}, alAbrir = {}, alEliminar = {}, alRecargar = {})
                        }
                    }
                    PanelesHost()
                    if (pantalla.startsWith("hojear")) { var abre by remember { mutableStateOf(true) }; if (abre) AperturaHojear { abre = false } }
                }
            }
        }
        if (pantalla.startsWith("hojear")) {
            // Las hojas se pintan en segundo plano: se espera a que estén y se lleva el reloj hasta el instante pedido.
            val ms = pantalla.removePrefix("hojear").toFloat()
            rule.mainClock.advanceTimeByFrame(); Thread.sleep(400); rule.mainClock.advanceTimeByFrame()
            var i = 0; while (Hojeo.activo && Hojeo.t < ms && i++ < 200) rule.mainClock.advanceTimeByFrame()
            if (ms > 1200f) check(!Hojeo.activo) { "«Hojear» no terminó" }
        } else when (pantalla) { "apertura" -> rule.mainClock.advanceTimeBy(200); "aviso" -> rule.mainClock.advanceTimeBy(1000); else -> avanzar(26) }
        if (pantalla.endsWith("abajo")) { rule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f) }; avanzar(16) }
        when (pantalla) {
            "inicio" -> { androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { SobreLuz.alternar++ }; avanzar(16) }
            "filtro" -> { rule.onNodeWithContentDescription("Filtrar y ordenar").performClick(); avanzar(10) }
            "extnovedades" -> { rule.onAllNodesWithText("Novedades").onFirst().performClick(); avanzar(16) }
            "visor" -> {
                rule.onRoot().performTouchInput { down(Offset(width / 2f, height / 2f)); up() }; avanzar(14)
            }
        }
        rule.onRoot().captureRoboImage("build/diseno/$id.png")
    }

    private fun manga(i: Int) = MangaFuente("/m/$i", titulos[i % titulos.size], "ej://$i")

    private fun datos(almacen: Almacen, ext: ExtManager): List<Comic> {
        val ahora = 1_798_000_000_000L.coerceAtMost(System.currentTimeMillis()); val h = 3_600_000L
        @Suppress("UNCHECKED_CAST")
        val memoria = Portadas::class.java.getDeclaredField("memoria").apply { isAccessible = true }.get(Portadas) as LruCache<String, ImageBitmap>
        val guardar = Imagenes::class.java.declaredMethods.first { it.name == "guardar" }.apply { isAccessible = true }
        val comics = titulos.mapIndexed { i, t ->
            val img = portada(i).asImageBitmap(); memoria.put("ej$i", img); guardar.invoke(Imagenes, "ej://$i", img, 2000)
            Comic("ej$i", t, paginas = 60 + i * 7, ultimaPagina = if (i % 4 == 3) 0 else 20 + i * 3, leido = if (i % 4 == 3) 0L else ahora - i * h * 7, anadido = ahora - i * h * 24)
        }
        val fuentes = listOf("MangaDex" to "es", "Olympus Scan" to "es", "Leer Capítulo" to "es", "Eternal Mangas" to "es", "Lector Manga" to "es", "Asura Scans" to "en", "Comick" to "en")
        estado(ext, "idiomas", setOf("all", "es", "en"))
        estado(ext, "fijadas", setOf("101", "102"))
        estado(ext, "novedades", listOf(101L, 102L, 103L).let { l -> val campo = ext.novedades as Any; if (campo is Set<*>) l.toSet() else l })
        estado(ext, "fuentesCargadas", fuentes.mapIndexed { i, (n, l) -> "ej.f$i" to listOf(FuenteInfo(101L + i, n, l, "https://ejemplo.invalid", "ej.f$i")) }.toMap())
        ExtManager::class.java.getDeclaredField("confiadas").apply { isAccessible = true }.set(ext, fuentes.indices.map { "ej.f$it:x" }.toSet())
        estado(ext, "instaladasRaw", fuentes.mapIndexed { i, (n, l) -> ExtInstalada(n, "ej.f$i", "1.4.$i", 1L, l, false, true, "x", null, null) })
        NovedadesGuardadas.generacion.let { g -> repeat(3) { f -> NovedadesGuardadas.datos[101L + f] = g to List(6) { k -> manga(f * 3 + k) } } }
        estado(almacen, "actualizaciones", List(9) { i -> ActualizacionCap(101L + i % 3, "/m/$i", titulos[i], "ej://$i", "/c/$i", "Capítulo ${113 - i * 3}", 113f - i * 3, ahora - i * h * 5, "Olympus", ahora - i * h * 5) })
        estado(almacen, "historialLinea", List(9) { i -> EntradaHistorial(101L + i % 3, "/m/$i", titulos[i], "ej://$i", "/c/$i", "Capítulo ${113 - i * 3}", 4 + i, 20 + i, ahora - i * h * 6) }.let { if (id.startsWith("historial") || id.startsWith("portada")) it else emptyList() })
        Motor.actual = MotorEj
        return comics
    }

    object Paginas : OrigenPaginas {
        override val id = "muestra"
        override suspend fun total() = 20
        override suspend fun bytes(indice: Int) = pagina
    }

    object MotorEj : MotorFuentes {
        override suspend fun populares(fuente: FuenteUI, pagina: Int) = PaginaMangas(emptyList(), false)
        override suspend fun recientes(fuente: FuenteUI, pagina: Int) = PaginaMangas(emptyList(), false)
        override suspend fun buscar(fuente: FuenteUI, consulta: String, pagina: Int) = PaginaMangas(emptyList(), false)
        override suspend fun ficha(fuente: FuenteUI, manga: MangaFuente, buscarOcultos: Boolean, soloCapitulos: Boolean) = FichaManga(
            DetalleManga(manga.titulo, "Lee Do-gyeom", "Hwanwol", "Un espadachín despierta el día antes de su caída y recuerda cada error. Esta vez piensa leer el final antes de que llegue.", listOf("Acción", "Fantasía", "Artes marciales", "Regresión"), 1, manga.portadaUrl),
            List(40) { CapituloFuente("/c/$it", "Capítulo ${113 - it}", 1_766_000_000_000L - it * 86_400_000L * 7, "Olympus", 113f - it) },
        )
        override suspend fun cantidadPaginas(fuente: FuenteUI, capitulo: CapituloFuente, urlManga: String) = 20
        override suspend fun imagenPagina(fuente: FuenteUI, capitulo: CapituloFuente, indice: Int, urlManga: String) = pagina
        override suspend fun descargarCbz(fuente: FuenteUI, capitulo: CapituloFuente, destino: java.io.File, urlManga: String, progreso: (hechas: Int, total: Int) -> Unit) {}
    }

    companion object {
        val titulos = listOf("El villano loco", "Las conspiraciones", "La leyenda del faro", "El demonio celestial", "Restaurante del mago", "El pintor ciego", "Ciudad de papel", "La torre 99", "Un título bastante más largo de lo normal")

        /** Portadas inventadas: cielo, astro, montes y rótulo. La 3 es casi negra y la 7 casi blanca, para probar los extremos. */
        fun portada(i: Int): Bitmap {
            val b = Bitmap.createBitmap(480, 720, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val k = i % titulos.size; val tono = (k * 360f / titulos.size + 8f) % 360f
            fun hsv(t: Float, s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf((t + 360f) % 360f, s, v))
            val (cielo, suelo) = when (k) { 3 -> hsv(230f, .4f, .14f) to hsv(230f, .5f, .05f); 7 -> hsv(40f, .05f, .98f) to hsv(30f, .12f, .86f); else -> hsv(tono, .55f, .92f) to hsv(tono + 35f, .75f, .42f) }
            p.shader = LinearGradient(0f, 0f, 0f, 720f, cielo, suelo, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 480f, 720f, p); p.shader = null
            p.color = if (k == 3) hsv(8f, .8f, .8f) else hsv(tono + 40f, .25f, 1f); c.drawCircle(130f + (k * 67) % 230, 210f + (k * 31) % 90, 78f + (k * 13) % 50, p)
            repeat(3) { n ->
                p.color = if (k == 7) hsv(210f, .15f, .75f - n * .22f) else hsv(tono + 60f + n * 14, .6f, (.5f - n * .16f) * if (k == 3) .4f else 1f)
                val base = 400f + n * 80; c.drawPath(Path().apply { moveTo(0f, 720f); lineTo(0f, base); var x = 0f; var a = k * 3 + n; while (x < 480f) { x += 60f; a++; lineTo(x, base - if (a % 2 == 0) 90f - (a * 17) % 50 else (a * 11) % 30.toFloat()) }; lineTo(480f, 720f); close() }, p)
            }
            p.color = hsv(tono, .3f, .07f); val cx = 250f; c.drawPath(Path().apply { moveTo(cx - 62, 640f); lineTo(cx - 26, 470f); lineTo(cx + 26, 470f); lineTo(cx + 74, 640f); close() }, p); c.drawCircle(cx, 440f, 34f, p)
            p.strokeWidth = 9f; c.drawLine(cx + 26, 520f, cx + 150, 350f, p)
            return b
        }

        val pagina: ByteArray by lazy {
            val b = Bitmap.createBitmap(900, 1350, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG); c.drawColor(-1)
            val cuadros = listOf(intArrayOf(40, 40, 860, 440), intArrayOf(40, 470, 430, 900), intArrayOf(460, 470, 860, 900), intArrayOf(40, 930, 860, 1310))
            cuadros.forEachIndexed { i, r ->
                val f = android.graphics.RectF(r[0].toFloat(), r[1].toFloat(), r[2].toFloat(), r[3].toFloat()); c.save(); c.clipRect(f)
                c.drawBitmap(portada(i * 2 + 1), null, android.graphics.RectF(f.left, f.top - 200, f.right, f.top - 200 + f.width() * 1.5f), Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) }) })
                p.style = Paint.Style.FILL; p.color = -1; c.drawOval(f.right - 230, f.top + 24, f.right - 24, f.top + 134, p)
                p.color = 0xFF111111.toInt(); p.textSize = 30f; p.textAlign = Paint.Align.CENTER; c.drawText(listOf("¡Otra vez!", "¿Quién…?", "Corre.", "No es hoy.")[i], f.right - 127, f.top + 90, p)
                c.restore(); p.style = Paint.Style.STROKE; p.strokeWidth = 7f; c.drawRect(f, p); p.style = Paint.Style.FILL
            }
            ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }

        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun ids(): List<Array<Any>> = (listOf(
            "portada", "inicio", "biblioteca", "filtro", "explorar", "extnovedades", "novedades", "historial", "historialabajo", "mas", "masabajo",
            "ficha", "fichaabajo", "visor", "ajustes", "aspecto", "visorajustes", "estadisticas", "categorias", "apertura", "aviso", "tumbado",
            "hojear0", "hojear230", "hojear330", "hojear420", "hojear505", "hojear600", "hojear700", "hojear1300",
        ).flatMap { s -> listOf("$s-dia", "$s-noche") } + listOf("portada", "inicio", "ficha", "historial", "mas").map { "$it-negro" }).map { arrayOf<Any>(it) }
    }
}
