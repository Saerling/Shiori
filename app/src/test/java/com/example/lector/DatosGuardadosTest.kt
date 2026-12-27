package com.example.lector

import android.app.Application
import android.content.Context
import com.example.lector.ext.ExtManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/** Lo guardado sobrevive a cerrar la app: biblioteca, página de cada capítulo, historial y novedades. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DatosGuardadosTest {
    private lateinit var ctx: Context

    @Before fun preparar() {
        ctx = RuntimeEnvironment.getApplication()
        ctx.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        prefs("lector").edit().clear().commit()
        prefs("lector_ext").edit().clear().commit()
    }

    private fun prefs(n: String) = ctx.getSharedPreferences(n, Context.MODE_PRIVATE)
    private fun esperarEscrituras() { Persistencia.hilo.submit { }.get(10, TimeUnit.SECONDS) }

    // Cada «apertura» de la app es una instancia nueva (la de siempre es única por proceso).
    private fun abrirAlmacen(): Almacen =
        Almacen::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(ctx)
    private fun abrirExt(): ExtManager =
        ExtManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(ctx)

    private fun manga(id: String, extra: String = "") =
        """{"id":"$id","titulo":"Manga $id","paginas":10,"ultima":3,"leido":5,"fuente":6247824327199706550,"url_manga":"/m/$id","anadido":7,"generos":["Acción",""],"editado":true$extra}"""
    private val biblioteca get() = File(ctx.filesDir, "biblioteca.json")

    @Test fun `lee la biblioteca con todos sus campos`() {
        biblioteca.writeText("[${manga("a", ""","autor":"Yo","descripcion":"","prox_rev":99""")},${manga("b")}]")
        val l = abrirAlmacen().cargar()
        assertEquals(listOf("a", "b"), l.map { it.id })
        val c = l[0]
        assertEquals(6247824327199706550L, c.fuenteId); assertEquals("/m/a", c.urlManga); assertEquals(10, c.paginas)
        assertEquals(3, c.ultimaPagina); assertEquals(listOf("Acción"), c.generos); assertEquals("Yo", c.autor)
        assertEquals(null, c.descripcion); assertTrue(c.editado); assertEquals(99L, c.proximaRevision)
    }

    @Test fun `un manga ilegible no vacia la biblioteca`() {
        biblioteca.writeText("""[${manga("a")},{"titulo":"sin id"},null,{"id":"c","titulo":null,"paginas":"x"},${manga("b")}]""")
        assertEquals(listOf("a", "c", "b"), abrirAlmacen().cargar().map { it.id })
    }

    @Test fun `con el archivo cortado se vuelve al respaldo y no se pisa`() {
        File(ctx.filesDir, "biblioteca.json.bak").apply { writeText("[${manga("a")},${manga("b")}]"); setLastModified(1000) }
        biblioteca.writeText("[${manga("a")},{\"id\":\"b\",\"tit")
        val alm = abrirAlmacen()
        assertEquals(2, alm.cargar().size)
        alm.actualizarComic("a") { it.copy(titulo = "Otro") }
        alm.guardarBibliotecaYa(); esperarEscrituras()
        alm.guardarBibliotecaYa(); esperarEscrituras() // la segunda escritura tampoco debe pisar el respaldo
        assertEquals(listOf("Otro", "Manga b"), abrirAlmacen().cargar().map { it.titulo })
        assertEquals("[${manga("a")},${manga("b")}]", File(ctx.filesDir, "biblioteca.json.bak").readText())
    }

    @Test fun `la biblioteca vaciada a proposito sigue vacia`() {
        File(ctx.filesDir, "biblioteca.json.bak").writeText("[${manga("a")}]")
        biblioteca.writeText("[]")
        assertTrue(abrirAlmacen().cargar().isEmpty())
    }

    @Test fun `la pagina de un capitulo sigue ahi al reabrir`() {
        prefs("lector_ext").edit().putBoolean("estado_por_manga", true).commit()
        val a = abrirExt()
        a.guardarPagina(1L, "/m/a", "/cap/1", 7); a.guardarPendiente(); esperarEscrituras()
        assertEquals(7, abrirExt().paginaDe(1L, "/m/a", "/cap/1"))
    }

    @Test fun `se recuperan las paginas que la 083 dejo en el archivo viejo`() {
        prefs("lector_ext").edit().putBoolean("estado_por_manga", true).commit()
        File(ctx.filesDir, "estado_capitulos").mkdirs()
        File(ctx.filesDir, "estado_capitulos/paginas.txt").writeText("1|/m/a|/cap/2\t4\n")
        assertEquals(4, abrirExt().paginaDe(1L, "/m/a", "/cap/2"))
    }

    @Test fun `el historial pasa de las preferencias a su archivo`() {
        prefs("lector").edit().putString("historial_linea", """[{"fuente":1,"manga":"/m/a","titulo":"A","cap":"/c/1","cap_nombre":"Uno","leido":50}]""").commit()
        val a = abrirAlmacen()
        esperarEscrituras()
        assertFalse(prefs("lector").contains("historial_linea"))
        a.registrarHistorialLinea(EntradaHistorial(2L, "/m/b", "B\ncon salto", null, "/c/9", "Nueve", 3, 20, 60L))
        a.guardarPendiente(); esperarEscrituras()
        val h = abrirAlmacen().historialLinea
        assertEquals(listOf("/m/b", "/m/a"), h.map { it.urlManga }); assertEquals("B\ncon salto", h[0].titulo); assertEquals("Uno", h[1].capNombre)
    }

    @Test fun `quitar una novedad solo quita la de ese manga`() {
        prefs("lector").edit().putString(
            "actualizaciones",
            """[{"fuente":1,"manga":"/m/a","titulo":"A","cap":"/c/1"},{"fuente":1,"manga":"/m/b","titulo":"B","cap":"/c/1"}]""",
        ).commit()
        val a = abrirAlmacen()
        a.quitarActualizaciones(setOf("1|/m/a|/c/1"))
        assertEquals(listOf("/m/b"), a.actualizaciones.map { it.urlManga })
    }

    private fun cap(n: Int) = com.example.lector.ext.CapituloFuente("/c/$n", "Capítulo $n", 1000L + n, null, n.toFloat())

    @Test fun `las novedades pasan de las preferencias a su archivo sin perderse`() {
        val viejas = org.json.JSONArray().apply {
            repeat(500) { put(org.json.JSONObject("""{"fuente":6247824327199706550,"manga":"/m/${it % 7}","titulo":"T\n\"é\t\\n $it","portada":"","cap":"/c/$it","nombre":"Cap $it","numero":$it.5,"fecha":3,"scan":"","detectado":${9000 - it}}""")) }
        }
        prefs("lector").edit().putString("actualizaciones", viejas.toString()).commit()
        val antes = abrirAlmacen().actualizaciones
        assertEquals(500, antes.size); assertEquals("T\n\"é\t\\n 3", antes[3].titulo); assertEquals(3.5f, antes[3].capNumero)
        esperarEscrituras()
        assertFalse(prefs("lector").contains("actualizaciones"))
        assertEquals(antes, abrirAlmacen().actualizaciones)
    }

    @Test fun `novedades guarda hasta 3000 y quedan las mas recientes`() {
        val a = abrirAlmacen()
        a.registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0))) // la primera vez solo anota lo que hay
        esperarEscrituras()
        a.registrarCapitulos(1L, "/m/a", "A", "p", (0..2000).map(::cap)); esperarEscrituras()
        assertEquals(2000, a.actualizaciones.size)
        a.registrarCapitulos(1L, "/m/a", "A", "p", (0..3500).map(::cap)); a.guardarPendiente(); esperarEscrituras()
        assertEquals(3000, a.actualizaciones.size)
        assertEquals("/c/2001", a.actualizaciones[0].capUrl); assertEquals("/c/1", a.actualizaciones[1500].capUrl)
        val b = abrirAlmacen()
        assertEquals(a.actualizaciones, b.actualizaciones)
        b.limpiarActualizaciones(); b.guardarPendiente(); esperarEscrituras()
        assertTrue(abrirAlmacen().actualizaciones.isEmpty())
    }

    @Test fun `una linea de novedades rota no borra las demas`() {
        val n = ActualizacionCap(1L, "/m/a", "A\r\n\\t", null, "/c/1", "", 1.25f, 5L, "Grupo", 9L)
        File(ctx.filesDir, "novedades.txt").writeText("${LineaNovedad.escribir(n)}\nrota\t1\n${LineaNovedad.escribir(n.copy(capUrl = "/c/2"))}\n")
        assertEquals(listOf(n, n.copy(capUrl = "/c/2")), abrirAlmacen().actualizaciones)
    }

    @Test fun `las novedades se reparten bien por dia`() {
        val h = 3_600_000L
        val l = List(3000) { ActualizacionCap(1L, "/m/${it % 40}", "T", null, "/c/$it", "", 1f, 0L, null, 1_790_000_000_000L - (it * 37 % 3000) * h / 3) }
        fun inicio(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val r = com.example.lector.ui.novedadesPorDia(l, true)
        assertEquals(l.map { inicio(it.detectado) }.distinct().sortedDescending(), r.map { it.first })
        r.forEach { (d, g) -> g.forEach { f -> assertEquals(1, f.map { it.urlManga }.distinct().size); f.forEach { assertEquals(d, inicio(it.detectado)) } } }
        assertEquals(3000, r.sumOf { (_, g) -> g.sumOf { it.size } })
    }

    @Test fun `si la app se cierra antes de guardar la novedad vuelve a salir`() {
        abrirAlmacen().registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0))); esperarEscrituras()
        val tapon = File(ctx.filesDir, "novedades.txt.tmp").apply { mkdirs() } // no deja escribir: como si no llegara a guardarse
        val a = abrirAlmacen()
        assertEquals(1, a.registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0), cap(1))).size)
        assertEquals(0, a.registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0), cap(1))).size) // en la misma sesión ya se conoce
        a.guardarPendiente(); esperarEscrituras()
        assertEquals(setOf("/c/0"), abrirAlmacen().capitulosConocidos(1L, "/m/a"))
        tapon.delete()
        a.guardarPendiente(); esperarEscrituras() // lo que falló se vuelve a intentar
        val b = abrirAlmacen()
        assertEquals(setOf("/c/0", "/c/1"), b.capitulosConocidos(1L, "/m/a")); assertEquals(listOf("/c/1"), b.actualizaciones.map { it.capUrl })
    }
}
