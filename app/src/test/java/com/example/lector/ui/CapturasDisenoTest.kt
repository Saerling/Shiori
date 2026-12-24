package com.example.lector.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.LectorTheme
import com.example.lector.Portadas
import com.example.lector.ext.ExtManager
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Capturas del diseño en tamaño de móvil (portada, Inicio, paneles, Ajustes en claro…) sin emulador. Van a
 * build/diseno/<nombre>.png; el workflow «Capturas de diseño» las escribe además en su registro.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasDisenoTest(private val id: String) {
    @get:Rule val rule = createComposeRule()

    @After fun limpiar() { TemaActual.oscuro = true; SobreLuz.arriba = false; SobreLuz.abajo = false }

    private fun avanzar(veces: Int = 20) = repeat(veces) { rule.mainClock.advanceTimeBy(100); Thread.sleep(15) }

    @Test fun captura() {
        val app = RuntimeEnvironment.getApplication()
        val almacen = Almacen.obtener(app)
        val ext = ExtManager.obtener(app)
        val comics = biblioteca()
        ArranqueRevelado.lista = true
        almacen.ultimoAbierto = if (id.startsWith("inicio")) "ej0" else null
        TemaActual.oscuro = !id.endsWith("claro")
        rule.mainClock.autoAdvance = false
        rule.setContent {
            LectorTheme(acento = if (TemaActual.oscuro) Luz.Acento else Luz.AcentoClaro, oscuro = TemaActual.oscuro) {
                Box(Modifier.fillMaxSize().background(LectorColors.Bg)) {
                    when (id) {
                        "portada_cap" -> Portada(DatoPortada("Cap. 113", "sigue en El villano loco recupera la cordura"), 915.dp, { 0f }, {}, {})
                        "portada_aviso" -> Portada(DatoPortada("3 nuevos", "La leyenda de cultivación y otro título", true), 915.dp, { 0f }, {}, {})
                        "portada_vacia" -> Portada(DatoPortada("Hola", "añade un cómic o busca uno en Explorar"), 915.dp, { 0f }, null, null, boton = Triple("Añadir cómic", Icons.Rounded.Add) {})
                        "apertura_0", "apertura_1", "apertura_2" -> AperturaLuz {}
                        "tumbado" -> Box(Modifier.fillMaxSize()) {
                            Portada(DatoPortada("Cap. 113", "sigue en La leyenda"), 380.dp, { 0f }, {}, null, boton = Triple("Añadir cómic", Icons.Rounded.Add) {})
                        }
                        "ajustes", "ajustes_claro" -> AjustesScreen(almacen, {}) {}
                        "aspecto" -> AparienciaScreen(almacen) {}
                        "acerca" -> AcercaDeScreen {}
                        "ficha" -> DetalleScreen(comics[0], almacen, {}, {}, {})
                        else -> {
                            var tab by remember { mutableStateOf(if (id.startsWith("inicio")) LectorTab.Home else if (id.startsWith("mas")) LectorTab.More else LectorTab.Library) }
                            Inicio(
                                tab = tab, onTab = { tab = it }, comics = if (id == "inicio_vacio") emptyList() else comics, almacen = almacen,
                                alAnadir = {}, alAnadirCarpeta = {}, alAbrir = {}, alEliminar = {}, alRecargar = {},
                            )
                        }
                    }
                    PanelesHost()
                }
            }
        }
        when (id) {
            "apertura_0" -> rule.mainClock.advanceTimeBy(16)
            "apertura_1" -> rule.mainClock.advanceTimeBy(160)
            "apertura_2" -> rule.mainClock.advanceTimeBy(380)
            "portada_aviso" -> { rule.mainClock.advanceTimeBy(1000) }
            else -> avanzar()
        }
        when (id) {
            "inicio_contenido", "inicio_claro" -> { androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { SobreLuz.alternar++ }; avanzar(16) }
            "biblioteca_filtro" -> { rule.onNodeWithContentDescription("Filtrar y ordenar").performClick(); avanzar(10) }
        }
        rule.onRoot().captureRoboImage("build/diseno/$id.png")
    }

    private fun biblioteca(): List<Comic> {
        val titulos = listOf("El villano loco", "Las conspiraciones", "La leyenda", "El demonio celestial", "Restaurante del mago", "El pintor", "Reality Quest", "Maldita reencarnación", "Un título bastante más largo de lo normal")
        @Suppress("UNCHECKED_CAST")
        val memoria = Portadas::class.java.getDeclaredField("memoria").apply { isAccessible = true }.get(Portadas) as LruCache<String, ImageBitmap>
        val ahora = System.currentTimeMillis()
        return titulos.mapIndexed { i, t ->
            val bmp = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
            val tono = i * 360f / titulos.size
            Canvas(bmp).drawRect(0f, 0f, 200f, 300f, Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 200f, 300f, android.graphics.Color.HSVToColor(floatArrayOf(tono, 0.55f, 0.85f)),
                    android.graphics.Color.HSVToColor(floatArrayOf((tono + 40f) % 360f, 0.7f, 0.35f)), Shader.TileMode.CLAMP,
                )
            })
            memoria.put("ej$i", bmp.asImageBitmap())
            Comic("ej$i", t, paginas = 60 + i * 7, ultimaPagina = if (i % 4 == 3) 0 else 20 + i * 3, leido = if (i % 4 == 3) 0L else ahora - i * 3_600_000L * 7, anadido = ahora - i * 86_400_000L)
        }
    }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun ids(): List<Array<Any>> = listOf(
            "apertura_0", "apertura_1", "apertura_2", "portada_cap", "portada_aviso", "portada_vacia", "inicio", "inicio_vacio", "inicio_contenido",
            "inicio_claro", "biblioteca", "biblioteca_filtro", "mas", "ajustes", "ajustes_claro", "tumbado", "ficha",
        ).map { arrayOf<Any>(it) }
    }
}
